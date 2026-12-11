using System.Diagnostics;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using AFKeyboard.Settings;

namespace AFKeyboard.Pipeline;

public enum PipelineFailure { NoConnection, ServiceError, BadApiKey, NothingHeard }

/// <summary>With no Failure, a null CleanedText means only cleanup failed: the Raw Transcript is still good to insert.</summary>
public sealed record PipelineResult(string RawTranscript, string? CleanedText, PipelineFailure? Failure = null);

/// <summary>WAV in, Cleaned Text or a failure out. The only code that knows Deepgram and Groq exist.</summary>
public sealed class DictationPipeline(HttpClient http, ApiKeys keys)
{
    private static readonly TimeSpan CallTimeout = TimeSpan.FromSeconds(5);

    private static readonly string CleanupPrompt = ReadResource("cleanup-prompt.txt");

    private static readonly string ListenUrl = "https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en"
        + string.Concat(ReadResource("keyterms.txt")
            .Split('\n', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries)
            .Select(term => "&keyterm=" + Uri.EscapeDataString(term)));

    /// <summary>Provider failures come back in the result; only cancelling <paramref name="ct"/> throws.</summary>
    public async Task<PipelineResult> RunAsync(byte[] wav, CancellationToken ct)
    {
        string raw;
        try { raw = await TranscribeAsync(wav, ct); }
        catch (Exception e) when (!ct.IsCancellationRequested)
        {
            Trace.WriteLine($"AFKeyboard: speech-to-text failed: {e}");
            return new PipelineResult("", null, e switch
            {
                HttpRequestException { StatusCode: HttpStatusCode.Unauthorized } => PipelineFailure.BadApiKey,
                HttpRequestException { StatusCode: null } or OperationCanceledException => PipelineFailure.NoConnection, // unreachable or timed out
                _ => PipelineFailure.ServiceError,
            });
        }
        if (string.IsNullOrWhiteSpace(raw)) return new PipelineResult(raw, null, PipelineFailure.NothingHeard);

        try
        {
            var cleaned = await CleanUpAsync(raw, ct);
            return new PipelineResult(raw, cleaned, cleaned == "" ? PipelineFailure.NothingHeard : null);
        }
        catch (Exception e) when (!ct.IsCancellationRequested)
        {
            Trace.WriteLine($"AFKeyboard: cleanup failed: {e}");
            return new PipelineResult(raw, null);
        }
    }

    private async Task<string> TranscribeAsync(byte[] wav, CancellationToken ct)
    {
        var json = await SendAsync(() => TranscribeRequest(wav), ct);
        return json.GetProperty("results").GetProperty("channels")[0].GetProperty("alternatives")[0].GetProperty("transcript").GetString()!;
    }

    private HttpRequestMessage TranscribeRequest(byte[] wav)
    {
        var request = new HttpRequestMessage(HttpMethod.Post, ListenUrl) { Content = new ByteArrayContent(wav) };
        request.Headers.Authorization = new AuthenticationHeaderValue("Token", keys.Deepgram);
        request.Content.Headers.ContentType = new MediaTypeHeaderValue("audio/wav");
        return request;
    }

    private async Task<string> CleanUpAsync(string raw, CancellationToken ct)
    {
        var json = await SendAsync(() => CleanUpRequest(raw), ct);
        return json.GetProperty("choices")[0].GetProperty("message").GetProperty("content").GetString()!.Trim();
    }

    private HttpRequestMessage CleanUpRequest(string raw)
    {
        var request = new HttpRequestMessage(HttpMethod.Post, "https://api.groq.com/openai/v1/chat/completions")
        {
            Content = JsonContent.Create(new Dictionary<string, object>
            {
                ["model"] = "openai/gpt-oss-120b",
                ["temperature"] = 0,
                ["reasoning_effort"] = "low",
                ["messages"] = new[]
                {
                    new { role = "system", content = CleanupPrompt },
                    new { role = "user", content = $"<transcript>{raw}</transcript>" },
                },
            }),
        };
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", keys.Groq);
        return request;
    }

    /// <summary>Retries once on a connection error, 5xx or 429. A timeout isn't retried: the user has already waited 5 s.</summary>
    private async Task<JsonElement> SendAsync(Func<HttpRequestMessage> newRequest, CancellationToken ct)
    {
        try { return await SendOnceAsync(newRequest(), ct); }
        catch (HttpRequestException e) when (e.StatusCode is null or HttpStatusCode.TooManyRequests or >= HttpStatusCode.InternalServerError)
        {
            return await SendOnceAsync(newRequest(), ct); // a sent request can't be sent again
        }
    }

    private async Task<JsonElement> SendOnceAsync(HttpRequestMessage message, CancellationToken ct)
    {
        using var request = message;
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct);
        timeout.CancelAfter(CallTimeout);
        using var response = await http.SendAsync(request, timeout.Token);
        var body = await response.Content.ReadAsStringAsync(timeout.Token);
        if (!response.IsSuccessStatusCode)
            throw new HttpRequestException($"{(int)response.StatusCode} from {request.RequestUri!.Host}: {body}", null, response.StatusCode);
        return JsonDocument.Parse(body).RootElement;
    }

    private static string ReadResource(string name)
    {
        using var stream = typeof(DictationPipeline).Assembly.GetManifestResourceStream($"AFKeyboard.Pipeline.{name}")!;
        return new StreamReader(stream).ReadToEnd();
    }
}
