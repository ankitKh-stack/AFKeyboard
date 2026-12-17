using System.Reflection;
using System.Text;

namespace AFKeyboard.Diagnostics;

public enum ProblemStep
{
    Microphone,
    SpeechToText,
    Cleanup,
    Insertion,
    Copy,
    KeyCheckDeepgram,
    KeyCheckGroq,
    SettingsSave,
}

public enum ProblemKind
{
    NoConnection,
    Timeout,
    BadApiKey,
    ServiceError,
    InvalidResponse,
    NothingHeard,
    NoSound,
    MicFailed,
    ClipboardBlocked,
    StorageError,
    UnexpectedError,
}

/// <summary>
/// A safe, structured error entry with no free-form text, so speech, Vocabulary, keys and provider bodies
/// can never enter the copied problem report.
/// </summary>
public sealed record ProblemEntry(
    DateTimeOffset Timestamp,
    ProblemStep Step,
    ProblemKind Kind,
    int? HttpStatus = null);

/// <summary>
/// In-memory ring of recent safe error records formatted for "Copy problem details".
/// Nothing is written to disk or sent automatically.
/// </summary>
public sealed class ProblemLog(int maxEntries = 20, Func<DateTimeOffset>? clock = null)
{
    private readonly int _maxEntries = Math.Max(1, maxEntries);
    private readonly Func<DateTimeOffset> _clock = clock ?? (() => DateTimeOffset.UtcNow);
    private readonly object _sync = new();
    private readonly Queue<ProblemEntry> _entries = new();

    public void Record(ProblemStep step, ProblemKind kind, int? httpStatus = null)
    {
        var entry = new ProblemEntry(_clock(), step, kind, httpStatus);
        lock (_sync)
        {
            while (_entries.Count >= _maxEntries)
                _entries.Dequeue();
            _entries.Enqueue(entry);
        }
    }

    public string FormatReport() => FormatReport(AppVersion(), WindowsVersion());

    public string FormatReport(string appVersion, string windowsVersion)
    {
        ProblemEntry[] snapshot;
        lock (_sync)
            snapshot = [.. _entries];

        var sb = new StringBuilder();
        sb.AppendLine($"AFKeyboard {appVersion}");
        sb.AppendLine($"Windows: {windowsVersion}");
        if (snapshot.Length == 0)
        {
            sb.Append("Recent errors: none");
            return sb.ToString();
        }

        sb.AppendLine("Recent errors:");
        foreach (var entry in snapshot)
        {
            sb.Append("- ")
              .Append(entry.Timestamp.ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ"))
              .Append(" | ")
              .Append(FormatStep(entry.Step))
              .Append(" | ")
              .Append(FormatKind(entry.Kind));
            if (entry.HttpStatus is { } status)
                sb.Append(" | HTTP ").Append(status);
            sb.AppendLine();
        }

        return sb.ToString().TrimEnd();
    }

    public static string AppVersion()
    {
        var asm = typeof(ProblemLog).Assembly;
        var info = asm.GetCustomAttribute<AssemblyInformationalVersionAttribute>()?.InformationalVersion;
        if (!string.IsNullOrWhiteSpace(info))
        {
            var plus = info.IndexOf('+');
            return plus > 0 ? info[..plus] : info;
        }
        return asm.GetName().Version?.ToString(3) ?? "1.0.0";
    }

    public static string WindowsVersion() => Environment.OSVersion.VersionString;

    private static string FormatStep(ProblemStep step) => step switch
    {
        ProblemStep.Microphone => "microphone",
        ProblemStep.SpeechToText => "speech-to-text",
        ProblemStep.Cleanup => "cleanup",
        ProblemStep.Insertion => "insertion",
        ProblemStep.Copy => "copy",
        ProblemStep.KeyCheckDeepgram => "key-check-deepgram",
        ProblemStep.KeyCheckGroq => "key-check-groq",
        ProblemStep.SettingsSave => "settings-save",
        _ => step.ToString().ToLowerInvariant(),
    };

    private static string FormatKind(ProblemKind kind) => kind switch
    {
        ProblemKind.NoConnection => "no-connection",
        ProblemKind.Timeout => "timeout",
        ProblemKind.BadApiKey => "bad-api-key",
        ProblemKind.ServiceError => "service-error",
        ProblemKind.InvalidResponse => "invalid-response",
        ProblemKind.NothingHeard => "nothing-heard",
        ProblemKind.NoSound => "no-sound",
        ProblemKind.MicFailed => "mic-failed",
        ProblemKind.ClipboardBlocked => "clipboard-blocked",
        ProblemKind.StorageError => "storage-error",
        ProblemKind.UnexpectedError => "unexpected-error",
        _ => kind.ToString().ToLowerInvariant(),
    };
}
