//! The platform's font fallback, for the characters the base fonts do not draw: each script's faces
//! as Android's own fallback picks them (the app's `RendererFonts` asks the platform), and,
//! for a cluster no single face covers, the split Minikin makes there.
//!
//! Minikin picks a font for each character, so a combining mark that the base's font lacks comes
//! from another font. Parley picks one font for a whole cluster: where none covers every character
//! of it, one character draws as the missing-glyph box. IPA's `◌̈` is one: Roboto has the mark and
//! not the dotted circle, and Noto Sans Symbols the reverse.
use crate::text::FontBlob;
use parley::fontique::{FamilyId, Script};
use parley::{FontContext, Layout};
use std::collections::HashMap;
use unicode_segmentation::UnicodeSegmentation;

/// A face Android falls back to for one script's characters.
#[derive(Clone, Debug)]
pub struct Fallback {
    /// The font file.
    pub font: FontBlob,
    /// The face's index in the file, which a collection (TTC) has several of.
    pub index: u32,
    /// The script, as its ISO 15924 code: `Arab`, `Hebr`, `Hani` and so on.
    pub script: [u8; 4],
}

/// The fonts text is drawn with: the `base` faces (the platform's sans-serif, emoji, symbols and
/// monospace ones, which [`crate::text::Text`] sorts by name) and then each script's `fallbacks`,
/// most preferred first.
#[derive(Clone, Debug, Default)]
pub struct Fonts {
    pub base: Vec<FontBlob>,
    pub fallbacks: Vec<Fallback>,
}

impl From<Vec<FontBlob>> for Fonts {
    fn from(base: Vec<FontBlob>) -> Self {
        Self {
            base,
            fallbacks: Vec::new(),
        }
    }
}

/// Registers `fallbacks`, each file once, and gives back each script's families in their order.
/// A face missing from its file is skipped.
pub(crate) fn register(
    context: &mut FontContext,
    fallbacks: &[Fallback],
) -> Vec<(Script, Vec<FamilyId>)> {
    let mut files: HashMap<u64, Vec<(FamilyId, Vec<u32>)>> = HashMap::new();
    let mut scripts: Vec<(Script, Vec<FamilyId>)> = Vec::new();
    for fallback in fallbacks {
        let faces = files.entry(fallback.font.id()).or_insert_with(|| {
            let registered = context
                .collection
                .register_fonts(fallback.font.clone(), None);
            let index = |(family, fonts): (FamilyId, Vec<parley::fontique::FontInfo>)| {
                (family, fonts.iter().map(|f| f.index()).collect())
            };
            registered.into_iter().map(index).collect()
        });
        let Some(&(family, _)) = faces.iter().find(|(_, i)| i.contains(&fallback.index)) else {
            continue;
        };
        let script = Script::from_bytes(fallback.script);
        let at = scripts.iter().position(|(s, _)| *s == script);
        let at = at.unwrap_or_else(|| {
            scripts.push((script, Vec::new()));
            scripts.len() - 1
        });
        if !scripts[at].1.contains(&family) {
            scripts[at].1.push(family);
        }
    }
    scripts
}

/// The word spacing that splits a cluster: the smallest change Parley counts as a new style, which
/// ends its shaping item there. It goes only on characters that continue a cluster, and a word
/// separator, the only character word spacing widens, never continues one, so nothing moves.
pub(crate) const SPLIT: f32 = f32::EPSILON;

/// Whether `text` has a cluster of more than one character, the only kind [`splits`] can find.
pub(crate) fn has_joined(text: &str) -> bool {
    !text.is_ascii() && text.graphemes(true).any(|g| g.chars().nth(1).is_some())
}

/// Where Minikin would start a new font in `layout`: before each character after the first of a
/// cluster that drew the missing glyph, as byte offsets in `text`. Breaks `layout`'s lines.
pub(crate) fn splits(layout: &mut Layout<()>, text: &str) -> Vec<usize> {
    layout.break_all_lines(None);
    let mut at = Vec::new();
    for line in layout.lines() {
        for run in line.runs() {
            for cluster in run.clusters().filter(|c| c.glyphs().any(|g| g.id == 0)) {
                let range = cluster.text_range();
                let chars = text.get(range.clone()).unwrap_or("").char_indices().skip(1);
                at.extend(chars.map(|(i, _)| range.start + i));
            }
        }
    }
    at.sort_unstable();
    at.dedup();
    at
}
