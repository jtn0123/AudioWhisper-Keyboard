# The system bars' settle under load (E102)

2026-12-06. Branch `test/e29-cpu-digests`, from main 0f4d75856. On `emulator-5558`
(`aw_keyboard`, Android 16, 1080×2400 at density 2.625), from a host with 18 cores.

## The question

Once, on 2026-11-23, a `compose-free-device.py` run stopped on "System bars did not settle":
`settle` in `view-root-diff.py` had not seen the status and navigation bars' frames hold still
for 2 s within 20. Nothing recorded what kept them moving, and it has not come back. E102 asked
for a reproduction under load, then either what moves the bars, or a showing that 20 s is too
short on a loaded host, with `settle` made to say what kept moving before it gives up.

## What `settle` says now

`settle` keeps every read of the bars' sources. When they never hold still, the error gives the
timeout, the number of reads, and each bar's sources, id and frame, at each read, with a run of
equal reads written once:

```
System bars did not settle in 20 s: 11 reads 2 s apart; statusBars moved id=7 frame=[0,0][1080,132] -> id=7 frame=[0,0][1080,126] -> ...; navigationBars held id=9 frame=[0,2337][1080,2400]
```

That one is from `test_bars_that_never_hold_still_are_reported_by_source` in
`test_view_root_system.py`, where a fake status bar flips between two heights at every read and
the clock is the test's own. The gate runs it with the other eight through
`:app:testViewRootSystem`. The error holds bar ids and frames only, so it can be printed.

## Under load

A scratch script posed the emulator through `put_system`, the function the differential and
`compose-free-device.py` pose with, and timed each of its settles. Each pose was drawn at random
from the cutout overlay on or off, gesture or three-button navigation, rotation 0 or 90° and a
font scale of 1.0, 1.3 or 2.0. `put_system` settles once after a pose, or three times when the
cutout changes: after the overlay and after each font nudge ([status-bar-lag](status-bar-lag.md)).
The probe app was in front, as the home screen does not rotate.

| Load | Seed | Poses | Settles | Load average | Reads per settle | Slowest settle | Slowest pose |
|---|---:|---:|---:|---|---|---:|---:|
| The full gate | 102 | 16 | 30 | 24 to 45 | 2 or 3 | 4.65 s | 11.67 s |
| The full gate and 30 busy processes | 7 | 24 | 50 | 23 to 57 | 2 or 3 | 4.46 s | 11.38 s |

Every settle held. Two reads means the first comparison, 2 s in, found the bars still; three
means they moved once and then held. None needed a fourth read, even with the load average at
three times the cores, so the slowest used less than a quarter of the 20 s. Showing and hiding
the keyboard did not change either bar's source.

## What it leaves

The failure did not come back in 80 settles under load, and 20 s is not too short: it allows ten
reads where the slowest settle needed three. What moved the bars on 2026-11-23 is not known. If
it happens again, the error says which bar moved and through which frames, which is what the row
lacked. E102 is closed on that.

## Afterwards

Both runs put back the system state they posed: the cutout and navigation overlays, both rotation
settings and the font scale, compared by key with the state saved before each. Then home, and
`settings-device-baseline.py --restore` and `--verify` ("Baseline verified"). One setting outside
the baseline differed from the session's start, the input method subtype history, which the
`ime set` after opening the probe reorders. Its earlier value was the one match by hash among
21,976 candidates made from the current entries, and was put back; then every setting matched.
The learned and kept-as-typed words hash as before, our keyboard is the default, the one
accessibility service on is ours, not TalkBack, the emulator is muted and the crash buffer holds
no crash of ours.

adb was used for `ime set`, for `put_system`'s overlay, rotation and font scale changes and its
`dumpsys window` reads, for the hash scripts' `settings list`, `settings get` and `run-as`, for
putting the subtype history back, and for the volume and crash checks.
