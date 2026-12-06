# The status bar a cutout change leaves behind (E53)

2026-12-06. Branch `test/e39-dictionary-state`, after the E14 commit 89f1ab3e3, from main
b52cb87bf. On `emulator-5558` (`aw_keyboard`, Android 16, 1080 × 2400).

## The flake

Across runs of the [seeded differential](phase3-view-root.md#seeded-differential-against-main),
on main and on the plain-View root alike, the keyboard's top moved by a pixel or two:

* `fd44adddbc` (portrait, 3-button navigation, font scale 2.0, height 80, bottom offset 12): 1682
  or 1684.
* The baseline `9b82474e24` (portrait, gesture navigation): 1561 or 1562.
* `7a0cde4a3f` (portrait, the emulated cutout, font scale 1.3): the window's frame starting at
  126 or 132.
* `compose-free-device.py`, one run: 1429 instead of 1430 for 30 poses in a row.

The owed row read this as both roots measuring the bars while SystemUI was still resizing them.
It is not that.

## What changes between the two values

A temporary build, never committed, logged the numbers the plain-View root plans each layout
from. Those are the bars, the display, the measure spec, and the plan's row height, box top and
box height. For `fd44adddbc`, only the status bar's height differed between the two outcomes:

| Status bar | Navigation bar | Display | Measure spec | Row | Box top | Box height | Surface top |
|---:|---:|---|---:|---:|---:|---:|---:|
| 132 | 126 | 1080 × 2400 | 2268 | 117 | 1552 | 716 | 1684 |
| 126 | 126 | 1080 × 2400 | 2268 | 117 | 1550 | 718 | 1682 |

The input view's height takes the screen less both bars, so 6 px of status bar moves the top by 2.
The root plans from exactly what the system reports.

## Where the 6 px come from

`aw_keyboard`'s status bar is 132 px in portrait with its own cutout, and 126 with the tall
cutout that the differential's overlay emulates. In landscape it is 74 either way. The window
manager's decor for the current rotation (`overrideNonDecorInsets` in `dumpsys window
displays`) always had the right portrait height. The status bar itself often kept the old one:

| Transition | Kept the old height |
|---|---|
| `f8a19a8b16` (landscape, cutout) then `fd44adddbc` (portrait, none) | 10 of 12 |
| `fd44adddbc` from the original state (no cutout change) | 0 of 3 |
| `7d27021f20` from the original state (cutout on, nothing else) | 5 of 7 |
| Its restore (cutout off, nothing else) | 11 of 12 |
| `7a0cde4a3f` after `3f9f98cc1b` (cutout on, with font scale and navigation) | 0 of 3 |
| Its restore (cutout off, with font scale) | 0 of 3 |

* **It goes both ways.** Switching the cutout on left 132; switching it off left 126. Either
  way it was the height of the cutout before.
* **It does not end.** A stale 126 held for 45 s in two watches and 15 s in three more, with
  the bars' frames still. The next configuration change put it right: in the table, a font
  scale or navigation change made with the cutout change never lagged. So waiting longer for
  the bars to settle could not help.
* **The keyboard's window disagreed too.** With the bar stale at 126, the IME window's frame
  still started at 132.

This is consistent with SystemUI sizing its bar from the display's cutout when the
configuration changes, while the overlay changes the configuration before the display's new
cutout reaches SystemUI. That reading comes from what the device reported, not from SystemUI's
source. The right height is the window manager's, which a pose with no cutout change also gives.
Neither root has anything to fix: both read the bar as the system reports it. A display's cutout
changes at run time only through the developer option's emulation, which is what the
differential uses.

**The other flakes.** The harness's restore switches the cutout off with nothing else changing
whenever the last pose had a cutout and the original font scale. That left the status bar at 126
in 11 of 12 restores, and the next run's baseline pose starts from there: the 1561 against 1562.
`7a0cde4a3f`'s frame at 132 fits the same lag switching the cutout on. That pose changes the font
scale and navigation just before the cutout: it lagged in none of 3 tries here, and in 2 of the 7
old captures. The compose-free run's 30 poses fit a run that started from a stale restore,
although its log does not record the bar.

## The fix, in the harness

`view-root-diff.py`'s `put_system` reads whether the cutout overlay is on before it changes
anything. When a pose or a restore changes it, after the bars settle `put_system` sets the font
scale away (1.15, or 1.0 when the pose's own is 1.15) and back, letting the bars settle after
each. Each change is a configuration change, made once the display's new cutout is in place, so
SystemUI measures again. It costs two settles, about 4 s, per cutout change. Every check that
poses through `view-root-diff.py` gets it: `capture`, `swap`, `pose` and `restore`, and
`view-root-device.py`, `view-root-timing.py` and `compose-free-device.py`.

## Tests

`test_view_root_system.py`, 8 tests, runs `put_system` against a fake device. On a configuration
change its SystemUI sizes the bar from the cutout it last saw, and the overlay changes the
configuration before the cutout. The tests check:

* the bar ends at the new cutout's height after the cutout is switched off, switched on, and
  switched off after a rotation;
* no nudge happens when the cutout does not change;
* the nudge ends on the pose's font scale, moves away from a pose already at 1.15, and puts an
  unset font scale back unset;
* the bars settle after the overlay and between the two font scale changes.

On the old `put_system`, 7 of the 8 fail. Before committing, 6 deliberate faults in the fix were
each caught. The gate runs the tests through `test` (`:app:testViewRootSystem`).

## Device

The keyboard was this branch's debug build, APK `820bc3b4f2a6`, which has no diagnostic code. With
the fix, the cutout pose `7d27021f20` and its restore gave the window manager's height 4 times out
of 4, where before they had kept the old one in 5 of 7 and 11 of 12.

Then the differential (seed 7, count 12, 18 configurations) was captured ten times in a row,
04:04 to 04:41. Each run started from the one before's restore, as successive captures do. `compare`
of the first run against each of the other nine gave 18 of 18 identical, none different and none
missing, every time: the window's frame, touchable region and insets, the surface, the keys and every
chrome node. Every run restored the settings byte for byte and the system's state. The
configurations that used to flake each gave one value:

| Configuration | Keys' top | Surface top | Window frame top | Content top |
|---|---:|---:|---:|---:|
| `fd44adddbc` | 1772 | 1684 | 132 | 1552 |
| `9b82474e24` (baseline) | 1675 | 1562 | 132 | 1430 |
| `7a0cde4a3f` (cutout) | 1589 | 1466 | 126 | 1340 |

Each is the value a correct status bar gives: 132 px without the emulated cutout and 126 with it.

**Afterwards:**

* The private baseline was restored and verified, and the dictionary files were at the
  baseline's hashes.
* All 372 secure, global and system settings compared equal by hash with the record taken
  before. The two keyboard installs had changed two input method subtype settings. Their earlier
  values were found among candidates by hash and put back, without being printed.
* Our keyboard was the default input method, the emulator was muted, and no crash was logged.
* `log.tag.aw-root`, which only the temporary build read, was left at `INFO`.

## What stays owed

Once, on 2026-11-23, a `compose-free-device.py` run stopped on "System bars did not settle": the
bars' frames had not held still for 2 s within 20. That is a different failure from this one,
where the bars held still at a stale height, and it has not come back. It was owed as E102, and
[bars-settle](bars-settle.md) closes it: 80 settles under load all held within 4.65 s, and
`settle` now says which bar kept moving if it ever gives up.
