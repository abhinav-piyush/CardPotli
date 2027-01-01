# Trying a version

Use test cards only. These are debug builds, which allow screenshots. They are called "CardPotli 0.3 test" on the phone, with the number of the version, and their lock screen says that they are for testing. A build for real cards is made as described in [RELEASING.md](RELEASING.md).

## On the laptop

Double-click **`CardPotli on laptop.cmd`** in the project folder. It builds the app, opens a phone in a window, installs the app and starts it. The first time takes about a minute and creates that phone. Later times take seconds.

- If the app is empty, it offers to add 12 sample cards. The PIN is then **123456**. The card "Dining" has a lock of its own, with the PIN **654321**.
- Answer N to try the setup yourself.
- Changed something? Double-click the file again. The phone window can stay open.
- Click with the mouse to tap, and drag to swipe. To go back, drag from the left or right edge of the phone's screen towards the middle. Your keyboard types everywhere, also the PIN and the card number. Enter is the tick key.
- When you are finished, close the phone window. It saves everything.
- If the build fails, the window shows the lines that matter. Copy them to whoever helps you.

## On your phone

Connect the phone with a USB cable or over Wi-Fi, and double-click **`CardPotli on phone.cmd`**. If it finds no phone, it shows the steps. The setup on the phone is needed only once. A new build of the same version goes over the old one, so your PIN and cards stay.

- **USB:** turn on USB debugging in Developer options, plug the phone in and tap Allow.
- **Wi-Fi:** turn on Wireless debugging in Developer options and type W in the window. It asks for the address and the 6-digit code that the phone shows under "Pair device with pairing code".
- **Samsung:** Auto Blocker (Settings > Security and privacy) can block USB debugging. Turn it off while you install.
- **OPPO:** the phone may ask you to confirm the install, or need "Install via USB" in Developer options. We could not check the exact names on a Find X9.

Turn USB and Wireless debugging off when you do not need them.

## An older version

Every stable version is kept in the folder `versions` and is a test app of its own: "CardPotli 0.3 test" does not replace the app of an older version and does not see its cards. To open version 0.1, type this in PowerShell in the project folder. Use `phone` instead of `laptop` for your own phone.

```
powershell -ExecutionPolicy Bypass -File tools\run.ps1 laptop -Version 0.1
```

To bring your cards along, make a backup in the old version and restore it in the new one with the same recovery code. When you no longer need the old app, uninstall it from the phone. That deletes its cards.

## Why your cards stay, and when they are lost

Android keeps an app's data when a new version has the **same app ID** and the **same signature** and is installed over the old one. Both files above do exactly that, as long as you stay within one version.

You lose the PIN and all cards if you:

- uninstall the app, or choose "Clear data" in Android's settings
- have to uninstall because the new version was signed with another key. Every PC makes its own key for debug builds. On this PC it is `debug.keystore` in the `ANDROID_USER_HOME` folder: keep that file

The scripts never uninstall anything. The automatic tests (`./gradlew :app:connectedDeviceTestAndroidTest`) install and remove an app of their own, and never touch the one you use. The debug app and a released CardPotli have different app IDs. They are two separate apps and do not share cards.

## What the laptop phone cannot show

- **The security chip:** its keys are kept in software, so it says nothing about how a real phone protects them.
- **Speed:** unlocking and scrolling can be faster or slower than on your phone.
- **NFC and the camera:** the laptop phone cannot read a card or take a real picture.
- **Your phone's own changes to Android,** such as how OPPO or Samsung closes apps in the background.

Check these on the real phone before a release.
