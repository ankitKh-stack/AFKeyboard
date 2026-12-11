using System.Media;
using NAudio.Wave;

namespace AFKeyboard.Feedback;

/// <summary>The quiet tick when recording starts and the low tone when a Dictation fails (spec §7); there is no stop sound.</summary>
public static class Sounds
{
    private static readonly SoundPlayer Start = new(new MemoryStream(Tone(hz: 880, ms: 70)));
    private static readonly SoundPlayer Error = new(new MemoryStream(Tone(hz: 220, ms: 250)));

    // Play is asynchronous: it returns at once.
    public static void PlayStart() => Start.Play();
    public static void PlayError() => Error.Play();

    // A sine at 15% volume with a short fade in and out so it doesn't click.
    private static byte[] Tone(int hz, int ms)
    {
        var format = new WaveFormat(44100, 16, 1);
        var count = format.SampleRate * ms / 1000;
        var fade = format.SampleRate * 10 / 1000;
        var output = new MemoryStream();
        using (var writer = new WaveFileWriter(output, format))
            for (var i = 0; i < count; i++)
            {
                var envelope = Math.Min(1.0, Math.Min(i, count - 1 - i) / (double)fade);
                writer.WriteSample((float)(0.15 * envelope * Math.Sin(2 * Math.PI * hz * i / format.SampleRate)));
            }
        return output.ToArray();
    }
}
