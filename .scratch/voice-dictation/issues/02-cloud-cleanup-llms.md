# Which cloud LLMs fit the cleanup step?

Type: research
Status: resolved
Blocked by: -

## Question

Which cloud LLMs can turn a Raw Transcript into Cleaned Text (remove fillers, fix punctuation/formatting, no meaning changes) fast and cheap enough to fit a ~2 s total budget? Compare time-to-first-token / total latency for a ~100-word input, price per typical Dictation, and any providers that do speech-to-text and cleanup in one call. Facts only, cited; the pick is ticket 05.

## Answer

Findings: [research/02-cloud-cleanup-llms.md](../research/02-cloud-cleanup-llms.md). Cleanup costs a fraction of a cent per Dictation on any small model. No primary source gives latency figures. Gemini Flash-Lite accepts audio directly, so it can transcribe and clean up in one call. Groq offers speech-to-text and cleanup under one API key.
