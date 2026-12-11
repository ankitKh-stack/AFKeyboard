# 01: Tray app with API key settings

**What to build:** The app runs as a Windows tray icon. On first run (no keys stored) a small settings window opens and asks for the Deepgram and Groq API keys; they are stored encrypted for the current user and survive a restart. The test project exists beside the app. Spec: `.scratch/voice-dictation/spec.md` §2, §8.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] A .NET 10 WinForms app runs with a tray icon whose menu has Settings… and Exit
- [ ] With no keys stored, the settings window opens on start; Settings… reopens it
- [ ] Keys are encrypted with DPAPI (current user), never written in plain text, to the repo, or to logs
- [ ] Keys survive an app restart
- [ ] An xUnit test project runs with `dotnet test`; a test covers the key store round-trip
