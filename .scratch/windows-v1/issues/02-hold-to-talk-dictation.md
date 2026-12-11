# 02: Hold-to-talk Dictation into Notepad

**What to build:** The tracer bullet: hold Right Alt, speak, release, and Cleaned Text is typed at the cursor in Notepad. Covers the whole loop thinly: Trigger hook, recording, speech-to-text, cleanup, Insertion. No pill and no error handling yet (failures go to the debug log). Spec: `.scratch/voice-dictation/spec.md` §3–§6.

**Blocked by:** 01

**Status:** ready-for-agent

- [ ] A low-level keyboard hook starts recording on Right Alt down and processes on release; Right Alt's down and up are swallowed (no menu bar opens) and auto-repeat is ignored
- [ ] The hook callback returns immediately and ignores injected input, so the app's own typing never triggers it
- [ ] Audio is recorded as 16 kHz mono 16-bit WAV, in memory only
- [ ] The Raw Transcript comes from Deepgram `nova-3` with `smart_format`, `language=en` and one `keyterm` per term in the embedded keyterm list
- [ ] Cleanup calls Groq `openai/gpt-oss-120b` (temperature 0, reasoning effort low) with the embedded cleanup prompt (from `cleanup-prompt.txt`) and the Raw Transcript inside `<transcript>` tags
- [ ] Cleaned Text is typed with one `SendInput` Unicode call (surrogate pairs for emoji); line breaks become spaces; the clipboard is untouched
- [ ] Provider calls sit behind one Pipeline entry point (WAV in, result out); nothing outside it knows a provider
- [ ] Manual: a spoken sentence appears in Notepad, typically within ~2 s of release
