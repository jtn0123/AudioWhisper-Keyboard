# Back up and restore through Android's pickers, on a device (E19)

2026-12-06. Branch `owed/e113-on`, on E31's commits. E19 owed the backup and utility checks on a
device: back up and restore through the real system picker, comparing values and store hashes; the
message for an archive Restore cannot use, against the build before the change; and the MIME and
locale rules on Android, with Android's URI round trips and ICU's names. They had passed on
2026-11-14, against a846b8ab, the build before the backup and utility rules moved to Rust, the
pre-port build below ([stage2-backup-utils, fresh SSD
acceptance](stage2-backup-utils.md#fresh-ssd-acceptance-2026-11-14)), on Compose's Back up and
Restore screens. On 2026-11-21 the Rust screens replaced those (42f209fca), and the owed list, drawn
up that day from the documents' owed sections, kept the row. `SettingsBackupDevice` runs the checks
again on this build, on emulator-5556 (the same `aw_keyboard_ssd`, Android 16), muted, through the
instrumentation's `backup-saf` mode, and compares each with what a846b8ab showed and answered there.
It passed 3 runs of 3, and seven temporary breaks each stopped it, the last at its build. On the way
it found that the settings fixture's build removed the members the utility questions call, and that
the reference check could not see it.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [Runs](#runs)
4. [Proof that it catches each break](#proof-that-it-catches-each-break)
5. [The device afterwards](#the-device-afterwards)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## The test

The runner's new `backup-saf` mode runs the test in one instrumentation. The test waits for the
app's preferences and keeps what it must find unchanged at the end: the learned and kept-as-typed
stores, which no backup holds, the restore workspaces, the clipboard's history and the three
settings it changes. Then:

* **Before backing up.** The test writes a theme extension of its own, Floris Day's stylesheet
  under another id, and moves its archive whole into the app's theme folder, so that the theme
  group holds a file (`installed_local.aw.backupone`). It adds a clip of its own to the
  clipboard's history, as a restore adds one (`clip_added`).
* **Back up.** The test opens Other, then its *Back up data* row, as a person does. It ticks
  *Clipboard history*, which ticks text, images and videos, and every group must then be ticked,
  across the whole screen (`all_chosen_to_back_up`). It reads what is being backed up: every
  preference's stored form, hashed; the theme and keyboard folders, as one hash of each file's
  path and hash; and the clipboard's clips, each as its text's hash and its other fields but not
  its row's id. *Back up* opens Android's *Create document* picker in Downloads, offering a
  `backup_….zip` name (`save_picker`), and the test presses *Save*. The screen must go back to
  Other (`backed_up`), the archive in Downloads must hold its metadata (`archive_saved`), and the
  metadata must name this build's package and version (`archive_names_this_build`).
* **The change.** The test deletes its extension and installs another
  (`installed_local.aw.backuptwo`), deletes its clip, and changes three settings through their
  setters: the portrait height, auto-capitalization and the day theme. Exactly those three keys
  must differ from the backup (`changed`).
* **Restore.** From *Restore data* the test chooses *Erase and overwrite current data*
  (`erase_chosen`). *Select file* opens Android's files picker, where the test goes to Downloads
  and taps the backup (`backup_picker`, `backup_listed`). The screen must show the backup's
  package, with Restore on (`backup_read`). Restore leaves the clipboard unticked at first, so the
  test ticks it, and every group must be ticked (`all_chosen_to_restore`). The bar's *Restore*
  asks (`asked`), the dialog's *Restore* restores, and the screen goes back to Other
  (`restore_finished`). Then every preference must hold the stored form it was backed up with
  (`preferences_restored`), the two folders the files they held, with the first extension back and
  the second gone (`extensions_restored`), and the clipboard the clips it held
  (`clipboard_restored`).
* **An archive Restore cannot use.** The test puts a metadata-only archive naming version 63,
  older than any backup may be, in Downloads through the media store, and opens it the same way
  (`unusable_picker`, `unusable_listed`). One of the screen's labels must hash to the message the
  pre-port build showed for it (`message_as_before`). Restore must be off, with no group offered
  anywhere on the screen (`nothing_offered`), and Back must go to Other (`left_restore`).
* **The utilities.** `acceptance.UtilityCases` asks the questions the pre-port build answered: 50
  MIME matches (five filters, each against seven types and three lists), six locales' tags and
  English names, and six references' Android URIs and parts. Each answer array, as compact JSON,
  must hash as the pre-port build's did (`mime_as_before`, `locales_as_before`,
  `refs_as_before`).

The test's `finally` finishes the settings activity, stops the pickers, deletes both extensions
and its clip, puts the three settings back, and deletes both archives from Downloads and from the
media store. Then both extensions must be gone (`deleted`), the clipboard as it was
(`clipboard_as_before`), neither archive in Downloads or the media store
(`downloads_left_nothing`), the two stores unchanged (`stores_untouched`) and no restore
workspace left (`workspaces_left_nothing`). The receipt holds 32 booleans and seven measures: the
count of preferences and of clips backed up, the archive's entries, the message's length in
UTF-16 units, and the count of each utility's answers. Values are compared on the device; the
receipt holds no value and no label.

`UtilityCases` is the renderer fixture's `AcceptanceProbe` block that answered the utility
questions on 2026-11-14, moved unchanged into a package of its own. `AcceptanceProbe` now calls it.

## What the device showed

* **Everything came back, and the answers are the pre-port build's.** Each run backed up 145
  preferences, two more than the 143 of 2026-11-14, and one clip, into an archive of 12 entries.
  The Erase restore brought back every preference's stored form, both folders' files and the
  clip. The version-63 message is 167 UTF-16 units with the pre-port hash. The 50 MIME answers,
  six locale answers and six reference answers hash as the pre-port build's did.
* **Back up or Restore opened alone closes settings when it finishes.** A finished backup or
  restore goes back a screen if it is still showing. Opened by its own route it is the only
  screen, so going back closes settings. Opened from Other, as a person opens it, it goes back to
  Other. The first four versions opened *Back up* by its route and stopped at `backed_up`, with
  settings closed and no other app's window up.
* **A finished backup says so in a toast that is not the app's window,** so the test cannot read
  it. It checks the screen went back to Other and reads the archive itself.
* **Opening settings records the version last used.** `internal__version_last_use` is written
  as settings starts, so preferences read before settings opens differ from the backup in that
  key. Two versions read them first and stopped at `changed` with four keys differing. The test
  reads what it backs up once settings is open.
* **Restore's screen scrolls.** With a backup read, its clipboard rows are below the fold. One
  version stopped when the click on *Clipboard history* found no row. The test scrolls to it, and
  checks the ticks across the whole screen.
* **The settings fixture's build removed what the utility questions call,** and the reference
  check did not see it. The questions were in `render.AcceptanceProbe`, in the renderer fixture's
  package, which the settings fixture's walk does not enter
  ([fixture-references](fixture-references.md#what-the-reference-check-does), item 5), and only
  the renderer fixture's build applied the keep rules for them. One version stopped on a
  `NoSuchMethodError` in `utilities()`. The questions moved to `acceptance.UtilityCases`, in a
  package of no fixture's own, so each fixture that calls them has its calls checked, and the
  settings fixture's build now applies `acceptance-fixture.pro` too.
* **Settings closed on Restore keeps the copy Restore read.** Restore unpacks the archive into
  `cache/backup-and-restore` and deletes it when Restore leaves the stack. Settings closed while
  Restore shows keeps it until the next backup or restore, or the app's next start, which empties
  the folder. One version closed settings there and stopped at `workspaces_left_nothing`; the test
  now leaves Restore with Back, as a person does. Compose's last Restore screen (42f209fca^)
  deleted its copy at the next start only, so this is not new. Whether closing settings should
  delete it is a decision, owed below. (Decided since: it does,
  [restore-copy-on-close](restore-copy-on-close.md).)
* **The emulator's clipboard held no clip but the test's.** Each run backed up one clip.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and `checkFixtureReferences` passed for each. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection backup-saf`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (b0f472cb9) | 3 | 3 | 96 of 96 |
| The last version before the commit | 1 | 1 | 33 of 33 |

The last version before the commit checked the message's hash and its length as two steps
(`unusable_read`, `message_as_before`). The commit keeps the hash, as `message_as_before`, and
records the length as a measure.

Earlier versions ran 9 times. Each stopped at the first of the findings above that it reached:

1. to 4. *Back up*, opened by its route, closed settings when it finished. The third and fourth
   runs split the step and named what was on screen.
5. and 6. The preferences were read before settings opened.
7. *Clipboard history* was below the fold on Restore.
8. R8 had removed the utility questions' calls.
9. Settings closed on Restore kept the copy it read.

## Proof that it catches each break

Each break was built, run once with the `backup-saf` mode and reverted with `git checkout`. The
last was built only.

| Break | File | Stopped at |
|---|---|---|
| Restore skips the preferences' import | `app/…/settings/advanced/BackupIO.kt` | `preferences_restored`, after 16 steps |
| Restore skips the clipboard's | `app/…/settings/advanced/BackupIO.kt` | `clipboard_restored`, after 18 steps |
| An archive with invalid metadata shows the different-version message | `render/src/settings_ui/backup_screens.rs` | `message_as_before`, after 21 steps |
| `matchesAny` asks that every type match | `lib/kotlin/…/MimeTypeFilter.kt` | `mime_as_before`, after 24 steps |
| A locale's name takes its language's code, not Android's name for it | `app/…/lib/FlorisLocale.kt` | `locales_as_before`, after 25 steps |
| A reference read from a string is built without its scheme | `app/…/lib/io/FlorisRef.kt` | `refs_as_before`, after 26 steps |
| The settings fixture's build leaves out `acceptance-fixture.pro` | `app/build.gradle.kts` | `checkFixtureReferences`, with 5 misses, all called from `UtilityCases` |

The preferences break's failure named the three keys the test changes as the ones differing. The
last break's build failed before anything was installed. With the questions still in
`render.AcceptanceProbe`, the same build had passed the check, and the eighth earlier version
stopped on the device instead.

## The device afterwards

The device was checked after each of the 19 runs: the 9 earlier ones, the last before the commit,
the 3 committed and the 6 break runs. After every run the runner restored the device, and `adb`
found none of the test's extensions in the app's theme folder and none of its archives in Downloads,
0 each time. Every run that reached them passed `deleted`, `clipboard_as_before`,
`downloads_left_nothing` and `stores_untouched`, and every one but the ninth earlier run passed
`workspaces_left_nothing`. After the last run the gate's `assembleDebug` put the ordinary build back
with `scripts/install-dev.sh`, and, once Settings had been opened and the device sent home,
`settings-device-baseline.py emulator-5556 .device-backup/view-start-selection` passed `--restore`
at the first try and then `--verify`. The restore workspace in the app's cache was empty.

## What is not here

* **The phone.** P11 owes Back up and Restore on the phone.
* **Images and videos.** The clipboard held one text clip, so the restore copied no media file.
* **Merge.** The test restores with Erase. Merge ran by hand on emulator-5558 at stage 4
  ([stage4-backup-restore, emulator check](stage4-backup-restore.md#emulator-check)).
* **The pre-port build itself.** It was not installed again: the test compares with its record.
  That record's hash of the 12 labels on the old Restore screen is not compared, since the Rust
  screens' labels are new.
* **The learned-word store.** No backup holds it, on this build or the pre-port one, so the test
  checks only that a restore leaves it alone.

## What is new

E19 is closed. No E row is new. One decision is owed, with no device check: whether closing
settings while Restore shows should delete the copy Restore read, rather than leave it until the
next backup or restore or the app's next start. (Decided since: it does,
[restore-copy-on-close](restore-copy-on-close.md).)
