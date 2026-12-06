# Every way into settings, on a device (E43)

2026-12-05. Branch `fix/settings-entry-device`, from b9beedfb0. E43 owed an instrumented test that
sends the settings intents to `FlorisAppActivity`. `SettingsEntryTest` drives the renderer through
`SettingsEntry`'s two calls on the JVM, but the activity's `onCreate` and `onNewIntent` had been
checked only by hand. `SettingsEntryDevice`, the instrumentation's new `entry` mode, sends them
through Android, on emulator-5556 (`aw_keyboard_ssd`, Android 16), muted. It passed 3 runs of 3,
and failed under each of three temporary breaks to the activity.

1. [The test](#the-test)
2. [How a case is judged](#how-a-case-is-judged)
3. [What Android does](#what-android-does)
4. [Runs](#runs)
5. [Proof that it catches a broken activity](#proof-that-it-catches-a-broken-activity)
6. [The device afterwards](#the-device-afterwards)
7. [What is not here](#what-is-not-here)
8. [What is new](#what-is-new)

## The test

`SettingsEntryDevice` builds each intent the way its sender builds it:

* **The launcher:** `MAIN` in the launcher category, to `SettingsLauncherAlias`, with `NEW_TASK`
  and `RESET_TASK_IF_NEEDED`. Android's keyboard and spell-checker settings name the same alias.
* **The keyboard's settings action:** no action, to `FlorisAppActivity`, with the flags
  `FlorisImeService.launchSettings` sets.
* **Setup's return:** sent from the activity, as `SettingsSetup`'s `RETURN` sends it.
* **The dictation link:** `VIEW ui://florisboard/settings/dictation`.
* **An unknown link:** `VIEW` of a route Rust does not draw.
* **A `.flex` opened:** `VIEW` of a `FileProvider` URI, with the extension's media type.
* **A `.flex` shared:** `SEND` with that URI as `EXTRA_STREAM`, which Android moves into the clip
  the activity reads.

The `.flex` file holds fixture bytes, not an extension, in the cache directory the provider
serves. It is deleted afterwards.

The intents go out in three sequences, 24 cases in all:

1. **Fresh, with setup finished.** Each intent starts a new activity after the last one has
   finished, so `onCreate` routes it. Back closes the importer after each `.flex`.
2. **Later.** An activity started by the dictation link is sent the launcher's intent, the
   settings action and two unknown links, so `onNewIntent` routes each. Back goes twice to home,
   and the device turns to landscape and back. Then a `.flex` is opened and shared, each closed
   by Back, and the dictation link is sent.
3. **Setup, unfinished.** The launcher's intent opens setup, setup's return leaves it there, and
   the dictation link opens over it.

A 25th case, `importer_left_nothing`, checks that the importer's workspaces in the cache are gone
within 8 seconds after the last case. The test sets whether setup is finished, and the notification
answer, for each sequence, then puts both back: Rust sends a user who never answered the
notification question through setup again.

## How a case is judged

Each intent carries a number in an extra. A case passes when, within 8 seconds, all of these hold,
and still hold once the main thread is idle:

* the live activity holds the intent with that number;
* it is a new activity for a fresh start or a rotation, and the open one otherwise;
* the screens Rust saves (`RustSettingsView.save()`'s stack, bottom first) are the case's.

The importer must be on its route with `uuid=`, which it takes once it has read the file into a
workspace. With `document=`, the intent's own route, it has not read it yet.

The launcher's intent to the open activity is not waited on, since Android may only bring the task
forward. Delivered, it carries no link and would move nothing. That case waits half a second and
checks that nothing moved.

A failure names its cases, with the screens wanted and those seen, and without the importer's
workspace id. The receipt holds 25 booleans.

## What Android does

* Every later intent the test waits on, setup's return included, reached the open activity
  through `onNewIntent`: each case found its number on the same activity.
* A recreated activity is given the intent its predecessor held last, the one `onNewIntent` set,
  not the one it started with. The rotation waits for that intent's number and passed. So an
  activity that routed its intent again when recreated would route the last link it was sent;
  the third break below did, and opened the not-found page.
* The importer's route changes from `document=` to `uuid=` once it has read the file.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and every `checkFixtureReferences` found 0 missing. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection entry`.

| Test | Runs | Passed | Cases right |
|---|---:|---:|---:|
| As committed (d6ed7f320) | 3 | 3 | 75 of 75 |

Before the committed version, the test ran 6 times:

* **Unbroken, 3 times.** The first expected the importer's route with `document=`, and failed its
  four `.flex` cases. The other two passed.
* **Under the first break below, twice.** The first of these stopped at a case that found no
  activity open. The test now records such a case as failed and goes on.
* **Under the third break, once, and it passed.** It rotated on the not-found page, over the
  dictation page, where routing the last link again changes nothing. The rotation moved to the
  bottom screen, and now waits for the intent the last activity held.

## Proof that it catches a broken activity

Each break was made to `FlorisAppActivity.kt`, built, run once and reverted with `git checkout`.

| Break | Cases failed | First to fail |
|---|---:|---|
| `onNewIntent` does not route | 11 of 25 | `later_unknown_link` |
| `onCreate` does not route | 22 of 25 | `dictation_link` |
| `onCreate` routes a recreated activity's intent again | 6 of 25 | `rotation` |

* **`onNewIntent` broken.** Every fresh case passed, and so did the later launcher and settings
  action and setup's return, which move nothing either way. With no not-found page opened, the
  first Back went to home and the second finished the activity, so the cases after it failed with
  no activity open.
* **`onCreate` broken.** Every case whose activity started with a link, or with setup
  unfinished, failed. The fresh launcher and settings action, which open on home anyway, passed.
* **Routing again on recreation.** The rotation opened the not-found page over home, from the
  last link the activity was sent.

## The device afterwards

After every run the runner restored the device, and the settings leftover check found the editor,
importer and theme trees empty. After the last run, this branch's ordinary debug build went back on
with `scripts/install-dev.sh`, and `scripts/settings-device-baseline.py --verify` passed against
the baseline the earlier branches used.

## What is not here

* **The process ending**, which E43's row also named. The `death` mode covers it: it runs
  `SettingsDeathActivity`, a `FlorisAppActivity`, through a real process death and compares the
  route it reopens. It was not run here.
* **The real senders.** The test sent each intent itself: no launcher icon was tapped, no Files
  app was used, and no keyboard key was pressed. The launcher and Android's keyboard settings on
  the phone are P27's. A `.flex` opened from Files is E37's.
* **Two rows E43 did not name.** These are rows of
  [stage4-compose-host's table](stage4-compose-host.md#every-way-into-settings) that the test
  does not send: a setup link, and the theme editor's link, which goes to `ThemeEditorActivity`.

## What is new

E43 is closed, and nothing new is owed.
