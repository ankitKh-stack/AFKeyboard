# Does the cloud pipeline hit 2 s with your voice?

Type: prototype
Status: resolved
Blocked by: 05

## Question

With the three shortlisted options from ticket 05 (Groq+Groq, Deepgram+Groq Llama, Gemini one-call), does a throwaway script that records the user's real voice, transcribes, and cleans up get from end-of-speech to Cleaned Text in ~2 s, with quality the user is happy with?

## Answer

Measured on 2026-12-08 with the user's own voice: 5 Dictations, each recording sent to all three options. Times are seconds from Trigger release to Cleaned Text, using upload-after.

| Option | Median | Worst | All runs |
|---|---|---|---|
| **Deepgram Nova-3 + Groq cleanup** | **1.05** | **1.18** | 1.12 0.98 1.18 1.05 0.65 |
| Gemini Flash-Lite one-call | 1.44 | 4.06 | 1.44 4.06 1.17 1.59 1.25 |
| Groq Whisper + Groq cleanup | 1.72 | 3.36 | 1.14 3.36 0.71 2.38 1.72 |

- **Winner: Deepgram Nova-3 for speech-to-text, then Groq `openai/gpt-oss-20b` (`reasoning_effort: low`) for cleanup.** It was the fastest and the most consistent, and the user judged its Cleaned Text the best.
- **Upload-after is enough.** Every Deepgram run finished well under ~2 s, so streaming isn't needed for v1.
- **Gemini one-call is out.** It sometimes returned a different sentence from what was said. Its worst run was also 4 s.
- **Llama 3.1 8B Instant is retired on Groq** (`model_not_found`), which replaces ticket 05's cleanup pick. The models available were gpt-oss-20b/120b, qwen3.8-27b and allam-2-7b.
- **Remaining weak spot: speech-to-text accuracy.** Some Raw Transcripts had wrong words, and cleanup can't fix those. Cleanup itself worked whenever the transcript was right.
- Debugging notes: Windows had blocked desktop apps from the microphone, so Gemini made up sentences from silence (for example "Happy birthday to you"). This is a failure-behaviour case worth remembering: silent audio can produce made-up text.

Prototype: `latency.py`, kept on the throwaway local branch `prototype/06-latency` (not on main).
