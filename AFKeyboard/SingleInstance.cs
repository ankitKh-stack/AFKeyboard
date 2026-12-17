namespace AFKeyboard;

/// <summary>
/// Keeps only one copy of AFKeyboard running per Windows user session.
/// Launching a second copy signals the first so it can bring its window to the front.
/// </summary>
public sealed class SingleInstance : IDisposable
{
    public const string DefaultName = "AFKeyboard";

    private readonly Mutex _mutex;
    private readonly EventWaitHandle _showEvent;
    private readonly ManualResetEventSlim _stop = new();
    private readonly Thread _listener;

    private SingleInstance(Mutex mutex, EventWaitHandle showEvent, Action onActivate)
    {
        _mutex = mutex;
        _showEvent = showEvent;
        _listener = new Thread(() =>
        {
            WaitHandle[] handles = [_showEvent, _stop.WaitHandle];
            while (WaitHandle.WaitAny(handles) == 0)
                onActivate();
        })
        {
            IsBackground = true,
            Name = "Single-instance listener",
        };
        _listener.Start();
    }

    /// <summary>
    /// Claims the instance lock for <paramref name="name"/>. Returns null if another copy already holds it,
    /// optionally signaling that copy to bring its window to the front.
    /// </summary>
    public static SingleInstance? TryAcquire(string name, Action onActivate, bool signalExisting = true)
    {
        var mutex = new Mutex(false, $@"Local\{name}", out var isFirst);
        if (!isFirst)
        {
            mutex.Dispose();
            if (signalExisting)
            {
                try
                {
                    using var existing = EventWaitHandle.OpenExisting($@"Local\{name}.Show");
                    existing.Set();
                }
                catch (WaitHandleCannotBeOpenedException)
                {
                    // First copy is still starting or already exiting.
                }
            }
            return null;
        }

        var showEvent = new EventWaitHandle(false, EventResetMode.AutoReset, $@"Local\{name}.Show");
        return new SingleInstance(mutex, showEvent, onActivate);
    }

    public void Dispose()
    {
        _stop.Set();
        _listener.Join();
        _showEvent.Dispose();
        _stop.Dispose();
        _mutex.Dispose();
    }
}
