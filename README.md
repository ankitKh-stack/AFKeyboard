# AFKeyboard

A Windows voice dictation tray app. Hold **Right Alt**, speak, release, and Cleaned Text appears at the cursor of whatever app you're in, typically about 1.3 s after release.

Speech goes to Deepgram (nova-3) for the Raw Transcript, then to Groq (`openai/gpt-oss-120b`) for cleanup: filler words removed, punctuation and formatting fixed. English only, invite-only, your own API keys.

> No API keys ship with the app: each person enters their own ([ADR 0001](docs/adr/0001-users-bring-their-own-keys.md)).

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
- Done: opens like any other app ([#12](https://github.com/ankitKh-stack/AFKeyboard/issues/12)): one script installs it to the Start menu and starts it at sign-in, see [Install, update and remove](#install-update-and-remove).

## Requirements

- Windows 10 or 11
- [.NET 10 SDK](https://dotnet.microsoft.com/download)
- Your own [Deepgram](https://deepgram.com) and [Groq](https://groq.com) API keys
- Windows mic privacy set to allow desktop apps (Settings → Privacy & security → Microphone). If it's blocked, every Dictation shows "No sound, check mic".

## Build and run

```powershell
dotnet run --project AFKeyboard
```

This is for development; for daily use, [install it](#install-update-and-remove). Only one copy runs at a time, so exit AFKeyboard from the tray first.

On first run with no keys, setup opens: API keys, microphone, Trigger key, Vocabulary, then a practice Dictation. Only the keys are required. It opens again until both keys are saved; after that, use the tray icon to open the main window.

```powershell
dotnet test
```

Runs the offline xUnit tests. There's no CI, so run them before committing.

### Vocabulary

If a name or word keeps being mis-heard, add it under **Vocabulary…** in the tray menu, one per line, spelled the way you want it. It applies from the next Dictation. The list starts empty.

Keep it to the 20–50 words that matter most. Deepgram limits the list, so the window refuses one that's too long: expect room for about 50 single names or 30 full names.

### Golden set

```powershell
dotnet test --filter Golden
```

Run this after any change to the cleanup prompt, the golden set's terms or a provider setting. It uses its own list of terms (in `GoldenTests.cs`) rather than your Vocabulary, your stored API keys and the real Deepgram and Groq, so a plain `dotnet test` leaves it out. Each case prints its Raw Transcript, Cleaned Text and latency, with a `MISS` line for anything missing, unwanted or too long.

- Nine text cases go through cleanup only.
- Your own recordings go through the whole pipeline. They live in `testdata/voice/`, which is gitignored: back it up yourself.
- Recordings of silence from the phone must give no text, see [Android](#android). Without any, that one test fails with "No data found".

To add a recording, save a WAV there (Windows Sound Recorder can, with its format set to WAV) and add its expected note to `VoiceNotes` in `AFKeyboard.Tests/GoldenTests.cs`.

### Install, update and remove

```powershell
powershell -ExecutionPolicy Bypass -File install.ps1
```

Run it from the repo root, in a normal (not admin) terminal. It builds AFKeyboard, installs it to `%LOCALAPPDATA%\Programs\AFKeyboard`, adds it to the Start menu, sets it to start when you sign in, and opens it. It uses the .NET 10 runtime that came with the SDK. No signing or auto-update.

- **Update:** run it again after code changes. It closes AFKeyboard if it's open and starts the new version. Your API keys and Vocabulary are kept.
- **Don't start at sign-in:** turn AFKeyboard off in Windows Settings → Apps → Startup. Updates leave it off. (The switch in the app's own Settings is only in the [package](#package).)
- **Remove:** exit AFKeyboard from the tray, then run:

```powershell
Remove-Item -Recurse "$env:LOCALAPPDATA\Programs\AFKeyboard", "$([Environment]::GetFolderPath('Programs'))\AFKeyboard.lnk", "$([Environment]::GetFolderPath('Startup'))\AFKeyboard.lnk"
```

That keeps your API keys and Vocabulary. To delete them too:

```powershell
Remove-Item -Recurse "$env:APPDATA\AFKeyboard"
```

### Package

```powershell
powershell -ExecutionPolicy Bypass -File package.ps1
```

Makes `AFKeyboard\bin\AFKeyboard-<version>.msix`, the package other people install, with .NET included. It needs the Windows SDK. Raise `<Version>` in `AFKeyboard/AFKeyboard.csproj` for every package: Windows only updates to a higher one.

The Store signs the package. To try it on a PC first, sign it yourself. Once, make a certificate:

```powershell
$cert = New-SelfSignedCertificate -Type Custom -Subject 'CN=AFKeyboard' -KeyUsage DigitalSignature -CertStoreLocation Cert:\CurrentUser\My -TextExtension '2.5.29.37={text}1.3.6.1.5.5.7.3.3', '2.5.29.19={text}'
Export-Certificate -Cert $cert -FilePath "$env:TEMP\AFKeyboard.cer"
```

Trust it, from an admin terminal:

```powershell
Import-Certificate "$env:TEMP\AFKeyboard.cer" -CertStoreLocation Cert:\LocalMachine\TrustedPeople
```

Then for each package, from a normal terminal in the repo root:

```powershell
$msix = 'AFKeyboard\bin\AFKeyboard-1.0.0.msix'
$signtool = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.0.26100.0\x64\signtool.exe"
& $signtool sign /fd SHA256 /n AFKeyboard $msix
Add-AppxPackage $msix
```

Remove the local build first: only one copy runs at a time. When you're done, uninstall the package and delete the certificate from both places (`CurrentUser\My` and, as admin, `LocalMachine\TrustedPeople`).

Run the [manual checklist](docs/manual-checklist.md) on a new build before relying on it.

### Android

The Android app is a separate Kotlin app in `android/` ([ADR 0005](docs/adr/0005-separate-kotlin-android-app.md)), for Android 13 and newer. It's being built: [the spec](https://github.com/ankitKh-stack/AFKeyboard/issues/29) lists what's coming.

You need JDK 17 and the Android SDK (platform 35 and build-tools 35.0.0). If `ANDROID_HOME` isn't set, put the SDK's path in `android/local.properties`:

```properties
sdk.dir=C\:/Program Files (x86)/Android/android-sdk
```

Run these from `android/`. To install it or update it on a phone connected over USB, with USB debugging on:

```powershell
.\gradlew installDebug
```

To build without a phone (the APK lands in `app/build/outputs/apk/debug/`):

```powershell
.\gradlew assembleDebug
```

To run the offline tests, which need no phone or keys:

```powershell
.\gradlew testDebugUnitTest
```

To check that silence never becomes text, record some on the phone and send it through the real providers. Put the phone on USB with the app installed and a text field open, run the first command once for each scene (`quiet-room`, `noisy-room`, `voices`, `fingers`), then run the test from the repo root:

```powershell
.\record-silence.ps1 quiet-room
```

```powershell
dotnet test --filter "Golden&Phone_silence"
```

It uses the keys stored by the Windows app, and prints what each recording became. Any text fails, except from `voices` (a TV or people nearby), which is only printed.

Open AFKeyboard on the phone, enter your Deepgram and Groq keys, allow the microphone and turn AFKeyboard on in Accessibility settings. A bubble then appears beside the keyboard in text fields (never password fields): hold it, speak and let go.

### Website

`site/` is the public page and privacy policy: plain HTML, so open `site/index.html` to preview it. Before publishing, replace every `CONTACT-EMAIL` in it with the address to publish. Then run the **Publish website** workflow on GitHub; it needs Pages set to deploy from GitHub Actions. If you change what the app sends or saves, update `site/privacy.html` too.

## Layout

| Path | What it holds |
|---|---|
| `AFKeyboard/` | The app: `Program.cs`, `TrayApp.cs`, `UI/` (the main window and setup), `Settings/` (DPAPI key storage, the Vocabulary and settings files, start at sign-in) |
| `AFKeyboard.Tests/` | xUnit tests; never ships |
| `install.ps1` | Installs or updates a local build for the current user |
| `package.ps1`, `packaging/` | Builds the MSIX package: its manifest, logo images and the script that draws them |
| `android/` | The Android app; it builds from the same cleanup prompt file as Windows |
| `site/` | The public website and privacy policy |
| `GLOSSARY.md` | Domain terms |
| `AFKeyboard/Trigger/` | Right Alt keyboard hook |
| `AFKeyboard/Audio/` | Mic recording to 16 kHz mono WAV, in memory; the silence check |
| `AFKeyboard/Pipeline/` | Deepgram + Groq, the cleanup prompt and the keyterm limit (the only code that knows the providers) |
| `AFKeyboard/Insertion/` | Pastes Cleaned Text into the target window, or leaves it on the clipboard |
| `.scratch/voice-dictation/` | Spec, design tickets, golden cleanup cases |
| `docs/manual-checklist.md` | Hands-on checks for a new build |
| `docs/agents/` | Notes for coding agents (issue tracker, labels, domain docs) |

## Privacy

- API keys are encrypted with DPAPI (current Windows user) under `%APPDATA%\AFKeyboard`. Never in a config file, the repo or logs.
- On Android, API keys are encrypted with a key held by Android Keystore and left out of backups and device transfer.
- Your Vocabulary is plain text in `%APPDATA%\AFKeyboard\vocabulary.txt`, never in the repo. All of it is sent to Deepgram with each Dictation.
- Audio stays in memory only and is never written to disk. A failed Dictation's audio, and the last text, are kept in memory until the next Dictation is processed or the app exits, so you can retry or copy from the tray.
- The golden set's recordings are the exception: files you save yourself in `testdata/voice/`, never committed. So are the phone recordings that `android/record-silence.ps1` collects in `testdata/phone-silence/`: only while that script runs (15 minutes at most), a debug build also keeps what it sends on the phone, until the script has copied it.
- Each Dictation's audio is sent to Deepgram and its transcript to Groq.
