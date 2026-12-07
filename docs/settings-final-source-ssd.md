# Settings on the final source, on aw_keyboard_ssd (E3, E124, E125)

2026-12-06. Branch `owed/final-source`, from main `34cdd66b9`.
[settings-final-source](settings-final-source.md) ran E2 to E5 on emulator-5558 (`aw_keyboard`).
Two of its results needed the AVD the earlier runs used, emulator-5556 (`aw_keyboard_ssd`,
Android 16, 1080×2400 at 420 dpi, no cutout): `entry`, `import` and `editor-add` were written and
passed there, and follow-up 4's pictures were taken there. Everything below ran on emulator-5556,
muted, under the Gradle lock, and each run's baseline verify afterwards was clean.

## Two of the three modes are regressions (E124, E125)

The settings fixture build of `34cdd66b9` (`-PsettingsFixture=true assembleDebug
assembleDebugAndroidTest`) was installed with `install-dev.sh` and the test APK, and each mode ran
as E43, E37 and E113 ran them:

* `import` **passes**. Its stop at `open_with_this_app` is aw_keyboard's alone.
* `entry` **fails** the same four cases as on aw_keyboard: `flex_opened`, `flex_shared`,
  `later_flex_opened` and `later_flex_shared` want the importer's route with `uuid=` and see its
  plain route. The other 21 cases pass.
* `editor-add` **stops** at `picker_lists` after 3 steps, as on aw_keyboard.

Both failing modes pass on `b2a438dbc`, E113's head (`entry` 25 of 25), so both broke in the 74
commits since, 43 of which touch more than docs. Reading those pointed at one commit for each, and
each was pinned by building it and its parent:

| Mode | Parent: passes | Commit: fails as main does |
| --- | --- | --- |
| `entry` | `9de0e562c`, 25 of 25 | `1a3bd19c7`, closing settings deletes Restore's copy |
| `editor-add` | `19cff58cf` | `3a1241697`, the theme editor's file choice (E32) |

`entry` passes on `3a1241697` and `editor-add` fails on `9de0e562c`, so the two do not overlap.

**`entry`.** The test writes its `.flex` into `cache/backup-and-restore/`, the only cache folder
the app's file provider shares besides the GIF panel's, and each fresh case finishes the settings
activity before it sends its intent. Since `1a3bd19c7`, a settings activity that finishes for good
empties that folder ([restore-copy-on-close](restore-copy-on-close.md)). The file is gone before
the first `.flex` case sends it, the importer's read fails, and Rust leaves the importer on its
plain route. That is also why reverting `7d189caa9` did not help on aw_keyboard. The deletion is
the decided behaviour, so the test has to change: writing the file again just before each `.flex`
intent would do.

**`editor-add`.** `3a1241697` gave the test package a second `GET_CONTENT` activity,
`FixturePicker`, beside E113's `WrongTypePicker`. DocumentsUI lists the other apps that answer
`GET_CONTENT` once per package (its roots list keys them by user and package), so only one of the
two can show. `file-choice`, which looks for the fixture picker, passes on aw_keyboard, and
`editor-add`, which looks for the wrong-type picker, fails on both AVDs, which fits the fixture
picker being the one shown. The window itself was not looked at, but the pair above pins the
commit. The fix belongs to the tests: one picker activity whose answer the test chooses, or each
test enabling only its own picker for its run.

The receipts are in `/Volumes/2TB/aw-scratch/e124-5556-1946/{entry,import,editor-add}/` for main
and `/Volumes/2TB/aw-scratch/e124-bisect/<commit>/<mode>/` for the four builds and `b2a438dbc`: the
runner's `rust-<mode>.json` and `.log`, and on a failure its sanitized `rust-<mode>-failure.json`.
