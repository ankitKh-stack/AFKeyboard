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

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Calls.Add((request, request.Content is null ? [] : await request.Content.ReadAsByteArrayAsync(ct)));
            var json = request.RequestUri!.Host == "api.deepgram.com"
                ? JsonSerializer.Serialize(new { results = new { channels = new[] { new { alternatives = new[] { new { transcript = Transcript } } } } } })
                : JsonSerializer.Serialize(new { choices = new[] { new { message = new { content = Cleaned } } } });
            return new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(json, Encoding.UTF8, "application/json") };
        }
    }

    private static readonly byte[] Wav = [1, 2, 3, 4];

    private static async Task<(PipelineResult, FakeProviders)> Run()
    {
        var fake = new FakeProviders();
        var result = await new DictationPipeline(new HttpClient(fake), new ApiKeys("dg-key", "gsk-key")).RunAsync(Wav, default);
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
}
