//! Which way each paragraph of settings text runs, and where its lines go.
//!
//! Compose's `Text` defaults to `TextDirection.Content`, which Android lays out with
//! `FIRSTSTRONG_LTR`: every paragraph runs the way its first strong character does, decided paragraph
//! by paragraph, and a right-to-left paragraph's lines end at the right edge of the text's box.
//! [`crate::android_text`] lays each line out from x = 0; this moves the right-to-left ones.
use icu_properties::{CodePointMapData, props::BidiClass};

use crate::android_text::Layout;

/// Whether `paragraph` runs right to left, as Android's `FIRSTSTRONG_LTR` decides it: by its first
/// strong character outside an isolate, left to right when it has none.
pub(crate) fn rtl(paragraph: &str) -> bool {
    let classes = CodePointMapData::<BidiClass>::new();
    let mut isolated = 0usize;
    for c in paragraph.chars() {
        match classes.get(c) {
            BidiClass::LeftToRightIsolate
            | BidiClass::RightToLeftIsolate
            | BidiClass::FirstStrongIsolate => isolated += 1,
            BidiClass::PopDirectionalIsolate => isolated = isolated.saturating_sub(1),
            BidiClass::LeftToRight if isolated == 0 => return false,
            BidiClass::RightToLeft | BidiClass::ArabicLetter if isolated == 0 => return true,
            _ => {}
        }
    }
    false
}

/// Whether a paragraph of `shaped` (unwrapped, one line per paragraph) runs the other way from the
/// base direction parley took for the whole text, so it must be shaped again from that side.
pub(crate) fn turned(shaped: &parley::Layout<()>, text: &str) -> bool {
    shaped
        .lines()
        .any(|line| rtl(&text[line.text_range()]) != shaped.is_rtl())
}

/// Moves each line of a right-to-left paragraph to end at the right edge of Compose's text box:
/// the width it wraps at when any line wrapped, else its widest line, hanging spaces and all,
/// rounded up to whole pixels as Compose sizes a `Text`. `placed` is each line's direction and
/// full advance. Left-to-right lines are not touched.
pub(crate) fn align_right_to_left(
    layout: &mut Layout,
    placed: &[(bool, f32)],
    wrapped: bool,
    max_width: Option<f32>,
) {
    if !placed.iter().any(|&(rtl, _)| rtl) {
        return;
    }
    let widest = placed
        .iter()
        .fold(0.0f32, |w, &(_, advance)| w.max(advance));
    let limit = max_width.unwrap_or(f32::INFINITY);
    let right = if wrapped {
        limit
    } else {
        widest.ceil().min(limit)
    };
    for (line, &(rtl, advance)) in layout.lines.iter_mut().zip(placed) {
        if !rtl {
            continue;
        }
        let dx = right - advance;
        for run in &mut line.runs {
            for glyph in &mut run.glyphs {
                glyph.1 += dx;
            }
        }
        for caret in &mut line.carets {
            caret.1 += dx;
        }
        layout.width = layout.width.max(right);
    }
}
