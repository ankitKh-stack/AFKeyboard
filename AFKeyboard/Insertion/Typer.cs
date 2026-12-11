using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;

namespace AFKeyboard.Insertion;

/// <summary>Types text at the cursor of the foreground window, without touching the clipboard.</summary>
public static partial class Typer
{
    public const uint INPUT_KEYBOARD = 1;
    public const uint KEYEVENTF_KEYUP = 0x2;
    public const uint KEYEVENTF_UNICODE = 0x4;

    // shortcut: no focus-changed or elevated-target checks yet; ticket #7 adds the clipboard fallbacks.
    public static void Type(string text)
    {
        var inputs = BuildInputs(text);
        if (inputs.Length == 0) return;
        if (SendInput((uint)inputs.Length, inputs, Marshal.SizeOf<INPUT>()) != inputs.Length)
            throw new Win32Exception(); // e.g. blocked by UIPI when the target is elevated
    }

    public static INPUT[] BuildInputs(string text) =>
        LineBreak().Replace(text, " ")
            .SelectMany(unit => new[] { Key(unit, 0), Key(unit, KEYEVENTF_KEYUP) })
            .ToArray();

    private static INPUT Key(char unit, uint flags) =>
        new() { Type = INPUT_KEYBOARD, Keyboard = new KEYBDINPUT { Scan = unit, Flags = KEYEVENTF_UNICODE | flags } };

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
