using System.ComponentModel;
using System.Runtime.InteropServices;

namespace AFKeyboard.Trigger;

/// <summary>
/// A WH_KEYBOARD_LL hook on its own message-loop thread. Swallows the chosen Trigger key (Right Alt or Right Ctrl)
/// and reports its press and release on the creating thread, and Esc too while <see cref="SwallowEsc"/> is set.
/// The callback only posts and returns, because Windows silently removes a hook slower than LowLevelHooksTimeout.
/// </summary>
public sealed class KeyboardHook : IDisposable
{
    private const int WH_KEYBOARD_LL = 13, WM_KEYDOWN = 0x100, WM_KEYUP = 0x101, WM_SYSKEYDOWN = 0x104, WM_SYSKEYUP = 0x105, WM_QUIT = 0x12;
    private const uint LLKHF_INJECTED = 0x10;

    private readonly SynchronizationContext _owner;
    private readonly Action<TriggerEvent, long> _onKey; // KeyDown, KeyUp (chosen Trigger key) or Esc, and when the key moved
    private readonly TriggerKeyFilter _filter;
    private readonly HookProc _proc; // kept in a field so the GC never collects the delegate Windows calls
    private readonly Thread _thread;
    private uint _threadId;
    private int _generation;

    /// <summary>Set by the owner while a Dictation is active: only then is Esc swallowed and reported.</summary>
    public volatile bool SwallowEsc;

    public KeyboardHook(Action<TriggerEvent, long> onKey, TriggerKey triggerKey = TriggerKey.RightAlt)
    {
        _owner = SynchronizationContext.Current ?? throw new InvalidOperationException("Create the hook on the UI thread");
        _onKey = onKey;
        _filter = new TriggerKeyFilter(triggerKey);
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

    public void SetTriggerKey(TriggerKey key)
    {
        Interlocked.Increment(ref _generation);
        _filter.SetTriggerKey(key);
    }

    private nint Callback(int code, nint message, ref KBDLLHOOKSTRUCT key)
    {
        if (code < 0)
            return CallNextHookEx(0, code, message, ref key);

        var isDown = message is WM_KEYDOWN or WM_SYSKEYDOWN;
        var isUp = message is WM_KEYUP or WM_SYSKEYUP;
        var isInjected = (key.Flags & LLKHF_INJECTED) != 0;

        // The time is read here, not in the posted callback: a busy owner thread runs that late.
        return Process(key.VkCode, isDown, isUp, isInjected, Environment.TickCount64) ? 1 : CallNextHookEx(0, code, message, ref key);
    }

    /// <summary>Routes one key event and returns whether to swallow it. Public so tests can press keys: the hook ignores injected ones.</summary>
    public bool Process(uint vkCode, bool isDown, bool isUp, bool isInjected, long at)
    {
        var gen = Volatile.Read(ref _generation);
        var decision = _filter.Process(vkCode, isDown, isUp, isInjected, SwallowEsc);
        if (decision.Event is { } triggerEvent)
        {
            _owner.Post(_ =>
            {
                if (triggerEvent == TriggerEvent.Esc || Volatile.Read(ref _generation) == gen)
                    _onKey(triggerEvent, at);
            }, null);
        }

        return decision.Swallow;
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
