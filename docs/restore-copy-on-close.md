# Closing settings deletes Restore's copy

2026-12-06. Branch `owed/e114-on`. Restore unpacks the archive it reads into
`cache/backup-and-restore` and deletes it when Restore leaves the stack. Settings closed while
Restore shows kept that copy until the next backup or restore, or the app's next start, as
Compose's Restore screen had kept its own until the next start
([backup-restore-device](backup-restore-device.md#what-the-device-showed)). The owed list asked
whether closing settings should delete it. It does now
([decisions](decisions.md#closing-settings-deletes-restores-copy-2026-12-06)). On
emulator-5556 (`aw_keyboard_ssd`, Android 16), muted, `backup-saf` closes settings on Restore
and finds the copy gone.

1. [What closing does](#what-closing-does)
2. [Host tests](#host-tests)
3. [On the device](#on-the-device)
4. [Proof that the device test catches the break](#proof-that-the-device-test-catches-the-break)
5. [The device afterwards](#the-device-afterwards)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## What closing does

* **Settings finished for good.** `FlorisAppActivity.onDestroy` acts only when the activity is
  finishing and not changing its configuration, so a turn of the device, which makes a new
  activity on the same stack, deletes nothing.
* **Nothing while a job runs.** With a file job running (`settingsFileWork.running`), the job may be
  using a workspace, so nothing is deleted; the app's next start empties the cache folder, as
  before.
* **Every workspace but a shared archive.** `BackupFiles.closed` deletes each workspace in
  `cache/backup-and-restore`: Restore's copy, a backup made and not yet saved, and any folder a
  lost process left. It keeps only the archive last handed to a share target, which may still be
  reading it after settings closes, as a mail app reads an attachment when it sends. With no
  such archive the folder itself goes. `BackupWork.closed` then forgets the backup made and the
  one read.
* **The theme editor's activity is not settings.** It finishes over the extension editor's, so it
  deletes nothing (`closesSettings = false`).

## Host tests

`BackupFilesTest`, 2 new tests:

* **Closing deletes all but the shared archive.** Four workspaces, Restore's copy, a backup not
  saved, a shared archive and a lost one: closing keeps only the shared one, its file intact.
  With none shared, the folder goes.
* **Closing while a job runs deletes nothing.** For each of the five backup and restore jobs, all
  four stay.

Three new mutation cases in `scripts/settings_ui_mutation_cases/general.py`, each failing
`BackupFilesTest`, which the runner now includes; the restored source passes:

| Case | Fault |
|---|---|
| `closing-settings-deletes-under-a-job` | closing deletes while a job runs |
| `closing-settings-deletes-the-shared-archive` | the shared archive is deleted too |
| `closing-settings-keeps-the-folder` | the empty folder stays |

## On the device

`SettingsBackupDevice` (the `backup-saf` mode, E19) gained a part after the unusable archive,
six steps after E19's 32. It opens Restore again and reads the backup it saved in Downloads
through Android's files picker (`again_picker`, `again_listed`, `read_again`), then:

* `copy_kept_while_open`: one workspace, Restore's copy, while Restore shows.
* `copy_kept_through_turns`: the device turned to landscape and back, a new settings activity
  each time, and the copy is still there and Restore still offers it.
* `closing_deleted_copy`: settings finished, and once it is destroyed
  `cache/backup-and-restore` is gone.

Restore left by Back still deletes its copy, which the unusable archive's part checks as before.

Each build was
`./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`, installed
with `scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection backup-saf`.

| Run | Steps |
|---|---:|
| 1 | 38 of 38 |
| 2 | 38 of 38 |
| 3 | 38 of 38 |

## Proof that the device test catches the break

Each break was built once, run once and reverted with `git checkout`:

| Break | `backup-saf` stopped at |
|---|---|
| `BackupFiles.closed` deletes only while a job runs (`running != null` turned to `running == null`) | `closing_deleted_copy` |
| `onDestroy` deletes on every destroy, a turn's included (`isFinishing` and `isChangingConfigurations` not checked) | `copy_kept_through_turns` |

## The device afterwards

After each of the five runs the runner restored the device, and its cleanup record found the
editor, importer and theme trees empty. Then `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection` passed `--restore` and then `--verify`. As in
[E114's runs](theme-editor-value-names.md#the-device-afterwards), the `--restore` straight after
each install stopped at "The original keyboard did not start"; the runner's own restore passed.

## What is not here

* **The phone.** P11 owes Back up and Restore on the phone.
* **Other ways out.** The test finishes settings as Back from its first screen does. Settings
  swiped away from the recent apps was not tried; if its activity is not destroyed there, the
  app's next start empties the folder, as before.
* **A job running at the close.** The host test covers it; the device test closes settings with
  none running.

## What is new

The decision is made, and the bullet leaves the owed list. Nothing new is owed.
