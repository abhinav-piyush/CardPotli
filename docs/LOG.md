# Project log

Newest entry first. Each entry says what was done, what was found and what comes next.

## 2026-12-31: New look, in progress

**Done, on main**
- Four app themes in light and dark, card colours as gradients, categories, a bottom bar and a lock button (D027 to D030). The new wallet, search, categories, settings, second password and backup screens are still placeholders on main.
- Any PIN of 6 to 12 digits is accepted (D031).
- `CardPotli on laptop.cmd` and `CardPotli on phone.cmd` build, install and open the app without losing its data (D034). A connected keyboard can type on the app's keypads.
- `docs/decisions.html` explains every decision, the options that lost and what is unproven.

**In progress, on branches**
- `work/wallet`: turning cards, stack and carousel. `work/forms`: add and edit, categories, search, settings, licences. `work/vault`: second password, PIN change, recovery code. `work/backup`: backup and restore.

**Known issues**
- A test card saved shortly before the emulator was stopped was missing after the restart. The cause is unknown. This comes first, because it could mean that a save is lost at a sudden power cut.
- After recovery with the code, the second password is gone, and the app does not say so yet.
- The README does not mention that a rooted phone weakens the protection, although D015 says it does.
- Lint reports unused strings on main until the branches are merged.

**Next**
1. Finish and merge the four branches, then test the whole app, including an update from the previous version.
2. Audit by reviewers with different viewpoints, grade each recommendation, implement those with 8 or more out of 10, and list them in a new tab of `docs/decisions.html`.
3. Update the README and the page.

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
