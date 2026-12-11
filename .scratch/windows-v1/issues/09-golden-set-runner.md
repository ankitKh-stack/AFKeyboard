# 09: Golden set runner

**What to build:** One hand-run command checks the real pipeline against known Dictations, so any change to the prompt, keyterms or provider settings can be judged. Spec: `.scratch/voice-dictation/spec.md` §9, §11.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] `dotnet test --filter Golden` runs the 9 text cases from `golden-cleanup-cases.md` through cleanup, and the user's voice recordings through the full pipeline
- [ ] Voice recordings live in a gitignored folder; each has a committed expected note (must-contain words, length limit)
- [ ] Checks are contains / must-not-contain plus length, never exact match; the question and email cases fail if cleanup acts on them
- [ ] Each case prints Raw Transcript, Cleaned Text and latency, and misses are flagged
- [ ] Golden tests never run in the normal `dotnet test`
- [ ] Used to tune the keyterm list and A/B a regional language code against `en`; results noted on this ticket
