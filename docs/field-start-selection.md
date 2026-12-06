# A selection update before the keyboard shows (E92)

2026-12-05. Branch `fix/field-start-selection`, from 015a3642f. E92 asked whether a selection
update can reach the keyboard between a field's input start and its view start, and if one can,
whether it reopens the race fixed in c764ad1f1, where the field's own start dropped its first
suggestion request. It can, and it does: on emulator-5556 (`aw_keyboard_ssd`, Android 16), muted,
the strip showed its actions instead of the field's suggestions every time, with no race needed.
The field event now goes at input's start. A new device step fails without that and passes with
it.

1. [Where the update comes from](#where-the-update-comes-from)
2. [What a probe saw](#what-a-probe-saw)
3. [Why the strip lost its words](#why-the-strip-lost-its-words)
4. [The fix](#the-fix)
5. [The step](#the-step)
6. [Runs](#runs)
7. [An accent check after the move (E96)](#an-accent-check-after-the-move-e96)
8. [The device afterwards](#the-device-afterwards)
9. [What is new](#what-is-new)

## Where the update comes from

Android starts input for a field when the field takes focus (`onStartInput`), and starts the
keyboard's view when the keyboard shows (`onStartInputView`). With the keyboard already up, the
view starts straight after input. With it down, the view starts only when something shows the
keyboard: a tap, or the app's `showSoftInput`. Until then a field can hold focus, with input
started, while the keyboard stays down. A dialog or an activity that opens on a focused field
without showing the keyboard does this.

Selection updates come from the app's side of the connection, and
`FlorisImeService.onUpdateSelection` passes each one to the editor, whatever the view's state. So
does the editor itself:

* **Between input start and view start**, the editor already has the field's attributes
  (`AbstractEditorInstance.handleStartInput` sets `activeInfo`). The Rust editor's `UPDATE` reads
  the field and publishes its content, and `KeyboardManager`, which collects that content on
  `Dispatchers.Default`, starts the field's first suggestion request from it.
* **After the keyboard hides**, `handleFinishInputView` resets the editor and clears `activeInfo`,
  so an update publishes nothing until the view starts again.

## What a probe saw

A probe, never committed, opened an `EditText` in a dialog that keeps the keyboard hidden
(`SOFT_INPUT_STATE_ALWAYS_HIDDEN`), waited for input to start on it, moved the cursor with
`setSelection`, and then showed the keyboard with `showSoftInput`. The field's text was a fixture
with the cursor at the end of a word being typed, and was never reported. A
`Dispatchers.Unconfined` collector of the editor's content, running inside each publish on the
main thread, recorded which of `FlorisImeService`'s entry points was on the stack. The probe ran
three times; it recorded entry points, booleans and counts only.

| Cursor before the keyboard showed | Content published, in order | View's start published | Strip at the end | Runs |
|---|---|---|---|---|
| Not moved (control) | view | yes | words | 3 of 3 |
| Moved away and back to where input started; main thread held at the second update until its request began | update, update | no | **actions** | 3 of 3 |
| The same, not held | update, update | no | **actions** | 2 of 2 |
| Moved away | update, view, update | yes | words | 3 of 3 |
| Shown, moved, hidden, moved back while hidden, shown again | view, update, (none while hidden), view | yes | words | 3 of 3 |
| Shown, moved, hidden, shown again | view, update, view, update | yes | words | 3 of 3 |

The unheld variant ran in the second and third probes only.

## Why the strip lost its words

The update's request began on `Dispatchers.Default` at once; the keyboard showed later. When it
showed, `EditorInstance.handleStartInputView` sent the `FIELD` event first (the order c764ad1f1
set), which drops every request in flight and clears the strip's candidates. Then the editor's
`START` read the field at the selection `EditorInfo` gave when input started. With the cursor back
there, that content equalled the update's, so the content flow, which passes on only a change,
passed on nothing, and nothing asked again. With the cursor elsewhere, `START`'s content differed
(see E93 under [what is new](#what-is-new)), and its publish started a new request, so the strip
had its words.

It needs no race. Unheld, the update's request had begun, or had been answered, long before the
keyboard showed. Either way the field event dropped or cleared it.

## The fix

In 9535cc7f4, `FlorisImeService.onStartInput` sends the `FIELD` event
(`nlpManager.resetLearning()`), after it abandons any dictation and before
`EditorInstance.handleStartInput`, and `EditorInstance.handleStartInputView` no longer sends it.
It was first an override of `EditorInstance.handleStartInput`, which needed three counted lines
more than the JVM ledger allows that file; in the service it needs none. The runs below tested
both.

The event means input moved to another field (its doc in `NlpManager` and in the NLP crate says
so), and that is input's start: Android starts input once per field, while the view may start
many times for one field, at each show after a hide and at each change of the landscape extract
view (`onUpdateExtractingVisibility`), or never. Each content the new field publishes comes after
its input start, so no request for the field can be dropped by its field event. Input's start is
also where a dictation is already abandoned.

What else changes: when the keyboard is hidden and shown again in the same field, or the extract
view is turned on or off, the word learner keeps its last word and the tap trail keeps its taps.
They are positions in the same field, so keeping them is right. When an app replaces its field's
text with `setText`, `TextView` restarts input, and that still sends the event.

The other way, making the view's publish start a request even when its content is unchanged, was
not taken. A `MutableStateFlow` drops an equal value at the setter, and its collector skips a value
equal to the last one it handled, even across an `Unspecified` it never saw. So that way needs a
second path that starts a request at every view start, and it would keep forgetting the learner's
positions at every show of the same field.

## The step

`SettingsFieldUpdateDevice` is the second step of `SettingsOtherThemeDevice`
(`keyboard:field-update`), after `SettingsFieldStartDevice`, so it runs on both clocks. It turns
suggestions and the strip on for itself and puts them back.

1. It opens an `EditText` in a dialog that keeps the keyboard hidden, cursor at the end of the
   fixture text, and waits for input to start on it with the view not shown.
2. It moves the cursor away, and waits until that update's request has begun and finished.
3. With nothing pending, it reads the session's generation, then moves the cursor back. The
   collector holds the main thread inside that publish until the generation moves past the one
   read: the update's request has begun. The keyboard's own collector is notified before the
   test's, so a generation read at the publish could already be that request's.
4. It shows the keyboard, and checks that the view's start published nothing new, so the
   update's request is the one tested.
5. It waits up to 5 s for the strip to show the answer to the session's current request: nothing
   pending, the strip on its words, and candidates.
6. It hides the keyboard, moves the cursor, and checks that nothing was published. Then it shows
   the keyboard again in the same field and waits for words again. With no field event there now,
   this is the show it must still answer.

The receipt holds the hold's length, booleans and candidate counts. Each check sets the harness's
last step, which the failure receipt names.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`.
The APKs were installed with `adb install -r -t` and run with `scripts/settings-device-tests.py
.device-backup/field-start-selection other-theme`, which runs the walk on both clocks. Every
restore passed.

A run walks the 12-hour clock, then the 24-hour clock, and stops at the first walk that fails.

| App | Step | Runs | Walks passed | Where failed walks stopped |
|---|---|---|---|---|
| Without the fix | first version | 3 | 0 of 3 | 12-hour walk, waiting for the strip's words after the keyboard showed (3) |
| Fix in `EditorInstance` | first version | 3 | 4 of 5 | 12-hour walk, at the hold (1) |
| Fix in `EditorInstance` | first version, failure receipt with the input wait's state | 3 | 5 of 6 | 24-hour walk, at the hold (1) |
| Without the fix | final | 3 | 0 of 3 | 12-hour walk, waiting for the strip's words after the keyboard showed (3) |
| Fix in `EditorInstance` | final | 3 | 6 of 6 | none |
| Fix in `FlorisImeService` | final | 3 | 5 of 6 | 24-hour walk, at `theme:keyboard-accent`, after both field steps passed (1): [E96](#an-accent-check-after-the-move-e96) |
| Fix in `FlorisImeService` (committed) | final, accent check naming the strip | 3 | **6 of 6** | none |

In every walk that passed, the hold lasted 0 to 3 ms, the view's start published nothing new, the
strip showed 8 candidates, and showed 8 again when the keyboard came back in the same field.
`SettingsFieldStartDevice`, the step before, passed in all 46 walks of this branch that ran it,
probes included.

The first version of the step read its reference generation at the publish, after reading the
stack. On the fixed app it passed 9 walks of 11. The other 2 failed at its first check: the
keyboard's collector had begun the request before the test's collector read the generation, so
the hold saw no new one. Their receipts named the input wait, which had passed, because the check
set no last step of its own; the final version's checks each set one. The step was changed as in
step 3 above. `SettingsFieldStartDevice` reads its reference the same way, and its window is
recorded as E94.

## An accent check after the move (E96)

One walk of the second `FlorisImeService` run failed later than this branch's steps, at
`theme:keyboard-accent`: changed 0.9949, repeat 0.0117. That is runs 6 and 7's signature in
[settings-device-runs](settings-device-runs.md#the-keyboards-strip-again): the two red captures
differed only in whether the strip showed words or actions. Every passing walk gives a change of
exactly 0.9945, so the odd capture was the first red one, the step's first show.

Throwaway test builds, never committed, ran the walk up to that step and then showed the keyboard
on the preview field 16 to 20 times, red and blue in turn, recording at each capture the strip's
state, the pixel difference from the last capture of the same colour, and which entry points
published, with their times:

| Build | Probe | Shows | Strip on words | Same-colour captures that differed |
|---|---|---|---|---|
| Fix in `FlorisImeService` | plain | 32 | 32 | 0 |
| Fix in `FlorisImeService` | every core busy during each show | 32 | 32 | 0 |
| Main | every core busy during each show | 32 | 32 | 0 |
| Fix in `FlorisImeService` | busy, input restarted before each tap | 40 | 40 | 0 |
| Main | busy, input restarted before each tap | 40 | 40 | 0 |

The event order was the same on both builds. Each later show went
`onFinishInputView` (when the dialog opened), then `onStartInputView`'s field and content. Only
the first show passed through `onStartInput`: `onFinishInputView`, `onStartInput`, then
`onStartInputView`'s content 2 to 5 ms later. So the moved field event is on the first show's path,
4 ms or so ahead of where it was, and still before the content's request. The restart before each
tap did not reach the keyboard, so only the probes' first shows took that path: 6 on this build
and 4 on main's, all with words.

No cause was found. Two candidates, from reading, apply to both builds alike. First, the view's
start sets the field's attributes before it publishes the content. `NlpManager`'s collector of
those attributes, on `Dispatchers.Default`, builds the session's context from the content still
unset; if its thread is held between reading the content and configuring the session, the
configure lands after the content's request began, and a changed context drops the pending
request, with nothing to ask again. Second, an answer later than the capture's settling, two
identical screenshots 150 ms apart, would catch the strip on its actions. Since 2a8278bf4 the
accent check names the strip at each capture (words, actions, or a request pending) in its
failure, so the next one says which.

## The device afterwards

The runner restored the device after each run, and no restore failed. Then
`settings-device-baseline.py --verify` was run against `.device-backup/field-start-selection`,
taken at the branch's start. It reported the preferences file alone, and in it one key,
`smartbar__shared_actions_expanded`, which the walks may change (docs/settings-device-runs.md).
The other two files matched, and every stream was muted. `no_backup/editor` held 0 workspaces,
and there was no `files/settings-load-failure`. agent-device was closed, and the emulator was shut
down, with this branch's fixture build installed.

## What is new

* **E93** (emulator): when an update moved the cursor between input start and view start, the
  view's `START` read the field at the selection `EditorInfo` gave when input started, not where
  the cursor was. The content it published had the cursor's place wrong, and the composing region
  it set did not hold the cursor, in 2 of 2 probes that recorded it. The app's next update put
  both right one round trip later. A keyboard shown again after a hide was not affected: in both
  re-show scenarios of both probes, the view's content matched the field and its composing region
  held the cursor.
* **E94** (emulator): `SettingsFieldStartDevice` reads its reference generation at the publish,
  after the keyboard's own collector was notified. A request begun in between would fail it
  falsely. Not seen in 23 walks. The fix in step 3 does not carry over as it is: the field event
  at input start moves the generation between any earlier read and the view's publish.
* **E95** (emulator): found by reading the code, not seen. When the keyboard moves between two
  fields whose content is the same (two empty fields, say), and the content collector on
  `Dispatchers.Default` misses the `Unspecified` between them, it skips the new field's content as
  equal to the last it handled. The field event has cleared the strip, and nothing asks again. The
  window is the main thread's work between the two publishes, a few milliseconds of reads. A
  device step could hold `Dispatchers.Default` busy across a move between two empty fields.
* **E96** (emulator): one accent check of 27 on this branch's fix failed with the strip's
  signature, at the step's first show (see [above](#an-accent-check-after-the-move-e96)). Not
  reproduced in 104 probe shows on this build or 72 on main's. The check now names the strip at
  each capture; when it fails again, that says whether a request was dropped (actions) or was
  slower than the capture (pending).
