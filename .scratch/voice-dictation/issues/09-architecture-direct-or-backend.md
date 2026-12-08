# Direct API calls or a shared backend?

Type: grilling
Status: resolved
Blocked by: 04, 05

## Question

Does each client app call the speech-to-text and cleanup APIs directly, or go through a small backend shared by Windows and later Android/iOS? Where does shared logic such as the cleanup prompt live, given ticket 04's mobile constraints?

## Answer

Decided with the user on 2026-12-08. A backend was chosen and then reversed in the same session; the final answer is direct calls.

- **Direct calls.** The Windows app calls Deepgram (speech-to-text) and Groq (cleanup) itself. No server in this map, so the 1.05 s measured in ticket 06 stands with no extra hop.
- **One seam.** The whole pipeline sits behind `Pipeline/`: audio in, Cleaned Text or a failure out. Trigger, Audio and Insertion never see a provider, so a backend can later replace just that folder.
- **Keys.** The user's own Deepgram and Groq keys, stored with DPAPI and pasted once through a small settings window. Never in a config file or the repo.
- **Cleanup prompt.** One plain text file in the repo, embedded into the `.exe` at build time. It is the single source of truth: Android copies it, and a future backend will serve it.
- **Sharing is a standing goal, not this map's job.** The user wants others to use the app eventually. Direct calls put keys on the device, so the app must not be given to anyone until a backend exists. The later "share with others" map starts with that backend. Leanings recorded while it was briefly on the table: a full proxy (audio in, Cleaned Text out; keys, prompt and usage counting on the server), C# ASP.NET Core, invited users with per-user hashed tokens before any public accounts, and no audio or text kept on the server.
