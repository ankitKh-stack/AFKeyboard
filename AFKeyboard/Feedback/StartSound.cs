using System.Media;
using NAudio.Wave;

namespace AFKeyboard.Feedback;

/// <summary>The quiet tick played when recording starts (spec §7); there is no stop sound.</summary>
public static class StartSound
{
    private static readonly SoundPlayer Player = new(new MemoryStream(Tone()));

    public static void Play() => Player.Play(); // asynchronous: returns at once

    // 70 ms of 880 Hz at 15% volume with a short fade in and out so it doesn't click.
    private static byte[] Tone()
    {
        var format = new WaveFormat(44100, 16, 1);
        var count = format.SampleRate * 70 / 1000;
        var fade = format.SampleRate * 10 / 1000;
        var output = new MemoryStream();
        using (var writer = new WaveFileWriter(output, format))
            for (var i = 0; i < count; i++)
            {
                var envelope = Math.Min(1.0, Math.Min(i, count - 1 - i) / (double)fade);
                writer.WriteSample((float)(0.15 * envelope * Math.Sin(2 * Math.PI * 880 * i / format.SampleRate)));
            }
        return output.ToArray();
    }
}
