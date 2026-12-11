using AFKeyboard.Audio;
using NAudio.Wave;

namespace AFKeyboard.Tests;

public sealed class WavTests
{
    [Fact]
    public void A_48kHz_stereo_float_capture_becomes_a_16kHz_mono_16bit_WAV_of_the_same_length()
    {
        // One second of a 440 Hz tone at half volume, as WASAPI shared mode usually delivers it.
        var capture = WaveFormat.CreateIeeeFloatWaveFormat(48000, 2);
        var samples = Enumerable.Range(0, 48000)
            .SelectMany(i => Enumerable.Repeat((float)(0.5 * Math.Sin(2 * Math.PI * 440 * i / 48000)), 2))
            .ToArray();
        var raw = new byte[samples.Length * sizeof(float)];
        Buffer.BlockCopy(samples, 0, raw, 0, raw.Length);

        var wav = Wav.To16kMono(raw, capture);

        using var reader = new WaveFileReader(new MemoryStream(wav));
        Assert.Equal(new WaveFormat(16000, 16, 1), reader.WaveFormat);
        Assert.InRange(reader.TotalTime.TotalSeconds, 0.95, 1.0);
        var pcm = new byte[reader.Length];
        reader.ReadExactly(pcm);
        var peak = Enumerable.Range(0, pcm.Length / 2).Max(i => Math.Abs((int)BitConverter.ToInt16(pcm, i * 2)));
        Assert.InRange(peak, 0.45 * short.MaxValue, 0.55 * short.MaxValue);
    }
}
