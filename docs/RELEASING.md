# Making a release

A release is a signed APK with every protection switched on: no screenshots, no debugging, no internet permission. Only a release may hold real cards. The debug builds from `CardPotli on phone.cmd` may not.

No release exists yet.

## Once: create the signing key

The key proves that an update comes from you. Android refuses an update that was signed with another key, so whoever loses the key can never update the app again. Whoever steals it can publish a false update.

This is not an option in the app or on GitHub. It is a small file that you make once on your PC.

1. Double-click **`Create signing key.cmd`** in the project folder.
2. Press Enter to accept the folder it suggests, or type another one outside this project.
3. Type a long password that you use nowhere else, then the same one again. Nothing appears while you type.
4. Write the password on paper. Copy `cardpotli.jks` to two other places, such as a USB stick and a second computer, away from the paper.

The window shows where the file is, and the command for making a release with it. It runs Java's own `keytool`, which is the only program that sees the password.

Never put the key or its password into this folder, a chat or a GitHub setting.

## For every release

1. Raise `versionCode` by one and set `versionName` in `app/build.gradle.kts`. Android installs an update only if `versionCode` is higher.
2. Commit everything.
3. Run this in PowerShell, in the project folder. Use the place of your own key:

   ```
   powershell -ExecutionPolicy Bypass -File tools\release.ps1 -Key "$HOME\CardPotli key\cardpotli.jks"
   ```

   It runs the tests, builds the app, asks for the password, signs the APK and checks the result. It puts the file into the `release` folder, which Git ignores, and prints the checksums.
4. Run the tests on a virtual or real phone: `./gradlew :app:connectedDeviceTestAndroidTest`.
5. Install the APK on a real phone, over the previous release. Check that the old cards are still there, that a screenshot is black, and that a backup and a restore work.
6. Tag the commit, for example `git tag v0.2.0`. The script reads these tags to stop a version from being used twice.
7. Publish the APK on the GitHub releases page, with the checksums from step 3.

## Moving from the test app

The test app and the released app are two separate apps. Make a backup in the test app, then restore it in CardPotli with the same recovery code. Afterwards, uninstall the test app.
