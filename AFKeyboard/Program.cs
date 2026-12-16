namespace AFKeyboard;

static class Program
{
    [STAThread]
    static void Main()
    {
        ApplicationConfiguration.Initialize();

        // Two copies would both answer the Trigger and insert the text twice.
        using var instance = new Mutex(false, @"Local\AFKeyboard", out var isFirst);
        if (!isFirst)
        {
            MessageBox.Show("AFKeyboard is already running. Its icon is in the tray, by the clock.", "AFKeyboard", MessageBoxButtons.OK, MessageBoxIcon.Information);
            return;
        }

        Application.Run(new TrayApp());
    }
}
