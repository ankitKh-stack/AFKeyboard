using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows.Forms.Integration;
using AFKeyboard.Audio;
using AFKeyboard.Diagnostics;
using AFKeyboard.Feedback;
using AFKeyboard.Insertion;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using AFKeyboard.Trigger;
using AFKeyboard.UI;

namespace AFKeyboard;

/// <summary>Runs the app in the tray alongside the branded WPF main window.</summary>
internal sealed class TrayApp : ApplicationContext
{
    private readonly SynchronizationContext _ui;
    private readonly KeyStore _store = new(KeyStore.DefaultDirectory);
    private readonly VocabularyStore _vocabulary = new(KeyStore.DefaultDirectory);
    private readonly SettingsStore _settingsStore = new(KeyStore.DefaultDirectory);
    private readonly NotifyIcon _icon;
    private readonly ToolStripItem _retryItem, _copyItem;
    private readonly KeyboardHook _hook;
    private readonly HttpClient _http = new(); // one for the app's lifetime, so connections stay warm
    private readonly Recorder _recorder = new();
    private readonly TriggerMachine _trigger = new();
    private readonly Pill _pill = new();
    private readonly ProblemLog _problems = new();
    private readonly System.Windows.Forms.Timer _tick = new() { Interval = 50 }; // runs while a Dictation is active, so Trigger timeouts fire
    private AppSettings _settings;
    private ApiKeys? _keys; // loaded when a Dictation starts
    private bool _hasKeys;
    private bool _isKeyPressed;
    private CancellationTokenSource? _processing; // the Dictation being processed, if any
    private MainWindow? _window;

    // What the tray can recover: in memory only, until the next Dictation is processed or the app exits (spec §8).
    private (byte[] Wav, nint Target)? _failed;
    private string? _lastText;

    public TrayApp(LaunchOptions options)
    {
        var menu = new ContextMenuStrip(); // creating a control installs the UI SynchronizationContext the hook posts to
        _ui = SynchronizationContext.Current!;

        var openItem = menu.Items.Add("Open AFKeyboard", null, (_, _) => ShowMainWindow());
        openItem.Font = new Font(openItem.Font, FontStyle.Bold);
        menu.Items.Add(new ToolStripSeparator());
        _retryItem = menu.Items.Add("Retry last Dictation", null, (_, _) => OnTrigger(TriggerEvent.Retry));
        _copyItem = menu.Items.Add("Copy last Dictation", null, (_, _) => CopyLast());
        _retryItem.Enabled = _copyItem.Enabled = false;
        menu.Items.Add("Vocabulary…", null, (_, _) => ShowVocabulary());
        menu.Items.Add("Settings…", null, (_, _) => ShowSettings());
        menu.Items.Add("Exit", null, (_, _) => ExitThread());

        _icon = new NotifyIcon
        {
            Icon = Icon.ExtractIcon(System.Windows.Forms.Application.ExecutablePath, 0, SystemInformation.SmallIconSize.Width), // the .exe's own icon
            Text = "AFKeyboard",
            ContextMenuStrip = menu,
            Visible = true,
        };
        _icon.MouseClick += (_, e) => { if (e.Button == MouseButtons.Left) ShowMainWindow(); };

        _settings = _settingsStore.Load();
        _hasKeys = _store.Load() is not null;
        _tick.Tick += (_, _) => OnTrigger(TriggerEvent.Tick);
        _hook = new KeyboardHook(OnTrigger, _settings.TriggerKey);

        if (!options.StartInTray)
            ShowMainWindow();
    }

    /// <summary>Thread-safe entry point used by <see cref="SingleInstance"/> when a second copy launches.</summary>
    public void RequestShowMainWindow() => _ui.Post(_ => ShowMainWindow(), null);

    /// <summary>Opens the given page. With none given: setup if keys are missing or it is still open, otherwise Home.</summary>
    private void ShowMainWindow(MainPage? page = null)
    {
        _hasKeys = _store.Load() is not null;
        if (_window is null)
        {
            var keySettings = new ApiKeySettings(_store, new ApiKeyChecker(_http, problems: _problems).CheckAsync);
            _window = new MainWindow(keySettings, _vocabulary, () => _settings, OnKeysSaved, OnSettingsChanged, _problems.FormatReport);
            ElementHost.EnableModelessKeyboardInterop(_window);
        }
        UpdateHome();
        if (page is null && !_hasKeys)
            _window.ShowSetup();
        else if (page is not null || !_window.IsInSetup)
            _window.ShowPage(page ?? MainPage.Home);
        _window.BringToFront();
    }

    private void OnKeysSaved()
    {
        _hasKeys = _store.Load() is not null;
        UpdateHome();
    }

    private string? OnSettingsChanged(AppSettings updated)
    {
        var triggerChanged = updated.TriggerKey != _settings.TriggerKey;
        _settings = updated;

        string? saveError = null;
        try
        {
            _settingsStore.Save(updated);
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException)
        {
            Trace.WriteLine($"AFKeyboard: failed to save settings: {e.Message}");
            _problems.Record(ProblemStep.SettingsSave, ProblemKind.StorageError);
            saveError = $"Applied for now, but couldn't save settings: {e.Message}";
        }

        if (triggerChanged)
        {
            _hook.SetTriggerKey(updated.TriggerKey);
            _isKeyPressed = false;
            if (_trigger.IsActive)
                OnTrigger(TriggerEvent.Esc);
            else
                UpdateHome();
        }

        return saveError;
    }

    private void OnTrigger(TriggerEvent e) => OnTrigger(e, Environment.TickCount64);

    /// <param name="at">When it happened. For keys that is when the key moved: starting the mic can block this thread and delay the next event.</param>
    private void OnTrigger(TriggerEvent e, long at)
    {
        if (e == TriggerEvent.KeyDown) _isKeyPressed = true;
        else if (e == TriggerEvent.KeyUp) _isKeyPressed = false;

        if (e is TriggerEvent.KeyDown or TriggerEvent.Retry && !_trigger.IsActive)
        {
            _keys = _store.Load();
            _hasKeys = _keys is not null;
            if (!_hasKeys)
            {
                UpdateHome();
                if (_window is not { IsVisible: true }) ShowMainWindow();
                return;
            }
        }

        foreach (var action in _trigger.Handle(e, at))
        {
            switch (action)
            {
                case TriggerAction.StartRecording:
                    _recorder.Start();
                    if (_settings.SoundsEnabled) Sounds.PlayStart();
                    break;
                case TriggerAction.Discard:
                    _ = DiscardAsync();
                    break;
                case TriggerAction.Process:
                    _failed = null; // not at StartRecording: a stray tap or Esc must not lose them
                    _lastText = null;
                    _processing = new CancellationTokenSource();
                    _ = ProcessAsync(_keys!, StopRecordingAsync(), Inserter.GetForegroundWindow(), _processing);
                    break;
                case TriggerAction.Reprocess:
                    // The first try's target, not the window in front now: that's the tray menu the user just clicked.
                    _processing = new CancellationTokenSource();
                    _ = ProcessAsync(_keys!, Task.FromResult<byte[]?>(_failed!.Value.Wav), _failed.Value.Target, _processing);
                    break;
                case TriggerAction.Cancel:
                    _processing?.Cancel();
                    _processing = null; // its Finished must not end a Dictation started after the cancel
                    break;
            }
        }

        _hook.SwallowEsc = _trigger.IsActive;
        _tick.Enabled = _trigger.IsActive;
        _retryItem.Enabled = _failed is not null && !_trigger.IsActive;
        _copyItem.Enabled = _lastText is not null && !_trigger.IsActive; // not mid-paste: the clipboard restore would undo the copy
        UpdatePill();
        UpdateHome();
    }

    private void UpdateHome()
    {
        if (_window is null) return;
        _window.UpdateState(HomeState.From(_hasKeys, _trigger.State, _isKeyPressed, _settings.TriggerKey.Label()));
    }

    private void UpdatePill()
    {
        switch (_trigger.State)
        {
            case TriggerState.Idle:
                _pill.Clear();
                break;
            case TriggerState.Processing:
                _pill.Thinking(Environment.TickCount64);
                break;
            default:
                var now = Environment.TickCount64;
                _pill.Recording(_recorder.Level, _trigger.State == TriggerState.HandsFree, Pill.SecondsLeft(_trigger.RecordingStartedAt, now));
                break;
        }
    }

    private async Task DiscardAsync()
    {
        try { await _recorder.StopAsync(); }
        catch (Exception e) { Trace.WriteLine($"AFKeyboard: discarded a recording that had failed: {e.Message}"); }
    }

    private async Task ProcessAsync(ApiKeys keys, Task<byte[]?> recording, nint target, CancellationTokenSource processing)
    {
        var sinceRelease = Stopwatch.StartNew();
        try
        {
            var wav = await recording;
            processing.Token.ThrowIfCancellationRequested();
            if (wav is null || !SilenceCheck.HasSound(wav)) // no API call, so silence can't become invented text
            {
                if (wav is not null) _problems.Record(ProblemStep.Microphone, ProblemKind.NoSound);
                ShowError("No sound, check mic");
                return;
            }
            var result = await new DictationPipeline(_http, keys, _vocabulary.Load(), _problems).RunAsync(wav, processing.Token);
            processing.Token.ThrowIfCancellationRequested();
            _failed = result.Failure is null ? null : (wav, target);
            if (result.Failure is { } failure)
            {
                ShowError(FailureText(failure));
                return;
            }
            var text = _lastText = result.CleanedText ?? result.RawTranscript;
            Trace.WriteLine($"AFKeyboard: inserting {text.Length} chars {sinceRelease.ElapsedMilliseconds} ms after release");
            var note = await Inserter.InsertAsync(text, target) switch
            {
                InsertionOutcome.WindowChanged => "Copied, window changed",
                InsertionOutcome.Blocked => "Copied, press Ctrl+V",
                _ => result.CleanedText is null ? "Not cleaned" : null,
            };
            // After the paste, or the next tick's thinking state would replace it; not over a new Dictation started after an Esc meanwhile.
            if (note is not null && (_processing == processing || !_trigger.IsActive)) _pill.ShowNote(note);
            _window?.ReportDictation(note);
        }
        catch (Exception e) when (processing.IsCancellationRequested)
        {
            Trace.WriteLine($"AFKeyboard: Dictation cancelled: {e.Message}");
        }
        catch (ExternalException e)
        {
            Trace.WriteLine($"AFKeyboard: Insertion failed: {e}"); // another app holds the clipboard
            _problems.Record(ProblemStep.Insertion, ProblemKind.ClipboardBlocked);
            ShowError("Couldn't insert");
        }
        catch (Exception e)
        {
            Trace.WriteLine($"AFKeyboard: Dictation failed: {e}");
            _problems.Record(ProblemStep.Insertion, ProblemKind.UnexpectedError);
            ShowError("Couldn't insert");
        }
        finally
        {
            processing.Dispose();
            if (_processing == processing)
            {
                _processing = null;
                OnTrigger(TriggerEvent.Finished);
            }
        }
    }

    /// <summary>The recording, or null when the mic failed (unplugged, or no input device).</summary>
    private async Task<byte[]?> StopRecordingAsync()
    {
        try { return await _recorder.StopAsync(); }
        catch (Exception e)
        {
            Trace.WriteLine($"AFKeyboard: recording failed: {e}");
            _problems.Record(ProblemStep.Microphone, ProblemKind.MicFailed);
            return null;
        }
    }

    private void ShowError(string text)
    {
        if (_settings.SoundsEnabled) Sounds.PlayError();
        _pill.ShowError(text);
        _window?.ReportDictation(text);
    }

    private void CopyLast()
    {
        try { Inserter.Copy(_lastText!); }
        catch (ExternalException e) // another app holds the clipboard
        {
            Trace.WriteLine($"AFKeyboard: copy failed: {e}");
            _problems.Record(ProblemStep.Copy, ProblemKind.ClipboardBlocked);
            ShowError("Couldn't copy");
        }
    }

    private static string FailureText(PipelineFailure failure) => failure switch
    {
        PipelineFailure.NoConnection => "No connection",
        PipelineFailure.BadApiKey => "Check API key",
        PipelineFailure.NothingHeard => "Didn't catch that",
        PipelineFailure.ServiceError => "Speech service error",
        _ => throw new ArgumentOutOfRangeException(nameof(failure), failure, null),
    };

    private void ShowVocabulary() => ShowMainWindow(MainPage.Vocabulary);

    private void ShowSettings() => ShowMainWindow(MainPage.Settings);

    protected override void ExitThreadCore()
    {
        _hook.Dispose();
        _tick.Dispose();
        _pill.Dispose();
        _icon.Visible = false;
        _icon.Dispose();
        _window?.CloseForExit();
        System.Windows.Application.Current?.Shutdown();
        base.ExitThreadCore();
    }
}
