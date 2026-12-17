using System.Media;
using NAudio.Wave;

namespace AFKeyboard.Feedback;

/// <summary>The short, quiet tactile chime when listening starts and the soft low double-tap when a Dictation fails; there is no stop sound.</summary>
public static class Sounds
{
    private const int SampleRate = 44100;

    private static readonly SoundPlayer Start = new(new MemoryStream(BuildStartChime()));
    private static readonly SoundPlayer Error = new(new MemoryStream(BuildErrorTone()));

    // Play is asynchronous: it returns at once.
    public static void PlayStart() => Start.Play();
    public static void PlayError() => Error.Play();

    // Soft 55 ms warm keycap micro-chime (D5 + subtle 2nd harmonic, fast attack, smooth exponential decay, ~11% peak).
    private static byte[] BuildStartChime()
    {
        var samples = new float[SampleRate * 55 / 1000];
        AddChimeNote(samples, offsetMs: 0, durationMs: 55, hz: 587.33, peak: 0.10, harmonic2: 0.22, decayMs: 18);
        return EncodeWav(samples);
    }

    // Short 155 ms soft low descending two-tap (E4 -> C4, warm decay, ~10% peak) — unmistakable from start, never harsh.
    private static byte[] BuildErrorTone()
    {
        var samples = new float[SampleRate * 155 / 1000];
        AddChimeNote(samples, offsetMs: 0, durationMs: 65, hz: 329.63, peak: 0.10, harmonic2: 0.15, decayMs: 26);
        AddChimeNote(samples, offsetMs: 80, durationMs: 75, hz: 261.63, peak: 0.10, harmonic2: 0.15, decayMs: 30);
        return EncodeWav(samples);
    }

    private static void AddChimeNote(float[] buffer, int offsetMs, int durationMs, double hz, double peak, double harmonic2, double decayMs)
    {
        var start = SampleRate * offsetMs / 1000;
        var count = Math.Min(SampleRate * durationMs / 1000, buffer.Length - start);
        var attack = Math.Max(1, SampleRate * 4 / 1000);
        var release = Math.Max(1, SampleRate * 8 / 1000);
        var decaySamples = SampleRate * decayMs / 1000.0;
        var scale = peak / (1.0 + harmonic2);

        for (var i = 0; i < count; i++)
        {
            var fadeIn = Math.Min(1.0, i / (double)attack);
            var fadeOut = Math.Min(1.0, (count - 1 - i) / (double)release);
            var decay = Math.Exp(-i / decaySamples);
            var env = fadeIn * fadeOut * decay;
            var phase = 2.0 * Math.PI * hz * i / SampleRate;
            var wave = Math.Sin(phase) + harmonic2 * Math.Sin(2.0 * phase);
            buffer[start + i] += (float)(scale * env * wave);
        }
    }

    private static byte[] EncodeWav(float[] samples)
    {
        var output = new MemoryStream();
        using (var writer = new WaveFileWriter(output, new WaveFormat(SampleRate, 16, 1)))
            foreach (var sample in samples)
                writer.WriteSample(Math.Clamp(sample, -1f, 1f));
        return output.ToArray();
    }
}
