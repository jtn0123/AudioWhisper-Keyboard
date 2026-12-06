//! A long-press choice too tall for its cell grows the popup's rows instead of being cut (decided
//! 2026-12-06): E31's extension, Floris Day with the long-press box at 96sp, drew *e*'s accents cut
//! at their cells' tops and bottoms, since 75% of 96sp, the fit's floor, is still taller than a
//! cell. Each row now grows to the tallest choice's fitted line, the popup grows upward, and it is
//! moved down only as far as it must be to stay in the drawing buffer. See
//! docs/popup-grows.md.
use keys::{Bounds, Rect};
use render::{
    label_fit::{TextRules, fit},
    popup_scene::{ROW, configure, grow, headroom},
    raster::Raster,
    scene::{Key, Popup, Scene},
    style::Style,
    text::Text,
    theme::{Request, Theme},
};

const RED: u32 = 0xffff0000;
const WHITE: u32 = 0xffffffff;
const KEY: [f32; 2] = [108.0, 150.0];
const STRIP: f32 = 20.0;
/// *e*'s choices on a Latin layout, as E31's device test held them.
const CHOICES: [&str; 6] = ["è", "é", "ê", "ë", "ē", "ė"];
const CODES: [i32; 6] = [232, 233, 234, 235, 275, 279];
/// *e* on the top row, and a key on the fifth, low enough for its grown popup to fit above it.
const TOP_E: usize = 2;
const LOW: usize = 42;

fn fonts() -> Vec<Vec<u8>> {
    vec![include_bytes!("../../../../../fastlane/staging/fonts/Roboto-Light.ttf").to_vec()]
}

/// Floris Day at density 2.625, with the long-press box's font at `popup_sp` if given.
fn floris_day(popup_sp: Option<u32>) -> Theme {
    let path = concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/../../../../app/src/main/assets/ime/theme/org.florisboard.themes/stylesheets/floris_day.json"
    );
    let mut json: serde_json::Value =
        serde_json::from_str(&std::fs::read_to_string(path).expect("theme")).expect("json");
    if let Some(sp) = popup_sp {
        json["key-popup-box"]["font-size"] = format!("{sp}sp").into();
    }
    Theme::new(&json.to_string(), vec![], vec![], 2.625, 1.0, 1.0).expect("theme")
}

/// Five rows of ten keys under a strip, each key 108 by 150 px, as a phone at density 2.625 has.
fn keyboard() -> Scene {
    let keys = (0..50)
        .map(|i| {
            let (row, column) = ((i / 10) as f32, (i % 10) as f32);
            let touch = Rect {
                left: column * KEY[0],
                right: (column + 1.0) * KEY[0],
                top: row * KEY[1],
                bottom: (row + 1.0) * KEY[1],
            };
            let visible = Rect {
                left: touch.left + 5.0,
                right: touch.right - 5.0,
                top: touch.top + 13.0,
                bottom: touch.bottom - 13.0,
            };
            Key {
                code: 97 + i,
                bounds: Bounds { touch, visible },
                label: String::new(),
                hint: String::new(),
                icon: String::new(),
                styles: std::array::from_fn(|_| Style::default()),
                hints: std::array::from_fn(|_| Style::default()),
                enabled: true,
            }
        })
        .collect();
    Scene {
        width: (10.0 * KEY[0]) as u16,
        height: (STRIP + 5.0 * KEY[1]) as u16,
        strip: STRIP,
        keyboard_height: 5.0 * KEY[1],
        desired_key: [98.0, 124.0],
        keys,
        background: WHITE,
        ..Scene::default()
    }
}

/// *e*'s key on the letters.
fn request() -> Request {
    Request {
        element: "key".into(),
        mode: "characters".into(),
        shift: "unshifted".into(),
        code: 101,
        key_type: "character".into(),
        selector: 0,
        auto_commit: false,
        popup_source: None,
    }
}

/// `scene` with key `key`'s popup of *e*'s choices open in `theme`'s styles, laid out and grown as
/// a long press lays it out, with the drawing buffer's headroom kept above it.
fn open(theme: &mut Theme, key: usize) -> Scene {
    let mut scene = keyboard();
    scene.headroom = headroom(&scene, false);
    let request = request();
    theme.popup_styles(&mut scene, &request, &CODES);
    scene.popup = Some(Popup {
        key,
        labels: CHOICES.map(String::from).to_vec(),
        selected: 0,
    });
    configure(&mut scene, 0, false).expect("grid");
    grow(&mut scene, &mut Text::new(fonts()));
    scene
}

fn geometry(scene: &Scene) -> &render::popup_scene::Geometry {
    scene.popup_geometry.as_ref().expect("geometry")
}

/// Compose's row: [`ROW`] of the base's height.
fn compose_row(scene: &Scene) -> f32 {
    geometry(scene).base.height() * ROW
}

/// The tallest of the choices' lines, fitted to a cell of Compose's size in either state's style.
fn tallest_fitted(scene: &Scene) -> f32 {
    let cell = [geometry(scene).base.width(), compose_row(scene)];
    let mut text = Text::new(fonts());
    let popup = scene.popup.as_ref().expect("popup");
    (popup.labels.iter().zip(&scene.popup_styles))
        .flat_map(|(label, styles)| styles.iter().map(move |s| (label, s)))
        .map(|(label, style)| fit(&mut text, label, style, cell).height)
        .fold(0.0, f32::max)
}

/// `scene` drawn with only choice `i` in red, every box white: the red pixels' bounds in the
/// scene, which the buffer draws `headroom` rows down, and how many there are.
fn ink(scene: &Scene, i: usize) -> (Rect, usize) {
    let mut scene = scene.clone();
    let plain = |s: &Style, foreground| Style {
        foreground,
        background: WHITE,
        shadow: 0.0,
        ..s.clone()
    };
    scene.popup_style = plain(&scene.popup_style, 0);
    for (j, styles) in scene.popup_styles.iter_mut().enumerate() {
        *styles = styles
            .clone()
            .map(|s| plain(&s, if j == i { RED } else { 0 }));
    }
    let mut raster = Raster::new(scene.width, scene.buffer_height(), fonts());
    raster.draw(&scene, scene.buffer_rect()).expect("raster");
    let (width, room) = (usize::from(scene.width), f32::from(scene.headroom));
    let mut b = Rect {
        left: f32::MAX,
        top: f32::MAX,
        right: f32::MIN,
        bottom: f32::MIN,
    };
    let mut count = 0;
    for (n, p) in raster.pixels().as_chunks::<4>().0.iter().enumerate() {
        if i32::from(p[0]) - i32::from(p[1]) > 8 {
            let (x, y) = ((n % width) as f32, (n / width) as f32 - room);
            [b.left, b.top] = [b.left.min(x), b.top.min(y)];
            [b.right, b.bottom] = [b.right.max(x + 1.0), b.bottom.max(y + 1.0)];
            count += 1;
        }
    }
    (b, count)
}

/// Every choice of `scene`'s popup draws whole in its own cell: its ink clear of the cell's top and
/// bottom, where a cut would end it, and inside its sides.
fn drawn_whole(scene: &Scene, what: &str) {
    for i in 0..CHOICES.len() {
        let cell = scene.popup_choice_bounds(i).expect("cell");
        let (b, count) = ink(scene, i);
        assert!(count > 50, "{what} {i}: only {count} red pixels");
        assert!(
            b.top >= cell.top.ceil() + 1.0 && b.bottom <= cell.bottom.floor() - 1.0,
            "{what} {i}: ink {b:?} cut at its cell {cell:?}"
        );
        assert!(
            b.left >= cell.left.floor() && b.right <= cell.right.ceil(),
            "{what} {i}: ink {b:?} past its cell's sides {cell:?}"
        );
    }
}

#[test]
fn a_choice_too_tall_for_its_cell_grows_its_row_and_draws_whole() {
    let scene = open(&mut floris_day(Some(96)), LOW);
    assert!(
        scene.popup_styles.iter().flatten().all(|s| !s.rules.set())
            && scene.popup_styles[0][0].size > 200.0,
        "Floris Day's choices set no text rules, and 96sp is over 200 px"
    );
    let (row, compose) = (geometry(&scene).row, compose_row(&scene));
    let tallest = tallest_fitted(&scene);
    assert!(
        tallest > compose,
        "at the fit's floors {tallest} is taller than Compose's {compose}"
    );
    assert_eq!(row, tallest, "the row is the tallest choice's fitted line");
    drawn_whole(&scene, "low");
}

#[test]
fn a_grown_popup_grows_upward_from_composes_bottom_row() {
    let scene = open(&mut floris_day(Some(96)), LOW);
    let g = geometry(&scene);
    let (bounds, compose) = (scene.popup_bounds().expect("bounds"), g.layout.bounds);
    assert_eq!(
        bounds.bottom,
        compose.bottom + STRIP,
        "the bottom row stays where Compose put it"
    );
    assert_eq!(
        bounds.bottom - bounds.top,
        2.0 * g.row,
        "two rows, each the grown row"
    );
    assert!(
        bounds.top >= 0.0 && bounds.top < compose.top + STRIP,
        "{bounds:?}"
    );
    let (top, bottom) = (
        scene.popup_choice_bounds(0),
        scene.popup_choice_bounds(CHOICES.len() - 1),
    );
    assert_eq!(top.expect("top").top, bounds.top);
    assert_eq!(bottom.expect("bottom").bottom, bounds.bottom);
}

#[test]
fn a_top_rows_grown_popup_moves_down_to_stay_in_the_buffer() {
    let scene = open(&mut floris_day(Some(96)), TOP_E);
    let g = geometry(&scene);
    let (bounds, compose) = (scene.popup_bounds().expect("bounds"), g.layout.bounds);
    let room = -f32::from(scene.headroom);
    assert!(
        compose.top + STRIP >= room - 1.0,
        "Compose's popup fits the headroom kept for it"
    );
    let grown = 2.0 * (g.row - compose_row(&scene));
    assert!(grown > 100.0, "{grown}");
    // Grown upward it would reach above the buffer; it is moved down by what it would have reached.
    let over = room - (compose.top + STRIP - grown);
    assert!(over > 0.0, "{over}");
    assert!(
        near(bounds.top, room),
        "its top is the buffer's: {bounds:?}"
    );
    assert!(
        near(bounds.bottom, compose.bottom + STRIP + over),
        "{bounds:?}"
    );
    drawn_whole(&scene, "top");
}

fn near(a: f32, b: f32) -> bool {
    (a - b).abs() < 0.01
}

#[test]
fn a_popup_taller_than_the_buffer_is_kept_to_it() {
    let scene = open(&mut floris_day(Some(400)), TOP_E);
    let (g, bounds) = (geometry(&scene), scene.popup_bounds().expect("bounds"));
    let (top, bottom) = (-f32::from(scene.headroom), f32::from(scene.height));
    let tallest = tallest_fitted(&scene);
    assert!(
        2.0 * tallest > bottom - top,
        "two rows of {tallest} overfill the buffer"
    );
    assert!(near(g.row, (bottom - top) / 2.0), "{}", g.row);
    assert!(
        near(bounds.top, top) && near(bounds.bottom, bottom),
        "{bounds:?}"
    );
}

#[test]
fn choices_that_fit_leave_composes_rows() {
    let scene = open(&mut floris_day(None), TOP_E);
    let g = geometry(&scene);
    assert_eq!(g.row, compose_row(&scene));
    let compose = g.layout.bounds;
    assert_eq!(
        scene.popup_bounds(),
        Some(Rect {
            left: compose.left,
            top: compose.top + STRIP,
            right: compose.right,
            bottom: compose.bottom + STRIP,
        })
    );
}

#[test]
fn a_theme_that_sets_text_rules_keeps_composes_clip() {
    let mut scene = open(&mut floris_day(Some(96)), LOW);
    let rules = TextRules {
        max_lines: Some(1),
        ..TextRules::default()
    };
    for styles in &mut scene.popup_styles {
        for s in styles.iter_mut() {
            s.rules = rules;
        }
    }
    configure(&mut scene, 0, false).expect("grid");
    grow(&mut scene, &mut Text::new(fonts()));
    assert_eq!(geometry(&scene).row, compose_row(&scene));
}

#[test]
fn a_focused_choice_too_tall_grows_the_rows_too() {
    let mut scene = open(&mut floris_day(None), LOW);
    let big = floris_day(Some(96)).style(&Request {
        element: "key-popup-box".into(),
        ..request()
    });
    for styles in &mut scene.popup_styles {
        styles[1].size = big.size;
    }
    configure(&mut scene, 0, false).expect("grid");
    grow(&mut scene, &mut Text::new(fonts()));
    assert!(geometry(&scene).row > compose_row(&scene));
}
