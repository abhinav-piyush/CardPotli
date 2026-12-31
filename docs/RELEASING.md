# Making a release

A release is a signed APK with every protection switched on: no screenshots, no debugging, no internet permission. Only a release may hold real cards. The debug builds from `CardPotli on phone.cmd` may not.

No release exists yet.

## Once: create the signing key

The key proves that an update comes from you. Android refuses an update that was signed with another key, so whoever loses the key can never update the app again. Whoever steals it can publish a false update.

1. Choose a folder outside this project, for example `D:\Keys`.
2. Run this in PowerShell. It asks for a password. Use a long one that you use nowhere else.

   ```
   & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore D:\Keys\cardpotli.jks -alias cardpotli -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=CardPotli"
   ```

3. Copy `cardpotli.jks` to two other places, such as a USB stick and an encrypted cloud folder. Write the password down and keep it away from the copies.

Never put the key or its password into this folder, a chat or a GitHub setting.

## For every release

1. Raise `versionCode` by one and set `versionName` in `app/build.gradle.kts`. Android installs an update only if `versionCode` is higher.
2. Commit everything.
3. Run this in PowerShell, in the project folder:

   ```
   powershell -ExecutionPolicy Bypass -File tools\release.ps1 -Key D:\Keys\cardpotli.jks
   ```

   It runs the tests, builds the app, asks for the password, signs the APK and checks the result. It puts the file into the `release` folder, which Git ignores, and prints the checksums.
4. Run the tests on a virtual or real phone: `./gradlew :app:connectedDeviceTestAndroidTest`.
5. Install the APK on a real phone, over the previous release. Check that the old cards are still there, that a screenshot is black, and that a backup and a restore work.
6. Tag the commit, for example `git tag v0.1.0`. The script reads these tags to stop a version from being used twice.
7. Publish the APK on the GitHub releases page, with the checksums from step 3.

## Moving from the test app

The test app and the released app are two separate apps. Make a backup in the test app, then restore it in CardPotli with the same recovery code. Afterwards, uninstall the test app.
