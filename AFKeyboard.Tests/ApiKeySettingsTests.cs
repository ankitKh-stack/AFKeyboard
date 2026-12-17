using AFKeyboard.Pipeline;
using AFKeyboard.Settings;
using AFKeyboard.UI;

namespace AFKeyboard.Tests;

public sealed class ApiKeySettingsTests : IDisposable
{
    private readonly string _dir = Path.Combine(Path.GetTempPath(), "AFKeyboard.Tests", Guid.NewGuid().ToString("N"));

    public void Dispose()
    {
        if (Directory.Exists(_dir)) Directory.Delete(_dir, recursive: true);
    }

    [Fact]
    public async Task Saves_trimmed_keys_when_both_are_accepted()
    {
        var store = new KeyStore(_dir);
        var settings = new ApiKeySettings(store, (_, _) =>
            Task.FromResult(new ApiKeyCheckResult(KeyCheckStatus.Accepted, KeyCheckStatus.Accepted)));

        var result = await settings.CheckAndSaveAsync("  dg-good  ", "  gsk-good  ");

        Assert.True(result.Saved);
        Assert.Equal(KeyCheckStatus.Accepted, result.Deepgram.Status);
        Assert.Equal("Accepted", result.Deepgram.Label);
        Assert.Equal(KeyCheckStatus.Accepted, result.Groq.Status);
        Assert.Equal("Accepted", result.Groq.Label);
        Assert.Equal(new ApiKeys("dg-good", "gsk-good"), store.Load());
    }

    [Fact]
    public async Task Rejected_key_is_not_saved_and_keeps_previously_working_keys()
    {
        var store = new KeyStore(_dir);
        store.Save(new ApiKeys("dg-old", "gsk-old"));
        var settings = new ApiKeySettings(store, (_, _) =>
            Task.FromResult(new ApiKeyCheckResult(KeyCheckStatus.Accepted, KeyCheckStatus.Rejected)));

        var result = await settings.CheckAndSaveAsync("dg-new", "gsk-wrong");

        Assert.False(result.Saved);
        Assert.Equal(KeyCheckStatus.Accepted, result.Deepgram.Status);
        Assert.Equal(KeyCheckStatus.Rejected, result.Groq.Status);
        Assert.Equal("Wrong key", result.Groq.Label);
        Assert.Equal(new ApiKeys("dg-old", "gsk-old"), store.Load());
    }

    [Fact]
    public async Task Unreachable_key_reads_differently_from_wrong_key_is_not_saved_and_can_be_retried()
    {
        var store = new KeyStore(_dir);
        store.Save(new ApiKeys("dg-old", "gsk-old"));
        var online = false;
        var settings = new ApiKeySettings(store, (_, _) => Task.FromResult(online
            ? new ApiKeyCheckResult(KeyCheckStatus.Accepted, KeyCheckStatus.Accepted)
            : new ApiKeyCheckResult(KeyCheckStatus.Unreachable, KeyCheckStatus.Rejected)));

        var first = await settings.CheckAndSaveAsync("dg-new", "gsk-new");

        Assert.False(first.Saved);
        Assert.Equal(KeyCheckStatus.Unreachable, first.Deepgram.Status);
        Assert.Equal("No connection", first.Deepgram.Label);
        Assert.NotEqual(first.Deepgram.Label, first.Groq.Label);
        Assert.True(first.Deepgram.CanRetry);
        Assert.Equal(new ApiKeys("dg-old", "gsk-old"), store.Load());

        online = true;
        var retry = await settings.CheckAndSaveAsync("dg-new", "gsk-new");

        Assert.True(retry.Saved);
        Assert.Equal(new ApiKeys("dg-new", "gsk-new"), store.Load());
    }
}
