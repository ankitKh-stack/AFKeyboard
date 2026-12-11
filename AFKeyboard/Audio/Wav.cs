using NAudio.Wave;
using NAudio.Wave.SampleProviders;

namespace AFKeyboard.Audio;

public static class Wav
{
    public static readonly WaveFormat Speech = new(16000, 16, 1);

    /// <summary>Converts captured audio in the device's format to the 16 kHz mono 16-bit WAV the Pipeline takes.</summary>
    public static byte[] To16kMono(byte[] captured, WaveFormat format)
    {
        ISampleProvider samples = new RawSourceWaveStream(captured, 0, captured.Length, format).ToSampleProvider();
        samples = samples.WaveFormat.Channels switch
        {
            1 => samples,
            2 => new StereoToMonoSampleProvider(samples),
            // shortcut: shared-mode mics are mono or stereo; down-mix more channels if a mic ever needs it.
            var n => throw new NotSupportedException($"{n}-channel microphones are not supported"),
        };
        if (samples.WaveFormat.SampleRate != Speech.SampleRate)
            samples = new WdlResamplingSampleProvider(samples, Speech.SampleRate);

        var output = new MemoryStream();
        WaveFileWriter.WriteWavFileToStream(output, new SampleToWaveProvider16(samples));
        return output.ToArray();
    }
}
