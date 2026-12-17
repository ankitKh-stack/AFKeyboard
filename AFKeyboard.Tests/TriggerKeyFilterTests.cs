using AFKeyboard.Trigger;

namespace AFKeyboard.Tests;

public sealed class TriggerKeyFilterTests
{
    private const uint VkRightAlt = 0xA5;
    private const uint VkRightCtrl = 0xA3;
    private const uint VkEscape = 0x1B;

    [Fact]
    public void Right_Alt_is_swallowed_and_Right_Ctrl_passes_through_when_Right_Alt_is_chosen()
    {
        var filter = new TriggerKeyFilter(TriggerKey.RightAlt);

        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyDown), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: true, null), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false)); // auto-repeat
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyUp), filter.Process(VkRightAlt, isDown: false, isUp: true, isInjected: false, swallowEsc: false));

        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkRightCtrl, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkRightCtrl, isDown: false, isUp: true, isInjected: false, swallowEsc: false));
    }

    [Fact]
    public void Switching_to_Right_Ctrl_applies_immediately_and_lets_Right_Alt_pass_through()
    {
        var filter = new TriggerKeyFilter(TriggerKey.RightAlt);

        filter.SetTriggerKey(TriggerKey.RightCtrl);

        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkRightAlt, isDown: false, isUp: true, isInjected: false, swallowEsc: false));

        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyDown), filter.Process(VkRightCtrl, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyUp), filter.Process(VkRightCtrl, isDown: false, isUp: true, isInjected: false, swallowEsc: false));
    }

    [Fact]
    public void Switching_while_the_old_key_is_held_swallows_its_release_without_getting_stuck()
    {
        var filter = new TriggerKeyFilter(TriggerKey.RightAlt);
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyDown), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false));

        filter.SetTriggerKey(TriggerKey.RightCtrl);

        // Repeats and release of the old key are still swallowed so the foreground app doesn't see a stray key-up,
        // and no stale KeyUp is emitted for the new Trigger.
        Assert.Equal(new KeyDecision(Swallow: true, null), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: true, null), filter.Process(VkRightAlt, isDown: false, isUp: true, isInjected: false, swallowEsc: false));

        // After release, the old key passes through normally again.
        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false));

        // And the new Trigger key works immediately.
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyDown), filter.Process(VkRightCtrl, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyUp), filter.Process(VkRightCtrl, isDown: false, isUp: true, isInjected: false, swallowEsc: false));
    }

    [Fact]
    public void Pressing_the_new_key_before_releasing_the_old_key_still_swallows_the_old_keys_release()
    {
        var filter = new TriggerKeyFilter(TriggerKey.RightAlt);
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyDown), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: false, swallowEsc: false));

        filter.SetTriggerKey(TriggerKey.RightCtrl);

        // Press the new key while the old key is still held.
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyDown), filter.Process(VkRightCtrl, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        // Releasing the old key is still swallowed with no event.
        Assert.Equal(new KeyDecision(Swallow: true, null), filter.Process(VkRightAlt, isDown: false, isUp: true, isInjected: false, swallowEsc: false));
        // Releasing the new key emits KeyUp as expected.
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.KeyUp), filter.Process(VkRightCtrl, isDown: false, isUp: true, isInjected: false, swallowEsc: false));
    }

    [Fact]
    public void Injected_keys_pass_through_and_Esc_is_swallowed_only_while_active()
    {
        var filter = new TriggerKeyFilter(TriggerKey.RightAlt);

        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkRightAlt, isDown: true, isUp: false, isInjected: true, swallowEsc: true));
        Assert.Equal(new KeyDecision(Swallow: false, null), filter.Process(VkEscape, isDown: true, isUp: false, isInjected: false, swallowEsc: false));
        Assert.Equal(new KeyDecision(Swallow: true, TriggerEvent.Esc), filter.Process(VkEscape, isDown: true, isUp: false, isInjected: false, swallowEsc: true));
        Assert.Equal(new KeyDecision(Swallow: true, null), filter.Process(VkEscape, isDown: false, isUp: true, isInjected: false, swallowEsc: false));
    }
}
