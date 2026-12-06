# Settings on a device: Part A, an upgrade and removing a subtype (E18)

2026-12-06. Branch `fix/e18-settings-device`, on `fix/e104-dialog-height` (ee82ea127).

## The question

E18 carried stage 2 package 17's device checks from
[stage2-settings, owed device checks](stage2-settings.md#owed-device-checks):

* Part A, and the backup and utility checks, first.
* Then mixed synthetic settings and two subtypes on the build before the change, an upgrade
  with `scripts/install-dev.sh`, and every value compared.
* Removing the active subtype through the UI, and comparing the fallback.
* The existing fixtures on both renderers, with the long-delete oracle.
* A clean `FATAL` scan, the restore, and `shutdown`.

The row says none of it ran, copied from that section, which was written before the device came
back. The same document's [fresh SSD acceptance](stage2-settings.md#fresh-ssd-acceptance-2026-11-14) and
[stage2-tts, Part A](stage2-tts.md#part-a) record all of it passing on 2026-11-14, on
emulator-5556. Since then the settings screens have moved to Rust: the migration now resets
`other__rust_settings_prototype`, since "Rust always draws settings now". The keyboard has
changed under them too. So each check ran again here, on today's code, on emulator-5558, muted.

## Part A

The keyboard was the debug build of ee82ea127, installed with `scripts/install-dev.sh`. The
render probe was built by `scripts/render-benchmark/build.sh` and installed with `--probe`.
`typing-suite.py` ran each suite in its own dictionary session, from the committed fixture, and
put the device's own learned and kept-as-typed files back after each, checked by hash. No build
ran during any suite.

| Suite | Both renderers |
|---|---|
| regression | 300 keys typed `809d588b…` (300 units), and `c14d19d2…` (308 units) after the eight holds; each verdict "expected" |
| suggestions | autocorrect `6e5ce6af…` and candidate pick `106a5842…` |
| editor | the emoji word delete, seven emoji backspaces, autocorrect revert, capital after a period, URL, email, password and an external edit, each at its fixed digest |
| input | every record, and the timestamp-driven long delete (below) |
| input-glide | passed |
| modes | all eight: characters, symbols, symbols2, numeric, numeric advanced, phone, phone2, password; Compose's records equal Rust's |
| nlp | passed |

The long delete held Delete for 2 s on 1,088 units. The oracle admitted 32 deletes on Compose,
leaving 1,056 units, and 30 on Rust, leaving 1,058. Each field equalled the source's prefix of
that length, with the selection at its end. The oracle takes the count from the timestamps,
not from a fixed number, so 2026-11-14's 33 is not a target.

`nlp-learning.py` ran on a `-PrendererFixture=true` build of the same commit, with its test APK
installed by `--probe`. On both renderers it reports the typed word learned, the
auto-correction learned and undone, incognito unchanged, and no password candidates. The normal
debug build went back on afterwards.

Three runs stopped early, and each passed when run again unchanged:

* The first `typing-suite.py` stopped within a second, before any input. agent-device's command
  file had gone: the device panel had dropped at 08:48, and `device_open` gave it back.
* `editor`, on Rust, after Compose had passed every fixture, timed out waiting for the caps
  field's keys to show capitals (`ready-caps`). Stage 2 met the same step failing once on
  2026-11-14 ([stage2-tts, Part A](stage2-tts.md#part-a)).
* `input` timed out after Compose had passed, while switching to Rust: "Renderer setting was not
  persisted".

Neither of the last two changed a digest. E123 found and fixed their causes
([editor-early-stops](editor-early-stops.md)).

The 17 extra records (`acceptance-extras.py`) did not run with E18. They compare against the
records accepted on 2026-11-14, which are kept only in the main checkout's ignored `build/`. E122
ran them later that day on emulator-5558, muted, under the Gradle lock, with a
`-PrendererFixture=true` build and a hash-checked copy of those records:

* 11 are equal: `chrome/comparison.json`, both clipboard `workflow.json`, all 6 controller records,
  and on Rust `five-emoji-digest.json` and `recents-verdict.json`.
* The 4 Compose `panels` records did not run. `panels.py` waits for the Smartbar's Emoji button
  before it starts, and 985137ca4 (2026-11-16) moved emoji to a key beside the space bar. No node
  in Compose's tree has a text or description containing "moji" now. Rust's emoji key is labelled
  Emoji, so its wait passes.
* Rust's `arrangement.json` and `editing-digest.json` did not run. `panels.py` stopped at "Expected
  fixed panel target missing": the overflow panel's actions changed after 2026-11-14 (no media
  action; clipboard mode and incognito are new), and its scrolled-down capture no longer shows
  Copy, which the script taps.

`acceptance-extras.py` stops at its first failing phase. So the 9 records after `panels` ran
through a scratch runner that cut the `panels` loop out of its `main()`, and Rust's `panels`
phase ran alone the same way. Both used a device baseline without the six preferences 5558 had
set since 2026-11-14 (the utility key action, the subtypes, emoji history, popups, the settings
theme and forced incognito), and with 2026-11-14's Smartbar animation value. Compose's wait saw no
Emoji node with or without them. The 6 `panels` records need `panels.py` brought up to today's
keyboard and a new accepted baseline, so E122 keeps them owed.

## Backup and utilities

E19 ran these today on the Rust screens, on emulator-5556, through the system picker
([backup-restore-device](backup-restore-device.md)). They did not run again here.

## The upgrade

`install-dev.sh` never uninstalls, and it installs only as an update. Putting the old build over
the keyboard would run the keyboard's own stores through a downgrade. So both builds were made
under a throwaway id, `com.jtn0123.audiowhisper.keyboard.e18`, changing only `applicationId`:

* 33b8db506, the commit the row names;
* ee82ea127, this branch's base.

Both are version code 117 and signed with the debug key. Each was installed with
`install-dev.sh --probe`, which is `adb install -r`. The app was uninstalled at the end.

Before the old build first started, its settings file was written through `run-as`. It held eight
synthetic values, plus Setup marked done and the notification prompt answered:

* a boolean: the utility key, off, where today's default is on;
* an integer: the portrait height factor;
* a long: the active subtype, 119;
* two subtypes, English (United States) as 20 and French (France) as 119;
* the action arrangement: the default with two actions swapped and one hidden;
* the emoji history: one pinned, two recent;
* an enum: the hinted number row's mode;
* a theme id.

The checks compare the stored file key by key, by bytes, and print only key names and counts.

1. **The old build started**, and its settings opened. The file then had 14 keys. All eight
   values were unchanged. The four new keys are the two version stamps and two smartbar
   bookkeeping flags.
2. **Removing French on the old build.** A long press on French (France), then Yes. Exactly two
   keys changed, the subtype list and the active id: two subtypes became one, and English became
   active.
3. **Putting the first file back.** After a restart, all 14 keys equalled it.
4. **The upgrade.** After ee82ea127 was installed over the old build, its Rust Languages &
   Layouts listed both subtypes. 13 of 14 keys were byte-equal. The one that changed,
   `internal__version_last_use`, equals the installed version name, and it named 33b8db506
   before.
5. **Removing French on today's build.** The Delete button on French (France)'s row, and the
   Undo bar showed. Again exactly the subtype list and the active id changed, and both are
   byte-equal to the old build's. The whole file differs from the old build's after removal only
   in `internal__version_last_use`.

On 2026-11-14 a test probe compared all 143 resolved values. Here the stored file is compared
instead. It holds every value a user has set, and a default the new build changed only reaches a
key that was never stored. The utility key shows it: its default was off at 33b8db506 and is on
now (`catalogue.tsv`), and the stored off came through.

## The FATAL scan

logcat's main, system and crash buffers were filtered to `FATAL|AndroidRuntime`, from 08:48:57
(device time) to the end. That gave 4,489 lines, and none contains `FATAL`. Every line is an
`AndroidRuntime` debug or info line from a shell tool that adb started:

* 898 runtime starts, each with its boot image, lock profiling and main entry line;
* 897 `VM exiting with result code 0`.

No process crashed, and the crash buffer has no entry from the app.

## The device afterwards

`shutdown` did not run: emulator-5558 belongs to the lead and stays booted. The device session
was closed.

* The baseline was restored and verified.
* The settings hashes equal the start's, once agent-device's
  `agent_device_ime_helper_previous_ime` was put back. Its reopened session had saved our
  keyboard there.
* The learned and kept dictionaries match their start hashes, with no folders set aside.
* The default IME is ours, and one accessibility service is on: ours, not TalkBack.
* The emulator stayed muted, there is no density override, and the crash buffer has no entry
  from the app.
* The render probe and the test APK were installed before and are updated. The throwaway app is
  gone.

adb was used for what agent-device cannot do:

* `ime set`;
* the harness's own reads and writes: the probe's files through `run-as`, the accessibility
  settings, `setprop log.tag.aw-delete`, logcat, the stream volumes, `dumpsys`;
* `input motionevent`, which `input.py` uses for the accent popup's slide and `gestures.py`
  for glide paths and a cancel, since agent-device's pan cannot draw them;
* `am instrument` for the learning wrapper's fixture controller;
* the installs, the throwaway app's uninstall, `pm list packages` and its version name;
* `run-as` writes and reads of the throwaway app's settings, and `am force-stop`;
* `settings put secure agent_device_ime_helper_previous_ime`;
* the baseline, settings and dictionary hashes' reads.

## What is not here

* **6 of the 17 extra records.** E122 owes the `panels` records, which need `panels.py` updated
  and a new baseline ([Part A](#part-a)).
* **The phone.** Nothing here ran on it.
