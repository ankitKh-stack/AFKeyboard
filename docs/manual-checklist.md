# Manual checklist

Run this before daily-driving a new build. It covers what the automated tests can't: the real keyboard, mic, windows and other apps. It can't be scripted, because the keyboard hook ignores injected key presses.

Run `install.ps1` first, so you're checking the new build ([README](../README.md#install-update-and-remove)). Copy the list into the ticket or a note and tick it there. Anything that fails is fixed or gets its own ticket.

## Opening it

- [ ] **Start menu:** exit AFKeyboard from the tray, then search for it in the Start menu. It opens the branded Home window with no terminal window, and shows its icon in the tray.
- [ ] **Close to tray:** close the window (`×`). The tray icon stays, Dictation still works, and clicking the tray icon (or **Open AFKeyboard**) brings the window back. **Exit** in the tray menu ends the app.
- [ ] **Opening it twice:** open it from the Start menu again. The existing window comes to the front with no second copy and no message box.
- [ ] **Sign-in:** sign out and back in. Only the tray icon appears (no window), and AFKeyboard is listed in Settings → Apps → Startup.
- [ ] **Update:** run `install.ps1` while it's open. It comes back by itself, with your API keys and Vocabulary still there.

## The package

For a package from `package.ps1` ([how to sign and install one](../README.md#package)). Exit AFKeyboard, remove the local build and move `%APPDATA%\AFKeyboard` aside first: if that folder exists, the package uses it and uninstalling leaves it. Put it back afterwards.

- [ ] **Install without .NET:** on a PC or clean test environment with no .NET installed, install the package and open AFKeyboard from the Start menu. Setup opens and a Dictation works.
- [ ] **Logo:** the new key logo shows in the Start menu, the taskbar, the tray and Settings → Apps → Installed apps, in light and dark mode.
- [ ] **Sign-in:** after opening the app once (Windows needs that), sign out and back in without changing anything. Only the tray icon appears, with no window.
- [ ] **Turn it off and on in the app:** switch off **Start at sign-in** in Settings, then sign out and in: AFKeyboard doesn't start. Switch it on and repeat: it does.
- [ ] **Turn it off in Windows:** turn AFKeyboard off in Windows Settings → Apps → Startup and go back to the app's Settings. The switch is off and greyed out, with "Turned off in Windows Startup Apps." **Open Windows Settings** goes to the right page. Turn it on there and come back: the switch is on again.
- [ ] **Update:** raise the version, build, sign and install over the old one. API keys, Vocabulary, Trigger key, sounds and the sign-in choice are kept, and Settings shows the new version.
- [ ] **Uninstall:** uninstall from Windows Settings. `%LOCALAPPDATA%\Packages\AFKeyboard_*` and `%APPDATA%\AFKeyboard` don't exist, and AFKeyboard is gone from the Start menu and Startup apps.

## Branded window & accessibility

- [ ] **Live Trigger feedback:** with Home visible, press Right Alt in another app — the on-screen key depresses, the orange LED lights only while listening (off when idle or thinking), and the window never takes focus.
- [ ] **Missing API keys:** temporarily move `keys.bin` aside, then choose **Settings…** in the tray menu and go to Home — it shows "Add your API keys to start" with **Open Settings** and **Run Setup**; saving keys returns Home to Ready.
- [ ] **Light and dark:** switch Windows between Light and Dark mode while the window is open — the window updates live.
- [ ] **Keyboard-only, screen reader, 200% DPI, animations:** Tab through all controls (visible high-contrast focus ring), test with Narrator, test at 200% scaling, and toggle Windows' "Animation effects" off (keycap snaps without animation).

## Pill & sounds

- [ ] **Listening, Hands-free, countdown, thinking:** hold the Trigger key (orange LED + waveform bars), double-tap for Hands-free (adds lock icon), hold past 1m50s (neutral countdown `10s`…`1s`), and release (3 neutral dots with zero orange).
- [ ] **Problem messages:** errors ("No connection", "Check API key", "No sound, check mic") show solid crimson with a white `✕` circle; clipboard notes ("Copied, press Ctrl+V", "Copied, window changed") show slate-blue with a clipboard icon; "Not cleaned" shows slate-blue with an info icon — none use orange or amber.
- [ ] **Light and dark, multi-monitor, DPI:** switch Windows Light/Dark mode and check the pill on monitors at 100%–200% scaling; it appears bottom-centre on the focused window's monitor, renders sharp, never steals focus, and lets clicks pass straight through.
- [ ] **Redesigned sounds:** start chime is short, soft and tactile; error tone is a short, quiet low double-tap; turning **Sounds** off silences both.

## First-run setup

Exit AFKeyboard and move `keys.bin` out of `%APPDATA%\AFKeyboard` first; put it back afterwards.

- [ ] **Opens when keys are missing:** open AFKeyboard — setup shows at step 1. Close it and open AFKeyboard again: step 1 again. Pressing the Trigger key while it's closed opens it too.
- [ ] **Keys:** both links open the right page. A wrong key says "Wrong key"; with Wi-Fi off, both say "Couldn't check · No internet" and **Try again** works once it's back. Only two accepted keys lead to step 2.
- [ ] **Microphone:** the meter moves as you speak and "Hearing you" appears. Block or mute the mic: no movement. Follow the links to fix it and come back: the meter moves again. Windows' mic-in-use icon goes away after this step.
- [ ] **Trigger key and Vocabulary:** Right Ctrl and your words are there in Settings and Vocabulary afterwards; **Skip** changes nothing.
- [ ] **Practice Dictation:** hold the Trigger key and talk — the on-screen key lights up, the text lands in the box and "Practice Dictation inserted" shows. With the mic muted it says "No sound, check mic".
- [ ] **Finish:** goes to Home. Exit and reopen: Home, not setup.
- [ ] **Keyboard-only and Narrator:** go through all five steps without the mouse; Narrator reads each step's heading, the key check results and the practice result.

## Apps

Hold Right Alt, say the sentence, release. The text should appear once, at the cursor, within about 2 s, and whatever was on the clipboard before should still be there.

- [ ] **Notepad:** "So um, this is a test of, uh, voice dictation." Fillers are gone and nothing is garbled.
- [ ] **Chrome:** the same, in a web page's text box.
- [ ] **VS Code:** in a code file, "The error says, quote, file not found, unquote." The text has exactly one pair of quotes. Then type `(`, let VS Code add the `)`, and dictate between them: still one pair of brackets. If no quotes appear at all, the check proved nothing, so say it again.
- [ ] **Discord:** a sentence, a pause, then a second sentence. Both land in the message box and nothing is sent.

## Trigger

- [ ] **Right Alt (default):** never opens a menu bar in Notepad or VS Code (hold, tap, double-tap); Right Ctrl still works normally in other apps (e.g. Right Ctrl+C copies).
- [ ] **Right Ctrl:** in Settings, switch Trigger key to **Right Ctrl** — Home immediately names **Right Ctrl**, Right Ctrl starts and ends Dictation (hold and Hands-free) without triggering Ctrl shortcuts, and Right Alt works normally again in other apps.
- [ ] **Switch mid-Dictation:** start a Hands-free Dictation, then switch the Trigger key in Settings — the active Dictation cancels cleanly (not stuck) and the new key works right away.
- [ ] **Sounds off:** turn **Sounds** off in Settings — neither the start chime nor the error chime plays (test an error with mic muted).
- [ ] **Survives restart:** exit AFKeyboard and reopen it — the chosen Trigger key and Sounds toggle stay as you left them.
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
- [ ] **Copy problem details:** in Settings, click **Copy problem details** — `✓ Copied` appears, and pasting into Notepad shows the app version, Windows version, and recent errors (time, step, kind, HTTP status) with no speech, Vocabulary, keys, or response bodies.
