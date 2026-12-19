using AFKeyboard.Settings;
using Windows.ApplicationModel;

namespace AFKeyboard.Tests;

public sealed class StartAtSignInTests
{
    [Theory]
    [InlineData(StartupTaskState.Enabled, true)]
    [InlineData(StartupTaskState.Disabled, false)]
    public void A_choice_made_in_the_app_can_be_changed_there(StartupTaskState state, bool isOn)
    {
        var display = StartAtSignInDisplay.From(state);

        Assert.Equal(isOn, display.IsOn);
        Assert.True(display.CanChange);
        Assert.False(display.LinkToWindowsSettings);
    }

    [Fact]
    public void Turned_off_in_Windows_says_so_and_can_only_be_changed_there()
    {
        var display = StartAtSignInDisplay.From(StartupTaskState.DisabledByUser);

        Assert.False(display.IsOn);
        Assert.False(display.CanChange);
        Assert.Equal("Turned off in Windows Startup Apps.", display.Text);
        Assert.True(display.LinkToWindowsSettings);
    }

    [Theory]
    [InlineData(StartupTaskState.EnabledByPolicy, true)]
    [InlineData(StartupTaskState.DisabledByPolicy, false)]
    public void Set_by_an_organisation_cannot_be_changed_by_the_user(StartupTaskState state, bool isOn)
    {
        var display = StartAtSignInDisplay.From(state);

        Assert.Equal(isOn, display.IsOn);
        Assert.False(display.CanChange);
        Assert.False(display.LinkToWindowsSettings);
        Assert.Equal("Managed by your organisation.", display.Text);
    }
}
