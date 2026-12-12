# Regenerates the silence-check fixtures: synthetic 16 kHz mono 16-bit WAVs, so no real voice is committed.
# Levels come from the user's own mic (prototype-12 recordings): pauses peak ~0.00003-0.0004, normal Dictations 0.18-0.35.
#   silence.wav       room noise at the mic's pause level (peak ~0.0004)
#   muted.wav         all zeros, as a muted or privacy-blocked mic delivers
#   quiet-speech.wav  voiced syllables (140 Hz with harmonics) peaking ~0.02, about 9x quieter than the softest real Dictation
# Run from this folder: powershell -NoProfile -ExecutionPolicy Bypass -File make-silence-fixtures.ps1
Add-Type -TypeDefinition @"
using System; using System.IO;
public static class SilenceFixtures {
    const int Rate = 16000;
    static void Write(string path, short[] s) {
        using (var w = new BinaryWriter(File.Create(path))) {
        w.Write("RIFF".ToCharArray()); w.Write(36 + s.Length * 2); w.Write("WAVE".ToCharArray());
        w.Write("fmt ".ToCharArray()); w.Write(16); w.Write((short)1); w.Write((short)1); w.Write(Rate); w.Write(Rate * 2); w.Write((short)2); w.Write((short)16);
        w.Write("data".ToCharArray()); w.Write(s.Length * 2);
        foreach (var x in s) w.Write(x);
        }
    }
    static double Noise(Random r, double peak) { return (r.NextDouble() * 2 - 1) * peak; }
    public static void Make(string dir) {
        var r = new Random(6);
        var n = Rate * 3 / 2;
        var silence = new short[n];
        for (var i = 0; i < n; i++) silence[i] = (short)(Noise(r, 0.0004) * 32767);
        Write(Path.Combine(dir, "silence.wav"), silence);
        Write(Path.Combine(dir, "muted.wav"), new short[n]);
        var speech = new short[n];
        for (var i = 0; i < n; i++) {
            var t = (double)i / Rate;
            var syllable = Math.Max(0, Math.Sin(Math.PI * t * 4)); // four 250 ms syllables a second, with gaps
            var voice = 0.0;
            for (var h = 1; h <= 5; h++) voice += Math.Sin(2 * Math.PI * 140 * h * t) / h;
            speech[i] = (short)((0.03 * syllable * voice / 2.3 + Noise(r, 0.0004)) * 32767);
        }
        Write(Path.Combine(dir, "quiet-speech.wav"), speech);
    }
}
"@
[SilenceFixtures]::Make($PSScriptRoot)
