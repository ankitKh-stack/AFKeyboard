# AFKeyboard — Approved Brand & UI Mockups

Design reference for the branded WPF window (#16–#20, #22–#23), recording pill (#21), tray/app logo (#23), and website (#24).

## Mockup Sheets

1. [01-main-window.png](01-main-window.png) — Main window in Light & Dark:
   - Home (Ready / unpressed, Listening / pressed, Not ready / missing API keys)
   - Vocabulary (Empty state, Populated with over-limit warning)
   - Settings (Checked API keys with Accepted / Wrong key states, Trigger key, Sounds, Start at sign-in with Windows-disabled notice, Copy problem details)
2. [02-setup-flow.png](02-setup-flow.png) — All 5 first-run setup steps in Light & Dark:
   - Step 1: API keys (required; plain-English explanation, console links, checked states)
   - Step 2: Microphone check (skippable; live level meter + Windows Privacy/Sound guidance)
   - Step 3: Trigger key (skippable; Right Alt default vs. Right Ctrl)
   - Step 4: Vocabulary (skippable)
   - Step 5: Practice Dictation (real pipeline into in-setup text box)
3. [03-key-pill-logo-a11y.png](03-key-pill-logo-a11y.png) — Component & accessibility spec:
   - Key pressed vs. unpressed (Light & Dark)
   - Recording pill states: Recording, Hands-free, Countdown (≤10s), Thinking, Problem — Error, Problem — Note, plus Grayscale / no-color-vision check
   - App logo & 16px tray icon on Light and Dark Windows 11 taskbars
   - Keyboard focus ring visibility & WCAG AA contrast summary
4. [04-android-bubble.png](04-android-bubble.png) — Android floating bubble states & accessibility (#39):
   - Every bubble state in Light (Grey) & Dark (Charcoal): Idle, Listening (with mic level), Hands-free, Countdown (≤10s), Thinking, Note (Clipboard / Info), Problem, and Problem + Retry
   - Grayscale / no-color-vision verification, screen-edge placement, 200% font scale wrapping, TalkBack & reduced motion spec

## Brand Rules

- **One key is the whole identity**: window centerpiece, setup selector, recording pill (keycap bevel), app icon, and tray icon.
- **Orange means listening — and nothing else**: idle keycap LED is neutral grey/charcoal; orange lights only while actively recording/listening.
- **Problem messages can never be mistaken for listening**:
  - **Errors** use solid crimson (`#b42318` / `#c42b2b`) + white `✕` circle icon + text (no dot, no waveform bars).
  - **Notes** use cool slate-blue (`#dde7f2` / `#243447`) with crisp border + clipboard/info icon + text (zero amber/orange).

## Color Tokens (WCAG AA Verified)

| Token | Light (Grey) | Dark (Charcoal) | Contrast (WCAG AA) |
| --- | --- | --- | --- |
| Window background | `#e4e7ea` | `#202427` | — |
| Surface / Keytop | `#f6f7f8` | `#343a3f` (`#2b3035` cards) | — |
| Key base / Edge | `#cdd2d7` / `#b3bac1` | `#111416` / `#000000` | — |
| Primary ink | `#23282d` | `#f0f2f3` | 11.97:1 (L) / 13.92:1 (D) |
| Muted text | `#525b64` | `#adb5bc` | 5.57:1 (L) / 5.55:1 on keytop (D) |
| Listening LED (orange) | `#e54d12` | `#ff6a2b` | 3.62:1 (L) / 4.03:1 (D) — UI ≥ 3:1 |
| Idle LED | `#c2c8cf` | `#4a5259` | Neutral, zero orange |
| Error pill fill / text | `#b42318` / `#ffffff` | `#c42b2b` / `#ffffff` | 6.57:1 (L) / 5.63:1 (D) |
| Error banner fill / text | `#fdecec` / `#b42318` | `#3b1b1d` / `#ff9494` | 5.76:1 (L) / 7.29:1 (D) |
| Success badge fill / text | `#e3f3e8` / `#166534` | `#173524` / `#6ee7a0` | 6.65:1 (L) / 7.46:1 (D) |
| Note pill fill / text | `#dde7f2` / `#1e3a5f` | `#243447` / `#d6e6f7` | 9.19:1 (L) / 9.97:1 (D) |
| Focus outline (2.5px, 2.5px offset) | `#1f2428` | `#f0f2f3` | 12.61:1 (L) / 13.92:1 (D) |

## Typography & Licensing

- **Font family**: **Familjen Grotesk** (weights 400, 500, 600, 700)
- **License**: **SIL Open Font License 1.1 (OFL-1.1)** — free to bundle inside the desktop app and MSIX package (include `OFL.txt` with the bundled font files).
- **Accessibility**: All layouts scale cleanly at 100%–200% Windows DPI, expose visible keyboard focus rings, and respect Windows' "Animation effects" setting.

## Implementation Notes

- **Pill note icon (#21)**: Use a clipboard icon for clipboard-related notes (`Copied, press Ctrl+V`, `Copied, window changed`) and an **info icon** for `"Not cleaned"`.
- **Countdown (#21)**: The `≤10s` countdown applies to both hold-to-talk and Hands-free Dictations (showing the lock icon only when Hands-free is active).
- **Terminology (#16–#21)**: Follow [GLOSSARY.md](../../GLOSSARY.md) in code and user-facing copy (`Dictation` / `Listening` rather than `Recording`; `Trigger`, `Hands-free`, `Vocabulary`, `Insertion`).
- **Dark-surface icons (#23)**: Keep the light keycap at 16px for dark-taskbar tray legibility; use the charcoal keycap direction for larger dark-surface App/Store assets where separate light/dark variants are supported.
- **Single source of truth**: Treat the hex values in the token table above as canonical over any rounded values in the PNG annotations.

