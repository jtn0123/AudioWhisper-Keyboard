# The theme editor's file choice, on a device (E32)

2026-12-06. Branch `owed/e113-on`, on E24's commits. E32 owed a device check that chooses a file
in the theme editor: a font added to an extension's archive files and picked as an `@font` set's
`src`, then drawn by the keyboard; an image the same way; and one of two source sets that differ
moved, with the saved order checked. `SettingsFileChoiceDevice` runs it on emulator-5556
(`aw_keyboard_ssd`, Android 16), muted, through the instrumentation's `file-choice` mode. It
passed 3 runs of 3, and four temporary breaks each stopped it. On the way it found a race in the
app, which 7d189caa9 fixes.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [The race it found](#the-race-it-found)
4. [Runs](#runs)
5. [Proof that it catches each break](#proof-that-it-catches-each-break)
6. [The device afterwards](#the-device-afterwards)
7. [What is not here](#what-is-not-here)
8. [What is new](#what-is-new)

## The test

The runner's new `file-choice` mode runs the test in one instrumentation. The test waits for the
app's preferences, keeps the day theme to put back, and opens the day theme manager. Then:

* **The files.** *Create theme extension* copies Floris Day into a new extension (`created`).
  On *Manage archive files* (`files`), Fonts' *Add* opens Android's files picker. Its list of
  other apps holds `FixturePicker`, an activity in the test package, which answers with the
  test's font: a copy of Android's own DancingScript, shared through the app's file provider.
  The import sheet must name it (`font_named`), and *Add* must copy it, byte for byte, into the
  workspace's `fonts` folder (`font_added`). Images' *Add* reaches Android's photo picker
  first. Its *More* menu's *Browse…* opens the files picker, and the image, a 64 px magenta
  square, must reach the `images` folder the same way.
* **The theme editor.** A new rule, ``@font `AwChoice` ``, gets two source sets (`font_rule`).
  Each takes the font as its `src`, chosen as a URI reference from the list of the archive's
  files, and the second also takes a bold weight. The `key` rule takes `AwChoice` as its font
  family, and the `window` rule the image as its background image, chosen from the same list.
  The editor's Save must write the sets in order, plain then bold (`saved_sets`), with each `src`
  naming the font (`saved_font`) and the window's background naming the image (`saved_image`).
  The extension's Save must install one new extension and close its workspace
  (`extension_saved`). The archive's stylesheet must hold the sets in the same order
  (`archived_order`).
* **The keyboard.** On the manager, the test chooses Floris Day, then the extension's copy of
  it, then Floris Day again. Each must become the day theme and the theme previewed
  (`previewed_1` to `previewed_3`). The keyboard is shown on the preview field. The test then
  waits until its 26 letter keys stay in place inside the screen, and the middle half of each,
  where its label is drawn, holds a letter and reads the same twice (`labels_1` to `labels_3`).
  The keys must sit in the same places all three times (`keys_found`). The label areas must
  hash differently on the extension than on Floris Day, with at least 1% of their pixels
  changed (`font_drawn`), and hash the same on Floris Day both times (`default_repeats`). The
  image's magenta must cover at least 1% of the extension's keyboard band and none of Floris
  Day's (`image_drawn`).
* **The order.** The extension is opened again, and the bold set's *Move up* puts it first
  (`moved`). After both Saves, the archive must hold the bold set first (`order_saved`).

The test's `finally` stops a picker still open and finishes the settings activities. It deletes
the editor's workspaces and the extension, puts the day theme back and deletes the two files. Then
the extension and its archive must be gone (`deleted`). The receipt holds 32 booleans and five
measures: the fraction of the label areas the font changed, the image's fraction of each
keyboard band, and whether each file came through the photo picker. It holds no setting's value.

Four helpers are new:

* `SettingsThemeEditorForms` drives the editor's rules, rows and sheets through their
  accessibility nodes, as taps would.
* `SettingsHarness.dragAt` drags a finger and holds it before lifting it. The Rust list's
  accessibility scroll moves a page at a time, which can leave a rule cut in two, so the test
  drags each rule to the top of the list.
* `SettingsKeyboardCapture.labelAreas` and `pixels` find the letter keys through the keyboard's
  own key nodes and read the middle of each from one screenshot.
* `SettingsKeyboardCapture.keyboardPixels` takes how many shades make a drawn keyboard (below).

## What the device showed

* **An image request goes to the photo picker.** Android 16 sends `GET_CONTENT` for `image/*` to
  its photo picker, which shows photos only. Its *More* menu's *Browse…* opens the files picker,
  where other apps' pickers are listed. Fonts, asked for with several types, go straight to the
  files picker.
* **The photo picker slides in.** A tap at *More*'s bounds, made while the sheet was still
  rising, missed. The test clicks *More* and *Browse…* through accessibility.
* **The archive lists its folders.** The saved archive holds `stylesheets/` as an entry of its
  own, beside the stylesheet.
* **Floris Day draws its keyboard in about 350 shades.** The Other and Theme walk takes 500 as
  a drawn keyboard. This test checks each key's letter instead, and asks for no count.
* **The strip's words are nodes in the keyboard's window.** A one-letter suggestion counted as a
  letter key until the test took only the nodes the keyboard marks as keys.
* **The keyboard slides up.** Read too early, its keys' bounds lay below the screen.
* **The manager comes back where it was left.** After the second edit it returns scrolled to the
  extension, with *Create theme extension* off screen.
* **The value list has no name.** *Add property*'s third dropdown, which lists the values of the
  chosen kind, has no title over it, and its node has no text and no description. The test finds
  it as the sheet's one unnamed button. The editor makes the dropdown with an empty title
  (`property_paint.rs`), and a dropdown's title is its node's name. A colour value's dropdown is
  made the same way (`value_color.rs`), so a screen reader has no name to read for either
  (E114). (Fixed since: both are named *Value*, and the test finds them by it,
  [theme-editor-value-names](theme-editor-value-names.md).)
* **The measures did not vary.** In every passing run the font changed 13.9% of the label
  areas' pixels, and the image covered 14.5% of the extension's keyboard band and none of Floris
  Day's.

## The race it found

Back from the theme editor, the test pressed the extension editor's Save at once. The extension
editor showed "The app was closed while saving. Check the theme list to see whether the extension
was saved." and stayed open. The theme editor's activity had finished, but it was destroyed
about 0.4 s later, and only then did its screen leave the file work queue (`FileWorkQueue` in
`SettingsFiles.kt`). The queue gave Save's report to the screen attached last, the theme
editor's, which dropped it. When that screen left, it told the extension editor that no work
ran, and the extension editor read that as a save lost. A person who saves within half a second
of closing the theme editor would see the same.

7d189caa9 gives a job's report back to the screen that asked for it while that screen is
attached. Once that screen has left, the report goes to the screen attached last, as before, so
a recreated activity still gets it. `SettingsFilesTest` has a case for it, which fails with the
old routing. On the device, the same break stops this test (below).

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and each `checkFixtureReferences` found 0 missing. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection file-choice`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (3a1241697) | 3 | 3 | 96 of 96 |
| The last version before the commit | 1 | 1 | 32 of 32 |

Earlier versions ran 10 times. Each stopped at the first of the findings above that it reached:

1. The image's *Add* reached the photo picker, which the test did not expect.
2. The tap on *More* missed the rising sheet.
3. The test waited for *Add rule* to see a sheet close. With a rule dragged to the top, *Add
   rule* is off screen. The sheets now count as closed when their own fields are gone.
4. The archive's `stylesheets/` entry made two matches for the stylesheet.
5. Floris Day's keyboard fell short of the 500 shades.
6. A one-letter suggestion made 27 letter keys.
7. and 8. The keys were read while the keyboard slid up; the eighth named the areas.
9. The extension editor's Save was lost (the race above).
10. With the fix, Save worked, and the test waited for *Create theme extension* off screen.

## Proof that it catches each break

Each break was built, run once with the `file-choice` mode and reverted with `git checkout`.

| Break | File | Stopped at |
|---|---|---|
| The keyboard is given none of the theme's `@font` files | `RendererThemeFonts.kt` | `font_drawn`, after 26 steps |
| The window's background image is never drawn | `imetheme/src/window.rs` | `image_drawn`, after 28 steps |
| The stylesheet writer puts a rule's sets in order of their size | `snygg/src/json_write.rs` | `order_saved`, after 30 steps |
| A job's report goes to the screen attached last (before 7d189caa9) | `SettingsFiles.kt` | the wait for *View details*, after `moved` |

The plain set is the smaller, so the first Save's order is already the order of size, and only
the moved order shows the third break. The fourth break let the first Save through: the test
reads the saved stylesheet before it presses the extension's Save, which gives the theme
editor's activity time to go. After the move, Save follows the theme editor at once, its report
was lost, and the extension editor stayed open instead of returning to the manager. The same
break, run on the JVM, failed `SettingsFilesTest`'s new case and no other: 9 tests, 1 failure.

## The device afterwards

The device was checked after each of the 18 runs: the 10 earlier ones, the last before the
commit, the 3 committed and the 4 breaks. After every run, the runner restored the device, and
`adb` found no editor workspace, no theme archive and none of the test's two files left in the
app, 0 of each. The runner's cleanup record is kept for 17 of the runs, and in each it found the
editor, importer and theme trees empty; the third earlier run's record was not kept. Then the
gate's `assembleDebug` put the ordinary build back with `scripts/install-dev.sh`, and
`settings-device-baseline.py emulator-5556 .device-backup/view-start-selection` passed
`--restore` and then `--verify`. As after E24's runs, the first `--restore` after the install
failed with "The original keyboard did not start" while `--verify` passed; opening Settings and
going home let Android bind the keyboard, and the next `--restore` passed.

## What is not here

* **The phone.** P26 owes a file added from the phone's own picker, with TalkBack, and P21 the
  property editor on the phone. One UI's picker differs from the emulator's.
* **A person's own documents app.** `FixturePicker` stands in for one. The test goes through
  Android's own pickers to reach it, and only the last answer comes from the test package.
* **The value list read aloud.** It has no name to read (E114). (Heard since: TalkBack reads it
  as *Value*, [theme-editor-value-names](theme-editor-value-names.md#heard-on-the-device).)

## What is new

E32 is closed. 7d189caa9 fixes the lost Save it found. E114 is new: the theme editor's value
dropdowns, *Add property*'s list of values and a colour value, have no accessible name.
