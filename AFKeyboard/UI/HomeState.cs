using AFKeyboard.Trigger;

namespace AFKeyboard.UI;

public enum HomeKind { Ready, Listening, MissingKeys }

/// <summary>
/// Pure view state for the Home page: maps API-key readiness, Trigger state and physical key press
/// to the copy, keycap depression and orange listening LED state.
/// </summary>
public sealed record HomeState(
    HomeKind Kind,
    bool IsListening,
    bool IsKeyPressed,
    string KeyLabel,
    string Heading,
    string Subtitle,
    string? StatusBadge)
{
    public static HomeState From(bool hasKeys, TriggerState triggerState, bool isKeyPressed, string triggerLabel)
    {
        if (!hasKeys)
        {
            return new HomeState(
                Kind: HomeKind.MissingKeys,
                IsListening: false,
                IsKeyPressed: isKeyPressed,
                KeyLabel: triggerLabel,
                Heading: "Add your API keys to start",
                Subtitle: "AFKeyboard needs your Deepgram and Groq keys before it can listen.",
                StatusBadge: null);
        }

        var isListening = triggerState is TriggerState.Held or TriggerState.WaitingForSecondTap or TriggerState.HandsFree;
        if (isListening)
        {
            var isHandsFree = triggerState == TriggerState.HandsFree;
            return new HomeState(
                Kind: HomeKind.Listening,
                IsListening: true,
                IsKeyPressed: isKeyPressed,
                KeyLabel: triggerLabel,
                Heading: "Listening...",
                Subtitle: isHandsFree
                    ? "Tap to finish, or press Esc to cancel."
                    : "Let go when you're done, or press Esc to cancel.",
                StatusBadge: isHandsFree
                    ? "Hands-free · Orange LED lights only while listening"
                    : "Orange LED lights only while listening");
        }

        return new HomeState(
            Kind: HomeKind.Ready,
            IsListening: false,
            IsKeyPressed: isKeyPressed,
            KeyLabel: triggerLabel,
            Heading: "Hold it. Talk. Let go.",
            Subtitle: "Your words appear where your cursor is.",
            StatusBadge: "Double-tap for Hands-free · Ready");
    }
}
