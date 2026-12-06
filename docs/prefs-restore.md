# The app prefs left in a fixture state (E1)

2026-12-06. Branch `test/e29-cpu-digests`, from main 0f4d75856. On `emulator-5558`
(`aw_keyboard`, Android 16, 1080×2400 at density 2.625).

## The question

Follow-up 3's device run on `aw_keyboard_ssd` (emulator-5556) could not reach the device for its
cleanup, so the AVD's app prefs stayed in that run's fixture state
([stage4-followup3, A3](stage4-followup3.md#a3-the-whole-instrumented-suite)). E1 owed a restore with
`SettingsDevice.cleanup`, then `settings-device-baseline.py --verify`.

## It was done on 2026-11-14

[Follow-up 4's baseline](stage4-followup4.md#baseline) records the restore. The AVD was
restored on 11-14 at 23:10, and `settings-device-baseline.py emulator-5556
.device-backup/stage4-followup3 --verify` then passed at 09:11, before anything changed. On
11-15 the suite ended with `SettingsDevice.cleanup` restoring the files exactly,
and `--verify` passed again at 16:40. The row was not closed at the time. Sessions on
`aw_keyboard_ssd` since have ended with `--verify` passing, for example
[settings-entry-device](settings-entry-device.md#the-device-afterwards) on 2026-12-05.
`aw_keyboard_ssd` belongs to another session today, so it was not touched again here.

## Today's tooling, on emulator-5558

`SettingsDevice.cleanup` belongs to the settings suite's runner, which runs only on
`aw_keyboard_ssd`. On emulator-5558 it refused before doing anything: "This proof requires the
aw_keyboard_ssd AVD". `settings-device-baseline.py --restore` works on any AVD it has a baseline
for. It puts back the app's files, including the prefs, as well as the settings the baseline
records, and `--verify` compares the files by hash. On emulator-5558:

1. `--verify` passed ("Baseline verified"), and the settings hash was saved.
2. A scratch script flipped the audio feedback dialog's title switch in the Rust settings
   screen and pressed OK, so one pref changed through the app itself.
3. `--verify` failed with "Baseline mismatch: files".
4. `--restore` put the files back, and `--verify` passed ("Baseline verified").

Afterwards every setting hashed as at step 1, with no key changed. The learned and
kept-as-typed words hash as before, our keyboard is the default, the one accessibility service
on is ours, not TalkBack, the emulator is muted and the crash buffer holds no crash of ours.

So E1 is closed. Its restore ran on 2026-11-14, and today's `--restore` and `--verify` find and
undo a changed pref on any AVD, with no need for `SettingsDevice.cleanup`.

adb was used for `ime set` after the `open`, for `emu avd name` when `SettingsDevice` checked
the AVD, for the baseline's and the hash scripts' `settings` and `run-as` reads and writes, and
for the volume and crash checks.
