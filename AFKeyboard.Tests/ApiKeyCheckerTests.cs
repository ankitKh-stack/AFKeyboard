using System.Net;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;

namespace AFKeyboard.Tests;

public sealed class ApiKeyCheckerTests
{
    private sealed class FakeProviders : HttpMessageHandler
    {
        public readonly List<HttpRequestMessage> Calls = [];
        public Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> Deepgram =
            (_, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK));
        public Func<HttpRequestMessage, CancellationToken, Task<HttpResponseMessage>> Groq =
            (_, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK));

        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Calls.Add(request);
            return request.RequestUri!.Host == "api.deepgram.com"
                ? Deepgram(request, ct)
                : Groq(request, ct);
        }
    }

    [Fact]
    public async Task Accepted_when_both_providers_return_200_using_zero_credit_endpoints()
    {
        var fake = new FakeProviders();
        var checker = new ApiKeyChecker(new HttpClient(fake));

        var result = await checker.CheckAsync(new ApiKeys("dg-good", "gsk-good"));

        Assert.Equal(new ApiKeyCheckResult(KeyCheckStatus.Accepted, KeyCheckStatus.Accepted), result);
        var dg = Assert.Single(fake.Calls, c => c.RequestUri!.Host == "api.deepgram.com");
        Assert.Equal(HttpMethod.Get, dg.Method);
        Assert.Equal("https://api.deepgram.com/v1/projects", dg.RequestUri!.ToString());
        Assert.Equal("Token dg-good", dg.Headers.Authorization!.ToString());

        var groq = Assert.Single(fake.Calls, c => c.RequestUri!.Host == "api.groq.com");
        Assert.Equal(HttpMethod.Get, groq.Method);
        Assert.Equal("https://api.groq.com/openai/v1/models", groq.RequestUri!.ToString());
        Assert.Equal("Bearer gsk-good", groq.Headers.Authorization!.ToString());
    }

    [Theory]
    [InlineData(HttpStatusCode.Unauthorized)]
    [InlineData(HttpStatusCode.Forbidden)]
    public async Task Rejected_when_provider_returns_401_or_403_and_other_key_still_checked(HttpStatusCode status)
    {
        var fake = new FakeProviders
        {
            Groq = (_, _) => Task.FromResult(new HttpResponseMessage(status)),
        };

        var result = await new ApiKeyChecker(new HttpClient(fake)).CheckAsync(new ApiKeys("dg-good", "gsk-bad"));

        Assert.Equal(new ApiKeyCheckResult(KeyCheckStatus.Accepted, KeyCheckStatus.Rejected), result);
    }

    [Fact]
    public async Task One_bad_deepgram_key_with_one_good_groq_key_reports_each_independently()
    {
        var fake = new FakeProviders
        {
            Deepgram = (_, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.Unauthorized)),
        };

        var result = await new ApiKeyChecker(new HttpClient(fake)).CheckAsync(new ApiKeys("dg-bad", "gsk-good"));

        Assert.Equal(new ApiKeyCheckResult(KeyCheckStatus.Rejected, KeyCheckStatus.Accepted), result);
    }

    [Fact]
    public async Task Unreachable_when_connection_fails_or_server_errors()
    {
        var fake = new FakeProviders
        {
            Deepgram = (_, _) => throw new HttpRequestException("offline"),
            Groq = (_, _) => Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable)),
        };

        var result = await new ApiKeyChecker(new HttpClient(fake)).CheckAsync(new ApiKeys("dg-key", "gsk-key"));

        Assert.Equal(new ApiKeyCheckResult(KeyCheckStatus.Unreachable, KeyCheckStatus.Unreachable), result);
    }

    [Fact]
    public async Task Unreachable_when_request_times_out()
    {
        var fake = new FakeProviders
        {
            Deepgram = async (_, ct) =>
            {
                await Task.Delay(Timeout.Infinite, ct);
                return new HttpResponseMessage(HttpStatusCode.OK);
            },
        };
        var checker = new ApiKeyChecker(new HttpClient(fake), TimeSpan.FromMilliseconds(50));

        var result = await checker.CheckAsync(new ApiKeys("dg-key", "gsk-good"));

        Assert.Equal(new ApiKeyCheckResult(KeyCheckStatus.Unreachable, KeyCheckStatus.Accepted), result);
    }

    [Fact]
    public async Task Blank_or_malformed_key_is_rejected_without_sending_http()
    {
        var fake = new FakeProviders();
        var checker = new ApiKeyChecker(new HttpClient(fake));

        var result = await checker.CheckAsync(new ApiKeys("   ", "bad\r\nkey"));

        Assert.Equal(new ApiKeyCheckResult(KeyCheckStatus.Rejected, KeyCheckStatus.Rejected), result);
        Assert.Empty(fake.Calls);
    }
}
