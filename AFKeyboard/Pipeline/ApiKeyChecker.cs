using System.Diagnostics;
using System.Net;
using System.Net.Http.Headers;
using AFKeyboard.Diagnostics;
using AFKeyboard.Settings;

namespace AFKeyboard.Pipeline;

public enum KeyCheckStatus { Accepted, Rejected, Unreachable }

public sealed record ApiKeyCheckResult(KeyCheckStatus Deepgram, KeyCheckStatus Groq);

/// <summary>Checks Deepgram and Groq API keys without spending credit. Only Pipeline knows the providers.</summary>
public sealed class ApiKeyChecker(HttpClient http, TimeSpan? timeout = null, ProblemLog? problems = null)
{
    private readonly TimeSpan _timeout = timeout ?? TimeSpan.FromSeconds(5);

    public async Task<ApiKeyCheckResult> CheckAsync(ApiKeys keys, CancellationToken ct = default)
    {
        var deepgram = CheckProviderAsync(ProblemStep.KeyCheckDeepgram, "https://api.deepgram.com/v1/projects", "Token", keys.Deepgram, ct);
        var groq = CheckProviderAsync(ProblemStep.KeyCheckGroq, "https://api.groq.com/openai/v1/models", "Bearer", keys.Groq, ct);
        await Task.WhenAll(deepgram, groq);
        return new ApiKeyCheckResult(await deepgram, await groq);
    }

    private async Task<KeyCheckStatus> CheckProviderAsync(ProblemStep step, string url, string scheme, string key, CancellationToken ct)
    {
        var trimmed = key.Trim();
        if (trimmed.Length == 0 || trimmed.Any(char.IsWhiteSpace))
            return KeyCheckStatus.Rejected;

        AuthenticationHeaderValue auth;
        try { auth = new AuthenticationHeaderValue(scheme, trimmed); }
        catch (FormatException) { return KeyCheckStatus.Rejected; }

        using var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.Authorization = auth;
        using var limit = CancellationTokenSource.CreateLinkedTokenSource(ct);
        limit.CancelAfter(_timeout);

        try
        {
            using var response = await http.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, limit.Token);
            if (response.IsSuccessStatusCode) return KeyCheckStatus.Accepted;
            if (response.StatusCode is HttpStatusCode.Unauthorized or HttpStatusCode.Forbidden)
            {
                problems?.Record(step, ProblemKind.BadApiKey, (int)response.StatusCode);
                return KeyCheckStatus.Rejected;
            }
            problems?.Record(step, ProblemKind.ServiceError, (int)response.StatusCode);
            return KeyCheckStatus.Unreachable;
        }
        catch (Exception e) when (!ct.IsCancellationRequested && e is HttpRequestException or OperationCanceledException)
        {
            Trace.WriteLine($"AFKeyboard: key check unreachable for {request.RequestUri!.Host}: {e.Message}");
            problems?.Record(step, e is OperationCanceledException ? ProblemKind.Timeout : ProblemKind.NoConnection);
            return KeyCheckStatus.Unreachable;
        }
    }
}
