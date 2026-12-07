# Settings on the final source (E2 to E5)

2026-12-06. Branch `fix/e123-harness-waits`, from main `4d038f9b1`. E2 to E5 owed the settings
device suite, the pictures, the group 1 walk and the Jetpref nodes on the final source. The app's
code is main's: the branch changes only the instrumented harness, the runner scripts and their
tests ([what had to change first](#what-had-to-change-first)). Everything ran on emulator-5558
(`aw_keyboard`, Android 16, API 36, 1080×2400 at 420 dpi), muted, under the Gradle lock, at host
load averages of about 18 to 48 on 18 cores with another session's emulator up.

The Compose settings screens are gone ([compose-removal](compose-removal.md), steps 2 to 12), so
"both renderers" now means Rust alone. The last run on both was
[stage4-followup4, Part 1](stage4-followup4.md#part-1-the-device-suite-and-the-gallery), on
`6d379a9c`; its receipts are the reference here.

Receipts are under ignored `/Volumes/2TB/aw-scratch/`: `e2-suite-1701/` for the suite and
`e2-parity-f4start/` for the run from follow-up 4's start. None holds typed text, field text,
learned words or clipboard contents.

1. [What had to change first](#what-had-to-change-first)
2. [E2: the suite](#e2-the-suite)
3. [Three modes that fail on this AVD (E124, E125)](#three-modes-that-fail-on-this-avd-e124-e125)
4. [Preference bytes with one renderer](#preference-bytes-with-one-renderer)
5. [E3: the final-source pictures](#e3-the-final-source-pictures)
6. [E4: the group 1 walk](#e4-the-group-1-walk)
7. [Restoring after a reinstall on API 36 (E126)](#restoring-after-a-reinstall-on-api-36-e126)
8. [E5: the 23 Jetpref nodes](#e5-the-23-jetpref-nodes)
9. [The device afterwards](#the-device-afterwards)

## What had to change first

None of these is in the app.

* **The AVD** (`414603f82`). `settings-device-baseline.py` has recorded `aw_keyboard` as well as
  `aw_keyboard_ssd` since it began recording the AVD, but the settings runners still refused
  anything but `aw_keyboard_ssd`. `SettingsDevice` now takes the AVD its baseline records, and
  `aw_keyboard_ssd` for a baseline that records none; `settings-device-tests.py`,
  `settings-pictures.py` and the wrapper follow it. emulator-5554 is still refused first.
  `test_settings_ui.py` gains six cases and now runs in the gate as `testSettingsUi`.
* **Android 16's keyboard picker** (`ebb7e8d91`). The `ui` walk's last step asks for the keyboard
  picker and checks it appears. On this AVD it never passed, and it left the picker up, so the
  cleanup then failed with *The original IME did not start*. API 36 shows the picker as the window
  *IME Switcher Menu*, which no accessibility service is told of. While the settings screen is up
  the menu does not take the input focus either: a window list sampled every half second beside
  one run had it on screen for 12 s with the focus on the screen throughout, and it took the focus
  only once the screen was gone. The walk now also looks for the menu in Window Manager's window
  list, read inside the test and never kept or logged. When only that shows it, the screen is
  closed first, then Back dismisses the menu, and the walk waits until the window is gone.
* **The editor walk's saved-state version** (`6dc598aaf`). `SettingsEditorDevice` reads Rust's
  saved settings state by slot and pinned its version at 6, while `render_settings_state.rs`
  writes 11. The slots it reads are unchanged, so only the pin was stale, and `text` failed at its
  first check. Only a device run checked the pin; a host test in `test_settings_ui.py` now reads
  both files and fails when they disagree. It failed against the old pin.

The emulator's clock runs 11.1 s behind the host's. Logcat times here are converted to the host's.

## E2: the suite

The fixture build (`./gradlew -PsettingsFixture=true assembleDebug assembleDebugAndroidTest`) was
installed with `scripts/install-dev.sh` and the test APK with `adb install -r -t`. Each mode was its
own run of `scripts/settings-device-tests.py BASELINE MODE` under the lock, followed by
`settings-device-baseline.py --verify`. `ui` ran on the build with the first two fixes, and the
rest on the build with all three; the third changes only the editor walk.

| Mode | Host time | Result |
|---|---|---|
| `ui` | 17:39:08–17:41:44 | passed. 102 audit checkpoints (follow-up 4's Rust run had 94: 93 the same, 9 new, 1 gone) and 1015 audited nodes, 0 violations, 0 known defects; 12 home routes; the keyboard picker presented; preference file 5438 bytes. |
| group 1 walk | (in `ui`) | Rows exercised: input feedback 17, Smartbar 7, gestures 20, clipboard 24, media 13; none never enabled; the vibrator facts match. The same rows in the same order as follow-up 4's receipt for each renderer. |
| group 2 walk | (in `ui`) | Rows exercised: Typing 17, user dictionaries 4, physical keyboard 1, About 6, Dictation 1. Typing has two rows follow-up 4 did not, both added since: *learn tap aim* (a switch) and *autocorrect* (a dialog). About's changelog row names the build's commit, so its link differs. |
| `text` | 17:46:21–17:46:34 | passed. 18 InputConnection operations, 2 selection handles, handle drag, recreate mid-composition. The dictation vocabulary field took 9 operations, is multi-line and was restored. Follow-up 4's Rust run had the same counts. |
| `death` | 17:46:34–17:46:47 | passed. New pid, bundle restored. |
| `crash` | 17:46:48–17:47:11 | passed, light and dark. Native-load failure, sanitized copy details, clipboard restored, IME fallback notice, 3 show/hide cycles, spell checker inert. |
| `metrics` | 17:48:25–17:48:36 | passed. |
| `other-theme` | 17:48:37–17:51:44 | passed. |
| `extensions` | 17:55:26–17:55:56 | passed. |
| `editor` | 17:56:41–17:57:07 | passed. |
| `setup` | 17:58:02–17:58:35 | passed. |
| `file-choice` | 17:58:36–17:59:48 | passed. |
| `label-fit` | 17:59:49–18:00:13 | passed. |
| `backup-saf` | 18:00:14–18:00:59 | passed. |
| `entry` | 17:51:45–17:52:36, 17:54:31–17:55:18, and 18:02:19–18:03:13 with `7d189caa9` reverted | failed: E124, [below](#three-modes-that-fail-on-this-avd-e124-e125). Passed once the test was fixed, 19:49:57–19:50:15. |
| `import` | 17:55:56–17:56:16, again 18:41:50–18:42:16 | failed: E125. Passed once the step was fixed, 19:58:33–19:58:55. |
| `editor-add` | 17:57:07–17:57:32, again 18:42:17–18:42:46 | failed: E125. |

E2 asked for `ui`, `text`, `death` and `crash`, and those passed. The other modes of `all` ran
too, one at a time, because `all` stops at its first failure. E2 also owed the retained Compose
path's 23 unlabeled controls; they are E5's, and [gone](#e5-the-23-jetpref-nodes).

Of the 19 verifies after a mode, 7 passed and 12 failed with *Baseline mismatch: files*. The file
diff after 11 of those found one changed key, `smartbar__shared_actions_expanded`, and no other
difference; after `crash` it printed nothing. That is the keyboard's own state, which it writes
from what the strip shows each time it starts, and the suite's own check leaves it out
([settings-device-runs](settings-device-runs.md#the-restore-check-and-the-strips-state)).

## Three modes that fail on this AVD (E124, E125)

All three passed on emulator-5556 (`aw_keyboard_ssd`, also Android 16) when they were written:
`entry` for E43, `import` for E37 and `editor-add` for E113.

**`entry`** (E124) failed the same four cases in each of two runs: a `.flex` opened and a `.flex`
shared, fresh and later. Each wants the importer on its route with `uuid=`, which it takes once it
has read the file into a workspace
([settings-entry-device](settings-entry-device.md#how-a-case-is-judged)). Each saw the importer's
plain route, which Rust sets when the read fails, the import is lost, or no file opened. The other
21 cases passed. Our process logged no exception. Android logged `Bundle` class-cast warnings
about `EXTRA_STREAM` from `system_server`, which are its own. A third run on a build with
`7d189caa9` reverted, the newest change to the settings file work, failed the same way, so it is
not that.

The cause was the test, as the bisect on aw_keyboard_ssd also found
([settings-final-source-ssd](settings-final-source-ssd.md#two-of-the-three-modes-are-regressions-e124-e125)). Its `.flex` is one of the
app's own files, in the cache's `backup-and-restore` folder, which with `gifs` is all the app's
FileProvider serves. Since `1a3bd19c7`, settings empties that folder when it closes for good
(`BackupWork.closed`, from `FlorisAppActivity.onDestroy`), and the cases before each `.flex` one
close it. So the file was gone when the intent came, the read failed, and Rust took the plain
route, as it should for a file it cannot read. The extras were never the problem: the opened and
the shared cases failed alike, and both reach the same read. The test now writes the fixture
again just before an intent hands it over (`SettingsEntryDevice.send`). With that, `entry` passed
all 25 cases on emulator-5558 at 19:49:57–19:50:15, and the baseline verified after it.

The phone is not affected. A `.flex` opened from Files or shared from another app comes as that
app's content Uri. The importer reads it through the content resolver into a workspace of its
own, under the cache's `importer` folder (`CacheManager.readFromUriIntoCache`), and closing
settings empties only `backup-and-restore`.

**`import`** (E125) stopped at `open_with_this_app`, after 11 steps had passed, and
**`editor-add`** (E125) at `picker_lists`, after 3. Each was run again at 18:41:50–18:42:46, once
the pictures were done, in case the host's load (E40) had stopped them, and stopped at the same
step. So that a stop like these shows what the other window held, a failure file now has
`other_window`: that window's package and title, and each node's class, id, whether it is
clickable and its label. A label inside a file list, longer than 40 characters, or with a digit or
a dot, which a file's name could be, is kept as its length only.

* **`import`'s stop is this AVD's.** The step expected the *Open with* that names the one app able
  to open a `.flex` in its title and asks just once or always, which is what aw_keyboard_ssd shows.
  Here Android lists two, the keyboard and Google Wallet, so it shows the list kind: titled *Open
  with*, a row for each app, ours labelled with the app's name over the importer's, and *Just
  once* off until a row is chosen. The step now takes either kind. It finds our row by its label's
  first line, presses it, waits for *Just once* to be on and presses that. `import` passed all 19
  steps at 19:58:33–19:58:55, and the baseline verified after it. It was not run on aw_keyboard_ssd
  with the change.
* **`editor-add`'s stop is the test's**, as the bisect on aw_keyboard_ssd found (below). Its window
  at the stop on this AVD, at 19:59:14, shows what that bisect inferred: Google's DocumentsUI listed
  the test package once among its roots, by the fixture picker's label, and not the wrong-type
  picker the step wants. Its fix belongs with E32's and E113's tests and is not made here.

The phone is not affected by either: both were the tests' steps. On a phone with Google Wallet,
though, opening a `.flex` will offer Wallet beside the keyboard, so the owner picks the keyboard
from a list instead of confirming the one app.

Later the same day, on aw_keyboard_ssd, only `import`'s stop proved to be this AVD's. `entry` and
`editor-add` fail there too, since `1a3bd19c7` and `3a1241697`, each pinned against a parent that
passes, as [settings-final-source-ssd](settings-final-source-ssd.md) records
[there](settings-final-source-ssd.md#two-of-the-three-modes-are-regressions-e124-e125).

## Preference bytes with one renderer

Follow-up 4 compared the preference file the Compose run left with the Rust run's, from the same
start, and they were byte-identical. With one renderer there is nothing to compare at the same
time, and follow-up 4 kept only each file's size and digest.

So `ui` and `text` ran again at 18:06:14–18:09:40 from follow-up 4's own start: its starting
preference file, 647 bytes. The app writes the same lines in a different order now, so the file
was put in today's order first; an exact restore of the old order fails, because the app rewrites
it at once. The walks matched those above. The preference files ended at:

| Mode | Follow-up 4 (both renderers) | Now |
|---|---:|---:|
| `ui` | 5289 bytes | 5324 bytes |
| `text` | 714 bytes | 676 bytes |

`text` is 38 bytes shorter, exactly the length of the line the removed Rust settings switch took
when on, which follow-up 4's runs set to choose the renderer. `ui` lacks that line too, so it
gained 73 bytes, which fits the group 2 walk's two new Typing rows. Follow-up 4's files are gone,
so the 38 bytes cannot be shown by key; the 73 are, [in E4](#e4-the-group-1-walk).

## E3: the final-source pictures

E3 owed the 51 keyboard pairs (17 pictures in each of light, dark and font scale 2) and the group 1
gallery, with the strict diff. `settings-pictures.py --sections keyboard group-one --appearance all`
captured them on Rust at 18:10:09–18:41:17, from follow-up 4's starting preferences, with exit
code 0: 66 pictures per theme, the 17 and 49 of group 1, of which 14 are pages and 52 dialogs. With
no Compose screens left, each was paired with its Compose picture from follow-up 4's final capture
(`build/stage4-followup4/pictures-final`, on `6d379a9c`), where Rust had matched Compose 76 of 76
in light and in dark.

**The strict diff matches none of the 198 pairs**, with maximum channel errors of 207 to 247. It
cannot match on this AVD. aw_keyboard has a display cutout, so its status bar is 132 px tall where
aw_keyboard_ssd's, which took the reference, is 63 px. Everything below it sits 69 px lower and the
page is cut 69 px sooner at the bottom, and the strict rule does no alignment.

So the same rule (3/255 per channel, outside a one-pixel edge band) was run a second time with
each 40-row band of the new picture moved to the vertical shift where it agrees best with the
reference, searched within 100 rows. The status bars and the bottom 72 rows were left out. Most
bands landed 69 to 71 rows up. The script, `aligned.py`, is with the receipts, not committed.

| Theme | Pages that match | Dialogs that match | Pairs failing in one band only | Median failing pixels, pages / dialogs |
| --- | ---: | ---: | ---: | ---: |
| Light | 2 of 14 | 0 of 52 | 11 | 4,648 / 19,740 |
| Dark | 2 of 14 | 0 of 52 | 11 | 4,634 / 20,553 |
| Font 2 | 0 of 14 | 0 of 52 | 0 | 103,182 / 78,274 |

* **Pages.** Home and Smartbar match in light and dark. In the three one-band pages looked at
  (input feedback, media and the lower gestures page, light), the failing pixels are one
  full-width line, 7 to 17 rows tall, along the edge of a row's background: once the band's text
  is aligned, that edge is still a few rows off.
* **Dialogs.** In light, 24,559 failing pixels are inside the dialog's own rectangle and
  1,452,092 outside it, behind the scrim; in dark, 31,228 and 1,517,341. Inside, 4 light and 3
  dark dialogs have none, the medians are 52 and 252, and the most is 2,529 and 3,570. Those over
  1,000 are the five input-feedback dialogs, clipboard auto-clean, and the keyboard section's
  dialogs 00, 01 and 02, with clipboard history size and dialog 13 in light only. In the one
  dialog looked at, the page behind the scrim is scrolled to a different
  offset, which a viewport 69 px shorter would explain. That it explains them all is not shown.
* **Font 2** matches nowhere, as in follow-up 4, where Rust wraps titles that Compose ellipsizes.
  Against follow-up 4's Rust font-2 pictures instead, home matches and the medians fall by more than
  half (45,825 and 34,889), but the 69 px still moves every scrolled page, so this AVD cannot show the drawing
  is unchanged at font 2 either.

E3 stays owed. What would close it is the same capture on aw_keyboard_ssd, strict-diffed against
these Compose pictures, or the lead's acceptance after looking at the pictures. All of them are in
`/Volumes/2TB/aw-scratch/e3-pictures-1810/{light,dark,font2}/`: `rust-X.png` beside `compose-X.png`,
with `diff-X.png` (strict) and `aligned-X.png` (aligned) showing the failing pixels in red.
`comparison.json`, `aligned.json` and `in-dialog.json` hold the counts. The capture restored this
AVD's baseline after it, and the verify found only the strip's state changed.

The same capture on aw_keyboard_ssd later that day matched none either: its status bar had become
74 px, not follow-up 4's 63. Row by row it narrows to that bar, a changed default and a renamed
row on the keyboard pages, and the dialogs' half-pixel move
([settings-final-source-ssd, E3](settings-final-source-ssd.md#e3-the-pictures-on-aw_keyboard_ssd)).

## E4: the group 1 walk

Part B owed the group 1 walk on both renderers, with the walk and preference comparison. The walk
runs inside `ui`, so it ran twice on Rust: in E2's run from this AVD's baseline, and from follow-up
4's start at 18:06:14–18:09:23. Both times it exercised the same rows, entry for entry and in the
same order, as follow-up 4's receipt for Compose and for Rust: input feedback 17, Smartbar 7,
gestures 20, clipboard 24, media 13, with none never enabled. The vibrator facts were the same: a
vibrator with amplitude control, and the duration and strength rows enabled.

The preference comparison is [above](#preference-bytes-with-one-renderer). With one renderer it
can only be made against follow-up 4's sizes, so `ui`'s receipt now keeps its end file's lines as
`preference_lines`: each line's key and its length in bytes with its line break, never its value.
Run from follow-up 4's start at 20:23:45–20:26:29, `ui` passed with the same group 1 walk, and its
file ended at 5324 bytes in 123 lines, as at 18:06.

| Lines | Bytes |
|---|---:|
| `correction__auto_correct` (*autocorrect*, new in Typing) | 40 |
| `suggestion__learn_tap_aim` (*learn tap aim*, new in Typing) | 33 |
| The other 121 | 5251 |

5251 is follow-up 4's 5289 less the 38 of the removed renderer line. All 16 of the start file's keys
are still there, and no key appears twice. So the two new Typing rows make up the 73 bytes, and
E4 is closed.

Three things came up on the way:

* **The start's restore.** At 19:59 and 20:13 the run stopped before the walk. At 20:13, the one
  compared by key, the restored file differed in
  `smartbar__shared_actions_expand_with_animation`. The keyboard writes it at each start, as it
  does `smartbar__shared_actions_expanded`, and follow-up 4's start holds the value the strip
  leaves once drawn. The 18:06 run passed only because the keyboard's write came after the check.
  The check now leaves out that key too
  ([settings-device-runs](settings-device-runs.md#the-restore-check-and-the-strips-state)).
* **Two stops at the keyboard picker.** The runs at 19:51:02–19:53:52 and 20:19:55–20:22:44
  walked all 102 screens and then stopped at the last step: the keyboard picker had not closed
  within the wait after Back. Each time the picker's window was focused and settings' was gone, so
  the Back most likely reached settings before the picker took the focus. Each run's own clean-up
  restore then found the keyboard's process not started (*The original IME did not start*), and
  the baseline verified after the restore that followed. Host load was about 12 to 15 at the
  second. The step passed at 17:39, 18:06 and 20:23, so 3 of the 5 `ui` runs on this AVD that
  reached it. That is owed as E127.
* **The digest.** The end file's digest differs from the 18:06 run's, at the same size. The
  installed build differs between the two, and `internal__version_last_use`, which holds the
  build's version, is one of the two start lines whose length changed, so it is the likely line.
  18:06 kept no lines to show it.

## Restoring after a reinstall on API 36 (E126)

After an APK is reinstalled, `settings-device-baseline.py --restore` failed on this AVD with *The
original keyboard did not start*. `ime set` to the IME already selected does not bind it again, and
nothing starts the app's process. Opening the settings screen once with agent-device, `ime set`,
closing agent-device and restoring again worked each of the four times.

`--restore` now takes that step itself. When the keyboard's process has not appeared 12 s after
`ime set`, it says so, opens the app by its launcher entry, sends it to the home screen, puts the
app's files back again, since opening the app may write them, sets the keyboard again and waits
12 s more. The launcher entry is named by its component, `SettingsLauncherAlias`: an intent that
names only the package resolves to nothing, as a launcher filter has no `DEFAULT` category, which
is how the first device try of this failed. Host tests cover a keyboard that starts at once, one
that starts only once the app is opened, one that never starts, another keyboard as the
baseline's, and the alias against the manifest's launcher entry.

On emulator-5558 at 19:57:55 the app was reinstalled with `install-dev.sh`, after which the
keyboard had no process. `--restore` alone, with no agent-device step, opened the app once and
returned 0 after 16 s with the keyboard's process up, and the verify after it passed.

## E5: the 23 Jetpref nodes

The 23 were audit nodes on the Compose path, counted at every checkpoint that saw them, not 23
controls ([stage4-followup3, A4](stage4-followup3.md#a4-the-23-unlabeled-controls)): 13 were the
bare switch Jetpref's `ListPreference` draws beside a linked row, and 10 the Material `Slider` in
`DialogSliderPreference`'s dialog. Follow-up 4 named three more shapes, all Compose's: Jetpref's
list entries with no radio role, and FlorisBoard's `FlorisSimpleCard` and `FlorisHyperlinkText`
with no role ([stage4-followup4, A4](stage4-followup4.md#a4-the-compose-accessibility-classification)).
E2 owed them too, as the retained Compose path's unlabeled controls.

None is left to fix or explain. Each went with the screens that drew it:

* No file in `app/src/main` names `ListPreference`, `DialogSliderPreference`, `SwitchPreference`,
  `JetPrefAlertDialog`, `FlorisSimpleCard` or `FlorisHyperlinkText` as a word, but for one comment
  in `RendererAccessibility.kt`. The Compose screens that used them went in
  [compose-removal](compose-removal.md) steps 2 to 11, and the Compose settings host in step 12.
  The one Jetpref UI import left in the app is `ColorRepresentation`, an enum, in `AppPrefs.kt`.
  `jetpref-datastore-ui` and `jetpref-material-ui` stay dependencies until step K, for
  `observeAsState` and that enum.
* The harness's named defects (`knownDefect`, and the role-less shapes) apply only to a screen with
  no Rust settings view (`SettingsHarness.kt`, `!compose -> null`). E2's `ui` run met none, and
  `settings-device-tests.py` fails a run that reports any.
* Rust's counterparts are labelled and have their roles. E2's `ui` audited 1015 nodes at 102
  checkpoints with no violation, among them 27 sliders (`SeekBar`), 213 radio buttons and 121
  switches. `accessibility-result.json` now holds `passed`, `violations` (0) and
  `picker_presented`, with `real_talkback_phone_session` still owed, and no `acceptance_complete`,
  which only the Compose defects held false.

Nothing here is Rust's, so nothing was changed in Rust. A real TalkBack session on the phone is
still owed, as P6.

## The device afterwards

Each mode's restore put the app's files, the secure settings and the font scale back, and
`settings-device-baseline.py --verify` found only the strip's state changed.

At the end, the gate's debug build of `4503c0869`, whose app code is main's, was installed with
`install-dev.sh` at 19:06:43, the keyboard was rebound by hand, as before
[E126](#restoring-after-a-reinstall-on-api-36-e126) was built, and the baseline restored. The verify
again found only the strip's state changed. This app is the default keyboard and its process
is running. The test APK stays installed, the agent-device session is closed, and the emulator
is left running.

After E124, E125's `import`, E126 and E4, with this branch rebased onto main `2238e57c9`,
`entry` (25 of 25 cases) and `import` (19 of 19 steps) passed again on its build at
20:36:11–20:36:48, each with a clean verify. The keyboard is the settings fixture debug build that
`install-dev.sh` installed at 19:57:56 for E126, whose app code is main's. The test APK was
uninstalled at 20:39:31, after which the baseline verified, this app is the default keyboard with
its process running, and TalkBack is off. agent-device was not opened for any of this, and the
emulator is left running.
