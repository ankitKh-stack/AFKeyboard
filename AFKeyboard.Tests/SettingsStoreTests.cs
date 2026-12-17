using AFKeyboard.Settings;
using AFKeyboard.Trigger;

namespace AFKeyboard.Tests;

public sealed class SettingsStoreTests : IDisposable
{
    private readonly string _dir = Path.Combine(Path.GetTempPath(), "AFKeyboard.Tests", Guid.NewGuid().ToString("N"));

    public void Dispose()
    {
        if (Directory.Exists(_dir)) Directory.Delete(_dir, recursive: true);
    }

    [Fact]
    public void Missing_settings_file_gives_defaults()
    {
        var settings = new SettingsStore(_dir).Load();

        Assert.Equal(TriggerKey.RightAlt, settings.TriggerKey);
        Assert.True(settings.SoundsEnabled);
    }

    [Fact]
    public void Saved_settings_load_back_from_a_new_store()
    {
        var saved = new AppSettings(TriggerKey.RightCtrl, SoundsEnabled: false);

        new SettingsStore(_dir).Save(saved);

        Assert.Equal(saved, new SettingsStore(_dir).Load());
    }

    [Fact]
    public void Corrupt_settings_file_gives_defaults()
    {
        Directory.CreateDirectory(_dir);
        File.WriteAllText(Path.Combine(_dir, "settings.json"), "{ not valid json");

        Assert.Equal(AppSettings.Default, new SettingsStore(_dir).Load());
    }

    [Fact]
    public void Unknown_trigger_key_in_settings_file_gives_defaults()
    {
        Directory.CreateDirectory(_dir);
        File.WriteAllText(Path.Combine(_dir, "settings.json"), """{"TriggerKey": "LeftShift", "SoundsEnabled": false}""");

        Assert.Equal(AppSettings.Default, new SettingsStore(_dir).Load());
    }

    [Fact]
    public void Out_of_range_numeric_trigger_key_gives_defaults()
    {
        Directory.CreateDirectory(_dir);
        File.WriteAllText(Path.Combine(_dir, "settings.json"), """{"TriggerKey": 999, "SoundsEnabled": false}""");

        Assert.Equal(AppSettings.Default, new SettingsStore(_dir).Load());
    }

    [Fact]
    public void Locked_settings_file_gives_defaults()
    {
        var store = new SettingsStore(_dir);
        store.Save(new AppSettings(TriggerKey.RightCtrl, SoundsEnabled: false));
        using var locked = new FileStream(store.FilePath, FileMode.Open, FileAccess.Read, FileShare.None);

        Assert.Equal(AppSettings.Default, new SettingsStore(_dir).Load());
    }
}
