using System.Diagnostics;
using System.Net;
using System.Text;
using System.Text.Json;
using System.Web;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;

namespace AFKeyboard.Tests;

public sealed class PipelineTests
{
    private sealed class FakeProviders : HttpMessageHandler
    {
        public readonly List<(HttpRequestMessage Request, byte[] Body)> Calls = [];
        public string Transcript = "um the build is failing";
        public string Cleaned = "  The build is failing.\n";

        // What each provider does with its next calls; once empty, it answers normally.
        public readonly Queue<Func<CancellationToken, Task<HttpResponseMessage>>> Deepgram = [], Groq = [];
        public int DeepgramCalls => Calls.Count(c => c.Request.RequestUri!.Host == "api.deepgram.com");
        public int GroqCalls => Calls.Count - DeepgramCalls;

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Calls.Add((request, request.Content is null ? [] : await request.Content.ReadAsByteArrayAsync(ct)));
            var isDeepgram = request.RequestUri!.Host == "api.deepgram.com";
            if ((isDeepgram ? Deepgram : Groq).TryDequeue(out var respond)) return await respond(ct);
            var json = isDeepgram
                ? JsonSerializer.Serialize(new { results = new { channels = new[] { new { alternatives = new[] { new { transcript = Transcript } } } } } })
                : JsonSerializer.Serialize(new { choices = new[] { new { message = new { content = Cleaned } } } });
            return new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(json, Encoding.UTF8, "application/json") };
        }
    }

    private static readonly byte[] Wav = [1, 2, 3, 4];

    private static Func<CancellationToken, Task<HttpResponseMessage>> Status(int code) =>
        _ => Task.FromResult(new HttpResponseMessage((HttpStatusCode)code) { Content = new StringContent("error") });

    private static Func<CancellationToken, Task<HttpResponseMessage>> Ok(string body) =>
        _ => Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(body) });

    private static Task<HttpResponseMessage> Drop(CancellationToken ct) => throw new HttpRequestException("connection refused");

    private static async Task<HttpResponseMessage> Hang(CancellationToken ct)
    {
        await Task.Delay(Timeout.Infinite, ct);
        throw new UnreachableException();
    }

    private static async Task<(PipelineResult, FakeProviders)> Run(Action<FakeProviders>? arrange = null, CancellationToken ct = default)
    {
        var fake = new FakeProviders();
        arrange?.Invoke(fake);
        var result = await new DictationPipeline(new HttpClient(fake), new ApiKeys("dg-key", "gsk-key")).RunAsync(Wav, ct);
        return (result, fake);
    }

    [Fact]
    public async Task Returns_the_trimmed_Cleaned_Text_and_the_Raw_Transcript()
    {
        var (result, _) = await Run();

        Assert.Equal(new PipelineResult("um the build is failing", "The build is failing."), result);
    }

    [Fact]
    public async Task Sends_the_WAV_to_Deepgram_nova_3_with_one_keyterm_per_listed_term()
    {
        var (_, fake) = await Run();

        var (request, body) = fake.Calls[0];
        Assert.Equal(HttpMethod.Post, request.Method);
        Assert.Equal("https://api.deepgram.com/v1/listen", request.RequestUri!.GetLeftPart(UriPartial.Path));
        var query = HttpUtility.ParseQueryString(request.RequestUri.Query);
        Assert.Equal("nova-3", query["model"]);
        Assert.Equal("true", query["smart_format"]);
        Assert.Equal("en", query["language"]);
        var keyterms = query.GetValues("keyterm")!;
        Assert.Contains("Deepgram", keyterms);
        Assert.Contains("Groq", keyterms);
        Assert.Null(query["encoding"]);
        Assert.Equal("Token dg-key", request.Headers.Authorization!.ToString());
        Assert.Equal("audio/wav", request.Content!.Headers.ContentType!.MediaType);
        Assert.Equal(Wav, body);
    }

    [Fact]
    public async Task Cleans_up_on_Groq_gpt_oss_120b_with_the_cleanup_prompt_and_the_transcript_in_tags()
    {
        var (_, fake) = await Run();

        var (request, body) = fake.Calls[1];
        Assert.Equal("https://api.groq.com/openai/v1/chat/completions", request.RequestUri!.ToString());
        Assert.Equal("Bearer gsk-key", request.Headers.Authorization!.ToString());
        var json = JsonDocument.Parse(body).RootElement;
        Assert.Equal("openai/gpt-oss-120b", json.GetProperty("model").GetString());
        Assert.Equal(0, json.GetProperty("temperature").GetInt32());
        Assert.Equal("low", json.GetProperty("reasoning_effort").GetString());
        var messages = json.GetProperty("messages");
        Assert.Equal("system", messages[0].GetProperty("role").GetString());
        Assert.StartsWith("You clean up dictated speech.", messages[0].GetProperty("content").GetString());
        Assert.Equal("user", messages[1].GetProperty("role").GetString());
        Assert.Equal("<transcript>um the build is failing</transcript>", messages[1].GetProperty("content").GetString());
    }

    [Theory]
    [InlineData(500)]
    [InlineData(503)]
    [InlineData(429)]
    public async Task A_5xx_or_429_is_retried_once_and_the_Dictation_carries_on(int status)
    {
        var (result, fake) = await Run(f => { f.Deepgram.Enqueue(Status(status)); f.Groq.Enqueue(Status(status)); });

        Assert.Equal(new PipelineResult("um the build is failing", "The build is failing."), result);
        Assert.Equal((2, 2), (fake.DeepgramCalls, fake.GroqCalls));
    }

    [Fact]
    public async Task A_connection_error_is_retried_once_and_the_Dictation_carries_on()
    {
        var (result, fake) = await Run(f => { f.Deepgram.Enqueue(Drop); f.Groq.Enqueue(Drop); });

        Assert.Equal(new PipelineResult("um the build is failing", "The build is failing."), result);
        Assert.Equal((2, 2), (fake.DeepgramCalls, fake.GroqCalls));
    }

    [Theory]
    [InlineData(500)]
    [InlineData(429)]
    public async Task A_5xx_or_429_twice_is_a_service_error(int status)
    {
        var (result, fake) = await Run(f => { f.Deepgram.Enqueue(Status(status)); f.Deepgram.Enqueue(Status(status)); });

        Assert.Equal(PipelineFailure.ServiceError, result.Failure);
        Assert.Equal((2, 0), (fake.DeepgramCalls, fake.GroqCalls));
    }

    [Fact]
    public async Task A_connection_error_twice_is_no_connection()
    {
        var (result, fake) = await Run(f => { f.Deepgram.Enqueue(Drop); f.Deepgram.Enqueue(Drop); });

        Assert.Equal(PipelineFailure.NoConnection, result.Failure);
        Assert.Equal((2, 0), (fake.DeepgramCalls, fake.GroqCalls));
    }

    [Fact]
    public async Task A_401_is_a_bad_API_key_and_is_not_retried()
    {
        var (result, fake) = await Run(f => f.Deepgram.Enqueue(Status(401)));

        Assert.Equal(PipelineFailure.BadApiKey, result.Failure);
        Assert.Equal((1, 0), (fake.DeepgramCalls, fake.GroqCalls));
    }

    [Theory]
    [InlineData("not json")]
    [InlineData("{}")]
    public async Task An_unreadable_speech_response_is_a_service_error(string body)
    {
        var (result, _) = await Run(f => f.Deepgram.Enqueue(Ok(body)));

        Assert.Equal(PipelineFailure.ServiceError, result.Failure);
    }

    [Theory]
    [InlineData("")]
    [InlineData(" \n")]
    public async Task An_empty_Raw_Transcript_is_nothing_heard_and_cleanup_is_not_called(string transcript)
    {
        var (result, fake) = await Run(f => f.Transcript = transcript);

        Assert.Equal(PipelineFailure.NothingHeard, result.Failure);
        Assert.Equal(0, fake.GroqCalls);
    }

    [Fact]
    public async Task An_empty_Cleaned_Text_is_nothing_heard()
    {
        var (result, _) = await Run(f => f.Cleaned = " \n");

        Assert.Equal(PipelineFailure.NothingHeard, result.Failure);
    }

    public static TheoryData<string, int> CleanupFailures => new() { { "500", 2 }, { "drop", 2 }, { "401", 1 }, { "{}", 1 } };

    [Theory]
    [MemberData(nameof(CleanupFailures))]
    public async Task When_cleanup_fails_the_Raw_Transcript_is_returned_without_a_failure(string how, int calls)
    {
        Func<CancellationToken, Task<HttpResponseMessage>> respond = how switch { "drop" => Drop, "{}" => Ok(how), _ => Status(int.Parse(how)) };
        var (result, fake) = await Run(f => { f.Groq.Enqueue(respond); if (calls == 2) f.Groq.Enqueue(respond); });

        Assert.Equal(new PipelineResult("um the build is failing", null), result);
        Assert.Equal(calls, fake.GroqCalls);
    }

    [Fact]
    public async Task Each_provider_call_times_out_after_5_s_without_a_retry() // runs in real time, so it takes 5 s
    {
        var clock = Stopwatch.StartNew();
        var speech = Run(f => f.Deepgram.Enqueue(Hang));
        var cleanup = Run(f => f.Groq.Enqueue(Hang));
        await Task.WhenAll(speech, cleanup).WaitAsync(TimeSpan.FromSeconds(15));

        Assert.InRange(clock.Elapsed.TotalSeconds, 4.9, 8);
        var (speechResult, speechFake) = await speech;
        Assert.Equal(PipelineFailure.NoConnection, speechResult.Failure);
        Assert.Equal(1, speechFake.DeepgramCalls);
        var (cleanupResult, cleanupFake) = await cleanup;
        Assert.Equal(new PipelineResult("um the build is failing", null), cleanupResult);
        Assert.Equal(1, cleanupFake.GroqCalls);
    }

    [Theory]
    [InlineData(true)]
    [InlineData(false)]
    public async Task Cancelling_aborts_the_request_in_flight_and_is_not_reported_as_a_failure(bool duringSpeech)
    {
        using var esc = new CancellationTokenSource();
        var inFlight = new TaskCompletionSource();
        var aborted = false;
        async Task<HttpResponseMessage> HangUntilAborted(CancellationToken ct)
        {
            inFlight.SetResult();
            try { return await Hang(ct); }
            finally { aborted = ct.IsCancellationRequested; }
        }
        FakeProviders fake = null!;
        var run = Run(f =>
        {
            fake = f;
            (duringSpeech ? f.Deepgram : f.Groq).Enqueue(HangUntilAborted);
        }, esc.Token);
        await inFlight.Task;

        esc.Cancel();

        await Assert.ThrowsAnyAsync<OperationCanceledException>(() => run.WaitAsync(TimeSpan.FromSeconds(3)));
        Assert.True(aborted);
        Assert.Equal(duringSpeech ? 1 : 2, fake.Calls.Count);
    }
}
