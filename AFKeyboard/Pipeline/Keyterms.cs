namespace AFKeyboard.Pipeline;

/// <summary>The terms Deepgram listens for: the built-in list, and how many a request can carry.</summary>
public static class Keyterms
{
    private const int MaxTokens = 500; // Deepgram rejects the whole request above this

    public static readonly IReadOnlyList<string> BuiltIn = Parse(DictationPipeline.ReadResource("keyterms.txt"));

    /// <summary>One term per line, without blank lines or duplicates (ignoring case).</summary>
    public static IReadOnlyList<string> Parse(string text) =>
        [.. text.Split('\n', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries).Distinct(StringComparer.OrdinalIgnoreCase)];

    /// <summary>
    /// How many tokens the terms may be over Deepgram's limit, or 0 if they're sure to fit. Deepgram doesn't publish its
    /// tokenizer, so this is the worst case, measured against the API on 2026-12-16: 1 per letter, digit or space, up to
    /// 4 for anything else, and 1 per term. Ordinary names really cost about half that.
    /// </summary>
    public static int TokensOverLimit(IEnumerable<string> terms) =>
        Math.Max(0, terms.Sum(term => 1 + term.Sum(c => char.IsAsciiLetterOrDigit(c) || c == ' ' ? 1 : 4)) - MaxTokens);
}
