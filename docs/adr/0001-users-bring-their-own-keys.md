# Users bring their own API keys

The first shared version goes to invited people, free, with nothing to spend on running it. So each person enters their own Deepgram and Groq keys, and there is no backend. This reverses the v1 rule "never give this build to anyone until a backend exists": that rule guarded against shipping the owner's keys, and the app contains no keys. They are typed in by each user and encrypted on their own PC or phone. A backend holding the owner's keys is put off until the app goes public, and would replace only the inside of `Pipeline/`.

## Consequences

- Everyone must create two provider accounts before their first Dictation, so first-run setup has to walk them through it.
- The owner's keys must never be embedded in the app, even encrypted: anyone can extract them.
