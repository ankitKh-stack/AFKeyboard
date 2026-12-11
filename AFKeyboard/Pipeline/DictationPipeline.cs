using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using AFKeyboard.Settings;

namespace AFKeyboard.Pipeline;

public sealed record PipelineResult(string RawTranscript, string CleanedText);

/// <summary>WAV in, Cleaned Text out. The only code that knows Deepgram and Groq exist.</summary>
public sealed class DictationPipeline(HttpClient http, ApiKeys keys)
{
    private static readonly string CleanupPrompt = ReadResource("cleanup-prompt.txt");

    private static readonly string ListenUrl = "https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en"
        + string.Concat(ReadResource("keyterms.txt")
            .Split('\n', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries)
            .Select(term => "&keyterm=" + Uri.EscapeDataString(term)));

    // shortcut: no timeouts, retries or failure kinds yet; ticket #5 adds them.
    public async Task<PipelineResult> RunAsync(byte[] wav, CancellationToken ct)
    {
        var raw = await TranscribeAsync(wav, ct);
        return new PipelineResult(raw, await CleanUpAsync(raw, ct));
    }

    private async Task<string> TranscribeAsync(byte[] wav, CancellationToken ct)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, ListenUrl) { Content = new ByteArrayContent(wav) };
        request.Headers.Authorization = new AuthenticationHeaderValue("Token", keys.Deepgram);
        request.Content.Headers.ContentType = new MediaTypeHeaderValue("audio/wav");
        var json = await SendAsync(request, ct);
        return json.GetProperty("results").GetProperty("channels")[0].GetProperty("alternatives")[0].GetProperty("transcript").GetString()!;
    }

    private async Task<string> CleanUpAsync(string raw, CancellationToken ct)
    {
        using var request = new HttpRequestMessage(HttpMethod.Post, "https://api.groq.com/openai/v1/chat/completions")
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
        var json = await SendAsync(request, ct);
        return json.GetProperty("choices")[0].GetProperty("message").GetProperty("content").GetString()!.Trim();
    }

    private async Task<JsonElement> SendAsync(HttpRequestMessage request, CancellationToken ct)
    {
        using var response = await http.SendAsync(request, ct);
        var body = await response.Content.ReadAsStringAsync(ct);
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
