# 06: Never upload silence

**What to build:** A Dictation with a silent or muted microphone makes no API call, so silence can never turn into invented text. Spec: `.scratch/voice-dictation/spec.md` §4.

**Blocked by:** 04

**Status:** ready-for-agent

- [ ] Before upload, the recording's peak level is checked; below the threshold no API call is made and the pill shows red "No sound, check mic"
- [ ] The check is a pure function (WAV in, yes/no out)
- [ ] Tests run it on three committed fixtures with no voice: silence, an all-zero muted mic, and quiet speech (which must pass)
- [ ] The threshold is tuned on the user's mic so soft speech is not rejected
