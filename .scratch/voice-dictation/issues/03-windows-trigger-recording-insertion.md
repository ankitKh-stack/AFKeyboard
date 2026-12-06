# How does a Windows app capture a Trigger, record, and insert text?

Type: research
Status: resolved
Blocked by: -

## Question

On Windows 11, how can a background app (1) listen for a global Trigger such as holding a key while another app has focus, (2) record the microphone, and (3) do Insertion at the cursor of whatever app is focused? Cover clipboard-paste vs simulated keystrokes (SendInput), and known traps: elevated/admin windows, UWP apps, games, terminals, restoring the user's clipboard. Note what each approach needs in C#/.NET and in Python. Facts only, cited.

## Answer

Findings: [research/03-windows-trigger-recording-insertion.md](../research/03-windows-trigger-recording-insertion.md) (also on branch `research/windows-trigger-insertion`). Hold-to-talk needs a low-level keyboard hook (`RegisterHotKey` never sees the key release). WASAPI records 16 kHz mono WAV (NAudio in .NET, sounddevice in Python). Insertion is either clipboard + Ctrl+V (must save and restore the user's clipboard) or SendInput Unicode typing (leaves the clipboard alone, but newlines and emoji need care). Both fail silently in admin windows. Games, IME, UWP and the mic privacy switch are unverified and need hands-on tests.
