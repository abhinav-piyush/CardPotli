# 01. Encryption and key handling

Research date: 2026-12-30. Status: recommendation, not yet reviewed by a second person, nothing built yet.

How claims are marked:

- A number in square brackets, such as [3], points to the source list at the end. Those pages, files or source code were opened for this document.
- **[measured]** means it was measured here by reading the published library files. No downloaded code was run.
- **[calculated]** means it is arithmetic shown in this document.
- **[design choice]** means it is our own decision, not something a source prescribes.
- **[unverified]** means it could not be confirmed. Do not rely on it until tested.

---

## 1. Plain-English summary

**Can a leaked backup file be made safe? Yes, if the app creates the key and a person does not.**

The encryption itself (AES-256) is not the weak point. Nobody breaks AES-256 by guessing. What attackers guess is the *password*. In the LastPass theft of 2022, criminals copied encrypted vaults. Researchers concluded that weak master passwords were then guessed over the following years, and US investigators linked a $150 million theft to it [25]. The encryption held. The passwords did not.

So the backup file will not use the app PIN or a password you make up. The app will generate a **recovery code** of 28 characters, for example in the shape `XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX`.

| What protects the file | Average cost for an attacker to open it |
|---|---|
| 6-digit PIN | about 5 minutes on one graphics card, about 4 US cents |
| 8-digit PIN | about 8 hours, about 4 US dollars |
| Typical 8-character password a person invents | about a month on one card, about $350 (assumption explained in section 4) |
| Recovery code made by the app | more than 10^31 US dollars, so not possible |

**What this means in daily use**

1. You open the app with an app PIN (6 digits minimum, 8 or more recommended).
2. At first setup the app shows the recovery code once and asks you to type it back. Write it on paper or save it in a password manager.
3. **Never keep the code in the same place as the backup file.** If the file is on Google Drive and a photo of the code is in the same Google account, the encryption protects nothing.
4. A backup is one tap. The app reads the file back and checks it before saying "done".
5. On a new phone, choose Restore, pick the file, type the code, and set a new PIN.

**What keeps the cards safe on the phone**

The PIN alone does not unlock anything. It is mixed with a secret key that lives inside the phone's security hardware and cannot be copied out. If someone copies the app's files to a computer, they do not have that key, so even a short PIN cannot be guessed there.

**What no app can promise**

- If the phone itself is taken over (malware with full control, or a rooted phone) while the app is open, the attacker can see what you see.
- A 6-digit PIN slows down a skilled attacker who has your phone *and* has broken into its system. It does not stop them for long. Estimates range from hours to a few days.
- If you lose the phone and the recovery code, the data is gone. There is no reset. That is the price of having no server.
- Encryption is not the last line of defence for money. Keep card limits, transaction alerts and card freeze switched on in the bank apps, and store CVVs only if you really need them.

**Is the original idea right?** Mostly. Four things must change. See section 2.

---

## 2. Verdict on the working hypothesis

| Hypothesis | Verdict |
|---|---|
| Random data key | **Keep**, but use two keys, one for basic data and one for full number, expiry and CVV |
| AES-256-GCM | **Keep.** Add a fresh key per file and an explicit key-commitment check |
| Argon2id over PIN combined with a Keystore/StrongBox key | **Change the wiring.** The hardware key must be used *inside* every PIN guess (HMAC). If it only wraps the result, one hardware call removes it and the PIN falls offline in minutes |
| Passphrase **or** generated code for the backup | **Generated code only** in v1. No user-invented passphrase |
| Argon2id is what protects the backup | **Wrong emphasis.** The 130 random bits protect it. Argon2id is a second layer |
| One encrypted file instead of SQLCipher | **Keep.** SQLCipher's arm64 library is 2.1 MB [measured] for tens of small records |
| Keystore is safe to depend on | **Not alone.** Keys do get lost on real phones. Add a recovery-code slot to the on-device vault |

### Recommended design at a glance

| Item | Value |
|---|---|
| Cipher | AES-256-GCM, 96-bit random nonce, 128-bit tag, platform `javax.crypto` |
| Key derivation from keys | HKDF-SHA256 (RFC 5869) |
| Key commitment | separate 32-byte HKDF output stored in the header, checked before decryption |
| Password hashing | Argon2id v1.3 (0x13), m = 65,536 KiB (64 MiB), t = 3, p = 4 |
| Unlock floor on weak phones | m = 19,456 KiB, t = 2, p = 1 |
| Backup floor | 64 MiB, t = 3, p = 4. No lower fallback |
| Hardware step | HMAC-SHA256 with a non-exportable 256-bit Keystore key, StrongBox first, TEE as fallback |
| App PIN | 6 digits minimum, 8+ or alphanumeric recommended |
| Recovery code | 130 random bits, 26 Crockford Base32 characters + 2 check characters |
| Libraries | platform `javax.crypto` + Bouncy Castle 1.87 for Argon2id, subject to a speed test |
| Minimum Android version (from the crypto side) | API 30 |

---

## 3. Cipher

### 3.1 Comparison

| | AES-256-GCM | XChaCha20-Poly1305 | AES-256-GCM-SIV |
|---|---|---|---|
| In Android without a library | Yes, API 26+ for `AES_256/GCM/NoPadding` [1] | No. Android offers only the 96-bit nonce ChaCha20-Poly1305, API 28+ [1] | Yes, API 30+ [1] |
| Works with Android Keystore keys | Yes, GCM is a supported Keystore block mode [2] | Not listed as a Keystore block mode [2] | Not listed as a Keystore block mode [2] |
| Specification | NIST SP 800-38D, being revised [3] | Expired internet draft [4] | RFC 8452, informational [5] |
| Nonce | 96-bit. Repeating one under the same key is catastrophic | 192-bit, safe to pick at random | Tolerates repeats |
| Commits to the key | No [6][7] | No [6][7] | No [8] |
| Cost in APK size | 0 | a whole extra library | 0 |

**Decision: AES-256-GCM.** It is in the platform, uses the CPU's AES instructions, and adds nothing to the APK. The one real weakness, the short nonce, is removed by the design below.

### 3.2 Nonce handling

NIST's limit with random 96-bit nonces is 2^32 encryptions per key [3]. Aegis Authenticator relies on the same argument: nobody saves a vault four billion times [9].

We go one step further. Every time a file is written:

1. generate 32 fresh random bytes (the file salt);
2. derive a one-time content key with HKDF from the data key and that salt;
3. encrypt once with that key and a random 96-bit nonce.

Each key then encrypts exactly one message, so a nonce repeat would require a 256-bit salt repeat first. This is the same idea NIST lists for its GCM revision under "key-nonce derivation" schemes such as XAES-256-GCM [3]. Bitwarden moved new accounts to XAES-GCM in November 2026 [10].

Rules for the code:

- Randomness only from `SecureRandom()` with no seed.
- For Keystore AES keys, let the Keystore create the nonce. By default it rejects a caller-supplied one [11].
- Never reuse a `Cipher` object for a second encryption.

### 3.3 Key commitment

With AES-GCM and ChaCha20-Poly1305 it is possible to build one ciphertext that opens correctly under several different keys [6][7]. For keys derived from passwords, this gives "partitioning oracle" attacks, where one crafted file tests many passwords at once [7]. RFC 9771 names password-based encryption as an application that needs key commitment [12].

**How much does it matter here? Very little in practice.** The attacker would have to get the user to try restoring crafted files again and again and see the results, and the target would be a 130-bit code. We add it anyway because it costs 32 bytes and a few lines, and because it lets the app say "wrong code" and "damaged file" as two different messages.

Method: derive two independent 32-byte values with HKDF, one for encryption and one as a commitment. Store the commitment in the header and compare it in constant time before decrypting. The AWS Encryption SDK uses the same pattern: AES-256-GCM, HKDF and a 32-byte commitment value in the message header [13].

### 3.4 Associated data

The whole header is passed to GCM as associated data, so changing any header byte makes decryption fail. This is not a theoretical concern:

- Aegis states that its slots and vault contents are authenticated but "the rest of the file is not" [9].
- A 2026 study of cloud password managers found that Bitwarden and LastPass stored key-derivation settings unauthenticated. A malicious server could cut 600,001 iterations to 2, a 300,000-fold speed-up for guessing [14].

### 3.5 Quantum computers

Not a concern for this app. The design uses no public-key cryptography, which is what quantum computers threaten. For symmetric keys, NIST says it is "quite likely" that Grover's algorithm will give little or no practical advantage, because it must run in series [15]. AES-256 is NIST's strongest reference level. Guessing the 130-bit code with Grover would still take about 2^65 Argon2id runs one after another [calculated].

---

## 4. Password hashing and cracking cost

### 4.1 Parameters

| Source | Argon2id setting |
|---|---|
| RFC 9106, first recommended | m = 2 GiB, t = 1, p = 4 [16] |
| RFC 9106, second recommended (memory-limited) | m = 64 MiB, t = 3, p = 4 [16] |
| OWASP minimums | 46 MiB/t1/p1, 19 MiB/t2/p1, 12 MiB/t3/p1, 9 MiB/t4/p1, 7 MiB/t5/p1 [17] |
| Bitwarden, new accounts | 32 MiB, t = 6, p = 4 [10] |
| **CardPotli, both uses** | **64 MiB, t = 3, p = 4** (the RFC's second option, unchanged) |

Salt: 16 bytes for unlock slots (the RFC calls 128 bits sufficient [16]), 32 bytes in the backup file because it also feeds HKDF. Output: 32 bytes, or longer for the hardware step in section 5.

**Why not more memory for the backup?** Because it adds risk and no useful protection. The recovery code already carries 130 random bits. A restore that crashes on a phone with less memory would be a disaster. Bitwarden warns about iOS autofill problems above 64 MiB for a similar reason [18].

**Why p = 4?** It matches the RFC exactly. Total work for the attacker is the same. Bouncy Castle works through the lanes one by one, so it gains nothing, but a native library could use four cores later without a file format change.

### 4.2 Calibration

[design choice]

1. Before v1, measure 64 MiB/3/4 in a **release** build on each test phone. Target: median under 1.0 s for the whole unlock, ideally about 0.5 s.
2. Ship fixed values. Do not auto-tune silently on each device, because this makes bugs hard to reproduce.
3. One fallback only: if the phone reports low RAM or the allocation fails, new unlock slots use the floor of 19 MiB/2/1.
4. Values are stored in the file. After a successful unlock, if the app's current policy is stronger than the stored values, re-wrap with the new ones. LastPass failed to do this: some old accounts stayed at 5,000 iterations or fewer for years [26].
5. New files are always written with the app's own policy. Values read from a file are never copied into a new file.

### 4.3 Cracking cost

**Assumptions**

- Guess rate: **1,703 guesses per second on one RTX 4090** for Argon2id with m = 64 MiB, t = 3, p = 1. This is hashcat's own published figure [19]. We assume p = 4 is about the same. An independent run on an NVIDIA L40S gave 1,256/s for m = 64 MiB, t = 3, p = 4 [20].
- Price: $0.43 per hour, the median RTX 4090 rental price on 2026-12-30 [21].
- Cost per guess = 0.43 / 3600 / 1703 = **$7.0 × 10^-8**.
- "Average" means half of all possibilities are tried.
- Attackers get faster. A 10-fold improvement removes 3.3 bits. Shift every row accordingly.

| Secret | Possibilities | Bits | One GPU, average | 1,000 GPUs, average | Average cost |
|---|---|---|---|---|---|
| 6-digit PIN | 10^6 | 19.9 | 4.9 minutes | 0.3 s | $0.04 |
| 8-digit PIN | 10^8 | 26.6 | 8.2 hours | 29 s | $3.50 |
| 8 characters, invented by a person* | about 10^10 | 33 | 34 days | 49 minutes | $350 |
| 8 characters, truly random (95 symbols) | 6.6 × 10^15 | 52.6 | 62,000 years | 62 years | $230 million |
| 12 characters, invented by a person* | about 10^12 | 40 | 9 years | 3.4 days | $35,000 |
| 12 characters, truly random (95 symbols) | 5.4 × 10^23 | 78.8 | 5 × 10^12 years | 5 × 10^9 years | $1.9 × 10^16 |
| 5 random diceware words | 2.8 × 10^19 | 64.6 | 2.6 × 10^8 years | 265,000 years | $1.0 × 10^12 |
| 6 random diceware words | 2.2 × 10^23 | 77.5 | 2 × 10^12 years | 2 × 10^9 years | $7.8 × 10^15 |
| 7 random diceware words | 1.7 × 10^27 | 90.5 | 1.6 × 10^16 years | 1.6 × 10^13 years | $6.0 × 10^19 |
| **Recovery code** | 2^130 | **130** | 10^28 years | 10^25 years | $5 × 10^31 |

\* The two "invented by a person" rows are **assumptions, not measurements**. People choose predictable passwords, and attackers try likely ones first. A single guess count cannot describe everyone. A password that has already leaked elsewhere falls almost at once.

Worked example for the 6-digit PIN: 1,000,000 / 1,703 = 587 s for all PINs, so 4.9 minutes on average. Cost: 500,000 × $7.0 × 10^-8 = $0.035.

**Making Argon2id ten times slower only turns 5 minutes into 50.** A short PIN can never protect a file that an attacker already holds.

### 4.4 What a passphrase would have to satisfy

If a future version offers a passphrase for backups, it must be:

- **generated by the app**, never typed in by the user;
- at least **6 words** from a 7,776-word list, picked at random (77.5 bits). EFF also recommends six words [22];
- different from the app PIN and never reused.

NIST requires at least 15 characters for passwords used as the only factor [23]. That rule is for online logins with rate limits. It is not enough for a file that can be attacked offline for years.

**Decision: v1 offers only the generated code.** One path is easier to test and leaves no weak option.

### 4.5 Recovery code format

[design choice]

- 130 bits from `SecureRandom`, written as 26 characters of Crockford Base32. That alphabet leaves out I, L, O and U, and the decoder accepts `i`/`l` as 1 and `o` as 0 [24].
- 2 check characters: the first 10 bits of SHA-256 over a fixed label and the 26 characters. This catches about 1,023 of 1,024 typing mistakes immediately, before the slow hash.
- Shown as 7 groups of 4. Hyphens, spaces and letter case are ignored on input.
- Comparable products: the 1Password Secret Key has 26 random characters, just over 128 bits [27]. Signal's cloud backup uses a 64-character recovery key [28]. Signal's local backup uses 30 digits, about 99.7 bits [29].

The code is stored in the vault, encrypted with the **sensitive** data key, so that backups are one tap and the code can be shown again after the second password. It must not be stored under the basic key, because the backup contains everything.

---

## 5. On-device vault

### 5.1 The mistake to avoid

Two designs look the same in a diagram but behave very differently on a rooted phone.

**Wrong: hardware key as an outer wrapper.**

```
stored = HW_AES( AES( KEK_from_PIN, dataKey ) )
```

The attacker asks the hardware **once** to remove the outer layer, copies the result to a computer, and guesses the PIN there. A 6-digit PIN falls in under 10 minutes (section 4.3).

**Right: hardware key inside the derivation.**

```
w   = Argon2id(PIN, salt, 64 MiB, t=3, p=4, outLen=L)
h   = HMAC-SHA256 inside Keystore (hardwareKey, w)
KEK = HKDF-SHA256(ikm = h || w[0..31], salt = slotSalt, info = "cardpotli slot v1" || slotHeader)
```

Now **every guess needs one call to the phone's security chip**. Guessing cannot move to a graphics card. This is the structure of LongSloth, a published design with a security proof: password hash, then HMAC in the secure element, then HKDF [30].

Mixing in `w[0..31]` as well is our addition. Researchers found some older chipsets where Keystore HMAC used the wrong key [31]. With the mix, the result still depends on the PIN if the hardware misbehaves.

### 5.2 Keys and slots

```
App PIN ──────► Argon2id ─► HMAC in hardware ─► KEK 1 ──► wraps DK-Basic
                                                  └─────► wraps DK-Sensitive   (only while the toggle is OFF)

Second password ► Argon2id ─► HMAC in hardware ─► KEK 2 ─► wraps DK-Sensitive  (only while the toggle is ON)

Recovery code ─► Argon2id ─► HKDF ──────────────► KEK 3 ─► wraps both keys     (no hardware needed)

DK-Basic      encrypts: nickname, bank, network, colour, last 4 digits
DK-Sensitive  encrypts: full number, expiry, CVV, name on card, notes, recovery code
```

**The toggle is real separation.** With it on, no key that the PIN can reach opens the sensitive part. When the user turns it on, the app must:

1. create a **new** DK-Sensitive and re-encrypt the sensitive part;
2. write only the wrapped copies under KEK 2 and KEK 3;
3. delete any previous vault file.

Flash storage may keep old blocks for a while, and an app cannot force them to be erased. That is why the key changes rather than only the wrapper.

Consequences to accept: adding or editing a card, and creating a backup, both need the second password when the toggle is on.

**Last 4 digits leak more than people expect.** Many card numbers start with an 8-digit bank prefix that can be worked out from bank and product. PCI rules allow keeping "first 8, any other 4" of a 16-digit number [32]. With 8 known at the front, 4 at the back and one check digit, only about **1,000** possible numbers remain [calculated]. The second password therefore protects expiry and CVV in full, but the card number only partly, for as long as the last 4 digits and the bank name are visible. This is why expiry belongs in the sensitive part.

**Vault file rules.** Each slot stores its Argon2id settings, salt, `L`, hardware security level, a commitment and the wrapped key. Wrapping uses AES-256-GCM with the slot header as associated data. A further HMAC, with a key derived from DK-Basic, covers the whole file header, so slots cannot be swapped or removed unnoticed. Limits when reading a slot: m 19,456 to 262,144 KiB, t 2 to 16, p 1 to 8, `L` 32 to 262,144 bytes.

**The recovery slot is needed because Keystore keys do get lost** (section 5.5). It also helps when a PIN or second password is forgotten. It does not weaken the copied-folder protection, because its secret has 130 bits.

### 5.3 What an attacker can do

| Situation | Result |
|---|---|
| App data folder copied, no phone | Useless. Needs a 256-bit hardware key or a 130-bit code |
| Phone stolen, locked | Protected by the phone lock, then by the app |
| Phone stolen while unlocked, not rooted | Must type PINs in the app. App-side delays apply |
| Phone rooted, app locked | Can call the hardware key directly and skip the app's delays. Speed is limited only by the chip |
| Phone rooted, app unlocked | Full access. Not preventable |
| Security chip or TEE broken by a flaw | Hardware protection is gone and the PIN falls offline. This has happened: researchers extracted hardware-protected keys from Samsung Galaxy S8 to S21 [33] |

Time to try PINs on a rooted phone, one hardware call per guess [calculated]:

| Time per call | 6 digits, average | 8 digits, average | 6 random letters/digits, average |
|---|---|---|---|
| 6.5 ms (TEE) | 54 minutes | 3.8 days | 6 years |
| 12.5 ms (StrongBox, small input) | 1.7 hours | 7 days | 11 years |
| 250 ms (StrongBox, long input) | 1.4 days | 145 days | 225 years |

The first two times come from small operations on a Pixel 8 in the KeyDroid study [34]. They were for a different operation than HMAC, so treat them as a guide to size only.

The third row uses the LongSloth idea of feeding a **long** input to a slow chip. On a Galaxy S22, 145,100 bytes were chosen for a 555 ms target [30]. In our design this only means asking Argon2id for a longer output (`L`). Its authors say plainly that short PINs remain infeasible to protect fully: a 6-digit PIN would need 52.6 minutes per unlock for a 100-year margin [30].

**Recommendation:** store `L` in the slot header. Start at 32 bytes. On StrongBox phones, pick a value once at vault creation that gives about 250 ms, with a maximum of 256 KiB, provided tests on real phones are stable. It has no useful effect on the TEE, which is too fast.

### 5.4 StrongBox or TEE

- StrongBox is a separate secure processor. It supports AES-256 and HMAC-SHA256 with keys of 8 to 64 bytes [35].
- Google says it is slower and not needed for most apps [35]. It fits here because we send it very little data. It must never encrypt the vault itself: 1 MiB took 26.4 s on a Galaxy S24 and 15.4 s on a Pixel 8, while the TEE needed 0.06 s and 0.41 s [34].
- **Samsung:** Knox Vault is in select devices from the Galaxy S21 and provides StrongBox [36]. The KeyDroid study used StrongBox on a Galaxy S24 [34]. The Galaxy A15 and A35 have no StrongBox [34].
- **OPPO:** no reliable statement about StrongBox on the Find X9 was found. **[unverified]** Test on the device with `FEATURE_STRONGBOX_KEYSTORE`.
- In a large field study only 8.7% of premium devices had StrongBox, so the TEE path is the normal case and must be tested as carefully [31].

Creation steps:

1. If the feature exists, try StrongBox. On any failure, delete the entry and try again without it.
2. Self-test: run the HMAC twice on the same input. Both results must match and be exactly 32 bytes.
3. Read `KeyInfo.getSecurityLevel()` and store it. If the key is software-only, warn the user and require a long alphanumeric password instead of a PIN.

### 5.5 Known Keystore problems and recovery

| Evidence | Lesson |
|---|---|
| Field study: "invalid key blob" failures on some chipsets with API 26 to 29, median failure rates above 80% for signing and HMAC on those devices, apparently fixed from API 30 [31] | Set the minimum version to API 30 |
| Same study: overall cipher failures below 0.001% on healthy devices [31] | Rare, but not zero |
| Proton: the Keystore is unstable or unusable on less than 1% of Android devices, due to manufacturer flaws [37] | Always have a way out |
| Developers on Samsung's forum report missing or invalid keys after security updates. Seen only as search excerpts, no official confirmation [38] | Treat key loss as normal |
| Signal retries key loading once before giving up [39] | Retry transient errors |
| Aegis notes that some devices throw a plain `InvalidKeyException` instead of the documented one [40] | Catch broadly |
| `setUnlockedDeviceRequired` on Android 12 to 14: keys deleted when the lock screen was removed, and unusable after some face unlocks. Fixed in Android 15 [11] | Enable only on API 35+ |

Recovery logic:

1. On API 33+, check `KeyStoreException.isTransientFailure()` and `getRetryPolicy()` [41].
2. Transient error: retry up to 3 times with a short delay, then ask the user to restart the phone. **Never delete anything.**
3. Permanent error or missing key: explain it, ask for the recovery code, open the recovery slot, create a new hardware key and set a new PIN.
4. A Keystore error must never count as a wrong PIN and must never trigger a wipe.

### 5.6 Keystore flags

| Flag | Decision | Reason |
|---|---|---|
| `setUserAuthenticationRequired(true)` on the PIN key | **No** | It ties the key to the phone lock, which the product wants kept separate. The key is also destroyed for good if the user removes the screen lock [11] |
| The same flag on a later fingerprint key | **Yes**, strong biometrics, authentication for every use | A separate slot. It is destroyed when a new fingerprint is added, which is wanted. The PIN slot remains [11] |
| `setUnlockedDeviceRequired(true)` | **Yes on API 35+ only** | The key cannot be used while the phone is locked. It is enforced by the Keystore service, not the chip: that key layer is wiped from memory at lock [42], and hardware enforcement is officially deprecated [43] |
| `setMaxUsageCount(n)` as a hardware attempt counter | **No** | Attractive idea, but the KeyMint specification says no TEE is expected to enforce a count above 1 in hardware [43] |

### 5.7 Wrong attempts and wiping

Android's own lock screen is throttled by hardware [36][44]. **Apps get no such counter for their own PIN.** App-side limits stop a person tapping the screen. They do not stop someone with root.

[design choice]

- Write the failure counter to disk **before** checking the PIN, so that killing the app does not give a free attempt.
- Attempts 1 to 4 are free, then 30 s, 1 min, 5 min, 15 min, and 60 min for each one after that.
- Measure time with `elapsedRealtime` plus the boot count, not the wall clock, which the user can change.
- Optional wipe after 10 failures. **Off by default**, and only offered once a verified backup exists. A child or a prankster could otherwise destroy the data.
- Wiping deletes the hardware keys first, then the files. Deleting the key is what matters, since old file copies become unreadable without it or the recovery code.

### 5.8 A lock for one card

Added in version 0.2 (D040). [design choice, built from the parts in sections 3 and 4]

A card can have its own PIN or password. Its details are then encrypted twice: first with a key made from that secret, then like every other record with the vault's record key.

```
header = lock type (1) || p (1) || 0 (2) || m in KiB (4) || t (4) || salt (32)
key    = Argon2id(secret, salt, m = 64 MiB, t = 3, p = 4, 32 bytes)
locked = header || SealedBox(key, purpose "card", associated data = header, details of the card)
```

`SealedBox` is the same construction as for the vault: HKDF-SHA256 with a key commitment, then AES-256-GCM.

- **Every new lock has a new salt.** Saving the card again keeps that salt, but the box around the details gets new random values every time.
- **No hardware key takes part.** The card has to open after a restore on another phone, where the hardware key of the old phone does not exist. Against someone with the phone in hand, the vault and its hardware key are still around it.
- **What is left if the vault is open to an attacker,** because the PIN or the recovery code is known: Argon2id alone. By section 4.3 a 6-digit PIN then lasts about five minutes on one graphics card, an 8-digit PIN hours, and a good password years. This is why the app recommends a password for a valuable card.
- **What stays readable with the app PIN:** bank, nickname, network, category and last four digits, because the list needs them. The expiry date is hidden as well.
- **Before a lock is saved,** the card is opened once with it. A lock that cannot be opened would cost the user the card.
- **Wrong tries** are counted for each card in a file of its own, before the check, with the waits of section 5.7.
- **Versions:** The vault file has version 2 as soon as one card is locked, and version 1 otherwise. An older app refuses version 2 instead of failing on one card.
- **Old backups** made before the lock still hold the card without it. The app says so.

---

## 6. What comparable products do

| Product | How it works | Lesson for CardPotli |
|---|---|---|
| **Aegis** | AES-256-GCM, random master key, slots like LUKS, scrypt N = 2^15. Its documentation says a higher scrypt cost would run out of memory on most devices. The file outside the slots and contents is not authenticated [9] | Copy the slot idea and the public format document. Authenticate the whole header |
| **KeePass KDBX 4** | Argon2 parameters in the header, SHA-256 and HMAC-SHA-256 over the header, major/minor version rule [45] | Copy the version rule and header authentication |
| **KeePassXC** | Publishes its security reviews: one in 2023, and a French ANSSI certification in November 2025 [46] | Being reviewable matters |
| **Bitwarden** | Accounts from November 2026: Argon2id 32 MiB/6/4 and XAES-GCM [10]. PIN unlock carries a clear warning that it can weaken local protection, and logs out after 5 failures [47] | Same direction as our design. Warn honestly about PINs |
| **1Password** | Password **plus** a 128-bit Secret Key, so stolen server data cannot be cracked by password guessing [27][48]. PBKDF2 with 650,000 iterations; estimates $30 to $40 per 2^32 guesses [27] | The strongest argument for a machine-made code |
| **Signal** | Backups are locked with an app-generated key. Losing it means losing the backup [28]. The local format uses only 250,000 rounds of SHA-512 [29] | With enough random bits, the slow hash hardly matters |

**Failures worth learning from**

- **LastPass, 2022.** Encrypted vaults were stolen and cracked offline over years. Low iteration counts on old accounts were never raised, and some data was not encrypted at all [25][26]. *Encrypt everything, upgrade old settings, assume the file is already stolen.*
- **Cloud password managers, 2026.** 12 attacks on Bitwarden, 7 on LastPass, 6 on Dashlane and 6 on 1Password when the server is hostile [49]. Causes included unauthenticated settings and old formats kept for compatibility [14]. *Authenticate settings, do not carry legacy modes.*
- **Bouncy Castle, CVE-2026-59648.** Its OpenPGP code accepted any Argon2 memory and pass count written in a file, fixed in 1.85 [50]. *Exactly the malicious-file problem in section 8.3.*
- **KeePass, CVE-2023-32784.** The master password could be recovered from a memory dump, even when locked [51]. *Text fields leave traces. See section 9.*

---

## 7. Libraries

Versions come from Maven Central and Google Maven on 2026-12-30. Page alignment and sizes were **[measured]** from the published files.

| Library | Licence | Latest, date | State | 16 KB pages | Size | Verdict |
|---|---|---|---|---|---|---|
| Platform `javax.crypto` | part of Android | – | maintained by Google | not affected | 0 | **Use** |
| **Bouncy Castle** `bcprov-jdk18on` | MIT | 1.87, Nov 2026 | very active | not affected, pure Java | see below | **Use for Argon2id** |
| argon2kt | MIT | 1.6.0, Sep 2024 | active repository, no release for two years, one maintainer | 64-bit libraries aligned; the x86_64 build fails Google's additional RELRO rule | arm64: 244 KB raw | **Fallback** if Bouncy Castle is too slow |
| Google Tink | Apache-2.0 | 1.24.0, Oct 2026 | very active | not affected | 3.5 MB jar, including 1 MB of bundled protobuf | No. No Argon2 classes in the jar, and we need only one cipher |
| lazysodium | MPL-2.0 | 5.2.0, May 2025 | quiet since May 2025 | aligned | arm64: 333 KB plus JNA at 177 KB | No, too large for one function |
| Signal's argon2 | GPL-3.0 | 13.1, Jan 2020 | **archived** | 32-bit and x86_64 builds not aligned | arm64: 39 KB | No |
| SQLCipher | not checked | 4.22.0, Dec 2026 | active | aligned | arm64: 2.1 MB | No, a database is not needed |
| `androidx.security-crypto` | Apache-2.0 [unverified] | 1.1.0 | **deprecated**; Google points to direct Keystore use [52] | – | – | No |

### Why Bouncy Castle

- **No native code.** No 16 KB page problem, no separate file per processor type, and the same code runs in ordinary desktop unit tests.
- **Speed is not critical in this design.** A slower Argon2id would normally help the attacker, but the PIN relies on the hardware and the backup relies on 130 random bits.
- Native libraries are normally stored uncompressed inside an APK. One APK with all four processor types would carry about 890 KB of argon2kt [calculated].

**Two open risks, to be settled by a test before the choice is final:**

1. **Speed is unknown.** No published benchmark of Bouncy Castle's Argon2id on Android was found. **[unverified]** Rule: if the median for 64 MiB/3/4 is above 1.0 s on a target phone in a release build, switch to argon2kt. The output is identical, so files do not change.
2. **Size is a range.** Argon2, HKDF and what they need add up to 53 KB compressed at best and 376 KB at worst **[measured]** from the class dependencies. The uncertainty comes from one shared class (`CryptoServicesRegistrar`) that pulls in unrelated code. Check the real number in a shrunk release build.

Bouncy Castle also uses 64 MiB of the app's Java heap. Handle `OutOfMemoryError` and free images before unlocking.

Notes if argon2kt is needed: version 1.6.0 pulls in `appcompat` and `core-ktx` at runtime, so exclude them if unused. Its native code allocates the result buffers and never frees them, so overwrite the result after use.

HKDF is about 20 lines over the platform's `HmacSHA256`. Write it, test it with the RFC 5869 vectors, or use Bouncy Castle's `HKDFBytesGenerator`.

Pin versions and turn on Gradle dependency verification with checksums.

---

## 8. Backup file format, version 1

### 8.1 Layout

All numbers are big-endian and unsigned. Extension: `.cardpotli`.

| Offset | Bytes | Field | Allowed in v1 |
|---|---|---|---|
| 0 | 8 | magic `CRDPOTLI` | exact |
| 8 | 1 | major version | 1 |
| 9 | 1 | minor version | any |
| 10 | 2 | header length | 104 |
| 12 | 1 | password hash | 1 = Argon2id v1.3 |
| 13 | 1 | encryption suite | 1 = AES-256-GCM + HKDF-SHA256 with commitment |
| 14 | 1 | secret type | 1 = generated recovery code (2 reserved for generated words) |
| 15 | 1 | p | 1 to 8 |
| 16 | 4 | m in KiB | 65,536 to 262,144 |
| 20 | 4 | t | 3 to 16 |
| 24 | 32 | salt | random |
| 56 | 12 | nonce | random |
| 68 | 4 | ciphertext length including tag | 4,112 to 4 MiB |
| 72 | 32 | key commitment | – |
| 104 | n | ciphertext and 16-byte tag | must end exactly at end of file |

```
secret = the 26 code characters, upper case ASCII, no hyphens, without check characters
mk     = Argon2id(secret, salt, m, t, p, 32 bytes, version 0x13)
prk    = HKDF-Extract(salt, mk)
kEnc   = HKDF-Expand(prk, "cardpotli/backup/v1/enc"    || 0x00 || header[0..71], 32)
kCom   = HKDF-Expand(prk, "cardpotli/backup/v1/commit" || 0x00 || header[0..71], 32)
data   = AES-256-GCM(kEnc, nonce, aad = header[0..103], padded payload)
```

The payload is a 4-byte length, UTF-8 JSON with its own `schemaVersion`, then zero bytes up to a multiple of 4 KiB. Padding hides how many cards are stored. Compression is not used: it saves nothing useful and would add a "zip bomb" risk.

A new salt for every backup means a new key for every backup. The on-device keys are never placed in the file.

### 8.2 Versions

- Unknown **major** version: refuse, and say "This backup was made by a newer version of CardPotli".
- Unknown **minor** version: read it. KDBX uses the same rule [45].
- Unknown JSON fields: keep them if possible, never crash.
- The app must be able to read every version it ever released. Keep one sample file per version in the repository with a published test code, and restore it in every automated build.
- **Cards with their own lock** travel as they are, still locked, next to their bank, nickname, network and last four digits. The payload then has `schemaVersion` 2, otherwise 1. The bytes around it do not change, so the file stays at major version 1. `tools/open_backup.py` asks for the secret of each locked card.
- Publish this format and a small stand-alone Python decryption script, as Aegis does [9]. Users can then recover their data even if the app disappears.

### 8.3 Handling hostile files

Treat every opened file as made by an attacker.

1. Stop reading after 4 MiB + 104 bytes. Do not trust the size reported by the file provider.
2. Check magic, versions, header length and **all bounds before running Argon2id**. Otherwise a file claiming 2 GiB of memory would crash the app.
3. Check the commitment in constant time, then decrypt. Never use any byte before the GCM tag is verified: call `doFinal` once, no streaming.
4. Only then parse the JSON, with limits: at most 500 cards, 200 characters per normal field, 4,000 per note.
5. No Java serialization anywhere.
6. Show a preview ("23 cards, created on ...") and ask before replacing existing data. Write the new vault completely before removing the old one.
7. After restore, create a **new** hardware key, new data keys and new slots. Keep or replace the recovery code by the user's choice.

A valid file does not prove who made it, only that they knew the code. Someone with an old copy can also offer it as the newest one, so always show the creation date.

### 8.4 Writing safely

**On-device vault:** use `AtomicFile`. It writes a new file, syncs it to disk, then renames it [53]. It has no locking, so use one writer thread. Keep one previous copy, except after turning on the second password.

**Backup to a user-chosen place:**

1. Build the whole file in memory and decrypt it there as a first check.
2. Create a **new** file with a date in its name. Do not overwrite the previous backup. If overwriting is unavoidable, open with mode `"wt"`, because `"w"` may not shorten an existing file with some providers [54].
3. Write, flush, close.
4. **Open it again through the system, read it back, compare it byte by byte, and decrypt it with the code.** Only then record the backup as good.
5. Say what was proven: "Saved and checked on this phone. Your cloud app may still be uploading it." An offline app cannot confirm the upload.

**Android's own backup must be off.** `allowBackup="false"` is not enough: on some manufacturers' phones, device-to-device transfer still copies app data [55]. Also exclude everything in `dataExtractionRules`, for both cloud backup and device transfer. Copied files would be unreadable without the hardware key, and would look like a broken app to the user.

### 8.5 Tests

- **Known answers:** Argon2id from RFC 9106 section 5.3 (32 KiB, t = 3, p = 4, tag starting `0d640df5 8d78766c`) [16], HKDF from RFC 5869, AES-GCM from the Wycheproof project **[unverified, not opened]**.
- **A golden backup file** with fixed salt, nonce and code, checked byte by byte.
- **Cross-check** with the Python script, which must use a different Argon2 implementation.
- **Tampering:** flip every single byte of a small file, one at a time. All must fail cleanly.
- **Bounds:** m, t and p set to zero, to one outside each limit, and to the maximum value. Truncated files at every length. Extra bytes at the end.
- **On real phones:** key lost, StrongBox missing, app killed during save, storage full, memory exhausted.

---

## 9. Secrets in memory

The Java/Kotlin runtime does not let an app erase everything reliably. OWASP removed its memory tests from the MASTG and says in-place destruction is rare and cannot remove other copies on the heap. It adds that reading app memory normally needs root anyway [56].

What helps:

- PIN pad built from buttons that fill a `ByteArray`. No text field and no keyboard app involved.
- Overwrite byte arrays for PIN, Argon2 output, KEKs and data keys as soon as possible.
- Keep only the basic data key while the app is open. Decrypt the sensitive part for one card, show it, and drop it after a short time.
- Lock when the app goes to the background, after a timeout, and when the screen turns off.

What does not work, stated honestly:

- `String` cannot be erased, and card numbers must become text to be shown or typed. Text fields keep copies until garbage collection [56].
- `SecretKeySpec` has no working `destroy()`, and `getEncoded()` returns a copy [56]. Prefer to create it late and drop it early.
- The garbage collector may move data and leave old copies behind.

So the goal is a short exposure time, not zero.

---

## 10. Threat model

| Threat | Protected? | Why |
|---|---|---|
| Backup file leaked from cloud storage | **Yes** | 130-bit random code. Offline guessing is infeasible |
| Backup file **and** recovery code found together | **No** | They hold the key. User education and wording in the app |
| The same, for a card with its own lock | **With a good password** | Only that password opens it. A 6-digit PIN lasts minutes (section 5.8) |
| Someone uses the app while it is open | **For cards with their own lock** | They ask every time. For the others, the second password helps until it was typed |
| Attacker reads the source code | **Yes** | Nothing depends on secrecy of the design |
| Old backup copies after changing the code | **No** | Old files still open with the old code. If the code leaks, replace the cards |
| App data folder copied without the phone | **Yes** | Needs the hardware key or the 130-bit code |
| Stolen phone, locked | **Mostly** | Phone lock, then app PIN. On Android 15+ the key is also blocked while locked |
| Stolen phone, unlocked, thief guesses the PIN | **Mostly** | App-side delays. Weak PINs such as 123456 or a birthday should be refused |
| Someone watched the PIN being typed | **Partly** | The second password protects expiry and CVV. The number is partly guessable from bank name and last 4 |
| Rooted or exploited phone, app locked | **Partly** | One chip call per guess. 6 digits last hours to days, a long password lasts years |
| Rooted phone or strong malware, app open | **No** | It can read the screen and memory |
| Flaw in the phone's TEE or secure element | **Partly** | The PIN falls offline. A long password still holds |
| Malicious file given to Restore | **Yes** | Bounds, authentication and size limits |
| Older or altered backup offered as current | **Partly** | Alteration is detected. An old genuine file is not, so its date is shown |
| Keystore key lost after an update | **Yes**, if the user has the code | Recovery slot |
| Phone and code both lost | **No** | No server and no reset, by design |
| Fake CardPotli APK shared by someone | **Partly** | Publish the signing certificate fingerprint and checksums. Android blocks updates with a different signature [unverified here] |
| Malicious or changed dependency | **Partly** | Few dependencies, pinned checksums, no INTERNET permission. Check in every build that no library adds that permission |
| Screenshots, screen sharing, clipboard | **Outside this document** | Needs screenshot blocking and sensitive clipboard marking. See the UI and platform research |
| Card misuse from a merchant or bank leak | **No** | Unrelated to this app. Use limits and alerts |
| Future quantum computer | **Yes** | Symmetric cryptography only, 256-bit keys |

---

## 11. Open questions

1. **Bouncy Castle speed** on target phones, release build, 64 MiB/3/4. Decides the library.
2. **Real APK size** added by Bouncy Castle after shrinking.
3. **OPPO:** is StrongBox present, and how fast is HMAC on StrongBox and TEE? Same measurement on Samsung.
4. **Long hardware input (`L`)**: is it stable over thousands of calls? If not, stay at 32 bytes.
5. **CVV storage:** recommended to be off by default with a clear explanation. Product decision.
6. **Last 4 digits when the second password is on:** offer a stricter mode that hides them?
7. **Second password strength:** the security gain is small if it is another 4-digit PIN. Recommend at least 6 characters, letters and digits.
8. **Independent review.** The parts are standard, but the way they are combined in section 5.1 and 8.1 is ours. Ask an experienced reviewer before recommending the app for real cards. Use expiring or blocked cards until then.
9. **Not checked:** whether deleting an app always removes its Keystore keys on every manufacturer's phone, and what the full text of the partly blocked sources says (Samsung forum threads, the Specops cracking study).

---

## 12. Sources

Opened on 2026-12-30 unless noted.

1. Android `Cipher` reference, supported transformations. https://developer.android.com/reference/javax/crypto/Cipher
2. Android `KeyGenParameterSpec.Builder.setBlockModes` (ECB, CBC, CTR, GCM). https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder
3. NIST SP 800-38D Rev. 1, pre-draft calls for comments, January 2025 and June 2026. https://csrc.nist.gov/pubs/sp/800/38/d/r1/iprd (search excerpt) and https://csrc.nist.gov/pubs/sp/800/38/d/r1/2prd (opened)
4. XChaCha draft, expired. https://datatracker.ietf.org/doc/html/draft-irtf-cfrg-xchacha-03
5. RFC 8452, AES-GCM-SIV. https://www.rfc-editor.org/rfc/rfc8452.txt
6. libsodium, AEAD robustness. https://doc.libsodium.org/secret-key_cryptography/aead
7. Len, Grubbs, Ristenpart, Partitioning Oracle Attacks, USENIX Security 2021 (abstract). https://www.usenix.org/conference/usenixsecurity21/presentation/len
8. IETF CFRG slides on committing AEAD, naming GCM-SIV (search excerpt). https://datatracker.ietf.org/meeting/110/materials/slides-110-cfrg-caead-00.pdf
9. Aegis vault design. https://github.com/beemdevelopment/Aegis/blob/master/docs/vault.md
10. Bitwarden security white paper. https://bitwarden.com/help/bitwarden-security-white-paper/
11. Android `KeyGenParameterSpec.Builder`: randomized encryption, user authentication, unlocked device, biometric invalidation. Same page as 2.
12. RFC 9771, properties of AEAD algorithms, section 4.3.3. https://www.rfc-editor.org/rfc/rfc9771.txt
13. AWS Encryption SDK algorithm suites. https://docs.aws.amazon.com/encryption-sdk/latest/developer-guide/algorithms-reference.html
14. Scarlata, Torrisi, Backendal, Paterson, USENIX Security 2026, attacks BW07 and LP04. https://www.usenix.org/system/files/usenixsecurity26-scarlata.pdf
15. NIST post-quantum FAQ. https://csrc.nist.gov/projects/post-quantum-cryptography/faqs
16. RFC 9106, Argon2. https://www.rfc-editor.org/rfc/rfc9106.html
17. OWASP Password Storage Cheat Sheet. https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html
18. Bitwarden KDF settings. https://bitwarden.com/help/kdf-algorithms/
19. hashcat 7.0.0 release notes, section 2.2. https://github.com/hashcat/hashcat/blob/v7.0.0/docs/releases_notes_v7.0.0.md
20. Community hashcat benchmark on L40S, October 2025. https://gist.github.com/mimi89999/c4230180104de3de4c441953fee22ea3
21. RTX 4090 rental prices. https://getdeploying.com/gpus/nvidia-rtx-4090
22. EFF word lists. https://www.eff.org/deeplinks/2016/07/new-wordlists-random-passphrases
23. NIST SP 800-63B-4. https://pages.nist.gov/800-63-4/sp800-63b.html
24. Crockford Base32. https://www.crockford.com/base32.html
25. Krebs on Security, March 2025. https://krebsonsecurity.com/2025/03/feds-link-150m-cyberheist-to-2022-lastpass-hacks/
26. Krebs on Security, September 2023. https://krebsonsecurity.com/2023/09/experts-fear-crooks-are-cracking-keys-stolen-in-lastpass-breach/
27. 1Password security design, release 0.5.3. https://agilebits.github.io/security-design/1Password_Security_Design.pdf
28. Signal, secure backups. https://signal.org/blog/introducing-secure-backups/
29. Signal Android source, `BackupUtil.java` and `FullBackupBase.java`. https://github.com/signalapp/Signal-Android
30. Hugenroth et al., Sloth, PoPETs 2024(4). https://petsymposium.org/popets/2024/popets-2024-0123.pdf
31. DroidCCT, Android Keystore field study, 2026. https://arxiv.org/html/2601.11745v1
32. PCI SSC FAQ 1091 and 8-digit BIN slides (search excerpts). https://www.pcisecuritystandards.org/faqs/1091/
33. Shakevsky, Ronen, Wool, Samsung TrustZone Keymaster flaws (abstract). https://eprint.iacr.org/2022/208
34. KeyDroid, key storage performance, 2025. https://arxiv.org/html/2507.07927v1
35. Android Keystore guide. https://developer.android.com/privacy-and-security/keystore
36. Samsung Knox Vault. https://docs.samsungknox.com/admin/fundamentals/whitepaper/samsung-knox-mobile-security/system-security/knox-vault/
37. Proton, Android Keystore issues. https://proton.me/support/android-keystore-issues
38. Samsung developer forum threads (search excerpts only, pages did not load). https://forum.developer.samsung.com/t/unrecoverablekeyexception-after-software-or-security-updates/5917
39. Signal `KeyStoreHelper.java`. https://github.com/signalapp/Signal-Android/blob/main/core/util/src/main/java/org/signal/core/util/crypto/KeyStoreHelper.java
40. Aegis `KeyStoreHandle.java`. https://github.com/beemdevelopment/Aegis/blob/master/app/src/main/java/com/beemdevelopment/aegis/crypto/KeyStoreHandle.java
41. Android `KeyStoreException`. https://developer.android.com/reference/android/security/KeyStoreException
42. Android Keystore2 source, `super_key.rs`. https://android.googlesource.com/platform/system/security/+/refs/heads/main/keystore2/src/super_key.rs
43. KeyMint `Tag.aidl`, `USAGE_COUNT_LIMIT` and `UNLOCKED_DEVICE_REQUIRED`. https://android.googlesource.com/platform/hardware/interfaces/+/refs/heads/main/security/keymint/aidl/android/hardware/security/keymint/Tag.aidl
44. Android Gatekeeper. https://source.android.com/docs/security/features/authentication/gatekeeper
45. KeePass KDBX 4 format. https://keepass.info/help/kb/kdbx.html
46. KeePassXC audits. https://keepassxc.org/audits/
47. Bitwarden PIN unlock. https://bitwarden.com/help/unlock-with-pin/
48. 1Password Secret Key. https://support.1password.com/secret-key-security/
49. Zero Knowledge (About) Encryption, full version (abstract). https://eprint.iacr.org/2026/058
50. CVE-2026-59648. https://osv.dev/vulnerability/CVE-2026-59648
51. CVE-2023-32784 (search excerpt). https://nvd.nist.gov/vuln/detail/cve-2023-32784
52. AndroidX Security release notes. https://developer.android.com/jetpack/androidx/releases/security
53. Android `AtomicFile`. https://developer.android.com/reference/android/util/AtomicFile
54. Android `ContentResolver`, file modes. https://developer.android.com/reference/android/content/ContentResolver
55. Android Auto Backup. https://developer.android.com/identity/data/autobackup
56. OWASP MASTG-KNOW-0051, Process Memory. https://mas.owasp.org/MASTG/knowledge/android/MASVS-STORAGE/MASTG-KNOW-0051/

Also used: 16 KB page rules, https://developer.android.com/guide/practices/page-sizes. Library versions from https://repo1.maven.org/maven2/ and https://dl.google.com/dl/android/maven2/. argon2kt source, https://github.com/lambdapioneer/argon2kt. RFC 5869 (HKDF), https://www.rfc-editor.org/rfc/rfc5869.txt.
