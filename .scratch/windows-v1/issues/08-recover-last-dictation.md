# 08: Recover the last Dictation from the tray

**What to build:** A failed Dictation can be retried, and the last Cleaned Text can be copied again, without anything ever touching disk. Spec: `.scratch/voice-dictation/spec.md` §7, §8.

**Blocked by:** 05

**Status:** ready-for-agent

- [ ] A failed Dictation's audio is kept in memory until the next Dictation starts or the app exits
- [ ] Tray "Retry last Dictation" is enabled only while that audio exists, and sends it through the Pipeline again
- [ ] Tray "Copy last Dictation" copies the last Cleaned Text, kept in memory the same way
- [ ] No audio or text is written to disk
