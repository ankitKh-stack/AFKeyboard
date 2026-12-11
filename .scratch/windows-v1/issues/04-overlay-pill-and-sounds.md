# 04: Overlay pill and sounds

**What to build:** While dictating, the user sees a small pill at the bottom-centre of the focused window's monitor showing what is happening. Spec: `.scratch/voice-dictation/spec.md` §7.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] The pill never takes focus or catches clicks, and stays on top
- [ ] Recording: a live mic-level bar (a muted or blocked mic visibly shows no level); a lock icon in Hands-free; a countdown over the last 10 s before the 2-minute cap
- [ ] Processing: a thinking state
- [ ] The pill disappears on Insertion and on cancel
- [ ] A quiet start sound plays when recording starts; no stop sound
- [ ] The pill can show a short coloured message for ~2 s (red failure, amber note), ready for later tickets
