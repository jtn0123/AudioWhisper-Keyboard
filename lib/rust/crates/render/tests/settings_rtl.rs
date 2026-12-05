//! Settings text that runs right to left, laid out as Compose's `Text` lays it out with its default
//! `TextDirection.Content`: each paragraph takes the direction of its first strong character, as
//! Android's `FIRSTSTRONG_LTR` decides it, and a right-to-left paragraph's lines end at the right
//! edge of the text box. A left-to-right paragraph is laid out exactly as before.
//!
//! The paragraphs are made up, from the letters the Hebrew subset holds
//! (`fixtures/NOTO-TEXT-SUBSETS.md`); the faces are the device's, as in `script_fallback.rs`.
use render::android_text::Layout;
use render::text::{Fallback, FontBlob, Fonts, Text};

const ROBOTO: &[u8] = include_bytes!("../../../../../fastlane/staging/fonts/Roboto-Light.ttf");
const HEBREW: &[u8] = include_bytes!("fixtures/noto-sans-hebrew-subset.ttf");
const SIZE: f32 = 40.0;
/// Wide enough for two or three of the made-up words.
const WIDTH: f32 = 400.0;

/// Made-up Hebrew words.
const WORDS: &str = "בירעל שתלבי עריבת לאשרית תביעלר ריבשל אלבית שרעלי";
/// A made-up Latin paragraph, and one with a Hebrew word in it.
const LATIN: &str = "Plorn vesk tadrim oluvex quaben strisk morrow fenlit";
const LATIN_MIXED: &str = "Plorn vesk שתלבי tadrim oluvex quaben";
/// A made-up Hebrew paragraph with a Latin word in it.
const HEBREW_MIXED: &str = "שתלבי Plorn vesk עריבת לאשרית תביעלר ריבשל";
/// Mixed paragraphs with brackets, which take the paragraph's direction and are mirrored in a
/// right-to-left one, so a paragraph resolved against the wrong base draws other glyphs.
const HEBREW_BRACKETS: &str = "שתלבי עריבת (Plorn vesk) לאשרית תביעלר ריבשל";
const LATIN_BRACKETS: &str = "Plorn vesk (שתלבי) tadrim oluvex quaben";

fn device() -> Text {
    Text::shared(Fonts {
        base: vec![FontBlob::from(ROBOTO.to_vec())],
        fallbacks: vec![Fallback {
            font: FontBlob::from(HEBREW.to_vec()),
            index: 0,
            script: *b"Hebr",
        }],
    })
}

fn layout(text: &mut Text, label: &str, width: Option<f32>) -> std::sync::Arc<Layout> {
    text.android(label, SIZE, 400, [0.0; 2], width)
}

/// Each line's caret x at a byte offset of that line.
fn caret(layout: &Layout, line: usize, at: usize) -> f32 {
    let carets = &layout.lines[line].carets;
    carets.iter().find(|c| c.0 == at).map(|c| c.1).unwrap()
}

/// The leftmost and rightmost carets of a line, which bound its glyphs.
fn span(layout: &Layout, line: usize) -> [f32; 2] {
    let xs = layout.lines[line].carets.iter().map(|c| c.1);
    [
        xs.clone().fold(f32::MAX, f32::min),
        xs.fold(f32::MIN, f32::max),
    ]
}

/// Every number a layout holds, as bits, hashed (FNV-1a): two layouts with the same digest drew
/// the same glyphs at the same places, with the same lines and carets.
fn digest(layout: &Layout) -> u64 {
    let mut words = vec![
        layout.lines.len() as u32,
        layout.width.to_bits(),
        layout.height.to_bits(),
    ];
    for line in &layout.lines {
        words.extend([line.range.start as u32, line.range.end as u32]);
        words.extend([line.top, line.baseline, line.height, line.width].map(f32::to_bits));
        for run in &line.runs {
            words.push(run.size.to_bits());
            for &(id, x, y) in &run.glyphs {
                words.extend([id, x.to_bits(), y.to_bits()]);
            }
        }
        for &(at, x) in &line.carets {
            words.extend([at as u32, x.to_bits()]);
        }
    }
    words
        .iter()
        .flat_map(|w| w.to_le_bytes())
        .fold(0xcbf2_9ce4_8422_2325, |h, b| {
            (h ^ u64::from(b)).wrapping_mul(0x0100_0000_01b3)
        })
}

#[test]
fn a_wrapped_right_to_left_paragraph_ends_every_line_at_the_right_edge() {
    let mut text = device();
    let wrapped = layout(&mut text, WORDS, Some(WIDTH));
    assert!(wrapped.lines.len() >= 3, "{} lines", wrapped.lines.len());
    for (n, line) in wrapped.lines.iter().enumerate() {
        // The line's first character is its rightmost, and it touches the box's right edge.
        assert!(
            (caret(&wrapped, n, line.range.start) - WIDTH).abs() < 1e-3,
            "line {n}"
        );
        assert!(span(&wrapped, n)[1] <= WIDTH + 1e-3, "line {n}");
    }
    // A line shorter than the box starts away from its left edge, so it is not left-aligned.
    let last = wrapped.lines.len() - 1;
    assert!(span(&wrapped, last)[0] > 1.0, "{:?}", span(&wrapped, last));
}

#[test]
fn an_unwrapped_right_to_left_line_keeps_its_place_at_the_text_start() {
    // Compose sizes an unwrapped Text to its own width, so a one-line name is not pushed across a
    // row: its box ends at its width, rounded up to whole pixels.
    let mut text = device();
    let line = layout(&mut text, "שתלבי", Some(WIDTH));
    assert_eq!(line.lines.len(), 1);
    let [left, right] = span(&line, 0);
    assert!((0.0..1.0).contains(&left), "{left}");
    assert_eq!(right, right.ceil(), "the box is whole pixels");
    assert!(right < WIDTH / 2.0);
}

#[test]
fn a_mixed_line_follows_its_paragraphs_direction() {
    let mut text = device();
    // Hebrew first: the paragraph runs right to left, so it ends at the right edge with the Latin
    // word inside it reading left to right.
    let rtl = layout(&mut text, HEBREW_MIXED, Some(WIDTH));
    assert!(rtl.lines.len() >= 2);
    assert!((caret(&rtl, 0, 0) - WIDTH).abs() < 1e-3);
    let latin = |at: usize| caret(&rtl, 0, "שתלבי ".len() + at);
    assert!(
        latin(0) < latin(1) && latin(1) < latin(2),
        "Latin reads left to right"
    );
    assert!(
        latin(0) < caret(&rtl, 0, 0),
        "and sits left of the first Hebrew word"
    );
    // Latin first: the paragraph runs left to right, starting at the left edge.
    let ltr = layout(&mut text, LATIN_MIXED, Some(WIDTH));
    assert_eq!(caret(&ltr, 0, 0), 0.0);
    assert!(ltr.lines.iter().all(|l| l.width <= WIDTH + 1e-3));
}

#[test]
fn each_paragraph_takes_its_own_direction() {
    let mut text = device();
    // Mixed paragraphs: the space between a Hebrew and a Latin word, and a bracket, take the
    // paragraph's direction, so a paragraph resolved against the other paragraph's base would place
    // the space elsewhere and draw the brackets unmirrored, or mirrored where they should not be.
    for (first, second) in [
        (LATIN, HEBREW_MIXED),
        (HEBREW_MIXED, LATIN_MIXED),
        (LATIN, HEBREW_BRACKETS),
        (HEBREW_BRACKETS, LATIN_BRACKETS),
    ] {
        let both = format!("{first}\n{second}");
        let laid = layout(&mut text, &both, Some(WIDTH));
        let alone = [first, second].map(|p| layout(&mut text, p, Some(WIDTH)));
        // Every line is the line its paragraph has laid out alone: same glyphs, same places,
        // whichever direction the text's first paragraph runs.
        let lines: Vec<_> = alone[0].lines.iter().chain(&alone[1].lines).collect();
        assert_eq!(laid.lines.len(), lines.len());
        for (n, (got, want)) in laid.lines.iter().zip(lines).enumerate() {
            let glyphs = |l: &render::android_text::Line| -> Vec<(u32, u32)> {
                l.runs
                    .iter()
                    .flat_map(|r| r.glyphs.iter().map(|g| (g.0, g.1.to_bits())))
                    .collect()
            };
            assert_eq!(glyphs(got), glyphs(want), "line {n} of {both:?}");
        }
    }
}

#[test]
fn a_left_to_right_paragraph_is_laid_out_as_before() {
    // Digests of the layouts this branch's base drew, before paragraphs took their own direction.
    let mut text = device();
    let cases = [
        (LATIN, Some(WIDTH), 15_883_485_068_863_343_781),
        (LATIN, None, 1_123_771_943_801_505_907),
        (LATIN_MIXED, Some(WIDTH), 4_506_597_479_207_069_148),
        (
            &*format!("{LATIN}\n{LATIN_MIXED}"),
            Some(WIDTH),
            12_190_934_406_848_102_323,
        ),
    ];
    let got: Vec<u64> = cases
        .iter()
        .map(|c| digest(&layout(&mut text, c.0, c.1)))
        .collect();
    let want: Vec<u64> = cases.iter().map(|c| c.2).collect();
    assert_eq!(got, want);
}
