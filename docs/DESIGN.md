# Design

How CardPotli looks and moves since version 0.2, and why. The code is in `app/src/main/kotlin/cardpotli/app/ui/`.

## One idea

A *potli* is a small cloth pouch closed with a cord. The whole app is one.

- **The cloth** is at the bottom of every screen, where the thumb is, and holds whatever comes next: the tabs, the search field, the keys for a PIN, or the main button. It is one shape that changes its height. Nothing is ever covered by a second bar or a floating button.
- **Tied shut**, it is the lock screen. The right PIN unties it and the cards are there.
- **The cord** carries beads. Six empty beads fill up as a PIN is typed. One bead marks the open tab. While card details or the recovery code are shown, a bead runs along the cord, and when it reaches the end they are hidden.
- **A cord around one card** means that the card has its own lock.

Every other choice follows from this. If something new does not fit in, on or under the cloth, look for a simpler way first.

## Rules against the generic look

Before version 0.2 the app looked like most generated apps: every group in a rounded box, a gradient on every card, large headings with a grey sentence below, one icon in a tinted square for everything. The sources below describe these signs. We turned them into rules:

1. **No box around a group.** Space and order show what belongs together. Only things that can be picked up have a shape: cards, pouches, buttons, text fields.
2. **No gradients.** Every card design is a flat colour with a drawing of its own.
3. **No sentence that repeats a heading**, no "Tap to…" hints, no middle dots between facts. A text stays only if someone would do something wrong without it.
4. **No icon where a real thing can be shown.** A category shows the tops of its own cards. A theme is a small potli in that colour.
5. **One main action on a screen**, always on the cloth.
6. **Words say what happens:** "Copy number", not "Copy". "Lock this card", not "Continue".

## Text

One typeface, Anek Latin (SIL Open Font License 1.1), cut down to the letters the app needs.

| Use | Size / line | Weight |
|---|---|---|
| Title of a screen, with its quiet part | 24 / 30 | 700, quiet part 400 |
| Name of a thing | 17 / 22 | 700 |
| Reading text and rows | 16 / 22 | 500 |
| Second line | 14 / 19 | 450 |
| Tabs and small labels | 12 / 16 | 600 |
| Keys | 28 / 34 | 500 |
| Card number | up to 36, shrinks to fit | 600 |

Sizes follow the phone's text setting. The three words on a card's own artwork grow by at most a fifth.

## Colour

Four themes, each light and dark (D027). A theme changes the cloth, the accent and nothing else, so the cards always look the same. The cord is always marigold. Red is only for deleting. Text has a contrast of at least 4.5:1, which a test checks for the cards.

## Movement

Movement explains where something came from. It is never a decoration that repeats.

| What | How |
|---|---|
| Unlocking | The knot opens and the cloth drops to the height of the tabs |
| Wrong PIN | The cord is tugged, the beads empty, the phone gives its "rejected" vibration |
| Taking a card | It rises to the top and turns over. The others sink into a small deck behind the cloth, or out of sight if there is no room |
| Putting it back | The same way in reverse, also with the back gesture |
| Changing a tab | The bead slides along the cord. The old page is gone at once, the new one comes in over 12 dp |
| Pressing a button | It sinks to its lower edge |

- Everything moves on springs, so it can be interrupted at any moment.
- Nothing waits for an animation. A tap counts immediately, and hidden details are gone in the same frame.
- With "Remove animations" in Android's settings everything jumps to its end. The 30 seconds still run, because they count real time.

## Small screens, landscape, large text

Below 480 dp height the cloth stands at the right side as a panel. If the details do not fit on a card, the card keeps the number and the rest moves below it. The number always stays on one line and gets smaller instead. Nothing is cut off at 200% text.

## What we looked at

- Signs of generated design: [60 signs of AI slop](https://supercharge.design/blog/60-signs-of-ai-slop-in-ui-design) and [unslop-ui](https://github.com/una/unslop-ui), which is also in `.claude/skills/` (D045)
- Bars, search and empty pages: Mobbin's [tab bar](https://mobbin.com/glossary/tab-bar), [search bar](https://mobbin.com/glossary/search-bar) and [empty state](https://mobbin.com/glossary/empty-state) guides. Its screens need an account, so we saw only the public part
- Duolingo: [how its tabs were redesigned](https://blog.duolingo.com/core-tabs-redesign/). From there come buttons with a lower edge and filled icons for the open tab
- Airbnb: [the 2025 redesign](https://www.itsnicethat.com/articles/airbnb-app-redesign-140525). From there come real objects instead of icons, and few, plain words
