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

## E3: the pictures on aw_keyboard_ssd

`settings-pictures.py --sections keyboard group-one --appearance all` captured the 51 keyboard
pictures and the group 1 gallery on Rust at 19:20:11–19:43:36 with exit code 0: 66 per theme, of
which 14 are pages and 52 dialogs. They started from follow-up 4's preferences as today's app
writes them, the locale child's way: the same lines in today's order, with the app's own
`smartbar__shared_actions_expand_with_animation` rewritten by the keyboard's start. Each was paired
with its Compose picture from follow-up 4's final capture (`build/stage4-followup4/pictures-final`).

**The strict diff matches none: 0 of 66 in each of light, dark and font 2**, with maximum channel
errors of 225, 236 and 228. Narrowed, from the widest cause to the narrowest:

* **The status bar is 74 px tall, where follow-up 4's was 63**, in all 198 pictures. The window
  manager gives 74 in every rotation, and the AVD's configuration and system image are the ones
  follow-up 4 used. Every page's content sits 11 px lower while the bottom bar stays put, a
  centred dialog moves 5.5 px, and a scrolled page lands at another offset. What raised it was not
  found; it is the device's state, not the app's.
* **Pages, row by row.** Each row was judged by the strict rule against the reference row 11 rows
  up and against the one in the same place, for the bottom bar, keeping the better. 11 of 14 pages
  match in light and in dark. The lower gestures page matches too once its own scroll offset is
  added. Keyboard and the lower keyboard page are left.
* **Those two are 985137ca4 and e40a6ca1e.** 985137ca4 turned the utility key on by default and
  changed its action, and follow-up 4's preferences set neither. e40a6ca1e renamed the
  `keyboard__rust_renderer_prototype` row. The keyboard section was captured again in light at
  20:16, with the two utility-key preferences set to their defaults before 985137ca4. The
  differing nodes the trees showed at today's defaults went away. The keyboard page then fails
  only inside that one switch's row (816 px), and in the lower page every row has an identical
  counterpart at its own scroll offset. That capture had the cutout described below, so it was
  judged at 69 px instead of 11.
* **Dialogs, row by row**, with the dialog's own 5 or 6 px beside the page's moves: 3 of 52 match
  in light and in dark, 33 are left with fewer than 400 failing pixels (the antialiasing of a
  half-pixel move), and the medians are 221 and 261. Over 1,000 are the keyboard section's
  dialogs 07 to 12 (about 8,200, with the changed keyboard page behind them), the delete key's
  long press and swipe left and the swipe velocity threshold (2,000 to 4,800, over the gestures
  page, not looked into further), and keyboard dialog 02, with 00 and 01 in dark (1,000 to 1,900).
* **Font 2 matches nowhere, as in follow-up 4**, for the same reason: Rust wraps the titles that
  Compose ellipsizes, so the two never could match at that scale. Against follow-up 4's Rust
  font-2 pictures instead, 7 of 14 pages match row for row at the 11 px move. The five scrolled
  pages match row for row at their own offsets, and keyboard and its lower page differ by the two
  commits above. So nothing in the drawing at font 2 changed since follow-up 4 except those.

E3 stays owed. A strict match on this AVD needs its status bar back at 63 px. The keyboard
section would also need follow-up 4's two utility-key preferences set, and e40a6ca1e's new
label accepted. Otherwise E3 closes on the lead's acceptance after looking at the pictures. They
are in `/Volumes/2TB/aw-scratch/e3-5556-1920/{light,dark,font2}/`: `rust-X.png` beside
`compose-X.png`, with `diff-X.png` (strict), `aligned-X.png` and `shifted-X.png` showing the
failing pixels in red. `comparison.json`, `aligned.json` and `shifted.json` hold the counts, and
`vs-f4rust/font2/` holds the font-2 comparison with follow-up 4's Rust pictures. The keyboard
section with the old utility-key defaults is in `/Volumes/2TB/aw-scratch/e3-5556-oldutil-2011/`.

## The device afterwards

At 20:16 emulator-5556 had a display cutout it did not have at 19:43. Its status bar was 132 px,
and `dumpsys display` gave the cutout's inset as 132 px at the top; the window manager's insets
now differ by rotation. It had not restarted since 19:15. The first trace of the cutout in its
log is at 20:05. Nothing run here touches overlays. In this repository only `view-root-diff.py`
(E102) does, and it puts back the state it found. The overlay's state was neither printed nor
changed; that is for the lead.

At the end, the normal debug build of this branch, whose app code is main's, was installed with
`install-dev.sh` and the test APK uninstalled. The first restore of `view-start-selection` stopped
as [E126](settings-final-source.md#restoring-after-a-reinstall-on-api-36-e126) does on aw_keyboard,
so this AVD has it too. Settings were opened once with agent-device and the keyboard set with
`ime set`, then the restore passed and the verify after it was clean. The agent-device session is
closed and the emulator is left running.
