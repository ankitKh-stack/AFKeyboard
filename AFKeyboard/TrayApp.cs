using System.Diagnostics;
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
    private readonly NotifyIcon _icon;
    private readonly KeyboardHook _hook;
    private readonly HttpClient _http = new(); // one for the app's lifetime, so connections stay warm
    private readonly Recorder _recorder = new();
    private readonly TriggerMachine _trigger = new();
    private readonly Pill _pill = new();
    private readonly System.Windows.Forms.Timer _tick = new() { Interval = 50 }; // runs while a Dictation is active, so Trigger timeouts fire
    private ApiKeys? _keys; // loaded when a Dictation starts
    private CancellationTokenSource? _processing; // the Dictation being processed, if any
    private SettingsForm? _settings;

    public TrayApp()
    {
        var menu = new ContextMenuStrip(); // creating a control installs the UI SynchronizationContext the hook posts to
        menu.Items.Add("Settings…", null, (_, _) => ShowSettings());
        menu.Items.Add("Exit", null, (_, _) => ExitThread());

        _icon = new NotifyIcon
        {
            Icon = SystemIcons.Application,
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
        if (e == TriggerEvent.KeyDown && !_trigger.IsActive)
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
                    _processing = new CancellationTokenSource();
                    _ = ProcessAsync(_keys!, Inserter.GetForegroundWindow(), _processing);
                    break;
                case TriggerAction.Cancel:
                    _processing?.Cancel();
                    _processing = null; // its Finished must not end a Dictation started after the cancel
                    break;
            }
        }

        _hook.SwallowEsc = _trigger.IsActive;
        _tick.Enabled = _trigger.IsActive;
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

    private async Task ProcessAsync(ApiKeys keys, nint target, CancellationTokenSource processing)
    {
        var sinceRelease = Stopwatch.StartNew();
        try
        {
            var wav = await StopRecordingAsync();
            processing.Token.ThrowIfCancellationRequested();
            if (wav is null || !SilenceCheck.HasSound(wav)) // no API call, so silence can't become invented text
            {
                Sounds.PlayError();
                _pill.Message("No sound, check mic", Red);
                return;
            }
            var result = await new DictationPipeline(_http, keys).RunAsync(wav, processing.Token);
            processing.Token.ThrowIfCancellationRequested();
            if (result.Failure is { } failure)
            {
                Sounds.PlayError();
                _pill.Message(FailureText(failure), Red);
                return;
            }
            var text = result.CleanedText ?? result.RawTranscript;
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
            Sounds.PlayError();
            _pill.Message("Couldn't insert", Red);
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

    private static string FailureText(PipelineFailure failure) => failure switch
    {
        PipelineFailure.NoConnection => "No connection",
        PipelineFailure.BadApiKey => "Check API key",
        PipelineFailure.NothingHeard => "Didn't catch that",
        PipelineFailure.ServiceError => "Speech service error",
        _ => throw new ArgumentOutOfRangeException(nameof(failure), failure, null),
    };

    private void ShowSettings()
    {
        if (_settings is { IsDisposed: false })
        {
            _settings.Activate();
            return;
        }
        _settings = new SettingsForm(_store);
        _settings.Show();
    }

    protected override void ExitThreadCore()
    {
        _hook.Dispose();
        _tick.Dispose();
        _pill.Dispose();
        _icon.Visible = false;
        _icon.Dispose();
        _settings?.Close();
        base.ExitThreadCore();
    }
}
