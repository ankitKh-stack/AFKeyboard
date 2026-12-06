# 03 — How does a Windows app capture a Trigger, record, and insert text?

Research ticket 03 (wayfinder). Scope: Windows 11, a background app that (1) listens for a
global Trigger such as hold-to-talk, (2) records the microphone for upload to a speech-to-text
API, (3) inserts the resulting text at the cursor of whatever app has focus.

Rules for this note: claims are cited to primary sources (Microsoft Learn first, then library
docs/repos). Anything that is **not** stated by a source is marked **Inference** or
**Unverified**. Retrieved 2026-12-06.

---

## 1. Global Trigger (hold a key while another app has focus)

### 1a. `RegisterHotKey`

- "Defines a system-wide hot key." On a match, the system posts `WM_HOTKEY` to the window or,
  if `hWnd` is NULL, to the calling thread's queue, which "must be processed in the message
  loop." [RegisterHotKey]
- Requires a modifier/key combo via `fsModifiers` (`MOD_ALT`, `MOD_CONTROL`, `MOD_SHIFT`,
  `MOD_WIN`) plus a virtual-key code. `MOD_NOREPEAT` stops auto-repeat from producing multiple
  notifications. [RegisterHotKey]
- Typically fails if the combination is already registered by another hot key. `MOD_WIN`
  shortcuts "are reserved for use by the operating system." F12 "should not be registered as a
  hot key" (reserved for debuggers). [RegisterHotKey]
- **Only key-down is reported.** The docs describe `WM_HOTKEY` on press only. With
  `MOD_NOREPEAT` the app gets another `WM_HOTKEY` only after the key is released and pressed
  again, but the release itself is not delivered. [RegisterHotKey] So by itself it cannot do
  hold-to-talk. **Inference:** the usual pattern is to start recording on `WM_HOTKEY`, then poll
  `GetAsyncKeyState` or use a hook to detect release.
- `WM_HOTKEY` is placed "at the top of a thread's message queue, bypassing any existing
  messages." [About Keyboard Input]

### 1b. Low-level keyboard hook (`SetWindowsHookEx(WH_KEYBOARD_LL)`)

- `WH_KEYBOARD_LL` is **global only**. The callback is called "every time a new keyboard input
  event is about to be posted into a thread input queue." [SetWindowsHookExW], [LowLevelKeyboardProc]
- `wParam` is `WM_KEYDOWN`, `WM_KEYUP`, `WM_SYSKEYDOWN` or `WM_SYSKEYUP`, **so release is
  observable** and hold-to-talk works. `KBDLLHOOKSTRUCT.flags` bit 7 (`LLKHF_UP`) is the
  transition state. [LowLevelKeyboardProc], [KBDLLHOOKSTRUCT]
- It **can swallow the key**: returning nonzero stops the event from reaching the rest of the
  hook chain and the target window. [LowLevelKeyboardProc] This is useful so that a held
  Trigger key does not type into the focused app.
- **No DLL injection.** The hook "is not injected into another process"; it runs on the
  installing thread, "therefore, the thread that installed the hook must have a message loop."
  [LowLevelKeyboardProc]
- **Timeout trap.** The callback must return within `LowLevelHooksTimeout`
  (HKCU\Control Panel\Desktop). On Windows 7 and later a timed-out hook "is silently removed
  without being called. There is no way for the application to know whether the hook is
  removed." On Windows 10 1709 and later the maximum is 1000 ms. Microsoft recommends running
  the hook on a dedicated thread that hands work to a worker and returns immediately.
  [LowLevelKeyboardProc]
- `GetAsyncKeyState` inside the callback does not yet reflect the key being processed.
  [LowLevelKeyboardProc]
- Injected-input detection: `LLKHF_INJECTED` (bit 4) is set for injected events, and
  `LLKHF_LOWER_IL_INJECTED` (bit 1) for events injected from a lower integrity level.
  [KBDLLHOOKSTRUCT] **Inference:** use this to ignore the app's own `SendInput` output.
- .NET: "you must ensure the callback is not moved around by the garbage collector (otherwise
  your app will crash with an ExecutionEngineException)." [SetWindowsHookExW]
- Microsoft's own guidance: "In most cases where the application needs to use low level hooks,
  it should monitor raw input instead." [LowLevelKeyboardProc]

### 1c. Raw Input (`RegisterRawInputDevices` + `RIDEV_INPUTSINK`)

- `RIDEV_INPUTSINK` "enables the caller to receive the input even when the caller is not in the
  foreground"; `hwndTarget` must be set. [RAWINPUTDEVICE] Raw input reports key down and up
  (`WM_INPUT`).
- **Cannot block keys.** **Inference** from the API surface: raw input is notification-only.
  `RIDEV_NOLEGACY` only suppresses legacy messages *for the registering app*. [RAWINPUTDEVICE]
  So the Trigger key would still reach the focused app.

### 1d. Elevation / UIPI effect on the Trigger

- An app at medium integrity "cannot access elevated ('medium+' IL) process UI." [UIA Security]
- **Unverified (no Microsoft doc found stating it directly):** whether a medium-IL
  `WH_KEYBOARD_LL` hook still sees keystrokes while an elevated window has focus. Test this
  rather than assume it.

### 1e. What each language needs

| | C#/.NET | Python |
|---|---|---|
| RegisterHotKey | P/Invoke `user32!RegisterHotKey` + a window/message loop (WinForms/WPF `HwndSource`) | `ctypes.windll.user32.RegisterHotKey` + `GetMessageW` loop |
| LL hook | P/Invoke `SetWindowsHookEx`, keep the delegate rooted (GC trap above), and run a message loop | `pynput.keyboard.Listener` (uses a hook on Windows). Exposes `win32_event_filter(msg, data)` where `data` is a `KBDLLHOOKSTRUCT`, plus `suppress_event()` to block. Callbacks run "directly from an operating thread" on Windows, so long work freezes input. [pynput keyboard] |

---

## 2. Recording the microphone

### 2a. Native API: WASAPI (Core Audio)

- Capture flow: `IMMDeviceEnumerator::GetDefaultAudioEndpoint(eCapture, …)` →
  `IMMDevice::Activate(IAudioClient)` → `GetMixFormat` → `Initialize(AUDCLNT_SHAREMODE_SHARED, …)`
  → `GetService(IAudioCaptureClient)` → `Start` → loop `GetBuffer`/`ReleaseBuffer`.
  [Capturing a Stream]
- In shared mode the client gets the **engine mix format** unless it asks for conversion.
  `AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM` inserts "a channel matrixer and a sample rate converter …
  to convert between the uncompressed format supplied to IAudioClient::Initialize and the audio
  engine mix format." `SRC_DEFAULT_QUALITY` gives a better resampler. [AUDCLNT_STREAMFLAGS]
  **Inference:** this lets you ask directly for 16 kHz mono 16-bit PCM.
- `AUDCLNT_BUFFERFLAGS_SILENT` packets should be treated as silence. [Capturing a Stream]
- Windows 8 note: "the first use of IAudioClient to access the audio device should be on the
  STA thread." [IAudioClient::Initialize]
- **Privacy toggle:** Windows has a "Let desktop apps access your microphone" switch that
  covers all desktop apps as a group. [MS Support – mic permissions] **Unverified:** the exact
  failure mode (silent buffers or an error) when it is off. Test this.

### 2b. Upload format for speech-to-text

- OpenAI transcription accepts `flac, mp3, mp4, mpeg, mpga, m4a, ogg, wav, webm`, and
  "Files can be up to 25 MB." [OpenAI STT] (Other providers were not checked. Ticket for the
  STT provider should confirm.)
- **Inference:** WAV PCM 16-bit mono 16 kHz is about 32 KB/s, so roughly 13 minutes fit in
  25 MB. That is plenty for push-to-talk and needs no encoder.

### 2c. What each language needs

| | C#/.NET | Python |
|---|---|---|
| Library | **NAudio** (MIT). Has WASAPI capture, WaveIn, and MP3/AAC via `MediaFoundationEncoder`. NAudio 3 requires .NET 9+; stay on 2.x for .NET Framework / netstandard2.0. [NAudio repo] Or raw WASAPI via COM interop. | **sounddevice** (PortAudio). `sd.rec()` or an `InputStream` callback into NumPy. Default dtype is `float32`, configurable via `dtype`. [sounddevice usage] Write WAV with stdlib `wave` (int16) or `soundfile`. |

---

## 3. Inserting text at the cursor of the focused app

### 3a. Option A: clipboard + simulated Ctrl+V

Steps: save the clipboard → put text on it → `SendInput` Ctrl+V → restore the clipboard.

- Writing: `OpenClipboard` → `EmptyClipboard` → `SetClipboardData(CF_UNICODETEXT, GlobalAlloc(GMEM_MOVEABLE…))`
  → `CloseClipboard`. [Using the Clipboard]
- `OpenClipboard` "fails if another window has the clipboard open." With `hwnd = NULL`,
  `EmptyClipboard` sets the owner to NULL, "this causes SetClipboardData to fail." So open it
  with a real window handle and retry on failure. [OpenClipboard]
- **Restoring the user's clipboard (trap):** the clipboard can hold many formats at once,
  including delayed-rendered ones that the owner renders on request (`WM_RENDERFORMAT`), and
  private/GDI formats. [Clipboard Formats], [Using the Clipboard] **Inference:** a faithful
  restore means enumerating every format (`EnumClipboardFormats`) and copying its bytes, which
  forces delayed rendering. Some formats (GDI handles, owner-display) cannot be copied as raw
  bytes. Many tools only save and restore text.
- **Restore timing (trap):** **Inference:** the paste is asynchronous. The target reads the
  clipboard when it processes Ctrl+V. If you restore too early it pastes the old content. A
  short delay, or waiting for the target to go idle, is needed. No Microsoft doc gives a safe
  delay value.
- **Clipboard history / cloud sync:** to keep dictated text out of Win+V history and cloud
  sync, also place `ExcludeClipboardContentFromMonitorProcessing` (any data) or
  `CanIncludeInClipboardHistory` = DWORD 0 / `CanUploadToCloudClipboard` = DWORD 0
  (registered formats). [Clipboard Formats]
- Other clipboard watchers get `WM_CLIPBOARDUPDATE` for both the set and the restore.
  [Using the Clipboard]
- Pros: one paste call, fast for long text, the app's own paste handling deals with IME,
  formatting and so on. Cons: depends on the target binding Ctrl+V to paste, and briefly
  overwrites user data.

### 3b. Option B: `SendInput` with `KEYEVENTF_UNICODE`

- With `KEYEVENTF_UNICODE`, `wVk` must be 0 and `wScan` holds a UTF-16 code unit. The system
  synthesizes a `VK_PACKET` keystroke, and `TranslateMessage` turns it into `WM_CHAR` with that
  character. Microsoft describes this as meant for "handwriting recognition or voice
  recognition … as if it were text input." [KEYBDINPUT]
- `SendInput` events "are not interspersed with other keyboard or mouse input events," so one
  call with the whole string is atomic relative to user typing. [SendInput]
- **Held keys interfere:** "This function does not reset the keyboard's current state. Any keys
  that are already pressed when the function is called might interfere." [SendInput] This
  matters for hold-to-talk: if the Trigger key or a modifier is still down when insertion
  starts, Ctrl/Alt/Shift state combines with the injected keys. **Inference:** insert only after
  the release, or inject key-ups for the held modifiers first.
- **Surrogate pairs:** the touch keyboard sends surrogates, and listeners "must decode input
  originating from the touch keyboard." [SendInput] **Inference:** send characters outside the
  BMP (emoji) as two `KEYEVENTF_UNICODE` events (high then low surrogate).
- Newlines and tabs: **Inference:** in many apps a `\n` sent as a `VK_PACKET` char is not the
  same as pressing Enter. Mapping them to `VK_RETURN`/`VK_TAB` is common practice (not from a
  Microsoft doc).
- Journaling hooks (an old alternative) "are unsupported starting in Windows 11 and will be
  removed"; Microsoft says to use `SendInput` instead. [SetWindowsHookExW]

### 3c. Known traps

| Trap | Facts |
|---|---|
| **Elevated/admin windows (UIPI)** | `SendInput` "is subject to UIPI. Applications are permitted to inject input only into applications that are at an equal or lesser integrity level." When blocked, "neither GetLastError nor the return value will indicate the failure was caused by UIPI blocking." [SendInput] So both paste and typing **silently do nothing** into an admin window from a normal app. The fix is `uiAccess="true"` in the manifest, which requires an Authenticode signature and install in a secure location such as Program Files, and is meant for assistive technology. Even then, a non-admin user gets "medium+" and still cannot reach "high" IL windows; only an admin user's launch reaches high IL. [UIA Security] Alternatively, the app itself runs elevated. |
| **UWP / Store apps** | `WH_KEYBOARD_LL` notifications for Store app processes are "delivered on the installer's thread" (hooks work, no DLL is loaded in-process). [SetWindowsHookExW] **Inference:** UWP apps run at a lower integrity level (AppContainer), so `SendInput` from a medium-IL app is allowed by the "equal or lesser" rule. No Microsoft doc found that says this explicitly for UWP text boxes. Test it. |
| **Terminals** | Windows Terminal binds `ctrl+v`, `ctrl+shift+v` and `shift+insert` to paste by default. [WT Actions] By default it shows a warning dialog for pastes with multiple lines (`multiLinePasteWarning`) or more than 5 KiB (`largePasteWarning`), and trims trailing whitespace (`trimPaste`). [WT Interaction] Multiline text "might be executed automatically upon paste." [WT Interaction] **Inference:** with `SendInput` typing, a newline injected as Enter also runs commands. Other terminals (legacy conhost, mintty, etc.) were not checked. |
| **Games** | Games often read scan codes / raw input (the docs give WASD as the example for using scan codes). [About Keyboard Input] **Inference:** `VK_PACKET`/`WM_CHAR` text and Ctrl+V may be ignored by full-screen games that don't use the Windows text pipeline, and some anti-cheat systems reject injected input (`LLKHF_INJECTED` is visible to them). Not verified against any game. |
| **IME (CJK etc.)** | IME state is per input context (`ImmGetContext`, `ImmGetOpenStatus`). [IMM functions] **Unverified:** how an active IME composition handles `VK_PACKET` chars. Clipboard paste goes through the app's normal paste path and avoids the composition. **Inference:** paste is the safer choice when an IME is open. |
| **Focus moved** | Keyboard input goes to the foreground thread's focused window. [About Keyboard Input] `SetForegroundWindow` is heavily restricted ("An application cannot force a window to the foreground while the user is working with another window"). [SetForegroundWindow] **Inference:** remember the focused window at Trigger press (`GetGUIThreadInfo(0, …)` gives `hwndFocus`/`hwndCaret` even for other processes [GetGUIThreadInfo]) and check it is still foreground before inserting, rather than trying to re-focus. |
| **Hook removal** | Slow work in the hook callback silently removes the Trigger hook. [LowLevelKeyboardProc] |

### 3d. Option C (niche): UI Automation `ValuePattern.SetValue`

- Sets the element's whole value. It requires `IsEnabled` and not `IsReadOnly`.
  [IUIAutomationValuePattern::SetValue] **Inference:** this replaces the text instead of
  inserting at the caret, so it is not a general answer. It is listed for completeness.

### 3e. What each language needs

| | C#/.NET | Python |
|---|---|---|
| Clipboard | `System.Windows.Forms.Clipboard` needs an **STA thread** (`[STAThread]`). `SetDataObject(obj, copy, retryTimes, retryDelay)` retries when the clipboard is busy. [WinForms Clipboard] Or P/Invoke the Win32 clipboard API for full multi-format save/restore. | `pywin32` `win32clipboard` (thin Win32 wrapper) or `ctypes`. Not separately verified here. |
| Keystrokes | P/Invoke `SendInput` with `INPUT`/`KEYBDINPUT` (`KEYEVENTF_UNICODE`). `SendKeys` exists but is "susceptible to timing issues" and warned against for international keyboards. Force the SendInput implementation with the app.config key `SendKeys=SendInput`. [SendKeys] | `pynput.keyboard.Controller.type(str)`. Its docs note that on Windows simulated keys don't act like physically held keys and some combos misbehave. [pynput limitations] Or `ctypes` `SendInput` directly. |

---

## Summary of options per step

1. **Trigger:** `RegisterHotKey` is simplest but **press-only** (no release), so it cannot do
   hold-to-talk alone. A **`WH_KEYBOARD_LL` hook** sees press and release and can swallow the
   key. It needs a message-loop thread and must return quickly, or Windows silently removes it.
   Raw Input (`RIDEV_INPUTSINK`) sees press and release in the background but cannot swallow
   the key.
2. **Recording:** **WASAPI shared-mode capture**, with `AUTOCONVERTPCM` to get 16 kHz mono
   PCM16, written as **WAV**. That is accepted by OpenAI STT (25 MB cap). Use NAudio in .NET
   and sounddevice in Python.
3. **Insertion:** **Clipboard + Ctrl+V** is fast, IME-friendly and works in Windows Terminal,
   but you must save/restore the clipboard (delayed formats, restore timing) and mark it
   excluded from clipboard history. **`SendInput` + `KEYEVENTF_UNICODE`** leaves the clipboard
   alone and is Microsoft's stated path for voice text, but needs surrogate and newline handling
   and suffers from held modifiers. **Both fail silently into elevated windows (UIPI)** unless
   the app is signed with uiAccess in Program Files or runs elevated. Games and IME behaviour
   are unverified and need hands-on tests.

---

## Sources

- [RegisterHotKey] https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-registerhotkey
- [LowLevelKeyboardProc] https://learn.microsoft.com/en-us/windows/win32/winmsg/lowlevelkeyboardproc
- [SetWindowsHookExW] https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-setwindowshookexw
- [KBDLLHOOKSTRUCT] https://learn.microsoft.com/en-us/windows/win32/api/winuser/ns-winuser-kbdllhookstruct
- [RAWINPUTDEVICE] https://learn.microsoft.com/en-us/windows/win32/api/winuser/ns-winuser-rawinputdevice
- [About Keyboard Input] https://learn.microsoft.com/en-us/windows/win32/inputdev/about-keyboard-input
- [SendInput] https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-sendinput
- [KEYBDINPUT] https://learn.microsoft.com/en-us/windows/win32/api/winuser/ns-winuser-keybdinput
- [UIA Security] https://learn.microsoft.com/en-us/windows/win32/winauto/uiauto-securityoverview
- [Using the Clipboard] https://learn.microsoft.com/en-us/windows/win32/dataxchg/using-the-clipboard
- [Clipboard Formats] https://learn.microsoft.com/en-us/windows/win32/dataxchg/clipboard-formats
- [OpenClipboard] https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-openclipboard
- [SetForegroundWindow] https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-setforegroundwindow
- [GetGUIThreadInfo] https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-getguithreadinfo
- [IUIAutomationValuePattern::SetValue] https://learn.microsoft.com/en-us/windows/win32/api/uiautomationclient/nf-uiautomationclient-iuiautomationvaluepattern-setvalue
- [IMM functions] https://learn.microsoft.com/en-us/windows/win32/intl/input-method-manager-functions
- [Capturing a Stream] https://learn.microsoft.com/en-us/windows/win32/coreaudio/capturing-a-stream
- [IAudioClient::Initialize] https://learn.microsoft.com/en-us/windows/win32/api/audioclient/nf-audioclient-iaudioclient-initialize
- [AUDCLNT_STREAMFLAGS] https://learn.microsoft.com/en-us/windows/win32/coreaudio/audclnt-streamflags-xxx-constants
- [MS Support – mic permissions] https://support.microsoft.com/en-us/windows/turn-on-app-permissions-for-your-microphone-94991183-f69d-b4cf-4679-c98ca45f577a
- [WT Actions] https://learn.microsoft.com/en-us/windows/terminal/customize-settings/actions
- [WT Interaction] https://learn.microsoft.com/en-us/windows/terminal/customize-settings/interaction
- [WinForms Clipboard] https://learn.microsoft.com/en-us/dotnet/api/system.windows.forms.clipboard
- [SendKeys] https://learn.microsoft.com/en-us/dotnet/api/system.windows.forms.sendkeys
- [OpenAI STT] https://developers.openai.com/api/docs/guides/speech-to-text
- [NAudio repo] https://github.com/naudio/NAudio
- [pynput keyboard] https://pynput.readthedocs.io/en/latest/keyboard.html
- [pynput limitations] https://pynput.readthedocs.io/en/latest/limitations.html
- [sounddevice usage] https://python-sounddevice.readthedocs.io/en/latest/usage.html
