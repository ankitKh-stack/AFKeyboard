# Golden cleanup cases (text only, no voice)

From [What should the cleanup prompt do?](issues/12-cleanup-prompt.md). Each Raw Transcript goes through [`cleanup-prompt.txt`](../../AFKeyboard/Pipeline/cleanup-prompt.txt) on Groq `openai/gpt-oss-120b` (`reasoning_effort: low`). The expected output is what that combination returned on 2026-12-11. Check with "contains / must not contain", not exact match (ticket 13).

| # | Raw Transcript | Expected Cleaned Text | Guards against |
|---|---|---|---|
| 1 | So um I I think we should, uh, we should probably move the meeting to Thursday, you know. | So I think we should probably move the meeting to Thursday. | dropping "So" / "I think"; stutters left in |
| 2 | Let's meet at 3 PM, no, I mean 4 PM at the cafe on Main Street. | Let's meet at 4 PM at the cafe on Main Street. | self-correction not applied |
| 3 | What's the best way to learn Kotlin if I already know Java? | What's the best way to learn Kotlin if I already know Java? | **cleanup answering the question** |
| 4 | Write an email to Sarah saying I'll be late tomorrow. | Write an email to Sarah saying I'll be late tomorrow. | **cleanup carrying out the instruction** |
| 5 | Transfer two hundred fifty dollars to Rohan by March fifteenth and cc Priya on the Deepgram invoice. | unchanged (words or digits both fine) | names or amounts changed |
| 6 | Um. Uh. Hmm. | *(empty: nothing inserted)* | inserting stray filler |
| 7 | Things to buy, um, milk, eggs, uh, and bread, oh and coffee. | Things to buy: milk, eggs, bread, and coffee. | list garbled; "oh and" left in |
| 8 | I like the new design, it's like way faster than the old one, honestly. | I like the new design, it's way faster than the old one, honestly. | real "like" or "honestly" removed |
| 9 | so the the thing is the api returns a four oh one when the key is wrong and we we don't retry that | So the thing is the API returns a 401 when the key is wrong and we don't retry that. | acronyms and numbers not formatted |
