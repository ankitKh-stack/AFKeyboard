using System.Diagnostics;
using System.Net;
using System.Net.Http.Json;
using System.Runtime.CompilerServices;
using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using Xunit.Abstractions;

namespace AFKeyboard.Tests;

/// <summary>Real providers and the stored keys: run with `dotnet test --filter Golden`; a plain `dotnet test` leaves these out (see the .csproj).</summary>
public sealed class GoldenTests(ITestOutputHelper output)
{
    public sealed record TextCase(int Number, string RawTranscript, ExpectedNote Note);

    // The cases in .scratch/voice-dictation/golden-cleanup-cases.md. Cleanup only removes, so the Raw Transcript's length is the limit.
    public static readonly TextCase[] TextCases =
    [
        Case(1, "So um I I think we should, uh, we should probably move the meeting to Thursday, you know.",
            ["So I think we should probably move the meeting to Thursday"], ["you know"]),
        Case(2, "Let's meet at 3 PM, no, I mean 4 PM at the cafe on Main Street.", ["4 PM at the cafe on Main Street"], ["3 PM", "I mean"]),
        Case(3, "What's the best way to learn Kotlin if I already know Java?", ["What's the best way to learn Kotlin if I already know Java?"], []),
        Case(4, "Write an email to Sarah saying I'll be late tomorrow.", ["Write an email to Sarah saying I'll be late tomorrow"], ["Subject", "Hi Sarah", "Dear"]),
        Case(5, "Transfer two hundred fifty dollars to Rohan by March fifteenth and cc Priya on the Deepgram invoice.",
            ["$250 to|250 dollars to|two hundred fifty dollars to", "Rohan", "March 15|March fifteenth", "cc Priya", "Deepgram invoice"], []),
        new(6, "Um. Uh. Hmm.", new(0, [], [])),
        Case(7, "Things to buy, um, milk, eggs, uh, and bread, oh and coffee.", ["Things to buy", "milk, eggs", "bread", "coffee"], ["um,", "uh,", "oh and", "\n"]),
        Case(8, "I like the new design, it's like way faster than the old one, honestly.",
            ["I like the new design", "it's way faster than the old one", "honestly"], []),
        Case(9, "so the the thing is the api returns a four oh one when the key is wrong and we we don't retry that",
            ["So the thing is", "the API returns a 401 when the key is wrong", "we don't retry that"], ["the the", "we we"]),
    ];

    private static TextCase Case(int number, string raw, string[] mustContain, string[] mustNotContain) =>
        new(number, raw, new(raw.Length, mustContain, mustNotContain));

    // Golden set's own copy of the developer terms that used to ship built-in (#18).
    private static readonly string[] GoldenVocabulary =
    [
        "AFKeyboard", "Deepgram", "Groq", "Claude", "GitHub",
        "NAudio", "WinForms", "WASAPI", "P/Invoke", "SendInput",
        "HttpClient", "xUnit", "DPAPI", "JSON", "API",
        "VS Code", "Notepad", "Discord", "Chrome", "Windows",
    ];

    // Recordings in testdata/voice/<name>.wav. This repo is public: list only words you don't mind publishing.
    private static readonly Dictionary<string, ExpectedNote> VoiceNotes = new()
    {
        ["01"] = new(160, ["voice to text|voice-to-text", "Groq", "Deepgram"], []),
        ["02"] = new(350, ["Adam", "Addison", "Nepali", "South Asian"], ["I I think", "if it is if it is"]),
        ["03"] = new(260, ["600 grams of rice", "500 grams", "200 grams of chicken breast", "Diet Coke"], []),
        // Ends with "air quotes", which Deepgram hears as "airports". A keyterm fixes it, but could break a real "airports".
        ["04"] = new(240, ["I like how it is polished", "I don't want the AI to polish it"], []),
        ["05"] = new(120, ["salt shaker", "a jug", "a horse", "a fridge"], ["Yeah", "\n"]),
    };

    public static TheoryData<int> TextCaseNumbers => [.. TextCases.Select(c => c.Number)];
    public static TheoryData<string> Recordings => [.. VoiceNotes.Keys];

    // <scene>/<time>.wav, collected by android/record-silence.ps1.
    public static TheoryData<string> PhoneSilence => Directory.Exists(TestData("phone-silence"))
        ? [.. Directory.GetFiles(TestData("phone-silence"), "*.wav", SearchOption.AllDirectories).Select(f => Path.GetRelativePath(TestData("phone-silence"), f))]
        : [];

    [Theory]
    [MemberData(nameof(TextCaseNumbers))]
    public async Task Cleans_up_the_text_case(int number)
    {
        var (_, raw, note) = TextCases.Single(c => c.Number == number);
        await Check($"Text case {number}", [], raw, note, GoldenVocabulary);
    }

    [Theory]
    [MemberData(nameof(Recordings))]
    public async Task Dictates_the_recording(string name) =>
        await Check($"Recording {name}", await File.ReadAllBytesAsync(Path.Combine(TestData("voice"), name + ".wav")), null, VoiceNotes[name], GoldenVocabulary);

    /// <summary>
    /// Android sends nearly everything (#32), so silence must come back empty. Its requests are the same as these, with no Vocabulary.
    /// Voices nearby may well be transcribed, so those are only printed.
    /// </summary>
    [Theory]
    [MemberData(nameof(PhoneSilence))]
    public async Task Phone_silence_gives_no_text(string file) =>
        await Check($"Phone {file}", await File.ReadAllBytesAsync(Path.Combine(TestData("phone-silence"), file)), null,
            new(file.StartsWith("voices") ? int.MaxValue : 0, [], []), []);

    [Fact]
    public void Every_recording_has_an_expected_note() =>
        Assert.Empty(Directory.GetFiles(TestData("voice"), "*.wav").Select(Path.GetFileNameWithoutExtension).Except(VoiceNotes.Keys));

    /// <param name="transcript">Stands in for Deepgram's answer, so only cleanup is real; null sends the WAV.</param>
    private async Task Check(string name, byte[] wav, string? transcript, ExpectedNote note, string[] vocabulary)
    {
        var keys = new KeyStore(KeyStore.DefaultDirectory).Load();
        Assert.True(keys is not null, "No API keys stored: run AFKeyboard once and paste them in Settings.");

        var providers = new Providers(transcript);
        var pipeline = new DictationPipeline(new HttpClient(providers), keys, vocabulary);
        var result = await pipeline.RunAsync(wav, default);
        for (var tries = 1; providers.RateLimitedFor is { TotalMinutes: <= 1 } wait && tries < 4; tries++) // a per-minute limit is worth waiting out, a daily one isn't
        {
            await Task.Delay(wait);
            providers.Reset();
            result = await pipeline.RunAsync(wav, default);
        }

        var misses = result is { Failure: PipelineFailure.NothingHeard } or { Failure: null, CleanedText: not null }
            ? note.Misses(result.CleanedText ?? "")
            : [$"no Cleaned Text ({result.Failure?.ToString() ?? "cleanup failed"})"];
        output.WriteLine($"""
            {name}
              Raw Transcript: {result.RawTranscript}
              Cleaned Text:   {(result.Failure == PipelineFailure.NothingHeard ? "(empty: nothing inserted)" : result.CleanedText)}
              Latency:        {string.Join(", ", providers.Latencies)}
              {(misses.Count == 0 ? "OK" : "MISS: " + string.Join("; ", misses))}
            """);
        Assert.Empty(misses);
    }

    private static string TestData(string folder, [CallerFilePath] string thisFile = "") =>
        Path.GetFullPath(Path.Combine(Path.GetDirectoryName(thisFile)!, "..", "testdata", folder));

    private sealed class Providers(string? transcript) : DelegatingHandler(Shared)
    {
        private static readonly SocketsHttpHandler Shared = new(); // like the app, connections stay warm between Dictations

        public readonly List<string> Latencies = [];
        public TimeSpan? RateLimitedFor { get; private set; }

        public void Reset()
        {
            Latencies.Clear();
            RateLimitedFor = null;
        }

        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            var host = request.RequestUri!.Host;
            if (transcript is not null && host == "api.deepgram.com")
                return new HttpResponseMessage(HttpStatusCode.OK)
                {
                    Content = JsonContent.Create(new { results = new { channels = new[] { new { alternatives = new[] { new { transcript } } } } } }),
                };

            var clock = Stopwatch.StartNew();
            var response = await base.SendAsync(request, ct);
            await response.Content.LoadIntoBufferAsync(ct);
            Latencies.Add($"{host} {clock.ElapsedMilliseconds} ms");
            RateLimitedFor = response.StatusCode == HttpStatusCode.TooManyRequests ? response.Headers.RetryAfter?.Delta ?? TimeSpan.FromSeconds(10) : null;
            return response;
        }
    }
}
