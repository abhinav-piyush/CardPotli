# Project log

Newest entry first. Each entry says what was done, what was found and what comes next.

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
- Added the README and the Apache-2.0 licence. Nothing has been committed yet.
- Withdrew the name Cardrobe after finding an active app with the same name (D020).
- Accepted the Android SDK licence with the owner's approval. Offline copies are in `D:\Android\licence-copies`.
- Installed the Android SDK: platform 37.2, build tools 37.0.0, platform tools, the emulator, and system images for API 37.2, 35 and 31. The first image download failed when the connection dropped; the retry succeeded.
- Created three virtual phones and booted each one, in 34 to 38 seconds (D023).
- Set `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_USER_HOME`, `ANDROID_AVD_HOME` and `GRADLE_USER_HOME` for the Windows user. New terminals pick them up.

- Renamed the project to CardPotli and fixed the application ID (D022).

**State of the development PC**
- Windows 11, 16 GB RAM. All tools are in `D:\Android`, using about 24 GB.
- `emulator -accel-check` reports Windows Hypervisor Platform as usable.
- No GitHub CLI.

**Next**
1. Write the recovery code and backup file format in `core`, with the tests listed in `research/01-encryption.md`, section 8.5.
2. Create the app module with the lock screen.
3. Measure Argon2id speed and hardware key support on the owner's phone.
