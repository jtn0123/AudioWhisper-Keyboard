# Early stops in the editor and input suites (E123)

E18's run on 2026-12-06 had two device suites stop early with no stated cause
([settings-upgrade-device](settings-upgrade-device.md)). `editor` timed out at its caps wait on
Rust (`ready-caps`), and `input` timed out switching to Rust ("Renderer setting was not
persisted"). E123 owes both. Each now has a cause and a fix. Rerunning `editor` found a third
cause, in the probe, and a fourth stop that did not come back.

With all three fixes, 10 `editor` runs and one `input` run passed ([Runs](#runs)). E123 stays
open for the fourth stop alone, the word delete, which has not come back in 19 runs since.

All runs were on emulator-5558 (`aw_keyboard`), muted, with host load averages of 4 to 41 from
other sessions' builds.

## The renderer switch dropped a tap

`input` tapped the renderer switch, took the tap as done, and then waited for the preference. A
tap can be lost: 1 of 20 deep-linked switches left the row at its old state, and the wait ran
out. `a11y_device.set_switch` now reads the row's own checked state, which the probe's
accessibility service reports. It never taps a row already at the wanted state. A row still at
its old state 2 s after a tap is read once more and only then tapped again. Each tap's states go
to `switch-taps.json`, and each way of failing names its cause. With it, 60 of 60 switches
passed with no retap. `test_device_waits.py` covers it, under `:app:testDeviceWaits`.

## The caps wait: keys built from a batch's middle

The caps fixture restarts input on an empty sentence-case field, so the keyboard should show
capitals. In 12 of 20 `editor` runs it showed small letters and Shift off, and stayed so: the
tree still had a small E 30 s after the timeout. `capture()` now names what it last missed, and
that is what showed the stop is the keyboard's own.

`KeyboardManager.updateActiveEvaluators` runs on `Dispatchers.Default` and built the keys from
the live state. A field start edits that state in one batch on the main thread: `EditorInstance`
sets it unshifted, then the editor's start re-evaluates Shift. The start's own `activeInfo`
changes run the evaluators in that gap, so they read it unshifted. When the batch then ends on
the state dispatched before it, the `StateFlow` does not emit, nothing runs the evaluators
again, and the unshifted keys stay.

A traced build showed it. A stopped run's last restart:

```
10:51:36.491 view restart=true cursor=true
10:51:36.492 evaluator shift=unshifted dispatched=shifted_automatic
10:51:36.493 evaluator set shift=unshifted
10:51:36.493 evaluator shift=unshifted dispatched=shifted_automatic
10:51:36.494 effects START finish
10:51:36.494 evaluator set shift=unshifted
10:51:36.494 publish start caps=2 cursor=true composing=false
10:51:36.495 shift pressed=false auto=true locale=true caps=WORDS unshifted->shifted_automatic
```

No evaluator ran after the last line. A passed run's caps restart had no evaluator inside the
batch, so the keys kept the shifted state set just before it:

```
10:58:13.397 evaluator shift=shifted_automatic dispatched=shifted_automatic
10:58:13.398 evaluator set shift=shifted_automatic
10:58:13.408 reset
10:58:13.408 view restart=true cursor=true
10:58:13.413 effects START finish
10:58:13.415 publish start caps=2 cursor=true composing=false
10:58:13.415 shift pressed=false auto=true locale=true caps=WORDS unshifted->shifted_automatic
10:58:18.599 effects TYPE_CHAR begin,finish,commit,composing,end
```

The evaluators now read `ObservableKeyboardState.dispatched()`, a copy of the state last
dispatched, never a batch's half-done one. Every dispatch still runs them again.
`ObservableKeyboardStateTest` covers it. The trace was a local build only and is not in the
source.

## The composing stops: the probe missed a span change

Five runs stopped with "Editor renderer state differs" on a field's composing span, or
"External fixture must start while composing". The probe saves its digest when the field's text
or selection changes. A key is a commit and then `setComposingRegion`, and setting the span
changes neither, so the digest was right only if the commit's posted save ran after the span was
set. The probe's call recorder (below), which keeps its `InputConnection` calls by name, caught
one: on Compose, the url field's last `commitText` and its `setComposingRegion` came
13 ms apart, against 0 to 1 ms on every other key, and the digest saved between them said "not
composing". The keyboard had composed the word.

The probe now watches the field's text for span changes, through the `EditText`'s
`Editable.Factory`, and saves the digest again whenever the composing span differs from the one
it last saved.

A gap alone does not stop a run. On Rust, run 3's url field had 15 ms on its first key and
passed, because each later key saved the digest again. Only a late span on a field's last key
leaves the saved digest stale.

## The word delete that did not come back

One run stopped 15 s in, at "Expected exactly one word delete", on Compose. Its call trace has
exactly one `deleteSurroundingText`, so the hold sent one delete; how much it removed
was not recorded. It did not come back in the 19 runs after it. One guess, unconfirmed: under load the
keyboard can take the down late, so less than the long-press delay is left before the up, and the
hold deletes one character as a tap would. E123 keeps it owed until a run records the units
removed. The probe's `edits.json` records the units each change removed, so a stop whose run
keeps that file would settle it.

## Recording the probe's calls

`CallRecorder.java` keeps the calls that reach the probe's field, in order: each
`InputConnection` method's name, with fixed suffixes such as `:false` or `:down:delete`, its
uptime in ms, and whether the field is composing after it. It never keeps text, lengths,
offsets or key codes. It is off, with no wrapper on the connection, unless the probe starts with
`--ez recordCalls true`. From the harness, pass `extras=('--ez', 'recordCalls', 'true')` to
`Device.probe`.

Each EDITS broadcast then also publishes `files/calls.json`, tagged with the broadcast's request
id. Past a fixed limit the recorder only counts calls as dropped. Copy the file out with
`run-as`, then read it with

    python3 -I -B scripts/render-benchmark/calls.py calls.json --writes

It refuses any name that is not a method's name, so it cannot print a value. `--writes` leaves
out the reads, and the last line is the largest gap from a `commitText` to the
`setComposingRegion` after it. `:app:testCallTrace` runs its tests in the gate.

## Runs

| Build | `editor` runs | Passed | Caps | Composing | Word delete |
|---|---|---|---|---|---|
| before the keyboard fix | 16 | 2 | 9 | 4 | 1 |
| the same, traced | 4 | 1 | 3 | 0 | 0 |
| with the keyboard fix | 4 | 3 | 0 | 1 | 0 |
| with the probe fix too | 10 | 10 | 0 | 0 | 0 |

The first row includes E18's own stop. A fifth run with the keyboard fix hung in emulator-5558's
stall and is not counted. The last row ran after 5558 was restarted, with the call recorder on
and host load averages of 4 to 11. Each run kept 13 call traces, and the largest gap from a
`commitText` to its `setComposingRegion` was 5 ms. `input` ran once on the same build and
passed, and each of its 3 renderer switches took one tap.
