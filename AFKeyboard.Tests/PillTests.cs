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

    [Fact]
    public void Level_to_bar_maps_silence_to_zero_and_clamps_full_scale_to_one()
    {
        Assert.Equal(0f, Pill.LevelToBar(0f));
        Assert.Equal(0f, Pill.LevelToBar(-0.1f));
        Assert.Equal(1f, Pill.LevelToBar(1f));
        Assert.Equal(1f, Pill.LevelToBar(2f));
        Assert.InRange(Pill.LevelToBar(0.1f), 0.55f, 0.65f); // -20 dB => 0.6
    }

    [Theory]
    [InlineData("Copied, press Ctrl+V", PillMessageIcon.Clipboard)]
    [InlineData("Copied, window changed", PillMessageIcon.Clipboard)]
    [InlineData("Not cleaned", PillMessageIcon.Info)]
    public void Note_messages_pick_clipboard_or_info_icon(string text, PillMessageIcon expected)
    {
        Assert.Equal(expected, Pill.NoteIconFor(text));
    }
}
