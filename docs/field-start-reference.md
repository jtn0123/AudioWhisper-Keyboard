# The field-start step's reference (E94, E111, E112)

2026-12-05. Branch `fix/field-start-reference`, stacked on `fix/field-move` (6719b8126, E95),
which is stacked on `fix/configure-order` (45d2eb303, E96) and `fix/view-start-selection`
(e36b364d1, E93); none is on main yet. E94 said `SettingsFieldStartDevice` reads the generation
its request must move past at the publish, after the keyboard's own collector was told of the
content, so a request begun in between would fail it falsely. On emulator-5556 (`aw_keyboard_ssd`,
Android 16), muted: it does, and a probe that lets the keyboard's request begin first fails the
step every time. The step now reads its reference before the field's input starts. E111, the
step's one unexplained failure, was this window: its receipt named a wait that had passed. A
second window, found while reading, let the step wait for a request the keyboard had already
replaced with an equal one; the step now takes that request's answer too (E112). All three are
changes to the test. The app is unchanged.

1. [The window](#the-window)
2. [E111](#e111)
3. [A replaced request (E112)](#a-replaced-request-e112)
4. [The change](#the-change)
5. [Runs](#runs)
6. [The device afterwards](#the-device-afterwards)
7. [What is new](#what-is-new)

## The window

The step shows the keyboard on the theme screen's preview field and holds the main thread inside
the publish of the field's content, from a collector of `publishedFlow` on
`Dispatchers.Unconfined`, until a suggestion request has begun. Then it waits for that request's
answer. It was written for the bug c764ad1f1 fixed: the field event, which drops every request in
flight, came after the publish and dropped the request the content had begun, with nothing to ask
again.

`KeyboardManager`'s collector of the same flow was subscribed first, so it is told of the content
first. It runs on `Dispatchers.Default`, and `resetSuggestions` begins the request there. The
step's collector runs inline, on the main thread, and only then read the session's generation as
the one a request must move past. Whenever the keyboard's thread had begun the request before that
read, the reference was the request itself. Nothing moved the generation again, so after 2 s the
hold gave up and the step failed at its check that a request began.

A read before the field's input starts cannot be the request, but between it and the publish the
generation moves more than once. The field event at input start is one move; the receipts below
count 4 or 5 moves from the reference to the request the hold took. Every state the failures'
traces show before that request was not pending. So the hold now counts a generation past the
reference only when its request is pending, or already answered with candidates. The field event's
move is neither, and a request answered before the hold first looked still counts.

## E111

E111 was the step's one failure in view-start-selection's 23 walks: "the field's content was not
published", with no input-method window in the receipt. That receipt's failure site, which the doc
did not report, is `SettingsFieldStartDevice.run:52`: the check that a request began, not the wait
for the content. A `check` sets no last step of its own, so the receipt named the wait before it,
which had passed. The content was published, and the 2 s hold saw no request past its reference.
That is this window's failure, and the three forced failures below give the same site and message.
One of the three also listed no input-method window, so that part of the receipt does not mean the
keyboard never showed.

The step's check now names itself, and a failure also names the session's states from the
reference on, from `SettingsNlpTrace`.

## A replaced request (E112)

The keyboard's collector asks for the content it reads from the editor's snapshot, not for the
value it was told of. A show from hidden clears the content at input start, which tells the
collector. If the collector runs that late, after the view's start has read the field, it asks for
the field's content; then it is told of the published content and asks again for the same. The
second request drops the first, and is answered. The hold takes the first pending request it sees,
so it could take the first, and the step then waited 12 s for an answer that never came.

That needs the collector delayed between being told and asking, and the hold to look before the
second request began. A probe build that sleeps the collector 30 ms on a cleared content, and 5 ms
after asking, made it happen in 4 of 6 walks with the reference moved, and 3 of 7 with the
committed step. The reference's place does not matter: the first request begins after the
publish, and a hold lasting 15 to 19 ms shows it. The three traced failures all showed the same
states: the request the hold took, pending, then the next request, pending, then that one
answered with 8 candidates.

The step now waits for the answer of the request it held for, or of a later one. The loss it looks
for still fails it: a request dropped by a field event, with nothing asked again, leaves the
session on a generation with no candidates. A probe that sends the field event again after the
view's content is published, as before c764ad1f1, failed the final step in every walk. Its traces
show the held request pending and then a later generation with no candidates and nothing pending.
The receipt says whether a later request answered (`later`).

## The change

In `SettingsFieldStartDevice`:

* The reference is read before `show()`. The hold takes a later generation whose request is
  pending, or answered with candidates.
* The check that a request began names itself, with the hold's length. The final wait names the
  hold's length and how far the generation moved. A failure names the session's states.
* The final wait takes the answer of the held request or of a later one.
* The receipt adds `answered_when_held`, `steps` and `later`: two booleans and a count.

The step went from 84 counted lines to 108.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and each found 0 misses in `checkFixtureReferences`. The APKs were installed with
`scripts/install-dev.sh` and run with `scripts/settings-device-tests.py
.device-backup/view-start-selection other-theme`. The runner walks the 12-hour clock, then the
24-hour clock, and stops at the first walk that fails. Every restore passed. A run is one call of
the runner, and a walk is one clock's walk in it. No probe was committed.

| Step | Probe | Runs | Walks | Passed | Failed at |
|---|---|---:|---:|---:|---|
| Committed | hold reads late | 3 | 3 | 0 | the check that a request began (3) |
| Reference moved | hold reads late | 3 | 6 | 6 | none |
| Reference moved | collector late | 4 | 6 | 2 | the final wait (4) |
| Committed | collector late | 4 | 7 | 4 | the final wait (3) |
| Final | collector late | 3 | 6 | 6 | none |
| Final | field event after the publish | 3 | 3 | 0 | the final wait (3) |
| Final | hold reads late | 1 | 2 | 2 | none |
| Final | none | 3 | 6 | 6 | none |

* **Hold reads late** sleeps the step's hold 40 ms before it reads anything, so the keyboard's
  request begins first. In all 8 walks that passed under it, the hold found that request already
  answered when it first looked, each with 8 candidates.
* **Collector late** is the E112 probe above. With the final step the answer came from a later
  request in 4 walks of 6.
* **Field event after the publish** is the probe above that brings back the bug c764ad1f1 fixed.

"Reference moved" is the step with only the E94 change; it gained the trace partway through the
collector-late runs. "Final" is the committed step.

With no probe, all 6 walks of the final step passed whole, the later field steps and the accent
check included. Each hold lasted 1 to 3 ms and took the request 5 moves past the reference, which
was the one answered, with 8 candidates.

## The device afterwards

The runner restored the device after each run, and no restore failed. After every run the
settings leftover check found the editor, importer and theme trees empty. After the last run, this
branch's ordinary debug build went back on with `scripts/install-dev.sh`, and
`scripts/settings-device-baseline.py --verify` passed against the baseline the earlier branches
used, which the device matched before the first run here.

## What is new

E94, E111 and E112 are closed, and nothing new is owed.
