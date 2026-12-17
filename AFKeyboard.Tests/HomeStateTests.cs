using AFKeyboard.Trigger;
using AFKeyboard.UI;

namespace AFKeyboard.Tests;

public sealed class HomeStateTests
{
    [Fact]
    public void Ready_when_keys_are_present_and_idle()
    {
        var state = HomeState.From(hasKeys: true, TriggerState.Idle, isKeyPressed: false, "Right Alt");

        Assert.Equal(HomeKind.Ready, state.Kind);
        Assert.False(state.IsListening);
        Assert.False(state.IsKeyPressed);
        Assert.Equal("Right Alt", state.KeyLabel);
        Assert.Equal("Hold it. Talk. Let go.", state.Heading);
        Assert.Equal("Your words appear where your cursor is.", state.Subtitle);
        Assert.Equal("Double-tap for Hands-free · Ready", state.StatusBadge);
    }

    [Fact]
    public void Listening_and_depressed_while_Trigger_is_held()
    {
        var state = HomeState.From(hasKeys: true, TriggerState.Held, isKeyPressed: true, "Right Alt");

        Assert.Equal(HomeKind.Listening, state.Kind);
        Assert.True(state.IsListening);
        Assert.True(state.IsKeyPressed);
        Assert.Equal("Listening...", state.Heading);
        Assert.Equal("Let go when you're done, or press Esc to cancel.", state.Subtitle);
    }

    [Fact]
    public void Hands_free_keeps_orange_listening_even_after_key_is_released()
    {
        var state = HomeState.From(hasKeys: true, TriggerState.HandsFree, isKeyPressed: false, "Right Alt");

        Assert.Equal(HomeKind.Listening, state.Kind);
        Assert.True(state.IsListening);
        Assert.False(state.IsKeyPressed);
        Assert.Equal("Listening...", state.Heading);
        Assert.Contains("Esc", state.Subtitle);
    }

    [Fact]
    public void Processing_turns_off_orange_listening()
    {
        var state = HomeState.From(hasKeys: true, TriggerState.Processing, isKeyPressed: false, "Right Alt");

        Assert.False(state.IsListening);
        Assert.False(state.IsKeyPressed);
    }

    [Fact]
    public void Missing_keys_explains_whats_wrong_and_never_lights_orange_even_when_key_is_pressed()
    {
        var state = HomeState.From(hasKeys: false, TriggerState.Idle, isKeyPressed: true, "Right Alt");

        Assert.Equal(HomeKind.MissingKeys, state.Kind);
        Assert.False(state.IsListening);
        Assert.True(state.IsKeyPressed);
        Assert.Equal("Add your API keys to start", state.Heading);
        Assert.Equal("AFKeyboard needs your Deepgram and Groq keys before it can listen.", state.Subtitle);
        Assert.Null(state.StatusBadge);
    }

    [Fact]
    public void Key_label_reflects_the_chosen_Trigger_key()
    {
        var state = HomeState.From(hasKeys: true, TriggerState.Idle, isKeyPressed: false, TriggerKey.RightCtrl.Label());

        Assert.Equal("Right Ctrl", state.KeyLabel);
    }
}
