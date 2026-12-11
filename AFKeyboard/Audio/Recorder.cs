using NAudio.CoreAudioApi;

namespace AFKeyboard.Audio;

/// <summary>Records the default mic (WASAPI shared mode) into memory; never to disk.</summary>
public sealed class Recorder
{
#pragma warning disable CS0618 // shortcut: WasapiCapture is obsolete in NAudio 3 but works; move to WasapiRecorder if it is ever removed.
    private WasapiCapture? _capture;
    private TaskCompletionSource<byte[]>? _stopped;

    public void Start()
    {
        var captured = new MemoryStream();
        var stopped = _stopped = new TaskCompletionSource<byte[]>(TaskCreationOptions.RunContinuationsAsynchronously);
        var capture = _capture = new WasapiCapture();
#pragma warning restore CS0618
        capture.DataAvailable += (_, e) => { lock (captured) captured.Write(e.Buffer, 0, e.BytesRecorded); };
        capture.RecordingStopped += (_, e) =>
        {
            try
            {
                if (e.Exception is not null) throw e.Exception;
                lock (captured) stopped.TrySetResult(Wav.To16kMono(captured.ToArray(), capture.WaveFormat));
            }
            catch (Exception ex) { stopped.TrySetException(ex); }
        };
        capture.StartRecording();
    }

    /// <summary>Stops recording and returns everything captured as a 16 kHz mono 16-bit WAV.</summary>
    public async Task<byte[]> StopAsync()
    {
        var capture = _capture!;
        capture.StopRecording(); // RecordingStopped fires once the last buffer is flushed
        try { return await _stopped!.Task; }
        finally { capture.Dispose(); } // not inside RecordingStopped: Dispose there can wait on its own capture thread
    }
}
