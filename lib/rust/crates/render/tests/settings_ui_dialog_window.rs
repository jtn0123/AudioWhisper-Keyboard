//! The width of a Jetpref dialog's window (E103). Compose's `Dialog` with
//! `usePlatformDefaultWidth` asks for a `WRAP_CONTENT` window, which `ViewRootImpl` measures at
//! the platform's `config_prefDialogWidth` where the screen is wider: 320 dp, 440 dp on a large
//! screen and 580 dp from a smallest width of 600 dp. Jetpref's card fills it, 16 dp in on each
//! side, and `Gravity.apply` centres the window in whole pixels.
use render::{settings_ui::App, text::Text};

/// The left edge and width of the audio feedback dialog's surface on a `w` by 2400 view, with the Configuration's smallest
/// width and screen size, and the theme's minimum window width.
fn dialog(w: f32, density: f32, class: [f32; 2], min: f32) -> (f32, f32) {
    let mut a = App {
        config: [w, 2400.0, density, 1.0],
        screen_class: class,
        dialog_min_width: min,
        ..App::default()
    };
    a.navigate("settings/keyboard/input-feedback");
    let mut text = Text::new(Vec::<Vec<u8>>::new());
    a.prefs
        .insert("input_feedback__audio_enabled".into(), "true".into());
    a.scene(&mut text);
    let row = a
        .rows()
        .iter()
        .position(|r| r.key == "input_feedback__audio_activation_mode");
    let id = 1000 + row.unwrap() as i32;
    a.focus = id;
    a.reveal_focus = true;
    a.scene(&mut text);
    assert!(a.activate(id), "the audio feedback row at {density}");
    let panel = a.scene(&mut text).panel.unwrap();
    let switch = a.controls.iter().find(|c| c.id == 8).unwrap().bounds;
    // The dialog's surface: the smallest box around the title switch (the scrim is the largest).
    let around = panel.items.iter().filter(|i| i.element == "settings-box");
    let around = around.map(|i| i.bounds).filter(|b| {
        b.left < switch.left
            && b.right > switch.right
            && b.top < switch.top
            && b.bottom > switch.bottom
    });
    let smallest =
        around.min_by(|a, b| (a.width() * a.height()).total_cmp(&(b.width() * b.height())));
    let surface = smallest.unwrap_or_else(|| panic!("dialog at {density}"));
    (surface.left, surface.width())
}

#[test]
fn the_dialog_window_is_the_platform_s_preferred_dialog_width() {
    // Compose's cards on emulator-5558 at 1080 px, from its node tree: the smallest width is
    // 540 dp at 2.0, a large screen, and under 480 dp at the others, a normal one.
    let compose = [
        (2.0, [540.0, 3.0], 132.0, 816.0),
        (2.625, [411.0, 2.0], 162.0, 756.0),
        (2.8125, [384.0, 2.0], 135.0, 810.0),
        (3.0, [360.0, 2.0], 108.0, 864.0),
        // 320 dp is 1120 px here, wider than the screen, so the window is the screen.
        (3.5, [308.0, 2.0], 56.0, 968.0),
    ];
    for (density, class, left, width) in compose {
        assert_eq!(
            dialog(1080.0, density, class, 0.0),
            (left, width),
            "{density}"
        );
    }
    // Either side of 480 dp, from `dumpsys window`: 440 dp at 360 dpi, where the smallest
    // width is 480 dp exactly, and 320 dp at 380 dpi. At 300 dpi the 825 px window is centred
    // 127 px in, not 127.5.
    let windows = [
        (2.25, [480.0, 3.0], 990.0),
        (2.375, [454.0, 2.0], 760.0),
        (1.875, [576.0, 3.0], 825.0),
    ];
    for (density, class, window) in windows {
        let inset = 16.0 * density;
        let left = ((1080.0 - window) / 2.0_f32).floor() + inset;
        let expected = (left, window - 2.0 * inset);
        assert_eq!(dialog(1080.0, density, class, 0.0), expected, "{density}");
    }
}

#[test]
fn a_smallest_width_of_600_dp_takes_580_dp_and_the_theme_can_widen_it() {
    // values-sw600dp outranks values-large: 1160 px at 2.0 from 600 dp, 880 px below it.
    assert_eq!(dialog(1600.0, 2.0, [600.0, 3.0], 0.0), (252.0, 1096.0));
    assert_eq!(dialog(1600.0, 2.0, [599.0, 3.0], 0.0), (392.0, 816.0));
    // An xlarge screen is large too.
    assert_eq!(dialog(1600.0, 2.0, [599.0, 4.0], 0.0).1, 816.0);
    // A small or normal screen keeps 320 dp, on its long side too.
    assert_eq!(dialog(1080.0, 2.0, [540.0, 1.0], 0.0), (252.0, 576.0));
    assert_eq!(dialog(2400.0, 2.625, [411.0, 2.0], 0.0), (822.0, 756.0));
    // `DecorView` widens the window to the dialog theme's minimum width.
    assert_eq!(dialog(1080.0, 2.0, [540.0, 3.0], 950.0), (97.0, 886.0));
    // A view narrower than the preferred width is the window.
    assert_eq!(dialog(700.0, 2.625, [266.0, 1.0], 0.0), (42.0, 616.0));
}
