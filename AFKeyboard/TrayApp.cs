using System.Diagnostics;
using AFKeyboard.Audio;
using AFKeyboard.Insertion;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using AFKeyboard.Trigger;

namespace AFKeyboard;

/// <summary>Runs the app from a tray icon; opens settings on first run when no keys are stored.</summary>
internal sealed class TrayApp : ApplicationContext
{
    private readonly KeyStore _store = new(KeyStore.DefaultDirectory);
    private readonly NotifyIcon _icon;
    private readonly KeyboardHook _hook;
    private readonly HttpClient _http = new(); // one for the app's lifetime, so connections stay warm
    private readonly Recorder _recorder = new();
    private ApiKeys? _keys; // non-null while a Dictation is recording or processing
    private bool _recording;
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

        _hook = new KeyboardHook(OnRightAlt);
        if (_store.Load() is null) ShowSettings();
    }

    // shortcut: plain hold-to-talk; short taps, Hands-free, Esc and the busy rule arrive with ticket #3.
    private void OnRightAlt(bool pressed)
    {
        if (pressed)
        {
            if (_keys is not null) return; // a Dictation is already running
            _keys = _store.Load();
            if (_keys is null) { ShowSettings(); return; }
            try { _recorder.Start(); _recording = true; }
            catch (Exception e) { _keys = null; Trace.WriteLine($"AFKeyboard: recording failed to start: {e}"); }
        }
        else if (_recording)
        {
            _recording = false;
            _ = ProcessAsync(_keys!);
        }
    }

    private async Task ProcessAsync(ApiKeys keys)
    {
        var sinceRelease = Stopwatch.StartNew();
        try
        {
            var wav = await _recorder.StopAsync();
            var result = await new DictationPipeline(_http, keys).RunAsync(wav, CancellationToken.None);
            Typer.Type(result.CleanedText);
            Trace.WriteLine($"AFKeyboard: inserted {result.CleanedText.Length} chars {sinceRelease.ElapsedMilliseconds} ms after release");
        }
        catch (Exception e)
        {
            Trace.WriteLine($"AFKeyboard: Dictation failed: {e}"); // ticket #5 turns these into pill messages
        }
        finally
        {
            _keys = null;
        }
    }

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
        _icon.Visible = false;
        _icon.Dispose();
        _settings?.Close();
        base.ExitThreadCore();
    }
}
