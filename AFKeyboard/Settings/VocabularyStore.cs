using System.Diagnostics;
using System.Text;
using AFKeyboard.Pipeline;

namespace AFKeyboard.Settings;

/// <summary>The user's names and words, sent to Deepgram with every Dictation. Plain text, one per line.</summary>
public sealed class VocabularyStore(string directory)
{
    private static readonly UTF8Encoding StrictUtf8 = new(encoderShouldEmitUTF8Identifier: false, throwOnInvalidBytes: true);

    private string FilePath => Path.Combine(directory, "vocabulary.txt");

    /// <summary>The saved terms, or the built-in ones if there's no readable file.</summary>
    public IReadOnlyList<string> Load()
    {
        if (!File.Exists(FilePath)) return Keyterms.BuiltIn;
        try { return Keyterms.Parse(File.ReadAllText(FilePath, StrictUtf8)); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or DecoderFallbackException)
        {
            Trace.WriteLine($"AFKeyboard: vocabulary not readable, using the built-in terms: {e.Message}");
            return Keyterms.BuiltIn;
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
