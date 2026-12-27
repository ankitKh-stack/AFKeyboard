using AFKeyboard.Trigger;

namespace AFKeyboard.Tests;

public sealed class KeyboardHookTests
{
    private const uint VkRightAlt = 0xA5;

    [Fact]
    public void A_double_tap_starts_Hands_free_even_when_the_microphone_is_slow_to_start()
    {
        // Each tap just under 300 ms, the second just under 400 ms after the first release.
        Assert.Equal(TriggerState.HandsFree, StateAfterLateKeys((0, true), (299, false), (698, true), (997, false)));
    }

    [Fact]
    public void A_hold_is_processed_on_release_even_when_the_microphone_is_slow_to_start()
    {
        Assert.Equal(TriggerState.Processing, StateAfterLateKeys((0, true), (300, false)));
    }

    /// <summary>Presses all the keys before the UI thread handles any, then blocks that thread as a slow mic start does.</summary>
    private static TriggerState StateAfterLateKeys(params (long At, bool IsDown)[] keys)
    {
        var machine = new TriggerMachine();
        var ui = new QueuedContext();
        var previous = SynchronizationContext.Current;
        SynchronizationContext.SetSynchronizationContext(ui);
        try
        {
            using var hook = new KeyboardHook((e, at) =>
            {
                // The slow mic. It only matters if a time is read here instead of when the key moved, which is the bug this catches.
                if (machine.Handle(e, at).Contains(TriggerAction.StartRecording)) Thread.Sleep(350);
            });
            foreach (var (at, isDown) in keys)
                hook.Process(VkRightAlt, isDown, isUp: !isDown, isInjected: false, at);
            while (ui.Posted.TryDequeue(out var handle)) handle();
        }
        finally { SynchronizationContext.SetSynchronizationContext(previous); }
        return machine.State;
    }

    private sealed class QueuedContext : SynchronizationContext
    {
        public Queue<Action> Posted { get; } = new();
        public override void Post(SendOrPostCallback callback, object? state) => Posted.Enqueue(() => callback(state));
    }
}
