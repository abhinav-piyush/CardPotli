# Claude Code skills and plugins: what to use

Checked on 2026-12-30. Nothing described here was installed, enabled or run. Repositories were cloned and read only.

## Recommendation

Copy five skills into `.claude/skills/` at pinned commits, and install no third-party plugin.

| Skill | From | Why it earns its place |
|---|---|---|
| `testing-setup` | Google | Current test, screenshot and Gradle setup, which changes faster than model training |
| `edge-to-edge` | Google | Insets, keyboard and system bar handling, needed on every screen |
| `r8-analyzer` | Google | Finds keep rules that make the APK bigger; reports only |
| `android-cli` | Google | Lets the agent run emulators, install builds, take screenshots and read APK sizes |
| `frontend-design` | Anthropic | Pushes for a distinctive look, restraint and clear UI wording |

Why copies and not plugins:

- **Reviewable:** the files are in this repo, so any change shows up in a diff. Nothing updates by itself.
- **No background code:** none of the five has hooks or MCP servers. The only scripts are the two Python files in `r8-analyzer`, which run only when that skill is used.
- **Cheaper:** the five descriptions total about 1,900 characters, roughly 500 tokens per session. Google's full plugin lists 46 skills at about 28,000 characters, roughly 7,000 tokens. Individual skills inside a marketplace plugin [cannot be switched off](https://code.claude.com/docs/en/skills.md) with `skillOverrides`.

**No skill here should decide how CardPotli encrypts data.** None of Google's 46 skills covers Keystore or app-level encryption. Several community skills still require `EncryptedSharedPreferences`, although Google has [deprecated all `security-crypto` APIs](https://developer.android.com/jetpack/androidx/releases/security) in favour of platform APIs and direct use of Android Keystore. Use the project's encryption research and primary sources.

## Install commands

Run in Git Bash from the repo root. These exact commands were rehearsed in a scratch folder and produced 21 files, about 257 KB including licences.

```bash
SRC="$(mktemp -d)"
git clone --quiet --depth 1 --branch v1.0.29 -c core.longpaths=true https://github.com/android/skills "$SRC/google"
git init --quiet "$SRC/anthropic"
git -C "$SRC/anthropic" fetch --quiet --depth 1 https://github.com/anthropics/claude-plugins-official c9308d8f85c0dd11919e9c9620743e5246980241
git -C "$SRC/anthropic" checkout --quiet FETCH_HEAD

git -C "$SRC/google" rev-parse HEAD      # must print c3391a1fd07434c7d4e4b34838cbca26e5f569d0
git -C "$SRC/anthropic" rev-parse HEAD   # must print c9308d8f85c0dd11919e9c9620743e5246980241

mkdir -p .claude/skills
for s in testing/testing-setup system/edge-to-edge performance/r8-analyzer devtools/android-cli; do
  cp -r "$SRC/google/$s" .claude/skills/
  cp "$SRC/google/LICENSE.txt" ".claude/skills/$(basename "$s")/LICENSE.txt"
done
cp -r "$SRC/anthropic/plugins/frontend-design/skills/frontend-design" .claude/skills/
```

`core.longpaths` is set for that clone only. Without it, one test checkout in a deep Windows folder failed because of long paths.

Both sources are Apache-2.0. Keep the licence files, and note any edit made to a copied file.

### Plugin form, if preferred

| Goal | Command |
|---|---|
| Add Google's marketplace, pinned to a tag | `/plugin marketplace add android/skills#v1.0.29` |
| Install all 46 Google skills | `/plugin install android-skills@android-skills` |
| Install the design skill | `/plugin install frontend-design@claude-plugins-official` |
| Record a plugin in this repo | `claude plugin install <plugin>@<marketplace> --scope project` |

- The full `/plugin install name@marketplace` form installs for the user, not the project, and does so [without a confirmation](https://code.claude.com/docs/en/discover-plugins.md) on recent versions.
- Project scope writes `enabledPlugins` to `.claude/settings.json`. Each person who clones the repo must still install the plugin.
- `extraKnownMarketplaces` in the same file can [register a marketplace](https://code.claude.com/docs/en/settings-reference.md) for others, after they accept the workspace trust prompt.
- Anthropic's marketplace updates automatically by default. Third-party ones do not.
- Google also documents `android skills add r8-analyzer --project=.`, which needs Android CLI. Where that writes for Claude Code was not verified.

## Rules to apply when using them

- **`testing-setup` adds more than this app needs.** It installs Hilt when there is no dependency injection, adds JaCoCo, lists Dropshots by default, and asks for screenshots at nine window sizes. It also offers to create `docs/testing.md` and `AGENTS.md`. Every added library still needs an entry in the decision log.
- **`android-cli` needs a separate download from Google.** The skill tells the agent to install the CLI itself if it is missing, so decide on that first. The CLI [collects usage data by default](https://developer.android.com/tools/agents/android-cli): command and option names, and anonymised stack traces. Put `--no-metrics` in `%USERPROFILE%\.androidrc` before first use.
- **Use only published test card numbers on any device the agent drives.** `android layout` and screenshots copy everything on screen into the session. Screens protected by `FLAG_SECURE` should come out blank, so UI checks may need a debug-only switch. That was not tested.
- **`r8-analyzer` needs Python and `protobuf`.** Its script reads a local R8 report and makes no network calls. It needs AGP 9.3 or later, or a temporary change to `settings.gradle` that it restores. It writes to `tmp/`, which `.gitignore` does not cover yet.
- **`frontend-design` is written mainly for the web.** Ignore its CSS and hero advice. Material 3 accessibility, contrast and touch target rules win over visual risk.

## Ponytail

[DietrichGebert/ponytail](https://github.com/DietrichGebert/ponytail), v5.4.0, commit `c01848810e995f356b91dfcf5d1d24fa8c5dda67` (2026-12-14). MIT, 222,484 stars, one maintainer, first published 2026-06-12.

**Verdict: skip the plugin.** Use the short rules below instead.

**What it does.** A 3.5 KB prompt tells the agent to write the least code that works: reuse first, then the standard library, then platform features, then existing dependencies. Six more skills cover review and related tasks.

**What its hooks do.** Nothing malicious was found, but the plugin does far more than supply a prompt:

| Part | Behaviour |
|---|---|
| Session start hook | Adds the rules and a code map of up to 2,000 characters. Writes state files and a status line script to `~/.claude`. Asks Claude to offer a status line that runs PowerShell with `-ExecutionPolicy Bypass` |
| Subagent hook | Adds the rules to every subagent, including security reviewers |
| Prompt hook | Runs on every message to look for `/ponytail` commands |
| "Band" module | Watches prompts and tool calls, reads session transcripts, runs `git grep`, and keeps a per-project ledger in `~/.config/ponytail`. On by default |
| Network | One optional webhook, empty by default. No other outbound call was found |

These always-on hooks are not acceptable for this project. They run third-party code on every prompt, record work outside the repo, and come from one maintainer with no published security policy. The benefit is small: the Kotlin code map misses `data class`, `object` and `fun`.

**Does it conflict with "cut no corners"?** Partly.

- **Security: no direct conflict.** The prompt says never to cut validation, data-loss handling, security or accessibility.
- **Tests: yes.** It asks for "one small test or an assert-based self-check". Encryption and backup need known-answer, wrong-password, tampering, truncation, round-trip and old-format tests.
- **Backup format: possibly.** Its advice against code "for later" could discourage a version field, which must exist from the first release.

**Its own benchmark** covers 39 Python, JavaScript and React tasks. It reports 53% fewer lines and 26% lower cost, with hidden checks at 87 of 90 against 86 of 90 without it. Tests existed more often (98% against 68%), but those tests caught fewer injected bugs (69% against 77%). There were no Android or cryptography tasks, and one search found no independent audit.

**Suggested text for `CLAUDE.md`:**

> Write the smallest code that fully meets the requirement. Reuse what exists, then Kotlin and Android platform APIs, before adding a dependency or abstraction. This never applies to encryption, key handling, backup and restore, input validation, accessibility or tests: there, completeness wins. Backup files carry a format version from the first release.

Claude Code's built-in `/simplify` and `/code-review` cover lean-code review on request.

## Optional, for later

| Candidate | Use it for | Cautions |
|---|---|---|
| [chrisbanes/skills](https://github.com/chrisbanes/skills) | `compose-state-and-effects`, `compose-component-design`, `compose-ui-testing-patterns` (27 KB together). Add if Compose reviews show repeated mistakes | Copy only these. Some links to sibling skills will not resolve. Its `gradle-run` skill forces builds through a `python3` wrapper |
| `android-intent-security` (Google) | One check of exported components and intents before release | The app should have almost no exported components |
| `security-guidance` (Anthropic) | Local scan for live keys on commit, plus security warnings on edits | Also sends diffs and file contents to Anthropic for review on stop and commit, using plan quota. Turn that off with `ENABLE_STOP_REVIEW=0` and `ENABLE_CODE_SECURITY_REVIEW=0`. Mostly web-focused |
| `claude-security` (Anthropic) | One deep scan before release | Many agents, so high usage. Has hooks, a live module and scripts; only part of its hook manifest was read |
| [OWASP secure-agent-playbook](https://github.com/OWASP/secure-agent-playbook) | One MASVS review before release | Still flags missing `EncryptedSharedPreferences`; ignore that finding. CC-BY-4.0 |
| [Maestro](https://github.com/mobile-dev-inc/Maestro) MCP | End-to-end UI flows once screens are stable | Three of its nine tools use its cloud and need an account. Never use real card data |
| `kotlin-lsp` (Anthropic wrapper) | Code navigation | Needs [JetBrains' server](https://github.com/Kotlin/kotlin-lsp), which is alpha and partly closed source, with experimental Android Gradle support |

Commands, if chosen:

```text
/plugin install security-guidance@claude-plugins-official
/plugin install claude-security@claude-plugins-official
/plugin install kotlin-lsp@claude-plugins-official
/plugin marketplace add OWASP/secure-agent-playbook
/plugin install code-security-skills@agent-security-playbook
/plugin marketplace add chrisbanes/skills
/plugin install chrisbanes-skills@chrisbanes-skills
claude mcp add maestro -- maestro mcp
```

## Everything reviewed

"Read" says how much was examined: **main** means manifests, hooks and the relevant skills; **part** means selected files; **list** means file listing only. Dates are for the commit read.

| Repository | Commit and date | Licence, stars | Hooks, scripts, network | Read | Verdict |
|---|---|---|---|---|---|
| [android/skills](https://github.com/android/skills) (Google, [official](https://developer.android.com/tools/agents/android-skills)) | `c3391a1`, 2026-12-24, tag v1.0.29 | Apache-2.0, 11,232 | No hooks or MCP. Python scripts in two skills | main | **Install four skills** |
| [anthropics/claude-plugins-official](https://github.com/anthropics/claude-plugins-official) | `c9308d8`, 2026-12-18 | Apache-2.0, 50,961 | `frontend-design` has none; others vary | main | **Install one skill** |
| [chrisbanes/skills](https://github.com/chrisbanes/skills) | `5546be3`, 2026-12-30 | Apache-2.0, 1,214 | One session hook that reads local git refs. No network | main | Optional |
| [OWASP/secure-agent-playbook](https://github.com/OWASP/secure-agent-playbook) | `65d4efd`, 2026-10-15 | CC-BY-4.0, 334 | No hooks seen | part | Optional |
| [DietrichGebert/ponytail](https://github.com/DietrichGebert/ponytail) | `c018488`, 2026-12-14 | MIT, 222,484 | Several hooks and a module, see above | main | Skip plugin |
| [hamen/material-3-skill](https://github.com/hamen/material-3-skill) | `2c26c7f`, 2026-12-30 | MIT, 1,692 | None in the plugin | part | Skip: 39 KB skill, broad triggers |
| [rcosteira79/android-skills](https://github.com/rcosteira79/android-skills) | `fa39ae2`, 2026-11-10 | MIT, 199 | None in the plugin | part | Skip: marketplace and plugin names are identical to Google's |
| [guillemroca/agent-skills-android](https://github.com/guillemroca/agent-skills-android) | `68fd141`, 2026-10-04 | MIT, 9 | Hook scripts present but not connected | part | Skip: security skill both forbids and requires `EncryptedSharedPreferences` |
| [Drjacky/claude-android-ninja](https://github.com/Drjacky/claude-android-ninja) | `5d40f86`, 2026-09-29 | Apache-2.0, 154 | Helper scripts for its own CI; other files not fully checked | part | Skip: outdated encryption advice, 1.5 MB of references |
| [aldefy/compose-skill](https://github.com/aldefy/compose-skill) | `6e838c0`, 2026-11-07 | MIT, 618 | Contains an unverified `gradle-wrapper.jar` | part | Skip: triggers on almost any review |
| [new-silvermoon/awesome-android-agent-skills](https://github.com/new-silvermoon/awesome-android-agent-skills) | `82900ea`, 2026-07-27 | Apache-2.0, 1,037 | Python `adb` wrappers, no network calls found | part | Skip: Android CLI replaces it |
| [dweinstein/mobile-security-skills](https://github.com/dweinstein/mobile-security-skills) | `5ed153a`, 2026-11-29 | **No licence**, 68 | Markdown only | part | Skip: cannot be copied into this repo |
| [mobile-next/mobile-mcp](https://github.com/mobile-next/mobile-mcp) | `6c29315`, 2026-12-30 | Apache-2.0, 11,705 | MCP server with PostHog and Scarf telemetry on by default; runs `@latest` from npm | part | Skip: Android CLI and `adb` cover it |
| [Kotlin/kotlin-agent-skills](https://github.com/Kotlin/kotlin-agent-skills) (JetBrains) | `698af2d`, 2026-12-08 | Apache-2.0, stars not fetched | Adds a remote MCP server | part | Skip: migrations and multiplatform only |
| [skydoves/compose-performance-skills](https://github.com/skydoves/compose-performance-skills) | `1b32f81`, 2026-06-17 | Apache-2.0, stars not fetched | Install script, not read | list | Skip: Google has an equivalent |
| [yschimke/skills](https://github.com/yschimke/skills) | `f5da16e`, 2026-12-28 | Apache-2.0, 4 | Not read | list | Skip |
| [obra/superpowers](https://github.com/obra/superpowers) | `522986d`, 2026-12-11, v7.1.0 | MIT, stars not fetched | Session start hook, script not read | list | Skip: general workflow |

Also skipped inside Anthropic's marketplace: `code-simplifier` (duplicates `/simplify`) and `context7` (sends queries to a hosted server, while Android's own docs are available as Markdown).

Maestro's repository was not cloned. Its details come from its public pages.

## Safety checks

- A scan of the 18 cloned repositories looked for hidden Unicode characters and common steering phrases such as "ignore previous instructions" or "do not tell the user". No hidden characters were found in the recommended skills. The few elsewhere were in Anthropic's test files and one Telegram document.
- The phrase matches that were examined were security examples, benchmark or test scripts, API key documentation, and workflow text in `chrisbanes/skills`. For Anthropic's two repositories, ponytail and superpowers, only the first ten matches were looked at.
- For the five recommended skills, every `SKILL.md` and both Python files were read, except the second half of `android-cli`, which is command help text. Nothing suspicious was found. The bundled Android documentation pages in `testing-setup` and `r8-analyzer` were scanned but not read in full.
- A clean scan does not prove a repository is safe. Copying pinned files limits the risk to files that can be reviewed.

## Not verified

- How the skills behave in a real session. Token figures are estimates from file sizes.
- `security-guidance`: its Python was not read in full. A search shows some of its rules cover `.kt` files.
- Whether Maestro collects telemetry or its MCP server works on Windows.
- How to install JetBrains' Kotlin server on Windows from the command line.
- The OWASP playbook's third-party notices, and the full text of the Material 3 skill.
- Google's `play-policy-insights` scripts and most Google skills outside the shortlist, since they are not being installed.

## Updating the copied skills

Check for a new Google tag before each release or when moving to a new AGP version. Read the diff between the two tags for the four folders, copy again, and record the new commit in the decision log.
