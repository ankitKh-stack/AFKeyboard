using AFKeyboard.UI;

namespace AFKeyboard.Tests;

public sealed class SetupPageTests
{
    [Fact]
    public void Steps_run_from_keys_to_the_practice_Dictation() =>
        Assert.Equal(
            [SetupStep.Keys, SetupStep.Microphone, SetupStep.TriggerKey, SetupStep.Vocabulary, SetupStep.Practice],
            Enum.GetValues<SetupStep>());

    [Fact]
    public void Keys_cannot_be_skipped()
    {
        var page = SetupPage.For(SetupStep.Keys);

        Assert.Null(page.SkipLabel);
        Assert.False(page.CanGoBack);
        Assert.Equal("Check keys & Continue", page.PrimaryLabel);
    }

    [Theory]
    [InlineData(SetupStep.Microphone)]
    [InlineData(SetupStep.TriggerKey)]
    [InlineData(SetupStep.Vocabulary)]
    public void Every_step_between_the_keys_and_the_practice_can_be_skipped(SetupStep step)
    {
        var page = SetupPage.For(step);

        Assert.NotNull(page.SkipLabel);
        Assert.True(page.CanGoBack);
    }

    [Fact]
    public void The_practice_Dictation_finishes_setup()
    {
        var page = SetupPage.For(SetupStep.Practice);

        Assert.Null(page.SkipLabel);
        Assert.Equal("Finish Setup", page.PrimaryLabel);
    }
}
