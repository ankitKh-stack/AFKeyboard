# A floating bubble on Android, not a keyboard

On Android, AFKeyboard is a bubble that floats beside the user's normal keyboard, run by an accessibility service, which also does the Insertion. A dictation-only keyboard needs fewer permissions and is the route Android documents, but the user would have to switch keyboards before and after every Dictation; a full keyboard would mean building all of typing. This reverses the preference for a keyboard in the 2026-12-06 mobile research: Wispr Flow has since shipped the same approach on Google Play.

## Consequences

- Google Play requires a declaration and in-app consent for the accessibility permission, and may still refuse it.
- Android 17's optional Advanced Protection mode is reported to block accessibility services that aren't accessibility tools, so AFKeyboard may not work there.
- Android restricts using the microphone from the background, and its documentation doesn't list accessibility services as an exception. It worked anyway in a device test on 2026-12-20 (Galaxy A54, Android 17): 28 of 28 recordings and Insertions across Messenger, Chrome, Gmail and Samsung Notes, 6 of them after 9 minutes locked and unplugged. An overnight lock and other phone makers are untested. If it stops working, the fallback is the dictation-only keyboard.
