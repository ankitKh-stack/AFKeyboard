# 02: Cloud LLMs for the cleanup step

Researched 2026-12-06, inline (background agents were blocked). Prices are from official pages as indexed by web search on that date. **Check the live pricing pages before committing.**

## What a cleanup call costs

A typical cleanup is about 300 input tokens (instructions + Raw Transcript) and about 150 output tokens. Even the priciest small model below costs a fraction of a cent per Dictation, so **cost is a non-issue for personal use**. Latency is what matters.

## Findings

| Provider / model | Price per 1M tokens (in / out) | Notes |
|---|---|---|
| Anthropic Claude Haiku 5.5 | $0.10 / $0.50 (prompts ≤100K) | Cache reads $0.01/1M, so a reused cleanup prompt is nearly free. [pricing](https://platform.claude.com/docs/en/about-claude/pricing), [model](https://platform.claude.com/docs/en/models/haiku-5-5/overview) |
| Google Gemini 3.5 Flash-Lite | $0.30 in (text **and audio** same price) | **Accepts audio input**, so one call could transcribe and clean up together. Some Google pages call it previous-generation, so confirm the status. [pricing](https://ai.google.dev/gemini-api/docs/pricing), [model](https://ai.google.dev/gemini-api/docs/models/gemini-3.5-flash-lite) |
| Groq (open models, e.g. Llama 3.1 8B Instant) | ~$0.05 / $0.08 (third-party figure) | Known for very fast generation. The same provider as the cheapest speech-to-text (ticket 01), so one account and one API key. [models](https://console.groq.com/docs/models) |
| Cerebras (open models) | ~$0.60 / $0.60 for 70B (third-party) | Highest tokens/second in third-party benchmarks. [aggregator](https://llmpodium.com/blog/cheapest-and-fastest-llm-api-providers-2026) |
| OpenAI small models | not looked up | Skipped this pass. |

## Latency

- Third-party benchmarks put time-to-first-token for Groq and Cerebras at roughly **50–275 ms**. The sources conflict and their methods are weak. [edenai](https://www.edenai.co/post/llm-api-latency-benchmarks-speed-comparison-across-providers), [verticalapi](https://verticalapi.com/vs/groq-vs-cerebras/)
- No primary-source latency figures were found for Haiku or Gemini Flash-Lite.
- A ~150-token output at a few hundred tokens/second adds well under a second. All four look **plausibly** within budget, but none is measured. **Ticket 06 measures it.**

## Single-call option

Audio-input LLMs (Gemini Flash-Lite here) can take the recorded audio and return Cleaned Text directly. That's one network round trip instead of two. The trade-off is less control: you never see a separate Raw Transcript to debug. This is worth weighing in ticket 05.
