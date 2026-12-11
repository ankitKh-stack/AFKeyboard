# 05: Pipeline failure handling

**What to build:** When a provider call goes wrong, the Dictation fails or degrades predictably and the user is told why. Spec: `.scratch/voice-dictation/spec.md` §5.

**Blocked by:** 04

**Status:** ready-for-agent

- [ ] Every provider call has a 5 s timeout
- [ ] A connection error, 5xx or 429 gets one automatic retry; if that fails the pill shows red "No connection" or "Speech service error" with the error sound, and nothing is inserted
- [ ] A 401 is not retried; the pill shows red "Check API key"
- [ ] An empty Raw Transcript or empty Cleaned Text inserts nothing; red "Didn't catch that" (cleanup is not called for an empty Raw Transcript)
- [ ] If cleanup fails after a good Raw Transcript, the Raw Transcript is inserted and the pill shows amber "Not cleaned"
- [ ] Esc during processing cancels in-flight requests
- [ ] Each rule has an offline test through a fake HTTP handler that checks the Pipeline's result
