# 10: Daily-driver release

**What to build:** The user can run AFKeyboard every day from a self-built .exe, and the hands-on checks from the testing decision have been run once. Spec: `.scratch/voice-dictation/spec.md` §9, §10.

**Blocked by:** 05, 06, 07, 08

**Status:** ready-for-agent

- [ ] `dotnet publish` produces a single runnable .exe; an optional Startup-folder shortcut launches it at login
- [ ] A manual checklist document exists, per the testing decision
- [ ] The checklist passes in Notepad, Chrome, VS Code (no doubled quotes or brackets from auto-close) and Discord (no early send)
- [ ] It also passes: admin window, window switch, Right Alt never opens a menu bar, Esc while recording and processing, muted/unplugged mic, Wi-Fi off
- [ ] Anything the checklist finds is fixed or written up as a new ticket
