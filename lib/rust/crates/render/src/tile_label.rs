//! A grid tile's name under its icon: the quick-action overflow's tiles and the action-order
//! editor's. Gboard centres such a name under the icon, and so does Compose, whose
//! `QuickActionButton` stacks icon and name in a centred column. The name breaks between words
//! onto at most [`MAX_LINES`] lines.
//!
//! A word wider than the tile breaks inside itself ("Clipboar" over "d"), and a name that then
//! needs a third line is cut to an ellipsis, so a name a pixel too wide for two lines drew as
//! "Switch langua…". A name that would do either shrinks instead, to the largest size down to
//! [`FLOOR`] of its own at which it breaks only between words onto two lines. One that cannot
//! fit even at the floor draws as it always did: broken where the width ends each line, the
//! second ending in an ellipsis.
use crate::{style::Style, text::Text};
use parley::{Alignment, AlignmentOptions, BreakReason, Layout};

/// The most lines a tile's name takes.
pub const MAX_LINES: usize = 2;
/// The smallest a name shrinks to, as a share of its size: as far as a suggestion shrinks
/// before it is ellipsised ([`crate::smartbar_fit`]).
pub const FLOOR: f32 = 0.75;
/// How many times the gap between a size that fits and one that does not is halved: five
/// leave it under 1% of the name's size.
const HALVINGS: u32 = 5;
/// How far a line may run past its width, for rounding in the shaper's advances.
const SLACK: f32 = 0.01;

/// A tile's name laid out in its width: `text` as it draws, which ends in an ellipsis where it
/// was cut, at `size`, its lines centred in the width.
#[derive(Debug)]
pub struct TileLabel {
    pub text: String,
    pub size: f32,
    pub layout: Layout<()>,
}

/// `label` in `style` in a tile's text box `width` wide, by the rule above.
pub fn fit(text: &mut Text, label: &str, style: &Style, width: f32) -> TileLabel {
    let whole = |text: &mut Text, size: f32| TileLabel {
        text: label.to_owned(),
        size,
        layout: centred(text, label, style, size, width),
    };
    let full = whole(text, style.size);
    if fits(&full.layout, width) {
        return full;
    }
    let mut best = whole(text, style.size * FLOOR);
    if !fits(&best.layout, width) {
        return cut(text, label, style, style.size, width);
    }
    let mut misfit = style.size;
    for _ in 0..HALVINGS {
        let candidate = whole(text, (best.size + misfit) / 2.0);
        if fits(&candidate.layout, width) {
            best = candidate;
        } else {
            misfit = candidate.size;
        }
    }
    best
}

/// Whether `layout` breaks only between words, onto at most [`MAX_LINES`] lines none of them
/// wider than `width`.
pub fn fits(layout: &Layout<()>, width: f32) -> bool {
    layout.lines().count() <= MAX_LINES
        && layout.lines().all(|line| {
            let m = line.metrics();
            line.break_reason() != BreakReason::Emergency
                && m.advance - m.hanging_advance <= width + SLACK
        })
}

/// `label` at `size` in `style`'s font, broken into lines `width` wide, each centred in it. A
/// smaller size keeps the style's line height and letter spacing in proportion.
pub fn centred(text: &mut Text, label: &str, style: &Style, size: f32, width: f32) -> Layout<()> {
    let scale = size / style.size;
    let mut layout = text.layout_typography(
        label,
        size,
        style.font,
        style.weight,
        style.italic,
        [style.line_height * scale, style.letter_spacing * scale],
    );
    // Parley aligns when it breaks the lines, so the alignment goes first.
    layout.set_alignment(Alignment::Center, AlignmentOptions::default());
    layout.break_all_lines(Some(width));
    layout
}

/// `label` at `size` broken where `width` ends each line, wherever that falls; past
/// [`MAX_LINES`] it ends at the last of them, in an ellipsis.
pub fn cut(text: &mut Text, label: &str, style: &Style, size: f32, width: f32) -> TileLabel {
    let mut layout = centred(text, label, style, size, width);
    let mut drawn = label.to_owned();
    if layout.lines().count() > MAX_LINES {
        let end = layout
            .lines()
            .nth(MAX_LINES - 1)
            .map_or(0, |l| l.text_range().end);
        let mut kept = label[..end].trim_end().to_owned();
        loop {
            drawn = format!("{}…", kept.trim_end());
            layout = centred(text, &drawn, style, size, width);
            if layout.lines().count() <= MAX_LINES || kept.is_empty() {
                break;
            }
            kept.pop();
        }
    }
    TileLabel {
        text: drawn,
        size,
        layout,
    }
}
