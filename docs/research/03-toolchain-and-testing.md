# Toolchain and testing

Checked on 2026-12-30 against official pages unless a line says otherwise. Nothing was installed, built or run, so every version combination here still needs a first local build to prove it.

**Labels**
- **[third party]**: the source is not the vendor.
- **[estimate]**: a judgement, not a published figure.
- **[unverified]**: no confirming source was found or opened.

## Recommendations in short

| Question | Recommendation |
|---|---|
| Framework | Native Kotlin with Jetpack Compose |
| Versions | JDK 21, Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00 |
| Android range | `minSdk` 30, `compileSdk` 37.2, `targetSdk` 37 |
| Setup | Zip files and `sdkmanager` on D:. Android Studio is not needed |
| Emulators | API 37.2, 35 and 30, one at a time, plain AOSP images |
| Tests | JUnit, Kotest property tests, Robolectric with Roborazzi, a small on-device suite, a few Maestro flows |
| Release | GitHub Releases, signed on the PC with a key that never reaches GitHub |
| Licence | Apache-2.0 |

---

## 1. Framework

| | Kotlin + Compose | Flutter | React Native / Expo | Kotlin Multiplatform |
|---|---|---|---|---|
| Hello-world release APK [third party] | [633 KB](https://github.com/smootar/app-size-compare) | 39.7 MB, all CPU types | 44.9 MB, all CPU types | Same as Compose on Android |
| Keystore, StrongBox, BiometricPrompt | Direct calls | Through [platform channels](https://docs.flutter.dev/platform-integration/platform-channels) and Kotlin code or a plugin | [No built-in secure storage](https://reactnative.dev/docs/security); needs a library or own native bridge | Direct on Android |
| Extra code to trust | AndroidX and Kotlin | Dart engine, plugins | JavaScript engine, npm tree, native modules | Extra build plugins |
| Card animation | `graphicsLayer`, shared elements | Strong | Good, with extra libraries | Same as Compose |
| Tests | First-party tools | Own tools, plus native tests for the plugin code | Same split | Same as Compose |

The size figures come from one repository and use universal APKs. Other blogs report 8 to 20 MB for Flutter and React Native, so treat the gap as large but the exact numbers as weak evidence.

**Decision: native Kotlin and Compose.** It wins on the three things that matter most here: size, direct key storage access, and the smallest amount of third-party code near card numbers.

**The case against it**
- It only covers Android. If an iPhone version becomes a goal, Kotlin Multiplatform becomes the better choice.
- Kotlin, AGP and Gradle move quickly and their published support ranges do not line up today (section 2).
- Compose can stutter on first launches of a sideloaded app, before Android has compiled it.

**Cheap insurance:** put card validation, the backup format and crypto orchestration in a plain Kotlin module with no Android imports. It tests faster and could move to Multiplatform later.

---

## 2. Versions

### Version table

| Component | Use | Notes |
|---|---|---|
| JDK | Temurin 21.0.13.1+2 (LTS) | 25 is the newest LTS. 21 is chosen because AGP needs 17 or later, and Robolectric needs 21 for recent SDKs [third party] |
| Gradle | 9.9.4 | [Releases](https://gradle.org/releases/) |
| Android Gradle Plugin (AGP) | 9.5.3 | [Release notes](https://developer.android.com/build/releases/gradle-plugin). 9.6 is a release candidate |
| Kotlin and Compose compiler plugin | 2.5.0 | [Releases](https://kotlinlang.org/docs/releases.html) |
| Compose BOM | 2026.12.00 | Brings UI, foundation and animation 1.13.1 and Material 3 1.5.0 |
| Activity Compose | 1.13.1 | [AndroidX versions](https://developer.android.com/jetpack/androidx/versions) |
| Lifecycle | 2.11.1 | |
| Core KTX | 1.20.0 | |
| Biometric | 1.4.0 | Only when fingerprint unlock is added |
| Navigation | None at first | See below |
| `compileSdk` | 37, minor 2 | Compose 1.13 is compiled against 37.1, and 37.2 needs [AGP 9.4.0 or later](https://developer.android.com/build/releases/about-agp) |
| `targetSdk` | 37 | |
| `minSdk` | 30 (Android 11) | See below |
| Build tools | 37.0.0 | AGP 9.5 defaults to 36.0.0, so set this explicitly |

If storage libraries are needed, current stable versions are DataStore 1.3.0, Room 2.8.5 and SQLite 2.7.1. The encryption decision settles which, if any.

**Navigation:** four to six screens can use a small typed back stack with `BackHandler`. If the flow grows, use [Navigation 3](https://developer.android.com/guide/navigation/navigation-3) 1.2.2, which is stable.

### Do these versions work together?

No available combination is both inside every published support range and free of known critical Gradle flaws.

| Evidence | What it says |
|---|---|
| [AGP 9.5](https://developer.android.com/build/releases/gradle-plugin) | Needs Gradle 9.6.0 or later, JDK 17 or later, and supports API 37 |
| [Google's AGP page](https://developer.android.com/build/releases/about-agp) | Its sample pairs AGP 9.5.0 with Kotlin 2.5.0 |
| [Kotlin's table](https://kotlinlang.org/docs/gradle-configure-project.html) | Kotlin 2.5.0 is fully supported up to Gradle 9.8.1 and AGP 9.4.1. Newer Gradle may give deprecation warnings |
| [Gradle's table](https://docs.gradle.org/current/userguide/compatibility.html) | 9.9.4 was tested up to Kotlin 2.5.0-Beta1 and AGP 9.5.0-alpha10 |
| [Gradle security post](https://blog.gradle.org/thirteen-gradle-vulnerabilities) | Only 9.9.4 and 8.14.9 fix all thirteen 2026 flaws, two of them rated critical at 9.3 |
| Public projects [third party] | detekt 2.0.0-alpha.8 and a [Matrix SDK pull request](https://github.com/matrix-org/matrix-rust-components-kotlin/pull/122) use exactly Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.5.0 |

**Choice:** take the patched Gradle and accept being slightly ahead of Kotlin's tested range. A build tool flaw that runs code is a poor trade for an app holding card data.

**If the build misbehaves, step back in this order and stop at the first that works:**
1. AGP 9.4.1, which is inside Kotlin's range and still supports 37.2.
2. Kotlin 2.4.21.

**Check in the first release build:** search the output for `An error occurred when parsing kotlin metadata`. Google's [R8 table](https://developer.android.com/build/kotlin-support) stops at Kotlin 2.4. One project reports no such warnings with AGP 9.5.3 [third party].

### Build file details

```kotlin
// build.gradle.kts (root)
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
```

```kotlin
// app/build.gradle.kts
android {
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"
    defaultConfig {
        minSdk = 30
        targetSdk = 37
    }
}
```

- Do not apply `org.jetbrains.kotlin.android`. AGP 9 has [Kotlin built in](https://developer.android.com/build/migrate-to-built-in-kotlin), and declaring the Compose plugin at 2.5.0 raises the bundled Kotlin to match.
- If a library needs code generation, use KSP. `kapt` does not work with built-in Kotlin.
- The `minorApiLevel` form is in the [AGP 9.5 reference](https://developer.android.com/reference/tools/gradle-api/9.5/com/android/build/api/dsl/CompileSdkSpec).

### Why `minSdk` 30

[`setUserAuthenticationParameters`](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder) arrived in API 30. It ties a hardware key to a strong biometric or the phone's own lock for each use. Below 30, the older API is weaker and needs separate code and tests.

| Lowest version | Share of devices worldwide | What it adds for security |
|---|---|---|
| API 28 | 98.2% | StrongBox request, unlocked-device requirement |
| **API 30** | **93.5%** | Per-use authentication by type |
| API 31 | 87.4% | Key use limits; KeyMint generation of hardware |
| API 33 | 80.3% | |

Shares are from [apilevels.com](https://apilevels.com/) using October 2026 Statcounter data [third party].

- StrongBox is optional hardware. Request it, and fall back to the normal secure hardware on `StrongBoxUnavailableException`. Google [notes that it is slower](https://developer.android.com/privacy-and-security/keystore).
- `setUnlockedDeviceRequired` has documented bugs on Android 12 to 14. Use it only on API 35 and later.

---

## 3. Windows setup

**Android Studio is not needed.** The command-line tools cover building, testing, emulators and signing. Studio is a 1.5 GB download that can be added later for its profiler.

### Downloads

| File | SHA-256 | Who published the checksum |
|---|---|---|
| [Temurin JDK 21.0.13.1+2 zip](https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip) (205 MB) | `bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2` | Adoptium |
| [Android command-line tools 24.0](https://dl.google.com/android/repository/commandlinetools-win-17093898_latest.zip) (148 MB) | `38b020bc7228564ced7ca5657410569f2528e1a64d4987d9a3eb5ca19c2fdf4a` | Scoop [third party]. See note |
| [Gradle 9.9.4](https://services.gradle.org/distributions/gradle-9.9.4-bin.zip) | `b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b` | [Gradle](https://gradle.org/release-checksums/) |
| Gradle 9.9.4 wrapper JAR | `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8` | Gradle |
| [GitHub CLI 2.108.0](https://github.com/cli/cli/releases/tag/v2.108.0), `gh_2.108.0_windows_amd64.zip` | `fbf16c540c4c167fd0b55da15e52cd62ee47a36bdb54e3092583699eff301ef7` | GitHub CLI |

**Note on the command-line tools:** Google's SHA-256 could not be read from the [Studio page](https://developer.android.com/studio#command-line-tools-only). Google's own package index lists SHA-1 `967ec3b35648fec8bb5720e2745b04073767a1ce` and 148,405,829 bytes. Check all three values, and compare the SHA-256 with the Studio page in a browser.

### Steps

No step here needs administrator rights.

1. Download the files and check each one with `Get-FileHash <file> -Algorithm SHA256`. Stop if any value differs.
2. Unpack into this layout:

   | Folder | Contents |
   |---|---|
   | `D:\Android\jdk-21` | JDK |
   | `D:\Android\sdk\cmdline-tools\latest` | The *contents* of the zip's `cmdline-tools` folder |
   | `D:\Android\gradle-9.9.4` | Gradle, used once to create the wrapper |

3. Set these [variables](https://developer.android.com/tools/variables) at user level, then open a new terminal:

   ```powershell
   $vars = @{
     JAVA_HOME         = 'D:\Android\jdk-21'
     ANDROID_HOME      = 'D:\Android\sdk'
     ANDROID_USER_HOME = 'D:\Android\user'
     ANDROID_AVD_HOME  = 'D:\Android\avd'
     GRADLE_USER_HOME  = 'D:\Android\gradle-home'
   }
   foreach ($name in $vars.Keys) {
     New-Item -ItemType Directory -Force $vars[$name] | Out-Null
     [Environment]::SetEnvironmentVariable($name, $vars[$name], 'User')
   }
   ```

   Add these to the user `Path`: `D:\Android\jdk-21\bin`, and under `D:\Android\sdk` the folders `cmdline-tools\latest\bin`, `platform-tools` and `emulator`.

4. **The owner reads and accepts the licence:** `sdkmanager --licenses`. This is the [Android SDK License Agreement](https://developer.android.com/studio/terms).
5. Install packages:

   ```powershell
   sdkmanager "platform-tools" "emulator" "platforms;android-37.2" "build-tools;37.0.0"
   sdkmanager "system-images;android-37.2;default;x86_64" "system-images;android-30;default;x86_64" "system-images;android-35;default;x86_64"
   ```

6. Check emulator acceleration: `emulator -accel-check`. It should say WHPX is installed and usable. If not, see section 4.
7. Create the wrapper inside the project, with the checksum recorded:

   ```powershell
   D:\Android\gradle-9.9.4\bin\gradle.bat wrapper --gradle-version 9.9.4 --gradle-distribution-sha256-sum b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b
   ```

### Disk space

| Item | Size |
|---|---|
| Downloads, without system images | About 0.95 GB plus Gradle |
| Three system images | About 2.6 GB |
| Everything unpacked, with three emulators and caches | 20 to 30 GB on D: [estimate] |

### Google's new Android CLI

Google now marks `sdkmanager`, `avdmanager` and `emulator` as deprecated in favour of the [Android CLI](https://developer.android.com/tools/agents/android-cli). Use it as a **second tool**, not the base:

- **Why not the base:** its documented emulator creation takes a hardware profile but no API level, and this project needs specific API levels.
- **Why add it:** it can read the screen layout, tap, take screenshots, render Compose previews without Studio and analyse APK size.
- **Version 1.1.17205650:** [android.exe](https://dl.google.com/android/cli/1.1.17205650/windows_x86_64/android.exe), SHA-256 `E269C90F03F14750050EE2D9F9D84E7CAF1B3F86AEA1B9F009C8099EA73D5D17` from Microsoft's winget manifest [third party].
- **Telemetry is on by default.** Turn it off with `--no-metrics`, which can be stored in `%USERPROFILE%\.androidrc`.

---

## 4. Emulators and real devices

### Hypervisor

- Use Windows Hypervisor Platform (WHPX). Do not install Google's AEHD driver, because [support ends on 31 December 2026](https://developer.android.com/studio/run/emulator-acceleration).
- A detected hypervisor does not prove WHPX is switched on. Only `emulator -accel-check` does.
- If it is off, turn on "Windows Hypervisor Platform" under "Turn Windows features on or off". **This needs administrator rights and a restart.**
- Sources disagree on whether Windows 11 Home includes the feature. Most say yes, and Microsoft's page did not settle it [unverified].

### Virtual devices

| Name | Image (x86_64) | Screen | Purpose |
|---|---|---|---|
| `api37` | API 37.2 `default` | 1256 × 2760, about 460 dpi, Find X9 size [third party] | Daily development |
| `api35` | API 35 `default` | 1440 × 3120, about 505 dpi, [S24 Ultra size](https://m.gsmarena.com/samsung_galaxy_s24_ultra-12771.php) [third party] | Middle version, second screen size |
| `api30` | API 30 `default` | Small phone, 2 GB RAM | Lowest supported version |

- `default` images are plain Android. The app uses no Google services, and these are about half the download of `google_apis`.
- Run **one emulator at a time** with `-memory 2048` to `3072`. Google recommends 16 GB of RAM for the emulator, and this PC has exactly that.
- Other phones do not need their own emulator: `adb shell wm size` and `adb shell wm density` imitate them.
- Add the 16 KB page-size image only if a native library enters the app.

**Create them**

```powershell
avdmanager create avd -n api37 -k "system-images;android-37.2;default;x86_64"
avdmanager create avd -n api35 -k "system-images;android-35;default;x86_64"
avdmanager create avd -n api30 -k "system-images;android-30;default;x86_64"
```

Then set the screen in each device's `config.ini` under `D:\Android\avd` with `hw.lcd.width`, `hw.lcd.height` and `hw.lcd.density` [unverified: key names from general knowledge].

**Headless run and screenshot**

```powershell
emulator -avd api37 -no-window -no-audio -no-boot-anim -no-snapshot-save -memory 3072
adb shell screencap -p /sdcard/shot.png
adb pull /sdcard/shot.png
```

This uses `adb pull` because Windows PowerShell 5.1 can corrupt binary output redirected with `>`.

Screens protected by `FLAG_SECURE` come out black. The debug build needs a switch that turns the flag off for visual review, plus a test proving the release build has it on.

### What an emulator cannot prove

- NFC card reading [no source found confirming emulator support].
- StrongBox and real secure hardware.
- Samsung and OPPO behaviour: fingerprint screens, battery limits, autofill, gestures.
- Real animation smoothness.

Check StrongBox on each phone with `adb shell pm list features | findstr strongbox`. Support on the Find X9 and S24 Ultra was not confirmed.

### Free remote phones

| Service | Free allowance | Covers | Open question |
|---|---|---|---|
| [Android Device Streaming](https://developer.android.com/studio/run/android-device-streaming) | 30 minutes a month per project | Google devices and partner labs, including **Samsung and OPPO** | Whether the exact two models are offered |
| [Firebase Test Lab](https://firebase.google.com/docs/test-lab) | 5 real and 10 virtual runs a day | Automated tests | Current device list |
| [Samsung Remote Test Lab](https://developer.samsung.com/remote-test-lab) | Free sign-up, credit based | Samsung phones, with ADB | Current credits |
| OPPO's own cloud testing | None found | | |

The first two need a Google account and a Firebase project. **Never enter real card data on a remote phone.**

**Order of testing:** emulators for every change, the owner's phone for each release candidate, a friend's Samsung next, remote phones for gaps.

---

## 5. Tests

### Minimal set

| Layer | Tool | What it covers | When |
|---|---|---|---|
| Unit | JUnit | Validation, card network detection, view logic | Every change |
| Property | [Kotest property](https://kotest.io/) 6.3.0 | Backup round trip, tampered bytes, wrong secret, cut-off or malformed files | Every change |
| UI and screenshot | [Robolectric](https://github.com/robolectric/robolectric/releases) 4.18.1, Compose UI test, [Roborazzi](https://github.com/takahirom/roborazzi) 1.85.0 | Both card views, light, dark, large font, two screen sizes | Every change |
| On device | AndroidX Test | Keystore keys, lock behaviour, restore, `FLAG_SECURE` | Before merge, on API 30 and 37 |
| End to end | [Maestro](https://github.com/mobile-dev-inc/Maestro) 2.14.0 | 3 to 5 flows: first run, add card, unlock, back up, restore | Before release |
| Static | Android Lint with [Google's security checks](https://github.com/google/android-security-lints) 1.0.4 | Code and manifest mistakes, treated as errors | Every change |
| Format | ktlint 2.0.0 | Style | Every change |
| Dependencies | [Gradle dependency verification](https://docs.gradle.org/current/userguide/dependency_verification.html), Dependabot | Swapped or outdated libraries | Every build |
| Secrets | [gitleaks](https://github.com/gitleaks/gitleaks) 8.30.1, GitHub push protection | Keys committed by mistake | Commit and CI |
| Release rules | Small script | APK size, and **no `INTERNET` permission in the final APK** | Every release build |

**Risk to test early:** Roborazzi's own build uses AGP 8.13.2 and Kotlin 2.3.21, so it is not proven with AGP 9.5. If it fails, use Android CLI preview rendering for screenshots until it catches up.

### Left out on purpose

| Tool | Reason |
|---|---|
| detekt | Stable 1.23.8 is built for Kotlin 2.0. Version 2.0 works with this toolchain but is still alpha. Revisit when stable |
| Google's Compose screenshot plugin | The standalone plugin is no longer maintained and its replacement is experimental |
| Jazzer fuzzing | Useful for the backup file reader. Add as a nightly Linux job after the format settles |
| Appium, Espresso-only suites | Maestro and Compose tests cover the same ground with less upkeep |

### Fast feedback

- Run unit tests, Lint, ktlint and screenshot checks together. They need no emulator. Turn on Gradle's parallel mode, build cache and configuration cache.
- On-device tests run one emulator at a time on the PC. In CI, API 30 and API 37 run side by side.
- Keep crypto and backup tests in the plain Kotlin module, where they start fastest.

### Dependency verification

1. Run `gradlew --write-verification-metadata sha256 help`, then review and commit `gradle/verification-metadata.xml`.
2. Repeat with the real build and test tasks so their dependencies are included.

It trusts whatever is downloaded the first time, so the first file needs a real review. It does not cover snapshot versions, so do not use any.

---

## 6. APK size

```kotlin
buildTypes {
    release {
        optimization { enable = true }
    }
}
```

This [AGP 9.3+ setting](https://developer.android.com/topic/performance/app-optimization/enable-app-optimization) turns on code and resource shrinking. Extra keep rules go in `src/main/keepRules/`.

| Budget | Value |
|---|---|
| Expected, no native libraries | 1.5 to 4 MB [estimate] |
| CI warning | 4 MB [estimate] |
| CI failure | 6 MB [estimate] |

Replace these with measured figures after the first release build. A native crypto library adds size for each CPU type, so that decision may move the budget.

- Do not add `material-icons-extended`. Copy the few icons needed as vector files.
- Draw card designs in Compose instead of shipping images. Use the system font.
- Keep only the languages the app supports.
- **Baseline profiles: later.** They speed up first launches by about 30% on Play installs, but Google says other install routes might not use them straight away. They can also make builds harder to reproduce. Measure first.

---

## 7. GitHub and releases

### CI

- GitHub Actions is [free for public repositories](https://docs.github.com/en/billing/concepts/product-billing/github-actions) on standard runners.
- Build with JDK 21 on `ubuntu-24.04`. Use `gradle/actions/setup-gradle`, which also checks the wrapper JAR.
- Pin every action to a full commit hash, give jobs read-only permission by default, and do not use `pull_request_target`.
- `android-emulator-runner` can run the on-device tests on Linux. Its API 37 support is [unverified].

### Signing

**Recommendation: keep the signing key off GitHub.** A stolen key would let someone ship a fake update that Android accepts over the real app.

1. CI builds an unsigned APK from the release tag on Linux and [attests](https://docs.github.com/en/actions/security-for-github-actions/using-artifact-attestations) where it came from.
2. The owner downloads it, checks the attestation with `gh attestation verify`, and signs it on the PC with `apksigner`.
3. The release carries the signed APK, its SHA-256 and the signing certificate's fingerprint.
4. Turn on immutable releases so files and tags cannot be swapped later.

The CI attestation covers the unsigned file, because signing changes the checksum. State that in the release notes.

**Key rules**
- Valid for [25 years or more](https://developer.android.com/studio/publish/app-signing), stored outside the project folder, with two encrypted backups in different places.
- The certificate's name is visible to everyone. Use `CN=CardPotli`, not a personal name.
- If the key is lost, existing users cannot update. They would have to export a backup, uninstall and start again.

### Reproducible builds

Worth aiming for, but not a version 1 blocker. [F-Droid's guide](https://f-droid.org/docs/Reproducible_Builds/) lists the usual causes of differences: line endings, build paths, profiles and version control data. Start with a clean tag, Linux, a pinned JDK and LF line endings. Then build twice and compare. AGP 9.3.3 fixed a bug that made identical input give different output. That the fix is also in 9.5.3 is [unverified].

### How friends install and update

1. Download the APK from GitHub Releases, or add the repository to [Obtainium](https://github.com/ImranR98/Obtainium) for update notices. Obtainium checks that updates carry the same signing certificate.
2. Allow installs from that browser or app when Android asks.
3. Updates install over the old version and keep the data.

### Android developer verification

Android is starting to require that apps come from registered developers, including apps installed outside the Play Store.

| When | What |
|---|---|
| Since 30 September 2026 | Live in Brazil, Indonesia, Singapore and Thailand |
| From January 2027 | [Global rollout starts](https://developer.android.com/blog/posts/android-developer-verification-2027) with seven stores, then expands over several months to all countries and **all install sources** |
| India | **No date published.** One news report says full enforcement is expected on 1 March 2027 [third party] |

| Route | Cost | Limits |
|---|---|---|
| **Limited distribution account** | Free, no government ID | 50 approved devices. Needs a Google account, 2-step verification and a payments profile with legal name and address |
| Full account | $25 once, plus ID | None |
| Unregistered | Free | Each user turns on a developer option and waits 24 hours once. Installs over ADB are exempt |

**Recommendation:** the owner creates the free limited account and registers the app's package name and key before sharing widely in 2027. It fits a group of friends and can be upgraded later. Strangers who find the project need the unregistered route unless a full account is made.

---

## 8. Licence

| | Apache-2.0 | GPL-3.0 | MIT |
|---|---|---|---|
| Others may reuse it in closed apps | Yes | No, they must publish source | Yes |
| Patent grant | Yes | Yes | No |
| Excludes trademark rights explicitly | Yes | No | No |
| Fits the chosen libraries | Yes, same licence | Yes | Yes |

Source: [choosealicense.com](https://choosealicense.com/licenses/).

**Recommendation: Apache-2.0.** It is familiar to employers, gives a patent grant and matches AndroidX and Kotlin. Choose GPL-3.0 instead if stopping closed-source copies matters more than easy reuse.

No licence stops a malicious copy. The published certificate fingerprint does that job, along with a README line saying the CardPotli name and logo are not licensed.

Code from GPL or AGPL card wallets must not be copied into an Apache-2.0 project.

---

## 9. Not verified

**Prove with the first build**
- That Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.5.0 build this app cleanly, including the shrunk release build.
- That Roborazzi and Robolectric work with AGP 9.5.3 and API 37. The JDK needed for API 37 tests was not stated.
- The real APK size and disk use.

**Check on the PC**
- Whether WHPX is on.
- Google's SHA-256 for the command-line tools.
- The gitleaks Windows checksum. Its release page has a checksum file that was not opened.

**Check on phones or accounts**
- StrongBox and NFC behaviour on the Find X9 and S24 Ultra.
- Whether device streaming offers those two models.
- When developer verification reaches India.

**Needs the owner**
- Accept the Android SDK licence.
- Turn on WHPX if it is off, with administrator rights and a restart.
- Create and back up the signing key.
- Create the limited distribution account, and a Firebase project if remote phones are wanted.
