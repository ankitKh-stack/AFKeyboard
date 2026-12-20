# A separate Kotlin app for Android

Android is a second app in `android/`, written in Kotlin, beside the Windows app, which stays in C# and keeps being developed. C# on Android would have reused about 350 of the Windows app's 3,500 lines (the provider calls, Trigger rules and Vocabulary limits), but the rest, and nearly all the risk, is Android-specific, where Kotlin has the first-class tools and examples.

## Consequences

- The shared logic exists twice, so a change to the provider calls, Trigger rules or limits must be made in both apps, with its tests.
- The cleanup prompt does not: both apps build from `AFKeyboard/Pipeline/cleanup-prompt.txt`.
