# The time dial's "1 hour", on a device (E12)

2026-12-06. Branch `owed/e113-on`, on E19's commits. `b4b47eb0e` (2026-11-17) made the time
dial's hour and minute names plurals, so that a 24-hour 1 reads "1 hour" where Material's string
reads "1 hours", and gave `SettingsOtherThemeDevice` a step that waits for "1 hour" on the
24-hour dial. The emulator would not boot again that day, so the step had not run on a device
(E12; [stage4-other-theme, owed](stage4-other-theme.md#owed)). It has now: `other-theme` passed
3 runs of 3 on emulator-5556 (`aw_keyboard_ssd`, Android 16), muted, and a break of the plural
stopped it at that step.

## It had run before, unrecorded

E20's runs on 2026-12-05 ran `other-theme` at c764ad1f1, which holds `b4b47eb0e`, and passed both
clocks four times: run 5 and the three final runs
([settings-device-runs](settings-device-runs.md#the-final-runs)). The step was in the test then,
so it passed in each. Neither the receipts nor the doc name it, since a receipt holds a boolean for
each part of the walk and none for this wait, and the owed list kept E12.

## The step

The test opens every time dialog through `openTime`, which waits for the dial's hours. On a
24-hour clock it then waits for a node whose label is "1 hour". The 24-hour walk opens a time
dialog five times: twice to set the sunrise on the dial (`time_dial`), once to type the sunset
(`time_typed`), and twice to close it with Back and by rotating (`rotation_closes_sunrise`).

## Runs

The build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
at E19's commits, and `checkFixtureReferences` passed. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection other-theme`, which walks
the 12-hour clock and then the 24-hour one.

| Run | 12-hour | 24-hour |
|---|---:|---:|
| 1 | 14 of 14 | 14 of 14 |
| 2 | 14 of 14 | 14 of 14 |
| 3 | 14 of 14 | 14 of 14 |

Each count is of the receipt's booleans that held, among them `time_dial`, `time_typed` and
`rotation_closes_sunrise`.

## Proof that it catches the break

With the hour plural's `one` item reading "{v} hours", as Material's string does
(`app/src/main/res/values/strings_settings_renderer.xml`), the build ran once and was reverted
with `git checkout`. The 12-hour walk passed, 14 of 14, since a 12-hour dial reads "o'clock". The
24-hour walk stopped in its first time step, `theme:time:dial`, at "a 24-hour 1 is not read as one
hour".

## The device afterwards

After each of the four runs the runner restored the device, and its cleanup record found the editor,
importer and theme trees empty. Then the final gate's `assembleDebug` put the ordinary build back
with `scripts/install-dev.sh`, and `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection` passed `--restore` and then `--verify`. As after E19's runs,
the first `--restore` passed.

## What is not here

* **The phone.** P9 owes Other and Theme on the phone, the time dialog with them.
* **Other languages.** The plural is English only: the strings Jetpref and Material wrote are not
  translated, which is owed in the list.

## What is new

E12 is closed. Nothing new is owed.
