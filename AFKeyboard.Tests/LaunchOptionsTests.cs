namespace AFKeyboard.Tests;

public sealed class LaunchOptionsTests
{
    [Fact]
    public void Launching_with_no_arguments_opens_the_window()
    {
        var options = LaunchOptions.Parse([]);
        Assert.False(options.StartInTray);
    }

    [Theory]
    [InlineData("--startup")]
    [InlineData("--STARTUP")]
    public void Launching_at_sign_in_starts_in_the_tray_only(string arg)
    {
        var options = LaunchOptions.Parse([arg]);
        Assert.True(options.StartInTray);
    }

    [Fact]
    public void Unrelated_arguments_still_open_the_window()
    {
        var options = LaunchOptions.Parse(["--other", "value"]);
        Assert.False(options.StartInTray);
    }
}
