# CardPotli

Offline, encrypted card wallet for Android. Open source, distributed as an APK through GitHub Releases, not the Play Store.

## Start here

1. `docs/LOG.md`: what has been done and what comes next.
2. `docs/DECISIONS.md`: what is decided and why. Do not reopen a decision without new evidence; add a new entry instead of editing an old one.
3. `docs/research/`: evidence behind the decisions.

At the end of a work session, add an entry to `docs/LOG.md`.

## Rules that must not be broken

- No `INTERNET` permission, analytics, ads, crash reporting service or account system.
- No real card number, CVV, PIN or backup file in the repo, tests, logs or screenshots. Use published test card numbers only.
- No signing key, keystore password or other secret in the repo.
- Locks are enforced by encryption keys. A screen that only hides data does not count as a lock.
- The app never asks for or stores ATM or card PINs.
- Do not invent cryptography. Use the design in the decision log and reviewed libraries.
- Every new dependency needs a reason, a licence check and a size check, recorded in the decision log.
- This repo is public: keep personal details about the owner out of code, docs and commit messages.

## How to write code here

Write the smallest code that fully meets the requirement. Reuse what exists, then Kotlin and Android platform APIs, before adding a dependency or abstraction. This never applies to encryption, key handling, backup and restore, input validation, accessibility or tests: there, completeness wins.

Skills in `.claude/skills/` give advice. The decision log and the rules above win when they disagree. In particular, `testing-setup` suggests Hilt, JaCoCo and Dropshots by default; add those only if the decision log says so.
