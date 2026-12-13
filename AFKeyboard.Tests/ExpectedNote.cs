namespace AFKeyboard.Tests;

/// <summary>What a Cleaned Text must look like without matching it exactly, since the LLM's wording varies. "a|b" in MustContain accepts either.</summary>
public sealed record ExpectedNote(int MaxLength, string[] MustContain, string[] MustNotContain)
{
    public IReadOnlyList<string> Misses(string text) =>
    [
        .. MustContain.Where(words => !words.Split('|').Any(text.Contains)).Select(words => $"missing \"{words}\""),
        .. MustNotContain.Where(text.Contains).Select(words => $"must not contain \"{words}\""),
        .. text.Length > MaxLength ? [$"{text.Length} characters, limit {MaxLength}"] : Array.Empty<string>(),
    ];
}
