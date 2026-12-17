using System.Diagnostics;
using System.Text.Json;
using System.Text.Json.Serialization;
using AFKeyboard.Trigger;

namespace AFKeyboard.Settings;

public sealed record AppSettings(TriggerKey TriggerKey = TriggerKey.RightAlt, bool SoundsEnabled = true)
{
    public static AppSettings Default { get; } = new();
}

/// <summary>User preferences (Trigger key and sounds) stored as plain JSON.</summary>
public sealed class SettingsStore(string directory)
{
    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        WriteIndented = true,
        Converters = { new JsonStringEnumConverter() },
    };

    public string FilePath => Path.Combine(directory, "settings.json");

    public AppSettings Load()
    {
        if (!File.Exists(FilePath)) return AppSettings.Default;
        try
        {
            var loaded = JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(FilePath), JsonOptions);
            return loaded is not null && Enum.IsDefined(loaded.TriggerKey) ? loaded : AppSettings.Default;
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or JsonException)
        {
            Trace.WriteLine($"AFKeyboard: settings not readable, using defaults: {e.Message}");
            return AppSettings.Default;
        }
    }

    public void Save(AppSettings settings)
    {
        Directory.CreateDirectory(directory);
        File.WriteAllText(FilePath, JsonSerializer.Serialize(settings, JsonOptions));
    }
}
