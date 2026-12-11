using System.Text;
using AFKeyboard.Settings;

namespace AFKeyboard.Tests;

public sealed class KeyStoreTests : IDisposable
{
    private readonly string _dir = Path.Combine(Path.GetTempPath(), "AFKeyboard.Tests", Guid.NewGuid().ToString("N"));

    public void Dispose()
    {
        if (Directory.Exists(_dir)) Directory.Delete(_dir, recursive: true);
    }

    [Fact]
    public void Empty_store_has_no_keys()
    {
        Assert.Null(new KeyStore(_dir).Load());
    }

    [Fact]
    public void Unreadable_key_file_counts_as_no_keys()
    {
        Directory.CreateDirectory(_dir);
        File.WriteAllText(Path.Combine(_dir, "keys.bin"), "not a DPAPI blob");

        Assert.Null(new KeyStore(_dir).Load());
    }

    [Fact]
    public void Saved_keys_load_back_from_a_new_store_without_plain_text_on_disk()
    {
        var keys = new ApiKeys("dg-secret-123", "gsk_secret-456");

        new KeyStore(_dir).Save(keys);

        Assert.Equal(keys, new KeyStore(_dir).Load());
        var onDisk = Directory.GetFiles(_dir).Select(f => Encoding.UTF8.GetString(File.ReadAllBytes(f)));
        Assert.All(onDisk, text =>
        {
            Assert.DoesNotContain("dg-secret-123", text);
            Assert.DoesNotContain("gsk_secret-456", text);
        });
    }
}
