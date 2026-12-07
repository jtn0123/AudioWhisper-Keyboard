//! A grid tile's name under its icon: the quick-action overflow's tiles and the action-order
//! editor's. Gboard centres such a name under the icon, and so does Compose, whose
//! `QuickActionButton` stacks icon and name in a centred column. The name breaks onto at most
//! [`MAX_LINES`] lines, the last ending in an ellipsis where it is cut.
use crate::{style::Style, text::Text};
use parley::{Alignment, AlignmentOptions, Layout};

/// The most lines a tile's name takes.
pub const MAX_LINES: usize = 2;

/// A tile's name laid out in its width: `text` as it draws, which ends in an ellipsis where it
/// was cut, at `size`, its lines centred in the width.
#[derive(Debug)]
pub struct TileLabel {
    pub text: String,
    pub size: f32,
    pub layout: Layout<()>,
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
