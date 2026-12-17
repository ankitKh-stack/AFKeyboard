namespace AFKeyboard.UI;

public enum SetupStep { Keys, Microphone, TriggerKey, Vocabulary, Practice }

/// <summary>What each first-run setup step offers: its heading and buttons. A null SkipLabel means it can't be skipped.</summary>
public sealed record SetupPage(string Heading, string PrimaryLabel, string? SkipLabel, bool CanGoBack = true)
{
    public static SetupPage For(SetupStep step) => step switch
    {
        SetupStep.Keys => new("Connect your two API keys", "Check keys & Continue", null, CanGoBack: false),
        SetupStep.Microphone => new("Check your microphone", "Continue", "Skip for now"),
        SetupStep.TriggerKey => new("Choose your Trigger key", "Continue", "Skip"),
        SetupStep.Vocabulary => new("Add a few words you use often", "Save & Continue", "Skip for now"),
        SetupStep.Practice => new("Try a practice Dictation", "Finish Setup", null),
        _ => throw new ArgumentOutOfRangeException(nameof(step), step, null),
    };
}
