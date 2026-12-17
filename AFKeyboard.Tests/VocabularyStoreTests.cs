using AFKeyboard.Settings;

namespace AFKeyboard.Tests;

public sealed class VocabularyStoreTests : IDisposable
{
    private readonly string _dir = Path.Combine(Path.GetTempPath(), "AFKeyboard.Tests", Guid.NewGuid().ToString("N"));
    private string FilePath => Path.Combine(_dir, "vocabulary.txt");

    public void Dispose()
    {
        if (Directory.Exists(_dir)) Directory.Delete(_dir, recursive: true);
    }

    [Fact]
    public void Starts_empty_when_nothing_is_saved()
    {
        var store = new VocabularyStore(_dir);

        Assert.Empty(store.Load());
        Assert.Equal([], store.Read());
    }

    [Fact]
    public void Saved_terms_load_back_from_a_new_store()
    {
        Assert.Equal(0, new VocabularyStore(_dir).Save("Groq\r\nSiobhán O'Neill"));

        Assert.Equal(["Groq", "Siobhán O'Neill"], new VocabularyStore(_dir).Load());
    }

    [Fact]
    public void Every_term_can_be_removed()
    {
        new VocabularyStore(_dir).Save("Groq\nPriya");

        Assert.Equal(0, new VocabularyStore(_dir).Save(""));

        Assert.Empty(new VocabularyStore(_dir).Load());
    }

    [Fact]
    public void Blank_lines_and_duplicates_are_dropped()
    {
        new VocabularyStore(_dir).Save("Groq\r\n\r\n  Priya \n   \nGroq\ngroq\nPriya");

        Assert.Equal(["Groq", "Priya"], new VocabularyStore(_dir).Load());
    }

    [Fact]
    public void A_list_at_the_limit_is_saved_and_one_character_more_is_not()
    {
        var store = new VocabularyStore(_dir);
        var atLimit = string.Join('\n', Enumerable.Range(10, 50).Select(i => $"Priyank{i}")); // 50 terms of 9 letters, plus 1 each = 500

        Assert.Equal(0, store.Save(atLimit));
        Assert.Equal(1, store.Save(atLimit + "a"));

        Assert.Equal("Priyank59", store.Load()[^1]);
    }

    [Fact]
    public void Accents_and_punctuation_count_for_more_because_Deepgram_splits_them_up()
    {
        // 100 terms of 4 characters would be exactly 500 if each counted as 1; Deepgram rejects such a list of symbols.
        var symbols = string.Join('\n', Enumerable.Range(0, 100).Select(i => $"~{i / 10}^{i % 10}"));

        Assert.True(new VocabularyStore(_dir).Save(symbols) > 0);
    }

    [Fact]
    public void A_file_that_is_not_text_gives_an_empty_list_without_losing_the_file()
    {
        Directory.CreateDirectory(_dir);
        byte[] bytes = [0x47, 0xC3, 0x28, 0xFF];
        File.WriteAllBytes(FilePath, bytes);

        Assert.Empty(new VocabularyStore(_dir).Load());
        Assert.Null(new VocabularyStore(_dir).Read()); // so the page can warn without losing the file
        Assert.Equal(bytes, File.ReadAllBytes(FilePath));
    }

    [Fact]
    public void A_file_hand_edited_past_the_limit_gives_Dictation_an_empty_list_but_can_still_be_read_to_fix()
    {
        Directory.CreateDirectory(_dir);
        File.WriteAllText(FilePath, new string('a', 500));

        Assert.Empty(new VocabularyStore(_dir).Load());
        Assert.Equal([new string('a', 500)], new VocabularyStore(_dir).Read());
    }

    [Fact]
    public void A_file_that_cannot_be_opened_gives_an_empty_list()
    {
        new VocabularyStore(_dir).Save("Priya");
        using var locked = new FileStream(FilePath, FileMode.Open, FileAccess.Read, FileShare.None);

        Assert.Empty(new VocabularyStore(_dir).Load());
        Assert.Null(new VocabularyStore(_dir).Read());
    }
}
