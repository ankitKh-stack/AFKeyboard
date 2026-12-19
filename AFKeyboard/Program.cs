using AFKeyboard.Settings;

namespace AFKeyboard;

static class Program
{
    [STAThread]
    static void Main(string[] args)
    {
        ApplicationConfiguration.Initialize();

        var options = LaunchOptions.Parse(args);
        if (StartAtSignIn.LaunchedThisCopy()) options = options with { StartInTray = true };
        TrayApp? app = null;

        // Two copies would both answer the Trigger and insert the text twice.
        using var instance = SingleInstance.TryAcquire(
            SingleInstance.DefaultName,
            onActivate: () => app?.RequestShowMainWindow(),
            signalExisting: !options.StartInTray);

        if (instance is null)
            return;

        if (System.Windows.Application.Current is null)
            _ = new System.Windows.Application { ShutdownMode = System.Windows.ShutdownMode.OnExplicitShutdown };

        app = new TrayApp(options);
        System.Windows.Forms.Application.Run(app);
    }
}
