# Spec: AFKeyboard Windows v1

The buildable spec at the end of the [voice-dictation map](map.md). Every rule here was decided in one of the map's tickets. The ticket named after a section holds the reasoning; this spec only states what to build. Terms follow [GLOSSARY.md](../../GLOSSARY.md): Dictation, Trigger, Hands-free, Raw Transcript, Cleaned Text, Vocabulary, Insertion.

## 1. What it is

A personal Windows tray app. Hold Right Alt, speak, release, and Cleaned Text appears at the cursor of whatever app you're in, typically ~1.3 s after release (budget ~2 s). It's English only, for one user (the developer), using their own Deepgram and Groq API keys.

**Done means:** daily use in Notepad, Chrome, VS Code and Discord, within ~2 s, good enough to prefer speaking over typing a paragraph.

**Not in v1:** Android/iOS, other languages, snippets, voice commands, history, per-app tones, accounts, billing, an installer package, a main window, auto-update, on-device models. ~~Never give this build to anyone else; sharing starts with a backend.~~ Superseded by [ADR 0001](../../docs/adr/0001-users-bring-their-own-keys.md).

## 2. Stack and layout

*From [Which Windows stack?](issues/07-windows-stack.md) and [Direct API calls or a shared backend?](issues/09-architecture-direct-or-backend.md).*

- C# on **.NET 10**, **WinForms** (tray icon, overlay pill, settings window), **NAudio** (recording), hand-written **P/Invoke** (keyboard hook, `SendInput`, clipboard, window checks), built-in **`HttpClient`** (no vendor SDKs).
- One app project, `AFKeyboard`, with folders along the seams:

| Folder | Owns | Knows about providers? |
|---|---|---|
| `Trigger/` | Keyboard hook + Trigger state machine | No |
| `Audio/` | Recording, mic level, silence check | No |
| `Pipeline/` | Audio in → Cleaned Text or a failure out. Deepgram, Groq, the cleanup prompt, the built-in keyterms and their limit, retries | **Only this folder** |
| `Insertion/` | Putting text into the target window, fallbacks | No |
| UI (tray, pill, settings) | WinForms | No |

- `Pipeline/` exposes one call, roughly `Task<PipelineResult> RunAsync(byte[] wav, CancellationToken)`. The result is either Cleaned Text, Raw Transcript only (cleanup failed), or a failure kind (`NoConnection`, `ServiceError`, `BadApiKey`, `NothingHeard`). A later backend replaces the inside of this folder only.
- A second project, `AFKeyboard.Tests` (xUnit), sits beside it and never ships.

## 3. Trigger

*From [How does the Trigger feel?](issues/08-trigger-feel.md) and [How does a Windows app capture a Trigger, record, and insert text?](issues/03-windows-trigger-recording-insertion.md).*

- **The hook:** a `WH_KEYBOARD_LL` low-level hook on a thread with a message loop. The callback only hands the event to the state machine and returns at once, because Windows silently removes a hook that's slower than `LowLevelHooksTimeout`. It ignores injected events (`LLKHF_INJECTED`), so the app's own typing never triggers it.
- **Key:** Right Alt, fixed in code. Swallow both its key-down and key-up so no menu bar opens. Ignore auto-repeat key-downs.
- **The state machine:** pure logic. It takes `(KeyDown | KeyUp | Esc, timestamp)` and returns actions (`StartRecording`, `Discard`, `Process`, `Cancel`). Time is passed in, never read from the clock.

| Rule | Behaviour |
|---|---|
| Hold-to-talk | Recording runs while held. Release → process. The ~2 s budget starts at release. |
| Short tap | A press under **300 ms** waits up to **400 ms** for a second tap. With no second tap: discard, no API call. |
| Hands-free | A double-tap within 400 ms locks recording on. A single tap ends it and processes. Auto-stop at **2 min**; the pill counts down the last 10 s. |
| Cancel | **Esc** discards the audio while recording, or the result while processing; nothing is inserted. Esc is swallowed only while a Dictation is active. |
| Busy | A Trigger while the previous Dictation is processing is ignored (no queue). |

## 4. Audio

*From [How does a Windows app capture a Trigger, record, and insert text?](issues/03-windows-trigger-recording-insertion.md), [How can Deepgram get your words right more often?](issues/10-speech-to-text-accuracy.md) and [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md).*

- WASAPI shared-mode capture via NAudio, converted to **16 kHz mono 16-bit PCM WAV**, with no noise suppression.
- Publish a live mic level for the pill.
- **Silence check before upload:** if the peak level never rises above a small threshold (tune it during the build), make no API call and show "No sound, check mic". It's a pure function, WAV in, yes or no out.
- Audio lives in memory only. It's never written to disk (see §8).

## 5. Pipeline

*From [Does the cloud pipeline hit 2 s with your voice?](issues/06-latency-prototype.md), [How can Deepgram get your words right more often?](issues/10-speech-to-text-accuracy.md), [What should the cleanup prompt do?](issues/12-cleanup-prompt.md) and [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md).*

Two steps, upload-after (the whole WAV is sent after release, no streaming).

**Step 1: speech-to-text (Deepgram).**
`POST https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en` plus one `keyterm=` parameter per term. Headers: `Authorization: Token <key>`, `Content-Type: audio/wav`, body = the WAV. Leave out `encoding`/`sample_rate` (they come from the WAV header). Don't use `dictation`, `filler_words` or `multi`. The Raw Transcript is `results.channels[0].alternatives[0].transcript`.
- **Keyterms:** the user's whole Vocabulary (§8), sent with every Dictation; there's no retrieval step. It costs +$0.0013/min. Until the user saves their own list, it's the 20 built-in terms in `Pipeline/keyterms.txt`, embedded at build.
- **Limit:** Deepgram rejects a request with more than 500 tokens of keyterms (a 400), and recommends 20–50 terms. It doesn't publish its tokenizer, so the app counts the worst case: 1 per letter, digit or space, 4 per other character, plus 1 per term. *Measured 2026-12-16: ordinary names cost about half that, so the app stops at roughly 50 single names or 30 full names where Deepgram would take about twice as many.*
- Cleanup never sees the Vocabulary: correcting names there could turn a correctly heard word into a similar name.

**Step 2: cleanup (Groq).**
`POST https://api.groq.com/openai/v1/chat/completions` with `model: "openai/gpt-oss-120b"`, `temperature: 0`, `reasoning_effort: "low"`.
- The system message is the cleanup prompt file. The user message is `<transcript>{Raw Transcript}</transcript>`.
- The Cleaned Text is `choices[0].message.content`, trimmed. Empty means filler-only, so nothing is inserted.
- **The prompt file** is [`AFKeyboard/Pipeline/cleanup-prompt.txt`](../../AFKeyboard/Pipeline/cleanup-prompt.txt), embedded at build. It's the single source of truth: Android copies it later, and a future backend will serve it. Its rules: faithful cleanup (remove fillers, stutters, false starts and the wrong half of a self-correction; fix punctuation; lists on one line), never reword, never guess at mis-heard words, never answer or act on the transcript.

**Failures.**

| Case | Behaviour |
|---|---|
| Any provider call | **5 s timeout** |
| Connection error, 5xx, 429 | **One** automatic retry, then fail: "No connection" / "Speech service error" |
| 401 | No retry: "Check API key" |
| Empty or whitespace Raw Transcript | Nothing inserted: "Didn't catch that" (cleanup is never called) |
| Empty Cleaned Text | Nothing inserted: "Didn't catch that" |
| Cleanup fails after a good Raw Transcript | Insert the **Raw Transcript**; amber "Not cleaned" |
| Esc during processing | Cancel the requests; nothing inserted |

Keep one `HttpClient` for the app's lifetime (keep-alive, as ticket 06 measured).

## 6. Insertion

*From [How does Insertion put the text in?](issues/14-insertion-method.md) and [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md).*

1. **At Trigger release**, remember the foreground window (`GetForegroundWindow`).
2. **Before inserting:**
   - **Focus changed** (a different foreground window now): don't insert. Copy to the clipboard; pill "Copied, window changed".
   - **Target is elevated** (its process integrity level is above the app's): don't insert. Copy to the clipboard; pill "Copied, press Ctrl+V". The app never runs as admin.
3. **Otherwise paste it:** replace any line break with a space, snapshot every clipboard format, put the text on the clipboard (marked to stay out of Win+V history and the cloud clipboard), send Ctrl+V with `SendInput`, wait 500 ms, then restore the snapshot. Typing with `KEYEVENTF_UNICODE` was dropped: Windows 11 Notepad garbles any fast burst of typed input (see [ticket 14](issues/14-insertion-method.md)).
4. The pill disappears on success.

## 7. Feedback: overlay pill, sounds, tray

*From [How does the Trigger feel?](issues/08-trigger-feel.md) and [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md).*

- **The pill:** bottom-centre of the focused window's monitor. It never takes focus or catches clicks (no-activate, click-through, topmost).

| State | Pill | Sound |
|---|---|---|
| Recording | Live mic-level bar (also shows a muted or blocked mic); lock icon in Hands-free; 10 s countdown before the 2-min cap | Quiet start sound, no stop sound |
| Processing | Thinking state | — |
| Inserted | Disappears | — |
| Copied (fallback) | Short note, ~2 s | — |
| Not cleaned | Amber note, ~2 s | — |
| Failure | Red, a few words, ~2 s | Error sound |

- **Tray icon** (`NotifyIcon`) menu:
  - **Retry last Dictation**: enabled when the last Dictation failed and its audio is still in memory.
  - **Copy last Dictation**: copies the last Cleaned Text.
  - **Vocabulary…**
  - **Settings…**
  - **Exit**

## 8. Keys, settings and privacy

*From [Direct API calls or a shared backend?](issues/09-architecture-direct-or-backend.md) and [What happens when a Dictation goes wrong?](issues/11-failure-behaviour.md).*

- **Settings window:** two fields, the Deepgram key and the Groq key, pasted once. Both are stored encrypted with **DPAPI** (current user) under `%APPDATA%\AFKeyboard`. Never in a config file, the repo or logs. The only other thing the user can change is the Vocabulary (the Trigger key is fixed).
- **Vocabulary window:** one name or word per line, starting with the built-in terms, any of which can be edited or removed. Blank lines and duplicates (ignoring case) are dropped. A list over the limit (§5) isn't saved, and the window says why. It's stored as plain text in `%APPDATA%\AFKeyboard\vocabulary.txt`, never in the repo, and applies from the next Dictation. If the file is missing, unreadable or over the limit, Dictation uses the built-in terms; if it's unreadable, the window warns before a save replaces it.
- On first run with no keys, open the settings window.
- **No audio after delivery:** audio stays in memory only. A failed Dictation's audio is kept until the next Dictation is processed or the app exits (for Retry); a stray tap or a recording cancelled with Esc doesn't clear it. The last Cleaned Text is kept the same way (for Copy). Nothing is written to disk.

## 9. Testing

*From [How do we test Dictation on Windows?](issues/13-testing-strategy.md).* Run `dotnet test` locally before committing. There's no CI.

- **Automated (xUnit, offline):**
  - Trigger state machine: one test per rule in §3.
  - `Pipeline/` failure rules from §5, through a fake `HttpMessageHandler`.
  - The Vocabulary: loading, saving, the limit, and what's sent to Deepgram.
  - Silence check, on three committed fixtures (silence, all-zero muted mic, quiet speech).
- **Golden set (real providers, run by hand** with `dotnet test --filter Golden`, after any change to the prompt, keyterms or provider settings):
  - The 9 text cases in [golden-cleanup-cases.md](golden-cleanup-cases.md), cleanup only. The question and email cases guard against cleanup acting on the transcript.
  - About 10 of the user's own Dictations in gitignored `testdata/voice/`, starting with the 5 from the cleanup prototype. Each has a committed expected note (must-contain words, a length limit).
  - The run prints Raw Transcript, Cleaned Text and latency, and flags misses. Checks are "contains", never exact matches.
- **Manual checklist** (`docs/manual-checklist.md`), before daily-driving a new build:
  - Dictate into Notepad, Chrome, VS Code (watch for doubled quotes or brackets from auto-close) and Discord (no early send).
  - An elevated Notepad gives "Copied, press Ctrl+V".
  - Switching windows mid-Dictation gives "Copied, window changed".
  - Right Alt never opens a menu bar.
  - Esc cancels, both while recording and while processing.
  - A muted or unplugged mic gives "No sound, check mic".
  - Wi-Fi off gives "No connection".
  - It opens from the Start menu and at sign-in, and opening it twice doesn't start a second copy.

## 10. Build and run

- **`install.ps1`**, run once and again after code changes, without admin rights (it refuses to run as admin): builds one `.exe` (`dotnet publish`), closes AFKeyboard if it's open, copies the `.exe` to `%LOCALAPPDATA%\Programs\AFKeyboard`, puts shortcuts in the Start menu and the Startup folder, and starts it. It never touches `%APPDATA%\AFKeyboard`, so the API keys and Vocabulary survive. No installer package, no signing, no auto-update.
- The user turns off starting at sign-in in Windows' Startup apps settings; running the script again doesn't turn it back on.
- It stays a tray app with no main window. The `.exe`, the Start menu and the tray share one icon, `AFKeyboard/AFKeyboard.ico`.
- **One copy at a time:** opening it while it's running says it's already in the tray, then exits. Two copies would both answer the Trigger.
- Windows mic privacy must allow desktop apps (ticket 06 found it blocked, and silence produced made-up text).

## 11. Tune during the build

These are measured, not decided:

1. The silence threshold (§4).
2. The built-in keyterm list, and their latency effect. *Measured 2026-12-13 on 5 recordings: without the list "Groq" comes back as "Croc"; with it, right every time, and Deepgram is no slower (median 240 ms with, 340 ms without, within the run-to-run noise).*
3. An A/B of a regional `language` code against `en` on your recordings. *Measured 2026-12-13: `en-US`, `en-GB` and `en-IN` gave the same Raw Transcripts as `en` on all 5, so it stays `en`.*
4. Optionally, trimming leading and trailing silence with a 200–300 ms pad.

Hands-on checks the research couldn't settle: games, IME and UWP text boxes.
