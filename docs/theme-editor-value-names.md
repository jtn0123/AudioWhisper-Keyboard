# The theme editor's values, named and heard (E114)

2026-12-06. Branch `owed/e114-on`, run from main 5c437d3cd and rebased onto df2cfce40. E32's
device test found *Add property*'s list of values as the sheet's one unnamed button
([theme-editor-files-device](theme-editor-files-device.md#what-the-device-showed)), and a static
colour's dropdown is made the same way. Both now have a name, *Value*. On emulator-5556
(`aw_keyboard_ssd`, Android 16, TalkBack 16.0.0.738667889), muted, `file-choice` finds both by
that name, and TalkBack reads it for both and lets a value be chosen from each.

1. [Before](#before)
2. [Now](#now)
3. [Host tests](#host-tests)
4. [Found by name on the device](#found-by-name-on-the-device)
5. [Heard on the device](#heard-on-the-device)
6. [Proof that the device test catches the break](#proof-that-the-device-test-catches-the-break)
7. [The device afterwards](#the-device-afterwards)
8. [What is not here](#what-is-not-here)
9. [What is new](#what-is-new)

## Before

The property editor's value has no title over it: *Property value* heads the encoder's dropdown
above it, the one that chooses the kind of value. `property_paint.rs` and `value_color.rs` made
the value's control with an empty title, and a Rust control's title is its node's name. So the
dropdown listing a kind's values, a static colour's dropdown and a typed value's field each
reached TalkBack with nothing to name them but their state.

## Now

* **The value is named *Value*.** `value_part` gives the value's control the name
  `settings__theme_editor__value` when it has none: the list of a kind's values, a colour's
  dropdown, before and after a colour is picked, and a typed value's field. The encoder's dropdown
  keeps its title, *Property value*.
* **A field with no title is named by its hint**, as Android names an `EditText`
  (`theme_editor/ui.rs`, `unit_box`). A sweep of every property and encoder found this one more
  nameless control: the search line over the list of property names, which now reads as its hint.

## Host tests

`settings_ui_theme_editor`'s `names.rs`, 2 tests, both failing before the fix:

* **Nothing unnamed.** Every property a key rule's *Add property* offers, each with every encoder
  it offers, leaves no control with a blank name. The sweep covers each kind of value row.
* **By name.** The list of a variable's values and a colour's dropdown, before and after a colour
  is picked, are buttons named *Value*; a size is an edit named *Value*; the search line is an
  edit named by its hint; the encoder's dropdown keeps *Property value*.

Two new mutation cases in `scripts/settings_ui_mutation_cases/property_editor.py`, each caught by
both tests, and the restored source passes:

| Case | Fault |
|---|---|
| `theme-editor-value-unnamed` | the value's control keeps its empty title |
| `theme-editor-hinted-field-unnamed` | a field with no title takes no name from its hint |

## Found by name on the device

`SettingsFileChoiceDevice` (the `file-choice` mode, E32) now finds each list of values by its
name, *Value*, before choosing from it: five times, for the two sets' sources, the bold weight,
the key's family and the window's image (`value_named`). Then it opens *Add property* on the
`key` rule once more, chooses *Foreground* and *Solid color*, finds the colour's dropdown by its
name, opens the colour picker from it, and presses *OK*. The dropdown must show a colour after
(`colour_named`), and *Cancel* leaves the rule as it was.

Each build was
`./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`, installed
with `scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection file-choice`. The final
build's three runs:

| Run | Steps | `value_named` | `colour_named` |
|---|---:|---|---|
| 1 | 34 of 34 | held | held |
| 2 | 34 of 34 | held | held |
| 3 | 34 of 34 | held | held |

## Heard on the device

TalkBack 16 is on this image, so E114's heard half ran here, not on E71's row.

**How.**

* **The harness keeps TalkBack running.** Its UiAutomation now leaves the device's accessibility
  services on (`FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES`). With none on, nothing changes.
* **TalkBack on for E114's two sheets only.** With `SETTINGS_TALKBACK=1` the runner passes
  `-e talkback 1`, and the walk turns TalkBack on around the window's *Add property* sheet and
  the colour's (`SettingsTalkBack`), and puts the two settings back after. On for the whole walk,
  TalkBack stopped it at its second source set, where the walk drags the editor's list; that was
  not looked into.
* **Each *Value* is reached as TalkBack reaches it.** The test moves the accessibility focus to it,
  as a swipe or a touch would, and then sends the click a double tap sends. With TalkBack on, the
  click waits 4 s, as a person's double tap waits for the reading. TalkBack composes a node's
  reading a few hundredths of a second after its focus and speaks it over the next seconds. The
  first tries clicked at once, and TalkBack read the nodes the click put on screen, not *Value*.
  With the click 1.5 s after the focus, it composed *Value* for both, but of the colour's reading
  had spoken only the state when the click came.
* **The device.** TalkBack's own notification permission was granted for the runs, since at its
  start TalkBack asked for it over the app, and put back after. Its log level was set to
  verbose for the runs and put back.
* **What was read.** Only TalkBack's log tag and the walk's marks were kept. From them only the
  theme editor's own strings, TalkBack's role words and the lengths of everything else were
  read.

**What TalkBack read.** In each run TalkBack composed the same reading for both: the value shown,
then *Value*, then *Button*. It spoke each part in turn, and for the list then *Double-tap to
activate*, before the click. The times are seconds after the focus:

| Run | Steps | List: *Value* | List: *Button* | Colour: *Value* | Colour: *Button* | Click |
|---|---:|---:|---:|---:|---:|---:|
| 1 | 34 of 34 | 0.85 | 1.63 | 2.46 | 3.24 | 4.01 |
| 2 | 34 of 34 | 0.87 | 1.65 | 2.47 | 3.27 | 4.01 |
| 3 | 34 of 34 | 0.85 | 1.65 | 2.45 | 3.23 | 4.02 |

TalkBack reads them as it reads every dropdown in the editor, *Property name* among them: the
state first, then the name, then *Button*. The state is the value shown, 10 characters for the
image's list and 9 for the colour; neither was read here.

**A value chosen.** With TalkBack on, the list opened from *Value*, its entry was chosen, and
*Add* added the image as the window's background, which the saved stylesheet names
(`saved_image`). The colour picker opened from *Value*, and its *OK* set the colour
(`colour_named`).

## Proof that the device test catches the break

With the value's name taken away again (`c.label = name;` replaced by `let _ = name;` in
`property_paint.rs`, the `theme-editor-value-unnamed` case), the build ran once and was
reverted with `git checkout`. `file-choice` stopped at its first list of values, at "the value's
list did not show by its name".

## The device afterwards

After each of the seven runs the runner restored the device, and its cleanup record found the
editor, importer and theme trees empty. Then TalkBack's notification permission and log level were
put back as they were, and `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection` passed `--restore` and then `--verify`. The `--restore` run
straight after each install, before the runner's own, stopped at "The original keyboard did not
start" every time: the fixture build's keyboard had not started within the script's 12 s. The
runner's restore and the one after the runs passed.

## What is not here

* **The phone.** P21 owes the property editor on the phone, and P26 a file added from the phone's
  own picker with TalkBack.
* **A finger.** The focus and the click were sent as TalkBack sends them for a swipe and a double
  tap. A touch that explores to *Value* needs real touch, which E13 owes.

## What is new

E114 is closed. Nothing new is owed: the search line found nameless by the sweep is named in the
same commit.
