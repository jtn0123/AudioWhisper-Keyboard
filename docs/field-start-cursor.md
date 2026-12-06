# The view's start, after the cursor moved (E93)

2026-12-05. Branch `fix/view-start-selection`, from b83ce9f60. E93 asked whether, when a selection
update moves the cursor between a field's input start and the keyboard's view start, a typed word
or a taken suggestion lands in the wrong place, since the view's `START` read the field at the
selection `EditorInfo` gave when input started. On emulator-5556 (`aw_keyboard_ssd`, Android 16),
muted: a typed key does not; a suggestion taken before the field's next update reaches the
keyboard does. The view's start now reads the field's selection. A new device step fails without
that and passes with it.

1. [What the view's start read](#what-the-views-start-read)
2. [What lands where](#what-lands-where)
3. [The fix](#the-fix)
4. [The step](#the-step)
5. [Runs](#runs)
6. [Other failures in the runs](#other-failures-in-the-runs)
7. [The device afterwards](#the-device-afterwards)
8. [What is new](#what-is-new)

## What the view's start read

`AbstractEditorInstance.handleStartInputView` gave the Rust editor's `START` the selection
`EditorInfo` holds. That is the field's selection when input started, which can be well before the
view starts ([field-start-selection](field-start-selection.md#where-the-update-comes-from) lists
how). `START` then asks for a read (`ops::READ`, initial): the text before the field's cursor,
after it, and the selected text, which Android answers at the field's cursor as it is now.
`Content::generated` places what was read at the selection it was given: the offset of the text it
holds is the given start less the length of the text before. The read's own check catches only a
selection whose length changed. So after a move, every absolute place in the content is off by
the move: the cursor, the word at it, and the composing region, which the start then sets on the
field with `setComposingRegion`.

In the step's fixture, input starts with the cursor at the end of a two-word text, at 9, and the
cursor moves to the end of the first word, at 5. Read at 9, the content's offset is 4: the keyboard
puts its cursor at 9, and sets the composing region at 4 to 9, across the space into the second
word, where the word at the cursor is 0 to 5.

The field's next update puts both right. The region the start set changes the field's composing
region, so the field reports it; `UPDATE` finds the cursor is not where the content says, reads
again, and sets the region on the word. That takes one round trip to the app. The probes of
[field-start-selection](field-start-selection.md#what-is-new) saw both the wrong place and the
correction.

## What lands where

From the Rust editor's plans (`lib/rust/crates/editor/src/edit.rs`), an edit reaches the field in
one of two ways:

* **Relative to the field's cursor**: `commitText`, `deleteSurroundingText` and key events. A
  typed key is `commit`: finish composing, then commit the text. Backspace deletes before the
  cursor, and arrows are key events. These land at the field's cursor whatever the content says.
* **At places taken from the content**: `setComposingRegion`, `setSelection`, and
  `setComposingText`, which replaces the field's composing region. Taking a suggestion for the word
  being typed is `FINALIZE`: it sets the composing text to the word, and so replaces whatever
  region the field holds. A composer rule that deletes (`COMPOSER`) and the selections that a
  backspace swipe and `KeyboardEditing` set are of this kind too, by reading; none was run here.

So in the window, a typed key lands at the cursor, and only the composing region it sets after
itself is wrong until the update. A taken suggestion replaces the region the start set: part of
the word and the start of the next, in the fixture.

How likely a person is to take a word in that window was not measured. The strip has to show words
for the start's content, and the tap has to be handled, before the field's update reaches the
keyboard: an app that is slow to answer, as one laying itself out for the keyboard may be.

## The fix

`handleStartInputView` now reads the field's selection with `getSurroundingText(0, 0, 0)` (API 31;
the app's minimum is 36), and gives `START` that. With no text asked for either side, the answer is
the selected text, the selection's place in it, and the offset of that text in the field; the
offset plus the place is the field's selection. A field that cannot say where its text starts
answers an offset of -1, as the interface's own default does, and then the start keeps
`EditorInfo`'s selection, as before. The start's reads come straight after, on the same thread.

`AbstractEditorInstance.kt` grew by 2 counted lines, and its budget in `docs/jvm-ledger.tsv` was
raised from 153 to 155, with the reason in its note.

`FlorisImeService.onStartInputView` also gives `EditorInfo`'s selection to `InputRules.control`
(`CONTROL_START`), which sets whether text is selected. It was left alone: every update sets that
again (`onUpdateSelection` sets `isSelectionMode`), and nothing wrong was seen from it. When the
view's start brings no update, it stays wrong until the next one (E110).

## The step

`SettingsFieldSelectionDevice` is the third step of `SettingsOtherThemeDevice`
(`keyboard:field-selection`), after `SettingsFieldUpdateDevice`, so it runs on both clocks. The
field both use is now `SettingsHiddenField`: an `EditText` in a dialog that keeps the keyboard
hidden, with suggestions and the strip on for the step and put back after. The keyboard captures
the other-theme walk uses moved to `SettingsKeyboardCapture`, unchanged, which took
`SettingsOtherThemeDevice.kt` from 488 to 426 counted lines.

Each of the step's three attempts opens the field with the cursor at the end of the fixture text,
waits for input to start, moves the cursor to the end of the first word, waits for that move's
suggestion request to finish, and shows the keyboard. The field's connection tells the step when
the keyboard reads the text after the cursor, which at that point only the view's start does, and
the step queues its input at the front of the main thread's queue. So the input runs after the
view's start, and before anything the start's calls set off, the field's update included.

1. A key: it records the window, then types `x`.
2. A word: it holds the main thread until the strip shows words, for up to 3 s, as an app slow to
   answer would leave the keyboard; it records the window, then takes the strip's first word.
3. Control: the same key, typed once the keyboard has shown.

The window is two booleans: whether the keyboard's cursor (the content's offset plus its cursor)
is not the field's, and whether the field's composing region is not the word at the cursor. The
step passes when neither holds for the key or the word, and the key, the word and the control all
land at the cursor. The receipt holds booleans only, and the fixture text is never reported.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
whose `checkFixtureReferences` found 0 misses each time. The APKs were installed with
`scripts/install-dev.sh` and run with `scripts/settings-device-tests.py
.device-backup/view-start-selection other-theme`, which walks the 12-hour clock, then the 24-hour
clock, and stops at the first walk that fails. Every restore passed.

| App | Step | Runs | Walks | Step ran | Step passed | Key | Word | Window |
|---|---|---:|---:|---:|---:|---|---|---|
| Without the fix | first: no hold, no window | 1 | 1 | 1 | 0 | at cursor | none on the strip | not recorded |
| Without the fix | window recorded, not checked | 2 | 2 | 1 | 0 | at cursor | **misplaced** | wrong, both |
| Without the fix | final | 3 | 3 | 3 | 0 | at cursor | **misplaced** | wrong, both |
| With the fix | final | 3 | 5 | 4 | 4 | at cursor | at cursor | right, both |
| With the fix | final, field update traced | 6 | 12 | 12 | 12 | at cursor | at cursor | right, both |

A run is one call of the runner; a walk is one clock's walk in it. The step ran in each walk that
reached it. Without the fix, every walk it ran in failed it, and the three runs of the final step
failed it the same way: the window wrong both ways, the key at the cursor, the taken word not,
and the control key at the cursor. In the first walk without the fix the strip had no word yet
when the step's input ran, which is why the final step holds for one. The second build's first
walk stopped before the step (below).

With the fix, 15 of 17 walks passed whole, and the step passed in all 16 it ran in. 15 of those
are in the walks' result receipts. The 16th is in the walk that stopped at the accent check
(below), which writes no result but ran the step before it.

## Other failures in the runs

Three walks stopped before or after the step, in steps this branch did not change:

* **`keyboard:field-start`, "the field's content was not published"**, once, in the first walk of
  the second build (without the fix): after the keyboard showed on the theme preview,
  `SettingsFieldStartDevice`'s collector saw no content within its wait. Its receipt listed no
  input-method window. The walk before it and every walk after passed that step, 22 of 23. Its
  show and hide moved to `SettingsKeyboardCapture` unchanged. E111.
* **`keyboard:field-update`, "no suggestions when the keyboard showed again in the same field"**,
  once, in the 12-hour walk of the third run with the fix: the re-show after a move made while the
  keyboard was hidden.
  That re-show is E93's case. Before the fix it published two contents, the wrong one and then the
  update's, and so began two requests; now it publishes one, and one dropped request leaves the
  strip on its actions. `SettingsFieldUpdateDevice` now names the session's states around both its
  shows, from `SettingsNlpTrace`, so the next failure says whether a request began and was dropped.
  E96 below.
* **`theme:keyboard-accent`**, once, in the 24-hour walk of the third traced run: changed 0.9949,
  repeat 0.0117, with the strip at the three captures named `actions/words/words`. That is E96,
  and the naming added in 2a8278bf4 answers its question: the first show's request was dropped,
  not slower than the capture. Of E96's two candidates, the one left is `NlpManager`'s configure
  landing after the content's request began.

## The device afterwards

The runner restored the device after each run, and no restore failed. The settings leftover check
(E91) ran on the device for the first time: after all 15 runs, the editor, importer and theme
trees each held 0 entries. After the last run, this branch's ordinary debug build went back on with
`scripts/install-dev.sh`, and `scripts/settings-device-baseline.py --verify` passed against the
baseline taken before the first. The emulator stayed up for the next item's runs.

## What is new

* **E110** (emulator): `FlorisImeService.onStartInputView` gives `InputRules.control` the selection
  `EditorInfo` gave at input start, which sets whether text is selected. A selection made or
  cleared between input start and view start leaves that wrong until the field's next update,
  which may not come at the view's start. Not seen; found by reading. Select text while the
  keyboard is hidden, show it, and check the keyboard's selection state before any update.
* **E111** (emulator): `SettingsFieldStartDevice` failed once in 23 walks with "the field's content
  was not published": the keyboard showed on the theme preview, and its collector saw no content
  in 12 s. Its receipt listed no input-method window. Not reproduced.
* E96 recurred, twice: once at the accent check, named a dropped request, and once at
  `SettingsFieldUpdateDevice`'s re-show, which this fix leaves with a single request.
