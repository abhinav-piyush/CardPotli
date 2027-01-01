# CardPotli

An offline, encrypted wallet for viewing your own payment card details on Android.

<p>
  <img src="docs/images/open.webp" width="300" alt="The right PIN unties the pouch and the cards fly out of it into place. One card rises, turns over and shows its details, then goes back. Last, the cards change to a row with small pictures below">
</p>
<p>
  <img src="docs/images/wallet.webp" width="155" alt="The wallet: all cards below each other, each showing its bank and its name. At the bottom they fade into a blur">
  <img src="docs/images/side.webp" width="155" alt="One large card in front with its neighbours turned away, and below it a row of small cards to pick from">
  <img src="docs/images/card.webp" width="155" alt="The back of a card with the full number, expiry date, CVV and name, all of them test data">
  <img src="docs/images/own-lock.webp" width="155" alt="A card tied with a cord. It asks for a PIN of its own">
  <img src="docs/images/categories.webp" width="155" alt="Categories as pockets with the tops of their cards, in a dark theme">
</p>

The pictures show published test card numbers.

> **Status: being tested.** The app is complete for a first version, but no release is published yet. Do not use it for real cards until a release says it is ready.

## What it does

- Keeps card number, expiry, name, notes and an optional CVV on your phone, encrypted.
- Opens with an app PIN. An optional second password protects the full card details.
- Lets you lock single cards with a PIN or password of their own, which nothing else opens.
- Shows all cards below each other like in a wallet, or side by side with small pictures of them all to pick from. A card shows only its name until you take it out.
- Finds cards by search or category, with categories of your own, and keeps your favourites on top.
- Saves one encrypted backup file wherever you choose, and restores it on a new phone.
- Has four colour themes, each light and dark, and ten card designs.

It has no account, server, ads or analytics, and it does not ask Android for internet access. It does not make payments.

## How your data is protected

- **On the phone:** Cards are encrypted with AES-256-GCM. Unlocking needs your PIN and a key held in the phone's secure hardware, so a copied app folder opens only with your recovery code.
- **A card with its own lock:** Its details are encrypted once more with its own PIN or password. Neither the app PIN nor the recovery code opens it, and nobody can reset it.
- **In a backup:** The file is locked with a 130-bit recovery code that the app creates. Anyone may read this source code and the file format; without the recovery code, guessing is not practical. [tools/open_backup.py](tools/open_backup.py) can open a backup without the app.

## What it cannot protect against

- Malware or another person with full control of your phone while the app is open.
- Someone who breaks into the phone's system. They can let its chip try one PIN after another. For a 6-digit PIN, estimates run from about an hour to a few days. An 8-digit PIN lasts from about four days to several months.
- A rooted phone, where other apps can get around Android's protections. The app does not check for this.
- Someone who finds both your backup file and your recovery code. Keep them in different places.
- Losing both your phone and your recovery code. Nobody can recover the data.

The design, threat model and sources are in [docs/research/01-encryption.md](docs/research/01-encryption.md). It has not been independently reviewed yet.

## Installing

There is no release yet. Releases will be signed APK files on the GitHub releases page, each with its SHA-256 checksum. Until then you can build a test version yourself.

## How it is built

- **`core`** is plain Kotlin without Android: encryption, the vault, the backup format and the rules for card numbers.
- **`app`** is the Android part: screens in Jetpack Compose, the hardware key, files and locking.
- **Good places to start:** [Vault.kt](core/src/main/kotlin/cardpotli/core/vault/Vault.kt) holds the cards, [BackupFile.kt](core/src/main/kotlin/cardpotli/core/backup/BackupFile.kt) is the backup format, and [AppModel.kt](app/src/main/kotlin/cardpotli/app/AppModel.kt) decides when the app is open or locked.
- **The tests try to break it.** They change every byte of a saved vault, damage backup files, make saves fail and stop the app halfway through.

## Building

You need JDK 21 and the Android SDK with platform 37.2.

```
./gradlew :core:test          # encryption, backup and card rules
./gradlew :app:assembleDebug  # an app to try out
./gradlew ktlintCheck :app:lintDebug
./gradlew :app:connectedDeviceTestAndroidTest  # needs a phone or emulator, uses an app of its own
```

Debug builds allow screenshots and install next to the real app. Use test card numbers in them, never real ones.

On Windows, double-click `CardPotli on laptop.cmd` to try the app on a virtual phone with sample cards. [docs/TESTING.md](docs/TESTING.md) explains this and how to update a real phone without losing its cards.

## Project documents

- [Every decision, with the options that were not chosen](docs/decisions.html): download the file and open it in a browser
- [How it looks and moves, and why](docs/DESIGN.md)
- [Making a release](docs/RELEASING.md)
- [Decision log](docs/DECISIONS.md)
- [Project log](docs/LOG.md)
- [Research](docs/research/)

## Contributing

Never post a real card number, CVV, recovery code or backup file in an issue, test or screenshot. Tests use published test card numbers only.

## Licence

Code is under [Apache-2.0](LICENSE). The licence does not cover the CardPotli name or logo.

CardPotli is not affiliated with any bank or card network. Their names belong to their owners.
