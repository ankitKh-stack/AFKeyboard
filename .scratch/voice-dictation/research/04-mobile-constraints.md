# 04 — Which mobile constraints shape the architecture?

Research ticket 04 (wayfinder). Question: a voice dictation tool (hold/tap, speak, cloud STT + LLM cleanup, text inserted at the cursor) ships Windows first, then Android, then iOS. What do Android and iOS allow, and what must the Windows design not do so the mobile ports can follow?

Researched 2026-12-06. Primary sources first (developer.android.com, AOSP source, developer.apple.com, App Review Guidelines). Where only non-primary evidence exists, it is marked **[secondary]**. Where a conclusion is my inference rather than a stated fact, it is marked **[inference]**.

---

## TL;DR

- **Android:** a custom keyboard (`InputMethodService`) can record the mic, call the network, and insert text at the cursor through `InputConnection`. It needs `RECORD_AUDIO` (a runtime permission that must be requested from an Activity, not from the keyboard view) and `INTERNET`. While its window is showing, the system binds it with foreground-level flags, which is what lets it use the mic. Accessibility-service and overlay-bubble alternatives exist but carry Play policy and OS restrictions.
- **iOS:** a custom keyboard extension **cannot record audio**: Apple's docs say so, and audio APIs return errors in extensions. With Full Access it can use the network and write to a shared App Group container. It runs under a lower, device-dependent memory limit. Shipping dictation keyboards hand recording to the **containing app**, which conflicts with App Review 4.4.1 ("must not launch other apps besides Settings"). Since iOS 26.4 there is also no public way to return to the host app.
- **Architecture consequence:** keep the pipeline (capture → STT → cleanup → text) as a platform-neutral core with a narrow "insert text" output and a "get audio" input. Assume that on iOS capture happens in a different process from insertion, joined only by a shared container. Put API keys and the cleanup prompt behind a backend you control, not in the client.

---

## (a) Android

### A1. How an IME commits text

- An IME is an app containing a class that extends `InputMethodService`, declared as a service protected by `android.permission.BIND_INPUT_METHOD` with an intent filter for `android.view.InputMethod`. ([Create an input method](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method))
- Text goes to the focused field through an `InputConnection` obtained from `InputMethodService.getCurrentInputConnection()`. `commitText()` "Commits a CharSequence to the text field and sets a new cursor position". `setComposingText()` shows provisional text that can then be replaced by a commit. `deleteSurroundingText()` and `getTextBeforeCursor()` / `getTextAfterCursor()` edit and read around the cursor. (same page)
- `getCurrentInputConnection()` returns "the currently active InputConnection that is bound to the input method, or null if there is none". ([InputMethodService reference](https://developer.android.com/reference/android/inputmethodservice/InputMethodService))
- Editing calls return "false if the input connection is no longer valid", and reads "trigger an IPC round-trip". ([InputConnection reference](https://developer.android.com/reference/android/view/inputmethod/InputConnection)) So the field can disappear while the cloud request is in flight. The commit step must re-fetch the connection and handle failure.
- An IME can declare a "voice" input-mode subtype (`android:imeSubtypeMode`) and can switch to another IME with `switchToNextInputMethod()` / `switchInputMethod()`. ([Create an input method](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method); [InputMethodService](https://developer.android.com/reference/android/inputmethodservice/InputMethodService))
- Password fields: the IME is told the field type (`TYPE_TEXT_VARIATION_PASSWORD`), and the docs caution to handle it and "Don't store passwords on a device". (Create an input method)

### A2. Can the IME record the mic itself?

- `RECORD_AUDIO` is a dangerous (runtime) permission. Since Android 11 the user can grant it "Only this time". ([Request runtime permissions](https://developer.android.com/training/permissions/requesting))
- **Requesting it from an IME:** the request APIs are Activity-based: `ActivityResultContracts.RequestPermission` is registered "in your activity or fragment", and `ActivityCompat.requestPermissions(Activity, …)` takes an Activity. (same page) An `InputMethodService` is a `Service`, not an Activity, so the IME must launch an Activity of its own app to show the prompt. **[inference from the API signatures]** Starting an Activity from a non-Activity context requires `FLAG_ACTIVITY_NEW_TASK`. ([Android 9 behavior changes](https://developer.android.com/about/versions/pie/android-9.0-changes-all)) The docs also say: "Ask for a permission in context, when the user starts to interact with the feature". (Request runtime permissions)
- **Background mic access is blocked:** since Android 9, "If your app is running in the background … Your app cannot access the microphone or camera." (Android 9 behavior changes)
- **Why an IME can record anyway:** in AOSP, while the IME window is showing, the system binds it with `IME_VISIBLE_BIND_FLAGS = BIND_AUTO_CREATE | BIND_TREAT_LIKE_ACTIVITY | BIND_FOREGROUND_SERVICE | BIND_INCLUDE_CAPABILITIES | BIND_SHOWING_UI`. When hidden, the binding is `BIND_NOT_VISIBLE | BIND_NOT_FOREGROUND | BIND_IMPORTANT_BACKGROUND …`. ([AOSP InputMethodBindingController.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/inputmethod/InputMethodBindingController.java)) **[inference]** `BIND_INCLUDE_CAPABILITIES` passes the binder's while-in-use capabilities to the IME process. So recording works while the keyboard is visible and should be expected to fail once it is hidden. Design the hold/tap flow to record only while the keyboard view is up.
- **Recording past the keyboard's visibility needs a foreground service:** a `microphone`-type FGS needs `FOREGROUND_SERVICE_MICROPHONE` plus a granted `RECORD_AUDIO`. Because `RECORD_AUDIO` is a while-in-use permission, "you cannot create a microphone foreground service while your app is in the background". ([FGS types](https://developer.android.com/develop/background-work/services/fgs/service-types)) Being "the device's current input method" exempts an app from the *background-start* restriction. ([Background start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)) That IME exemption is **not** in the separate list of while-in-use exemptions (system component, widget, notification, PendingIntent from a visible app, DPC, `VoiceInteractionService`, `START_ACTIVITIES_FROM_BACKGROUND`). (same page) The FGS must be started while the app is visible. On Android 14+, missing the permission at creation time throws `SecurityException`. (same page) Play requires FGS types to be declared in Play Console. (FGS types)
- Since Android 12 the system shows a privacy indicator whenever an app uses the mic. (Request runtime permissions)

### A3. Network from an IME

- No IME-specific restriction is documented. The IME is an ordinary app component, so the normal `INTERNET` install-time permission applies. **[inference: absence of any restriction in the IME guide and reference]** Network calls must stay off the main thread. StrictMode flags DNS lookups as network I/O. (Android 9 behavior changes)

### A4. Alternatives to an IME and their limits

- **Accessibility service** (could insert text into other apps' fields without being the keyboard): Google Play restricts the Accessibility API. Only services "designed to help people with disabilities" may set `isAccessibilityTool`. Every other app needs in-app prominent disclosure with "affirmative user action for consent". Uses that "autonomously initiate, plan, and execute actions" are prohibited, but "deterministic, rule-based automation" is not. ([Play: Use of the AccessibilityService API](https://support.google.com/googleplay/android-developer/answer/10964491)) A dictation product is not primarily a disability tool. It would need the disclosure path, and review risk is high. **[inference]**
- **Floating bubble / overlay (`SYSTEM_ALERT_WINDOW`):** holding this permission exempts an app from FGS background-start limits. On Android 15+ targets, the app must also "currently have a visible overlay window". ([Background start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)) A bubble still has no way to insert text into another app's field without an IME or an accessibility service. **[inference]** It would also still need a visible-state start for its mic FGS (A2).
- **`VoiceInteractionService`** (assistant role) is on the while-in-use exemption list (same page), but it means becoming the user's default digital assistant, a different product. **[inference]**

**Android verdict:** an IME is the documented, policy-clean path. It handles capture, network, and insertion in one process, and needs a small companion Activity for the permission prompt and settings.

---

## (b) iOS

### B1. Microphone

- "Custom keyboards, like all app extensions in iOS 8.0, have no access to the device microphone, so dictation input is not possible." ([Custom Keyboard, App Extension Programming Guide (archive)](https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/CustomKeyboard.html))
- "App extensions in iOS 8 are not allowed to record audio." `AVAudioRecorder` record calls, `AVAudioEngine` start with the input node, and `AudioQueueStart` on input queues "will return errors". ([Technical Q&A QA1872](https://developer.apple.com/library/archive/qa/qa1872/_index.html), 2014)
- Apple's Full Access documentation lists "No access to microphone and speaker" as a default restriction, and does not list the mic among what open access unlocks. ([Configuring open access for a custom keyboard](https://developer.apple.com/documentation/uikit/configuring-open-access-for-a-custom-keyboard))
- I found **no** Apple documentation granting keyboard extensions mic access as of iOS 26.x. A third-party vendor's help page states that its keyboard "records in place" on iOS 26.4. ([Wispr Flow: Adapting to iOS 26.4](https://docs.wisprflow.ai/articles/6269634092-adapting-to-ios-26-4)) **[secondary; unverified against Apple; open question, see below]**

### B2. Network and shared data (Full Access)

- "By default, a keyboard has no network access and cannot share a container with its containing app." Setting `RequestsOpenAccess` = `YES` in Info.plist expands the sandbox. (Custom Keyboard guide) The user must also turn on "Allow Full Access" in Settings. At runtime, check `UIInputViewController.hasFullAccess`. (Configuring open access)
- Without open access the default sandbox "prevents writing to the containing app's shared group containers (reading is permitted)". With it, "The keyboard and containing app can employ a shared container" and "can send keystrokes and other input events for server-side processing". (Configuring open access)
- Obligations: "don't store received keystroke or voice data beyond the time needed to provide text back to the user or to provide features that you explain to the user". (Configuring open access)
- App Review 4.4.1: keyboards must "Remain functional without full network access and without requiring full access". ([App Review Guidelines 4.4.1](https://developer.apple.com/app-store/review/guidelines/#keyboards)) So a dictation-only keyboard still needs a usable typing fallback.

### B3. Memory and lifecycle

- "Your custom keyboard code executes in a separate process, and that process has a limit on the amount of memory it may use. If your keyboard extension exceeds the memory limit the system terminates it." "The memory limits vary from model to model." ([Creating a custom keyboard](https://developer.apple.com/documentation/uikit/creating-a-custom-keyboard)) Apple does not publish a number.
- "Memory limits for running app extensions are significantly lower than the memory limits imposed on a foreground app". Extensions should launch "well under one second". ([App Extension Programming Guide: Creating an extension](https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/ExtensionCreation.html))
- Extensions cannot use `sharedApplication` and cannot "Perform long-running background tasks". Only Today widgets may call `NSExtensionContext.openURL`. They may start `NSURLSession` uploads and downloads. ([App Extension Programming Guide: overview](https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/ExtensionOverview.html))
- Consequence **[inference]**: no on-device ML model or large audio buffer in the keyboard. The keyboard should stay a thin client.

### B4. Inserting text

- Through `textDocumentProxy` (`UITextDocumentProxy`): `insertText`, `deleteBackward`, `documentContextBeforeInput`, `adjustTextPositionByCharacterOffset`, `selectedText`. (Custom Keyboard guide; Creating a custom keyboard)
- The system replaces custom keyboards with the system keyboard in secure (password) fields and phone-pad fields. (Custom Keyboard guide) Host apps may also reject third-party keyboards entirely. **[general iOS behavior; not re-verified here]**

### B5. How shipping dictation keyboards work around B1

- Pattern: the keyboard opens its **containing app**, which records (it owns the mic permission), runs STT, and writes the transcript to the App Group. The keyboard then inserts it. A developer describes exactly this flow (`extensionContext.open(URL("myapp://dictation"))`, transcript via App Group, Darwin notification) on Apple's forums. ([Apple Developer Forums thread 826851](https://developer.apple.com/forums/thread/826851)) Wispr Flow's help says "iOS requires us to bring you back to the Flow app to turn on the mic from the keyboard". It keeps a "Flow session" with the mic open in the app so later dictations don't need the round trip. ([Wispr Flow iPhone FAQ](https://docs.wisprflow.ai/iphone/faq); [9to5Mac review](https://9to5mac.com/2025/06/30/wispr-flow-is-an-ai-that-transcribes-what-you-say-right-from-the-iphone-keyboard/)) **[secondary]**
- **Policy tension:** App Review 4.4.1 says keyboards must not "Launch other apps besides Settings". (App Review Guidelines) Apps using the round trip ship anyway, but they rely on the reviewer's discretion, not on a sanctioned API. **[inference]**
- **Returning to the host app:** in that forum thread, Apple DTS (Quinn, Jun 2026) answered "No" to whether there is a public API for a keyboard to identify its host app, or for the container to learn which app launched it. The enhancement request (FB22247647) is open with no timeline. On iOS 26.4 the private workarounds stopped working. Without the host ID the app can only send the user Home, or leave them to tap the system "◀ back" breadcrumb. (Forums thread 826851)
- Keeping the mic alive in the containing app between dictations relies on the background `audio` mode. Recording must be visibly indicated and consented: App Review 2.5.14 requires "explicit user consent and … a clear visual and/or audible indication when recording". (App Review Guidelines)

**iOS verdict:** iOS forces a two-process design. The containing app captures audio (and may call STT/LLM). The keyboard extension inserts text. They meet only through an App Group container (Full Access required for keyboard writes) plus a signal. The round trip is policy-grey under 4.4.1 and, since 26.4, has no public return path.

---

## Constraints the Windows-first architecture must not violate

1. **Capture and insertion are separate seams.** On iOS they run in different processes (containing app vs. keyboard extension). On Android they share one process. Model "audio source" and "text sink" as independent interfaces joined by a transcript handoff, not by in-memory callbacks or shared global state.
2. **The transcript handoff must work through a file or key-value store.** The iOS path is an App Group container plus a notification. Never assume the recorder can call the inserter directly.
3. **Insertion is "commit a final string at the cursor", and it can fail.** Android `commitText` returns false if the field is gone. iOS `insertText` has no selection control and is swapped out in secure fields. Don't design on Windows-only features such as arbitrary selection replacement, reading the whole document, or injecting into password fields.
4. **Recording is user-initiated and visible.** Android has no background mic and needs a visible keyboard or an FGS started while visible. iOS needs a visible indicator (2.5.14). No always-listening or hotword-in-background design.
5. **The network client must be small and stateless.** The iOS keyboard has a low memory ceiling and a short launch budget, and needs Full Access for any network call. Do STT and LLM cleanup in the cloud. No on-device models in the insertion component.
6. **API keys and the cleanup prompt live on a backend you control, not in the client.** Android's guidance: secrets hardcoded in an app can be retrieved "very easily" by reverse engineering. ([Android: hardcoded cryptographic secrets](https://developer.android.com/privacy-and-security/risks/hardcoded-cryptographic-secrets)) A backend also lets the prompt change without app review on all three platforms. **[inference: same holds for iOS/Windows binaries]** If a "bring your own key" mode exists, store the key in OS secure storage (Android Keystore / iOS Keychain shared via access group / Windows Credential Manager). On iOS, the component that calls the network must be able to read it.
7. **Don't retain audio or keystrokes beyond delivering the text** unless the user is told why (Apple open-access rule, B2). Make retention a server-side policy, not a client feature.
8. **The core must degrade gracefully** when the mic permission is denied (Android guidance: "if microphone access is denied, you must still promote full usability of text functionality") or Full Access is off (App Review 4.4.1). The mobile keyboard must still type.
9. **Use no insertion mechanism that only accessibility APIs can provide.** On Android the Play policy makes that path costly (A4), and on iOS it doesn't exist. Windows may use SendInput/UIA, but behind the same "text sink" interface.

## Open questions

- Has iOS 26.x added any sanctioned mic access for keyboard extensions? A vendor claims "records in place" on 26.4, but no Apple doc or release note was found. Check the iOS 26 release notes and WWDC26 sessions before building the iOS port.
- Does App Review currently reject the keyboard → containing-app round trip under 4.4.1? This is only answerable from review experience, not from documentation.
- Confirm empirically on an Android 14+ device that `AudioRecord` in an IME works while the keyboard is shown and stops when it is hidden (inferred from AOSP bind flags, A2).
