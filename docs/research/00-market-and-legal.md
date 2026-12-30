# Market and legal findings

Checked on 2026-12-30. This is a developer's reading of public sources, not legal advice.

## Similar apps

Facts come from each app's own listing or README, so features not mentioned there may still exist.

| App | Offers | Gap |
|---|---|---|
| [Secure Card Wallet](https://play.google.com/store/apps/details?id=com.appverse.securecardwallet) | Offline, AES-256, NFC and camera scan | 5 payment cards free; NFC and backup need Pro |
| [VaultCard](https://play.google.com/store/apps/details?id=com.cardkeep.vault) | PIN or biometric, Drive sync, recovery phrase | 3 cards free; no NFC listed |
| [MCards](https://play.google.com/store/apps/details?id=online.mevinu.mcards) | PIN, CVV, auto-lock, wipe PIN | Shows ads; no NFC or backup listed |
| [Kaardd](https://play.google.com/store/apps/details?id=com.caardd.saver) | Offline encrypted storage | No NFC or backup listed |
| [CipherWallet](https://github.com/YuZaGa/CipherWallet) (MIT) | SQLCipher, Argon2id, encrypted backups | No NFC mentioned |
| [Wallet](https://github.com/sidhant947/Wallet) (AGPL-3.0) | On F-Droid, 4.4 MiB, active | No NFC mentioned |

No app found lists all of: free unlimited cards, no ads, NFC, portable encrypted backup, a second lock and both card views.

**Lesson:** a [review filed against Wallet 2.0.2](https://github.com/sidhant947/Wallet/issues/98) reports that its biometric lock only covered the screen, because the key was decrypted before authentication. It also reports no auto-lock and that one-character backup passwords were accepted. CardPotli must not repeat these. The report was not independently checked.

**Licence note:** Wallet is AGPL-3.0, so its code must not be copied into a project under a different licence.

## Legal position

| Source | What it says | Meaning here |
|---|---|---|
| [RBI card transaction Directions, 2026](https://rbi.org.in/Scripts/BS_ViewMasDirections.aspx?id=13760), section N(a) | "No entity in the card transaction / payment chain", other than issuers and networks, may store actual card data | CardPotli takes no payments. The text does not mention people keeping their own details |
| [PCI SSC FAQ 1589](https://www.pcisecuritystandards.org/faq/articles/Frequently_Asked_Question/is-the-cardholder-in-scope-for-pci-dss) | Cardholders are not in scope for PCI DSS | Storing your own card is outside the standard |
| [PCI SSC FAQ 1283](https://www.pcisecuritystandards.org/faqs/1283/) | PCI DSS applies to a developer's environment if it stores, processes or transmits card data for the consumer | The project must never receive card data |
| [PCI SSC FAQ 1574](https://www.pcisecuritystandards.org/faqs/1574/) | Service providers may not store card verification codes for consumers, even with permission | No hosted sync service, ever |
| [RBI customer liability Directions, 2026](https://www.rbi.org.in/Scripts/BS_CircularIndexDisplay.aspx?Id=13543), from 1 January 2027 | Negligence includes not taking reasonable care of "PIN, password, OTP or other details" and storing the PIN with the card. CVV is not named | Never store PINs; explain the risk of saving a CVV |
| DPDP Act 2023, section 3(c) | Does not apply to personal data processed by an individual for a personal or domestic purpose | Covers personal use. Section number taken from secondary sources |

**Not checked:** the HDFC and Axis cardholder agreements could not be opened. Users should read their own bank's rules on recording card details.
