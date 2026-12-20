# AFKeyboard

A personal voice dictation tool: speak anywhere, and clean text appears where you were typing.

## Language

**Dictation**:
One complete cycle of the core loop: the user triggers, speaks, and the resulting Cleaned Text is inserted at the cursor of whatever app they are in.
_Avoid_: Recording, session, voice input

**Trigger**:
The user action that starts and ends a Dictation (for example holding a key or tapping a button).
_Avoid_: Hotkey (one kind of Trigger, not the concept)

**Hands-free**:
A Dictation the user locks on by tapping the Trigger instead of holding it; a single tap ends it. Each platform sets its own locking tap (a double-tap on Windows, one tap on Android).
_Avoid_: Toggle mode, lock mode

**Raw Transcript**:
The text produced from speech before any AI cleanup.
_Avoid_: Transcription, output

**Cleaned Text**:
The Raw Transcript after AI cleanup (filler words removed, punctuation and formatting fixed); what gets inserted.
_Avoid_: Final text, polished text

**Vocabulary**:
The user's own list of names and words that speech-to-text should listen for; it shapes the Raw Transcript, never the cleanup.
_Avoid_: Dictionary, keyterms (the provider's name for what's sent)

**Insertion**:
Placing Cleaned Text at the cursor of the app the user is currently in.
_Avoid_: Typing, pasting, injection
