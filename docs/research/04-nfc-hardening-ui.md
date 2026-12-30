# 04. NFC card reading, Android hardening, UI and card data rules

Research date: 2026-12-30. No app code was written and nothing downloaded was run.

How to read this file:

- A link next to a claim means the linked page was opened for this research, apart from the exceptions below.
- **Seen only as a search engine's extract**, because the page blocked or did not load: Visa's Brand Center page, Mastercard's FAQ, the NPCI contactless pages, Stripe's page on device numbers, US patent 8991699 and Samsung's forum thread. Open these by hand before quoting them.
- **[Unverified]** means no reliable source was found, or the claim comes from general knowledge. Test it on a phone before relying on it.
- **[Estimate]** means a judgement made here, not a sourced number.

Versions current on this date: Android 17 is API level 37, Compose UI and Animation are [1.13.1](https://developer.android.com/jetpack/androidx/releases/compose-ui), Navigation 3 is [1.2.2](https://developer.android.com/jetpack/androidx/releases/navigation3). ColorOS 17 (Android 17) was scheduled for the Find X9 series in [October 2026](https://9to5google.com/2026/10/13/oppo-confirms-list-of-devices-getting-its-android-17-update-rollout-starts-this-month/). One UI 9 (Android 17) reached the Galaxy S24 Ultra in India and Europe in [October 2026](https://www.sammobile.com/news/galaxy-s24-stable-one-ui-9-0-update-rollout-begins/), at first only for beta users.

## Summary of recommendations

| Topic | Decision |
|---|---|
| NFC "tap to fill" | Not in v1. Add in v1.1 with a small reader of our own, not the library. |
| Minimum Android version | API 31 (Android 12) from a hardening point of view. Target API 37. |
| Screen protection | `FLAG_SECURE` on the whole app, always, in release builds. |
| Digits entry | In-app keypad for PIN, card number, expiry and CVV. The system keyboard is used only for names. |
| Copying | Card number can be copied, with the sensitive flag and a timed clear. CVV can never be copied. |
| Backup by the system | Off in three separate ways. The app's own encrypted export is the only backup. |
| Root detection | None. |
| Look | White or near-black canvas, one green accent, ten muted card colours, no bank or network logos. |
| Test data | Only published test numbers, with a CI check that rejects any other valid card number. |

---

# Part A. NFC card reading

## A1. Verdict

**Put it in v1.1. Effort: medium.** Write a minimal read-only reader in Kotlin and do not add the library.

Reasons to keep it out of v1:

1. It only saves typing 16 digits and an expiry date, once per card. It does not read the CVV, and usually not the name. Razorpay ships the same feature in India and states that a tap [reads only the number and expiry](https://razorpay.com/docs/payments/payment-methods/cards/features/card-tap-and-read).
2. The protocol can be tested with recorded exchanges, but the radio part needs real cards on real phones. That is the slow part, and it should not delay the encryption and backup work.
3. It adds the app's only input that comes from an outside device.
4. RuPay behaviour is the least documented, and it matters for Indian users. See A6.

Reasons not to drop it: the feature is useful for someone entering 20 to 30 cards, the permission is [`NFC`, protection level normal](https://developer.android.com/reference/android/Manifest.permission#NFC) (no prompt), and it needs no network.

**What v1 should do to prepare:** nothing beyond letting the "Add card" form open with a number and expiry already filled in.

## A2. Library compared with our own reader

Library: [devnied/EMV-NFC-Paycard-Enrollment](https://github.com/devnied/EMV-NFC-Paycard-Enrollment), Apache-2.0, version 3.2.0 released [2026-08-31](https://repo1.maven.org/maven2/com/github/devnied/emvnfccard/library/3.2.0/), and still maintained.

| Point | Library 3.2.0 | Our own minimal reader |
|---|---|---|
| Work needed | Small: wrap `IsoDep`, map the result | Medium: about 350 to 500 lines of Kotlin plus 200 to 300 lines of tests [Estimate] |
| Size before shrinking | 436,914 bytes, plus dependencies: commons-lang3 673,587, commons-collections4 751,914, commons-io 538,910, slf4j-api 41,125, bit-lib4j 13,892. About 2.46 MB in total (sizes from Maven Central) | About 10 to 20 KB [Estimate] |
| Size after R8 | Not measured. The jar also carries `smartcard_list.txt`, a 628,096-byte list of chip names. R8 shrinks code, so this file probably has to be excluded by hand **[Unverified]** | Negligible |
| Reflection | Yes. [`AnnotationUtils`](https://github.com/devnied/EMV-NFC-Paycard-Enrollment/blob/master/library/src/main/java/com/github/devnied/emvnfccard/parser/apdu/annotation/AnnotationUtils.java) scans the fields of `EmvTransactionRecord` and `CPLC` and calls `setAccessible` | None |
| R8 rules | The README gives none. Keep rules are needed for those two classes and the `@Data` annotation | None |
| Code to trust | 81 source files, about 909 KB of Java source, covering transaction logs, chip serial data and 35+ schemes. CardPotli needs none of that | Small enough to read in one sitting |
| What it reads | More than needed. Reading the card's transaction history is [on by default](https://github.com/devnied/EMV-NFC-Paycard-Enrollment#getting-started) | Number and expiry only. Everything else is dropped |
| Logging | Uses slf4j, with some warnings carrying exception text | None |
| Edge cases | Many years of odd cards handled | We have to find them ourselves |

The library is good and is the right reference for how real cards behave. It is too large for an app whose main selling points are small size and code that can be audited. If our own reader turns out to be unreliable on real cards, using the library with keep rules is the fallback.

Other references: [deadboy18/tapread](https://github.com/deadboy18/tapread) (Apache-2.0, built on the library above) and [Arm63/android-emv-nfc-card-reader](https://github.com/Arm63/android-emv-nfc-card-reader) (MIT, Kotlin, depends only on androidx.core and coroutines). The second one's list of supported networks does not mention RuPay.

## A3. What the minimal reader does

1. The user opens "Add card" and taps "Read with NFC". Reader mode is on only while this screen is visible.
2. `SELECT 2PAY.SYS.DDF01` (the directory of apps on the card).
3. Take the application IDs from the reply and sort by priority. If there is no directory, try the known IDs in A5.
4. `SELECT` the application and read its PDOL, the list of values the card wants from a terminal.
5. `GET PROCESSING OPTIONS` (GPO) with those values: amount 0, country 356, currency 356, today's date, random number, terminal qualifiers.
6. Look for the number and expiry in the reply. If they are missing, `READ RECORD` for the files the card listed.
7. Take tag `5A` (number) and `5F24` (expiry), or tag `57` (track 2 equivalent), which contains both.
8. Check length and Luhn, fill the form, close the connection, wipe the buffers.

Commands allowed in code: `SELECT`, `GET PROCESSING OPTIONS`, `READ RECORD`, and nothing else. The library's README lists commands a reader should never send. Two matter most: `GENERATE AC` uses up the card's offline counters, and `VERIFY` [can permanently block the card application](https://github.com/devnied/EMV-NFC-Paycard-Enrollment#what-this-library-will-never-do).

One hard limit: cards that use the newer Kernel 8 secure channel [cannot be read by any read-only tool](https://github.com/devnied/EMV-NFC-Paycard-Enrollment#what-this-library-will-never-do).

## A4. Hostile cards

A fake card can send any bytes. The parser must treat them as untrusted:

- Cap each reply, the number of records (for example 32), the nesting depth (for example 6) and the total time (for example 3 seconds).
- Check every length field against the bytes that are really there before reading.
- Accept a number only if it is 12 to 19 digits and passes Luhn. Accept an expiry only if the month is 01 to 12.
- Never show text from the card, or strip it to plain characters and cap it at 20.
- Any error leads to one message and an empty form. Never log the bytes.
- The result goes into the form for the user to confirm. Nothing is saved automatically.
- Write it in Kotlin. Bad input then causes a caught exception, not memory corruption.

## A5. Network coverage

Application IDs from the library's [`EmvCardScheme`](https://github.com/devnied/EMV-NFC-Paycard-Enrollment/blob/master/library/src/main/java/com/github/devnied/emvnfccard/enums/EmvCardScheme.java):

| Network | Application ID | Expected result |
|---|---|---|
| Visa | A0000000031010 | Works. Number and expiry normally come in the GPO reply as track 2 |
| Mastercard | A0000000041010 | Works. Usually needs `READ RECORD` |
| Maestro | A0000000043060 | Works on older debit cards |
| Amex | A000000025... | Should work. Test it |
| Diners | A0000001524010 | Should work. Test it |
| Discover | A0000001523010 | Should work. Test it |
| RuPay | A0000005241010 | **[Unverified]** See A6 |

The "expected result" column is general knowledge **[Unverified]** until tried with real cards.

## A6. Questions asked, with answers

**Does RuPay work?** The library and tapread both list RuPay. No independent report was found of RuPay cards being read, or failing to be read, by a phone app. NPCI says a regular chip RuPay card [supports contact payments only](https://npci.org.in/what-we-do/rupay-contactless/faqs), so it will never answer a phone. This is the first thing to test in v1.1.

**Does a read change the transaction counter?** Assume yes, by one, for many cards.

- The card itself [manages the counter](https://mvallim.github.io/emv-qrcode/docs/EMV_v4.4_Book_3_Application_Specification.pdf) (EMV Book 3).
- On Visa contactless the cryptogram and counter value [come back in the GPO step](https://i.blackhat.com/eu-19/Wednesday/eu-19-Galloway-First-Contact-Vulnerabilities-In-Contactless-Payments-wp.pdf) instead of a separate command. The library also reports cards answering GPO with a [cryptogram nobody asked for](https://github.com/devnied/EMV-NFC-Paycard-Enrollment#what-this-library-will-never-do).
- No source was found that states outright that GPO alone moves the counter. **[Unverified]** To check, read tag `9F36` twice in a row on one card.
- It matters because some issuers reject a counter that jumps too far. One card platform's documentation shows an example with a [maximum jump of 15](https://developers.pismo.io/pismo-docs/docs/application-transaction-counter-atc).
- So: send one GPO per tap, stop after the first success, never retry in a loop, and never re-read saved cards.
- A read cannot take money. No amount is authorised and nothing is sent to a bank.

**Does contactless switched off by the bank stop the read?** It depends on the bank.

- In India, new cards are issued with contactless off. The [RBI rule of January 2020](https://www.rbi.org.in/Scripts/NotificationUser.aspx?Id=11788) says cards start with contact-based domestic use only and the customer switches contactless on.
- If the bank blocks on its server, the chip still answers and the read should work. If the block is written to the chip, the card refuses. tapread treats the replies `6A82` and `6985` as "locked in the bank app".
- Which method Indian banks use was not found **[Unverified]**.
- Message to show: "This card didn't answer. Contactless may be switched off, or the card has none. You can type the number instead."

**Can the number read differ from the printed one?** Yes.

- A phone or watch wallet always returns a [device number with its own expiry](https://support.stripe.com/questions/how-do-card-numbers-work-with-apple-pay-and-google-pay-and-what-is-dynamic-last4), not the card's number.
- For plastic cards, a US patent describes the [contactless number not matching the printed one](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/8991699) as a known problem. How common this is with Indian issuers was not found **[Unverified]**.
- So the form must always say "Check that these digits match your card" and stay editable.

**Will the wallet app grab the tap?** Not while reader mode is on. [`enableReaderMode`](https://developer.android.com/reference/android/nfc/NfcAdapter#enableReaderMode(android.app.Activity,%20android.nfc.NfcAdapter.ReaderCallback,%20int,%20android.os.Bundle)) limits the NFC chip to reading and switches off card emulation while the screen is in front.

- Use the flags `FLAG_READER_NFC_A`, `FLAG_READER_NFC_B` and `FLAG_READER_SKIP_NDEF_CHECK`.
- Turn it on in `onResume` and off in `onPause`.
- Do not declare NFC intent filters. Android would then offer CardPotli whenever any tag is touched, and the app would gain another outside entry point.
- Declare `android.hardware.nfc` with `required="false"` so phones without NFC can install the app.

**OPPO and Samsung quirks?** No documented problem with reader mode was found for ColorOS or One UI **[Unverified]**. Antenna position differs by model, so the screen should say "Move the card slowly over the back of the phone".

## A7. Testing without real cards

- Put a one-function interface, bytes in and bytes out, between the reader and `IsoDep`.
- Write transcripts by hand using the published test numbers in Part D: Visa in GPO, Mastercard in records, RuPay, two apps on one card, no directory, locked card, truncated reply, wrong lengths, endless "more data".
- Do not commit recordings of real cards. They contain the real number. For the same reason, do not copy the test fixtures of other projects without checking them.
- Add a random-bytes test: the parser must never crash or hang.
- The last step is a manual checklist with real cards on both target phones. That cannot be automated.

---

# Part B. Android hardening

Main threats for this app: someone holding the unlocked phone, a malicious app on the same phone, a copy of the app's data leaving the phone, and screen capture. An attacker with root is out of scope for screen-level controls. Encryption is covered in a separate research file.

## B1. Must-have for v1

| # | Control | Minimum API | What it does not do |
|---|---|---|---|
| 1 | `FLAG_SECURE` on the only activity, set before content is drawn | 1 | Does not stop a camera or a rooted phone |
| 2 | `setRecentsScreenshotEnabled(false)` as a second layer | 33 | Covers the recents preview only |
| 3 | In-app keypad for every digit field | any | Names still use the system keyboard |
| 4 | `isSensitiveData` on card details, PIN keypad and forms | 34 | Services that claim to be accessibility tools can still read |
| 5 | `setHideOverlayWindows(true)` and `filterTouchesWhenObscured` | 31 / 9 | System windows can still appear on top |
| 6 | Sensitive flag on copied numbers, timed clear, no CVV copy | 33 for the flag | Samsung clipboard history may keep a copy |
| 7 | System backup and device transfer off | 23 / 31 | Phone makers may ignore the app's rules |
| 8 | Lock on background, on screen off and when idle | any | |
| 9 | No secrets in saved state, navigation arguments, logs or `toString()` | any | |
| 10 | Only the launcher activity exported, no deep links | any | |
| 11 | No autofill hints and no assistant content | 26 / 23 | Password managers can still see that an app is open |
| 12 | No `INTERNET` permission, checked in CI on the final manifest | any | A library could add it, which is why CI checks |

## B2. Details

### Screenshots, recents and screen sharing

- `FLAG_SECURE` keeps the window out of screenshots and [off non-secure displays](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_SECURE). OWASP adds that users see a [blank screen in the recents view](https://github.com/OWASP/owasp-mastg/blob/master/tests-beta/android/MASVS-PLATFORM/MASTG-TEST-0291.md).
- Set it once for the whole activity and never clear it. OWASP lists clearing the flag during transitions as a common mistake.
- Compose dialogs and popups [inherit the flag from the parent window](https://developer.android.com/jetpack/androidx/releases/compose-ui). Set `SecureFlagPolicy.SecureOn` on them anyway, since OWASP has a [test for this](https://mas.owasp.org/MASTG/tests/android/MASVS-PLATFORM/MASTG-TEST-0294/).
- [`setRecentsScreenshotEnabled(false)`](https://developer.android.com/reference/android/app/Activity#setRecentsScreenshotEnabled(boolean)) covers only the recents picture.
- `Modifier.sensitiveContent()` ([Compose 1.8](https://developer.android.com/reference/kotlin/androidx/compose/ui/sensitiveContent.modifier), Android 15+) hides a window during screen sharing. With `FLAG_SECURE` always on it adds nothing. Skip it.
- Screenshot detection ([API 34](https://developer.android.com/about/versions/14/features/screenshot-detection)) and screen-recording detection ([API 35](https://developer.android.com/about/versions/15/features#screen-recording-detection)) tell an app that a capture happened. CardPotli blocks captures, so neither is needed.
- For README pictures, use a separate debug build type with test cards and the flag off. There should be no switch in the release build.

### Clipboard

- Android asks apps to mark copied card data with [`EXTRA_IS_SENSITIVE`](https://developer.android.com/develop/ui/views/touch-and-input/copy-paste#SensitiveContent) so the preview hides it. Set the flag on every version.
- From Android 10, background apps [cannot read the clipboard](https://developer.android.com/privacy-and-security/risks/secure-clipboard-handling). From Android 12 the system usually shows a message when an app reads it.
- Android 13+ clears the clipboard by itself. The default in the [Android source](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/services/core/java/com/android/server/clipboard/ClipboardService.java) is 3,600,000 ms, which is one hour. That is too long for a card number.
- The app should call `clearPrimaryClip()` (API 28) about 60 seconds after copying. The same source shows that writing and clearing are allowed without focus.
- A timer inside the app is not enough. The user will switch to a shop's app straight away, and from Android 14 a cached app's [background work is stopped shortly after](https://developer.android.com/about/versions/14/behavior-changes-all). Schedule the clear with `JobScheduler`, which that page says is not affected and which adds no library. Bitwarden does the same thing [with WorkManager](https://github.com/bitwarden/android/blob/main/app/src/main/kotlin/com/x8bit/bitwarden/data/platform/manager/clipboard/BitwardenClipboardManagerImpl.kt).
- Also clear the clipboard when the user returns to CardPotli, if a copy is still pending.
- Limits: the system decides the exact moment, so the clear can be late, and strict battery settings may delay it further **[Unverified on ColorOS and One UI]**. The app cannot read the clipboard in the background, so it may clear something the user copied later. Say "Cleared after about a minute" in the app, not an exact time.
- Samsung: users report that its clipboard history [keeps copied passwords as plain text with no automatic delete](https://us.community.samsung.com/t5/Suggestions/Implement-Auto-Delete-Clipboard-History-to-Prevent-Sensitive/td-p/3200743). Whether One UI 9 changed this, or honours the sensitive flag, was not found **[Unverified]**. Test on the S24 Ultra. Show a one-time note there: "Samsung may keep copied text in clipboard history."
- Never offer to copy the CVV. It is three digits, so typing it is easy.

### Keyboard and PIN keypad

- A system keyboard is another app. It can learn, sync or leak what is typed. An in-app keypad avoids the problem for all digits.
- For name fields, ask the keyboard not to learn: [`IME_FLAG_NO_PERSONALIZED_LEARNING`](https://developer.android.com/reference/android/view/inputmethod/EditorInfo#IME_FLAG_NO_PERSONALIZED_LEARNING) (API 26). It is a request, and keyboards may ignore it.
- Compose has no direct option for this flag. Set it in [`InterceptPlatformTextInput`](https://developer.android.com/reference/kotlin/androidx/compose/ui/platform/InterceptPlatformTextInput.composable) (Compose 1.7), which hands over the `EditorInfo`. Also turn auto-correct off, as [MASTG-TEST-0258](https://github.com/OWASP/owasp-mastg/blob/master/tests-beta/android/MASVS-PLATFORM/MASTG-TEST-0258.md) expects.
- Keep the PIN keypad in a fixed layout. Shuffled digits slow down daily use and make TalkBack harder, and `FLAG_SECURE` already blocks recordings of the screen.
- No key highlight that stays on, a short vibration per press, and dots only, never the last digit typed.

### Accessibility services

- Malware often asks for accessibility access to read the screen and press buttons. From Android 14, a view marked [`accessibilityDataSensitive`](https://developer.android.com/privacy-and-security/risks/tapjacking) is hidden from services that are not declared as accessibility tools. From Android 16 it also blocks their injected touches.
- In Compose use `Modifier.semantics { isSensitiveData = true }`, [added in 1.9](https://developer.android.com/reference/kotlin/androidx/compose/ui/semantics/SemanticsPropertyReceiver#(androidx.compose.ui.semantics.SemanticsPropertyReceiver).isSensitiveData()).
- TalkBack is a declared tool, so blind users keep full access.
- Limit: a malicious app can falsely declare itself a tool. Google says Play rejects such apps and [Play Protect blocks them](https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html). How well this works for apps installed from elsewhere is unclear.
- Android 17's Advanced Protection mode goes further and [limits the accessibility API to verified accessibility tools](https://thehackernews.com/2026/10/android-17-advanced-protection-locks.html). Users who want more can turn that on, but see B4 first.
- Do not block the app when other accessibility services are running. That would lock out people who need them.

### Overlays and tapjacking

- Android 12+ already [blocks touches that pass through untrusted overlays](https://developer.android.com/privacy-and-security/risks/tapjacking), except system-alert windows below 0.8 opacity.
- Add the `HIDE_OVERLAY_WINDOWS` permission and call [`setHideOverlayWindows(true)`](https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean)). Other apps' overlays, such as chat bubbles, then disappear while CardPotli is open.
- Set `filterTouchesWhenObscured = true` on the Compose host view as well. Google's [Compose example](https://developer.android.com/blog/posts/enhancing-android-security-stop-malware-from-snooping-on-your-app-data) does this through `LocalView`. It also marks the view as sensitive for accessibility.

### Autofill, assistant, Gemini and on-screen AI

- Autofill: never set a credit-card `contentType` on any field. Otherwise an autofill service could offer to save the number to its own cloud. Set `importantForAutofill` to "no, exclude descendants" on the host view. Whether Compose respects this in every case is **[Unverified]**. Test with Google and Samsung autofill switched on.
- Assistant: `FLAG_SECURE` [excludes the window from the assistant](https://developer.android.com/training/articles/assistant). The assistant can still ask the app for extra content, so do not implement `onProvideAssistContent`.
- Content capture (on-device AI reading the screen): for apps targeting Android 17, `setContentCaptureEnabled(false)` [no longer works, and `FLAG_SECURE` is the documented replacement](https://developer.android.com/about/versions/17/behavior-changes-17). This is the strongest reason to keep the flag on everywhere.
- Circle to Search is reported to work only on screens [without `FLAG_SECURE`](https://www.pentestpartners.com/security-blog/android-ai-ux-is-great-until-it-leaks-your-data/). That is a security firm's blog, not a Google page.
- Android 17 lets assistants operate other apps. It is [off by default and needs permission per app](https://support.google.com/android/answer/18921033). No developer opt-out was found. The help page should tell users to leave CardPotli on "Don't allow".
- Samsung's and OPPO's own AI screen tools: no documentation found **[Unverified]**. Test each one on the two phones.

### System backup, device transfer and clone tools

- `allowBackup="false"` alone is not enough. On some makers' phones it [stops cloud backup but not device-to-device transfer](https://developer.android.com/identity/data/autobackup).
- A missing `<device-transfer>` section means that mode is [fully enabled](https://developer.android.com/identity/data/autobackup). So the rules must exclude everything explicitly, in both sections.
- Store the vault file in `noBackupFilesDir`. Files there are [always excluded, even if a rule includes them](https://developer.android.com/identity/data/autobackup).
- Phone makers have a loophole. The Android compatibility rules allow migration tools that [ignore the app's settings](https://android.googlesource.com/platform/compatibility/cdd/+/refs/heads/android-s-beta-5/9_security-model/9_16_app_data_migration.md), provided the user confirms with the screen lock and only the same app with the same signature receives the data.
- No source was found on whether Smart Switch or Clone Phone copies data for an app that opts out **[Unverified]**. OPPO says Clone Phone moves [apps including app data](https://oppo.com/en/newsroom/stories/transfer-old-data-to-new-device-with-clone-phone).
- So the design must stay safe if the file is copied. With a hardware-backed key that cannot leave the phone, a copied vault is unreadable. The app should detect this on first start and offer "Restore from backup file" instead of crashing.

Manifest: `android:allowBackup="false"` and `android:dataExtractionRules="@xml/data_extraction_rules"`. Google also advises [always adding the older rules file](https://developer.android.com/privacy-and-security/risks/backup-best-practices), so point `android:fullBackupContent` to an XML file with the same exclusions.

```xml
<data-extraction-rules>
  <cloud-backup>
    <exclude domain="root" path="."/>
    <exclude domain="file" path="."/>
    <exclude domain="database" path="."/>
    <exclude domain="sharedpref" path="."/>
    <exclude domain="external" path="."/>
  </cloud-backup>
  <device-transfer>
    <exclude domain="root" path="."/>
    <exclude domain="file" path="."/>
    <exclude domain="database" path="."/>
    <exclude domain="sharedpref" path="."/>
    <exclude domain="external" path="."/>
  </device-transfer>
</data-extraction-rules>
```

Add the `device_*` domains too if anything is ever kept in device-protected storage. Transfer to iPhone (Android 16 QPR2+) needs a [matching iOS app ID in the rules](https://developer.android.com/identity/data/autobackup), so leaving it out should be enough.

### Auto-lock

- Lock when the app goes to the background, using `ProcessLifecycleOwner` `ON_STOP`, and on `ACTION_SCREEN_OFF`.
- Default: lock immediately. Options: 30 seconds or 1 minute, for people switching between CardPotli and a payment page. "Never" is not offered.
- Lock after 2 minutes without touch while open. Hide a revealed number after 30 seconds.
- Measure time with `SystemClock.elapsedRealtime()`, so changing the clock does not matter.
- The file picker for backup and restore also sends the app to the background. Handle that one case on purpose: keep only the pending action, and ask for the PIN again if the picker stays open longer than a minute.
- Drop the decrypted data and key from memory when locking. Kotlin strings cannot be wiped, so keep PINs and card numbers in `CharArray` or `ByteArray` where practical.

### Process death and saved state

- `rememberSaveable` and `SavedStateHandle` keep a [serialised copy in memory outside the app](https://developer.android.com/topic/libraries/architecture/saving-states). Never put a number, CVV, PIN or key there.
- Navigation arguments are saved the same way. Pass only the card's random ID.
- After process death the app always starts at the lock screen. A half-filled "Add card" form is lost on purpose.

### Logs and crash reports

- Strip all `android.util.Log` calls from release builds with the [R8 rule in Google's guide](https://developer.android.com/privacy-and-security/risks/log-info-disclosure).
- No crash-reporting library. A crash screen may offer to copy a report with class names and line numbers, never values.
- Do not use a plain `data class` for card secrets, because its automatic `toString()` prints every field. Override it to return a masked value and test that.

### Exported components and tasks

- Export only the launcher activity. Check the final merged manifest in CI, since libraries add components. For example, `androidx.profileinstaller` adds an exported receiver protected by a system permission **[Unverified: from general knowledge]**.
- Set `android:taskAffinity=""` and leave `allowTaskReparenting` off. The main fix for task hijacking is [running on Android 11 or newer](https://developer.android.com/privacy-and-security/risks/strandhogg).
- Set [`android:intentMatchingFlags="enforceIntentFilter"`](https://developer.android.com/about/versions/16/behavior-changes-16) (Android 16+), which rejects badly formed intents.
- When sharing a backup file, add `FLAG_GRANT_READ_URI_PERMISSION` explicitly. Android 18 will [stop granting it automatically](https://developer.android.com/about/versions/17/behavior-changes-all).

### App cloning

Dual-app features, Samsung Secure Folder and Android's [Private space](https://developer.android.com/about/versions/15/behavior-changes-all) run a second copy of the app. For Private space, the copy is in a separate user profile, so it starts with an empty vault and its own key. The same is expected for Samsung and OPPO clones **[Unverified]**. No code is needed.

### Root detection

**Not worth it.** OWASP says the absence of these measures [is not in itself a vulnerability](https://github.com/OWASP/owasp-masvs/blob/master/Document/11-MASVS-RESILIENCE.md), warns about false positives on phones with unusual Android builds, and for apps that value open audit recommends open source and strong cryptography instead. Anyone could also remove the check from an open-source app and rebuild it. State in the README that a rooted phone weakens every protection in this file.

## B3. Android 16 and 17 changes that affect this app

| Change | Applies to | Action |
|---|---|---|
| Edge-to-edge [cannot be switched off](https://developer.android.com/about/versions/16/behavior-changes-16) | Target 36+ | Handle insets on every screen |
| Predictive back on by default, `onBackPressed` not called | Target 36+ | Use Navigation 3 and `PredictiveBackHandler` |
| Orientation and size locks [ignored on large screens](https://developer.android.com/about/versions/17/behavior-changes-17), no opt-out at target 37 | Tablets and foldables | Cap content width and test in landscape |
| `setContentCaptureEnabled(false)` stops working | Target 37 | Use `FLAG_SECURE` |
| Password characters typed on a physical keyboard hidden by default | Target 37 | None, since the PIN uses our keypad |
| `static final` fields cannot be changed by reflection | Target 37 | Check test tools |
| Keyboard not [restored after rotation](https://developer.android.com/about/versions/17/behavior-changes-all) | All apps on 17 | Request focus again if needed |
| Per-app memory limits | All apps on 17 | Low risk. No large bitmaps |
| Limit of 50,000 Keystore keys | Target 37 | Use a few keys, not one per card per save |
| New widget, SMS, local network and TLS rules | Various | Not relevant without network, SMS or widgets |

## B4. Installing from GitHub

This is outside the four parts, but it affects how friends install the app:

- Advanced Protection mode [blocks installing apps from unknown sources](https://developer.android.com/about/versions/17/features). Users who have it on cannot install the GitHub APK.
- Google's developer verification started on [30 September 2026 in Brazil, Indonesia, Singapore and Thailand](https://developer.android.com/developer-verification/guides), with a global rollout from 2027. Unverified apps need a [one-time setup with a one-day wait](https://android-developers.googleblog.com/2026/03/android-developer-verification.html). A free account type covers up to 50 devices, according to [Google's FAQ](https://developer.android.com/developer-verification/guides/faq). Corrected in review: the March 2026 post said 20. No date for India was found. Check this again before the first public release.

---

# Part C. UI

## C1. Useful references

Read these for ideas. The two views are small enough to build without a library.

| Project | Licence | Use |
|---|---|---|
| [android/compose-samples](https://github.com/android/compose-samples) | Apache-2.0 | Official patterns, including shared elements |
| [android/nowinandroid](https://github.com/android/nowinandroid) | Apache-2.0 | App structure and baseline profiles |
| [TeddKo/DraggableCardStack](https://github.com/TeddKo/DraggableCardStack) | Apache-2.0 | Card stack with springs and no recomposition per drag frame. Updated November 2026 |
| [ardakazanci/Card-Stack-with-Jetpack-Compose](https://github.com/ardakazanci/Card-Stack-with-Jetpack-Compose) | Apache-2.0 | Simple stack example |
| [Swapnil-J-Patil/CardFlipAnimation](https://github.com/Swapnil-J-Patil/CardFlipAnimation) | MIT | Credit-card stack and flip |
| [bbisgoren/wault](https://github.com/bbisgoren/wault) | MIT | Closest match: an Android card wallet with a stack. It uses network logos, which we will not copy |
| [Bitwarden](https://github.com/bitwarden/android), [Aegis](https://github.com/beemdevelopment/Aegis), [Catima](https://github.com/CatimaLoyalty/Android) | GPL-3.0 | Study behaviour only. Copying code would force CardPotli to use the GPL |
| [LazyCardStack](https://github.com/Hukumister/LazyCardStack), [compose-card-stack](https://github.com/msusman1/compose-card-stack) | None found | Do not copy code. No licence means no permission |

Official APIs:

- [`HorizontalPager`](https://developer.android.com/develop/ui/compose/layouts/pager) with `contentPadding` for the peeking neighbours.
- [Shared elements](https://developer.android.com/develop/ui/compose/animation/shared-elements), [stable since Compose 1.10](https://developer.android.com/jetpack/androidx/releases/compose-animation). They do not work into `Dialog` or `ModalBottomSheet`, so card details must be a full screen.
- [Navigation 3](https://developer.android.com/develop/ui/compose/animation/shared-elements/navigation) supports predictive back together with shared elements in every version.
- [`Modifier.graphicsLayer`](https://developer.android.com/develop/ui/compose/graphics/draw/modifiers) for moving, scaling and fading.

## C2. Screens

1. **Lock.** App name, PIN dots, keypad in the lower half. Fingerprint button if enabled.
2. **Cards.** Title, stack/carousel switch, cards. Bottom bar with Search, Add and Settings.
3. **Card detail.** Card at the top, details below, actions in the lower half.
4. **Add or edit card.** Live card preview, one field at a time, in-app keypad docked at the bottom.
5. **Search.** Field at the bottom above the keyboard, results as compact rows.
6. **Backup and restore.**
7. **Settings.** Lock time, theme, default view, change PIN, about.

First run: a short welcome that says cards stay on the phone and a forgotten PIN cannot be reset, then PIN setup, then an empty Cards screen.

## C3. The two views

**Card shape.** Real cards measure 85.60 by 53.98 mm, a ratio of 1.586. Side margin 20 dp. On a 360 dp wide phone the card is 320 × 202 dp, and on 412 dp it is 372 × 235 dp.

**What the card face shows.** Nickname (top left), network name as text (top right), last four digits (bottom left), expiry (bottom right). The full number, CVV and holder name appear only on the detail screen after "Show". For comparison, Visa's own rules for digital card art also [leave out the name, full number and expiry](https://corporate.visa.com/content/dam/VCOM/corporate/about-visa/documents/visa-digital-card-brand-standards-sept2025.pdf) for security.

**Stack view**

- Vertical `LazyColumn`. Every item is only as tall as its visible strip (64 dp), and the card draws beyond its item. The next item covers the rest. The last card is shown in full.
- Give each item a stable key, and a `zIndex` equal to its position.
- The 64 dp strip shows nickname, network and last four digits, so cards can be told apart without opening them. It is also larger than the 48 dp touch minimum.
- Tap: the card lifts and moves to the detail screen as a shared element, and the others fade slightly.
- Long press then drag: change the order. Also offer "Move up" and "Move down" as TalkBack actions.
- 30 cards take about 2,100 dp, or roughly two and a half screens of scrolling.

**Carousel view**

- `HorizontalPager` with 40 dp content padding and 12 dp page spacing. The card is 280 × 177 dp on a 360 dp phone and 332 × 209 dp on 412 dp.
- Neighbours scale to 0.92 and fade to 60%, calculated from the page offset inside `graphicsLayer`.
- Allow a fling to pass up to 5 cards ([`PagerSnapDistance.atMost(5)`](https://developer.android.com/develop/ui/compose/layouts/pager)).
- Position shown as text, "7 of 31". Thirty dots are unreadable.
- Quick actions for the centred card sit below it: Show, Copy, Edit.

**With 30 or more cards**

- Search by nickname, bank, network or last four digits. Never by full number.
- Order: pinned cards first, then the user's own order. Other sorts: name, expiry.
- Filter chips by network and by credit or debit, shown only when there are more than 8 cards.
- Remember the chosen view and sort.

## C4. Colour tokens

Contrast ratios below were calculated with the WCAG formula. Text needs at least 4.5, and icons and borders of controls need at least 3.

| Token | Light | Contrast | Dark | Contrast |
|---|---|---|---|---|
| background | `#FFFFFF` | | `#121212` | |
| surface | `#F7F7F5` | | `#1D1D1C` | |
| text | `#1F1F1F` | 16.5 | `#F2F2EF` | 16.7 |
| textMuted | `#6A6A6A` | 5.4 (5.0 on surface) | `#A8A8A3` | 7.9 (7.1 on surface) |
| accent | `#0B6E4F` | 6.3 | `#6FD6AE` | 10.6 |
| onAccent | `#FFFFFF` | 6.3 | `#06281C` | 9.0 |
| error | `#B3261E` | 6.5 | `#FFB4AB` | 11.0 |
| warning | `#8A5300` | 6.3 | `#F2BE6E` | 11.0 |
| controlOutline | `#8A8A86` | 3.5 | `#777772` | 4.2 |
| divider (decoration only) | `#E6E6E2` | 1.3 | `#2C2C2A` | |

Do not use Airbnb's coral, its typeface or its icons. "Airbnb-like" here means plenty of white space, few colours, large rounded shapes and short text. Leave Android's dynamic colour off so the app looks the same on every phone.

**Card colours.** White text passes on all of them. In dark mode add a 1 dp border of white at 12%, because the darkest colours nearly vanish on `#121212`.

| Name | Hex | White text | Name | Hex | White text |
|---|---|---|---|---|---|
| Ink | `#23262F` | 15.1 | Clay | `#8C3F27` | 7.4 |
| Navy | `#1F3A5F` | 11.5 | Wine | `#7A2440` | 9.8 |
| Teal | `#0F5B5E` | 7.8 | Plum | `#5B2E6B` | 10.3 |
| Forest | `#23573A` | 8.4 | Slate | `#4A5568` | 7.5 |
| Olive | `#5B5A1E` | 7.2 | Cocoa | `#5C4033` | 9.4 |

The user picks the colour. Do not pick a bank's exact brand colour automatically.

## C5. Type, spacing and shape

- Font: the phone's own font (`FontFamily.Default`). It adds nothing to the app size and follows the user's settings.
- Digits: turn on tabular figures (`fontFeatureSettings = "tnum"`) so numbers line up. If a phone's font ignores this, use `FontFamily.Monospace` for card numbers. Samsung's and OPPO's fonts need checking **[Unverified]**.

| Style | Size / line height | Weight |
|---|---|---|
| Screen title | 28 / 34 sp | 600 |
| Card number (detail) | 24 / 32 sp | 500, letter spacing 0.5 sp |
| Section title | 18 / 24 sp | 600 |
| Body | 16 / 24 sp | 400 |
| Card nickname | 16 / 20 sp | 600 |
| Label | 14 / 20 sp | 500 |
| Caption | 12 / 16 sp | 400 |

- Spacing steps: 4, 8, 12, 16, 20, 24, 32, 48 dp. Screen margin 20 dp.
- Corners: card 16 dp, buttons and fields 12 dp, sheets 24 dp.
- Shadow: one soft shadow on cards in light mode, none in dark mode.
- Touch targets: [at least 48 dp](https://developer.android.com/develop/ui/compose/accessibility/api-defaults). Keypad keys 72 dp.
- One-handed use: main actions stay in the bottom third. The title area holds nothing that must be tapped often.

## C6. Motion

| Move | Spec |
|---|---|
| Press | Scale to 0.98, 100 ms |
| Card opens or closes | Spring, damping 0.85, stiffness 380 |
| Neighbours fade | 200 ms |
| Show or hide number | Fade, 150 ms |
| Switch stack and carousel | Fade, 200 ms |
| Wrong PIN | Short shake of 8 dp and a vibration |

Reduced motion: when the user turns on "Remove animations", Compose animations should end at once through [`MotionDurationScale`](https://developer.android.com/reference/kotlin/androidx/compose/ui/MotionDurationScale). No official page was found confirming this for every Compose animation, so test it. The app must work with no animation at all.

## C7. Staying smooth at 120 Hz

1. Read scroll and drag values only inside lambda modifiers such as `graphicsLayer { }`. This follows Google's advice to [defer reads as long as possible](https://developer.android.com/develop/ui/compose/performance/bestpractices).
2. Give lists stable keys and content types.
3. Draw card backgrounds with `drawWithCache`. No blur and no photos.
4. Ship a [baseline profile](https://developer.android.com/topic/performance/baselineprofiles/overview) and turn on R8. Judge speed only in release builds.
5. Never decrypt during scrolling. The list needs only nickname, network, last four digits and expiry.
6. Android's adaptive refresh rate may run small animations at [60 Hz by default](https://developer.android.com/develop/ui/views/animations/adaptive-refresh-rate), while touches and movement are boosted. If the card opening looks slow, add `Modifier.preferredFrameRate(FrameRateCategory.High)` to that card only.
7. Goal: no frame over 8.3 ms while scrolling 30 cards, measured with Macrobenchmark on both phones.

## C8. Accessibility

- Each card is one TalkBack item: "Travel card, Visa, ending 4 2 4 2, expires August 2029. Button." Pinned state is added when true.
- Because of the overlap, set the [reading order](https://developer.android.com/develop/ui/compose/accessibility/traversal) explicitly: title, cards from top to bottom, bottom bar.
- The full number is spoken only after "Show" and only when focused, digit by digit. The CVV works the same way.
- PIN keys announce their digit when touched, but entry says only "3 of 6 entered". Suggest headphones in the TalkBack help text.
- Fonts can scale [up to 200%](https://developer.android.com/about/versions/14/features). Above 130%, the Cards screen switches to simple rows that grow in height, and the carousel is hidden.
- Never rely on colour alone. Expired cards say "Expired".

## C9. Empty and error states

| State | Text | Action |
|---|---|---|
| No cards | "No cards yet. They stay on this phone and never go online." | Add card |
| No search result | "No card matches 'hdfc'." | Clear search |
| Number fails the check | "This number doesn't look right. Check the digits." | Stay in field |
| Unknown network | "Network not recognised." | Choose network |
| Expired | "Expired in March 2026." | Edit card |
| Same number already saved | "You already saved this card as Travel." | Open it / Save anyway |
| Wrong PIN | "Wrong PIN. 4 tries left before a 30-second wait." | Try again |
| Vault cannot be opened | "This phone can't open the saved cards. Restore from a backup file." | Restore |
| Wrong restore password | "That password doesn't open this backup." | Try again |
| No backup for 30 days | "Last backup: 12 November." (quiet line in Settings) | Back up |

## C10. Bank and network names and logos

This is a careful reading, not legal advice.

- Visa states that only [approved partners, clients, agencies and merchants](https://corporate.visa.com/en/about-visa/brand.html) may use its brand assets. Mastercard's rules allow [merchants to show the logo](https://www.mastercard.com/content/brandcenter/us/en/faq.html) for acceptance. CardPotli is neither.
- Plain names are different. India's Trade Marks Act, [section 30](https://ipindia.gov.in/tm-act-1999), allows using a mark to identify the owner's goods or services if the use is honest and takes no unfair advantage. It also allows use that indicates the kind of goods or services.
- So:
  - Use names as plain text in the app's own font: "Visa", "Mastercard", "RuPay", "American Express".
  - Ship no logos, no look-alike shapes such as two overlapping circles, and no copies of bank card designs.
  - Bank names are typed by the user. The app ships no bank list with artwork.
  - Do not use any brand in the app name, icon or store text.
  - Put this in the README: "CardPotli is not affiliated with any bank or card network. Names belong to their owners."

---

# Part D. Card data rules

## D1. Luhn check

Starting from the right, double every second digit, subtract 9 from any result above 9, and add everything. The number is valid if the sum divides by 10.

- Use it to catch typing mistakes. It does not prove a card exists.
- If it fails, warn but allow saving after a second confirmation. A rare valid card must not be locked out by our check.

## D2. Finding the network

Check in this order. RuPay comes first because its ranges sit inside ranges published for other networks.

| Order | Network | Starts with | Lengths | Source |
|---|---|---|---|---|
| 1 | RuPay | 508227, 5085–5089, 603741, 606985–606989, 60699, 6070–6078, 60790–60797, 607980–607984, 608001–608009, 60801–60809, 6081–6084, 608500, 65215–65219, 6522–6529, 6530, 65310–65314, 817290, 817368, 817378, 353800, 82 | 16 | [Juspay Hyperswitch](https://github.com/juspay/hyperswitch/blob/main/crates/cards/src/validate.rs) (Apache-2.0) |
| 2 | Amex | 34, 37 | 15 | [Braintree credit-card-type](https://github.com/braintree/credit-card-type/blob/main/src/lib/card-types.ts) |
| 3 | JCB | 3528–3589 | 16–19 | [Discover range summary](https://www.discoverglobalnetwork.com/content/dam/discover/en_us/dgn/docs/IPP-VAR-Enabler-Compliance.pdf) |
| 4 | Diners | 300–305, 3095, 36, 38, 39 | 14–19 | Discover range summary |
| 5 | Visa | 4 | 13, 16, 19 | [Wikipedia](https://en.wikipedia.org/wiki/Payment_card_number) |
| 6 | Mastercard | 51–55, 2221–2720 | 16 | Wikipedia, Braintree |
| 7 | Discover | 6011, 644–658 | 16–19 | Discover range summary |
| 8 | Maestro | 5018, 5020, 5038, 5893, 6304, 6759, 6761–6763. Broader fallback: 50, 56–58, 63, 67 | 12–19 | Wikipedia, Braintree |
| 9 | Unknown | anything else | 12–19 | |

Notes:

- **RuPay has no official public list.** None was found on the NPCI site. Wikipedia lists the broader 60, 65, 81, 82, 508, plus 353 and 356 for RuPay cards shared with JCB. The Hyperswitch list is narrower and comes from a company that processes Indian payments. Treat it as good but unofficial.
- **RuPay and Discover overlap.** Discover's own summary claims 6440–6589, which includes RuPay's 6521–6531.
- **RuPay and JCB overlap** in the 353 and 356 ranges. Only 353800 is treated as RuPay here.
- **UnionPay** (62, and 8100–8171 in Discover's summary) was not requested. It shows as Unknown unless added.
- For these reasons the network is a **suggestion the user can change** in the form. The user's choice is saved and never overwritten.
- Detection runs on the phone from a small table. Show a result from the first digits that are unambiguous, and update it as the user types.
- Bank identifiers can be 6 or 8 digits long. The app does not try to name the bank from the number, since that needs a large list that goes out of date.

## D3. Grouping

Group by length, which covers all networks above:

| Length | Groups | Example use |
|---|---|---|
| 14 | 4-6-4 | Diners |
| 15 | 4-6-5 | Amex |
| Others | Groups of 4 from the left | Visa, Mastercard, RuPay, 19-digit cards |

The 4-6 split for Amex and Diners is from Braintree's table. Store digits only and add spaces at display time. Accept pasted numbers with spaces or dashes. Copy digits without spaces, since some shop forms reject them.

## D4. Expiry and CVV

- Input is MM/YY. Typing 2 to 9 as the first digit gives "0X". The slash appears by itself.
- Store month and four-digit year (20YY).
- A card is valid through the last day of its month. It is expired when the current month is after the expiry month. Compare with `YearMonth` and an injected clock so tests can set the date.
- Expired cards can be saved, with a warning. Years more than 20 ahead ask for confirmation.
- Show "Expires soon" from 60 days before.
- CVV is optional and off by default for each card. It has 4 digits for Amex and 3 for the others.

## D5. Test numbers

All numbers below are published by payment companies for testing. Each was checked here with a small script. All pass Luhn, and the rules in D2 give the expected network, with two exceptions: the Maestro numbers match only the broader fallback, and the UnionPay number shows as Unknown.

| Network | Number | Published by |
|---|---|---|
| Visa | 4242 4242 4242 4242 | [Stripe](https://docs.stripe.com/testing) |
| Visa | 4012 8888 8888 1881 | [Razorpay](https://razorpay.com/docs/payments/payments/test-card-details/) |
| Mastercard | 5555 5555 5555 4444 | Stripe |
| Mastercard (2-series) | 2223 0031 2200 3222 | Stripe |
| Amex | 3782 822463 10005 | Stripe |
| Amex | 3714 496353 98431 | Stripe |
| RuPay | 6527 6589 0000 1005 | Razorpay |
| Diners (14 digits) | 3622 720627 1667 | Stripe |
| Diners (16 digits) | 3056 9300 0902 0004 | Stripe |
| Discover | 6011 1111 1111 1117 | Stripe |
| Discover | 6445 6445 6445 6445 | [Adyen](https://docs.adyen.com/development-resources/test-cards-and-credentials/test-card-numbers) |
| JCB | 3566 0020 2036 0505 | Stripe |
| Maestro | 6771 7980 2100 0008 | Adyen |
| Maestro | 5000 5500 0000 0029 | Adyen |
| UnionPay (19 digits) | 6205 5000 0000 0000 004 | Stripe |

Use any future expiry and any CVV. Only one published RuPay test number was found, so test other RuPay ranges by adding a Luhn digit to a prefix followed by zeros.

## D6. Keeping real numbers out of the repository

1. Keep all test numbers in one file, `TestCards.kt`. Tests refer to names, never digits.
2. Add a CI step and a local pre-commit hook that scan the repository for 13 to 19 digit runs, allowing spaces and dashes. Fail if one passes Luhn and is not on the list above.
3. No screenshots of real use. Pictures come from the demo build with test cards.
4. The issue template warns people never to paste a card number, a backup file or a screenshot with card details.
5. Test early versions on the phone with test numbers first.

---

# What could not be verified

1. RuPay cards read by phone, and whether Indian banks block contactless on the chip or on the server.
2. Whether GPO alone raises the transaction counter on each network.
3. How often plastic cards return a number different from the printed one.
4. NFC reader mode quirks on ColorOS 17 and One UI 9.
5. Whether Smart Switch and Clone Phone respect an app's backup rules.
6. Whether Samsung's clipboard history on One UI 9 respects the sensitive flag.
7. Whether Samsung's and OPPO's AI screen tools, and Gemini's app automation, are fully blocked by `FLAG_SECURE`. Google documents this for the assistant and content capture only.
8. Whether hiding the host view from autofill works for every Compose field.
9. The official RuPay number ranges.
10. Final app size with or without the NFC library. Nothing was built.
11. Tabular digits in Samsung's and OPPO's system fonts.

# Manual test list for the two target phones

- [ ] Screenshot, screen recording, casting and recents all show a blank window.
- [ ] Assistant, Circle to Search, Samsung AI Select and OPPO's AI screen tools see nothing.
- [ ] Autofill never offers to save or fill a card.
- [ ] Copy a number, switch to another app, wait two minutes, paste: nothing. Check Samsung's clipboard history.
- [ ] Move to another phone with Smart Switch or Clone Phone: no readable data, and Restore is offered.
- [ ] TalkBack through every screen. 200% font. "Remove animations" on.
- [ ] Turn the screen off, switch apps, force stop: the lock screen appears every time.
- [ ] Scroll 40 test cards in both views in a release build.
