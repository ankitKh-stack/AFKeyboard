using System.Net;
using System.Text;
using System.Text.Json;
using AFKeyboard.Diagnostics;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;

namespace AFKeyboard.Tests;

public sealed class ProblemLogTests
{
    private sealed class ScriptedHttp(Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> respond) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct) => respond(request, ct);
    }
    [Fact]
    public void Report_includes_app_version_windows_version_and_recent_errors_with_time_step_kind_and_http_status()
    {
        var now = new DateTimeOffset(2026, 12, 17, 18, 30, 0, TimeSpan.Zero);
        var log = new ProblemLog(maxEntries: 10, clock: () => now);

        log.Record(ProblemStep.SpeechToText, ProblemKind.BadApiKey, httpStatus: 401);
        now = now.AddSeconds(15);
        log.Record(ProblemStep.Cleanup, ProblemKind.Timeout);

        var report = log.FormatReport(appVersion: "1.2.3", windowsVersion: "Windows 11 24H2");

        Assert.Contains("AFKeyboard 1.2.3", report);
        Assert.Contains("Windows: Windows 11 24H2", report);
        Assert.Contains("2026-12-17T18:30:00Z | speech-to-text | bad-api-key | HTTP 401", report);
        Assert.Contains("2026-12-17T18:30:15Z | cleanup | timeout", report);
    }

    [Fact]
    public void Report_says_none_when_no_errors_have_been_recorded()
    {
        var log = new ProblemLog();

        var report = log.FormatReport(appVersion: "1.0.0", windowsVersion: "Windows 11");

        Assert.Contains("AFKeyboard 1.0.0", report);
        Assert.Contains("Windows: Windows 11", report);
        Assert.Contains("Recent errors: none", report);
    }

    [Fact]
    public void Keeps_only_the_most_recent_errors_in_memory()
    {
        var now = new DateTimeOffset(2026, 12, 17, 18, 0, 0, TimeSpan.Zero);
        var log = new ProblemLog(maxEntries: 3, clock: () => now);

        for (var i = 1; i <= 5; i++)
        {
            now = now.AddMinutes(1);
            log.Record(ProblemStep.SpeechToText, ProblemKind.ServiceError, httpStatus: 500 + i);
        }

        var report = log.FormatReport("1.0.0", "Windows 11");

        Assert.DoesNotContain("HTTP 501", report);
        Assert.DoesNotContain("HTTP 502", report);
        Assert.Contains("HTTP 503", report);
        Assert.Contains("HTTP 504", report);
        Assert.Contains("HTTP 505", report);
    }

    [Fact]
    public async Task Pipeline_and_key_check_failures_never_leak_transcript_vocabulary_keys_or_response_bodies()
    {
        const string transcript = "my private medical note about acme";
        const string vocabTerm = "SiobhanSecretTerm";
        const string dgKey = "dg_live_secret_987654";
        const string groqKey = "gsk_live_secret_123456";
        const string dgBodyLeak = $"rejected {dgKey} for {vocabTerm}";
        const string groqBodyLeak = $"upstream failed for {groqKey} while cleaning {transcript}";
        const string badJsonLeak = $"not-json {transcript} {vocabTerm}";

        var now = new DateTimeOffset(2026, 12, 17, 19, 0, 0, TimeSpan.Zero);
        var log = new ProblemLog(maxEntries: 20, clock: () => now);
        var keys = new ApiKeys(dgKey, groqKey);
        byte[] wav = [1, 2, 3, 4];

        // 1. Speech-to-text 401 whose response body contains the Deepgram key and Vocabulary term
        var stt401Http = new HttpClient(new ScriptedHttp((_, _) =>
            Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized) { Content = new StringContent(dgBodyLeak) })));
        await new DictationPipeline(stt401Http, keys, [vocabTerm], log).RunAsync(wav, CancellationToken.None);

        // 2. Cleanup 503 whose response body echoes the Raw Transcript and Groq key
        now = now.AddSeconds(10);
        var cleanup503Http = new HttpClient(new ScriptedHttp((req, _) =>
        {
            if (req.RequestUri!.Host == "api.deepgram.com")
            {
                var okJson = JsonSerializer.Serialize(new { results = new { channels = new[] { new { alternatives = new[] { new { transcript } } } } } });
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(okJson, Encoding.UTF8, "application/json") });
            }
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable) { Content = new StringContent(groqBodyLeak) });
        }));
        await new DictationPipeline(cleanup503Http, keys, [vocabTerm], log).RunAsync(wav, CancellationToken.None);

        // 3. Speech-to-text malformed JSON containing transcript and vocab
        now = now.AddSeconds(10);
        var badJsonHttp = new HttpClient(new ScriptedHttp((_, _) =>
            Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(badJsonLeak) })));
        await new DictationPipeline(badJsonHttp, keys, [vocabTerm], log).RunAsync(wav, CancellationToken.None);

        // 4. Key check: Deepgram 401 with body leak, Groq connection drop with key in message
        now = now.AddSeconds(10);
        var keyCheckHttp = new HttpClient(new ScriptedHttp((req, _) =>
        {
            if (req.RequestUri!.Host == "api.deepgram.com")
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized) { Content = new StringContent(dgBodyLeak) });
            throw new HttpRequestException($"failed sending {groqKey}");
        }));
        await new ApiKeyChecker(keyCheckHttp, problems: log).CheckAsync(keys, CancellationToken.None);

        var report = log.FormatReport("1.0.0", "Windows 11");

        // Structured fields are present
        Assert.Contains("speech-to-text | bad-api-key | HTTP 401", report);
        Assert.Contains("cleanup | service-error | HTTP 503", report);
        Assert.Contains("speech-to-text | invalid-response", report);
        Assert.Contains("key-check-deepgram | bad-api-key | HTTP 401", report);
        Assert.Contains("key-check-groq | no-connection", report);

        // Sensitive data NEVER reaches the copied text
        Assert.DoesNotContain(transcript, report, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(vocabTerm, report, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(dgKey, report, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(groqKey, report, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(dgBodyLeak, report, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(groqBodyLeak, report, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain(badJsonLeak, report, StringComparison.OrdinalIgnoreCase);
    }
}
