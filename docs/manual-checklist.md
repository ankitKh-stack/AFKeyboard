# Manual checklist

Run this before daily-driving a new build. It covers what the automated tests can't: the real keyboard, mic, windows and other apps. It can't be scripted, because the keyboard hook ignores injected key presses.

Run `install.ps1` first, so you're checking the new build ([README](../README.md#install-update-and-remove)). Copy the list into the ticket or a note and tick it there. Anything that fails is fixed or gets its own ticket.

## Opening it

- [ ] **Start menu:** exit AFKeyboard from the tray, then search for it in the Start menu. It has its own icon there and in the tray, and opens with no terminal window.
- [ ] **Opening it twice:** open it from the Start menu again. It says it's already in the tray, and there's still one tray icon.
- [ ] **Sign-in:** sign out and back in. The tray icon appears by itself, and AFKeyboard is listed in Settings → Apps → Startup.
- [ ] **Update:** run `install.ps1` while it's open. It comes back by itself, with your API keys and Vocabulary still there.

## Apps

Hold Right Alt, say the sentence, release. The text should appear once, at the cursor, within about 2 s, and whatever was on the clipboard before should still be there.

- [ ] **Notepad:** "So um, this is a test of, uh, voice dictation." Fillers are gone and nothing is garbled.
- [ ] **Chrome:** the same, in a web page's text box.
- [ ] **VS Code:** in a code file, "The error says, quote, file not found, unquote." The text has exactly one pair of quotes. Then type `(`, let VS Code add the `)`, and dictate between them: still one pair of brackets. If no quotes appear at all, the check proved nothing, so say it again.
- [ ] **Discord:** a sentence, a pause, then a second sentence. Both land in the message box and nothing is sent.

## Trigger

- [ ] Right Alt never opens a menu bar: try it in Notepad and VS Code, with a hold, a tap and a double-tap.
- [ ] A double-tap locks Hands-free (lock icon); a single tap ends it and inserts the text.
- [ ] Esc while recording: the pill goes away and nothing is inserted.
- [ ] Esc while processing (press it right after release): nothing is inserted.

## When Insertion can't happen

- [ ] **Admin window:** Notepad run as administrator shows "Copied, press Ctrl+V", and Ctrl+V pastes the text.
- [ ] **Window switch:** Alt+Tab right after release shows "Copied, window changed", and Ctrl+V pastes the text.

## When something is off

- [ ] **Mic muted** in Windows sound settings: "No sound, check mic".
- [ ] **Mic unplugged**, or disabled in Windows sound settings: "No sound, check mic".
- [ ] **Wi-Fi off:** "No connection". With Wi-Fi back on, **Retry last Dictation** in the tray menu inserts the text.
