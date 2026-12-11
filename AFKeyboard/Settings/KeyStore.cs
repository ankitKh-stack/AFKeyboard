using System.Security.Cryptography;
using System.Text.Json;

namespace AFKeyboard.Settings;

public sealed record ApiKeys(string Deepgram, string Groq);

/// <summary>The Deepgram and Groq keys, encrypted with DPAPI for the current Windows user.</summary>
public sealed class KeyStore(string directory)
{
    public static string DefaultDirectory =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "AFKeyboard");

    private string FilePath => Path.Combine(directory, "keys.bin");

    public ApiKeys? Load()
    {
        if (!File.Exists(FilePath)) return null;
        try
        {
            var json = ProtectedData.Unprotect(File.ReadAllBytes(FilePath), null, DataProtectionScope.CurrentUser);
            return JsonSerializer.Deserialize<ApiKeys>(json);
        }
        catch (Exception e) when (e is CryptographicException or JsonException)
        {
            return null; // corrupt, or written by another Windows user: ask for the keys again
        }
    }

    public void Save(ApiKeys keys)
    {
        Directory.CreateDirectory(directory);
        var json = JsonSerializer.SerializeToUtf8Bytes(keys);
        File.WriteAllBytes(FilePath, ProtectedData.Protect(json, null, DataProtectionScope.CurrentUser));
    }
}
