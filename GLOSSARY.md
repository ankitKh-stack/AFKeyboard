# AFKeyboard

A personal voice dictation tool: speak anywhere, and clean text appears where you were typing.

## Language

**Dictation**:
One complete cycle of the core loop: the user triggers, speaks, and the resulting Cleaned Text is inserted at the cursor of whatever app they are in.
_Avoid_: Recording, session, voice input

**Trigger**:
The user action that starts and ends a Dictation (for example holding a key or tapping a button).
_Avoid_: Hotkey (one kind of Trigger, not the concept)

**Raw Transcript**:
The text produced from speech before any AI cleanup.
_Avoid_: Transcription, output

**Cleaned Text**:
The Raw Transcript after AI cleanup (filler words removed, punctuation and formatting fixed); what gets inserted.
_Avoid_: Final text, polished text

**Insertion**:
Placing Cleaned Text at the cursor of the app the user is currently in.
_Avoid_: Typing, pasting, injection
