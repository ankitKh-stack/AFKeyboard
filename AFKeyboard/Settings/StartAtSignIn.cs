using System.Runtime.InteropServices;
using Windows.ApplicationModel;
using Windows.ApplicationModel.Activation;

namespace AFKeyboard.Settings;

/// <summary>What Settings shows for "Start at sign-in".</summary>
public sealed record StartAtSignInDisplay(bool IsOn, bool CanChange, string Text, bool LinkToWindowsSettings)
{
    public static StartAtSignInDisplay From(StartupTaskState state)
    {
        var isOn = state is StartupTaskState.Enabled or StartupTaskState.EnabledByPolicy;
        return state switch
        {
            // Windows doesn't let an app undo the user's own choice there.
            StartupTaskState.DisabledByUser => new(isOn, false, "Turned off in Windows Startup Apps.", true),
            StartupTaskState.DisabledByPolicy or StartupTaskState.EnabledByPolicy => new(isOn, false, "Managed by your organisation.", false),
            _ => new(isOn, true, "Opens in the tray, without a window.", false),
        };
    }
}

/// <summary>The installed package's own startup task. Local builds have none: install.ps1 adds a Startup shortcut instead.</summary>
public static class StartAtSignIn
{
    private const string TaskId = "AFKeyboardStartup"; // also in packaging/AppxManifest.xml
    private const int APPMODEL_ERROR_NO_PACKAGE = 15700;

    public static bool IsPackaged { get; } = IsRunningFromPackage();

    /// <summary>Whether Windows started this copy at sign-in. The startup task can't pass --startup.</summary>
    public static bool LaunchedThisCopy() =>
        IsPackaged && AppInstance.GetActivatedEventArgs()?.Kind == ActivationKind.StartupTask;

    public static async Task<StartupTaskState> GetStateAsync() => (await StartupTask.GetAsync(TaskId)).State;

    /// <summary>Returns the state Windows ended up with, which may not be the one asked for.</summary>
    public static async Task<StartupTaskState> SetAsync(bool on)
    {
        var task = await StartupTask.GetAsync(TaskId);
        if (on) return await task.RequestEnableAsync();
        task.Disable();
        return task.State;
    }

    private static bool IsRunningFromPackage()
    {
        var length = 0;
        return GetCurrentPackageFullName(ref length, null) != APPMODEL_ERROR_NO_PACKAGE;
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)]
    private static extern int GetCurrentPackageFullName(ref int length, char[]? name);
}
