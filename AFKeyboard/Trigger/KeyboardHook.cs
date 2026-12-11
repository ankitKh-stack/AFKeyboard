using System.ComponentModel;
using System.Runtime.InteropServices;

namespace AFKeyboard.Trigger;

/// <summary>
/// A WH_KEYBOARD_LL hook on its own message-loop thread. Swallows Right Alt (no menu bar) and reports
/// its press and release on the creating thread, and Esc too while <see cref="SwallowEsc"/> is set. The callback only posts and returns, because Windows
/// silently removes a hook slower than LowLevelHooksTimeout.
/// </summary>
public sealed class KeyboardHook : IDisposable
{
    private const int WH_KEYBOARD_LL = 13, WM_KEYDOWN = 0x100, WM_KEYUP = 0x101, WM_SYSKEYDOWN = 0x104, WM_SYSKEYUP = 0x105, WM_QUIT = 0x12;
    private const int VK_RMENU = 0xA5, VK_ESCAPE = 0x1B;
    private const uint LLKHF_INJECTED = 0x10;

    private readonly SynchronizationContext _owner;
    private readonly Action<TriggerEvent> _onKey; // KeyDown, KeyUp (Right Alt) or Esc
    private readonly HookProc _proc; // kept in a field so the GC never collects the delegate Windows calls
    private readonly Thread _thread;
    private uint _threadId;
    private bool _down, _escDown;

    /// <summary>Set by the owner while a Dictation is active: only then is Esc swallowed and reported.</summary>
    public volatile bool SwallowEsc;

    public KeyboardHook(Action<TriggerEvent> onKey)
    {
        _owner = SynchronizationContext.Current ?? throw new InvalidOperationException("Create the hook on the UI thread");
        _onKey = onKey;
        _proc = Callback;
        var ready = new ManualResetEventSlim();
        Exception? failed = null;
        _thread = new Thread(() =>
        {
            _threadId = GetCurrentThreadId();
            var hook = SetWindowsHookEx(WH_KEYBOARD_LL, _proc, GetModuleHandle(null), 0);
            if (hook == 0) failed = new Win32Exception();
            ready.Set();
            if (hook == 0) return;
            while (GetMessage(out var msg, 0, 0, 0) > 0) DispatchMessage(ref msg);
            UnhookWindowsHookEx(hook);
        }) { IsBackground = true, Name = "Keyboard hook" };
        _thread.Start();
        ready.Wait();
        if (failed is not null) throw failed;
    }

    private nint Callback(int code, nint message, ref KBDLLHOOKSTRUCT key)
    {
        if (code < 0 || (key.Flags & LLKHF_INJECTED) != 0)
            return CallNextHookEx(0, code, message, ref key);

        if (key.VkCode == VK_ESCAPE)
        {
            var escDown = message is WM_KEYDOWN or WM_SYSKEYDOWN;
            if (escDown && SwallowEsc && !_escDown)
            {
                _escDown = true;
                _owner.Post(_ => _onKey(TriggerEvent.Esc), null);
                return 1;
            }
            if (_escDown) // swallow the repeats and the key-up of an Esc we took, so the app never sees half of it
            {
                if (!escDown) _escDown = false;
                return 1;
            }
            return CallNextHookEx(0, code, message, ref key);
        }
        if (key.VkCode != VK_RMENU)
            return CallNextHookEx(0, code, message, ref key);

        var pressed = message is WM_KEYDOWN or WM_SYSKEYDOWN;
        if (pressed || message is WM_KEYUP or WM_SYSKEYUP)
        {
            if (pressed != _down) // a key-down while already down is auto-repeat: ignore it
            {
                _down = pressed;
                _owner.Post(_ => _onKey(pressed ? TriggerEvent.KeyDown : TriggerEvent.KeyUp), null);
            }
        }
        return 1; // swallow both down and up so no menu bar opens
    }

    public void Dispose()
    {
        PostThreadMessage(_threadId, WM_QUIT, 0, 0);
        _thread.Join();
    }

    private delegate nint HookProc(int code, nint message, ref KBDLLHOOKSTRUCT key);

    [StructLayout(LayoutKind.Sequential)]
    private struct KBDLLHOOKSTRUCT { public uint VkCode, ScanCode, Flags, Time; public nint ExtraInfo; }

    [StructLayout(LayoutKind.Sequential)]
    private struct MSG { public nint Hwnd; public uint Message; public nint WParam, LParam; public uint Time; public int X, Y; }

    [DllImport("user32.dll", SetLastError = true)] private static extern nint SetWindowsHookEx(int id, HookProc proc, nint module, uint threadId);
    [DllImport("user32.dll")] private static extern bool UnhookWindowsHookEx(nint hook);
    [DllImport("user32.dll")] private static extern nint CallNextHookEx(nint hook, int code, nint message, ref KBDLLHOOKSTRUCT key);
    [DllImport("user32.dll")] private static extern int GetMessage(out MSG msg, nint hwnd, uint min, uint max);
    [DllImport("user32.dll")] private static extern nint DispatchMessage(ref MSG msg);
    [DllImport("user32.dll")] private static extern bool PostThreadMessage(uint threadId, uint message, nint wParam, nint lParam);
    [DllImport("kernel32.dll")] private static extern uint GetCurrentThreadId();
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] private static extern nint GetModuleHandle(string? name);
}
