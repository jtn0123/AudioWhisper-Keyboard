# Whether text is selected, at the view's start (E110)

2026-12-05. Branch `fix/control-start-selection`, from b9beedfb0. E110 asked whether the
keyboard's view start, which set whether text is selected from the selection `EditorInfo` gave
when input started, leaves that wrong after a selection made or cleared in between, until the
field's next update. On emulator-5556 (`aw_keyboard_ssd`, Android 16), muted: it does, both ways,
and no update came to set it again. Copy stayed disabled with text selected, or enabled with
none. The view's start now takes it from the field's selection, read once for the editor's start
too. A new device step fails without that and passes with it.

1. [What the bit does](#what-the-bit-does)
2. [What the view's start did](#what-the-views-start-did)
3. [The fix](#the-fix)
4. [The step](#the-step)
5. [Runs](#runs)
6. [The device afterwards](#the-device-afterwards)
7. [What is new](#what-is-new)

## What the bit does

Field 5 of the keyboard's state says whether the field has text selected. It enables the Copy and
Cut keys, in `KeyboardComputingEvaluator.evaluateEnabled` and in the Rust key graph
(`keygraph::compute::enabled`), and so the strip's Copy and Cut actions, which the smartbar's
evaluator computes from a snapshot of the state. Nothing else reads it.

## What the view's start did

`FlorisImeService.onUpdateSelection` sets the bit from every selection update, and the keyboard
hears those while it is hidden, once input has started: the step's first attempt finds the bit set
before the keyboard shows. `onStartInputView` then set it again: `InputRules.control`
(`CONTROL_START`) took `EditorInfo`'s initial selection, which is the field's when input started.
A selection made or cleared since was heard, then undone when the keyboard showed.

E110 expected the field's next update to set it right, and said it may not come. It did not come in
either case: any update sets the bit from the field's selection, and a second after the keyboard
showed the bit was still wrong. So it stays wrong until the selection changes again.

That needs a field whose selection changes between its input start and the keyboard showing, as
when an app selects text in a focused field while the keyboard is hidden. How often that happens
was not measured.

## The fix

E93 made the editor's start read the field's selection with `getSurroundingText(0, 0, 0)`. That
read is now `AbstractEditorInstance.fieldSelection`: the field's selection, or `EditorInfo`'s when
the field cannot say where its text starts. `onStartInputView` reads it once and gives it to both
`CONTROL_START` and `handleStartInputView`, which takes it as a parameter, so the start asks the
app once, as before. `onUpdateExtractingVisibility` starts the view without one, and reads it, as
before.

`AbstractEditorInstance.kt` grew by 3 counted lines and `FlorisImeService.kt` by 1; their budgets
in `docs/jvm-ledger.tsv` rose from 159 to 162 and from 434 to 435, with the reasons in their notes.
`EditorInstance.kt` kept its count.

## The step

`SettingsFieldSelectedDevice` is the sixth step of `SettingsOtherThemeDevice`
(`keyboard:field-selected`), after `SettingsFieldMoveDevice`, so it runs on both clocks. It makes
two attempts on `SettingsHiddenField`, which now opens with a given selection:

1. **Made:** the field opens with the cursor at the end of its text, and the first word is
   selected.
2. **Cleared:** the field opens with the first word selected, and the cursor goes to the end.

Each changes the selection with the keyboard hidden, waits until the keyboard's content has the
new selection, and shows the keyboard. It reads whether the keyboard has text selected three
times: while hidden; as the main thread's next message once the view's start has read the field,
before the field can answer anything the start asked of it; and a second after the keyboard
showed, with whether the strip's Copy action is enabled. Each must match the field.

E93's field that reports the view's read is now `SettingsReadField`, in `SettingsHiddenField.kt`,
shared by both steps. The receipt holds 8 booleans, and the fixture text is never reported.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`.
The first with the step found 1 miss in `checkFixtureReferences`: R8 had removed
`TextKeyData.CLIPBOARD_COPY`'s getter from the fixture build, so the step builds Copy's key from its
code. Every other build found 0. The APKs were installed with `scripts/install-dev.sh` and run with
`scripts/settings-device-tests.py .device-backup/view-start-selection other-theme`, which walks the
12-hour clock, then the 24-hour clock, and stops at the first walk that fails. A run is one call of
the runner, and a walk is one clock's walk in it.

| App | Runs | Walks | Passed | Hidden | At the start | A second later | Copy right |
|---|---:|---:|---:|---:|---:|---:|---:|
| main (b9beedfb0) | 2 | 2 | 0 | 4 of 4 | 0 of 4 | 0 of 4 | 0 of 4 |
| With the fix | 3 | 6 | 6 | 12 of 12 | 12 of 12 | 12 of 12 | 12 of 12 |

Each count is of attempts, two to a walk. On main, the keyboard heard every change while hidden,
and the view's start undid every one; both walks failed at the step, on the 12-hour clock. With the
fix, all 6 walks passed whole, the other field steps and the accent check included.

## The device afterwards

The runner restored the device after each run, and no restore failed. After every run the
settings leftover check found the editor, importer and theme trees empty. After the last run, this
branch's ordinary debug build went back on with `scripts/install-dev.sh`, and
`scripts/settings-device-baseline.py --verify` passed against the baseline the earlier branches
used, which the device matched before the first run here.

## What is new

E110 is closed, and nothing new is owed.
