# Map: Voice dictation (Wispr Flow-style)

Label: wayfinder:map

## Destination

A buildable spec for a personal, English-only **Windows v1** of the core Dictation: Cleaned Text appears in any app within ~2 s of releasing the Trigger, using cloud speech-to-text and cloud cleanup, with an architecture Android (and later iOS) can reuse, and one that a backend can slot into before the app is shared with other people.

**Reached 2026-12-11:** [spec.md](spec.md).

## Notes

- The user knows Python, Java and C#; open to learning Kotlin/Swift where a platform demands it.
- Learning is part of the goal: every session explains the concepts behind a decision before asking the user to decide. Deeper study goes through `/teach` in a separate folder (e.g. `AFKeyboard-learning`), never this repo. The user types `/wait-what` when lost.
- Use the terms in `GLOSSARY.md` (Dictation, Trigger, Raw Transcript, Cleaned Text, Insertion).
- Hardware: Windows PC and an Android phone. No Mac, no iPhone.
- v1 bar: daily use in any Windows app, ~2 s from Trigger release to Insertion, English only, good enough to prefer speaking over typing a paragraph.
- Grilling tickets: call the Skill tool for "grilling" and "domain-modeling".
- **Standing goal: the app will be shared with other people later** (invited users first, public later). This map builds a single-user v1 with direct API calls, but no decision here may make that harder: keep every provider call behind the `Pipeline/` seam, keep secrets out of the repo, and keep no audio after delivery. Never give the app to anyone else until a backend exists (see ticket 09).

## Decisions so far

<!-- one line per resolved ticket: [title](issues/NN-slug.md): gist -->
- [Which cloud speech-to-text providers fit?](issues/01-cloud-speech-to-text-providers.md): all cost under $1/month for personal use; Groq Whisper is cheapest, Deepgram has streaming; pick on measured latency.
- [Which cloud LLMs fit the cleanup step?](issues/02-cloud-cleanup-llms.md): cost is negligible; latency is unmeasured; Gemini Flash-Lite can go from audio to Cleaned Text in one call.
- [How does a Windows app capture a Trigger, record, and insert text?](issues/03-windows-trigger-recording-insertion.md): low-level keyboard hook for hold-to-talk; WASAPI WAV recording; clipboard-paste vs SendInput typing, both fail silently in admin windows.
- [Which mobile constraints shape the architecture?](issues/04-mobile-constraints-on-architecture.md): Android keyboard can do the whole Dictation itself; iOS keyboards can't record at all; keep audio source and text sink separate and secrets off the device.
- [Which speech-to-text and cleanup providers do we pick?](issues/05-pick-providers.md): two-step, upload-after first; shortlist Groq+Groq (default), Deepgram+Groq Llama, Gemini one-call for ticket 06 to measure.
- [Does the cloud pipeline hit 2 s with your voice?](issues/06-latency-prototype.md): yes: Deepgram Nova-3 + Groq gpt-oss-20b cleanup, median 1.05 s with upload-after (no streaming needed) (cleanup model later changed to gpt-oss-120b by [What should the cleanup prompt do?](issues/12-cleanup-prompt.md), ~1.3 s); Gemini one-call dropped for inventing sentences.
- [Which Windows stack?](issues/07-windows-stack.md): C# on .NET 10 with WinForms (tray + overlay), NAudio, hand-written P/Invoke for hook/SendInput/clipboard, HttpClient; one project, personal .exe only.
- [How does the Trigger feel?](issues/08-trigger-feel.md): hold Right Alt to talk, double-tap for Hands-free (2 min cap), Esc cancels, taps under 300 ms dropped; overlay pill with mic level, thinking and red error states.
- [Direct API calls or a shared backend?](issues/09-architecture-direct-or-backend.md): direct calls to Deepgram and Groq behind one `Pipeline/` seam; keys in DPAPI via a settings window; cleanup prompt is one repo file embedded at build; a backend comes first in the later sharing map.
- [How can Deepgram get your words right more often?](issues/10-speech-to-text-accuracy.md): send 16 kHz mono raw WAV and a fixed `keyterm` list (only real accuracy lever, +$0.0013/min); request options only change formatting; A/B regional language code.
- [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md): one retry then red pill; Raw Transcript if cleanup fails; silent audio never uploaded; clipboard fallback when focus changed or target is admin; failed audio kept in memory for tray "Retry last Dictation".
- [What should the cleanup prompt do?](issues/12-cleanup-prompt.md): faithful cleanup (fillers, stutters, self-corrections, punctuation; no rewording, no guessing at mis-hearings, never act on the transcript, empty for filler-only) on Groq gpt-oss-120b low effort, replacing the 20b pick; first prompt file is `cleanup-prompt.txt`.
- [How do we test Dictation on Windows?](issues/13-testing-strategy.md): xUnit on a pure Trigger state machine, faked-HTTP Pipeline failures and silence fixtures; hand-run golden set of ~10 own Dictations against real providers (audio gitignored); manual checklist for Notepad, Chrome, VS Code, Discord, admin window; no CI.
- [How does Insertion put the text in?](issues/14-insertion-method.md): type with one `SendInput` Unicode call (clipboard untouched), clipboard only for the fallbacks in [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md); line breaks become spaces; VS Code auto-close is a checklist risk.

## Not yet specified

<!-- all fog graduated into tickets 10-13 on 2026-12-08; add new patches here as they appear -->

## Out of scope

- iOS build: no Mac or iPhone available (architecture must still not rule it out; see ticket 04).
- Android build: gets its own map after this destination. That map also owns storing API keys on the phone and the route from the Windows v1 to Android, so this map doesn't wait on them.
- Extras: personal dictionary, snippets, voice commands, Dictation history, per-app tones.
- Sharing the app with other people: its own later map, which **starts with a backend** (direct calls put keys on the device). Leanings for it are in [Direct API calls or a shared backend?](issues/09-architecture-direct-or-backend.md): full proxy, C# ASP.NET Core, invited users with per-user tokens first.
- Accounts, billing, app-store release.
- Languages other than English.
- On-device speech or cleanup models (possible later upgrade).
