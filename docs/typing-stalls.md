# Taps typed as long presses in the CPU trials (E29)

2026-12-06. Branch `test/e29-cpu-digests`, from main 0f4d75856. On `emulator-5558`
(`aw_keyboard`, Android 16).

## The question

`run.sh` taps twelve letters 25 times each, holding each tap 35 ms, and checks the digest of
what the probe's field holds. Under host load, many trials typed another digest.
`explain-digest.py` found 20 of the first 24 to be one or two keys typed as their long-press hint,
and five more were not explained. E29 asked for those five, and whose fault a hint is: the
keyboard's, for reading a stalled tap as a long press, or the harness's. Nothing here reads the
field's text; only digests, unit indices, counts and times.

## The digests

Of the 126 typing digests kept from those trials and `run.sh` runs, 66 matched. `typing_verdict.py`
(below) explains the other 60 from the digest and the trial's frame log:

| Explanation | Trials | Hints in each |
|---|---:|---|
| Taps typed as their long-press hints | 56 | one in 39, two in 13, three in 4 |
| The same, found by a longer search | 2 | four (`render-benchmark-1-flaked`, all 300 units searched) and five (`e56m1-b`, among the 60 units near its late releases) |
| Presses that typed nothing | 2 | `e56g2`: six of `e`'s; `e56n2`: four of `r`'s, and one hint |

The five the row named all have three or four hints: the typing fan-out's main 1 (units 100,
102 and 117), main 1-c (273, 283 and 295) and `render-benchmark-1-flaked` (2, 31, 277 and 290),
the theme item's main 2-b (110, 199 and 215), and the subtype half's `branch-1` (68, 110 and
147). The hints fall on all twelve keys, so no key is special. Where a trial kept its popup
digest, the eight 500 ms holds after the taps typed what they should. The two short trials'
frame logs stamped 296 presses each; `e56n2` typed 296 units, so its four lost presses never
reached the keyboard.

## Whose fault

**The touches were taps.** The keyboard's frame log stamps each frame with the time of the last
touch it drew. Across the 115 frame logs kept, a press and its release were both drawn 22,397
times, and every one was stamped exactly 35 ms apart; the other 12,003 were drawn once. agent-device
stamps the release 35 ms after the press, whenever it delivers it.

**The keyboard waits from the press's arrival.** `InputEventDispatcher.sendDown` starts the
long-press delay (300 ms) when the press reaches the keyboard, and the release cancels it, as
Android's own views time a long click. The main thread reads a waiting release from its input
channel before it runs a due callback, so a release that has arrived always wins. A hint
therefore means the release had not reached the keyboard 300 ms after the press did.

**The harness delivered them late.** The subtype half's system traces followed agent-device's
presses into the keyboard and found its injector delivering each event late by its own amount,
the release up to 293 ms after its stamp, at a load average far below these trials'. A finger
has no injector: the touchscreen stamps its events and the input dispatcher delivers them in a
few milliseconds, and no keyboard can act on a release it has not been given. So the hints are
the harness's, and there is nothing of the keyboard's to compare with Gboard's.

## What the trials do now

* **`run.sh`** keeps the probe's edit trace, which times each unit's arrival in the field and
  never holds text, and streams the trial's log and the typing's, where it used to dump the
  trial's afterwards; it stops each stream once it holds the buffer's last line.
* **`typing_verdict.py`** classifies a trial from its digests, frame log and edit trace, and
  writes `<renderer>-typing-verdict.json`. A long press types at its release, so a hinted unit
  reached the field 300 ms or more after its press's stamp: the late units are searched for up
  to six hints, and any unit for up to three. It then tries one wrong character, a swap at a
  run's edge, a dropped press with another key typed, and presses that typed nothing, and checks
  the eight holds, where a hold that typed its letter was a press delivered late.
* **`run.sh` exits 3** for stalled touches alone, with "Stalled touches, not a wrong key (E29)"
  and the units, and 1 for anything else, with its kind. `cpu-trials.py` reports a stalled trial
  as such. `explain-digest.py` prints the same verdicts for digest files alone.

## On the device

Keyboard 1b57c35cb0d1 (main's sources: nothing here changes the app) and probe 49243dd8e2e7,
the Rust renderer, `cpu-trials.py --rust-only --trials 1`. A lag is a unit's arrival in the
field after its press's stamp, in ms, as min, median, p95 and max; a late unit's is 300 or more.

| Trials | Host load (1 min) | Lags | Late units | Verdict |
|---|---:|---|---:|---|
| Idle | low, not recorded | 43, 52, 59, 73 | 0 | Expected text |
| A busy loop on every core, twice | about 48 | 45, 64.5–65, 108–118, 146 and 392 | 0 and 1 | Expected text |
| During the full gate, four times | 13–43 | 43–44, 55–58, 71–119, 222–980 | 0, 0, 3, 0 | Expected text three times, stalled once |

The stalled trial typed its hints at units 70 and 80, an `e` and an `r`. Both presses drew both
stamps, 35 ms apart, and their units reached the field 980 and 804 ms after the press's stamp,
against a median of 58. `run.sh` exited 3 with "Stalled touches, not a wrong key (E29)" and the
two units, `cpu-trials.py` stopped with the same, and the eight holds typed what they should. A
third unit in that trial reached the field late and typed its letter, as one did under the busy
loop: its press was as late as its release, so the keyboard saw a tap. A late unit is needed for
a hint, not enough for one.

The first idle trial ran before `run.sh` streamed the typing, and its frame log kept 34 of the
300 stamps. Two of the trials during the gate typed the expected text and still failed, as
"Insufficient rendered CPU frames": the timing log, dumped after the trial, held 95 and 96 frames
of about 900.

**The streamed log.** `aw_keyboard`'s main log buffer is 256 KiB. After these trials it held
9,107 lines, 5,454 of them `AconfigPackage`'s and 1,317 `IPCThreadState`'s, from other
processes, and 273 of the keyboard's. So every dump in this session had kept 95 to 108 frames,
about a third of them the eight holds', and `cpu-trials.py` needs 100; earlier items' trials on
this emulator counted all 600 typing frames ([cpu-p95-results](cpu-p95-results.md)). With both
logs streamed, an idle trial (host load 7–12) and one with a busy loop on every core (load 39 at
its end) typed the expected text, and their timing logs held 930 and 908 frames, all of which the
CPU summary used. Their lags were 43, 54, 72 and 137, and 43, 57, 79 and 158.

## Afterwards

Home, then `settings-device-baseline.py --restore` and `--verify` ("Baseline verified").
Against the session's start the settings hash differs only in agent-device's own
`agent_device_ime_helper_previous_ime`. The learned and kept-as-typed words hash as before
(0e4114d26e8e and 2e341234cde7); streams 1, 2, 3 and 5 are at 0 and 4 and 10 at 1; our keyboard
is the default; the one accessibility service on is ours, not TalkBack; and the crash buffer
holds no crash of ours.
