using AFKeyboard.Pipeline;
using AFKeyboard.Settings;

namespace AFKeyboard.UI;

public sealed record KeyCheckDisplay(KeyCheckStatus Status, string Label, bool CanRetry)
{
    public static KeyCheckDisplay From(KeyCheckStatus status) => status switch
    {
        KeyCheckStatus.Accepted => new(status, "Accepted", CanRetry: false),
        KeyCheckStatus.Rejected => new(status, "Wrong key", CanRetry: true),
        KeyCheckStatus.Unreachable => new(status, "No connection", CanRetry: true),
        _ => throw new ArgumentOutOfRangeException(nameof(status), status, null),
    };
}

public sealed record ApiKeySaveResult(bool Saved, KeyCheckDisplay Deepgram, KeyCheckDisplay Groq);

/// <summary>Checks API keys before saving them, keeping previously working keys when a check fails.</summary>
public sealed class ApiKeySettings(KeyStore store, Func<ApiKeys, CancellationToken, Task<ApiKeyCheckResult>> check)
{
    public ApiKeys? Load() => store.Load();

    public async Task<ApiKeySaveResult> CheckAndSaveAsync(string deepgram, string groq, CancellationToken ct = default)
    {
        var candidate = new ApiKeys(deepgram.Trim(), groq.Trim());
        var checkedKeys = await check(candidate, ct);
        var saved = checkedKeys is { Deepgram: KeyCheckStatus.Accepted, Groq: KeyCheckStatus.Accepted };
        if (saved)
            store.Save(candidate);

        return new ApiKeySaveResult(
            saved,
            KeyCheckDisplay.From(checkedKeys.Deepgram),
            KeyCheckDisplay.From(checkedKeys.Groq));
    }
}
