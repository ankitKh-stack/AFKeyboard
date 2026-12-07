# Which speech-to-text and cleanup providers do we pick?

Type: grilling
Status: resolved
Blocked by: 01, 02

## Question

Given the research in tickets 01 and 02, which speech-to-text provider and which cleanup LLM does v1 use (or one provider for both), and why?

## Answer

Decided in a grilling session on 2026-12-06. This is a shortlist; ticket 06 measures it and picks the winner.

- **Pipeline shape:** two-step (speech-to-text produces the Raw Transcript, then a cleanup LLM produces the Cleaned Text). You can see the Raw Transcript for debugging, each part can be swapped on its own, and the cleanup prompt stays plain text that Android can reuse.
- **Audio mode:** upload-after first (send the whole recording when the Trigger is released). Streaming only if ticket 06 shows upload-after misses ~2 s.
- **Shortlist for ticket 06:**
  1. **Default: Groq for both steps.** `whisper-large-v3-turbo`, then Llama 3.1 8B Instant. One account, one API key.
  2. **Challenger: Deepgram Nova-3, then the same Groq Llama cleanup.** The cleanup step is the same, so only the speech-to-text step differs. This is the streaming fallback.
  3. **Challenger: Gemini Flash-Lite one-call.** Audio in, Cleaned Text out, one round trip.
- **Cleanup model size:** start with Llama 3.1 8B Instant; move to a larger Groq model (~70B) only if ticket 06 shows its Cleaned Text is poor.
- **Ruled out for now:** AssemblyAI (price unconfirmed), OpenAI (older models deprecated), Cerebras and Claude Haiku (no clear advantage over Groq for this job).
