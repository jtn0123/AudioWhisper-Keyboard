# The importer and *Export*, on a device (E37)

2026-12-05. Branch `test/extension-import-device`, from b9beedfb0. E37 owed an instrumented test of
the extension importer and *Export*. Fix 9 in `CacheManager` ([stage4-extensions, part
2](stage4-extensions.md#part-2-import-and-export-done)) had no test, since the JVM tests have no
Robolectric, and nobody had opened a `.flex` from the Files app. `SettingsImportDevice`, the
instrumentation's new `import` mode, runs both on emulator-5556 (`aw_keyboard_ssd`, Android 16),
muted, through Android's own picker and Files app. It passed 3 runs of 3, and failed under each of
five temporary breaks.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [Runs](#runs)
4. [Proof that it catches each break](#proof-that-it-catches-each-break)
5. [The device afterwards](#the-device-afterwards)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## The test

The fixture is a small file that is not an archive, written under the app's cache and shared
through its `FileProvider`. Each step waits for what it names, then for the screen to settle:

1. **A read waits for its workspace** (fix 9's first half). The test holds every worker of
   `Dispatchers.Default`, where `CacheManager` lists its workspaces. It starts one coroutine per
   worker, as many as kotlinx's core pool (the processors, at least two), each blocked on a latch.
   Then it calls `readFromUriIntoCache` as the importer's read job does, on `Dispatchers.IO`, from a
   thread of its own. After 500 ms that read must not have returned (`read_waits`). Once the
   workers are released, it must return, and `getWorkspaceByUuid` must find its workspace
   (`read_found`).
2. **A failed read keeps nothing** (fix 9's second half). A read of the fixture and of a file that
   does not exist must throw (`failed_read_threw`). The importer's directory must be as it was
   (`failed_read_left_nothing`). `FileProvider` answers the missing file's query, so the read copies
   the fixture and then fails when it opens the missing file.
3. **A theme extension made and exported.** On the theme list, *Create extension*, then *Save* at
   once, make one (`editor`, `made`). On its page (`page`), *Export* must open Android's *Create
   document* picker in Downloads, offering `<id>.flex` and *Save* (`picker`). The picker's *Save*
   must write an archive whose manifest names the extension's id, read back through a shell
   (`exported`). Then the extension is deleted (`made_deleted`).
4. **The export opened from Files.** Settings is closed, and Files is opened at Downloads, where it
   must list the export (`files_lists`). A tap on that row must bring Android's *Open with*, naming
   this app in its title or, when another app opens the type too (Google Wallet on `aw_keyboard`),
   listing it in a row, which the test chooses (`open_with_this_app`, E125). The test answers
   *Just once* (`opened_with`). The importer
   must show the file's name and the extension's title, an enabled *Import*, and no *Select files*
   (`importer`). *Import* must install the extension and leave the importer (`imported`), and the
   importer's directory must be as before (`import_left_nothing`).
5. **A shared file that cannot be read.** With settings closed again, the missing file is sent to
   the app with `VIEW`. The importer must say *The selected files could not be read.*
   (`unreadable_told`), and keep nothing (`unreadable_left_nothing`).
6. **Downloads afterwards.** The export must be gone from Downloads and from the media store
   (`download_left_nothing`).

The receipt holds 19 booleans, one per step. Titles, ids and file names are compared, never
reported. The test's `finally` runs whether it passed or not. It closes settings, backs out of
*Open with* if it is still open, and force-stops Files. Then it deletes every extension installed
during the run, deletes the export and has the media store forget it, and deletes the fixture.

`SettingsHarness.launch` takes a label to wait for, for a screen other than settings' home. This
is the same change as on E36's branch.

## What the device showed

* **The picker.** DocumentsUI's *Create document* opened in Downloads, with the name filled in and
  its button labelled *SAVE*, in capitals.
* **A Files row.** A row's node is labelled with its children's texts, one per line: the name,
  then the date and size. The list around the rows starts with the first row's name too. The test
  taps the smallest node whose label's first line is the name.
* **The tap.** An accessibility click on the row left Files on Downloads. Injected touches were
  refused until the pointer had id 0: a new `MotionEvent.PointerProperties` has id -1. The test
  injects a down, then an up 60 ms later, with id 0 and the finger tool type. Whether Files needs
  the finger tool type was not tried.
* ***Open with*** belongs to package `android`. The test answers *Just once*, never *Always*, so no
  default is left behind.
* **The media store.** Deleting a file from Downloads with a shell leaves its row in the media
  store. A `MEDIA_SCANNER_SCAN_FILE` broadcast for the file's path removes the row. While scouting,
  a row left by an earlier check was removed the same way.
* **The app's start wipes the cache, importer included.** The runner's leftover check counts
  `cache/importer` after the restore has started the keyboard again. Under the break that keeps a
  failed read's copies, it found 0 entries. Within its own process, the test saw the copies and
  stopped. For that tree, then, only the test's own steps can see a leftover. Nothing outlives the
  next start there, so nothing is owed.
* **R8 and the test's references.** The test first named the export with
  `ExtensionDefaults.createFlexName`, which only `ExtensionManager.import` calls. With *Import*
  broken, R8 dropped it, and `checkFixtureReferences` refused the build. The test now names the
  export as the Rust screens' `flex_name` does.
* **Receipts.** A failure receipt keeps the failed step's name but not its message, so the debug
  versions put what they saw into the step name. In the first version, the `finally`'s own wait
  overwrote the failed step's name; the `finally` now keeps it.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and every `checkFixtureReferences` that passed found 0 missing. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection import`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (12a959c59) | 3 | 3 | 57 of 57 |
| Before the export's name changed | 3 | 3 | 57 of 57 |

The committed runs ran the committed test but for one comment, reworded before the commit.

Earlier versions ran 9 times:

* The first stopped at `closed`: the `finally` had overwritten the failed step's name.
* The second stopped at `files_lists`, looking for the name as a row's whole label.
* The third to fifth stopped at *Open with* after the accessibility click. The fourth's debug
  went into the failure's message, which the receipt does not keep. The fifth's, put into the step
  name, reported the windows' packages, a count of Files' nodes, and its *Downloads* labels: Files
  was still on Downloads.
* The sixth and seventh stopped at the tap, which was refused.
* The eighth's tap was taken. Its debug reported the tapped node's class and height, which showed
  that it had hit the list, not the row.
* The ninth passed.

## Proof that it catches each break

Each break was built, run once and reverted with `git checkout`. The first four ran on the test
before the export's name changed.

| Break | File | Stopped at |
|---|---|---|
| The read returns without waiting for its workspace to be listed: `.join()` dropped | `CacheManager.kt` | `read_waits` |
| A failed read keeps what it copied: `.onFailure { workspace.close() }` dropped | `CacheManager.kt` | `failed_read_left_nothing` |
| *Export* writes nothing into the picked document, and reports success | `ExtensionFileWork.kt` | `exported` |
| A `VIEW` intent no longer reaches the importer: `route` maps `VIEW` to nothing | `SettingsEntry.kt` | `importer` |
| *Import* closes its workspace and reports success, but installs nothing | `ExtensionFileWork.kt` | `imported` |

The *Import* break's first build stopped at `checkFixtureReferences`, as above. It ran once the
test no longer called `createFlexName`. Each run that stopped still deleted what it had made, and
the leftover counts below were 0 after every one.

## The device afterwards

The device was checked after each of the 20 runs: the 9 earlier ones, the 3 before the name
change, the 5 breaks and the 3 committed. Each time, the runner restored the device, and the
settings leftover check found the editor, importer and theme trees empty, 0 entries in all.
Downloads held no export, and the media store had no row for one. Both were counted after each
run, by file name pattern. Then `./gradlew :app:assembleDebug` put the ordinary build back with
`scripts/install-dev.sh`, and `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection --verify` passed.

## What is not here

* **TalkBack.** The test reads the accessibility tree but does not audit it, and nobody listened.
  That is P24's, on the phone, as before.
* **Sharing.** A `.flex` shared to the app (`SEND`) is not driven here. It was checked by hand
  before, and E43's test sends it to the activity.
* **The importer's other cases.** These are not asserted: its skip reasons, a read of several
  archives, and a workspace Android cleared (fix 7, a Rust test and a JVM test).
* **The picker's other paths.** These were not tried: cancelling it, renaming the file, saving
  elsewhere, and a failed export (fix 8, a JVM test).
* **Files' *Always*.** It would make the app the default for `.flex` files, and it was not chosen.

## What is new

E37 is closed, and nothing new is owed.
