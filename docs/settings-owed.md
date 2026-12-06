# Settings items owed

2026-12-05. Branch `fix/settings-owed`, from main 95acb8763.

Four owed items, one commit each, each with a test that failed before its fix:

1. [Writes outlive their screen](#writes-outlive-their-screen)
2. [Edit nodes take accessibility actions as an EditText does (E33)](#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33)
3. [Restoring runs off the main thread, in its turn among the writes](#restoring-runs-off-the-main-thread-in-its-turn-among-the-writes)
4. [The `nlp-unlearn` fixture op uses the session's own undo](#the-nlp-unlearn-fixture-op-uses-the-sessions-own-undo)

## Writes outlive their screen

**Before.** `SettingsPlatform` drained its write queue in the activity's `lifecycleScope`. A
write already running finished, because `SettingsPreference` makes each Jetpref write
non-cancellable. But the plans queued behind it were lost when the activity was destroyed, and a
recreated activity started a second queue that ran beside what was left of the first.

**Now.** `SettingsWrites.kt` holds one `SettingsWriteQueue` for the process (`settingsWrites`),
drained in a process scope on the main thread. Every screen's `write`, `reset` and
`deleteEmojiHistory` plans go through it, so:

* a plan still waiting when its activity is destroyed lands all the same;
* a recreated activity's plans land after the old activity's, in the order queued;
* `pending` counts every screen's plans, so a screen does not refresh from a half-written store;
* each screen is told when the last plan lands, until its activity is destroyed. A destroyed
  screen is not told, and the queue no longer holds a reference to it.

**Test.** `SettingsWritesTest` uses the production model with a writer that holds the first
write. It queues three plans from one screen, destroys that screen's scope, queues a fourth from
a recreated screen, then releases the writer. All four land, in order. The recreated screen is
told; the destroyed one is not. With plans run in the screen's scope, as before, the test fails:
the recreated screen is never told, because the queued plans are lost.

**Mutations** (`settings-ui-mutations.py`, both caught):

| Case | Fault |
|---|---|
| `plans-run-in-the-screen` | each plan runs in its screen's scope, as before the fix |
| `gone-screen-told` | a destroyed screen stays attached and is told |

## Edit nodes take accessibility actions as an EditText does (E33)

**Before.** agent-device's `fill` failed on every Rust settings field with *Field focus was
refused*. Its helper asks the node for `ACTION_FOCUS`, checks `isFocused`, then sends
`ACTION_SET_TEXT`. The edit nodes offered neither focus action and never reported `isFocused`,
so the first step was refused. Two faults sat behind it:

* `ACTION_SET_TEXT` and `ACTION_SET_SELECTION` reached Rust with no field named, so they edited
  whichever field held the editor, not the node they were sent to.
* Rust's `FOCUS` with a field the screen does not show was refused, but still set the editor
  focused.

**Now.**

* Rust reports `focused` on an edit node while its field holds the editor and the editor is
  focused, and `RendererAccessibility` sets `isFocused` from it. A focused node offers
  `ACTION_CLEAR_FOCUS`; an unfocused one, `ACTION_FOCUS`, as an `EditText` does.
* `SettingsEditAccessibility.kt` maps the four actions to Rust's edit packets: `FOCUS` with the
  node's id, `BLUR`, and `SET` and `SELECT` with the node's id after their arguments. `FOCUS` also
  takes the view's input focus and shows no keyboard, as an `EditText`'s `ACTION_FOCUS` does.
* `SET` and `SELECT` with a field id hand that field the editor first, as a tap does, then run as
  before. The text goes through `Editor::replace` and `sync_field`, the same path as a commit from
  the keyboard, so the field saves and checks it as it does typing. The settings editor has no
  undo; nothing there changes.
* `FOCUS` with a field this screen does not show focuses nothing.

**Test.** `SettingsEditAccessibilityTest` drives the real native library on the dictation screen,
where the preview field holds the editor and the vocabulary field is saved:

* `ACTION_FOCUS` on the vocabulary node is taken, the node reports it, the preview does not, and
  the only effect is `restartInput`. `ACTION_CLEAR_FOCUS` takes it back. `ACTION_FOCUS` on an id
  the screen does not show is refused and leaves the editor unfocused.
* `ACTION_SET_TEXT` on the vocabulary node writes the same effect as selecting the field's text
  and committing the same string from the keyboard, with the same label and selection, and leaves
  the preview's text alone.
* `ACTION_SET_SELECTION` selects in the vocabulary node and leaves the preview's selection alone.

All three failed before the fix.

**Mutations** (`settings-ui-mutations.py`, all caught):

| Case | Fault |
|---|---|
| `set-ignores-the-field` | `SET` edits the field holding the editor, as before |
| `select-ignores-the-field` | `SELECT` selects in the field holding the editor, as before |
| `owner-reports-focus-unfocused` | an edit node never reports focus, as before |
| `unknown-field-focuses` | `FOCUS` on a field not shown still focuses the editor, as before |
| `set-text-names-no-field` | Kotlin's `ACTION_SET_TEXT` names no field |

**Device.** On `emulator-5558`, with agent-device's helper keyboard selected (agent-device refuses
text entry into the active keyboard's own app, E21), `fill` put a made-up four-letter query into
Select language's search. There was no refusal, the field held the query (compared by hash), every
one of the 13 language rows then visible matched it, and the raw snapshot showed the field
`focused`. With TalkBack turned on and bound, `fill` cleared the field and filled it again, with
the same counts. Whether TalkBack announces the field as editing and offers its editing options,
and whether Switch Access reaches it, could not be seen: the emulator runs without audio, so that
is E71. TalkBack was turned off again and the three accessibility settings compared equal to
their saved values; the field was cleared and the new subtype cancelled.

**What TalkBack says, 2026-12-05 (E71).** On `emulator-5558` at main `c58e0f0c0`, with TalkBack
on through the settings route and its log set to verbose for the run (only fixed words and
counts read from it), Select language's search was focused from blurred, once by a tap and once
by agent-device's `focus`. Each time the node reported `focused` and the keyboard showed, but
TalkBack received only content-changed events from the app and spoke one utterance, from a
windows-changed event, with *Showing*. Nothing named the field. The control, the probe's
`EditText` taking focus as the probe launched, sent `TYPE_VIEW_FOCUSED`; TalkBack moved its focus there and spoke an utterance
with *Editing*. The cause: `RendererAccessibility` sets `isFocused` but never sends
`TYPE_VIEW_FOCUSED` when an edit node takes the input focus, nor `TYPE_VIEW_TEXT_CHANGED` or
`TYPE_VIEW_TEXT_SELECTION_CHANGED` as its text and cursor change, which an `EditText` sends and
TalkBack speaks from. That is E100, since fixed
([settings-field-announce](settings-field-announce.md)). The taps were raw touch, which TalkBack's touch explorer does
not see ([stage3b](stage3b-results.md#talkback-through-the-settings-route-e13-2026-12-05)), so a
user's explore and double tap was not run. TalkBack's editing options need its menu gesture, and
Switch Access was not tried; both stay with E71.

**Switch Access, 2026-12-06 (E71).** On `emulator-5558` at main `7f62b0f2c`, Switch Access 1.16,
which the emulator already had as its own package, was turned on through Settings with
agent-device. Its setup guide was run with two switches and linear scanning. It took
agent-device's `hardware-button media-next` as *Next* and `media-play-pause` as *Select*. In use,
neither did anything:

* in the guide's Tic-Tac-Toe test, three *Next* presses drew no highlight and a *Select* marked no
  square;
* on Select language, three *Next* presses and a *Select* left the search field unfocused and the
  keyboard hidden.

Android's input dump shows why. All eight media key events it held were marked injected and none
filtered, though the accessibility input filter was on. Only events from an input device pass
through that filter. An injected event, which is what `adb shell input` and agent-device send,
skips it and goes to the focused window. So Switch Access never sees agent-device's keys. The guide
could take them only because its own screen receives a key as any window does. The public SDK has
no way around this: the `UiAutomation` stubs in the API 34 and 36 `android.jar` have no method that
injects into the filter. Whether Switch Access can focus the field and type into it stays with
E71.

**What a person needs.** A switch that is an input device:

* on the phone, a USB or Bluetooth keyboard or switch;
* on the emulator, its window with a hardware keyboard. `emulator-5558` runs with `-no-window` and
  `hw.keyboard=no`, so it has neither. The emulator console's key events would also work, but the
  device rules here bar them.

Assign two keys as *Next* and *Select*, with linear scanning. Then:

1. Open Languages & Layouts, then Add subtype. Cancel the presets and open Primary language.
2. Scan to Select language's search and press *Select*. If Switch Access offers a menu, note its
   actions and pick the one that focuses the field.
3. Expect the field to take the input focus and the keyboard to show.
4. Scan the keyboard's rows to a letter and press *Select*. Expect the field to hold one
   character and the list to filter on it.

One trap: on Switch Access's assignment screens, agent-device's `back` is a key press too, and the
screen assigned it as a switch. Leave those screens by the on-screen arrow.

**Afterwards:**

* The switches were cleared in Switch Access's settings, and it was turned off and unbound. Its
  own data, which can't be read here, may still record that the guide ran.
* The run had rewritten three secure settings: the enabled services, the subtype history and
  agent-device's helper key. Each was put back by hash.
* Switch Access had added `accessibility_soft_keyboard_mode`; it was deleted.
* All 372 settings then matched their hashes from before the run.
* The private baseline verified, our keyboard was the default, and no crash was logged.

## Restoring runs off the main thread, in its turn among the writes

**Before.** `BackupWork.apply` ran `BackupIO.restore` on the main thread, as Compose did:
importing the preferences file, clearing and copying the keyboard and theme folders, reading the
clipboard files and copying their media. A large clipboard could stall the screen. The restore
also ran beside the settings write queue: a write queued before it could land after the import,
and the screen could reload from a half-restored store.

**Now.** `BackupFiles.restore` runs the restore as one plan on the process's write queue
(`SettingsWriteQueue.exclusive`), with its work on the IO dispatcher:

* writes queued before the restore land first, and writes queued after wait for it;
* while it runs, `pending` counts it, so no screen reloads from a half-restored store; when it
  lands, each screen reloads once;
* the report still goes to the screen on the main thread, through the file work queue;
* a restore that throws reports how many steps ran, as before, and the queue runs on.

Nothing in the restore needs the main thread. The preference store is loaded at start-up on
`Dispatchers.Default`, and the import goes through the same store; the clipboard's changes are
queued to its own IO scope.

Backing up still ran on the main thread, as Compose's did. It was not part of this item. (Fixed
since: it takes the same turn, [settings-owed-2](settings-owed-2.md#backing-up-runs-off-the-main-thread-in-its-turn-among-the-writes).)

**Test.** `BackupRestoreTurnTest` uses the production model with a writer that holds the first
write, a thread named `main` and one named `io`:

* it queues a write, starts a restore that writes a preference itself (as an import does), then
  queues a second write. The restore waits for the first, runs on `io`, and the second write
  lands after it;
* a restore that throws after two steps reports `FAILED` with two steps, and a write queued
  after it still lands.

**Mutations** (`settings-ui-mutations.py`, which now counts this suite; all caught):

| Case | Fault |
|---|---|
| `restore-skips-the-queue` | the restore runs beside the queue, as before |
| `restore-on-main` | the restore runs on the main thread, as before |
| `restore-failure-stops-the-queue` | a restore that throws ends the queue and never reports |

**Device.** On `emulator-5558`, with this branch's build: a switch was turned on, *Back up* saved
the preferences and both extension groups to Downloads (1,509 bytes), the switch was turned off,
and a Merge restore of that file said it succeeded and closed to Other. The switch was on again.
No crash or ANR was logged. The switch, the backup file and the preferences file were then put
back as they were before the checks, compared by hash; the preferences kept the version line the
install had updated.

## The `nlp-unlearn` fixture op uses the session's own undo

**Before.** `FixtureInstrumentation`'s `nlp-unlearn` called `NlpManager.unlearnAutoCorrection(0)`,
which ae452c49b removed, so the op threw and `scripts/render-benchmark/nlp-learning.py` failed at
that step. The step unlearned the typed word it had just learned.

**The equivalent.** Since ae452c49b the NLP session has one way to take a learning back: a
backspace straight after an auto-correction. The delete plan's `DELETE_UNDO_AUTO` calls
`KeyboardManager.undoAutoCorrection`, and the session puts back what was typed, keeps it from being
corrected again, and unlearns the correction (`WordLearner::undo`). A plain typed word has no undo
any more, so the step now undoes an auto-correction instead:

* the typed word is still learned and checked (a fixed made-up word and a space);
* then `teh` and a space, with auto-correct pinned to `NORMAL`, and the store must change;
* `nlp-unlearn` sends a backspace through the keyboard's own `InputEventDispatcher`, as a key
  press does, and the store's digest must return exactly to its value before the correction.

The undo also keeps `teh` as typed, so a second pass would learn it as typed rather than correct
it (E39's trap). The script now installs the canonical stores (`store-session.py`) before each
renderer, which also makes both renderers start from the same digests, as the final comparison
needs. The first run on `emulator-5558` failed on the Rust pass for exactly that reason; the
Compose pass had passed.

**Run.** On `emulator-5558`, with this branch's debug build and its `-PrendererFixture=true` test
APK: "Both renderers: typed word learned, auto-correction learned and undone, incognito unchanged,
password candidates=0". The script injects its own `adb` input, as it always has. The device's own
learned and kept-as-typed files were saved before and put back afterwards, checked by hash.

## Device check

On `emulator-5558` (`aw_keyboard`, Android 16, run without audio), with this branch's debug build
installed by `scripts/install-dev.sh` and its `-PrendererFixture=true` test APK by `--probe`. Each
item's results are in its section above. Both renderers drew their keys in `nlp-learning.py`'s
captures, the Rust settings screens drew throughout, and our keyboard drew over the settings home
screen at the end. No crash or ANR was logged. Afterwards our keyboard was the input
method again, and the preferences, the accessibility settings and the learned and kept-as-typed
files matched their saved copies by hash.
