# Setup's notification step, on a device (E24)

2026-12-06. Branch `owed/e113-on`, on E113's commits. E24 owed two checks of setup's notification
step that only a device can make. One is the answer reaching an activity that was recreated while
Android's permission dialog was open. The other is the first dialog closed without an answer.
`SettingsSetupDevice` runs both on emulator-5556 (`aw_keyboard_ssd`, Android 16), muted, with
Android's own dialog, through the instrumentation's `setup-rotate`, `setup-dark` and
`setup-dismiss` modes. It passed 3 runs of 3. Five temporary breaks each stopped it, and a sixth,
run as a control, showed why one of them needed a partner.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [Runs](#runs)
4. [Proof that it catches each break](#proof-that-it-catches-each-break)
5. [The device afterwards](#the-device-afterwards)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## The test

The runner's new `setup` mode runs the three cases, each in an instrumentation of its own. Before
each, it revokes the notification permission and clears the flags an answer sets (`user-set` and
`user-fixed`), so Android asks as on a first run. The test waits for the app's preferences to
load, stores setup as not done and the question as unasked, and opens setup. There the permission
must be off, with nothing for Android to explain first (`unanswered`). The notification step must
be the open one (`step_open`), and *Grant Permission* must bring Android's dialog with both its
buttons (`dialog`). Then:

* **Rotate.** With the dialog open, the screen turns to landscape. A new settings activity must be
  created under the dialog (`recreated`), with nothing stored yet (`unanswered_before`). *Allow*
  must store `GRANTED` (`answer_stored`) in the new activity (`answered_in_new`), and grant the
  permission (`permission`). Setup must move on to Finish (`moved_on`). Step 3, reopened by its
  header, must say notifications are allowed (`step_reads`).
* **Dark.** The same with dark mode switched, answered *Don't allow*. The answer must be stored as
  `DENIED`, with the permission off and Android willing to ask again. Step 3 must say notifications
  are off and keep *Grant Permission*, with no *Open Notification Settings*.
* **Dismiss.** A tap above the dialog, outside it, must leave it open with nothing stored
  (`outside_kept`). Back must close it and store `DENIED` (`back_closed`). The permission must stay
  off, with Android unwilling to ask again (`permission`). Setup must move on (`moved_on`), and step
  3 must read as blocked: notifications off, *Open Notification Settings*, no *Grant Permission*
  (`blocked`). That button must open the app's page in Android's Settings, which names the app
  (`notification_settings`). Back must return to the step (`returned`).

The receipt holds 10 booleans per case, and no setting's value. The test's `finally` closes the
dialog, or Settings, if either is still open, and finishes the settings activity. Then it puts
back the rotation, dark mode and the two preferences. The runner puts the permission back, granted
or not and with its flags, and asserts that it matches what it saved. The permission is compared,
never printed.

Three helpers are new. The instrumentation counts the settings activities it creates, which is
how the test sees a recreation. `SettingsHarness.tapAt` taps a point rather than a node, and
`tap(node)` now uses it. `SettingsHarness.awaitPreferences` is the wait for the preferences, and
E43's entry test uses it too.

## What the device showed

* **A tap outside does not close Android 16's dialog.** E24 asked for the first dialog to be
  closed once with Back and once with a tap outside. The tap, injected as a finger's above the
  dialog, left the dialog open with nothing answered, so only Back closes it unanswered. The test
  asserts that the tap does nothing, and closes the dialog with Back.
* **Back is a denial Android will not ask about again.** The answer came back as not granted with
  no rationale, so the app stored `DENIED` and the step read as blocked. *Grant Permission* would
  show no dialog now, which is why the step offers the settings page instead.
* **The answer reaches the new activity.** `SettingsSetup` registers its request under a fixed key,
  outside the lifecycle, so each new activity registers it again and is handed the answer the old
  one asked for. A *Don't allow* has only that way in.
* **An *Allow* has two.** Setup also stores `GRANTED` whenever it next reads the permission granted
  (`setup_facts` in Rust), a path kept for a permission granted in Settings. The rotate case
  therefore passed with the request's key broken. The proof below breaks both ways at once.
* **Landscape is short.** After the rotation, Finish's button and step 3's text were below the
  fold. The test scrolls from the top for each check that looks for them.
* **The app's preferences load after the test starts.** `FlorisApplication.init` loads them on a
  coroutine, over any value set before. Before the test waited for `preferenceStoreLoaded`, 5 of
  14 cases timed out waiting for the notification step. Screenshots taken every 2 s during one of
  them showed setup opened on Finish: the app's stored answer had come back over the test's.
  E43's entry test read and set the same two preferences at its start without the wait.
* **The activity is finished first.** The test finishes the settings activity before it puts the
  rotation and dark mode back, so neither recreates it while the next case starts.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and each `checkFixtureReferences` found 0 missing. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection setup`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (8d6344a50) | 3 | 3 | 90 of 90 |
| With the shared wait (2ec50b1f5) | 1 | 1 | 30 of 30 |

Earlier versions ran 7 times:

* The first stopped rotate at `moved_on`: Finish's button was below the fold in landscape.
* The second passed rotate and dark, and timed out at dismiss's launch.
* The third timed out at rotate's launch.
* The fourth passed all three cases.
* The fifth to seventh each timed out at one case's launch, a different case each time, with
  screenshots taken. Then the wait for the preferences went in.

E43's entry test, with the shared wait, passed its `entry` mode once, 25 of 25 steps.

## Proof that it catches each break

Each break was built, run once with the `setup` mode and reverted with `git checkout`. A run stops
at its first failed case, so the cases after it did not run.

| Break | File | Stopped at |
|---|---|---|
| The request registered under a new key in each activity | `SettingsSetup.kt` | dark, `answer_stored`; rotate passed |
| The same, with the runner running dark alone | `SettingsSetup.kt` | dark, `answer_stored` |
| A grant read on the permission no longer stored | `setup/mod.rs` | nothing: 30 of 30 passed |
| Both of the two above | both | rotate, `answer_stored` |
| Android would always ask again: `rationale()` ends `\|\| true` | `SettingsSetup.kt` | dismiss, `blocked` |
| *Open Notification Settings* opens Settings' main page | `SettingsSetup.kt` | dismiss, `notification_settings` |

The third row is the control for the fourth: with `setup_facts` broken alone, the request's
answer still carried the *Allow* into the rotated activity.

## The device afterwards

The device was checked after each of the 18 runs: the 7 earlier ones, the 3 committed, the 6
breaks, and setup's and entry's with the shared wait. After each setup run, the runner put the
permission back and found it matched what it had saved. After every run, it restored the device
and found the editor, importer and theme trees empty, 0 entries in all. Then the gate's
`assembleDebug` put the ordinary build back with `scripts/install-dev.sh`, and
`settings-device-baseline.py emulator-5556 .device-backup/view-start-selection` passed
`--restore` and then `--verify`. The baseline covers the rotation and dark mode. The permission
was compared once more against a copy saved before the first run, and matched.

Right after the install, `--restore` failed twice with "The original keyboard did not start",
though `--verify` passed. Android 16 had not bound the reinstalled keyboard, so its process never
started. Opening Settings with `am start` and then going home moved the window focus, Android
bound the keyboard, and the next `--restore` passed.

## What is not here

* **A tap outside that closes the dialog.** Android 16's does not close, as above. An older
  Android, or the phone's One UI, may close it, and that path would send the same denial as Back.
  P16's first run on the phone can try it.
* **TalkBack** on setup is P6's, as before.
* **The phone.** One UI's dialog and notification page differ from the emulator's: P16, as before.

## What is new

E24 is closed, and nothing new is owed.
