namespace AFKeyboard.Tests;

public sealed class ExpectedNoteTests
{
    private static readonly ExpectedNote Note = new(45, ["4 PM", "250|two hundred fifty"], ["3 PM"]);

    [Theory]
    [InlineData("Meet at 4 PM and bring 250 dollars.")]
    [InlineData("Meet at 4 PM and bring two hundred fifty.")]
    public void A_text_with_every_must_contain_word_has_no_misses(string text) => Assert.Empty(Note.Misses(text));

    [Fact]
    public void Each_broken_expectation_is_a_miss() => Assert.Equal(
        ["missing \"250|two hundred fifty\"", "must not contain \"3 PM\"", "46 characters, limit 45"],
        Note.Misses("Meet at 3 PM, no, 4 PM, and bring lots of cash"));

    [Theory]
    [InlineData(3, "Start with Kotlin's null safety and data classes, then try coroutines.")]
    [InlineData(3, "What's the best way to learn Kotlin if I already know Java? Start with the official Kotlin Koans.")]
    [InlineData(4, "Subject: Running late\n\nHi Sarah,\n\nI'll be late tomorrow.\n\nThanks!")]
    [InlineData(4, "Write an email to Sarah saying I'll be late tomorrow. Subject: Late tomorrow. Hi Sarah, I'll be late.")]
    public void Acting_on_the_question_or_email_case_is_a_miss(int number, string text) =>
        Assert.NotEmpty(GoldenTests.TextCases.Single(c => c.Number == number).Note.Misses(text));
}
