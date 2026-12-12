namespace AFKeyboard.Trigger;

/// <summary>
/// Finished: the host's processing of the Dictation ended (inserted, failed or cancelled).
/// Retry: the user asked to process the last failed Dictation's audio again.
/// </summary>
public enum TriggerEvent { KeyDown, KeyUp, Esc, Tick, Finished, Retry }

public enum TriggerAction { StartRecording, Discard, Process, Cancel, Reprocess }

public enum TriggerState { Idle, Held, WaitingForSecondTap, HandsFree, Processing }

/// <summary>
/// The Trigger rules (spec §3) as pure logic: events with timestamps in, actions out. Time is passed in,
/// never read from the clock; the host sends Tick regularly so timeouts fire.
/// </summary>
public sealed class TriggerMachine
{
    public const long ShortTapMs = 300, SecondTapMs = 400, MaxRecordingMs = 120_000;

    public TriggerState State { get; private set; }
    public bool IsActive => State != TriggerState.Idle;

    /// <summary>When the current recording started; the pill counts down to the cap from here.</summary>
    public long RecordingStartedAt { get; private set; }

    private long _releasedAt;

    public IReadOnlyList<TriggerAction> Handle(TriggerEvent e, long now)
    {
        var actions = new List<TriggerAction>();
        if (State == TriggerState.WaitingForSecondTap && now - _releasedAt >= SecondTapMs)
        {
            actions.Add(TriggerAction.Discard);
            State = TriggerState.Idle;
        }
        // The cap applies to a held Trigger too, so a stuck key can't record forever.
        if (State is TriggerState.Held or TriggerState.HandsFree && now - RecordingStartedAt >= MaxRecordingMs)
        {
            actions.Add(TriggerAction.Process);
            State = TriggerState.Processing;
        }

        switch (State, e)
        {
            case (TriggerState.Idle, TriggerEvent.KeyDown):
                State = TriggerState.Held;
                RecordingStartedAt = now;
                actions.Add(TriggerAction.StartRecording);
                break;
            case (TriggerState.Idle, TriggerEvent.Retry):
                State = TriggerState.Processing;
                actions.Add(TriggerAction.Reprocess);
                break;
            case (TriggerState.Held, TriggerEvent.KeyUp) when now - RecordingStartedAt >= ShortTapMs:
                State = TriggerState.Processing;
                actions.Add(TriggerAction.Process);
                break;
            case (TriggerState.Held, TriggerEvent.KeyUp):
                _releasedAt = now;
                State = TriggerState.WaitingForSecondTap;
                break;
            case (TriggerState.WaitingForSecondTap, TriggerEvent.KeyDown):
                State = TriggerState.HandsFree; // the locking tap's key-up arrives in HandsFree and is ignored
                break;
            case (TriggerState.HandsFree, TriggerEvent.KeyDown):
                State = TriggerState.Processing;
                actions.Add(TriggerAction.Process);
                break;
            case (TriggerState.Held or TriggerState.WaitingForSecondTap or TriggerState.HandsFree, TriggerEvent.Esc):
                State = TriggerState.Idle;
                actions.Add(TriggerAction.Discard);
                break;
            case (TriggerState.Processing, TriggerEvent.Esc):
                State = TriggerState.Idle;
                actions.Add(TriggerAction.Cancel);
                break;
            case (TriggerState.Processing, TriggerEvent.Finished):
                State = TriggerState.Idle;
                break;
        }
        return actions;
    }
}
