# What happens when a Dictation goes wrong?

Type: grilling
Status: resolved
Blocked by: -

## Question

Ticket 08 decided how errors are shown (red overlay state); this decides what to do about each case. For each of: no network or a provider error/timeout, silent or muted microphone (ticket 06 saw made-up text from silence), an empty or garbage Raw Transcript, the focused window changing mid-Dictation, and Insertion failing (for example into an admin window): does the app retry, drop the Dictation, fall back (for example insert the Raw Transcript, or leave the text on the clipboard), and what does the user see? Is any audio or text kept so a failed Dictation can be recovered?

## Answer

Decided with the user on 2026-12-08.

- **Network or provider failure:** each provider call has a 5 s timeout. A connection error, a 5xx or a 429 gets **one** automatic retry. If that also fails, the pill turns red with "No connection" or "Speech service error" and nothing is inserted. A 401 is not retried; its message is "Check API key".
- **Cleanup fails after a good Raw Transcript:** insert the Raw Transcript, and the pill shows an amber "Not cleaned" note instead of a red error.
- **Silent or muted mic:** check the recording's peak level before uploading. If it never rises above a small threshold (tuned during the build), make no API call, and the pill shows red "No sound, check mic". This stops invented text from silence at the source.
- **Empty Raw Transcript:** an empty or whitespace-only transcript means nothing is inserted, and the pill shows red "Didn't catch that". v1 doesn't try to detect garbage (no confidence scores). Whether cleanup may return empty for pure noise is ticket 12's call.
- **Focus changed:** remember the foreground window at Trigger release. If a different window has focus at Insertion time, don't insert. Copy the Cleaned Text to the clipboard, and the pill says "Copied, window changed".
- **Admin (elevated) target window:** check before inserting. If it's elevated, copy to the clipboard, and the pill says "Copied, press Ctrl+V". The app is never run as admin.
- **Recovery, in memory only, never on disk:** a failed Dictation's audio is kept until the next Dictation starts or the app exits, and the tray item "Retry last Dictation" sends it again. The last Cleaned Text is kept the same way, behind the tray item "Copy last Dictation". This fits the standing rule: no audio is kept after delivery.
