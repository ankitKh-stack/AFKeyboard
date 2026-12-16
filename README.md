# AFKeyboard

A personal Windows voice dictation tray app. Hold **Right Alt**, speak, release, and Cleaned Text appears at the cursor of whatever app you're in, typically about 1.3 s after release.

Speech goes to Deepgram (nova-3) for the Raw Transcript, then to Groq (`openai/gpt-oss-120b`) for cleanup: filler words removed, punctuation and formatting fixed. English only, one user, your own API keys.

> **Personal build. Never share it:** it holds your API keys on the device.

Terms (Dictation, Trigger, Raw Transcript, Cleaned Text, Vocabulary, Insertion) are defined in [GLOSSARY.md](GLOSSARY.md). The full design is in the [Windows v1 spec](.scratch/voice-dictation/spec.md).

## Status

- Done: tray app with Deepgram and Groq key settings, encrypted with DPAPI ([#1](https://github.com/ankitKh-stack/AFKeyboard/issues/1)).
- Done: hold-to-talk Dictation loop ([#2](https://github.com/ankitKh-stack/AFKeyboard/issues/2)): hold Right Alt, speak, release.
- Done: failure handling ([#5](https://github.com/ankitKh-stack/AFKeyboard/issues/5)): provider calls time out after 5 s, and a connection error, 5xx or 429 is retried once; the pill says why a provider failed. Details go to the debug log (view with DebugView). If only cleanup fails, the Raw Transcript is inserted.
- Done: never upload silence ([#6](https://github.com/ankitKh-stack/AFKeyboard/issues/6)): if the recording's peak never rises above about -46 dBFS, or the mic fails, no API call is made and the pill says "No sound, check mic".
- Done: Insertion fallbacks ([#7](https://github.com/ankitKh-stack/AFKeyboard/issues/7)): if another window has focus by the time the text is ready, or the target runs as admin, the text is left on the clipboard and the pill says so.
- Done: recover the last Dictation ([#8](https://github.com/ankitKh-stack/AFKeyboard/issues/8)): the tray menu can retry a failed Dictation or copy the last text again, until the next Dictation is processed (a stray tap or Esc keeps them) or the app exits.
- Done: golden set ([#9](https://github.com/ankitKh-stack/AFKeyboard/issues/9)): known Dictations run through the real providers on demand, see [Golden set](#golden-set).
- Done: editable Vocabulary ([#11](https://github.com/ankitKh-stack/AFKeyboard/issues/11)): add names and words from the tray, see [Vocabulary](#vocabulary).
- Planned: the rest of the v1 tickets, see [open issues](https://github.com/ankitKh-stack/AFKeyboard/issues).

## Requirements

- Windows 10 or 11
- [.NET 10 SDK](https://dotnet.microsoft.com/download)
- Your own [Deepgram](https://deepgram.com) and [Groq](https://groq.com) API keys
- Windows mic privacy set to allow desktop apps (Settings → Privacy & security → Microphone). If it's blocked, every Dictation shows "No sound, check mic".

## Build and run

```powershell
dotnet run --project AFKeyboard
```

On first run with no keys, the settings window opens: paste both keys once. After that, use the tray icon to reopen it.

```powershell
dotnet test
```

Runs the offline xUnit tests. There's no CI, so run them before committing.

### Vocabulary

If a name or word keeps being mis-heard, add it under **Vocabulary…** in the tray menu, one per line, spelled the way you want it. It applies from the next Dictation. The list starts with 20 built-in terms, which you can edit or remove.

Keep it to the 20–50 words that matter most. Deepgram limits the list, so the window refuses one that's too long: expect room for about 50 single names or 30 full names.

### Golden set

```powershell
dotnet test --filter Golden
```

Run this after any change to the cleanup prompt, the built-in keyterms or a provider setting. It uses the built-in keyterms rather than your Vocabulary, your stored API keys and the real Deepgram and Groq, so a plain `dotnet test` leaves it out. Each case prints its Raw Transcript, Cleaned Text and latency, with a `MISS` line for anything missing, unwanted or too long.

- Nine text cases go through cleanup only.
- Your own recordings go through the whole pipeline. They live in `testdata/voice/`, which is gitignored: back it up yourself.

To add a recording, save a WAV there (Windows Sound Recorder can, with its format set to WAV) and add its expected note to `VoiceNotes` in `AFKeyboard.Tests/GoldenTests.cs`.

### Daily use

```powershell
dotnet publish AFKeyboard -c Release
```

Builds one file, `AFKeyboard/bin/Release/net10.0-windows/win-x64/publish/AFKeyboard.exe`. It uses the .NET 10 runtime that came with the SDK. Exit AFKeyboard from the tray before publishing again, or the file is locked. No installer, signing or auto-update.

Run the [manual checklist](docs/manual-checklist.md) on a new build before relying on it.

To launch it at sign-in, put a shortcut in the Startup folder (run this from the repo root; delete the shortcut to undo it):

```powershell
$s = (New-Object -ComObject WScript.Shell).CreateShortcut("$([Environment]::GetFolderPath('Startup'))\AFKeyboard.lnk"); $s.TargetPath = "$PWD\AFKeyboard\bin\Release\net10.0-windows\win-x64\publish\AFKeyboard.exe"; $s.Save()
```

## Layout

| Path | What it holds |
|---|---|
| `AFKeyboard/` | The app: `Program.cs`, `TrayApp.cs`, `SettingsForm.cs`, `VocabularyForm.cs`, `Settings/` (DPAPI key storage, the Vocabulary file) |
| `AFKeyboard.Tests/` | xUnit tests; never ships |
| `GLOSSARY.md` | Domain terms |
| `AFKeyboard/Trigger/` | Right Alt keyboard hook |
| `AFKeyboard/Audio/` | Mic recording to 16 kHz mono WAV, in memory; the silence check |
| `AFKeyboard/Pipeline/` | Deepgram + Groq, the cleanup prompt and built-in keyterms (the only code that knows the providers) |
| `AFKeyboard/Insertion/` | Pastes Cleaned Text into the target window, or leaves it on the clipboard |
| `.scratch/voice-dictation/` | Spec, design tickets, golden cleanup cases |
| `docs/manual-checklist.md` | Hands-on checks for a new build |
| `docs/agents/` | Notes for coding agents (issue tracker, labels, domain docs) |

## Privacy

- API keys are encrypted with DPAPI (current Windows user) under `%APPDATA%\AFKeyboard`. Never in a config file, the repo or logs.
- Your Vocabulary is plain text in `%APPDATA%\AFKeyboard\vocabulary.txt`, never in the repo. All of it is sent to Deepgram with each Dictation.
- Audio stays in memory only and is never written to disk. A failed Dictation's audio, and the last text, are kept in memory until the next Dictation is processed or the app exits, so you can retry or copy from the tray.
- The golden set's recordings are the exception: files you save yourself in `testdata/voice/`, never committed.
- Each Dictation's audio is sent to Deepgram and its transcript to Groq.
