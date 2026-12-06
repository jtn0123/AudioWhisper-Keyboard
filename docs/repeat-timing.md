# Key repeat on the device, timed in the field (E14)

2026-12-06. Branch `test/e39-dictionary-state`, after the E39 commit 45b2e24ac, from main b52cb87bf.

## Why the hooked APK had not reached the device

The owed row said the hooked APK never reached the device, so neither renderer had accepted the
check. It was copied on 2026-11-21 from the package 12 note of 2026-11-13
([stage2-tts, deterministic long delete](stage2-tts.md#deterministic-long-delete)).

* **The hook.** `DeleteTiming.kt` (log tag `aw-delete`) came in with b1c9537ba on 2026-11-13. It is
  in every debug build, and logs Delete's down, hold, each repeat attempt, its tick or skip, each
  repeat deadline and the up, as uptime milliseconds, only while `log.tag.aw-delete` is `DEBUG`.
* **Why it did not get there on 2026-11-13.** The guest stalled before the build was installed:
  even `adb shell true` and logcat timed out, and T3 could not close or shut down the device,
  twice ([stage2-dictation, final device hold](stage2-dictation.md#final-device-hold-and-recovery-state)).
  That is the emulator and T3's device support, not our install path, so there is nothing of ours
  to fix.
* **It did get there the next day.** The fresh SSD acceptance on `emulator-5556` on 2026-11-14 ran
  `input.py`'s long delete with the hook on both renderers: 33 admitted deletes each, and every
  300 ms hold and 50 ms repeat deadline agreed with Android's
  ([stage2-input, fresh SSD acceptance](stage2-input.md#fresh-ssd-acceptance-2026-11-14)). The owed
  row missed that run.
* **What that run did not measure.** `input.py` reads the keyboard's own log and the field's final
  length. Nothing timed the edits as the field received them, which is what this check adds.

## Now

**The probe's edit trace.** `ProbeActivity` records each change to its field from its
`TextWatcher`: the uptime in milliseconds, and the UTF-16 units removed and added. It never keeps
the text. A broadcast of `com.jtn0123.renderprobe.EDITS` with `operation` `clear` or `publish`
and a 32-hex-digit `request` writes `files/edits.json` by temporary file and rename, tagged with
that request, so a stale file is never read as the answer. The trace holds at most 8,192 edits.

**`repeat-timing.py OUTPUT`.** It pins the same preferences as `input.py`: a 300 ms long-press,
Delete's long-press set to `NO_ACTION`, no hinted rows and no auto-capitals. It then runs each
renderer in the probe's no-suggestions field, which keeps the dictionary out of it, so it needs no
[dictionary session](dictionary-state.md).

* **Delete.** It loads the probe's 1,088-unit fixture, clears the trace, turns the hook on and
  holds Delete for two seconds. `delete-timing.py` checks the hook as before:
  * the hold's deadline is exactly 300 ms after the hold was scheduled;
  * each repeat's deadline is exactly Android's key repeat delay after it was scheduled;
  * the deletes equal the admitted ticks.

  The field's trace must then hold exactly one one-unit deletion per admitted tick, in order.
  None may reach the field before its tick: both processes read the same uptime clock.
* **A letter.** It empties the field, clears the trace and holds `a` for two seconds. A repeat would
  leave more than one unit.

It restores the pinned preferences, the renderer choice and accessibility, and saves and prints
numbers only.

## Tests

`test_repeat_timing.py`, 11 tests, runs the analysis on synthetic timestamps. The gate runs it,
with `test_delete_timing.py`'s 5, through `test` (`:app:testRepeatTiming`, pattern
`test_*_timing.py`). The delete-timing oracle's tests were not in the gate before. They check:

* the repeat start, the intervals and the tick-to-field times come from the field's own edits;
* an edit that is not one unit deleted, a missing or extra edit, an edit before its tick, and
  edits out of order each fail;
* a changed hold or repeat deadline fails in the oracle before any summary;
* the hold coroutine's start lag shows in the hold's due as measured from the key's down;
* a letter's single edit is no repeat, a repeating letter is reported with its intervals, and a
  replaced letter is not a repeat;
* edits that do not account for the field fail.

Before committing, 10 deliberate faults in the analysis were each caught by at least one test. One
needed a test added first: an accounting check that ignored the units removed.

## Device

On `emulator-5558` (`aw_keyboard`, Android 16). The keyboard was main's debug build (b52cb87bf,
APK `ec1ea5ded1b9`), whose app sources are identical to this branch's. The probe (`b559d45ece79`)
was installed by `scripts/install-dev.sh --probe`. Every tap and hold went through agent-device
(`AGENT_DEVICE`). There were three runs, each on both renderers. All times are in milliseconds.

| Run | Renderer | Held | Field edits | Hold due after down | Repeat deadline | First edit after down | Field interval min / median / max | Tick to field |
|---|---|---:|---:|---:|---:|---:|---|---|
| 1 | Compose | 1,997 | 32 | 300 | 50 | 308 | 50 / 54 / 61 | 1–6 |
| 1 | Rust | 1,989 | 32 | 301 | 50 | 306 | 51 / 54 / 59 | 1–8 |
| 2 | Compose | 2,006 | 33 | 301 | 50 | 306 | 52 / 53 / 55 | 1–4 |
| 2 | Rust | 2,014 | 33 | 300 | 50 | 304 | 52 / 52 / 57 | 1–2 |
| 3 | Compose | 1,990 | 33 | 300 | 50 | 305 | 50 / 52 / 55 | 1–5 |
| 3 | Rust | 1,996 | 33 | 300 | 50 | 307 | 51 / 52 / 56 | 1–4 |

* **The hold.** Its deadline was exactly 300 ms after it was scheduled every time. Measured from
  the key's down it was 300 or 301, because the hold coroutine starts up to 1 ms after the down.
* **Repeat start.** The first deletion reached the field 304–308 ms after the down. That is the
  300 ms hold, the coroutine's wake, the main-thread hops for the hold and repeat callbacks, and
  1–8 ms from the tick to the field.
* **Interval.** Every repeat deadline was exactly 50 ms after it was scheduled. The field received
  the deletions 50–61 ms apart, with a median of 52–54. The production loop waits its 50 ms after
  each repeat's work, including a main-thread hop, so each cycle is 50 ms plus that work. The
  keyboard's own ticks were 51–61 ms apart. No attempt was skipped.
* **Release.** In Compose's runs 1 and 2 the last deletion reached the field 1 ms after the up. It
  was a tick admitted before the release, which the oracle allows.
* **A letter.** In every run on both renderers, a two-second long-press on `a` gave one edit,
  adding one unit, and nothing after it. A letter's long-press does not repeat.

**Afterwards:**

* The private baseline was restored and verified. The dictionary files were at the baseline's
  hashes, with no copy aside.
* All 372 secure, global and system settings compared equal by hash with the record taken before.
* Our keyboard was the default input method, the emulator was muted, and no crash was logged.
* `log.tag.aw-delete` was left at `INFO`, as `input.py` leaves it, which is the default level.
