using NAudio.CoreAudioApi;
using NAudio.Wave;

namespace AFKeyboard.Audio;

/// <summary>Records the default mic (WASAPI shared mode) into memory; never to disk.</summary>
public sealed class Recorder
{
#pragma warning disable CS0618 // shortcut: WasapiCapture is obsolete in NAudio 3 but works; move to WasapiRecorder if it is ever removed.
    private WasapiCapture? _capture;
    private TaskCompletionSource<byte[]>? _stopped;
    private volatile float _level;

    /// <summary>Peak of the latest captured buffer, 0 to 1. Stays 0 for a muted or blocked mic.</summary>
    public float Level => _level;

    /// <summary>Starts recording. Never throws: a mic that fails to start surfaces from <see cref="StopAsync"/>.</summary>
    /// <param name="keepAudio">False to only watch <see cref="Level"/>, for any length of time.</param>
    public void Start(bool keepAudio = true)
    {
        var captured = new MemoryStream();
        var stopped = _stopped = new TaskCompletionSource<byte[]>(TaskCreationOptions.RunContinuationsAsynchronously);
        _capture = null;
        _level = 0;
        try
        {
            var capture = _capture = new WasapiCapture();
#pragma warning restore CS0618
            capture.DataAvailable += (_, e) =>
            {
                if (keepAudio) lock (captured) captured.Write(e.Buffer, 0, e.BytesRecorded);
                _level = Peak(e.Buffer, e.BytesRecorded, capture.WaveFormat);
            };
            capture.RecordingStopped += (_, e) =>
            {
                _level = 0; // an unplugged mic must not look like it still hears something
                try
                {
                    if (e.Exception is not null) throw e.Exception;
                    lock (captured) stopped.TrySetResult(Wav.To16kMono(captured.ToArray(), capture.WaveFormat));
                }
                catch (Exception ex) { stopped.TrySetException(ex); }
            };
            capture.StartRecording();
        }
        catch (Exception e) { stopped.TrySetException(e); }
    }

    /// <summary>Stops recording and returns everything captured as a 16 kHz mono 16-bit WAV.</summary>
    public async Task<byte[]> StopAsync()
    {
        var capture = _capture;
        var stopped = _stopped!;
        if (!stopped.Task.IsCompleted) capture?.StopRecording(); // RecordingStopped fires once the last buffer is flushed
        try { return await stopped.Task; }
        finally { capture?.Dispose(); } // not inside RecordingStopped: Dispose there can wait on its own capture thread
    }

    /// <summary>The largest absolute sample in a captured buffer, 0 to 1.</summary>
    public static float Peak(byte[] buffer, int bytes, WaveFormat format)
    {
        var samples = new RawSourceWaveStream(buffer, 0, bytes, format).ToSampleProvider();
        var read = new float[bytes / format.BlockAlign * format.Channels];
        var n = samples.Read(read);
        var peak = 0f;
        for (var i = 0; i < n; i++) peak = Math.Max(peak, Math.Abs(read[i]));
        return peak;
    }
}
