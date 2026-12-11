# 07: Insertion fallbacks

**What to build:** When typing into the target would fail or go to the wrong place, the Cleaned Text lands on the clipboard instead and the user is told. Spec: `.scratch/voice-dictation/spec.md` §6.

**Blocked by:** 04

**Status:** ready-for-agent

- [ ] The foreground window is remembered at Trigger release
- [ ] If a different window has focus at Insertion time, nothing is typed; the text is copied to the clipboard and the pill shows "Copied, window changed"
- [ ] If the target window is elevated (admin), nothing is typed; the text is copied and the pill shows "Copied, press Ctrl+V"
- [ ] The app never runs as admin
- [ ] Manual: both cases checked (switch windows mid-Dictation; an admin Notepad)
