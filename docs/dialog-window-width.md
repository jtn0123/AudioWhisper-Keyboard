# The settings dialog's window width (E103)

2026-12-06. Branch `fix/e103-dialog-width`, from main df2cfce40.

## The question

At density 2.0 on `emulator-5558` the smallest width is 540 dp. There Compose's dialog window
was 440 dp wide and Rust's 320 dp, so Rust's dialog was 576 px across where Compose's was 816.
`dumpsys window` gave Compose's window 440 dp at densities 300 to 360, where the smallest width
is 480 dp or more, and 320 dp at 380 to 480, where it is less
([dialog-title-switch, what it leaves](dialog-title-switch.md#what-it-leaves)). E103 asked
where the 440 dp comes from, for Rust to take the same width, landscape included.

## Where the width comes from

* **Jetpref.** `JetPrefAlertDialog` puts its card in a Compose `Dialog` with the default
  `DialogProperties`, so `usePlatformDefaultWidth` is true. The card is
  `padding(all = 16.dp).widthIn(min = 280.dp, max = 560.dp)`, and its content box fills the
  width. Jetpref sets no window width of its own.
* **Compose.** In ui 1.12.1, the version of the Compose build compared against, `DialogWrapper`
  is a `ComponentDialog` on `ContextThemeWrapper(context, R.style.DialogWindowTheme)`. That style
  sets only `windowClipToOutline` (the ui AAR's `res/values/values.xml`). The dialog's own theme
  is the context's `dialogTheme`. `DialogLayout.updateProperties` calls
  `window.setLayout(if (usePlatformDefaultWidth) WRAP_CONTENT else MATCH_PARENT, WRAP_CONTENT)`.
* **The platform.** `ViewRootImpl.measureHierarchy`, for a window whose width is
  `WRAP_CONTENT`, reads `com.android.internal.R.dimen.config_prefDialogWidth`, truncates it to
  whole pixels with `(int) getDimension`, and measures the window at most that wide where the
  screen is wider. It widens only if the content reports `MEASURED_STATE_TOO_SMALL`, which
  Compose does not. Jetpref's card fills that width, less 16 dp on each side.
* **The dimen.** In AOSP `frameworks/base/core/res/res`, `config_prefDialogWidth` is 320 dp in
  `values/config.xml:187`, 440 dp in `values-large/config.xml:24` and 580 dp in
  `values-sw600dp/config.xml:30`. `values-xlarge`, `values-sw720dp` and `values-w480dp` have
  none. A smallest-width qualifier outranks a screen size one, so 580 dp wins from 600 dp.
* **Large.** A large screen is the Configuration's `screenLayout` size: 480 dp or more on the
  short side and 640 dp on the long. At 360 dpi the smallest width is exactly 480 dp, and the
  window was 440 dp.
* **The theme's minimum.** `DecorView.onMeasure` then widens a window to its theme's
  `windowMinWidthMinor` or `windowMinWidthMajor`, a fraction taken of `screenWidthDp` in pixels
  and truncated. `Theme.Material`'s `dialogTheme` is `ThemeOverlay.Material.Dialog`
  (`themes_material.xml:187`), and neither it nor `ThemeOverlay.Material.BaseDialog` sets one;
  only `ThemeOverlay.Material.Dialog.Alert` and the `MinWidth` and alert `Theme.Material.Dialog`
  themes do. The app's theme is a `Theme.Material.NoActionBar`, so
  `SettingsPlatform.dialogWindowWidth` found no minimum, and Rust fell back to 320 dp at every
  density. The 95% and 80% that `cmd overlay lookup` gave are the dimens those themes use; no
  Jetpref dialog's window takes them.

## The fix

* `dialog_window` in `dialog_metrics.rs` takes 580 dp where the smallest width is 600 dp or
  more, else 440 dp on a large or xlarge screen, else 320 dp. It truncates that to pixels, takes
  it where the view is wider and the view's width where it is not, and then widens it to the
  theme's minimum. `dialog.rs` takes the card from it as before, 16 dp in on each side between
  280 and 560 dp.
* `Gravity.apply` centres a window in whole pixels, so the card's left edge is now the window's
  whole-pixel left plus its inset: 157 px at 300 dpi, not 157.5. The time dialog, which wraps
  its own width, is placed as before.
* Kotlin sends the Configuration's `smallestScreenWidthDp` and `screenLayout` size, as the last
  two config fields. Until it has, Rust sizes dialogs as on a normal screen, as before.
  `SettingsPlatform.dialogMinWidth`, renamed from `dialogWindowWidth`, now measures the theme's
  minimum as `DecorView` does.

Nothing reads `config_prefDialogWidth` itself. It is an internal resource, reached only through
`getIdentifier`, which lint discourages. The rule is restated from its three values instead.

## Tests

`settings_ui_dialog_window.rs` opens the audio feedback dialog.

* `the_dialog_window_is_the_platform_s_preferred_dialog_width` checks the card against
  Compose's node tree on emulator-5558 at 2.0, 2.625, 2.8125, 3.0 and 3.5. At 2.0 it is 132 px
  in and 816 wide; at 3.5, where 320 dp is wider than the screen, 56 px in and 968 wide. It also
  checks either side of 480 dp against `dumpsys window`'s widths: 990 px at 2.25, 760 px at
  2.375 and 825 px at 1.875.
* `a_smallest_width_of_600_dp_takes_580_dp_and_the_theme_can_widen_it` checks 600 dp against
  599 dp, xlarge, a small screen, landscape at 2.625 (756 px, 822 px in on a 2400 px view), the
  theme's minimum and a view narrower than the preferred width.

`the_dialog_title_switch_sits_on_the_whole_pixels_compose_lays_it_out` now gives each density
emulator-5558's screen class, and at 2.0 expects the switch at Compose's 796 px, not 676.

A normal screen at 2.0 still gives the old 576 px, which is the width E103 found.

## On the device

2026-12-06, on emulator-5558, a 1080 by 2400 screen. Rust ran from f3c9c4726, installed with
`scripts/install-dev.sh`. It was compared against a disposable Compose build of 2fd9dba4f under
its own application id, seeded with the baseline's prefs through `run-as`. `wm density` set each
density, and `settings put system` turned the screen for landscape, with `accelerometer_rotation`
and `user_rotation` saved first and put back after. Each picture was cut at Compose's card, 12 px
out on every side, and compared pixel by pixel. As in
[dialog-title-switch](dialog-title-switch.md), the edge band is the anti-aliased rim of each
shape.

| dpi | Screen | Window | Card left, width | Pixels that differ by more than 3 outside the edge band |
|---|---|---|---|---|
| 320 | portrait, 540 dp, large | 440 dp | 132, 816 in both | 0 of 456,960, none by more than 1; 123,529 before the fix |
| 320 | landscape, 540 dp, large | 440 dp | 858, 816 in both | 0 of 456,960, and none outside the band differs at all |
| 420 | landscape, 411 dp, normal | 320 dp | 888, 756 in both | 0 of 624,780, none by more than 1 |

* At 320 dpi in portrait, the cards' top and bottom edges agree within 0.01 px. Before the fix,
  Rust's card ran from 251.5 to 827.5 against Compose's 131.5 to 947.5. In landscape at 320 dpi
  they also agree within 0.01 px.
* At 420 dpi in landscape, the top and bottom edges read 0.33 px further in on Rust's card at
  each end. They are read on a column 28 px inside the card, which crosses its 73.5 px
  rounded corners. The title switch's node starts on row 199 and the scroll node on row 367 in
  both, so the cards start on the same row. The 0.33 px is in the corners' anti-aliased rim,
  inside the edge band, and not a difference in height.
* The title switch's node is the same box in both at all three: 104 by 96 px at 320 dpi and 137
  by 126 at 420.
* The scroll node is the one node that differs. It differed before the fix too, at 420 dpi in
  portrait, where the widths already matched. Compose's is Jetpref's content box, 8 dp in from
  the card on each side, and Rust's spans the card. This is not a difference in the window's
  width.
* A rebuilt Compose picture at 320 dpi matched the one taken for E7 pixel for pixel, so the
  reference had not moved.
* In portrait at 360 dpi, where the smallest width is exactly 480 dp, Rust's card is 81 px in
  and 918 px wide, from a 990 px window. That matches `dumpsys window`'s width for Compose there.
  At 420 dpi it is 162 px in and 756 px wide, as before.

The session finished with the baseline restored and verified and the settings hashes equal to
the start's. Resetting the density had left an empty `display_density_forced`, and it was
deleted. The learned and kept dictionaries matched their start hashes, with no folders set
aside. The default IME was ours, one accessibility service was enabled (ours, not TalkBack), the
emulator stayed muted, and the crash buffer had no entry from the app.

adb was used for what agent-device cannot do:

* `ime set`;
* `wm density` and its reset;
* `settings put` and `get system` for the rotation;
* `dumpsys window displays` for the rotation;
* `settings delete secure display_density_forced`;
* the reference app's install, `run-as` seed and uninstall, and `pm list packages`;
* the settings, prefs and dictionary hashes' `settings` and `run-as` reads;
* the stream volumes;
* the crash buffer.
