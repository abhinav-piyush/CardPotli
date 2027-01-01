# Design

How CardPotli looks and moves in version 0.3, and why. The code is in `app/src/main/kotlin/cardpotli/app/ui/`.

## One idea

A *potli* is a small cloth pouch closed with a cord. The whole app is one.

- **The cloth** is at the bottom, where the thumb is, and holds what comes next. It is one piece that changes its shape: a small bar that floats above the lower edge for the tabs and for an open card, and a sheet for the keys.
- **Tied shut**, it is the lock screen. The right PIN unties it and the cards are there.
- **The cord** carries beads. Six empty beads fill up as a PIN is typed. One bead marks the open tab. While card details or the recovery code are shown, a bead runs along the cord, and when it reaches the end they are hidden.
- **A cord around one card** means that the card has its own lock.

Behind it all is a page in a very light tint of the theme with a few wide curves. It is quiet on purpose: the cards are the only strong colours.

## Rules against the generic look

Version 0.1 looked like most generated apps. The sources below describe the signs, and version 0.2 turned them into rules. Two of these went too far and left the app plain and flat, so version 0.3 changed them (D046).

1. **Depth has a reason.** Light, edges and shadows belong to things one can pick up: cards, the potli, the bar. Text and rows stay flat. A group of settings may stand on one pale panel, but a panel never holds another one.
2. **Gradients are quiet.** The page uses one tint of the theme, and a card the darker shade of its own colour. Never two colours, never on text.
3. **No sentence that repeats a heading**, and no middle dots between facts. The line below a title says something the title does not, such as the number of cards. The hint about gestures goes away after ten openings (D048).
4. **No icon where a real thing can be shown.** A category shows the tops of its own cards. A theme is a small potli in that colour.
5. **One main action on a screen**, always at the bottom.
6. **Words say what happens:** "Copy number", not "Copy". "Lock this card", not "Continue".

## Text

One typeface, Anek Latin (SIL Open Font License 1.1), cut down to the letters the app needs.

| Use | Size / line | Weight |
|---|---|---|
| Title of a main screen | 26 / 32 | 700 |
| Title of a page, with its quiet part | 20 / 26 | 700, quiet part 400 |
| Name of a thing | 17 / 22 | 700 |
| Reading text and rows | 16 / 22 | 500 |
| Second line | 14 / 19 | 450 |
| Small labels | 12 / 16 | 550 |
| Tabs and names of small cards | 11 / 15 | 550 |
| Bank on a card, nickname below it | 15 / 20 and 12 / 16 | the design's own, 500 |
| Keys | 28 / 34 | 500 |
| Card number | up to 28, shrinks to fit | 600 |

Sizes follow the phone's text setting. The three words on a card's own artwork grow by at most a fifth.

## Colour

Four themes, each light and dark (D027). A theme changes the cloth, the accent and nothing else, so the cards always look the same. The cord is always marigold. Red is only for deleting. Text has a contrast of at least 4.5:1, which a test checks for the cards. On the page it is measured at the strongest spot of the tint, and on a card inside the band of light.

## Movement

Movement explains where something came from. It is never a decoration that repeats.

| What | How |
|---|---|
| Unlocking | The cord falls off, the mouth of the potli opens, the cards fly out one after the other and the cloth shrinks to the bar |
| Wrong PIN | The potli pulls its cord tight and shakes, the beads empty, the phone gives its "rejected" vibration |
| Taking a card | It rises to the top and turns over. The others sink out of sight |
| Putting it back | The same way in reverse |
| Going back | The page follows the finger from the edge, for every page (D047) |
| Scrolling the stack | Cards come up out of a blur above the bar |
| Swiping the carousel | The neighbours turn towards the front, and the small card in use moves to the middle of its row |
| Touching a card | It tilts towards the finger |
| Changing a tab | The mark slides along the edge of the bar. The old page is gone at once, the new one comes in over 12 dp |
| Pressing a button | It gives way a little |

- Everything moves on springs, so it can be interrupted at any moment.
- Nothing waits for an animation. A tap counts immediately, and hidden details are gone in the same frame.
- With "Remove animations" in Android's settings everything jumps to its end. The 30 seconds still run, because they count real time.

## Small screens, landscape, large text

Below 480 dp height the cloth stands at the right side, and the brand line is left out. If the details do not fit on a card, the card keeps the number and the rest moves below it. The number always stays on one line and gets smaller instead. Nothing is cut off at 200% text.

## What we looked at

- Current apps, for version 0.3: [patterns that matter in 2026](https://muz.li/blog/whats-changing-in-mobile-app-design-ui-patterns-that-matter-in-2026/), [trends in mobile design](https://www.designstudiouiux.com/blog/mobile-app-ui-ux-design-trends/) and [Google's floating toolbars](https://9to5google.com/2025/05/18/material-3-expressive-toolbars/). From there come the floating bar, soft depth, and blur only where text does not suffer
- The gesture: [Android's predictive back](https://developer.android.com/develop/ui/compose/system/predictive-back-progress)
- Signs of generated design: [60 signs of AI slop](https://supercharge.design/blog/60-signs-of-ai-slop-in-ui-design) and [unslop-ui](https://github.com/una/unslop-ui), which is also in `.claude/skills/` (D045)
- Bars, search and empty pages: Mobbin's [tab bar](https://mobbin.com/glossary/tab-bar), [search bar](https://mobbin.com/glossary/search-bar) and [empty state](https://mobbin.com/glossary/empty-state) guides. Its screens need an account, so we saw only the public part
- Duolingo: [how its tabs were redesigned](https://blog.duolingo.com/core-tabs-redesign/). From there come filled icons for the open tab. Its buttons with a lower edge were in version 0.2 and looked heavy next to the new cards
- Airbnb: [the 2025 redesign](https://www.itsnicethat.com/articles/airbnb-app-redesign-140525). From there come real objects instead of icons, and few, plain words
