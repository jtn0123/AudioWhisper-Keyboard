# The Smartbar's fixed row against a Compose picture (E6)

2026-12-06. Branch `test/e29-cpu-digests`, from main 0f4d75856. On `emulator-5558`
(`aw_keyboard`, Android 16, 1080×2400 at density 2.625).

## The question

The Smartbar screen's Auto-expand/collapse row is fixed: it draws a checked, disabled switch
with no toggle semantics, as Compose does. Its painted geometry had been checked only by the
JVM tests. E6 asked for a pixel comparison of the switch's box with a Compose picture, at the
default density.

## How

* **Compose.** The Compose settings screens are gone from main, so the pictures are the ones
  stage 4 follow-up 4's second capture kept, in `/Volumes/2TB/aw-scratch/followup4/run2-ld`,
  light and dark, on `aw_keyboard_ssd` at the same size and density.
* **Rust.** Today's build (keyboard 1b57c35cb0d1, main's sources), with the screen opened by
  its route and each theme set through agent-device, which also took the pictures.
* **The box.** Today's status bar is taller, so the rows sit 69 px lower than in the kept
  pictures. Each picture is cut at its row's top: Rust's row from its node, and Compose's
  from its label's node less 32 px, where the kept pairs put a three-line row's label; the
  exact match below confirms it. The box is the row's right 220 px, 231 px tall.
* **The comparison.** As `settings-picture-diff.py` does it: a pixel differs when an RGB
  channel differs by more than 3, and the one-pixel edge band is where a neighbour differs by
  more than 3 in either picture. The edges were also measured where luminance crosses halfway,
  along the box's middle row and the thumb's middle column.

## Results

| Theme | Pixels | Differing by more than 3 | Largest error | Track | Thumb |
|---|---:|---:|---:|---|---|
| Light | 50,820 | 0 | 3 | 137 by 84 px, 907 px from the left and 53 px below the row's top, on both | 63 px across on both, edges within 0.06 px |
| Dark | 50,820 | 0 | 3 | the same | the same |

The box matches without the edge band, so there is nothing of ours to fix. The track is where
[whole-pixel switches](stage4-followup4.md) put it at 2.625.

As a control, the enabled, checked switch on the row above it (Flip toggle buttons) has the
same track and thumb, with edges within 0.03 px. 512 pixels on its shapes' rims differ by up to
43 in each theme, all inside the edge band. They are anti-aliasing, which the strict diff
allows, as it did in follow-up 4's final capture. The disabled switch's rims are faint, so its
rims differ by 3 at most.

## Afterwards

Home, then `settings-device-baseline.py --restore` and `--verify` ("Baseline verified"). The
settings hash matched the session's start with no key changed. The learned and kept-as-typed
words hash as before, our keyboard is the default, the one accessibility service on is ours,
not TalkBack, and the crash buffer holds no crash of ours. adb was used for `ime set` after
each `open`, the crash buffer, and the hash scripts' `settings get` and `run-as`.
