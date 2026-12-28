using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using Microsoft.Win32.SafeHandles;

namespace AFKeyboard.Insertion;

/// <summary>When not Pasted, the text is on the clipboard: another window has focus, or the target refuses our input (it's elevated).</summary>
public enum InsertionOutcome { Pasted, WindowChanged, Blocked }

/// <summary>
/// Puts text at the cursor of the foreground window by pasting it, then restores the user's clipboard.
/// Typing with SendInput was dropped: Windows 11 Notepad garbles any fast burst of typed input.
/// </summary>
public static partial class Inserter
{
    public const uint INPUT_KEYBOARD = 1;
    public const uint KEYEVENTF_KEYUP = 0x2;
    private const ushort VK_CONTROL = 0x11, VK_V = 0x56;
    private const uint PROCESS_QUERY_LIMITED_INFORMATION = 0x1000, TOKEN_QUERY = 0x8;
    private const int TokenIntegrityLevel = 25;

    // shortcut: a fixed wait for the target to read the clipboard before it is restored; a target slower than
    // this pastes the user's old clipboard instead. Upgrade to watching the target if it ever happens.
    private const int RestoreAfterMs = 500;

    /// <summary>
    /// Pastes text into the target window, the one that had focus at Trigger release. If it can't go there,
    /// the text is left on the clipboard instead. Call on the UI (STA) thread.
    /// </summary>
    public static async Task<InsertionOutcome> InsertAsync(string text, nint target)
    {
        var saved = Snapshot(Clipboard.GetDataObject());
        Copy(text);

        // Checked after the clipboard work, which can be slow, so focus has the least time to move before the paste.
        var foreground = GetForegroundWindow();
        GetWindowThreadProcessId(foreground, out var processId);
        var outcome = Decide(target, foreground, IsElevated(processId));
        if (outcome != InsertionOutcome.Pasted) return outcome;

        var inputs = CtrlV();
        if (SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<INPUT>()) != inputs.Length) return InsertionOutcome.Blocked;

        await Task.Delay(RestoreAfterMs);
        try { Clipboard.SetDataObject(saved, copy: true, retryTimes: 10, retryDelay: 50); }
        catch (ExternalException e) { Trace.WriteLine($"AFKeyboard: clipboard not restored: {e.Message}"); } // the text did go in
        return InsertionOutcome.Pasted;
    }

    /// <summary>Puts text on the clipboard. Call on the UI (STA) thread.</summary>
    public static void Copy(string text) =>
        Clipboard.SetDataObject(PasteData(text), copy: true, retryTimes: 10, retryDelay: 50);

    public static InsertionOutcome Decide(nint target, nint foreground, bool foregroundElevated) =>
        target == 0 || foreground != target ? InsertionOutcome.WindowChanged
        : foregroundElevated ? InsertionOutcome.Blocked
        : InsertionOutcome.Pasted;

    /// <summary>
    /// Whether a process has a higher integrity level than ours. Windows drops our Ctrl+V to such a process without
    /// any error, so this has to be checked first. One we may not inspect counts as elevated.
    /// </summary>
    public static bool IsElevated(uint processId) =>
        IntegrityLevel(processId) is not { } level || level > IntegrityLevel((uint)Environment.ProcessId);

    private static int? IntegrityLevel(uint processId)
    {
        using var process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, processId);
        if (process.IsInvalid || !OpenProcessToken(process, TOKEN_QUERY, out var token)) return null;
        using (token)
        {
            var label = new byte[64]; // a TOKEN_MANDATORY_LABEL: a pointer to the SID, its attributes, then the SID itself
            if (!GetTokenInformation(token, TokenIntegrityLevel, label, label.Length, out var length)) return null;
            return BitConverter.ToInt32(label, length - sizeof(int)); // the level is the SID's last part
        }
    }

    /// <summary>The text to paste, with line breaks as spaces (a pasted line break would act as Enter), a space after it so the next Dictation doesn't run into it, and kept out of Win+V history and the cloud clipboard.</summary>
    public static DataObject PasteData(string text)
    {
        var data = new DataObject();
        data.SetData(DataFormats.UnicodeText, LineBreak().Replace(text, " ") + " ");
        data.SetData("CanIncludeInClipboardHistory", new MemoryStream(new byte[4]));
        data.SetData("CanUploadToCloudClipboard", new MemoryStream(new byte[4]));
        data.SetData("ExcludeClipboardContentFromMonitorProcessing", new MemoryStream(new byte[4]));
        return data;
    }

    /// <summary>Copies every format the clipboard holds now, since its contents are gone once we set ours.</summary>
    public static DataObject Snapshot(IDataObject? current)
    {
        var copy = new DataObject();
        foreach (var format in current?.GetFormats(autoConvert: false) ?? [])
        {
            try { if (current!.GetData(format, autoConvert: false) is { } value) copy.SetData(format, value); }
            catch (Exception) { } // some formats can't be read back (delay-rendered, private); keep the rest
        }
        return copy;
    }

    public static INPUT[] CtrlV() => [Key(VK_CONTROL, 0), Key(VK_V, 0), Key(VK_V, KEYEVENTF_KEYUP), Key(VK_CONTROL, KEYEVENTF_KEYUP)];

    private static INPUT Key(ushort vk, uint flags) =>
        new() { Type = INPUT_KEYBOARD, Keyboard = new KEYBDINPUT { Vk = vk, Flags = flags } };

    [GeneratedRegex(@"\r\n|\r|\n")]
    private static partial Regex LineBreak();

    [StructLayout(LayoutKind.Sequential)]
    public struct INPUT
    {
        public uint Type;
        public InputUnion U;
        public KEYBDINPUT Keyboard { readonly get => U.Keyboard; set => U.Keyboard = value; }
    }

    // The union must include MOUSEINPUT, its largest member, or SendInput rejects the struct size.
    [StructLayout(LayoutKind.Explicit)]
    public struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT Mouse;
        [FieldOffset(0)] public KEYBDINPUT Keyboard;
    }

    [StructLayout(LayoutKind.Sequential)]
    public struct KEYBDINPUT
    {
        public ushort Vk;
        public ushort Scan;
        public uint Flags;
        public uint Time;
        public nint ExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    public struct MOUSEINPUT
    {
        public int Dx, Dy;
        public uint MouseData, Flags, Time;
        public nint ExtraInfo;
    }

    [DllImport("user32.dll")]
    private static extern uint SendInput(uint count, INPUT[] inputs, int size);

    /// <summary>The window that has focus now, or 0 when none does.</summary>
    [DllImport("user32.dll")] public static extern nint GetForegroundWindow();
    [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(nint window, out uint processId);
    [DllImport("kernel32.dll")] private static extern SafeProcessHandle OpenProcess(uint access, bool inherit, uint processId);
    [DllImport("advapi32.dll")] private static extern bool OpenProcessToken(SafeProcessHandle process, uint access, out SafeAccessTokenHandle token);
    [DllImport("advapi32.dll")] private static extern bool GetTokenInformation(SafeAccessTokenHandle token, int infoClass, byte[] info, int size, out int length);
}
