//! E46: where the base faces lack a glyph, the Rust renderer draws what Compose draws. A subtype's
//! native name in Arabic or Hebrew comes from the faces Android falls back to for its script, which
//! the app's `RendererFonts` asks the platform for. An IPA hint like `◌̃` comes from two faces, as
//! Minikin splits it, because no one face has both its dotted circle and its mark.
//!
//! The faces are the device's: the repository's Roboto Light as the sans-serif face, and Noto
//! subsets cut from the emulator's system fonts (`fixtures/NOTO-TEXT-SUBSETS.md`). Both paths text
//! takes are checked: [`Text::layout`], which key labels use, and [`Text::android`], which settings
//! text uses.
use render::text::{Fallback, FontBlob, Fonts, Text};

const ROBOTO: &[u8] = include_bytes!("../../../../../fastlane/staging/fonts/Roboto-Light.ttf");
const SYMBOLS: &[u8] = include_bytes!("fixtures/noto-sans-symbols-subset.ttf");
const ARABIC: &[u8] = include_bytes!("fixtures/noto-naskh-arabic-ui-subset.ttf");
const HEBREW: &[u8] = include_bytes!("fixtures/noto-sans-hebrew-subset.ttf");

/// The native names of an Arabic and a Hebrew subtype.
const NAMES: [&str; 2] = ["العربية", "עברית (ישראל)"];
/// An IPA hint: Roboto has the tilde and not the dotted circle; Noto Sans Symbols the reverse.
const HINT: &str = "\u{25CC}\u{0303}";
const SIZE: f32 = 40.0;

fn base() -> Vec<FontBlob> {
    [ROBOTO, SYMBOLS].map(|f| FontBlob::from(f.to_vec())).into()
}

/// The base faces and each script's fallback, as `RendererFonts` hands them over on the device.
fn device() -> Text {
    let fallback = |font: &[u8], script: &[u8; 4]| Fallback {
        font: FontBlob::from(font.to_vec()),
        index: 0,
        script: *script,
    };
    Text::shared(Fonts {
        base: base(),
        fallbacks: vec![fallback(ARABIC, b"Arab"), fallback(HEBREW, b"Hebr")],
    })
}

/// How many glyphs `text` draws as the missing glyph, on each path: key labels, settings text.
fn missing(text: &mut Text, label: &str) -> [usize; 2] {
    let layout = text.layout(label, SIZE);
    let runs = layout.lines().flat_map(|l| l.runs().collect::<Vec<_>>());
    let clusters = runs.flat_map(|r| r.clusters().collect::<Vec<_>>());
    let label_missing = clusters.flat_map(|c| c.glyphs().collect::<Vec<_>>());
    let android = text.android(label, SIZE, 400, [0.0; 2], None);
    let settings = android
        .lines
        .iter()
        .flat_map(|l| &l.runs)
        .flat_map(|r| &r.glyphs);
    [
        label_missing.filter(|g| g.id == 0).count(),
        settings.filter(|g| g.0 == 0).count(),
    ]
}

#[test]
fn an_ipa_hint_draws_its_dotted_circle_and_its_mark() {
    // Base faces alone, as main has always passed them.
    let mut text = Text::shared(base());
    assert_eq!(missing(&mut text, HINT), [0, 0]);
    assert_eq!(missing(&mut device(), HINT), [0, 0]);
    // The mark's face is the sans-serif one, so it sits where Roboto puts it over the circle.
    let layout = text.layout(HINT, SIZE);
    let runs: Vec<_> = layout
        .lines()
        .flat_map(|l| l.runs().collect::<Vec<_>>())
        .collect();
    assert_eq!(
        runs.len(),
        2,
        "the circle and the mark are drawn from two faces"
    );
}

#[test]
fn subtype_names_draw_in_their_scripts_faces() {
    for name in NAMES {
        assert_eq!(
            missing(&mut device(), name),
            [0, 0],
            "{} chars",
            name.chars().count()
        );
    }
    // Without the platform's fallbacks, which is what the app passed before, both box.
    let mut text = Text::shared(base());
    for name in NAMES {
        assert!(missing(&mut text, name).iter().all(|&n| n > 0));
    }
}

#[test]
fn right_to_left_names_run_right_to_left() {
    let mut text = device();
    for name in NAMES {
        // Key labels: clusters left to right go from the name's end to its start.
        let layout = text.layout(name, SIZE);
        assert!(layout.is_rtl());
        let starts: Vec<usize> = layout
            .lines()
            .flat_map(|l| l.runs().collect::<Vec<_>>())
            .flat_map(|r| {
                r.visual_clusters()
                    .map(|c| c.text_range().start)
                    .collect::<Vec<_>>()
            })
            .collect();
        assert!(starts.windows(2).all(|w| w[0] > w[1]), "{starts:?}");
        // Settings text: each later character's caret is further left.
        let android = text.android(name, SIZE, 400, [0.0; 2], None);
        let mut carets = android.lines[0].carets.clone();
        carets.sort_by_key(|c| c.0);
        assert!(carets.windows(2).all(|w| w[0].1 >= w[1].1), "{carets:?}");
        assert!(carets[0].1 > carets[carets.len() - 1].1);
    }
}

/// A Latin word beside a Hebrew one, in a paragraph that runs each way: each word reads its own
/// way and the Latin one is on the left, on both paths.
#[test]
fn mixed_lines_read_each_word_its_own_way() {
    let mut text = device();
    for label in ["Hebrew עברית", "עברית Hebrew"] {
        let latin = |at: &usize| label[*at..].starts_with(|c: char| c.is_ascii_alphabetic());
        let hebrew =
            |at: &usize| label[*at..].starts_with(|c| ('\u{5D0}'..='\u{5EA}').contains(&c));
        // Key labels: the clusters' starts, left to right.
        let layout = text.layout(label, SIZE);
        let starts: Vec<usize> = layout
            .lines()
            .flat_map(|l| l.runs().collect::<Vec<_>>())
            .flat_map(|r| {
                r.visual_clusters()
                    .map(|c| c.text_range().start)
                    .collect::<Vec<_>>()
            })
            .collect();
        let latin_starts: Vec<_> = starts.iter().copied().filter(latin).collect();
        let hebrew_starts: Vec<_> = starts.iter().copied().filter(hebrew).collect();
        assert!(latin_starts.windows(2).all(|w| w[0] < w[1]), "{starts:?}");
        assert!(hebrew_starts.windows(2).all(|w| w[0] > w[1]), "{starts:?}");
        let last_latin = starts.iter().rposition(&latin).unwrap();
        let first_hebrew = starts.iter().position(&hebrew).unwrap();
        assert!(last_latin < first_hebrew, "{starts:?}");
        // Settings text: carets by offset; a Latin letter's is its left edge, a Hebrew one's its right.
        let android = text.android(label, SIZE, 400, [0.0; 2], None);
        let mut carets = android.lines[0].carets.clone();
        carets.sort_by_key(|c| c.0);
        let xs = |keep: &dyn Fn(&usize) -> bool| -> Vec<f32> {
            carets.iter().filter(|c| keep(&c.0)).map(|c| c.1).collect()
        };
        let (latin_x, hebrew_x) = (xs(&latin), xs(&hebrew));
        assert!(latin_x.windows(2).all(|w| w[0] < w[1]), "{carets:?}");
        assert!(hebrew_x.windows(2).all(|w| w[0] > w[1]), "{carets:?}");
        let right_of_latin = latin_x.iter().copied().fold(f32::MIN, f32::max);
        assert!(hebrew_x.iter().all(|&x| x > right_of_latin), "{carets:?}");
    }
}
