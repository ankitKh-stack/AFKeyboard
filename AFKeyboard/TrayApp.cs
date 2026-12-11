using AFKeyboard.Settings;

namespace AFKeyboard;

/// <summary>Runs the app from a tray icon; opens settings on first run when no keys are stored.</summary>
internal sealed class TrayApp : ApplicationContext
{
    private readonly KeyStore _store = new(KeyStore.DefaultDirectory);
    private readonly NotifyIcon _icon;
    private SettingsForm? _settings;

    public TrayApp()
    {
        var menu = new ContextMenuStrip();
        menu.Items.Add("Settings…", null, (_, _) => ShowSettings());
        menu.Items.Add("Exit", null, (_, _) => ExitThread());

        _icon = new NotifyIcon
        {
            Icon = SystemIcons.Application,
            Text = "AFKeyboard",
            ContextMenuStrip = menu,
            Visible = true,
        };

        if (_store.Load() is null) ShowSettings();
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
        _icon.Visible = false;
        _icon.Dispose();
        _settings?.Close();
        base.ExitThreadCore();
    }
}
