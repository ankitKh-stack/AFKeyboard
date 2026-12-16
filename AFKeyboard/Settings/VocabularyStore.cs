using System.Diagnostics;
using System.Text;
using AFKeyboard.Pipeline;

namespace AFKeyboard.Settings;

/// <summary>The user's names and words, sent to Deepgram with every Dictation. Plain text, one per line.</summary>
public sealed class VocabularyStore(string directory)
{
    private static readonly UTF8Encoding StrictUtf8 = new(encoderShouldEmitUTF8Identifier: false, throwOnInvalidBytes: true);

    public string FilePath => Path.Combine(directory, "vocabulary.txt");

    /// <summary>The terms to send: the saved ones, or the built-in ones if those can't be read or Deepgram would reject them.</summary>
    public IReadOnlyList<string> Load() =>
        Read() is { } terms && Keyterms.TokensOverLimit(terms) == 0 ? terms : Keyterms.BuiltIn;

    /// <summary>The terms to edit: the saved ones, the built-in ones if none were saved, or null if the file can't be read.</summary>
    public IReadOnlyList<string>? Read()
    {
        if (!File.Exists(FilePath)) return Keyterms.BuiltIn;
        try { return Keyterms.Parse(File.ReadAllText(FilePath, StrictUtf8)); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or DecoderFallbackException)
        {
            Trace.WriteLine($"AFKeyboard: Vocabulary not readable: {e.Message}");
            return null;
        }
    }

    /// <summary>Saves one term per line and returns 0; or saves nothing and returns how far over Deepgram's limit the list is.</summary>
    public int Save(string text)
    {
        var terms = Keyterms.Parse(text);
        var over = Keyterms.TokensOverLimit(terms);
        if (over > 0) return over;
        Directory.CreateDirectory(directory);
        File.WriteAllLines(FilePath, terms, StrictUtf8);
        return 0;
    }
}
