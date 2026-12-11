# How does Insertion put the text in?

Type: grilling
Status: resolved
Blocked by: 03, 11

## Question

Research 03 left two ways to insert Cleaned Text: clipboard + simulated Ctrl+V, or `SendInput` Unicode typing. Ticket 11 settled only the fallbacks. Which one is the normal path, and how are line breaks handled? (Found as a gap while writing the spec.)

## Answer

Decided with the user on 2026-12-11.

- **Type it with `SendInput` + `KEYEVENTF_UNICODE`**, the whole string in one call, with characters outside the BMP (emoji) sent as surrogate pairs. The user's clipboard is never touched on the normal path, so there's no save/restore timing trap. Microsoft names this as the path for voice text.
- **Clipboard only for ticket 11's fallbacks** (focus changed, elevated window).
- **No line breaks:** Insertion replaces any line break with a space, because a typed line break acts as Enter (it sends a Discord message early or runs a terminal command). The cleanup prompt never produces them anyway.
- **Known risk:** editors that auto-close quotes and brackets (VS Code) may double a typed `"`. It's on the manual checklist. If it bites, switching to paste is a change inside `Insertion/` only.

## Reversed: paste, not typing (2026-12-11)

Typing failed in Windows 11 Notepad, one of the "Done means" apps. Notepad reads each injected character late, so a fast burst comes out as the first few characters and then one repeated character (`So ......`). Measured against Notepad: one `SendInput` burst, one call per character, 5 ms and 15 ms gaps, and virtual-key typing all garbled or dropped text; only a 30 ms gap per character worked, about 3 s per 100 characters. Paste worked every time. Decided with the user: Insertion now pastes and restores the clipboard. The paste is kept out of Win+V history and the cloud clipboard. Known risk: a target slower than 500 ms to read the clipboard would paste the old contents.
