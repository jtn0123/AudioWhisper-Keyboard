# Labels too big for their boxes, on a device (E31)

2026-12-06. Branch `owed/e113-on`, on E32's commits. E31 owed a device check of labels too big
for their box, which only the cargo tests had drawn: a long-press popup whose choices are too wide
for their cells, and a Hebrew label and a CJK label too wide for their key, in a theme extension
that makes those keys' font large. Each must stay inside its box, with right-to-left lines
starting at the right. `SettingsLabelFitDevice` runs it on emulator-5556 (`aw_keyboard_ssd`,
Android 16), muted, through the instrumentation's `label-fit` mode. It passed 3 runs of 3, and
three temporary breaks each stopped it. On the way it found that a long-press choice still too
tall for its cell after the fit's floors is cut at the cell's top and bottom.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [Runs](#runs)
4. [Proof that it catches each break](#proof-that-it-catches-each-break)
5. [The device afterwards](#the-device-afterwards)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## The test

The runner's new `label-fit` mode runs the test in one instrumentation. The test waits for the
app's preferences and keeps the four it changes to put back: the day theme, the subtype list,
the active subtype and how language names are shown. Then:

* **The extension.** The test writes a theme extension of its own: Floris Day's stylesheet with
  the space key's font (`key[code=32]`) at 36sp, three times Floris Day's, and the long-press
  box's (`key-popup-box`) at 96sp, four times. The archive is written in the cache folder and
  moved whole into the app's theme folder, which the extension index watches (`installed`).
* **The subtypes.** Once the subtype manager has read the active subtype (`subtypes_read`), the
  test adds three subtypes on its layout: English (United States), Hebrew (Israel) and Chinese
  (China), and has language names shown in their own language (`subtypes_added`). The space key
  then holds a Latin name, a Hebrew one and a CJK one, each with its country in brackets.
* **The keyboard.** On the day theme manager the test chooses Floris Day, then the extension.
  Each must become the day theme and the theme previewed (`previewed_1`, `previewed_2`). The
  keyboard is shown on the preview field. For each subtype the test reads the keys, as the
  keyboard's own key nodes place them, and the screen's pixels over them, once they lie on screen
  and two reads 150 ms apart agree (`en-US_1` to `zh-CN_2`). On English it holds a finger on *e*
  until its popup opens, reads the choices' cells and their pixels (`popup_1`, `popup_2`), and
  cancels the touch, so nothing is typed. The keyboard is read again closed, over the popup's
  place (`closed_1`, `closed_2`).
* **The names.** The keys must sit in the same places in every shot (`keys_found`). The key as
  drawn is found inside the space key's touch box as the extent of its own colour. Each name at
  36sp, measured in the system font, must be wider than it (`names_too_wide`), and on each theme
  the three names must draw differently (`names_differ`). For each name, the extension's space
  key must differ from Floris Day's (`space_drawn_<tag>`), and not a pixel of the keys outside
  the key as drawn may (`space_inside_<tag>`). The line's ink must lie nearer the key's left than
  its right for English and Chinese (`from_left_<tag>`), and nearer its right for Hebrew
  (`from_right_he-IL`).
* **The popup.** Its cells must be the same on both themes, at least two (`cells_found`). *e* at
  96sp must be wider than the widest cell (`choices_too_wide`), and every cell must differ
  between the themes (`choices_drawn`). Over the middle half of each cell's height, each
  choice's ink must keep clear of the cell's sides, on both themes (`choices_narrowed`). On each
  theme, with the popup open, not a pixel outside the cells and the held key may differ from the
  keyboard closed again: within 16 dp round the cells (`choices_inside`), and over the keys
  (`popup_contained`).

The test's `finally` finishes the settings activity, deletes the extension and its archive and
puts the four preferences back. Then the extension and the archive must be gone (`deleted`), and
the four preferences and the active subtype as they were (`restored`). The receipt holds 35
booleans and four measures: the space key's size as drawn, the ink's left and right margins on
it for each name, the popup's count of cells and the choices' least clearance from their sides,
in pixels. It holds no setting's value and no label.

`SettingsHarness.holdAt` is new: it holds a finger down while a block runs, then cancels the
touch, so a long press leaves its popup open to be read and chooses nothing.

## What the device showed

* **Each name is cut with an ellipsis, from its start.** The space key as drawn is 398 by 124 px.
  At 36sp the names measure 954, 586 and 464 px. Each was drawn on one line ending in an
  ellipsis, inside the key, as Floris Day asks with `text-max-lines: 1` on every key and
  `text-overflow: ellipsis` on the space key. The ink's margins (left, right) were 8 and 11 px
  for English, 13 and 3 px for Hebrew, whose line starts at the key's right, and 9 and 96 px for
  Chinese, whose cut line is short of the key's width.
* **A choice too wide is narrowed; one too tall is cut.** *e*'s popup has 6 cells, each about
  108 by 124 px. The popup's box sets neither `text-max-lines` nor `text-overflow`, so each choice
  is fitted on one line as a suggestion is: squeezed to no less than 70% of its width, then
  shrunk to no less than 75% of its size (`smartbar_fit::MIN_TEXT_SQUEEZE`, `MIN_TEXT_SCALE`),
  and centred. Across, every choice fitted, at least 17 px clear of its cell's sides. Down, 75%
  of 96sp is still taller than the cell, and the fit centres the choice and clips it to the cell:
  the accents above the letters and the marks below them are cut at the cell's top and bottom. No
  pixel left the popup. Compose kept every line at its full size, clipped to its box, so it would
  have cut them too, but it was not tried. Whether a choice should shrink further, to its cell's
  height, is a decision, owed below. (Decided since: the popup's rows grow to the choice instead,
  [popup-grows](popup-grows.md).)
* **A popup's frame is clipped to the popup.** The raster draws the popup inside a clip of the
  damage it repaints, which is the popup's own box. A choice given unbounded room spills only
  into its neighbours' cells, never past the box, so comparing pixels round the popup cannot see
  it. `choices_narrowed` measures each choice inside its own cell instead.
* **The keys' nodes are touch boxes.** They tile the keyboard, gaps included: the space key's is
  410 by 150 px round the 398 by 124 px it draws. Margins measured from the node were 0.
* **A name without its country fits.** The first versions added the languages without a region.
  Each name then fitted the 36sp key and was drawn centred, which proves nothing about a cut
  line's start.
* **The active subtype can be one that no list holds.** The keyboard's default subtype is in no
  list, so `switchToSubtypeById` cannot choose it, and the subtype manager, made on first use,
  shows that default until it has read the store. The test waits for it and switches only among
  the three subtypes it adds.
* **A theme's box title and its radio share the name they are given.** With the extension's
  title equal to its theme's label, the click went to the box's title. The test names them
  differently and clicks the radio button.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and `checkFixtureReferences` passed for each. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection label-fit`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (04bf0ad23) | 3 | 3 | 105 of 105 |
| The last version before the commit | 1 | 1 | 35 of 35 |
| Before `choices_narrowed` was added | 4 | 4 | 136 of 136 |

Earlier versions ran 12 times. Each stopped at the first of the findings above that it reached:

1. The first switch of subtype waited for a subtype manager that still showed the default.
2. The default subtype, in no list, could not be chosen by its id.
3. The click on the extension's name went to its box's title.
4. The key's node is its touch box, and the short names drew centred: both margins were 0.
5. to 8. The key as drawn was measured from (0, 0): an empty `Rect` grown with `union(x, y)`
   takes in the origin. The first two of these runs also saved crops of the keyboard, which
   never reached the host from the cache folder.
9. The check that the choices kept off their cells' top and bottom: they are cut there.
10. to 12. The popup was compared across the two themes, and the theme list behind it lay
    differently on each. The test now compares the popup open against closed on each theme.

The build before the first run failed `checkFixtureReferences`: R8 had removed the field the
test read the stylesheet's path from. The test writes the path itself.

## Proof that it catches each break

Each break was built, run once with the `label-fit` mode and reverted with `git checkout`.

| Break | File | Stopped at |
|---|---|---|
| A key's label is given unbounded room, so it is drawn whole, centred and unclipped | `render/src/raster_keys.rs` | `space_inside_en-US`, after 19 steps |
| A popup choice is given unbounded room | `render/src/popup_raster.rs` | `choices_narrowed`, after 30 steps |
| `text-align: start` ignores the label's direction | `render/src/label_fit.rs` | `from_right_he-IL`, after 23 steps |

The first break ran on the version before `choices_narrowed` was added, whose first 30 steps are
this version's. The second break, run on that version too, passed: the popup's clip kept the
spill inside the box. That run is why `choices_narrowed` was added, and the same break, run on
the committed steps, stopped at it.

## The device afterwards

The device was checked after each of the 24 runs: the 12 earlier ones, the 4 before
`choices_narrowed`, the last before the commit, the 3 committed and the 4 break runs. After
every run the runner restored the device, its cleanup record found the editor, importer and
theme trees empty, and `adb` found none of the test's archives in the app's theme folder, 0 each
time. After the last run, no file of the test's was left in the app's files or cache folders. Then
the gate's `assembleDebug` put the ordinary build back with `scripts/install-dev.sh`, and
`settings-device-baseline.py emulator-5556 .device-backup/view-start-selection` passed
`--restore` and then `--verify`. As after E32's runs, the first `--restore` after the install
failed with "The original keyboard did not start"; opening Settings and going home let Android
bind the keyboard, and the next `--restore` passed.

## What is not here

* **The phone.** P19 owes a fitted label on the phone.
* **A typed choice.** The test cancels its long press; it checks how choices draw, not what they
  type.

## What is new

E31 is closed. No E row is new. One decision is owed, with no device check: whether a long-press
choice still too tall for its cell after the fit's floors may shrink further, to the cell's
height, so that its accents are not cut. (Decided since, 2026-12-06: the popup grows instead,
[popup-grows](popup-grows.md).)
