# Ship through the Microsoft Store, sign our own installer later

We distribute an MSIX package through the Microsoft Store, with a private audience of invited Microsoft accounts, because it is the only route that gives signing, updates and a trusted install for free. Our own signed `Setup.exe` was the alternative; it costs money every year, so it stays in reserve.

Confirmed viable on 2026-12-17 (#14): AFKeyboard installed from a `runFullTrust` MSIX package, launched from the Start menu, and full Dictation (Right Alt hold, Hands-free, Esc cancel, no menu-bar activation, Insertion and clipboard restore) worked in Notepad, Chrome, VS Code and Discord. Current Microsoft Store policies do not rule out a global keyboard hook (`SetWindowsHookEx`), `SendInput`, or sending audio to third-party APIs.

## Consequences

- Going public is one-way: a product published to a public audience can't return to a private one.
- On a clean machine, files the packaged app creates under `%APPDATA%\AFKeyboard` (`keys.bin`, `vocabulary.txt`) are redirected to `%LOCALAPPDATA%\Packages\<PackageFamilyName>\LocalCache\Roaming\AFKeyboard` and removed on uninstall. If `%APPDATA%\AFKeyboard` already exists from an unpacked install, Windows reads and writes that folder directly instead.
- Partner Center submission requires justifying the `runFullTrust` restricted capability (even for a private audience) and providing a privacy policy (Store Policy 10.5) disclosing microphone capture and transmission to Deepgram and Groq.

## Signing our own installer later

Prices and eligibility checked 2026-12-16. Nothing in the app needs to change.

1. Build a `Setup.exe` with a free installer tool such as Inno Setup.
2. Get a signing identity: Microsoft Artifact Signing ($9.99/month; individuals in the US and Canada only) or an OV certificate from a certificate authority (about $150–300/year).
3. Sign both `AFKeyboard.exe` and `Setup.exe` with `signtool`, with a timestamp, as a step in the build.
4. Publish `Setup.exe` on the download page. New files may still get a SmartScreen warning until they build up a reputation.
