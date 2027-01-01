# Project log

Newest entry first. Each entry says what was done, what was found and what comes next.

## 2027-01-01: Version 0.3.1, the time line in landscape

**Done**
- In landscape, the line that shows how long card details stay visible was missing. It now runs along the top of the buttons, as in portrait. The page with the recovery code had the same gap and is corrected too.
- The launcher can go back from 0.3.1 to 0.3. Both share one app and its cards (D039).

**Checked, on a virtual phone with test cards**
- The line on an open card and on the recovery code page: in landscape, in portrait, after turning the phone while the details are visible, and with 200% text. The details still hide after 30 seconds.
- 118 tests on the PC and 83 on the virtual phone pass, and so do ktlint and Android Lint.
- Updating from 0.3 to 0.3.1 and going back keeps the PIN and the cards.

## 2027-01-01: Version 0.3, a lighter look with depth

**Done**
- Fourteen points from the owner after trying version 0.2 (D046 to D049, `DESIGN.md`).
- **Every page:** the app's name and icon at the top, "My cards" and "12 cards in your potli" below it instead of a large number, a very light gradient with a few curves, more space, and a small bar that floats.
- **Cards:** they look like plastic, with light, an edge and a shadow, and their text is smaller. The stack leans back and comes up out of a blur at the bottom. Below the carousel, a row of small cards shows five to six at once.
- **Unlocking:** a wrong PIN pulls the potli tight. The right one opens it, and the cards fly to their places on the page.
- **Gestures:** every page goes back with a swipe from the edge. The laptop's virtual phone uses gestures too. Hints show for the first ten openings and then wait behind a small i.
- The dot on Settings is gone. Show and Copy number are smaller.
- New pictures for the README, as WebP. They take half the space of the old ones.

**Found and corrected on the way**
- The unlock took 9 seconds on the virtual phone instead of 3.5, because shadows were blurred again for every frame and the page was measured in an endless loop. It now takes 4.4 seconds there, and 2.9 with the PC's graphics chip.
- Some text was too pale on the strongest part of the gradient. All text now has a contrast of at least 4.5 to 1.
- The app crashed when the hint disappeared.
- In landscape, the phone's gesture handle lay across the small cards.

**Checked, on a virtual phone with test cards**
- 118 tests on the PC and 83 on the virtual phone pass, and so do ktlint and Android Lint. The release APK is 2.9 MB.
- The swipe from both edges on an open card, a category, the backup page and the form for a card, which asks before it throws anything away.
- All four themes in light and dark, a 1080 x 1920 screen, 200% text, landscape, and "Remove animations". The details still hide after 30 seconds.
- Films of the new movements, picture by picture.

**Not done or not known yet**
- Nothing was tried on a real phone. Only that can tell how smooth the movement is.
- In landscape, the line that shows how long the details stay visible is missing, as in version 0.2.
- Backup to Google Drive and a screen reader were not tried.
- No signing key, no release, no GitHub Actions, no dependency verification, no picture tests, no independent security review.

**Next**
1. The owner tries version 0.3.
2. Decide whether the last four digits may show on the front of a card (D028).
3. The signing key and the first release.
4. NFC and fingerprint in version 1.1.

## 2027-01-01: The laptop launcher

**Done**
- `CardPotli on laptop.cmd` failed for the owner: Gradle's helper process waited two minutes for an order that never arrived. This was the only one of 14 starts that failed, and it could not be repeated, so the cause is not known. The launcher now builds in one process and no longer needs that connection. Nothing keeps memory afterwards either.
- The phone's screen is switched on before the app opens. It could be black.
- No answer to the question about sample cards now means no.

**Checked**
- Four starts from cold, the real launcher included, took 14 to 19 seconds. Starting with the phone's screen off and with an empty app works too. A deliberate mistake in the code is still explained.

## 2026-12-31: Version 0.2, the potli

**Done**
- Put version 0.1 aside in `versions/0.1` with the tag `stable-0.1`. Test versions are now separate apps on the phone (D039).
- Four design reviewers criticised version 0.1 and proposed a new look. Their proposals were joined into one and built: the cloth, the cord with beads, ten drawn card designs, a typeface, smaller text and movement that explains (D041, D043, D044, `DESIGN.md`).
- A card can have its own PIN or password (D040, `research/01-encryption.md` section 5.8).
- Own categories can be made, renamed, filled and deleted (D042).
- Going back from editing leads to the card that was open, and a search is still there.
- `Create signing key.cmd` makes the key for releases with one double-click.
- Added the reviewed skill `unslop-ui` (D045).

**Checked, on a virtual phone with test cards**
- 118 tests on the PC and 82 on the virtual phone pass, and so do ktlint and Android Lint. The release APK is 2.9 MB.
- A card's own lock: setting it, a wrong PIN, opening the card, removing the lock.
- A backup through Android's file picker, restored in a fresh copy of the app. The locked card still asked for its own PIN there.
- A new category with cards, deleting it, and search, edit and back to the same card with the search still there.
- Version 0.1 and 0.2 side by side on one phone, each opened with the launcher.
- "Remove animations": everything works and the details still hide after 30 seconds.
- Dark mode, all four themes, landscape, and 200% text on a 360 x 640 dp screen.
- The movements in slow motion, picture by picture. Four faults showed only there, such as a knot that was flat at once instead of opening.
- A designer who had not seen the work before looked through 46 pictures. All 10 faults found were corrected.
- Drawing time per frame. Keeping a card's picture halved it, but the virtual phone has no graphics chip, so only a real phone can tell.

**Not done or not known yet**
- Nothing was tried on a real phone. This matters more than before, because the app now moves more.
- Backup to Google Drive was not tried.
- Nobody has listened to the app with a screen reader.
- No signing key, no release, no GitHub Actions, no dependency verification, no picture tests, no independent security review.

**Next**
1. The owner tries version 0.2 next to 0.1.
2. Decide whether the last four digits may show on the front of a card (D028).
3. The signing key and the first release.
4. NFC and fingerprint in version 1.1.

## 2026-12-31: New look, second password, backup and audit

**Done**
- Joined the four parts that were built separately: wallet, forms and settings, second password, backup and restore. The app now has everything planned for version 1 except NFC and fingerprint.
- Replaced the file saving code, so that a save survives a power cut (D025).
- Four reviewers audited the project and a fifth graded their recommendations. All 15 with 8 or more out of 10 were made (D035 to D038). `docs/decisions.html` lists all 27 with scores and reasons.
- Added `tools/release.ps1`, `docs/RELEASING.md` and pictures in the README.

**Checked, on a virtual phone with test cards**
- 102 tests on the PC and 73 on the virtual phone pass. Five deliberate faults in the locking code were each caught by a test.
- Updating from the previous version keeps the PIN and the cards.
- Backup through Android's file picker, also with the second password on. The separate Python program opened the same file.
- Restoring: a new phone in airplane mode, a typing mistake, a wrong code, a wrong file, a cut-off file and a damaged app file.
- Stopping the virtual phone hard right after a save, three times with the old saving code and three times with the new one. No card was lost. A card that went missing once before could not be explained.
- Typing on the phone's keyboard for 157 seconds no longer locks the app.
- 200% text and a 360 x 640 dp screen. The release APK is 2.6 MB, has no internet permission and holds no sample cards. The release script was tried with a throwaway key.
- That release build: setup, adding cards, Show, a backup and a restore on a cleared app all work, and a screenshot of it is black.
- The lock screen, wallet, turned card and settings in all four themes, light and dark.

**Not done or not known yet**
- Nothing was tried on a real phone: speed of unlocking, the security chip, smooth scrolling, Samsung and OPPO behaviour, a real cloud app.
- Nobody has listened to the app with a screen reader.
- No signing key, no release, no GitHub Actions, no dependency verification, no picture tests.
- An independent security review.

**Next**
1. The owner tries the app on their phones and decides about the open recommendations.
2. The signing key and the first release.
3. NFC and fingerprint in version 1.1.

## 2026-12-31: Groundwork for the new look

**Done, on main**
- Four app themes in light and dark, card colours as gradients, categories, a bottom bar and a lock button (D027 to D030).
- Any PIN of 6 to 12 digits is accepted (D031).
- `CardPotli on laptop.cmd` and `CardPotli on phone.cmd` build, install and open the app without losing its data (D034). A connected keyboard can type on the app's keypads.
- `docs/decisions.html` explains every decision, the options that lost and what is unproven.

## 2026-12-31: The app runs

**Done**
- Created the app module. The planned Android tool versions build together (D026).
- Built the encrypted vault (D025) and the first screens: welcome, PIN, recovery code, card stack, carousel, details, add and edit.
- Added auto-lock, wrong PIN waits, recovery after a forgotten PIN, and clipboard clearing.
- Added ktlint and Android Lint. Both pass.

**Checked on emulators, with test cards only**
- First use, adding cards, both views, dark mode, 200% text and landscape.
- Force-stopping the app during a PIN check still counts as a try, and a wait survives a restart.
- A release build shows a black screenshot, hides other apps' overlays and has no internet permission.

**Not done or not known yet**
- Backup to a file and restore, the second password, settings, search and changing the card order.
- Speed of Argon2id and behaviour of the security chip on a real phone.
- Automatic screenshot tests (Roborazzi), dependency verification and GitHub Actions.
- An independent security review.

**Next**
1. Save and restore the encrypted backup file through Android's file picker.
2. Settings, with the second password, changing the PIN and showing the recovery code again.
3. Search and card order.
4. Measure speed on the owner's phone.

## 2026-12-30: Project start

**Done**
- Compared existing apps and checked the legal position (`research/00-market-and-legal.md`).
- Chose the name Cardrobe, created the project folder and ran `git init`.
- Recorded decisions D001 to D007.
- Started research on encryption, agent skills, toolchain and testing, and NFC, hardening and UI.
- Reviewed 18 skill repositories and installed four pinned skills in `.claude/skills/` (D008).
- Unpacked Temurin JDK 21.0.13.1+2 to `D:\Android\jdk-21` and Gradle 9.9.4 to `D:\Android\gradle-9.9.4`. Both SHA-256 checksums match the publishers' values, and both start. No Windows environment variables have been set yet.
- Finished all four research reports and recorded decisions D008 to D019.
- Corrected the device limit for Google's free developer account in report 04 (50, not 20).
- Created the Gradle project and the `core` module: check digit, network detection, grouping and expiry rules. All 17 tests pass with Gradle 9.9.4 and Kotlin 2.5.0.
- Added the README and the Apache-2.0 licence.
- Withdrew the name Cardrobe after finding an active app with the same name (D020).
- Accepted the Android SDK licence with the owner's approval. Offline copies are in `D:\Android\licence-copies`.
- Installed the Android SDK: platform 37.2, build tools 37.0.0, platform tools, the emulator, and system images for API 37.2, 35 and 31. The first image download failed when the connection dropped; the retry succeeded.
- Created three virtual phones and booted each one, in 34 to 38 seconds (D023).
- Set `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_USER_HOME`, `ANDROID_AVD_HOME` and `GRADLE_USER_HOME` for the Windows user. New terminals pick them up.
- Renamed the project to CardPotli and fixed the application ID (D022).
- Made the first commit and pushed it to GitHub.
- Wrote the recovery code, the encrypted backup format and a separate Python reader (D024). All 41 tests pass.

**State of the development PC**
- Windows 11, 16 GB RAM. All tools are in `D:\Android`, using about 24 GB.
- `emulator -accel-check` reports Windows Hypervisor Platform as usable.
- No GitHub CLI.
