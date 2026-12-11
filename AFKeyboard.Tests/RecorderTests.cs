using AFKeyboard.Audio;
using NAudio.Wave;

namespace AFKeyboard.Tests;

public sealed class RecorderTests
{
    private static byte[] Floats(params float[] samples)
    {
        var raw = new byte[samples.Length * sizeof(float)];
        Buffer.BlockCopy(samples, 0, raw, 0, raw.Length);
        return raw;
    }

    [Fact]
    public void The_mic_level_is_the_peak_of_a_captured_buffer()
    {
        var format = WaveFormat.CreateIeeeFloatWaveFormat(48000, 2);

        Assert.Equal(0.5f, Recorder.Peak(Floats(0.1f, -0.5f, 0.2f, 0.3f), 16, format), 3);
    }

    [Fact]
    public void A_muted_mic_has_no_level()
    {
        var format = WaveFormat.CreateIeeeFloatWaveFormat(48000, 2);

        Assert.Equal(0f, Recorder.Peak(Floats(0, 0, 0, 0), 16, format));
    }
}
