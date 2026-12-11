# How do we test Dictation on Windows?

Type: grilling
Status: resolved
Blocked by: 11

## Question

Which parts of the Windows v1 get automated tests and which stay manual? Consider the `Pipeline/` seam (recorded audio fixtures against real or faked providers), the Trigger timing rules from ticket 08 (taps under 300 ms, double-tap, Esc), the failure cases from ticket 11, and Insertion into real apps (likely manual: which apps make the checklist?). Is there a small set of recorded Dictations that every change is checked against?

## Answer

Decided with the user on 2026-12-09.

- **Test project:** xUnit in a separate `AFKeyboard.Tests` project beside the app (it never ships). Run `dotnet test` locally before committing. No CI until the sharing/backend map.
- **Trigger rules: automated.** All of ticket 08's timing rules live in one pure state machine: `(KeyDown/KeyUp/Esc, timestamp)` in, actions (`StartRecording`, `Discard`, `Process`, `Cancel`) out. Time is passed in, never read from the clock. The low-level hook only forwards events to it. Every rule gets a unit test: taps under 300 ms dropped, the 400 ms double-tap opening Hands-free, the 2-minute cap, Esc cancelling, and presses ignored while busy.
- **Failure cases: automated, offline.** Tests go through `Pipeline/` with a fake `HttpMessageHandler` and check the outcome it returns, not the pill. Each of ticket 11's rules gets a test: the 5 s timeout, one retry on a connection error, 5xx or 429, no retry on 401, Raw Transcript inserted when cleanup fails, and an empty transcript leading to "Didn't catch that".
- **Silence check: automated.** The peak-level check is a pure function, WAV in, yes or no out. It's tested on three committed fixtures (silence, all-zero muted mic, quiet speech) so a threshold re-tune can't silently start eating soft speech.
- **Golden set: real providers, run by hand.** About 10 of the user's own Dictations, covering names/keyterms (ticket 10), numbers, a self-correction, a long Hands-free one and a mumble. Each has an expected note with key words that must appear and a length limit (no exact match, since the LLM wording varies). `dotnet test --filter Golden` runs them through Deepgram + Groq and prints Raw Transcript, Cleaned Text and latency, flagging misses. Run it after any change to the cleanup prompt, keyterms or provider settings, never on every build (it needs the keys). The recordings from [What should the cleanup prompt do?](12-cleanup-prompt.md) can seed it.
- **Where voice audio lives:** a gitignored `testdata/voice/` folder, on this PC only (the user backs it up). The expected notes are committed. The silence fixtures contain no voice, so they're committed.
- **Insertion and the hook: manual.** A `docs/manual-checklist.md` is run before daily-driving a new build.
  - Apps: Notepad, Chrome, VS Code, Discord.
  - An elevated (admin) Notepad: expect "Copied, press Ctrl+V".
  - Switching windows mid-Dictation: expect "Copied, window changed".
  - Right Alt never opens a menu bar, Esc cancels, a muted or unplugged mic shows "No sound, check mic", and Wi-Fi off shows "No connection".
