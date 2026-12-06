//! The heights in a Jetpref list dialog, in whole pixels as Compose lays them out (E104).
//! Compose rounds each dp padding to pixels on its own with `roundToPx`, so at 2.8125 an 8 dp
//! padding is 23 px, not 22.5. Rust added fractional dps, which left the audio feedback dialog
//! 2.5 px shorter than Compose's there on emulator-5558: a pixel in each of its two rows and
//! half a pixel above the buttons.
use keys::Rect;
use render::{panels::Panel, settings_ui::App, text::Text};

/// The list dialog of `key`'s row on `route`, on a 1080 by 2400 view at `density`.
fn open(route: &str, key: &str, density: f32) -> (App, Panel) {
    let mut a = App {
        config: [1080.0, 2400.0, density, 1.0],
        ..App::default()
    };
    a.navigate(route);
    let mut text = Text::new(Vec::<Vec<u8>>::new());
    a.scene(&mut text);
    let row = a.rows().iter().position(|r| r.key == key).unwrap();
    let id = 1000 + row as i32;
    a.focus = id;
    a.reveal_focus = true;
    a.scene(&mut text);
    assert!(a.activate(id), "{key} at {density}");
    let panel = a.scene(&mut text).panel.unwrap();
    (a, panel)
}

/// The dialog's surface, the smallest box around its scroll area (the scrim is the largest),
/// and its radio rows.
fn parts(a: &App, panel: &Panel) -> (Rect, Vec<Rect>) {
    let scroll = a.controls.iter().find(|c| c.id == 4).unwrap().bounds;
    let around = panel.items.iter().filter(|i| i.element == "settings-box");
    let around = around.map(|i| i.bounds).filter(|b| {
        b.left <= scroll.left
            && b.right >= scroll.right
            && b.top < scroll.top
            && b.bottom > scroll.bottom
    });
    let card = around.min_by(|a, b| (a.width() * a.height()).total_cmp(&(b.width() * b.height())));
    let radios = a.controls.iter().filter(|c| c.role == "radio");
    (card.unwrap(), radios.map(|c| c.bounds).collect())
}

/// The last text item painted with `label` inside `within`, the dialog's surface or a row: the
/// screen's row of the same name is painted under the dialog first.
fn text_box(panel: &Panel, label: &str, within: Rect) -> Rect {
    let item = panel.items.iter().rev().find(|i| {
        let b = i.bounds;
        i.element == "settings-subheader"
            && i.label == label
            && b.top >= within.top
            && b.top < within.bottom
            && b.left >= within.left
    });
    item.unwrap().bounds
}

/// The centre of the radio's 20 dp circle in `row`.
fn radio_centre(panel: &Panel, row: Rect, density: f32) -> (f32, f32) {
    let circle = panel.items.iter().find(|i| {
        let b = i.bounds;
        i.element == "settings-box"
            && (b.width() - 20.0 * density).abs() < 1e-3
            && b.top >= row.top
            && b.bottom <= row.bottom
            && b.left >= row.left
    });
    let b = circle.unwrap().bounds;
    ((b.left + b.right) / 2.0, (b.top + b.bottom) / 2.0)
}

#[test]
fn a_list_dialog_s_paddings_are_whole_pixels() {
    // 2.65625 also rounds the 16 dp and 48 dp of the title switch's row: 43 and 128 px.
    for density in [2.625, 2.65625, 2.8125, 3.0] {
        let px = |dp: f32| (dp * density).round();
        // The hinted number row's ListPreference has a title switch: 16 dp above the switch's 48 dp target and 16 dp
        // below it, rows `padding(vertical = 8.dp)`, then the buttons 16 dp lower and 8 dp
        // above the card's bottom. `Gravity.apply` puts the window on a whole pixel.
        let (a, panel) = open(
            "settings/keyboard",
            "keyboard__hinted_number_row_mode",
            density,
        );
        let (card, radios) = parts(&a, &panel);
        assert_eq!(card.top, card.top.floor(), "{density}");
        let title = px(16.0) + px(48.0) + px(16.0);
        assert_eq!(radios[0].top - card.top, title, "{density}");
        for pair in radios.windows(2) {
            assert_eq!(pair[1].top, pair[0].bottom, "{density}");
        }
        // Each radio is 16 dp in and 8 dp down, its circle in 2 dp of padding, and the text
        // 12 dp after it: 147 px in at 2.8125, where 52 dp is 146.25.
        let half = px(2.0) + px(20.0) / 2.0;
        for r in &radios {
            let (x, y) = radio_centre(&panel, *r, density);
            let want = (r.left + px(16.0) + half, r.top + px(8.0) + half);
            assert!(
                (x - want.0).abs() < 1e-3 && (y - want.1).abs() < 1e-3,
                "{density}"
            );
        }
        // A row with a description has its text 8 dp below its top (the selected one shows it).
        let described = a
            .controls
            .iter()
            .filter(|c| c.role == "radio" && !c.summary.is_empty());
        assert!(described.clone().count() > 0, "{density}");
        for c in described {
            let label = text_box(&panel, &c.label, c.bounds);
            assert_eq!(label.top - c.bounds.top, px(8.0), "{density}");
            let start = px(16.0) + 2.0 * px(2.0) + px(20.0) + px(12.0);
            assert_eq!(label.left - c.bounds.left, start, "{density}");
        }
        let ok = a.controls.iter().find(|c| c.id == 7).unwrap().bounds;
        assert_eq!(
            ok.top - radios.last().unwrap().bottom,
            px(16.0),
            "{density}"
        );
        assert_eq!(
            (ok.height(), card.bottom - ok.bottom),
            (px(48.0), px(8.0)),
            "{density}"
        );
        // With no title switch the title is 24 dp below the card's top. These rows have no
        // description, and with no fonts here the radio, 20 dp in 2 dp padding, sets their
        // height: 114 px at 2.8125, where 40 dp is 112.5.
        let (a, panel) = open(
            "settings/keyboard",
            "keyboard__space_bar_display_mode",
            density,
        );
        let (card, radios) = parts(&a, &panel);
        let scroll = a.controls.iter().find(|c| c.id == 4).unwrap();
        assert_eq!(
            text_box(&panel, &scroll.label, card).top - card.top,
            px(24.0),
            "{density}"
        );
        let row = 2.0 * px(8.0) + 2.0 * px(2.0) + px(20.0);
        assert!(radios.iter().all(|r| r.height() == row), "{density}");
    }
}
