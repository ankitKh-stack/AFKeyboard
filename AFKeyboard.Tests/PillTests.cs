using AFKeyboard.Feedback;

namespace AFKeyboard.Tests;

public sealed class PillTests
{
    [Theory]
    [InlineData(0, null)]
    [InlineData(109_999, null)]
    [InlineData(110_000, 10)]
    [InlineData(110_001, 10)]
    [InlineData(119_001, 1)]
    public void The_countdown_shows_the_seconds_left_over_the_last_10_s_before_the_2_minute_cap(long elapsedMs, int? secondsLeft)
    {
        Assert.Equal(secondsLeft, Pill.SecondsLeft(recordingStartedAt: 5000, now: 5000 + elapsedMs));
    }
}
