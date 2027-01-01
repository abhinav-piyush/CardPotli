# Versions

One folder for each stable version, so that a good one can always be opened again. A folder holds the
app (`CardPotli-x.y.apk`) and its source code (`source.zip`). Both stay on this PC and are not on
GitHub: the same source is in Git under the tag `stable-x.y`.

| Version | Date | What it is |
|---|---|---|
| 0.1 | 2026-12-31 | First complete app: wallet stack and carousel, turning cards, categories, search, four themes, second password, encrypted backup |
| 0.2 | 2026-12-31 | The potli look with ten card designs and new movement, smaller text, all cards in view at once, a lock for single cards, own categories |
| 0.3 | 2027-01-01 | Lighter and deeper: soft background, floating bar, cards that look like plastic, small cards below the carousel, the potli opens and tightens, swipe from the edge to go back |
| 0.3.1 | 2027-01-01 | Correction of 0.3: in landscape, the line that shows how long card details and the recovery code stay visible is there too |

To open one on the laptop's virtual phone or on a connected phone, double-click `CardPotli on laptop.cmd`
or `CardPotli on phone.cmd` for the newest version, or run this in PowerShell for an older one:

    powershell -ExecutionPolicy Bypass -File tools\run.ps1 laptop -Version 0.1

Each version is an app of its own with its own cards, so trying a new one never touches an older one.
To move cards, make a backup in one version and restore it in the other. A correction such as 0.3.1
updates the app of 0.3 instead, and its PIN and cards stay.
