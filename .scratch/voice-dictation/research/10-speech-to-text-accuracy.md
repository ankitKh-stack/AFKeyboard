# 10: Improving Deepgram Nova-3 accuracy (pre-recorded)

Researched 2026-12-08, inline, against Deepgram's docs and pricing page. Scope: one pre-recorded upload per Trigger release, English only, a fixed keyterm list sent with each request. **Check the live pricing page before committing.**

## Findings

### 1. Keyterm prompting (`keyterm`)

- **Works on Nova-3 pre-recorded and streaming.** Mid-stream updates (`Configure`) are streaming only; pre-recorded sends the list once per request. [keyterm docs](https://developers.deepgram.com/docs/keyterm)
- **Limits:** up to **500 tokens across all keyterms** in a request. No term count is given. Deepgram recommends the "most important 20-50 terms". Going over returns an error (`Keyterm limit exceeded...`), so the request fails rather than silently truncating. [keyterm docs](https://developers.deepgram.com/docs/keyterm). The Feb 2025 launch changelog described it as "up to 100" terms. [changelog](https://developers.deepgram.com/changelog/2025/2/12)
- **Syntax:** repeat the parameter (`keyterm=Deepgram&keyterm=AFKeyboard`). A multi-word phrase is one term (`keyterm=Right+Alt`). Don't comma-separate. Casing is kept, so write proper nouns capitalised and common nouns lowercase. [keyterm docs](https://developers.deepgram.com/docs/keyterm)
- **What to put in:** product and company names, proper nouns, jargon. **What to leave out:** very common words, broad terms, and long lists. Deepgram's example shows confidence rising (~0.89 to 0.99), with no guaranteed WER gain. [keyterm docs](https://developers.deepgram.com/docs/keyterm)
- **Cost: it is a paid add-on.** Keyterm Prompting costs **+$0.0013/min** pre-recorded on pay-as-you-go (+$0.0011 on Growth), on top of $0.0043/min for Nova-3 monolingual. That's about +30% per minute. At 30 min/day it's still about $0.04/month extra. [pricing](https://deepgram.com/pricing)
- **Latency:** no Deepgram page states a latency cost for keyterms. Nova-3 is described as having latency "comparable to Nova-2". **Measure it** with and without the list. [changelog](https://developers.deepgram.com/changelog/2025/2/12)
- **vs `keywords`:** `keywords` is **not supported on Nova-3**. It works only on Nova-2, Nova-1, Enhanced and Base. It allows 100 keywords with `word:intensifier` weights (negative values suppress). `keyterm` takes no weights. Passing `word:2` to `keyterm` doesn't error, but it silently boosts nothing. [keywords docs](https://developers.deepgram.com/docs/keywords), [keyterm docs](https://developers.deepgram.com/docs/keyterm)

### 2. Model and request options

| Option | Effect on accuracy | Notes / source |
|---|---|---|
| `model=nova-3` (= `nova-3-general`) | Baseline. Deepgram calls it its "highest-performing general-purpose ASR". | `nova-3-medical` and `nova-3-pharma` are domain models and wrong for general dictation. No cross-variant accuracy comparison is published. [models](https://developers.deepgram.com/docs/models-languages-overview) |
| `language=en` vs `en-US` (also `en-GB`, `en-IN`, `en-AU`, `en-NZ`, `en-CA`) | Docs give no comparison. A regional code that matches the speaker's accent is the only lever here. | Default is `en`. Try the user's own variant and compare by ear. [models](https://developers.deepgram.com/docs/models-languages-overview) |
| `language=multi` | Not needed for English only. Costs more ($0.0052 vs $0.0043/min) with no documented English gain. | [pricing](https://deepgram.com/pricing) |
| `smart_format=true` | Formatting only: punctuation, paragraphs, dates, times, currency, phone numbers, emails, URLs. It rewrites spoken forms ("eight thirty seven pm" becomes "8:37 PM") but isn't described as changing word choice. Free on pre-recorded. Its streaming-only delays don't apply to pre-recorded. | Turns on punctuation itself. Measurements and dictation are separate. [smart format](https://developers.deepgram.com/docs/smart-format), [pricing](https://deepgram.com/pricing) |
| `punctuate=true` | Adds punctuation and capitalisation. The example shows the words unchanged. Redundant if `smart_format` is on. | [punctuation](https://developers.deepgram.com/docs/punctuation) |
| `filler_words` | Default `false` drops "uh"/"um". Leave it off for dictation. Nova-3 general, English only. | [filler words](https://developers.deepgram.com/docs/filler-words) |
| `numerals=true` | "nine hundred" becomes "900". Formatting, not recognition. | [numerals](https://developers.deepgram.com/docs/numerals) |
| `dictation=true` | Turns the spoken words "comma", "period", "new line" and "new paragraph" into symbols. Needs `punctuate=true`. Risk: a literal "period" or "comma" the user meant as a word becomes punctuation. Product choice, not an accuracy fix. | [dictation](https://developers.deepgram.com/docs/dictation) |

None of the formatting flags improve which **words** are recognised. Only the model, language and keyterms do that. Formatting can be left to the cleanup LLM if preferred.

### 3. Audio quality

- **Sample rate:** Deepgram says "The sweet spot is 16 kHz — there's no accuracy gain above this." 44.1/48 kHz won't help, and 16 kHz mono makes the upload about 3x smaller than 48 kHz, so 16 kHz is a latency win at no accuracy cost. [audio preprocessing guide](https://developers.deepgram.com/guides/deep-dives/audio-preprocessing-barge-in)
- **Container:** for WAV (containerized), **omit** `encoding` and `sample_rate`, because Deepgram reads the header. They're required only for raw headerless audio. [sample rate](https://developers.deepgram.com/docs/sample-rate)
- **Noise suppression: don't.** Deepgram says customers "consistently report lower transcription accuracy after applying noise suppression". For pre-recorded audio its models "often produce better results on unaltered audio". Disable Windows/driver noise suppression and "voice focus" effects if possible, and send raw mic audio. [audio preprocessing guide](https://developers.deepgram.com/guides/deep-dives/audio-preprocessing-barge-in)
- **Mic gain / clipping / mono vs stereo / silence trimming:** **no Deepgram guidance found.** Common practice (not sourced from Deepgram) is to avoid clipping, record mono, and keep peaks well below full scale. Trimming silence isn't documented as an accuracy factor. It does shorten the upload and the billed minutes, but don't trim into the first or last word. Keep a ~200-300 ms pad.
- Deepgram's general advice is to test new audio sources on small samples. [supported formats](https://developers.deepgram.com/docs/supported-audio-formats)

## Try first (ranked, cheapest effort first)

1. **Record and send 16 kHz mono 16-bit PCM WAV, with no noise suppression or OS voice effects, and without `encoding`/`sample_rate` params.** Free, smaller uploads, matches Deepgram's own guidance.
2. **Add a fixed `keyterm` list of ~20-50 proper nouns and jargon the user actually says** (names, product names, tech terms), well under 500 tokens. It's the only documented word-level accuracy lever. Costs +$0.0013/min. Measure latency with and without the list.
3. **Set `language` to the user's regional English** (e.g. `en-IN`, `en-GB`, `en-US`) and A/B it against `en` on the same recordings. Free.
4. **Keep `smart_format=true`, leave `filler_words` off, and skip `dictation`** unless spoken punctuation is wanted as a feature. Free. These change formatting, not recognition.
5. **Trim leading/trailing silence with a pad.** Free, but saves bandwidth more than it improves accuracy. Lowest priority.

Unverified: keyterm latency cost, any accuracy difference between `en` and regional codes, and the effect of gain or silence on Nova-3. Each needs a measured A/B on the user's own recordings.
