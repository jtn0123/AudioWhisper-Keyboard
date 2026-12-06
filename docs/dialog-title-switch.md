# The switch in a dialog title, at other densities (E7)

2026-12-06. Branch `test/e29-cpu-digests`, from main 0f4d75856. On `emulator-5558`
(`aw_keyboard`, Android 16, 1080×2400, density 2.625 unless set otherwise).

## The question

A Jetpref dialog's title can hold a switch: `JetPrefAlertDialog`'s `trailingIconTitle`, a
`Switch(Modifier.padding(start = 16.dp))` at the end of the title row. The Rust dialog placed it
in fractional dps, a 64 by 48 dp box 72 dp in from the dialog's right edge, and its track 68 dp
in. At 2.625 the input feedback dialogs matched strictly in both themes, which the strict diff
allows within its one-pixel edge band ([stage4-followup4, still owed](stage4-followup4.md#still-owed)).
E7 asked for other densities, on both renderers, with the density put back afterwards.

## How

* **Compose.** Main has no Compose settings screens, so the Compose pictures come from a scratch
  build of 2fd9dba4f, the commit that froze Compose, with its application id changed so that it
  installs beside the keyboard. Its prefs were written through `run-as` so that it opens on the
  Compose path. It was uninstalled afterwards.
* **Rust.** This branch's keyboard, installed with `install-dev.sh`.
* **The dialog.** Input feedback's *Enable audio feedback* row opens a dialog with the switch in
  its title. A scratch script opened the screen by its route on each renderer, tapped the row,
  waited for two equal snapshots, and kept the picture and the node tree.
* **Densities.** Set with `wm density` at 320, 420, 450, 480 and 560 (2.0, 2.625, 2.8125, 3.0
  and 3.5), one after another, with `wm density reset` at the end of each run.
* **The comparison.** A box 12 px wider than Compose's switch node on each side, cut at the same
  place from both pictures. A pixel differs when an RGB channel differs by more than 3, as in
  `settings-picture-diff.py`. The edge band is where a neighbour differs by more than 3 in
  either picture. Edges were measured where luminance crosses halfway.

## Before

| Density | Pixels | Differing outside the edge band | Largest error | Rust against Compose |
|---|---:|---:|---:|---|
| 2.0 | 12,288 | 8,312 | 161 | the dialog is narrower, so the switch is elsewhere (E103) |
| 2.625 | 20,286 | 0 | 145 | track left 718.35 against 717.5, thumb left 781.38 against 780.51 |
| 2.8125 | 22,950 | 0 | 174 | track left 730.93 against 730.5, track top 881.47 against 880.5 |
| 3.0 | 25,920 | 0 | 35 | every edge within 0.03 px |
| 3.5 | 34,608 | 0 | 45 | every edge within 0.03 px |

Compose lays the switch out in whole pixels. Its box is 52 dp wide, the track's width, and 48 dp
tall, the touch target. Each is rounded to pixels by `roundToPx`, and the box sits 24 dp in from
the dialog's right edge and 16 dp below its top. The track is centred down the box, its offset
rounded half up. Compose's node has the box's bounds. Where every one of those
lengths is a whole number of pixels, at 3.0 and 3.5, the fractional placement agreed. At 2.625
and 2.8125 it put the track up to 0.85 px to the right. At every density, Rust's node was 64 dp
wide where Compose's is 52 dp: 168 px against 137 px at 2.625.

## The fix

`dialog.rs` gives the switch Compose's box: `px(52)` by `px(48)`, `px(24)` plus `px(52)` in
from the dialog's right edge and `px(16)` below its top, where `px` rounds as `roundToPx` does.
That box is also the node's bounds. `switch_track` in `material.rs` centres the track down the
box, as it already did for the screens' switches.

`the_dialog_title_switch_sits_on_the_whole_pixels_compose_lays_it_out`, in
`settings_ui_overscroll.rs`, opens the audio dialog at 2.0, 2.625, 2.8125, 3.0 and 3.5. At each
density it checks the switch's bounds, its offsets from the dialog's right edge and top, the
track and the thumb. On the old code it fails at 2.0: left 684 and width 128, against 676 and
104.

## After

| Density | Pixels | Differing outside the edge band | Largest error | Rust against Compose |
|---|---:|---:|---:|---|
| 2.625 | 20,286 | 0 | 38 | every edge within 0.06 px |
| 2.8125 | 22,950 | 0 | 182 | track left 730.52 against 730.5; 1.4 px lower with the whole dialog (E104) |
| 3.0 | 25,920 | 0 | 35 | unchanged |
| 3.5 | 34,608 | 0 | 45 | unchanged |

At 2.625, 3.0 and 3.5 the switch's node now has Compose's bounds exactly: 718,888 137×126 at
2.625, 744,831 156×144 at 3.0 and 758,727 182×168 at 3.5. At 2.8125 the node is one pixel taller
than Compose's, 136 against 135, because the dialog's top is not a whole pixel there (E104).
At 2.0 the two switches are 120 px apart. Cut each at its own node, 12 px out on every side,
388 of the 15,360 pixels differ by more than 3, and none by more than 37. The largest errors left are anti-aliasing on
the rims of the shapes, all inside the edge band.

## What it leaves

* **E103.** At 2.0 the smallest width is 540 dp. Compose's dialog window there is 440 dp wide,
  and Rust's is 320 dp. `dumpsys window` gave Compose's window 440 dp at densities 300, 320, 340
  and 360, where the smallest width is 480 dp or more, and 320 dp at 380, 400, 420, 440 and 480,
  where it is less. Rust's window is 320 dp at all of them. `SettingsPlatform.dialogWindowWidth`
  reads a platform dialog theme's `windowMinWidthMinor`; where Compose's 440 dp comes from was
  not found. `cmd overlay lookup` gives `dialog_min_width_minor` as 95% below 480 dp and 80%
  from 480 dp, and `dialog_fixed_width_minor` as 320 dp on both sides.
  Closed by [dialog-window-width](dialog-window-width.md): the width is the platform's
  `config_prefDialogWidth`, and Rust now takes it.
* **E104.** At 2.8125 Rust's dialog is 2.3 to 2.8 px shorter than Compose's, by two columns'
  edges, and is centred on the same middle. Its top is 1.1 to 1.4 px lower, and everything in it
  moves with it. At 2.625, 3.0 and 3.5 the tops and bottoms match. The likely cause is the
  dialog's paddings in fractional dps where Compose rounds each one, but this was not checked.
  Closed by [dialog-height](dialog-height.md): that was the cause, and Rust now rounds each
  padding.
* Font scale 2.0 in a dialog title was E10's, which is closed as accepted.

## The density afterwards

9a4fc948a makes `settings-device-baseline.py` record the density override, or none. On
emulator-5558, with `wm density 320` set, `--verify` failed with "Baseline mismatch: density".
`--restore` put it back, and `--verify` then passed. A reset leaves the
`display_density_forced` setting behind, empty, where a device that never had an override has
none. The settings hash showed it as the only new key after the first round trip, so `--restore`
now deletes it. After a second round trip every setting hashed as at the session's start.

## Afterwards

Home, then `settings-device-baseline.py --restore` and `--verify` ("Baseline verified"). The
settings hash matched the session's start with no key changed. The learned and kept-as-typed
words hash as before, our keyboard is the default, the one accessibility service on is ours,
not TalkBack, the emulator is muted and the crash buffer holds no crash of ours.

adb was used for `ime set` after each `open`, for installing and uninstalling the Compose build
and writing its prefs through `run-as`, for `wm density`, for `dumpsys window` and
`cmd overlay lookup`, for deleting the empty density setting, for the hash scripts'
`settings list`, `settings get` and `run-as`, and for the volume and crash checks.
