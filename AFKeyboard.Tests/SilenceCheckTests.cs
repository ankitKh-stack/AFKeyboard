using AFKeyboard.Audio;

namespace AFKeyboard.Tests;

public sealed class SilenceCheckTests
{
    private static byte[] Fixture(string name) => File.ReadAllBytes(Path.Combine(AppContext.BaseDirectory, "Fixtures", name));

    [Theory]
    [InlineData("silence.wav")]
    [InlineData("muted.wav")]
    public void Audio_with_no_sound_is_not_uploaded(string fixture)
    {
        Assert.False(SilenceCheck.HasSound(Fixture(fixture)));
    }

    [Fact]
    public void Quiet_speech_is_uploaded()
    {
        Assert.True(SilenceCheck.HasSound(Fixture("quiet-speech.wav")));
    }
}
