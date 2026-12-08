# What should the cleanup prompt do?

Type: prototype
Status: open
Blocked by: -

## Question

What does "clean" mean for this user: which fixes are always wanted (filler words, punctuation, capitalisation, false starts, self-corrections like "no, I mean"), how much rewording is allowed, and what must never change (meaning, the user's own word choice, numbers, names)? Settle it by trying prompt versions with Groq `openai/gpt-oss-20b` on the user's own recordings (ticket 06's script), and produce the first version of the cleanup prompt file (ticket 09).

Also decide (from ticket 11): may cleanup return empty text when the Raw Transcript is only noise or filler, so nothing is inserted?
