# A move between fields with the same content (E95)

2026-12-05. Branch `fix/field-move`, stacked on `fix/configure-order` (45d2eb303, E96), which is
stacked on `fix/view-start-selection` (e36b364d1, E93); neither is on main yet. E95 asked whether a
move between two fields with equal content, made while the keyboard's content collector on
`Dispatchers.Default` is busy, leaves the strip without suggestions. On emulator-5556
(`aw_keyboard_ssd`, Android 16), muted: it does, and a busy collector is not needed. A move to a
field whose content equals the last field's asked for no suggestions whenever the collector missed
the cleared content between them, which it did on an idle device too. The keyboard now publishes
the content with how many times it was cleared. A new device step fails without that and passes
with it.

1. [Why no request came](#why-no-request-came)
2. [The fix](#the-fix)
3. [The step](#the-step)
4. [Runs](#runs)
5. [The device afterwards](#the-device-afterwards)
6. [What is new](#what-is-new)

## Why no request came

`KeyboardManager` asks for suggestions from a collector of the field's published content, on
`Dispatchers.Default`: each content it hears of calls `resetSuggestions`, which begins a request
for the content as it is then. The content was a `StateFlow<EditorContent>`, and a collector of a
state flow hears only of a value unlike the last it heard of; values set while it is busy are
merged into the last.

A move to another field with the keyboard shown goes through `FlorisImeService.onStartInput`, then
`onStartInputView`, in one message on the main thread. `onStartInput` sends the session the field
event, which drops its request and clears the strip, and `handleStartInput` sets the content to
`Unspecified`. `onStartInputView` then reads the new field and publishes its content. The
collector, on another thread, often runs only after both, and then hears only of the new field's
content. When that equals the last field's, it hears of nothing, and nothing asks for the new
field's suggestions: the strip stays empty until the field changes.

Equal content needs equal text and an equal selection, composing region and word at the cursor,
as two empty fields have, or two fields holding the same text with the cursor in the same place.
Whether the collector hears of the cleared content in between is up to the scheduler. Of the 22
moves below made without the fix and with nothing held, on an otherwise idle emulator, one missed
it.

A hide clears the content too, through `reset`, and a show in the same field then publishes the
same content again. Those are two messages, a hide and a show apart, and the collector normally
hears of each in turn; the fix below covers that path as well.

## The fix

`AbstractEditorInstance` now publishes `publishedFlow`, a state of the content with how many times
it was cleared, in place of `activeContentFlow`. Every place that set the content calls
`setContent`, which counts a clear whenever the content is `Unspecified`. So the new field's
content, though equal to the last field's, comes with a higher count, and a collector that missed
the clear still hears of it. Between clears the count does not move, so there the collector hears
of exactly what it heard of before.

`KeyboardManager`'s collector, `SettingsFieldStartDevice` and `SettingsFieldUpdateDevice` collect
`publishedFlow` instead. Nothing else read the old flow, so it went; kept for the tests alone, R8
removed its getter from the fixture build, which `checkFixtureReferences` caught. The two steps
collect the same flow as the keyboard, as before, so the keyboard's collector is still told of a
content before theirs.

`AbstractEditorInstance.kt` grew by 4 counted lines, and its budget in `docs/jvm-ledger.tsv` was
raised from 155 to 159, with the reason in its note. `KeyboardManager.kt` kept its count.

## The step

`SettingsFieldMoveDevice` is the fifth step of `SettingsOtherThemeDevice` (`keyboard:field-move`),
after `SettingsConfigureOrderDevice`, so it runs on both clocks. `SettingsHiddenField` can now
open a pair of fields, the second below the first and holding the same text, and move focus from
one to the other with the keyboard shown.

The step opens the pair, shows the keyboard on the first and waits for words, then makes 12 moves,
there and back in turn: two held, two free, and so on. A held move holds every
`Dispatchers.Default` thread on a latch while focus moves, until the keyboard's view has started on
the other field, and then lets them go; a task sent to `Dispatchers.Default` once the hold began
must not run before that, which shows the hold held. A free move holds nothing. After each move the
strip must show words within 5 s. The receipt holds counts only: moves, held moves, holds that
held, moves whose content equalled the last field's, and moves that showed words, held and free.
On a failure it also names the session's states around each move, from `SettingsNlpTrace`. The
fixture text is never reported.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`.
The first build with the fix found 1 miss in `checkFixtureReferences`, the old flow's getter
(above); every other found 0. The APKs were installed with `scripts/install-dev.sh` and run with
`scripts/settings-device-tests.py .device-backup/view-start-selection other-theme`, which walks the
12-hour clock, then the 24-hour clock, and stops at the first walk that fails. Every restore passed.

| App | Step | Runs | Walks | Held moves | Words after | Free moves | Words after |
|---|---|---:|---:|---:|---:|---:|---:|
| Without the fix | 6 moves, all held | 1 | 1 | 6 | 0 | 0 | 0 |
| Without the fix | 8 moves, held and free | 1 | 1 | 4 | 0 | 4 | 3 |
| Fix, clear count held at 0 | final, 12 moves | 3 | 3 | 18 | 0 | 18 | 18 |
| With the fix | final, 12 moves | 3 | 6 | 36 | 36 | 36 | 36 |

A run is one call of the runner; a walk is one clock's walk in it. The first two builds were the
app before the fix. The final runs without it are the fix's own code with the clear count held at
0, which hears of content as the old flow did, so the step and the two other field steps collect
the same flow in both.

Every hold held: the probe sent to `Dispatchers.Default` ran only once it was let go, in all 64
held moves. Every move's content equalled the last field's.

Without the fix, every walk failed at the step, on its first clock, and no held move showed words,
28 of 28. The traces show why: the field event moves the session on and clears the strip, the
refresh moves it again, and no request follows. Free moves showed
words in 21 of 22; the one that did not, in the second build, has the same trace, from a strip that
had shown words.

With the fix, all 6 walks passed whole, the field-start, field-update and accent checks included,
and every move showed words, held or free: 72 of 72.

## The device afterwards

The runner restored the device after each run, and no restore failed. After every run the
settings leftover check found the editor, importer and theme trees empty. After the last run, this
branch's ordinary debug build went back on with `scripts/install-dev.sh`, and
`scripts/settings-device-baseline.py --verify` passed against the baseline taken before the first.

## What is new

Nothing new is owed, and E95 is closed.
