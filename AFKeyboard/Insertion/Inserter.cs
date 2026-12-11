using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;

namespace AFKeyboard.Insertion;

/// <summary>
/// Puts text at the cursor of the foreground window by pasting it, then restores the user's clipboard.
/// Typing with SendInput was dropped: Windows 11 Notepad garbles any fast burst of typed input.
/// </summary>
public static partial class Inserter
{
    public const uint INPUT_KEYBOARD = 1;
    public const uint KEYEVENTF_KEYUP = 0x2;
    private const ushort VK_CONTROL = 0x11, VK_V = 0x56;

    // shortcut: a fixed wait for the target to read the clipboard before it is restored; a target slower than
    // this pastes the user's old clipboard instead. Upgrade to watching the target if it ever happens.
    private const int RestoreAfterMs = 500;

    /// <summary>Pastes text into the foreground window. Call on the UI (STA) thread.</summary>
    public static async Task InsertAsync(string text)
    {
        var saved = Snapshot(Clipboard.GetDataObject());
        Clipboard.SetDataObject(PasteData(text), copy: true, retryTimes: 10, retryDelay: 50);
        try
        {
            var inputs = CtrlV();
            if (SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<INPUT>()) != inputs.Length)
                throw new Win32Exception(); // e.g. blocked by UIPI when the target is elevated
            await Task.Delay(RestoreAfterMs);
        }
        finally
        {
            Clipboard.SetDataObject(saved, copy: true, retryTimes: 10, retryDelay: 50);
        }
    }

    /// <summary>The text to paste, with line breaks as spaces (a pasted line break would act as Enter) and kept out of Win+V history and the cloud clipboard.</summary>
    public static DataObject PasteData(string text)
    {
        var data = new DataObject();
        data.SetData(DataFormats.UnicodeText, LineBreak().Replace(text, " "));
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

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint count, INPUT[] inputs, int size);
}
