# 01: Cloud speech-to-text providers

Researched 2026-12-06, inline (background agents were blocked). Prices are from official pages as indexed by web search on that date. **Check the live pricing pages before committing.**

## Findings

| Provider / model | Price | Mode | Notes |
|---|---|---|---|
| Groq `whisper-large-v3-turbo` | $0.04 / hour of audio (~$0.0007/min) | Upload-after (file) | Minimum 10 s billed per request; Groq calls it the best price/performance option. Some Groq docs pages are old, so confirm on the pricing page. [model page](https://console.groq.com/docs/model/whisper-large-v3-turbo), [speech-to-text guide](https://console.groq.com/docs/speech-to-text), [rate limits](https://console.groq.com/docs/rate-limits) |
| Deepgram Nova-3 (English) | $0.0043/min pre-recorded; $0.0048/min streaming (discounted; regular $0.0077) | Both | $200 free credit, no card needed, credit doesn't expire (~43,000 min). [pricing](https://deepgram.com/pricing) |
| OpenAI `gpt-4o-mini-transcribe` | ~$0.003/min (token-billed) | Upload-after and Realtime (WebSocket) | The model pages say **Deprecated** while the pricing page still lists it. [model](https://developers.openai.com/api/docs/models/gpt-4o-mini-transcribe), [pricing](https://developers.openai.com/api/docs/pricing) |
| OpenAI `gpt-4o-transcribe` | ~$0.006/min | Same | Also marked Deprecated on its model page. [model](https://developers.openai.com/api/docs/models/gpt-4o-transcribe) |
| OpenAI `gpt-transcribe` | $0.0045/min | Realtime sessions over WebSocket | Appears to be the successor. [model](https://developers.openai.com/api/docs/models/gpt-transcribe) |
| AssemblyAI | ~$0.15/hour reported by third parties | Both | Not confirmed against an official page; third-party figures conflict. [aggregator](https://convertaudiototext.com/blog/speech-to-text-api-pricing-2026) |
| Google Gemini (audio in, text out) | 25 audio tokens per second; 3.5 Flash-Lite audio in at $0.30 / 1M tokens (~$0.00045/min) | Upload-after | A general LLM, so it can transcribe **and** clean up in one call (see ticket 02). [pricing](https://ai.google.dev/gemini-api/docs/pricing) |

## What it costs a personal user

At 30 minutes of speech a day, every option above costs **well under $1/month**. Price won't decide this. Latency, accuracy and developer experience will.

## Latency

- **Upload-after** (record the whole clip, send the file, wait): simplest. Total latency = upload + processing. On fast hosts like Groq this is plausibly sub-second for a 10–30 s clip, but that's unmeasured.
- **Streaming** (send audio while speaking): the transcript is mostly ready when you release the Trigger, so it has the lowest latency. It's also more complex (WebSockets, partial results).
- No independent latency benchmark from a primary source was found. **Ticket 06 measures it with the user's own voice.**

## Accuracy

Vendors' own WER claims aren't comparable with each other, and I found no independent primary benchmark. Treat accuracy as something to judge by ear in ticket 06.

## Calling from C# and Kotlin

All of these are plain HTTPS APIs (a multipart file upload or a WebSocket). Any language with an HTTP client can call them, including C# `HttpClient` and Kotlin with OkHttp/Ktor. Official-SDK availability per language was **not verified** here.
