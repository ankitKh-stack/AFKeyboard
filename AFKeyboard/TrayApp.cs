using System.Diagnostics;
using System.Runtime.InteropServices;
using AFKeyboard.Audio;
using AFKeyboard.Feedback;
using AFKeyboard.Insertion;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using AFKeyboard.Trigger;

namespace AFKeyboard;

/// <summary>Runs the app from a tray icon; opens settings on first run when no keys are stored.</summary>
internal sealed class TrayApp : ApplicationContext
{
    private static readonly Color Red = Color.FromArgb(190, 40, 40), Amber = Color.FromArgb(160, 95, 0);

    private readonly KeyStore _store = new(KeyStore.DefaultDirectory);
    private readonly VocabularyStore _vocabulary = new(KeyStore.DefaultDirectory);
    private readonly NotifyIcon _icon;
    private readonly ToolStripItem _retryItem, _copyItem;
    private readonly KeyboardHook _hook;
    private readonly HttpClient _http = new(); // one for the app's lifetime, so connections stay warm
    private readonly Recorder _recorder = new();
    private readonly TriggerMachine _trigger = new();
    private readonly Pill _pill = new();
    private readonly System.Windows.Forms.Timer _tick = new() { Interval = 50 }; // runs while a Dictation is active, so Trigger timeouts fire
    private ApiKeys? _keys; // loaded when a Dictation starts
    private CancellationTokenSource? _processing; // the Dictation being processed, if any
    private SettingsForm? _settings;
    private VocabularyForm? _vocabularyForm;

    // What the tray can recover: in memory only, until the next Dictation is processed or the app exits (spec §8).
    private (byte[] Wav, nint Target)? _failed;
    private string? _lastText;

    public TrayApp()
    {
        var menu = new ContextMenuStrip(); // creating a control installs the UI SynchronizationContext the hook posts to
        _retryItem = menu.Items.Add("Retry last Dictation", null, (_, _) => OnTrigger(TriggerEvent.Retry));
        _copyItem = menu.Items.Add("Copy last Dictation", null, (_, _) => CopyLast());
        _retryItem.Enabled = _copyItem.Enabled = false;
        menu.Items.Add("Vocabulary…", null, (_, _) => ShowForm(ref _vocabularyForm, () => new VocabularyForm(_vocabulary)));
        menu.Items.Add("Settings…", null, (_, _) => ShowSettings());
        menu.Items.Add("Exit", null, (_, _) => ExitThread());

        _icon = new NotifyIcon
        {
            Icon = Icon.ExtractIcon(Application.ExecutablePath, 0, SystemInformation.SmallIconSize.Width), // the .exe's own icon
            Text = "AFKeyboard",
            ContextMenuStrip = menu,
            Visible = true,
        };

        _tick.Tick += (_, _) => OnTrigger(TriggerEvent.Tick);
        _hook = new KeyboardHook(OnTrigger);
        if (_store.Load() is null) ShowSettings();
    }

    private void OnTrigger(TriggerEvent e)
    {
        if (e is TriggerEvent.KeyDown or TriggerEvent.Retry && !_trigger.IsActive)
        {
            _keys = _store.Load();
            if (_keys is null) { ShowSettings(); return; }
        }

        foreach (var action in _trigger.Handle(e, Environment.TickCount64))
        {
            switch (action)
            {
                case TriggerAction.StartRecording:
                    _recorder.Start();
                    Sounds.PlayStart();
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
                ShowError("No sound, check mic");
                return;
            }
            var result = await new DictationPipeline(_http, keys, _vocabulary.Load()).RunAsync(wav, processing.Token);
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
            if (note is not null && (_processing == processing || !_trigger.IsActive)) _pill.Message(note, Amber);
        }
        catch (Exception e) when (processing.IsCancellationRequested)
        {
            Trace.WriteLine($"AFKeyboard: Dictation cancelled: {e.Message}");
        }
        catch (Exception e)
        {
            Trace.WriteLine($"AFKeyboard: Dictation failed: {e}"); // the Insertion, e.g. another app holds the clipboard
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
            return null;
        }
    }

    private void ShowError(string text)
    {
        Sounds.PlayError();
        _pill.Message(text, Red);
    }

    private void CopyLast()
    {
        try { Inserter.Copy(_lastText!); }
        catch (ExternalException e) // another app holds the clipboard
        {
            Trace.WriteLine($"AFKeyboard: copy failed: {e}");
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

    private void ShowSettings() => ShowForm(ref _settings, () => new SettingsForm(_store));

    /// <summary>Opens the window, or brings it to the front if it's already open.</summary>
    private static void ShowForm<T>(ref T? form, Func<T> create) where T : Form
    {
        if (form is { IsDisposed: false })
        {
            form.Activate();
            return;
        }
        form = create();
        form.Show();
    }

    protected override void ExitThreadCore()
    {
        _hook.Dispose();
        _tick.Dispose();
        _pill.Dispose();
        _icon.Visible = false;
        _icon.Dispose();
        _settings?.Close();
        _vocabularyForm?.Close();
        base.ExitThreadCore();
    }
}
