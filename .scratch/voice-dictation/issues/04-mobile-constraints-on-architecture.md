# Which mobile constraints shape the architecture?

Type: research
Status: resolved
Blocked by: -

## Question

What do Android and iOS allow for a Dictation-style keyboard? Specifically: can an Android IME (custom keyboard) record the microphone itself, and what permissions/UX does that need; can an iOS custom keyboard extension access the microphone or network, and how do existing dictation keyboards work around the limits (e.g. bouncing to the containing app)? Conclude with the constraints a Windows-first architecture must not violate so these platforms can follow. Facts only, cited.

## Answer

Findings: [research/04-mobile-constraints.md](../research/04-mobile-constraints.md) (also on branch `research/mobile-constraints`). Android: a custom keyboard (IME) can record, call the network and commit text itself; RECORD_AUDIO must be requested from an Activity, and recording should be tied to the visible keyboard (needs a device test). iOS: keyboard extensions cannot record audio at all; the known workaround (bouncing to the main app) conflicts with App Review 4.4.1 and reportedly broke on iOS 26.4. Constraints for a Windows-first design: keep audio source and text sink separate, treat Insertion as "commit a final string, may fail", record only on visible user action, keep the client thin with speech-to-text and cleanup in the cloud, keep API keys and the cleanup prompt off the device (backend or OS secure storage), and don't keep audio after delivery.
