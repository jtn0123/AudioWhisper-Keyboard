# The settings dialog's height at 2.8125 (E104)

2026-12-06. Branch `fix/e104-dialog-height`, on `fix/e103-dialog-width` and 9d5153266.

## The question

At density 2.8125 (450 dpi) on `emulator-5558`, a Rust settings dialog was 2.3 to 2.8 px
shorter than Compose's. It was centred on the same middle, so its top and everything in it sat
1.1 to 1.4 px lower. At 2.625, 3.0 and 3.5 the edges matched
([dialog-title-switch, what it leaves](dialog-title-switch.md#what-it-leaves)). E104 asked which
height is rounded differently.

## Where the difference comes from

Compose turns each `Dp` into pixels on its own: `padding`, `requiredSize`, `widthIn` and the
rest each call `roundToPx`. Rust multiplied whole sums of dps by the density, so a padding of
8 dp was 22.5 px where Compose's is 23. At 2.625, 3.0 and 3.5 every dp the dialog uses is a
whole number of pixels or rounds the same either way, which is why only 2.8125 showed it.

The audio feedback dialog at 2.8125, from Compose's node tree and picture on emulator-5558:

| Part | Source | Compose | Rust before |
|---|---|---|---|
| Title row, with its switch | `TitlePadding.copy(top = 16.dp)`, the switch's 48 dp, 16 dp below | 45 + 135 + 45 = 225 | 135 + 90 = 225 |
| Each list row | `padding(horizontal = 16.dp, vertical = 8.dp)` round the text | text + 23 + 23 = 205 | text + 45 = 204 |
| Buttons | `ButtonsPadding`: 16 dp above, 8 dp below | 45 + 135 + 23 = 203 | 135 + 67.5 = 202.5 |
| Card | | 838 | 835.5 |

That is 2.5 px: a pixel in each of the two rows and half a pixel under the buttons.

The sources, from Jetpref's main branch (7a20b2c6e2d4, Apache 2.0) and Material 3's
`RadioButton.kt`:

* `JetPrefAlertDialog.kt`: the card is `padding(all = 16.dp).widthIn(min = 280.dp,
  max = 560.dp)` (lines 136 and 137). Its title row has `verticalAlignment =
  Alignment.CenterVertically` (line 150). `TitlePadding` is 24 dp at the start, top and end and
  16 dp at the bottom (line 221), `ContentPadding` 24 dp at each side (line 226), and
  `ButtonsPadding` 16 dp at the start, top and end and 8 dp at the bottom (line 231).
* `ListPreference.kt`: with a title switch, the title padding is `TitlePadding.copy(top =
  16.dp)` (line 348), and the switch has `padding(start = 16.dp)` (line 339). Each row is
  `padding(horizontal = 16.dp, vertical = 8.dp)` (lines 372 to 375). Its `RadioButton` has
  `onClick = null` and `padding(end = 12.dp)`, and the text column is centred on the row.
* `DialogSliderPreference.kt`: the value label has `padding(top = 8.dp)`, a second one
  `padding(top = 16.dp)`, and each slider `padding(top = 4.dp)` (lines 152 to 158 for one
  slider, 250 to 279 for two).
* `RadioButton.kt`: with no `onClick` there is no `minimumInteractiveComponentSize`, and the
  circle is `wrapContentSize().padding(2.dp).requiredSize(20.dp)` (lines 122 to 147), drawn
  from the centre of its 20 dp.

The app pins Jetpref's `20251119T222500Z-SNAPSHOT`, not main. The paddings above are the ones
Compose's node tree on the device shows.

## The fix

`App::px` gives a dp in whole pixels, as `roundToPx` does. The dialog now takes each padding
through it, one at a time:

* `dialog.rs`: the card's 16 dp margin and its 280 and 560 dp bounds; the content's 24 dp
  sides; the title's 24 dp, or 16 dp with a switch, above and 16 dp below; the 48 dp row a
  title switch sets, with the title centred in it; the sliders' 8 or 16 dp, 4 dp and 48 dp; and
  the window's top, which `Gravity.apply` puts on a whole pixel as it does the left (E103).
* `dialog_metrics.rs`: a list row is its text or its radio, whichever is taller, with 8 dp
  above and below. The radio is 2 + 20 + 2 dp, 68 px at 2.8125, not 40 dp's 112.5 less the
  padding. A slider row and a message take the same rounded paddings.
* `dialog_buttons.rs`: the buttons' 16 dp above and 8 dp below.
* `widgets.rs` and `radio_insets`: a described row's text is 8 dp below the row's top, and
  the radio's circle and the text after it take 16 dp, 2 + 20 + 2 dp and 12 dp, each rounded.
  At 2.8125 the text starts 147 px into the row, where 52 dp gave 146, and the circle's centre
  is 0.25 px further right and 0.75 px lower.

The time dialog and the colour picker size their own content and are not changed.

## Tests

`settings_ui_dialog_height.rs` opens two of the keyboard screen's list dialogs at 2.625,
2.65625, 2.8125 and 3.0. 2.65625 also rounds the title switch's 16 and 48 dp, to 43 and 128 px.

* The hinted number row's dialog, which has a title switch: the card's top is a whole pixel;
  the first row starts 16 + 48 + 16 dp below it; the rows follow on without gaps; each radio's
  centre and a described row's text are where the rounded dps put them; and the OK button is
  16 dp below the last row, 48 dp tall and 8 dp above the card's bottom.
* The space bar's dialog, with no switch: the title is 24 dp below the card's top, and each row
  is 8 + 2 + 20 + 2 + 8 dp. With no fonts in the test, the radio sets the row's height.

On the old code the test fails at the card's top. With the old 52 dp inset it fails at the
text, and with the old 20 dp centre it fails at the radio.

`scripts/settings-ui-mutations.py` has five cases for E104, each run and caught by
`settings_ui_dialog_height`. They sum a list row's 8 dp paddings, sum the buttons' 16 and 8 dp,
leave the card's top fractional, take the radio's text inset as one 52 dp, and leave the radio's
centre at 20 dp. `radio-text-half-pixel`, which puts the insets back to fractional dps, now
edits the new lines and is still caught by `settings_ui_overscroll`.

## On the device

2026-12-06, on emulator-5558. Rust ran from fce30ffef, installed with `scripts/install-dev.sh`.
At 420, 450, 480 and 560 dpi it was compared with E7's pictures and node trees of the Compose
build. E103 showed that a rebuilt Compose picture matches those pixel for pixel. Each picture
was cut at Compose's card, 12 px out on every side, and compared as in
[dialog-window-width](dialog-window-width.md#on-the-device).

At 450 dpi, density 2.8125:

| | Compose | Rust before | Rust now |
|---|---|---|---|
| Scroll node's top and height | 1038, 410 | 1039, 409 | 1038, 410 |
| OK button's top and height | 1493, 135 | 1491, 136 | 1493, 135 |
| Card's top and bottom edges, read 28 px in | 830.61, 1632.74 | 831.33, 1631.54 | 830.21, 1632.70 |
| Pixels in the card's box that differ by more than 3 | | 37,608 | 21,478 |

* Inside the card's rounded rectangle, no pixel differs by more than 3 outside the edge band.
  The cut has 47 such pixels, all outside the card's corners and edges, where the screen behind
  shows through the scrim. The same 47 differed before the fix.
* The edges are read on a column 28 px inside the card, which crosses its 78.75 px corners. The
  0.4 px left at the top is in that rim, as at 420 dpi in landscape for E103. The nodes and
  buttons start on the same rows.
* The title switch's node is 146 by 135 px in both, but Compose's starts on row 859 and Rust's
  on 858. E7 found Compose's track's top edge at 880.5, so Compose's switch box starts on 858,
  as Rust's does. That fits a node built from the 90 px track widened to 48 dp around its
  centre: 881 + 45 - 67.5 is 858.5, rounded to 859. The track and thumb are drawn on the same
  pixels in both, and only the node's rectangle is a pixel apart. It is left, for E10's reason:
  Compose's screens go at step K.

At 420, 480 and 560 dpi, no pixel differs by more than 3 outside the edge band, and none by more
than 1. The left and right edges are equal. The top and bottom edges agree within 0.33, 0.06 and
0.06 px, and the scroll and switch nodes are where they were.

The session finished with the baseline restored and verified, and the settings hashes equal to
the start's once the empty `display_density_forced` was deleted again. The dictionaries matched
their start hashes. The default IME was ours, one accessibility service was enabled (ours, not
TalkBack), the emulator stayed muted, and the crash buffer had no entry from the app.

adb was used for:

* `ime set`;
* `wm density` and its reset;
* `settings delete secure display_density_forced`;
* the settings and dictionary hashes' `settings` and `run-as` reads;
* the stream volumes;
* the crash buffer.
