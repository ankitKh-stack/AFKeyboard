# How can Deepgram get your words right more often?

Type: research
Status: resolved
Blocked by: -

## Question

Ticket 06 found that Deepgram Nova-3 sometimes gets the user's words wrong, and cleanup can't fix a wrong Raw Transcript. What can improve accuracy in an upload-after request: Deepgram's keyterm prompting / custom vocabulary (limits, cost, latency effect), model or request options (smart formatting, language, sample rate), and audio quality (mic level, 16 kHz vs higher, noise)? Which of these are cheap enough to try first in v1?

Scope note: a fixed keyterm list sent with each request is in scope; a user-facing personal dictionary feature stays out of scope (see the map).

## Answer

Findings: [research/10-speech-to-text-accuracy.md](../research/10-speech-to-text-accuracy.md). Researched 2026-12-08 against Deepgram's docs.

- **`keyterm` is the only documented lever for recognising the right words.** It works on Nova-3 pre-recorded, with a 500-token cap (20-50 terms suggested) and no weights. It costs +$0.0013/min (pennies a month). The old `keywords` param doesn't work on Nova-3. Its effect on latency isn't documented.
- **Request options only change formatting** (`smart_format`, `punctuate`, `numerals`, `filler_words`, `dictation`), not which words are recognised. Keep `smart_format`, and leave out `dictation` and `filler_words`. Use plain `nova-3`, and don't use `multi`.
- **Audio:** send 16 kHz mono 16-bit PCM WAV (Deepgram's "sweet spot") with no noise suppression, and leave out the `encoding`/`sample_rate` params for WAV.
- **Try first, in order:** 16 kHz mono raw WAV, then a fixed keyterm list of the user's proper nouns and jargon, then an A/B of a regional `language` code against `en`, then trimming silence with a 200-300 ms pad. Measure the keyterm latency and regional-code effects on the user's own recordings when building.
