using AFKeyboard.Trigger;
using static AFKeyboard.Trigger.TriggerAction;
using static AFKeyboard.Trigger.TriggerEvent;

namespace AFKeyboard.Tests;

public sealed class TriggerMachineTests
{
    private readonly TriggerMachine _machine = new();

    private TriggerAction[] At(long ms, TriggerEvent e) => [.. _machine.Handle(e, ms)];

    [Fact]
    public void A_short_tap_with_no_second_tap_is_discarded_after_400_ms()
    {
        Assert.Equal([StartRecording], At(0, KeyDown));
        Assert.Empty(At(200, KeyUp));
        Assert.Empty(At(599, Tick));
        Assert.Equal([Discard], At(600, Tick));
        Assert.False(_machine.IsActive);
    }

    [Fact]
    public void Holding_for_300_ms_or_more_processes_on_release()
    {
        At(0, KeyDown);
        Assert.Equal([Process], At(300, KeyUp));
        Assert.Equal(TriggerState.Processing, _machine.State);
    }

    [Fact]
    public void A_double_tap_within_400_ms_locks_Hands_free_and_a_single_tap_ends_it_and_processes()
    {
        At(0, KeyDown);
        At(100, KeyUp);
        Assert.Empty(At(450, KeyDown)); // second tap 350 ms after the first release
        Assert.Empty(At(550, KeyUp));
        Assert.Empty(At(60_000, Tick));
        Assert.Equal(TriggerState.HandsFree, _machine.State);
        Assert.Equal([Process], At(70_000, KeyDown));
        Assert.Empty(At(70_100, KeyUp));
        Assert.Equal(TriggerState.Processing, _machine.State);
    }

    [Fact]
    public void Hands_free_stops_and_processes_by_itself_at_2_minutes()
    {
        At(0, KeyDown);
        At(100, KeyUp);
        At(200, KeyDown);
        At(300, KeyUp);
        Assert.Empty(At(119_999, Tick));
        Assert.Equal([Process], At(120_000, Tick));
    }

    [Fact]
    public void A_press_after_the_400_ms_window_discards_the_tap_and_starts_a_new_recording()
    {
        At(0, KeyDown);
        At(100, KeyUp);
        Assert.Equal([Discard, StartRecording], At(500, KeyDown));
        Assert.Equal(TriggerState.Held, _machine.State);
    }

    [Fact]
    public void Esc_while_recording_discards_the_audio()
    {
        At(0, KeyDown);
        Assert.Equal([Discard], At(1000, Esc));
        Assert.False(_machine.IsActive);
        Assert.Empty(At(1500, KeyUp)); // releasing the Trigger afterwards does nothing
        Assert.False(_machine.IsActive);
    }

    [Fact]
    public void Esc_in_Hands_free_discards_the_audio()
    {
        At(0, KeyDown);
        At(100, KeyUp);
        At(200, KeyDown);
        Assert.Equal([Discard], At(5000, Esc));
        Assert.False(_machine.IsActive);
    }

    [Fact]
    public void Esc_while_waiting_for_a_second_tap_discards_the_audio()
    {
        At(0, KeyDown);
        At(100, KeyUp);
        Assert.Equal([Discard], At(200, Esc));
        Assert.False(_machine.IsActive);
    }

    [Fact]
    public void A_held_Trigger_also_stops_and_processes_at_2_minutes()
    {
        At(0, KeyDown);
        Assert.Equal([Process], At(120_000, Tick));
        Assert.Empty(At(130_000, KeyUp));
    }

    [Fact]
    public void Esc_while_processing_cancels_so_nothing_is_inserted()
    {
        At(0, KeyDown);
        At(500, KeyUp);
        Assert.Equal([Cancel], At(800, Esc));
        Assert.False(_machine.IsActive);
    }

    [Fact]
    public void Esc_with_no_Dictation_active_does_nothing_so_the_host_lets_it_through()
    {
        Assert.False(_machine.IsActive); // the hook swallows Esc only while IsActive
        Assert.Empty(At(0, Esc));
    }

    [Fact]
    public void A_Trigger_while_processing_is_ignored()
    {
        At(0, KeyDown);
        At(500, KeyUp);
        Assert.Empty(At(600, KeyDown));
        Assert.Empty(At(1500, KeyUp));
        Assert.Empty(At(2000, Finished));
        Assert.False(_machine.IsActive);
        Assert.Equal([StartRecording], At(2100, KeyDown));
    }

    [Fact]
    public void A_retry_processes_the_kept_audio_without_recording_and_Esc_cancels_it()
    {
        Assert.Equal([Reprocess], At(0, Retry));
        Assert.Equal(TriggerState.Processing, _machine.State);
        Assert.Equal([Cancel], At(100, Esc));
        Assert.False(_machine.IsActive);
    }

    [Fact]
    public void A_retry_while_a_Dictation_is_active_is_ignored()
    {
        At(0, KeyDown);
        Assert.Empty(At(100, Retry));
        At(500, KeyUp);
        Assert.Empty(At(600, Retry));
        Assert.Equal(TriggerState.Processing, _machine.State);
    }
}
