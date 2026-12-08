# How does the Trigger feel?

Type: grilling
Status: resolved
Blocked by: 03

## Question

Hold-to-talk or toggle, which key or key combo, and what feedback does the user get while a Dictation is recording and processing (sound, overlay, tray icon)?

## Answer

Decided with the user on 2026-12-08.

- **Trigger key: Right Alt**, fixed in code (no settings). The hook swallows both its key-down and key-up. A leaked Alt release would open the focused app's menu bar. It also ignores auto-repeat key-downs while the key is held. On AltGr layouts this would cost AltGr characters, which is accepted for English-only v1.
- **Hold-to-talk:** recording runs while the key is held. Release starts processing, and the ~2 s budget is measured from there.
- **Short presses:** a press under 300 ms waits up to 400 ms for a second tap. With no second tap, it's discarded: no API call, nothing inserted. This blocks the "silence becomes invented text" case from ticket 06.
- **Hands-free** (new glossary term): a double-tap within 400 ms locks recording on. A single tap ends it and starts processing. It stops automatically after 2 minutes, and the pill counts down the last 10 s.
- **Cancel:** Esc throws away the audio while recording, or the result while processing, and nothing is inserted. Esc is swallowed only while a Dictation is active.
- **Busy:** a Trigger pressed while the previous Dictation is still processing is ignored (no queue).
- **Feedback:** one overlay pill at the bottom-centre of the focused window's monitor. It doesn't take focus or catch clicks.
  - Recording: live mic-level bar, which also shows a muted or blocked mic, plus a quiet start sound and no stop sound. Hands-free adds a lock icon.
  - Processing: a thinking state. The pill disappears on Insertion.
  - Failure (network, API error, empty text): the pill turns red with a few words for ~2 s, plus an error sound.
