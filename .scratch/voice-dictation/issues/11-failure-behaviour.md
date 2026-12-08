# What happens when a Dictation goes wrong?

Type: grilling
Status: open
Blocked by: -

## Question

Ticket 08 decided how errors are shown (red overlay state); this decides what to do about each case. For each of: no network or a provider error/timeout, silent or muted microphone (ticket 06 saw made-up text from silence), an empty or garbage Raw Transcript, the focused window changing mid-Dictation, and Insertion failing (for example into an admin window): does the app retry, drop the Dictation, fall back (for example insert the Raw Transcript, or leave the text on the clipboard), and what does the user see? Is any audio or text kept so a failed Dictation can be recovered?
