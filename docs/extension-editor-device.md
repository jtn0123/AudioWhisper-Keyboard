# The extension editor's Kotlin, on a device (E42)

2026-12-05. Branch `test/extension-editor-device`, from b9beedfb0. E42 owed an instrumented test of
the extension editor's Kotlin, `SettingsExtEditor` and `ExtensionEditorWork`. Both need a
`Context`, the JVM tests have no Robolectric, and three of the things they do had been checked
only by hand ([stage4-extensions, owed](stage4-extensions.md#owed)):

* the editor's workspace, in `noBackupFilesDir`, taken up after the process ended (improvement
  11's home, and part 3's process-death check);
* the extension and theme managers made on the main thread before the take-up reads them on the
  file thread (fix 20);
* *Save*'s archive written beside its parts, then moved into place (improvement 11).

The test drives all three on emulator-5556 (`aw_keyboard_ssd`, Android 16), muted. It passed 3
runs of 3, and each of three temporary breaks stopped it at its own step.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [Runs](#runs)
4. [Proof that it catches each break](#proof-that-it-catches-each-break)
5. [The device afterwards](#the-device-afterwards)
6. [Paths and a picked document's type (E113)](#paths-and-a-picked-documents-type-e113)
7. [What is not here](#what-is-not-here)
8. [What is new](#what-is-new)

## The test

It has two halves. The instrumentation runs the first, in the app's process. The runner,
`scripts/settings-device-tests.py`, runs the second from outside, since the second ends the
process. Each step waits for what it names, then for the screen to settle.

**`SettingsExtEditorDevice`, the instrumentation's `editor` mode:**

1. **Create.** On the theme list, *Create extension* must open the editor with *Save* and its
   *Bundled themes* part, and one workspace open (`create_open`). *Save* must install one new
   theme extension and go back to the list (`made`).
2. **Create's archive.** The workspace is watched while *Save* runs. The workspace must close and
   the archive must be in the theme folder (`create_closed`). The workspace must have seen the
   archive written and closed before it was moved out (`create_written_beside`). The archive in
   the theme folder must be whole: its manifest names the new extension's id (`create_moved_in`).
3. **Edit.** The extension is opened at `ext/edit/<id>`, with one workspace open (`edit_open`).
   *Save* is pressed over the installed archive. The same three checks follow (`edit_closed`,
   `edit_written_beside`, `edit_moved_in`). The editor must be left (`edit_left`), and the archive
   must still be whole (`edit_archive_whole`).

The extension is left installed for the second half, and its id is kept in a file of the app's
own. The runner never reads that file.

**The runner's `editor_death`:**

4. **Open, then stop.** The stock keyboard is selected. The theme list is opened, and *Edit* on
   the extension must open the editor (`editor_open`). The runner lists the workspaces in
   `no_backup/editor`. Android's Settings app is opened over this one, and `dumpsys` must show the
   settings activity stopped, so it has saved its state (`stopped`).
5. **End the process.** `am kill` ends the app's process, with `kill -9` through `run-as` as a
   fallback should the process survive it (`process_ended`).
6. **Back.** The app is opened from its launcher. The editor must come back, with neither of its
   two failure messages shown (`editor_back`). The workspaces must be the one listed before
   (`same_workspace`). *Cancel* must go back to the theme list and close it, leaving none
   (`cancel_closed`).

When `editor_back` fails, its message names the failure the editor showed: `_told_gone` when the
editing copy is gone, `_told_damaged` when the extension could not be opened.

The stock keyboard is selected first because ours makes the theme manager when its service starts
(E72). If the keyboard's service started the new process, the theme manager would exist before
the take-up, whatever the editor did. The runner restores the keyboard in its `finally`.

**`editor-clean`**, always run after the two halves, deletes the extension and every editor
workspace, open or left behind. Its receipt says how many workspaces it found, and the runner
fails a run that left one. If the first half fails, it deletes every file in the theme folder that
is new since it started, since the failure may come before the extension's id is known.

The receipts hold 17 booleans, 11 from the first half and 6 from the second. Ids, titles and file
names are compared, never reported.

`SettingsHarness.launch` takes a label to wait for, for a screen other than settings' home. This
is the same change as on E36's and E37's branches.

## What the device showed

* **One watch per folder.** Android's `FileObserver`s in one process share one inotify instance.
  A second watcher on a folder does not add a watch: it replaces the first watcher's mask and
  takes its events, and `stopWatching` removes the watch for every watcher. `ExtensionIndex`
  watches the theme folder. The first run also watched it, and stopped at `made`, because the
  index never saw the new archive. That run left the archive behind, because its id was not yet
  known, and the runner's leftover check failed on it. The test now watches only the workspace,
  and reads the archive in the theme folder after the save.
* **The move.** The archive's rename from `no_backup/editor/<uuid>` to `files/ime/theme` works.
  Both folders are in the app's own data, on one file system, and the workspace sees a
  `MOVED_FROM` for each save.
* **Process death needs the runner.** `am instrument` force-stops the app when it starts and when
  it ends, which also drops the task's saved state. So the half that ends the process runs from
  the runner through agent-device and adb, as the existing `death` mode does.
* **A stopped activity.** The settings activity is singleTask. Once stopped and recreated, it
  keeps its saved state (`rust-settings-state`), and the launcher's intent does not route it
  again. This is why the editor comes back where it was.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and every `checkFixtureReferences` found 0 missing. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection editor`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (9057458d1) | 3 | 3 | 51 of 51 |
| Before `editor_back` named the failure it saw | 4 | 4 | 68 of 68 |

One earlier version ran once and stopped at `made`, with its watcher on the theme folder, as
above.

## Proof that it catches each break

Each break was built, run once and reverted with `git checkout`.

| Break | File | Stopped at |
|---|---|---|
| The editor's workspaces in `cacheDir`, which the app's start wipes: `noBackupFilesDir` dropped from `themeExtEditor` | `CacheManager.kt` | `editor_back_told_gone` |
| The managers made on first read, `by` in place of `.value`, so the take-up makes them on the file thread (fix 20 undone) | `SettingsExtEditor.kt` | `editor_back_told_damaged` |
| *Save* zips the archive straight into the theme folder: `val archive = destination` | `ExtensionEditorWork.kt` | `create_written_beside` |

Each break also ran once against the version before `editor_back` named the failure. The first
two stopped at `editor_back`, and the third at `create_written_beside`. The first half passed under
the first two breaks, as it should. It finds the workspaces wherever `CacheManager` keeps them, and
in its process both managers already existed before the editor read them.

## The device afterwards

The device was checked after each of the 14 runs: the first, the 4 before the change, the 3
committed and the 6 breaks. Each time, the runner restored the device. Except after the first
run, the settings leftover check found the editor, importer and theme trees empty, 0 entries in
all. The archive the first run left was deleted through `run-as`, which counted 1 before and 0
after. A count of theme archives made by the test and of editor workspaces, taken after each run,
was 0 after every run but the first. Then `./gradlew :app:assembleDebug` put the ordinary build
back with `scripts/install-dev.sh`, and `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection --verify` passed.

## Paths and a picked document's type (E113)

2026-12-06. Branch `owed/e113-on`, from 68aa55fe5. The old E42 entry also named two checks that
had been made only by hand. Both are tests now.

**`inside`, on the JVM.** Every path the editor's file work takes goes through `inside`: *Add*,
*Rename*, *Delete*, *Create component*'s copy and *Save*'s stylesheets. `ExtensionEditorInsideTest`
has 7 tests. A path that leaves through `..`, through a symbolic link, or into a sibling folder
whose name starts with the workspace folder's is refused, and so is the folder itself. A symbolic
link that stays inside gives the file it leads to.

An absolute path is not refused, and need not be. `File(folder, "/a/b")` reads it under the
folder, as `folder/a/b`, so `inside` gives a file inside. The test pins that, and `/../outside`
is refused like any other path that leaves.

Each break was run once and reverted with `git checkout`:

| Break in `inside` | Tests failed |
|---|---|
| `.absoluteFile` for the path's `.canonicalFile` | all 7 |
| `startsWith(root.path)`, without the separator | the sibling folder and the folder itself |

**A picked document's type, on the device.** `SettingsExtAddDevice`, the instrumentation's
`editor-add` mode, drives *Add* on Fonts through Android's own picker. That picker offers only
the folder's types, so the wrong document has to come from another app, as a person could pick
one. `WrongTypePicker`, an activity in the test package, answers any `GET_CONTENT` with a text
file of the app's own, through the app's file provider. The picker lists it among the other apps
that open files, as "AW wrong-type picker". It is plain Java, because the test package's process
holds neither the app's classes nor Kotlin's. While the test package is installed, every app's
picker on the device lists it.

1. **Open.** On the theme list, *Create extension* opens the editor with one new workspace
   (`editor_open`), and *Manage archive files* shows Fonts and Images (`files`).
2. **Pick.** Fonts' *Add* opens Android's picker (`picker`), whose roots list the test's picker
   (`picker_lists`). Choosing it hands back the text file, and the import sheet names it
   (`named`).
3. **Add.** *Add* is pressed, and the test waits for its answer, the toast or the sheet closing
   (`answered`). The workspace must hold the same files as before (`nothing_copied`). The toast
   must say the file's type does not belong in the folder (`told`), and the sheet must stay
   (`sheet_kept`).
4. **Leave.** *Cancel* closes the sheet (`sheet_closed`), and Back goes to the editor
   (`editor_back`). *Cancel* there closes the workspace (`cancel_closed`).

Nothing is saved. A failure deletes the workspace it left and stops the picker if it is still
open. The receipt holds 12 booleans. File names are compared, never reported.

E37's helpers for another app's window, `others`, `press` and `tap`, moved unchanged from
`SettingsImportDevice` to `SettingsOtherApps.kt`, so both tests use them.

What the device showed:

* **The picker passes another app's answer on.** DocumentsUI lists the test package's picker
  under *Open from*, starts it, and hands its answer to the app. The answer is the app's own
  file, which it reads without a grant.
* **The toast's event.** Android's accessibility event for the toast holds the app icon's text
  beside the message. The first run joined the event's texts, never saw the message, and stopped
  at `answered`. The test now looks for the message among them.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed | 3 | 3 | 36 of 36 |
| With counts-only diagnostics at `answered` | 1 | 1 | 12 of 12 |

| Break | File | Stopped at |
|---|---|---|
| *Add* without the type check: the line comparing `getType` with the folder's types deleted | `ExtensionEditorWork.kt` | `nothing_copied` |

Under the break, the copy succeeded and the sheet closed, so `answered` passed and the next step
found the new file. E37's `import` mode ran once after the helpers moved, and passed all 19 steps.

After each run the runner restored the device, and a count found no editor workspace and no
picked document left in the app. Then the gate's `assembleDebug` put the ordinary build back with
`scripts/install-dev.sh`, and `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection --restore` and then `--verify` passed.

## What is not here

* **The editor's other file work.** These were not driven: *Add* of a document of the right
  type, *Rename* and *Delete* in a folder, and *Create component*'s copied stylesheet.
  `inside`, which they all go through, is the JVM test's.
* **The theme editor.** `ThemeEditorActivity` was not opened.
* **A save cut short.** No save was interrupted. The test shows where the archive is written, which
  is what keeps the old archive whole.
* **TalkBack and the phone.** Nobody listened. Part 3 on the phone is P26's, as before.

## What is new

E42 is closed, and so is E113: the JVM test of `inside`, and *Add* refusing a document of the
wrong type picked through Android's picker. Nothing new is owed.
