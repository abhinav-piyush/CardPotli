# Decision log

Newest entries go at the bottom. Entries are not rewritten; a later entry can replace an earlier one and says so.

Status values: **Decided**, **Open** (research or an answer is still needed), **Replaced**.

## D001: Name is Cardrobe

- **Status:** Decided, 2026-12-30
- **Why:** The working name, CardNest, is used by at least four App Store apps. A search of the Indian Play Store and App Store found no app called Cardrobe.
- **Limit:** This was a store search, not a trademark search.

## D002: Open source on GitHub, no Play Store release

- **Status:** Decided, 2026-12-30
- **Why:** The app is for personal use and for sharing with friends. Play Store publishing adds a closed test (12 testers for 14 days on new personal accounts) and policy forms without helping that goal.
- **Consequence:** Users install a signed APK from GitHub Releases. Losing the signing key would stop existing users from updating, so the key needs its own backup.

## D003: Fully offline, no accounts

- **Status:** Decided, 2026-12-30
- **What:** No login, server, analytics or `INTERNET` permission.
- **Why:** Without that permission Android does not let the app open network connections, so the claim can be checked by anyone. It also avoids running costs, and avoids a service holding other people's CVVs, which PCI DSS does not allow.

## D004: Backup is one encrypted file the user keeps wherever they like

- **Status:** Decided, 2026-12-30. File format and key design: see the encryption decision.
- **What:** The app creates an encrypted file and Android's file picker saves it to local storage, Google Drive, OneDrive or any other provider. After a reinstall, the user picks that file and enters its secret to restore.
- **Why:** It works with every storage provider without sign-in or an API.
- **Security position:** Assume the file will leak and the attacker has the source code. Safety must come only from the secret needed to open it, never from the file being hard to understand.
- **Consequence:** If both the phone and the backup secret are lost, the data cannot be recovered by anyone.

## D005: App PIN first, optional second lock for card details

- **Status:** Decided, 2026-12-30
- **What:** An app PIN, separate from the phone lock, opens the app. A setting adds a second password before full card details are shown. Fingerprint unlock comes later.
- **Constraint:** The second lock must use its own encryption key.

## D006: What is stored

- **Status:** Decided, 2026-12-30
- **What:** Card number, expiry, cardholder name, a label, and an optional CVV. Never ATM or card PINs.
- **Why:** CVV is optional per card because number, expiry and CVV together are enough for some online payments. RBI's 2026 customer liability rules list writing down and storing the PIN with a card as negligence.

## D007: Two ways to browse

- **Status:** Decided, 2026-12-30
- **What:** A vertical wallet stack and a carousel showing one card with the edge of the next. Search and pinned cards support large collections.

## D008: Four pinned agent skills, no third-party plugins

- **Status:** Decided, 2026-12-30. Evidence: `research/02-agent-skills.md`.
- **What:** Copied unmodified into `.claude/skills/`:
  - `testing-setup`, `edge-to-edge` and `r8-analyzer` from [android/skills](https://github.com/android/skills) v1.0.29, commit `c3391a1fd07434c7d4e4b34838cbca26e5f569d0`, Apache-2.0
  - `frontend-design` from [anthropics/claude-plugins-official](https://github.com/anthropics/claude-plugins-official), commit `c9308d8f85c0dd11919e9c9620743e5246980241`, Apache-2.0
- **Why copies:** They are reviewable, do not update themselves and contain no hooks or background services.
- **Ponytail is not used:** It runs third-party code on every prompt, and its "one small test" advice is too little for encryption and backup. A short lean-code rule in `CLAUDE.md` covers the useful part.
- **Limit:** No skill decides the encryption design. Some community skills still recommend `EncryptedSharedPreferences`, which Google has deprecated.

## D009: Native Kotlin and Jetpack Compose, Android 11 or later

- **Status:** Decided, 2026-12-30. The version set is provisional until the first release build passes. Evidence: `research/03-toolchain-and-testing.md`.
- **What:** JDK 21, Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, `minSdk` 30, `compileSdk` 37.2, `targetSdk` 37. No navigation library at first.
- **Why native:** Smallest APK, direct access to Android's hardware-backed keys, and the least third-party code near card data.
- **Why Android 11:** It is the first version with the current API for tying a hardware key to a strong biometric or the phone lock. About 93.5% of devices qualify.
- **Structure:** Card validation, the backup format and the crypto logic live in a plain Kotlin module without Android imports, so they can be tested quickly.
- **If the build fails:** Try AGP 9.4.1 first, then Kotlin 2.4.21. Keep Gradle 9.9.4, because older 9.x versions have known critical flaws.
- **Location:** Tools live in `D:\Android`. Android Studio is not required.

## D010: Test and check set

- **Status:** Decided, 2026-12-30. Roborazzi is provisional until it is shown to work with AGP 9.5.
- **Every change:** JUnit, Kotest property tests, Robolectric with Roborazzi screenshots, Android Lint with Google's security checks, ktlint.
- **Before merging:** On-device tests on API 30 and API 37 emulators.
- **Before a release:** Maestro flows, an APK size limit, a check that the final APK has no `INTERNET` permission, and a run on a real phone.
- **Supply chain:** Gradle dependency verification, Dependabot and gitleaks.
- **Left out:** Hilt, JaCoCo, Dropshots and detekt.

## D011: Apache-2.0 licence, signing key kept off GitHub

- **Status:** Decided, 2026-12-30
- **Licence:** Apache-2.0. It is widely understood, includes a patent grant and matches AndroidX and Kotlin. It does allow closed-source copies.
- **Releases:** GitHub Actions builds an unsigned APK. The owner signs it on their own PC. The release lists the APK's SHA-256 and the certificate fingerprint.
- **Why:** Anyone who stole the signing key could publish an update that Android accepts over the real app.

## D012: Google's Android CLI is not used for now

- **Status:** Decided, 2026-12-30
- **Why:** `adb`, `avdmanager` and the emulator already cover installs, screenshots and specific Android versions. The CLI collects usage data by default. Revisit if Google removes the older tools.

## D013: Minimum Android version is 12 (API 31)

- **Status:** Decided, 2026-12-30. Replaces the `minSdk` 30 part of D009.
- **Why:** Android 12 lets the app hide other apps' overlays, blocks touches that pass through untrusted overlays, and supports rules that exclude data from phone-to-phone transfer.
- **Cost:** About 87% of devices qualify instead of 93.5%.

## D014: NFC reading comes in version 1.1

- **Status:** Decided, 2026-12-30. Evidence: `research/04-nfc-hardening-ui.md`, part A.
- **Why not version 1:** A tap only saves typing the number and expiry, once per card. It never gives the CVV. Testing needs real cards on real phones and should not delay encryption and backup.
- **How:** A small read-only reader of our own, using three commands only. The existing library is about 2.5 MB before shrinking, relies on reflection and reads far more than needed. It stays the fallback if our reader proves unreliable.
- **Version 1 preparation:** The Add card form can open with a number and expiry already filled in.

## D015: Hardening required in version 1

- **Status:** Decided, 2026-12-30. Details and limits: `research/04-nfc-hardening-ui.md`, part B.
- `FLAG_SECURE` on the whole app in release builds, with no setting to turn it off.
- An in-app keypad for PIN, card number, expiry and CVV.
- Card details, forms and the keypad marked as sensitive, overlays hidden and obscured touches rejected.
- Copied numbers carry the sensitive flag and are cleared after about a minute. The CVV cannot be copied.
- System backup and device transfer are off, and the vault file is in `noBackupFilesDir`.
- The app locks in the background, on screen off and when idle.
- No secrets in saved state, navigation arguments, logs or `toString()`.
- Only the launcher activity is exported.
- No root detection. The README states that a rooted phone weakens these protections.

## D016: Visual design

- **Status:** Decided as the starting point, 2026-12-30. Tokens and screens: `research/04-nfc-hardening-ui.md`, part C.
- White or near-black background, one green accent, ten card colours and the phone's own font.
- Card faces show nickname, network, last four digits and expiry only.
- Bank and network names appear as plain text. No logos, look-alike shapes or copies of bank card designs.

## D017: Card number rules

- **Status:** Decided, 2026-12-30. Ranges and sources: `research/04-nfc-hardening-ui.md`, part D.
- RuPay is checked first because its ranges overlap with Discover and JCB. No official public RuPay list was found, so the detected network is a suggestion the user can change.
- A failed check digit gives a warning and does not block saving.
- Only published test numbers may appear in the repo.

## D018: Encryption design

- **Status:** Decided, 2026-12-30, with two measurements outstanding (below). Full design, byte layout and threat model: `research/01-encryption.md`.
- **Cipher:** AES-256-GCM from the Android platform. Every file write uses a fresh key derived with HKDF-SHA256, the whole header is authenticated, and a 32-byte key commitment is checked before decryption.
- **Password hashing:** Argon2id with 64 MiB, 3 passes and 4 lanes.
- **PIN unlock:** Argon2id(PIN), then HMAC with a hardware key that cannot leave the phone, then HKDF. The hardware key is used inside every guess. If it only wrapped the result, one call on a rooted phone would remove it and a 6-digit PIN would fall in minutes.
- **Two data keys:** A basic key covers nickname, bank, network, colour and last four digits. A sensitive key covers full number, expiry, CVV, name, notes and the recovery code. With the second password on, nothing the PIN can reach opens the sensitive part.
- **Backup secret:** A 130-bit recovery code generated by the app. Users cannot choose their own, because passwords people invent can be guessed offline.
- **Recovery slot:** The recovery code also opens the vault on the phone, because hardware keys are sometimes lost after system updates.
- **Storage:** One encrypted file, no database.
- **Library:** Bouncy Castle 1.87 for Argon2id only.
- **Still to measure on real phones:** If Argon2id unlock takes more than 1 second in a release build, switch to argon2kt. The file format stays the same. Also measure the size Bouncy Castle adds.
- **Before real cards:** The parts are standard but this combination is ours, so it needs an independent review.

## D019: Lock rules

- **Status:** Decided, 2026-12-30
- App PIN: at least 6 digits. Obvious PINs are refused.
- Second password: at least 6 characters with letters and digits. Turning it on creates a new sensitive key.
- Wrong attempts: four free tries, then growing delays. These do not stop someone with root access. Wiping after 10 failures is optional and off by default.
- Last four digits stay visible after PIN unlock so that cards can be told apart. With the bank known, they can leave about 1,000 possible card numbers, so the second password protects expiry and CVV fully but the number only partly. The app must say so.
- With the second password on, card faces do not show the expiry. This narrows D016.

## D020: The name Cardrobe is withdrawn

- **Status:** Decided, 2026-12-30. Replaces D001.
- **Why:** D001 checked only the Indian stores. A wider search found [cardrobe.app](https://cardrobe.app), an outfit-sharing app that is on the US App Store and offers an Android version from its own website. Same name, same kind of product (a phone app) and the same way of sharing it.
- **Next name:** See D022. Nothing was published under the old name.
- **Rule from now on:** Check Google Play and the App Store in India, the US and the UK, plus GitHub, domains, a general web search and Indian trademark listings before adopting a name.

## D021: Android CLI is used, with usage reporting off

- **Status:** Decided, 2026-12-30. Replaces D012.
- **Why:** `sdkmanager` in command-line tools 24.0 now passes its work to the Android CLI, so it cannot be avoided when installing SDK packages.
- **What:** `--no-metrics` is set in `%USERPROFILE%\.androidrc` and passed on each call. One install ran before this was set, so Google may have received the command names and flags from it.
- **Package names:** Use slashes, such as `platforms/android-37.2`.

## D022: Name is CardPotli, application ID is fixed

- **Status:** Decided, 2026-12-30
- **Name:** CardPotli. A potli is a small cloth pouch for keeping valuables. No app, brand, GitHub project or Indian trademark listing with this name was found in the checks listed in D020.
- **Limit:** The official trademark registries were not searched. Search IP India, classes 9 and 42, before the first public release.
- **Application ID:** `io.github.abhinav_piyush.cardpotli`. Android package names cannot contain a hyphen, so the username's hyphen becomes an underscore. This can never change after the first release, because Android would treat it as a different app.
- **Backup files:** The extension is `.cardpotli`. The 8-byte marker at the start of the file is `CRDPOTLI`, because the full name has nine letters.

## D023: Virtual phones for testing

- **Status:** Decided, 2026-12-30. Updates the emulator list in `research/03-toolchain-and-testing.md` for the new minimum version (D013).
- `api37` (Android 17, 1256 x 2760), `api35` (Android 15, 1440 x 3120) and `api31` (Android 12, 1080 x 2340). All three boot.
- Run one at a time on this PC. None has StrongBox, so hardware key behaviour still needs real phones.

## D024: Backup format version 1 is written and tested

- **Status:** Decided, 2026-12-30. Implements section 8 of `research/01-encryption.md`.
- **What:** `core` can create a recovery code, and write and open the encrypted file. `tools/open_backup.py` opens the same file without the app. It was written from the format description and uses a different cryptography library (Python `cryptography`, only needed to run the script).
- **How it is checked:** Published Argon2id and HKDF values, a sample file built by the Python program that the Kotlin code must reproduce byte for byte, every single-bit change, every shorter length, and settings outside the limits. Nine faults were planted in copies of the code. The tests caught eight; a missing test was added for the ninth, which is now caught too.
- **New dependency:** Bouncy Castle `bcprov-jdk18on` 1.87, for Argon2id. Its licence is permissive (MIT style) and the download matches Maven Central's SHA-256. The full library is 7.3 MB, so the release build must remove the unused parts. The size that remains is still to be measured.
- **Frozen from the first release:** After that, a changed layout needs a new version number, and version 1 must stay readable.
- **Not covered yet:** The card data inside the file, saving through Android's file picker, and behaviour on real phones.

## D025: On-device vault as built

- **Status:** Decided, 2026-12-31. Implements section 5 of `research/01-encryption.md`, with the changes below. The layout is described in `Vault.kt` and can still change until the first release.
- **One hardware key per PIN or password.** Its name comes from the slot's salt. A new PIN gets a new hardware key and the old one is deleted, so an old copy of the file no longer opens with the old PIN.
- **Changing any secret replaces every key** and encrypts every card again. There is one code path for a new PIN, for turning the second password on or off, and for recovery.
- **Each card's secrets are encrypted separately.** The list is locked to all other bytes in the file. This replaces the separate header check in the report and also stops an old record from being put back.
- **Every save is read back** before it replaces the old file, and again from disk afterwards. Locking waits for a save in progress, because wiping the keys halfway would destroy the cards.
- **A save survives a power cut.** The new file is written next to the old one, forced to storage, renamed over it, and then the folder is forced to storage too. Android's `AtomicFile` leaves out the last step, so it was replaced. A test card once went missing after the emulator was stopped. That could not be repeated: with the emulator killed right after a save, the old code kept the card 3 of 3 times and the new code 3 of 3 times.
- **Left out:** the stored hardware security level, because Android can report it at any time, and the "previous copy" of the vault, because the backup file covers that case.
- **Prepared but not used:** slower guessing on phones with StrongBox (the `L` setting). It needs measurements on real phones.
- **How it is checked:** 33 tests for the vault, lock rules and saved content, ten planted faults, and 10 tests against the real key storage on Android 17 and Android 12.

## D026: App module

- **Status:** Decided, 2026-12-31. The versions in D009 work together, so they are no longer provisional.
- **Material 3** supplies buttons, text fields and dialogs, so their accessibility support does not have to be rebuilt.
- **JSON** uses Android's built-in `org.json`, which adds nothing to the app. `android-json` 0.0.20131108 (Apache-2.0) is the same code for tests on the PC and is not shipped.
- **Size:** the release APK is 2.4 MB, within the 4 MB budget. Bouncy Castle shrinks to a handful of classes.
- **Library components removed:** `androidx.profileinstaller` adds a receiver that is reachable from outside the app, and `androidx.emoji2` starts a font lookup we do not need. Only the launcher activity is exported.
- **No highlight on PIN keys**, because it stays visible long enough for others to read.
- **Clipboard:** Android ran a 60-second job after 90 seconds, so the app asks for 45 seconds. That gave 62 seconds on the emulator. If the phone cancels the job, the app clears an overdue copy when it is next opened.
- **Test libraries:** AndroidX Test runner 1.7.0 and JUnit 1.3.0 (Apache-2.0).
- **Formatting:** ktlint 2.0.0 (MIT). Its Maven group changed to `io.github.ktlint.core` when Pinterest handed the project over.
- **Open source notices:** the licences of the included libraries must be shown in the app before the first release.

## D027: Four app themes, light and dark

- **Status:** Decided, 2026-12-31. Replaces the single green accent in D016.
- **What:** The user picks one of four themes (Aurora Mint, Deep Indigo, Sunset Coral, Teal Ocean) and light, dark or same as the phone. The default is Aurora Mint, same as the phone. The colours come from the owner's prototype.
- **Adjusted for reading:** The prototype's grey text (3.3 to 4.0:1), its coral and teal accents (2.7 to 3.6:1) and white text on the light end of its card gradients (2.1 to 3.2:1) were below the 4.5:1 minimum. Each colour kept its hue and was darkened until it passed. A test checks the card colours.
- **Saved outside the vault**, because the lock screen needs the theme before the PIN. It says nothing about the cards.
- **Not chosen:** Android's wallpaper colours, because the result cannot be checked for contrast with the card colours, and free colour choice for the same reason.

## D028: The front of a card shows only its name, the back shows the details

- **Status:** Decided, 2026-12-31. Replaces the card face and the separate details page of D016.
- **What:** The front shows the bank and nickname. Tapping turns the card over. The back shows the number with only its last four digits, and "Show" reveals the rest for 30 seconds. An expired card, or one that expires soon, says so on the front.
- **Why:** It is the owner's design. It also means that someone glancing at the open app sees no numbers.
- **Cost:** Two cards from the same bank can only be told apart by nickname and colour until one is turned over.

## D029: Stack with one card in front

- **Status:** Decided, 2026-12-31. Replaces the long overlapping list in version 0.1.0.
- **What:** One card in front with the next two behind it. Swipe up or down in the stack, or left and right in the carousel.
- **Cost:** Reaching the twentieth card by swiping takes longer than in a list. Search, categories and "Keep on top" cover that.

## D030: Bottom bar and categories

- **Status:** Decided, 2026-12-31
- **Bar:** Wallet, Categories, Add, Search, Settings. On a low screen it moves to the left. The prototype's second button for Settings became a lock button, because Settings is already in the bar.
- **Categories:** Personal, Travel, Shopping, Work, Other, and any name the user types. They are saved as text, so an older version of the app never loses a newer name.
- **Card colours:** The five gradients of the prototype and five more, because 30 cards need more than five colours. Forest, Olive and Clay are gone; cards that used them turn Ink. No version with those colours was released.

## D031: Every PIN is accepted

- **Status:** Decided by the owner, 2026-12-31. Replaces "Obvious PINs are refused" in D019. The minimum stays at 6 digits.
- **Why:** Being refused is annoying, and the choice belongs to the user.
- **Cost:** Someone who holds the phone can try four PINs without waiting, and would try 123456 or a birthday first. The growing waits stop them from trying many, not from guessing an obvious one.

## D032: How the second password behaves

- **Status:** Decided, 2026-12-31. Builds on D019 and D025.
- It is asked the first time a card's details are shown, copied, added or edited, and then not again until the app locks. The app locks when it is left or after two minutes without use.
- Wrong tries have their own counter with the same waits as the PIN. Without it, someone with the open app could try as many passwords as they like.
- Changing the PIN, changing or removing the second password, and showing the recovery code each ask for the PIN again, and for the second password if there is one. An unlocked phone in someone else's hands is therefore not enough to lock the owner out.
- The app says what it does not hide: the bank, nickname and last four digits stay visible after the PIN.

## D033: How backup and restore behave

- **Status:** Decided, 2026-12-31. Builds on D004 and D024.
- **The app stays strict about locking.** Android's file picker is another app, so opening it locks CardPotli. The backup is therefore encrypted before the picker opens, and only the encrypted bytes wait in memory. The alternative, not locking while the picker is open, would leave the keys in memory in an app that looks closed.
- **Every backup is read back** from where it was saved and compared before the app reports success.
- **Restoring adds cards.** Cards that are already on the phone, recognised by number, are skipped and never overwritten. The app shows how many were added and skipped.
- **On a new phone**, the first screen offers to restore. The backup's recovery code becomes the code of the new vault, so the paper copy stays valid.

## D034: Trying a version on the laptop

- **Status:** Decided, 2026-12-31. How to use it: `docs/TESTING.md`.
- **What:** `CardPotli on laptop.cmd` opens a virtual phone of its own, builds the app, installs it over the old version and opens it. `CardPotli on phone.cmd` does the same for a real phone. Neither ever uninstalls anything, because that would delete the cards.
- **Why the Android emulator:** it is Google's own and was already installed for the tests. No other emulator was compared.
- **Speed on the development PC:** about 40 seconds the first time, 4 to 8 seconds later.
- **Sample cards:** debug builds can fill an empty app with 12 test cards and the PIN 123456. The code is in `app/src/debug` and is not part of a release build, which was checked. It is an extra exported component in debug builds only (an exception to D015) that other apps cannot call.
- **Connected keyboards** can press the app's own keypads, so that a PIN can be typed on the laptop. The digits go straight from Android to the app, not through a keyboard app.

## D035: What the audit changed

- **Status:** Decided, 2026-12-31. Five reviewers looked at the project: a security engineer, an Android architect, a designer and an everyday user, and one who graded their 30 recommendations. Those with 8 or more out of 10 were made. All of them, with their scores, are on the tab "Changes after the audit" in `decisions.html`.
- **The tests have an app of their own** (`deviceTest`, ID ending in `.test`). Before, the test command in the README deleted the debug app with its cards from every connected phone.
- **Only one copy of the app can be open** (`singleTask`). Two copies side by side overwrote each other's cards.
- **Typing counts as use.** Android does not tell an app about taps on the phone's keyboard, so a slowly typed card was locked away after two minutes. The two minutes themselves stay (D032).
- **Only English texts are included.** The libraries bring more than 80 languages. The release APK is now 2.6 MB.

## D036: Coming back to the same card

- **Status:** Decided, 2026-12-31. Adds to D028 and D032.
- **What happens:** After a lock of less than five minutes, unlocking leads back to the card that was in front, with its back up if it was turned. Full details stay hidden until Show.
- **Why:** Paying online on the same phone means copying the number, leaving the app and coming back for the expiry date.
- **What it does not do:** The card's random ID is kept in memory only. The lock button, five minutes or the end of the app forget it. No lock changes.

## D037: The app says how things stand with the backup

- **Status:** Decided, 2026-12-31. Adds to D004 and D033. D049 removed the dot that version 0.2 showed on Settings.
- The wallet shows "No backup yet" from the third card on, or "Changed since your last backup". It is one quiet line that opens the backup page. There is no dialog or notification.
- A backup saved on the phone itself says that it would be lost with the phone. The app recognises Android's own Downloads, media and internal storage. For any other place it says nothing, because it cannot be sure.
- The question before deleting a card says whether the last backup has that card.

## D038: Releases are built on the owner's PC for now

- **Status:** Decided, 2026-12-31. Replaces the part of D011 about GitHub Actions until those exist.
- `tools/release.ps1` tests, builds, signs and then checks the finished file. `RELEASING.md` describes the key and every step. The key stays outside the project, and only Android's `apksigner` sees its password.
- Debug builds are now named "CardPotli test" and say on the lock screen that they are for test cards only.

## D039: Stable versions are kept side by side

- **Status:** Decided by the owner, 2026-12-31. Adds to D034.
- **What:** `versions/` has one folder for each stable version with the app and its source code. The same source is in Git under a tag such as `stable-0.1`. The APK files and archives stay on the PC, because they would make the repository large for good.
- **Test apps have an ID for each version,** for example `….debug.v0_2`, and are named "CardPotli 0.2 test". A new version therefore never touches the cards of an older one, and both can be open next to each other. The released app keeps one ID, so that updates keep the cards.
- **Corrections** such as 0.3.1 get a folder and a tag of their own as well, but they share the app and the cards of 0.3. A correction never changes how cards are saved.
- **Cost:** Cards do not move along by themselves. A backup and a restore bring them over.

## D040: A card can have its own PIN or password

- **Status:** Decided by the owner, 2026-12-31. The encryption is described in section 5.8 of `research/01-encryption.md`.
- **What:** Off unless it is turned on for a card. That card asks every time it is opened, also while the app is open. Its bank, nickname, network and last four digits stay visible.
- **A real lock:** The details are encrypted with a key made from that PIN or password alone. The app PIN, the second password and the recovery code do not open them.
- **No way back:** Someone who forgets it has to delete the card and type it in again. A way back through the recovery code would also have been a way in for whoever finds the code. The app says this before the lock is set.
- **A password is better than a PIN here.** Someone with the backup file and the recovery code can try all 6-digit PINs in minutes. The app therefore recommends a password for a valuable card.
- **Wrong tries** are counted for each card, with the same waits as the app PIN.
- **Not chosen:** Asking for the app PIN again. It would not help against someone who has seen that PIN.

## D041: The wallet shows every card at once

- **Status:** Decided, 2026-12-31. Replaces D029.
- **What:** The first card in full, and of every other card the top with bank and nickname, below each other. A tap takes a card out. The carousel stays as the second view.
- **Why:** With 25 cards, one card in front meant up to 24 swipes. Now about ten cards can be named and tapped without scrolling. D029 already counted this as its cost.

## D042: Own categories have a place of their own

- **Status:** Decided by the owner, 2026-12-31. Adds to D030.
- "New category" is the last tile on the page. It asks for a name and which cards go in. A category can be renamed and deleted; its cards then go to Other.
- An empty category is kept. Names are saved in the encrypted vault and in backups. There can be 50 of them.

## D043: The look of version 0.2

- **Status:** Decided, 2026-12-31. Replaces the look described in D016 and the card gradients in D027 and D030. Rules and sources are in `DESIGN.md`.
- **How it came about:** Four design reviewers criticised version 0.1, each from another side: a critic of generated design, one who knows Duolingo, one who knows Airbnb, and one for patterns in finance apps. Their proposals were drawn, compared and joined into one.
- **What:** The bottom of the app is a cloth pouch. It carries the tabs, the search field, the keys and the main buttons, and is tied shut when the app is locked.
- **Cards:** Ten drawings on flat colours. Saved cards keep their colour name, so old cards and backups look new without a change to the data.
- **No animation library, no icon library.** Everything is drawn with Compose, which the app already had.

## D044: Anek Latin as the typeface

- **Status:** Decided, 2026-12-31. Replaces Android's own font.
- **Why:** The phones used for testing have different system fonts, so the app looked different on each. Anek comes from an Indian type foundry, Ek Type, and one file covers narrow to wide letters, which the card designs use.
- **Licence:** SIL Open Font License 1.1. The notice is in the app under "Open source licences".
- **Size:** The file was cut down to Latin letters, digits and signs. Version 0.2 as a whole is 2.9 MB, 0.3 MB more than 0.1. A bank name in another script falls back to the phone's font.

## D045: A fifth agent skill: unslop-ui

- **Status:** Decided, 2026-12-31. Adds to D008.
- `unslop-ui` from [una/unslop-ui](https://github.com/una/unslop-ui), commit `c8b18b584a1af490132067fb710a87f09b183c40`, MIT. Read in full before it was copied. It is one text file without scripts, hooks or downloads.
- `DESIGN.md` wins where the two disagree.

## D046: The look of version 0.3

- **Status:** Decided by the owner, 2027-01-01. Keeps the potli of D043 and replaces its plain surfaces and flat cards. Rules and sources are in `DESIGN.md`.
- **Why:** The owner found version 0.2 dated and asked for a cleaner layout after current apps: app name at the top, soft colour, more space, smaller buttons, depth.
- **Page:** A very light gradient in the colour of the theme with a few wide curves. Groups of settings stand on a translucent white panel. This withdraws "no gradients" and "no box around a group" from D043.
- **Bar:** The cloth is a small bar that floats above the lower edge, with the + in a notch. It grows to a sheet only when it holds keys. Lists fade out before they reach it.
- **Cards:** Drawn as plastic with light, an edge, raised parts and a shadow. In the stack they lean back and come up out of a blur at the bottom. In the carousel the neighbours turn away, and a row of small cards below shows five to six at once.
- **Smaller text on cards**, and the number of cards is a sentence below the title instead of a large figure.
- **Speed:** Shadows, small cards and the background are drawn once and kept as images. A blur that is drawn again for every frame of a tilted card made the unlock three times as long on a phone without a graphics chip.
- **No new library.** The release APK is still 2.9 MB.

## D047: Going back with a swipe from the edge

- **Status:** Decided by the owner, 2027-01-01.
- **What:** Every page goes back with Android's own gesture from the left or right edge, as well as with the arrow and the back button. The page follows the finger, so one can see what happens and still let go.
- **Not built by us:** Recognising the gesture is Android's job (predictive back). A swipe of our own would have clashed with it and with the carousel.
- The form for a card still asks before it throws away what was typed.
- The launcher sets the laptop's virtual phone to gestures. It had three buttons before.

## D048: Hints for the first ten openings

- **Status:** Decided by the owner, 2027-01-01. Replaces "no hints" from D043.
- **What:** A small line above the bar says how to swipe and that a tap turns the card. After ten openings it is gone, and a small i next to the number of cards shows it again for seven seconds.
- **The counter** is saved outside the vault and stops at 11, so the phone never holds a record of how often the app is used. A wrong PIN does not count.

## D049: No dot on Settings

- **Status:** Decided by the owner, 2027-01-01. Changes D037.
- The dot meant that there was no backup, or that it was out of date. Nobody could know that from looking at it. The notice at the top of Settings says it in words and stays.
- **Cost:** Someone who never opens Settings is not reminded any more, apart from the question before a card is deleted.

## Open decisions

| Topic | Waiting for |
|---|---|
| Bouncy Castle or argon2kt | Speed test on real phones |
