//! A grid tile's name, as the quick-action overflow and the action-order editor draw it
//! (`render::tile_label`): centred, broken only between words onto two lines, and shrunk
//! rather than broken inside a word or cut, down to a floor past which it draws as it always did.
use render::{
    arrangement::Arrangement,
    panels::{Entry, Panel},
    raster::Raster,
    scene::Scene,
    style::Style,
    text::Text,
    tile_label::{FLOOR, MAX_LINES, TileLabel, centred, cut, fit, fits},
};

const ROBOTO: &[u8] = include_bytes!("../../../../../fastlane/staging/fonts/Roboto-Light.ttf");
const SIZE: f32 = 40.0;
const RED: u32 = 0xffff0000;

fn text() -> Text {
    Text::new([ROBOTO.to_vec()])
}

fn style() -> Style {
    Style {
        size: SIZE,
        ..Style::default()
    }
}

/// How wide `word` lays out at [`SIZE`], rounded up.
fn wide(text: &mut Text, word: &str) -> f32 {
    let s = style();
    text.measure(word, SIZE, s.font, s.weight)
}

fn line_count(f: &TileLabel) -> usize {
    f.layout.lines().count()
}

/// Where each line but the last ends, in bytes of the drawn text.
fn breaks(f: &TileLabel) -> Vec<usize> {
    let ends: Vec<usize> = f.layout.lines().map(|l| l.text_range().end).collect();
    ends[..ends.len() - 1].to_vec()
}

/// Whether every line sits in the middle of `width`, to half a pixel.
fn centred_in(f: &TileLabel, width: f32) -> bool {
    f.layout.lines().all(|l| {
        let m = l.metrics();
        let ink = m.advance - m.hanging_advance;
        (m.offset - (width - ink) / 2.0).abs() <= 0.5
    })
}

#[test]
fn a_name_that_fits_keeps_its_size_and_centres_each_line() {
    let mut text = text();
    let label = "Switch language";
    let width = wide(&mut text, "language") + 1.0;
    let f = fit(&mut text, label, &style(), width);
    assert_eq!(f.size, SIZE);
    assert!(f.text == label, "the name was changed");
    assert_eq!(line_count(&f), 2);
    assert_eq!(breaks(&f), vec!["Switch ".len()]);
    assert!(fits(&f.layout, width));
    assert!(centred_in(&f, width), "a line is off centre");
}

#[test]
fn a_word_a_hair_too_wide_shrinks_the_name_instead_of_cutting_it() {
    let mut text = text();
    for (label, word) in [
        ("Switch language", "language"),
        ("Hide keyboard", "keyboard"),
    ] {
        let width = wide(&mut text, word) - 2.0;
        // As it was drawn: the word broke inside itself, a third line was cut to an ellipsis.
        let mut whole = centred(&mut text, label, &style(), SIZE, width);
        assert!(!fits(&whole, width));
        let f = fit(&mut text, label, &style(), width);
        assert!(f.size < SIZE && f.size >= SIZE * FLOOR, "size {}", f.size);
        assert!(f.text == label, "the name was cut");
        assert_eq!(line_count(&f), 2);
        assert_eq!(breaks(&f), vec![label.find(' ').unwrap() + 1]);
        assert!(fits(&f.layout, width));
        assert!(centred_in(&f, width), "a line is off centre");
        // The largest size that fits, to within one percent.
        whole = centred(&mut text, label, &style(), f.size + SIZE / 100.0, width);
        assert!(!fits(&whole, width), "{} was not the largest size", f.size);
    }
}

#[test]
fn a_single_word_too_wide_shrinks_onto_one_line_instead_of_breaking_inside_itself() {
    let mut text = text();
    for word in ["Incognito", "Clipboard"] {
        let width = wide(&mut text, word) - 3.0;
        let f = fit(&mut text, word, &style(), width);
        assert!(f.size < SIZE && f.size >= SIZE * FLOOR, "size {}", f.size);
        assert!(f.text == word, "the name was cut");
        assert_eq!(line_count(&f), 1);
        assert!(fits(&f.layout, width));
    }
}

#[test]
fn a_name_needing_three_lines_shrinks_onto_two() {
    let mut text = text();
    let label = "Undo Undo Undo";
    let width = wide(&mut text, "Undo Undo") - 2.0;
    assert_eq!(
        centred(&mut text, label, &style(), SIZE, width)
            .lines()
            .count(),
        3
    );
    let f = fit(&mut text, label, &style(), width);
    assert!(f.size < SIZE && f.size >= SIZE * FLOOR, "size {}", f.size);
    assert!(f.text == label, "the name was cut");
    assert_eq!(line_count(&f), MAX_LINES);
    assert!(fits(&f.layout, width));
}

#[test]
fn a_name_too_wide_even_at_the_floor_draws_as_it_always_did() {
    let mut text = text();
    let label = "Autocorrect";
    let width = (wide(&mut text, label) * 0.3).floor();
    let f = fit(&mut text, label, &style(), width);
    assert_eq!(f.size, SIZE);
    assert!(f.text == cut(&mut text, label, &style(), SIZE, width).text);
    assert!(f.text.ends_with('…'), "the name was not ellipsised");
    assert!(f.text.chars().count() < label.chars().count() + 1);
    assert!(line_count(&f) <= MAX_LINES);
    assert!(centred_in(&f, width), "a line is off centre");
}

/// The overflow's tiles on white, each name in red: the panel's own layout and raster.
fn overflow(labels: &[&str]) -> (Scene, Raster) {
    // Action 0 is the sticky one and action 1 stays in the bar, as one always does; the
    // names are actions 2 on, in the overflow.
    let n = labels.len() as i32;
    let arrangement = Arrangement {
        sticky: 0,
        dynamic: (1..=n + 1).collect(),
        hidden: vec![],
    };
    let mut panel = Panel {
        kind: 2,
        density: 2.0,
        row: 96.0,
        visible_actions: 1,
        entries: ["Undo", "Redo"]
            .into_iter()
            .chain(labels.iter().copied())
            .enumerate()
            .map(|(id, label)| Entry {
                id: id as i32,
                code: 0,
                enabled: true,
                insert_text: false,
                label: label.into(),
                glyph: String::new(),
                icon: String::new(),
            })
            .collect(),
        arrangement,
        ..Panel::default()
    };
    panel.layout(720.0, 900.0, 96.0);
    for item in &mut panel.items {
        item.text = Style {
            size: 28.0,
            foreground: RED,
            ..Style::default()
        };
        for style in &mut item.styles {
            style.foreground = 0xffffffff;
            style.background = 0;
        }
    }
    let scene = Scene {
        width: 720,
        height: 1000,
        strip: 96.0,
        background: 0xffffffff,
        panel: Some(panel),
        ..Scene::default()
    };
    let mut raster = Raster::new(scene.width, scene.buffer_height(), vec![ROBOTO.to_vec()]);
    raster
        .draw(&scene, scene.buffer_rect())
        .expect("the overflow draws");
    (scene, raster)
}

/// The left and right of the red pixels inside `r`, if any are red.
fn red_columns(scene: &Scene, raster: &Raster, r: keys::Rect) -> Option<(f32, f32)> {
    let (width, room) = (usize::from(scene.width), f32::from(scene.headroom));
    let (pixels, _) = raster.pixels().as_chunks::<4>();
    pixels
        .iter()
        .enumerate()
        .filter(|(_, p)| i32::from(p[0]) - i32::from(p[2]) > 100)
        .map(|(i, _)| ((i % width) as f32, (i / width) as f32 - room))
        .filter(|&(x, y)| x >= r.left && x < r.right && y >= r.top && y < r.bottom)
        .fold(None, |b, (x, _)| match b {
            None => Some((x, x + 1.0)),
            Some((l, h)) => Some((l.min(x), h.max(x + 1.0))),
        })
}

#[test]
fn each_tiles_name_draws_centred_in_its_tile() {
    let labels = [
        "Cut",
        "Paste",
        "Select all",
        "Switch language",
        "Hide keyboard",
    ];
    let (scene, raster) = overflow(&labels);
    let panel = scene.panel.as_ref().unwrap();
    let tiles: Vec<_> = panel
        .items
        .iter()
        .filter(|i| i.element.ends_with("-tile") && !i.label.is_empty())
        .collect();
    assert_eq!(tiles.len(), labels.len());
    for (n, tile) in tiles.iter().enumerate() {
        let (left, right) = red_columns(&scene, &raster, tile.bounds)
            .unwrap_or_else(|| panic!("tile {n} drew no name"));
        let (before, after) = (left - tile.bounds.left, tile.bounds.right - right);
        assert!(
            (before - after).abs() <= 2.0,
            "tile {n}: {before} px before its name, {after} after"
        );
    }
}
