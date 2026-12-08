# Which Windows stack?

Type: grilling
Status: resolved
Blocked by: 03

## Question

Given ticket 03's findings, what does the Windows v1 get built in: C# (.NET, with a tray app / WPF / WinUI) or Python, and why?

## Answer

Decided with the user on 2026-12-08.

- **C# on .NET 10 (LTS).** The Python prototype from ticket 06 is reference only; its two API calls and cleanup prompt get ported. Why not Python: the GIL can stall the low-level keyboard hook past `LowLevelHooksTimeout`, which makes Windows silently drop the hook, and PyInstaller packaging is bulky and gets flagged by antivirus. C# also gets the user closer to Kotlin.
- **WinForms** for the tray icon (`NotifyIcon`), the recording overlay, and any tiny settings window. WPF needs XAML and has no built-in tray icon. WinUI 3 has no tray icon, is awkward unpackaged, and makes a click-through overlay fiddly. None of them carry over to Android (Jetpack Compose).
- **Libraries:** NAudio for WASAPI recording; hand-written P/Invoke for the low-level hook, `SendInput` and the clipboard (no hook wrapper packages); built-in `HttpClient` for Deepgram and Groq (no vendor SDKs).
- **Distribution:** personal only. A self-built `.exe` with an optional Startup-folder shortcut; no installer, no auto-update, no code signing.
- **Layout:** one project, with folders along ticket 04's seams: `Trigger/`, `Audio/`, `Pipeline/`, `Insertion/`. No separate Core library, because Android will be Kotlin and reuses the shape, not the code. Where the pipeline runs is left to ticket 09.
