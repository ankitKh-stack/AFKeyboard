# 03: Trigger timing rules

**What to build:** All Trigger behaviour from the map's Trigger-feel decision works and is pinned by unit tests: short taps are dropped, a double-tap starts Hands-free, Esc cancels, and a busy app ignores new Triggers. Spec: `.scratch/voice-dictation/spec.md` §3.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] The Trigger rules live in one pure state machine: events with timestamps in, actions out; time is passed in, never read from the clock
- [ ] A press under 300 ms waits up to 400 ms for a second tap; with none it is discarded and no API call is made
- [ ] A double-tap within 400 ms locks recording on (Hands-free); a single tap ends it and processes; it auto-stops at 2 minutes
- [ ] Esc discards audio while recording or the result while processing; nothing is inserted; Esc is swallowed only while a Dictation is active
- [ ] A Trigger while a Dictation is processing is ignored
- [ ] One unit test per rule above
