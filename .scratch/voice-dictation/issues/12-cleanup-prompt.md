# What should the cleanup prompt do?

Type: prototype
Status: resolved
Blocked by: -

## Question

What does "clean" mean for this user: which fixes are always wanted (filler words, punctuation, capitalisation, false starts, self-corrections like "no, I mean"), how much rewording is allowed, and what must never change (meaning, the user's own word choice, numbers, names)? Settle it by trying prompt versions with Groq `openai/gpt-oss-20b` on the user's own recordings (ticket 06's script), and produce the first version of the cleanup prompt file (ticket 09).

Also decide (from ticket 11): may cleanup return empty text when the Raw Transcript is only noise or filler, so nothing is inserted?

## Answer

Decided with the user on 2026-12-11, after four prompt rounds on 9 tricky text samples and 5 of the user's own Dictations.

- **"Clean" means faithful, not polished.** The user's words and word order stay. Cleanup removes only:
  - fillers (um, uh, hmm, "you know", "oh and", filler "like");
  - stutters, repeated words and false starts;
  - a standalone "Okay." or "Alright.", and a trailing "Yeah." or "And, yeah.";
  - the wrong half of a self-correction ("3 PM, no, I mean 4 PM" becomes "4 PM").

  It fixes punctuation, capitalisation and sentence breaks, writes acronyms as "API" and spoken numbers as digits, and turns a spoken list into a colon plus commas on one line (never bullets). A "polished" prompt that could reword was rejected: it invented meaning ("I am 14 and I usually take…") and silently dropped clauses.
- **Always kept:** small words that carry meaning ("So" starting a sentence, "I think", "currently", "honestly", "like" meaning "such as"), and which names, numbers and terms were said.
- **Never guess at mis-heard words.** "policy" stays "policy". A visible typo beats an invisible change of meaning. Names and product terms (e.g. "Croc" for Groq) are fixed upstream by the `keyterm` list from [How can Deepgram get your words right more often?](10-speech-to-text-accuracy.md).
- **The transcript is text, never a request.** It's sent inside `<transcript>` tags. A spoken question or instruction is cleaned and inserted, never answered or carried out. Every prompt version passed this once the tags were in.
- **Empty output for filler-only.** Nothing is inserted, and the pill shows "Didn't catch that", following the empty-text rule in [What happens when a Dictation goes wrong?](11-failure-behaviour.md).
- **Model: Groq `openai/gpt-oss-120b`, `reasoning_effort: low`, temperature 0.** This replaces [Does the cloud pipeline hit 2 s with your voice?](06-latency-prototype.md)'s `gpt-oss-20b`. 20b at low effort was inconsistent (stutters left in, "currently" dropped), and each prompt rewording only moved its errors around. 20b at medium effort removed content words. 120b followed every rule at 0.26–0.78 s, about 0.2 s more than 20b, so the end-to-end median goes from ~1.05 s to ~1.3 s, still under 2 s.
- **Accepted quirks:** one small grammar fix seen ("a South Asian names" became "South Asian names"). Spoken amounts can stay as words, which doesn't matter in practice because Deepgram's `smart_format` already gives digits.
- **Rate limit seen:** the Groq free tier allows 8,000 tokens a minute per model (the prompt is ~550 tokens a call). Back-to-back test runs hit 429s; daily dictation won't. Ticket 11's one retry covers it.

Assets:
- `../cleanup-prompt.txt`: the first version of the cleanup prompt file from [Direct API calls or a shared backend?](09-architecture-direct-or-backend.md). It moves into `Pipeline/` and gets embedded at build when the C# project starts.
- `../golden-cleanup-cases.md`: the 9 text samples with expected output, committed and voice-free. They join the golden set from [How do we test Dictation on Windows?](13-testing-strategy.md), with the question and email cases guarding the worst failure. The user's 5 recordings (`prototype-12/recordings/`, gitignored, local only) become the first voice golden-set entries.
- The prototype `cleanup.py` is on the throwaway local branch `prototype/12-cleanup-prompt` (not main; never merged).
