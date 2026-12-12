using NAudio.Wave;

namespace AFKeyboard.Audio;

/// <summary>Spec §4: a recording whose peak never rises above the threshold is never uploaded, so silence can't become invented text.</summary>
public static class SilenceCheck
{
    /// <summary>
    /// About -46 dBFS. Tuned on the user's mic: pauses peak at 0.00003-0.0004, normal Dictations at 0.18-0.35,
    /// so this sits over 10x above the room and well below soft speech.
    /// </summary>
    private const float Threshold = 0.005f;

    /// <summary>Whether a WAV's peak level rises above the silence threshold.</summary>
    public static bool HasSound(byte[] wav)
    {
        using var reader = new WaveFileReader(new MemoryStream(wav));
        var samples = reader.ToSampleProvider();
        var buffer = new float[4096];
        int n;
        while ((n = samples.Read(buffer)) > 0)
            for (var i = 0; i < n; i++)
                if (Math.Abs(buffer[i]) > Threshold) return true;
        return false;
    }
}
