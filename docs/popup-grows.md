# A long-press choice too tall for its cell grows the popup

2026-12-06. Branch `owed/e114-on`, from main df2cfce40. Decided on the owner's behalf: a
long-press choice too tall for its cell grows the popup's rows instead of being cut, as Gboard's
accent popup never cuts a glyph
([decisions](decisions.md#a-long-press-choice-too-tall-for-its-cell-grows-the-popup-2026-12-06)).
This settles the decision [label-fit-device](label-fit-device.md#what-the-device-showed) left
owed. The host tests run E31's case, and its device test, extended, passed 3 runs of 3 on
emulator-5556.

1. [What it was](#what-it-was)
2. [The rule](#the-rule)
3. [Who does what](#who-does-what)
4. [Host tests](#host-tests)
5. [Breaks](#breaks)
6. [On the device](#on-the-device)
7. [The device afterwards](#the-device-afterwards)
8. [What is not here](#what-is-not-here)
9. [What is new](#what-is-new)

## What it was

A choice whose theme sets neither `text-max-lines` nor `text-overflow` is fitted to its cell as
a suggestion is: squeezed to no less than 70% of its width, then shrunk to no less than 75% of
its size (`smartbar_fit::MIN_TEXT_SQUEEZE`, `MIN_TEXT_SCALE`). One still taller than its cell at
those floors was centred and clipped to the cell. E31's device check, Floris Day with the
long-press box at 96sp, showed it: *e*'s accents and marks were cut at the cells' tops and
bottoms. Compose kept every line at its full size, clipped to its box, so it would have cut
them too.

## The rule

Each of the popup's rows is as tall as its tallest choice's fitted line, from the font's ascent
to its descent, which holds the glyphs' ink, and never shorter than Compose's row, 0.4 of the
preview box (the desired key's height). Every choice counts, in both its states' styles, since
the one selected is drawn in the other. A theme that sets `text-max-lines` or `text-overflow`
for the choices asked for Compose's way, and keeps its clip.

The popup grows upward: its bottom row stays where Compose put it. It is moved down only as far
as it must be to keep its top in the drawing buffer, which reaches the headroom above the scene
(`popup_scene::headroom`). A popup that has not grown is never moved. No row grows past what
lets the whole popup fit the buffer, so a choice too big even for that is still clipped, inside
the buffer.

Which choice a finger is on is Compose's rule, unchanged: it reads the finger against the held
key, not the cells as drawn, so growing them moves no choice under a finger.

## Who does what

| Where | What it does |
|---|---|
| `popup_scene::grow` | Fits each choice to a cell of Compose's size, as the raster fits it (`label_fit::fit`), and keeps the tallest line, capped to the buffer, as the row: `Geometry::row` |
| `Geometry::bounds` | The popup's box: Compose's, grown upward by each row's growth, moved down to keep its top in the buffer |
| `Scene::popup_bounds`, `Scene::popup_choice_bounds` | The grown box and cells, each row `Geometry::row` tall. The drawing, the damage and the accessibility nodes all read these |
| `popup_grid` (awnative `render.rs`) | Grows the rows after laying out the grid, with the session's text, which has the drawing's fonts |

## Host tests

`render/tests/popup_grows.rs`, 7 new tests, each reasoned from the rule. The scene is a phone's
keyboard at density 2.625, five rows of 108 by 150 px keys under a strip, with *e*'s six accented
choices; the theme is Floris Day's stylesheet with `key-popup-box` at 96sp, E31's case. A choice
is drawn whole when its red ink keeps at least a pixel clear of its cell's top and bottom, where
a clip would end it, and inside its sides.

| Test | Asserts |
|---|---|
| `a_choice_too_tall_for_its_cell_grows_its_row_and_draws_whole` | the choices set no text rules and are over 200 px; at the fit's floors the tallest is taller than Compose's row; the row is that tallest line; each choice is drawn whole |
| `a_grown_popup_grows_upward_from_composes_bottom_row` | on a fifth-row key the bottom stays Compose's, the box is two grown rows tall, and the cells start and end with it |
| `a_top_rows_grown_popup_moves_down_to_stay_in_the_buffer` | on the top row, with the headroom kept: Compose's popup fits the headroom, the grown one's top is the buffer's top and its bottom moved down by what it would have reached above it; each choice is drawn whole |
| `a_popup_taller_than_the_buffer_is_kept_to_it` | at 400sp two rows would overfill the buffer: each row is half the buffer, and the popup fills it exactly |
| `choices_that_fit_leave_composes_rows` | Floris Day as shipped: the row and box are Compose's |
| `a_theme_that_sets_text_rules_keeps_composes_clip` | the choices given `text-max-lines: 1`: the row is Compose's |
| `a_focused_choice_too_tall_grows_the_rows_too` | only the selected state's style at 96sp: the rows grow |

## Breaks

Seven new cases in `scripts/key-label-fit-mutations.py`, run against the new `popup_grows`
target. Each was caught, and the restored source passes. Each was first made by hand once,
with the same result.

| Case | Fault | Tests failing |
|---|---|---:|
| `rows-not-grown` | every row stays Compose's | 5 |
| `rows-past-the-buffer` | no cap to the buffer | 1 |
| `top-not-raised` | the box keeps Compose's top, its rows grown | 4 |
| `not-moved-down` | the grown popup is never moved down | 2 |
| `rules-not-asked` | a theme's text rules are ignored | 1 |
| `focused-style-not-asked` | only the unselected style counts | 1 |
| `cells-keep-composes-height` | the box grows but each cell keeps Compose's height | 2 |

## On the device

E31's `SettingsLabelFitDevice` holds *e* on Floris Day and on its extension, Floris Day with the
long-press box at 96sp, and reads the popup's cells from the keyboard's nodes and the screen's
pixels. It used to require the same cells on both themes; the extension's are now taller, so it
asks for as many cells in the same columns (`cells_found`). Four steps are new:

* `choices_too_tall`: a line at 75% of 96sp is taller than Floris Day's cells, so a choice at the
  fit's floors does not fit Compose's row.
* `rows_grown`: every cell on the extension is taller than its cell on Floris Day.
* `popup_on_screen`: every cell on the extension is on the screen.
* `choices_whole`: over the middle half of each cell's width, each choice's ink keeps clear of
  its cell's top and bottom on both themes. It is the check that, at E31, found the choices cut.

`choices_drawn`, `choices_inside` and `popup_contained` now read each theme's own cells. The test
also saves each theme's popup, cropped to its cells, which the runner takes beside the receipt
and deletes from the device: nothing but the choices is in it.

Built with `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
installed with `scripts/install-dev.sh`, and run with
`scripts/settings-device-tests.py .device-backup/view-start-selection label-fit` on emulator-5556
(`aw_keyboard_ssd`, Android 16), muted:

| Run | Steps | Compose's row, px | Grown row, px | Least clearance from the sides, px | Least clearance from the top and bottom, px |
|---|---:|---:|---:|---:|---:|
| 1 | 39 of 39 | 125 | 221 | 17 | 31 |
| 2 | 39 of 39 | 125 | 221 | 17 | 31 |
| 3 | 39 of 39 | 125 | 221 | 17 | 31 |

The pictures show the six choices in two rows on each theme. On Floris Day they sit small in
cells 125 px tall. On the extension every accent and mark is whole, each glyph clear of its cell,
in rows 221 px tall; held on the top row, the popup is moved down over the keys below it to keep
its top in the buffer.

Two breaks were built into the fixture build, installed and run once each, then restored:

| Break | Fault | Stopped at |
|---|---|---|
| `grow-not-called` | `popup_grid` never grows the rows | `rows_grown`, after 30 steps |
| `not-moved-down` | the grown popup is never moved down | `choices_drawn`, after 32 steps: the extension's cells reached above the area the Floris Day shot covered |

## The device afterwards

After each of the five runs, the three passing and the two breaks, the runner restored the
device and deleted the popup pictures from it, and its cleanup record found the editor, importer
and theme trees empty. The ordinary debug build was then reinstalled with `scripts/install-dev.sh`,
and `settings-device-baseline.py emulator-5556 .device-backup/view-start-selection` passed
`--restore` and then `--verify`. As after
[E114's installs](theme-editor-value-names.md#the-device-afterwards), the first `--restore` stopped
at "The original keyboard did not start"; it passed once settings had been started and closed.

## What is not here

* **The headroom.** The buffer keeps the room Compose's tallest popup needs above the highest
  key, which is decided before any popup opens, so it does not grow with the rows. A grown popup
  over a top-row key is moved down over the keys instead, as on the device; the finger holding
  the key is under it.
* **Ink past a font's ascent.** A row is a line from its font's ascent to its descent. A glyph
  whose marks reach past those, as some stacked marks do, would still be cut at the row's edge.
  None of the choices tried does.
* **The phone, and landscape.** P19 owes a fitted label on the phone; the device check ran in
  portrait.

## What is new

The decision is made, and the bullet leaves the owed list. Nothing new is owed.
