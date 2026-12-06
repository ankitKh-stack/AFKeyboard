# Which cloud speech-to-text providers fit?

Type: research
Status: resolved
Blocked by: -

## Question

Which cloud speech-to-text APIs fit an English-only personal Dictation tool with a ~2 s budget from Trigger release to Insertion? Compare the serious candidates on accuracy for conversational English, latency (upload-after vs streaming), price per hour of audio, free tiers, and how easy they are to call from C# and from Kotlin. Facts only, cited to primary sources; the pick is ticket 05.

## Answer

Findings: [research/01-cloud-speech-to-text.md](../research/01-cloud-speech-to-text.md). Every candidate costs well under $1/month for personal use, so the pick turns on latency and accuracy, which ticket 06 measures. Groq Whisper is the cheapest. Deepgram has streaming and a $200 free credit. OpenAI's 4o transcribe models show as deprecated.
