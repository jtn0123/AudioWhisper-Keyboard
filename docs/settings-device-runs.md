# Settings device runs (E20, E23, E25, E51)

2026-12-05. Branch `fix/settings-device-runs`, from ccb3abb70, rebased onto 7d901d201. Three
instrumented checks compiled but had never run: `SettingsOtherThemeDevice`'s Back up and Restore
step (E20) and its theme manager step (E23), and `scripts/settings-device-tests.py crash` since
the runner began making the failure file itself (E51). One was missing: a step that drives the Rust theme editor's Save (E25).
All four ran on emulator-5556 (`aw_keyboard_ssd`), muted, and passed. On the way, the theme walk
found a race in the keyboard: a field's first suggestions could be dropped by the field's own
start. It is fixed, with a device step that fails without the fix.

1. [How they ran](#how-they-ran)
2. [What failed, and why](#what-failed-and-why)
3. [E20 and E23](#e20-and-e23)
4. [E51](#e51)
5. [E25: the theme editor's Save](#e25-the-theme-editors-save)
6. [Proof that the step catches a broken Save](#proof-that-the-step-catches-a-broken-save)
7. [The keyboard's strip, again](#the-keyboards-strip-again)
8. [The final runs](#the-final-runs)
9. [The device afterwards](#the-device-afterwards)
10. [What is new](#what-is-new)

## How they ran

Before the first run, `scripts/settings-device-baseline.py emulator-5556
.device-backup/settings-device-runs` saved the device's settings to restore from. Each build was:

```
./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest
scripts/install-dev.sh emulator-5556
adb -s emulator-5556 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

The flag matters. Without it the app has no `SettingsInstrumentation`, and the tests cannot start.
The first install was made without it. Each run was:

```
ANDROID_SERIAL=emulator-5556 AGENT_DEVICE=<agent-device> SETTINGS_AGENT_CLOSED=1 \
SETTINGS_RECEIPTS=<dir> scripts/settings-device-tests.py .device-backup/settings-device-runs MODE
```

`other-theme` runs `SettingsOtherThemeDevice` once with a 12-hour clock and once with a 24-hour
clock. `crash` runs in light, then in dark. Before each run, between runs, and at the end, the
runner restores the baseline's files and checks them (`SettingsDevice.cleanup`). The receipts hold
counts and booleans only.

## What failed, and why

| Run | Failed at | Cause | Fix |
|---|---|---|---|
| 1 | `choose:Theme mode:Always night`: `NoSuchMethodError` | The debug app is shrunk by R8. It had inlined `ThemeManager.ThemeInfo`'s name getter and removed it, and the step reads it to check which theme the keyboard made active. | `settings-fixture.pro` keeps `ThemeInfo` (e03d0563c). |
| 2 | `theme:manager:Night theme`: the theme's row never appeared | `manager()` waited for the theme's row before scrolling to it, and the night theme it picks is below the fold. | It waits for the manager's own first row, *Create theme extension*, then scrolls (fa4a2893c). |
| 2, 3, 4 | The restore check | See below. | The strip's state is left out of the comparison (e4d3b0f5f). |
| 6, 7 | `theme:keyboard-accent` | A field's first suggestion request could be dropped by the field's own start. See [the keyboard's strip, again](#the-keyboards-strip-again). | `EditorInstance` reports the field before it publishes the content (c764ad1f1) |
| A repeat with that fix | `keyboard:field-start`: the keyboard did not show | The new step made the walk's first keyboard show come about 2 s after `am instrument` restarted the process. Android serves no field focused within 3 s of the keyboard's rebind (`TIME_TO_RECONNECT`). | The walk's keyboard wait is `SettingsHarness.awaitIme`, which starts input again while no keyboard has come (c764ad1f1) |

After run 1, every method and field the test APK calls in the app's own packages was compared with
what the fixture APK defines (`apkanalyzer dex packages`). No other member the settings tests call
was missing. The comparison is now a build check that every fixture build of the test APK runs
([fixture-references](fixture-references.md), E90).

### The restore check and the strip's state

Runs 2, 3 and 4 each failed the restore check, every file exact but the preferences file, and in it
one line: `smartbar__shared_actions_expanded`. Run 3 passed its 12-hour walk and failed the restore
before the 24-hour one. Run 4 failed the first restore, before any test ran.

The value is the keyboard's state, not a choice. This fork has no preference that sets it. Each
time the keyboard starts, `NlpManager` writes it from what the strip shows (`NlpState.expanded`,
which Rust's `Session::expanded` sets). The restore writes the original bytes while the app is
stopped, binds the keyboard again, and checks the files once they stop changing for 1.5 s. The
keyboard's first write can land after that. Run 4 pressed Home first, to rule out the test app's
focused field starting the keyboard. It made no difference.

`SettingsDevice` now compares the preferences file without that line. Every other line, and every
other file, must still match byte for byte.

Since E4 it leaves out `smartbar__shared_actions_expand_with_animation` too. `NlpManager` sets it
false in the same write, and `Smartbar` sets it true again when the strip next draws. A start file
saved while the strip was drawn holds true, so its restore passed only when the keyboard's write
came after the check. From follow-up 4's start, on emulator-5558 on 2026-12-06, it passed at 18:06
and failed at 20:13 ([settings-final-source, E4](settings-final-source.md#e4-the-group-1-walk)).

## E20 and E23

Run 5, at the E25 commit, passed on both clocks. Each clock's receipt:

| | 12-hour | 24-hour |
|---|---|---|
| Screens audited | 8 | 8 |
| Accessibility violations | 0 | 0 |
| Other (Back up and Restore open their Rust screens, and Back returns) | passed | passed |
| Day theme manager | passed | passed |
| Night theme manager | passed | passed |
| Keyboard accent: pixels changed / repeat | 0.9945 / 0 | 0.9945 / 0 |
| Restore | passed | passed |

E20's step opens *Back up data* and *Restore data*, waits for each Rust screen, and goes back. E23's
picks the day and night themes on the Rust manager and waits for the keyboard's preview to start
and end.

## E51

`settings-device-tests.py crash` ran end to end and passed in light and in dark. Before the
application starts, the runner creates `files/settings-load-failure`, so the native library's load
fails first.

| | Light | Dark |
|---|---|---|
| Native load failure forced | yes | yes |
| Crash screen without the library, not Compose | yes | yes |
| Crash screen's theme: night / follows the platform | no / yes | yes / yes |
| Details copied sanitised, clipboard restored | yes | yes |
| Keyboard falls back with a notice; process survives 3 show and hide cycles | yes | yes |
| Spell checker inert; subtypes restored | yes | yes |
| Crash reports kept | 1 | 1 |
| Restore | passed | passed |

It passed the same way at the final build, and in one more run before that.

## E25: the theme editor's Save

`SettingsThemeEditorDevice` is the last step of `SettingsOtherThemeDevice`:

1. On the day manager, *Create theme extension*, then *Add*, *From existing*, *Floris Day* and
   *Create*. The extension editor makes a workspace in `no_backup/editor/<uuid>`, with the theme's
   stylesheet copied in.
2. *Edit* (Compose's *Manage component*) opens the Rust theme editor in `ThemeEditorActivity`.
   The step deletes the first property, waits for the undo bar, and taps *Save*.
3. Back on the extension editor, it reads the stylesheet back from the workspace.
4. *Cancel*, then *Discard* in the *Unsaved changes* dialog, must leave no workspace.

The check is on the file. The copy is the bundled file, which spells values its own way (`#rrggbb`,
one padding for four sides). Save writes them as the app's `SnyggStylesheet` writer does. So the
copy is put through that writer before the comparison, and the saved file is read as it is. Each
property of each rule (a font's source sets by place) must be as it was, but for exactly one
removed, in `@defines`, where the editor lists the first property. None may be added and none
changed.

Run 5, both clocks: 264 properties before, 263 after, 1 removed, the rest unchanged, and no
workspace left.

A workspace outlives the process, and the app's start does not clear it: that is how an edit
survives the process (stage4-extensions, part 3). So a step that fails before its Discard deletes
the workspace it made, in a `finally`. It first checks that there was none, so every workspace
there is its own.

## Proof that the step catches a broken Save

Two one-off mutants, each built with `-PsettingsFixture=true`, installed and run with
`other-theme`, then reverted with `git checkout`:

| Mutant | Where | Result |
|---|---|---|
| Save writes no file | `SettingsThemeEditor.themeEditorSaved`: `file.writeText(p[3])` deleted | Failed at `theme-editor:save`: "the workspace's stylesheet is unchanged after Save" (`SettingsHarness.waitFor:42`) |
| Save writes the theme as it was loaded | Rust `save_theme`: the rules reset to `e.base`'s before the JSON is built | Failed at `theme-editor:save`, in the check that Save removed exactly the deleted property (`SettingsThemeEditorDevice.edit:60`) |

The second mutant's file did change, because the app writes values in another form than the
bundled copy. So the wait passed and the property check caught it. Its native library's hash
differed from the clean build's (`2affcbc3` and `b85ef310`), so the mutant was the one that ran.

The first mutant's failure left its workspace on the device, which is how the `finally` above came
about. It was removed by hand (`run-as rm -rf`). The second mutant ran with the `finally`, and left
0 workspaces.

## The keyboard's strip, again

Run 6 was the first run with the `finally`. It failed at `theme:keyboard-accent`. That step shows
the keyboard under a red accent, then blue, then red again. The two red captures must differ in
under 0.2% of the keyboard's pixels. They differed in 1.17%, though red against blue changed
99.49% as it should. The step had passed in all six walks before it. Run 7, on a fresh install,
failed the same way, and so did a run against a logging build of the app (below).

Three one-off test builds, never committed, narrowed it to the strip:

1. **Eight cycles of red, blue, red**, each with one more capture 3 s later. All 24 comparisons
   had 0 differing pixels. The failure did not come back.
2. **The strip's expanded state flipped by hand.** This changes 10,571 pixels, which is 0.0117 of
   the band, all in rows 16 to 105 of 838: the strip. Run 6's repeat was 0.0117 too. So its two red
   captures differed only in whether the strip showed its words or its actions.
3. **That state, timed from each tap on the preview field.** It changed once at every show, 18 to
   58 ms after the tap, in all 9 shows.

So one red show ended with the field's suggestions on the strip, and the other with its actions.

### The cause: a field's first request was dropped

The cause is in the keyboard, not the test. When a field's view started,
`EditorInstance.handleStartInputView` did two things in this order:

1. It published the field's content (`AbstractEditorInstance.publish`). `KeyboardManager` collects
   that content on `Dispatchers.Default`, and asks for the field's first suggestions from there.
2. It told the NLP session that the field had changed (`nlpManager.resetLearning()`, the `FIELD`
   event, which B12 added in 31c9eb168). Besides forgetting the last field's learned positions and
   taps, the event drops every suggestion request in flight (`Session::invalidate`).

If the main thread reached step 2 first, the request began after it and was answered. If the other
thread began the request first, step 2 dropped it, and its `READY` check was refused. Nothing asked
again, so the strip showed its actions instead of the field's suggestions until the next edit.
Which thread won varied from show to show.

A one-off app build, never committed, logged each request's begin, its `READY` check and its
answer, with generations, counts and hashes only. In a run that failed, the failing show's request
began 4 ms after its view started, and its `READY` check, 9 ms later, was refused. No answer and no
other request followed until the keyboard hid. In the shows that passed, the request was answered.

**The fix** (c764ad1f1): the `FIELD` event goes first, before the content is published. It
carries no content, so sent earlier it says the same thing. It has since moved earlier still, to
input's start, because a selection update can publish the field's content before the view starts
(E92, [field-start-selection](field-start-selection.md)).

**The test** is `SettingsFieldStartDevice`, now the first step of `SettingsOtherThemeDevice`
(`keyboard:field-start`). It opens the theme screen and shows the keyboard on the preview field. A
`Dispatchers.Unconfined` collector of the editor's content runs on the main thread inside the
publish, and holds that thread there until a suggestion request newer than the hold has begun: one
whose generation the session's `READY` accepts. That makes the losing order certain. Then the step
waits for that same request's answer: the session still at its generation, nothing pending, the
strip on its words, and candidates. A dropped request moves the session to a later generation, so
a later request cannot stand in for it. The step turns suggestions and the strip on for itself and
puts them back.

| App | Runs | Result |
|---|---|---|
| Without the fix | 3 | Each failed at `keyboard:field-start`: "the field's first request was never answered", after a request had begun during the hold |
| With the fix | 3 | Two passed both clocks: the hold lasted 1 to 2 ms, and the request was answered with 8 candidates; keyboard accent changed 0.9945, repeat 0. One passed its 12-hour walk the same way, and its 24-hour walk failed before the hold: the keyboard never came up (see [what failed](#what-failed-and-why)) |

All six used the same test APK. The step runs first, so a run without the fix stops there, before
the accent step. Then the keyboard wait was fixed, and the branch was rebased onto 7d901d201; the
final runs are below.

Before the cause was found, the test was changed instead: `keyboardPixels` waited for no request
in flight before each capture. That covers an answer that comes late, as a one-off build that
delayed every answer showed, but here no answer ever came. The change was dropped.

## The final runs

At c764ad1f1, rebased onto 7d901d201, one fixture build ran `other-theme` three times and `crash`
once. All passed, each restore passed, and the receipts were the same in each `other-theme` run:

| | 12-hour | 24-hour |
|---|---|---|
| Screens audited | 8 | 8 |
| Accessibility violations | 0 | 0 |
| Field start: hold, answered, candidates | 1 to 2 ms, yes, 8 | 1 to 2 ms, yes, 8 |
| Other (Back up and Restore) | passed | passed |
| Day and night theme managers | passed | passed |
| Keyboard accent: changed / repeat | 0.9945 / 0 | 0.9945 / 0 |
| Theme editor: properties before / after / removed, workspace left | 264 / 263 / 1, no | 264 / 263 / 1, no |

`crash` passed light and dark as in [E51](#e51).

Before these runs, every app member that the settings tests call was checked against the
fixture APK's dex again: 199 references, each defined on the class named or on one of its
supertypes there.

## The device afterwards

The runner's last restore left the device's files as the baseline had them. Then
`settings-device-baseline.py --verify` was run. It reported the preferences file alone, and in it
one key, `smartbar__shared_actions_expanded`. That is the strip state described above; the other
two files matched. `no_backup/editor` held 0 workspaces. agent-device was closed, and the
emulator was shut down.

## What is new

* **E90** (no device): a build check that every method and field the settings test APK calls in the
  app's packages survives R8 in the fixture build. Run 1's `NoSuchMethodError` was found only on the
  device. A one-off comparison of the two APKs' dex, after run 1, found 70 references the app's dex
  does not define on the class named. One was the settings tests':
  `FlorisAppActivity.getOnBackPressedDispatcher`, inherited from androidx. The field-start step adds
  two more, `EditorInstance.getActiveContentFlow` and `NlpState.call`, each defined on a superclass.
  So the check has to follow supertypes, as the final comparison above did. The other 69 are from
  the render, icon, GIF, reader, Rust and suggestion tests, and were not looked into.
  **Closed** by [fixture-references](fixture-references.md): `:app:checkFixtureReferences`
  finalizes every fixture build of the test APK, and fails when `ThemeInfo`'s keep is dropped.
  Of the other tests' references, only the icons fixture's two are real misses (E97).
* **E91** (no device): `settings-device-baseline.py` and `SettingsDevice` cover three files. An
  editor workspace in `no_backup/editor`, a theme extension or an import left by a failed step goes
  unseen by `--verify`. The first mutant's workspace was found only by looking.
  **Closed** by [fixture-references, E91](fixture-references.md#what-a-failed-step-leaves-e91):
  both read the editor, importer and theme trees as counts and digests, and fail on a leftover.
* **E92** (emulator): whether a selection update can reach the keyboard between a field's input
  start and its view start. If one can, it publishes the field's content first, and the request
  that content starts is still dropped: the field event, though it now comes before the view's
  own publish, comes after that one, and the view's publish of the same content starts no new
  request, because the flow passes on only a change. This was found by reading the code, not seen
  on a device. `SettingsFieldStartDevice` could hold the main thread at such an update to find out.
  **Closed** by [field-start-selection](field-start-selection.md): an update can, and the strip
  showed its actions every time, with no race needed. The field event now goes at input's start.
