# A refresh read before the view started (E96)

2026-12-05. Branch `fix/configure-order`, stacked on `fix/view-start-selection` (e36b364d1, E93),
which is not on main yet. E96 asked why the strip sometimes showed its actions after a show: once
in 27 accent checks on field-start-selection's fix, and twice in 23 walks on view-start-selection,
once at the accent check, where the names showed a dropped request, and once at
`SettingsFieldUpdateDevice`'s show after a hidden move. On emulator-5556 (`aw_keyboard_ssd`,
Android 16), muted: a refresh of the suggestion session's settings, read before the keyboard's view
started and written after the view's request began, drops that request. `NlpManager` now reads and
writes a refresh under the lock a request begins under. A new device step forces the window: it
dropped 12 requests in 72 trials without the fix, and none in 240 with it.

1. [How a request was dropped](#how-a-request-was-dropped)
2. [The fix](#the-fix)
3. [The step](#the-step)
4. [Runs](#runs)
5. [The device afterwards](#the-device-afterwards)
6. [What is new](#what-is-new)

## How a request was dropped

The Rust session (`lib/rust/crates/nlp/src/session.rs`) holds the field's context, its settings
and content, and drops its pending request whenever `Session::configure` is given a different
context: the generation moves on, nothing is pending, and the candidates are cleared. Two kinds of
caller give it one:

* **A request.** `KeyboardManager` collects the field's content on `Dispatchers.Default` and calls
  `NlpManager.suggest` with the content as it reads it then. `suggest` holds `NlpManager`'s lock
  and calls `NlpState.begin`, whose `BEGIN_FOR` configures the session with the request's own
  context and begins the request in one call.
* **A refresh.** `NlpManager` collects the keyboard's state, the field's attributes and four
  settings on `Dispatchers.Default`, and on each change calls its `configure`, which read the
  field's content (`activeContent`, through the editor's gate) and then gave the session the
  context built from it. It held no lock between the two.

When the keyboard hides, the field's attributes go back to `Unspecified` and its content is
cleared. On the next show, `handleStartInputView` sets the attributes, and then runs the editor's
`START`, which reads the field and publishes its content, which begins the request. Setting the
attributes wakes the refresh, which reads the content the hidden keyboard left: empty. If its
thread then waits until after the request began, it gives the session the empty content's context,
which is not the request's, and the session drops the request. The request's job finds it no
longer pending and returns, and nothing asks again until the field changes: the strip shows its
actions.

Two other things make the window wider than the scheduling of one thread. The main thread asks the
session too, before it reads the field: `START`'s config asks `NlpManager.isSuggestionOn`, which is
the session's `POLICY`, so a busy session holds the main thread there and the refresh together.

The session's monitor hands over to its waiting threads in about the order they came, and the
refreshes come first, so the request usually goes last and survives. That is why the drop is rare:
it needs the refresh's thread held between its read and its write while the main thread starts the
view and the content's collector begins the request.

The completion of a request configures the session too (`COMPLETE_FOR`), with the content read
when the answer came, but only while that request is the pending one: an older answer cannot drop
a newer request. `getAutoCommitCandidate` configures it on the main thread, from a read made there,
and the main thread is the one that publishes the content. Neither was changed.

## The fix

`NlpManager.configure` is now `@Synchronized`: it reads the field's content and gives the session
the context built from it under the lock that `suggest` holds while it begins a request. A refresh
either writes before a request begins, and the begin then configures the session with the
request's context as it always did, or reads after it began, when the content it reads is the
request's or newer. Newer content was published after the request's, and its own collector begins
a request for it. Its parameters went too: no caller passed any.

The callers that now take the lock are the six collectors, `beginExternalRequest` and
`canApplyExternalRequest`; `suggestDirectly` and `clearSuggestions` held it already. The order the
fix adds, `NlpManager`'s lock and then the editor's gate and the session, is the order those two
already took. Nothing holding the gate or the session waits for `NlpManager`'s lock: the gate is
not reentrant, so a caller of `configure` under it would already hang, and `suggest`, the one
synchronized method that does not configure, is called only from the content's collector, after
its read.

`NlpManager.kt` kept its 289 counted lines, so its budget in `docs/jvm-ledger.tsv` did not change.

## The step

`SettingsConfigureOrderDevice` is the fourth step of `SettingsOtherThemeDevice`
(`keyboard:configure-order`), after `SettingsFieldSelectionDevice`, so it runs on both clocks. It
uses `SettingsHiddenField`, which gained a show that returns at once, `requestShow`, for a step
that holds something the show needs.

Each of its 20 trials shows the keyboard on a field holding a word being typed, checks the strip
shows words, and hides it. Then, holding the session's monitor, it:

1. flips the keyboard's half-width flag, a state no app code reads, and waits for a thread blocked
   inside `NlpManager.configure`: the state's refresh, holding the empty content;
2. asks the keyboard to show, and waits for the main thread to block, at `POLICY` from `START`'s
   config, which it records as code names;
3. waits for a second thread blocked inside `configure`: the refresh from the view's attributes.

It then lets the session go and, for 300 ms, takes it again and again, as a busy device's threads
would, so the waiting threads go in any order rather than the order they came. It flips the flag
back, waits for the keyboard to show, and expects the strip to show words. The step passes when
every trial held both refreshes and showed words. The receipt holds counts only: trials, each wait
met, and words shown. On a failure it also names the session's states around each trial, from
`SettingsNlpTrace`, as generations and counts. The fixture text is never reported.

The step finds the waiting threads by the name of `configure` in their stacks, and flips the flag
through accessors R8 removes from the fixture build, so `app/settings-fixture.pro` keeps those,
for the fixture build only.

The step is probabilistic without the fix: it holds every thread in the window, but whether the
request goes before a refresh is up to the monitor. With the fix it is not: a refresh holds
`NlpManager`'s lock from its read to its write, so the request cannot begin in between, whatever
the order.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
whose `checkFixtureReferences` found 0 misses each time; the first, before the keep rule, found 2,
the flag's accessors. The APKs were installed with `scripts/install-dev.sh` and run with
`scripts/settings-device-tests.py .device-backup/view-start-selection other-theme`, which walks the
12-hour clock, then the 24-hour clock, and stops at the first walk that fails. Every restore passed.

| App | Step | Runs | Walks | Trials | Refresh held | View refresh held | Words shown |
|---|---|---:|---:|---:|---:|---:|---:|
| Without the fix | waits for the request instead | 1 | 1 | 6 | 6 | 0 | 5 |
| Without the fix | the same, states traced | 1 | 1 | 6 | 6 | 0 | 6 |
| Without the fix | 50 ms of contention | 1 | 1 | 10 | 10 | 0 | 9 |
| Without the fix | 300 ms, both refreshes held | 1 | 1 | 10 | 10 | 10 | 8 |
| With the fix | 300 ms, both refreshes held | 3 | 6 | 120 | 120 | 120 | 120 |
| Without the fix | final | 3 | 3 | 40 | 40 | 40 | 32 |
| With the fix | final | 3 | 6 | 120 | 120 | 120 | 120 |

A run is one call of the runner; a walk is one clock's walk in it. Trials are counted from the
step's receipts, which a walk writes when its trials are done.

The first three builds' step waited for the request to block on the session, which it never does:
the main thread blocks first, at `POLICY`, before `START`. Each of those walks failed for that wait
alone, or for a drop as well, and the step's second wait is now the view's refresh. The fourth
build held both refreshes and dropped 2 requests in 10. The final step is that one, with its
counts renamed and its keep rule narrowed to what it reads: the first three runs with the fix kept
`NlpManager.suggest` too.

Every walk without the fix failed, at the step, on its first clock. In the final runs, the first
walk dropped 2 requests in 20 and the second 6 in 20. The third failed before its receipt, at a
trial's plain show, before the step held anything: the strip showed no words within 5 s. That is
the shape the accent check first saw; it was not traced. In all, 12 requests were dropped in 72
forced trials. 11 of the drops were traced. In 4, the request showed as pending at a generation
the session then moved past twice, with nothing pending and no words; in 7, the trace, which
samples the session, never saw it pending at all, and the generation moved on with no words.

With the fix, all 12 walks passed whole, the accent checks included, and every one of the 240
trials held both refreshes and showed words.

The failing walks also named where the main thread waited, as code names: 64 times of 66 at the
session's `POLICY`, from `NlpManager.isSuggestionOn` under
`EditorInstance.determineComposingEnabled`, and the other 2 times it was not blocked when the step
looked. The receipts counted it blocked in 70 of the 72 trials without the fix and 236 of the 240
with it.

## The device afterwards

The runner restored the device after each run, and no restore failed. After every run the
settings leftover check found the editor, importer and theme trees empty. After the last run, this
branch's ordinary debug build went back on with `scripts/install-dev.sh`, and
`scripts/settings-device-baseline.py --verify` passed against the baseline taken before the first.

## What is new

Nothing new is owed, and E96 is closed. Its recurrence at `SettingsFieldUpdateDevice`'s show after
a hidden move ([field-start-cursor](field-start-cursor.md#other-failures-in-the-runs)) was not
traced, but that show passes through the same window: it sets the field's attributes and then
publishes its content, as every show does. That step passed in every walk here, with the fix and
without.
