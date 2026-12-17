namespace AFKeyboard.Trigger;

public enum TriggerKey
{
    RightAlt,
    RightCtrl,
}

public static class TriggerKeyExtensions
{
    private const uint VK_RCONTROL = 0xA3;
    private const uint VK_RMENU = 0xA5;

    public static uint VirtualKeyCode(this TriggerKey key) => key switch
    {
        TriggerKey.RightAlt => VK_RMENU,
        TriggerKey.RightCtrl => VK_RCONTROL,
        _ => throw new ArgumentOutOfRangeException(nameof(key), key, null),
    };

    public static string Label(this TriggerKey key) => key switch
    {
        TriggerKey.RightAlt => "Right Alt",
        TriggerKey.RightCtrl => "Right Ctrl",
        _ => throw new ArgumentOutOfRangeException(nameof(key), key, null),
    };
}
