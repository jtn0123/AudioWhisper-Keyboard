//! Android's layout of hinted UI text, as Compose draws it with `TextMotion.Static`.
//!
//! Minikin lays out non-linear text at the integer-truncated paint size: Skia's hinted advances
//! are whole pixels at that size, and GPOS kerning and letter spacing scale with it too. The
//! glyphs themselves still draw at the real size, from whole-pixel origins (no subpixel
//! positioning), and font ascent/descent stay linear in the real size. Measured glyph by glyph
//! with TextRunShaper on Android 16; see docs/stage4-followup3.md.
//!
//! Lines break greedily at ICU (UAX #14) opportunities, as Compose's default `LineBreak.Simple`
//! does, with trailing spaces hanging and over-long words split at cluster boundaries.
//!
//! Each paragraph runs the way its first strong character does, as Compose's default
//! `TextDirection.Content` (Android's `FIRSTSTRONG_LTR`) decides it paragraph by paragraph, and
//! a right-to-left paragraph's lines end at the right edge of Compose's text box.
use icu_segmenter::{
    LineSegmenter,
    options::{LineBreakOptions, LineBreakStrictness},
};
use parley::FontData;
use skrifa::{
    MetadataProvider,
    instance::{LocationRef, Size},
    outline::{DrawSettings, Engine, HintingInstance, HintingOptions, SmoothMode, pen::NullPen},
    raw::types::{F2Dot14, GlyphId, Tag},
};
use std::{collections::HashMap, ops::Range};

use crate::text_direction::{align_right_to_left, rtl};

/// The size Minikin lays non-linear text out at (`static_cast<int>(textSize)`).
pub fn layout_size(size: f32) -> f32 {
    size.trunc().max(1.0)
}

/// Hinted advance of one glyph: the base advance is whole pixels at the layout size (the
/// TrueType interpreter's when the font is hinted, else FreeType's rounded linear advance), while
/// the shaper's positioning adjustment (kerning) only scales to it.
pub fn advance(base: f32, hinted: Option<f32>, shaped: f32, size: f32) -> f32 {
    let k = layout_size(size) / size;
    hinted.unwrap_or_else(|| pixel_round(base * k)) + (shaped - base) * k
}

/// FreeType's whole-pixel advance: the scaled advance is first a 26.6 fixed-point value
/// (`FT_MulFix` rounds to 1/64 px), then `FT_PIX_ROUND` rounds that half up. So 22.497 px is
/// 22.5 in 26.6 and becomes 23, where rounding the linear value would give 22 (Roboto's `e` at
/// weight 500 and 42 px).
pub fn pixel_round(px: f32) -> f32 {
    ((px * 64.0).round() / 64.0 + 0.5).floor()
}

type Face = (u64, u32, u32, Vec<i16>);

/// Advances from FreeType-equivalent TrueType hinting (`FT_LOAD_TARGET_NORMAL`), which Skia
/// reports for hinted fonts: phantom points can move a glyph's advance by a pixel.
#[derive(Default)]
pub struct Hinting {
    instances: HashMap<Face, Option<HintingInstance>>,
    advances: HashMap<(Face, u32), Option<f32>>,
}

impl std::fmt::Debug for Hinting {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("Hinting").finish_non_exhaustive()
    }
}

impl Hinting {
    fn advance(&mut self, font: &FontData, ppem: f32, coords: &[i16], glyph: u32) -> Option<f32> {
        let face: Face = (font.data.id(), font.index, ppem.to_bits(), coords.to_vec());
        if let Some(advance) = self.advances.get(&(face.clone(), glyph)) {
            return *advance;
        }
        if self.advances.len() >= 16_384 {
            self.advances.clear();
            self.instances.clear();
        }
        let font_ref = skrifa::FontRef::from_index(font.data.as_ref(), font.index).ok();
        let outlines = font_ref.as_ref().map(|f| f.outline_glyphs());
        let instance = self.instances.entry(face.clone()).or_insert_with(|| {
            let font_ref = font_ref.as_ref()?;
            let hinted = [b"fpgm", b"prep"]
                .iter()
                .any(|t| font_ref.table_data(Tag::new(t)).is_some());
            let location: Vec<F2Dot14> = coords.iter().map(|c| F2Dot14::from_bits(*c)).collect();
            let options = HintingOptions {
                engine: Engine::Interpreter,
                target: SmoothMode::Normal.into(),
            };
            hinted
                .then(|| {
                    HintingInstance::new(
                        outlines.as_ref()?,
                        Size::new(ppem),
                        LocationRef::new(&location),
                        options,
                    )
                    .ok()
                })
                .flatten()
        });
        let advance = instance.as_ref().and_then(|instance| {
            outlines
                .as_ref()?
                .get(GlyphId::new(glyph))?
                .draw(DrawSettings::hinted(instance, false), &mut NullPen)
                .ok()?
                .advance_width
        });
        self.advances.insert((face, glyph), advance);
        advance
    }
}

/// One glyph run, positioned relative to the line's left edge and baseline.
#[derive(Clone, Debug)]
pub struct Run {
    pub font: FontData,
    pub coords: Vec<i16>,
    pub size: f32,
    /// Glyph id and pen position.
    pub glyphs: Vec<(u32, f32, f32)>,
}

#[derive(Clone, Debug)]
pub struct Line {
    pub range: Range<usize>,
    pub top: f32,
    pub baseline: f32,
    pub height: f32,
    /// Advance without hanging trailing spaces.
    pub width: f32,
    pub runs: Vec<Run>,
    /// Caret positions: text byte offset and x, including the line end.
    pub carets: Vec<(usize, f32)>,
}

#[derive(Clone, Debug, Default)]
pub struct Layout {
    pub lines: Vec<Line>,
    pub width: f32,
    pub height: f32,
}

#[derive(Debug)]
struct Atom {
    range: Range<usize>,
    advance: f32,
    spacing: f32,
    space: bool,
    hard: bool,
    rtl: bool,
    paragraph: usize,
    run: usize,
    /// Glyph id, offsets, hinted advance and the kerning part of that advance, in visual
    /// order within the cluster.
    glyphs: Vec<(u32, f32, f32, f32, f32)>,
}

struct Paragraph {
    baseline: f32,
    height: f32,
    rtl: bool,
}

/// A line's height and baseline as StaticLayout gives them to Compose: whole pixels from the
/// font's rounded `FontMetricsInt` ascent and descent (no font padding). With a `line_height`
/// (> 0), Compose's `LineHeightStyleSpan` makes every line `ceil(line_height)` tall and splits
/// the difference as M3's `LineHeightStyle(Center, Trim.None)` does, the descent taking
/// `ceil(diff / 2)`.
pub fn line_metrics(ascent: f32, descent: f32, line_height: f32) -> (f32, f32) {
    let (ascent, descent) = (ascent.round(), descent.round());
    if line_height <= 0.0 {
        return (ascent + descent, ascent);
    }
    let height = line_height.ceil();
    let descent = descent + ((height - ascent - descent) * 0.5).ceil();
    (height, height - descent)
}

/// Convert an unwrapped Parley layout, shaped at the real size without letter spacing, into
/// Android's wrapped layout. Runs are taken in logical order to break lines, and each line is
/// then drawn in visual order ([`visual`]). A paragraph that runs the other way from `shaped`'s
/// base direction ([`crate::text_direction::turned`]) is taken from `other`, the same text shaped from that side, since
/// parley resolves every paragraph against the one base. `line_height` is the style's explicit
/// line height in px, or 0 for the font's own.
pub(crate) fn build(
    [shaped, other]: [&parley::Layout<()>; 2],
    text: &str,
    line_height: f32,
    letter_spacing: f32,
    max_width: Option<f32>,
    hinting: &mut Hinting,
) -> Layout {
    let mut runs: Vec<Run> = Vec::new();
    let mut paragraphs = Vec::new();
    let mut atoms = Vec::new();
    for (paragraph, line) in shaped.lines().enumerate() {
        let rtl = rtl(&text[line.text_range()]);
        let line = match other.get(paragraph) {
            Some(turned) if rtl != shaped.is_rtl() => turned,
            _ => line,
        };
        let m = line.metrics();
        let (height, baseline) = line_metrics(
            m.baseline - m.content_block_min_coord,
            m.content_block_max_coord - m.baseline,
            line_height,
        );
        paragraphs.push(Paragraph {
            baseline,
            height,
            rtl,
        });
        let mut line_runs: Vec<_> = line.runs().collect();
        line_runs.sort_by_key(|r| r.text_range().start);
        for run in line_runs {
            runs.push(run_of(&run));
            let at = [paragraph, runs.len() - 1];
            shape_run(&run, letter_spacing, at, hinting, &mut atoms);
        }
    }
    let mut layout = Layout::default();
    let mut y = 0.0f32;
    let ranges = break_lines(text, &atoms, max_width);
    let wrapped = ranges
        .iter()
        .any(|r| r.end < atoms.len() && r.end > r.start && !atoms[r.end - 1].hard);
    let mut placed = Vec::new();
    for range in ranges {
        let line_atoms = &atoms[range];
        let paragraph = line_atoms
            .first()
            .map_or_else(|| paragraphs.len().saturating_sub(1), |a| a.paragraph);
        let Some(p) = paragraphs.get(paragraph) else {
            continue;
        };
        let top = y;
        let start = line_atoms.first().map_or(text.len(), |a| a.range.start);
        let (mut line, advance) = place(line_atoms, &runs, start, p.rtl);
        line.top = top;
        line.baseline = top + p.baseline;
        line.height = p.height;
        layout.width = layout.width.max(line.width);
        placed.push((p.rtl, advance));
        layout.lines.push(line);
        y += p.height;
    }
    layout.height = y;
    align_right_to_left(&mut layout, &placed, wrapped, max_width);
    layout
}

fn run_of(run: &parley::Run<'_, ()>) -> Run {
    Run {
        font: run.font().clone(),
        coords: run
            .normalized_coords()
            .iter()
            .map(|c| c.to_bits())
            .collect(),
        size: run.font_size(),
        glyphs: Vec::new(),
    }
}

fn shape_run(
    run: &parley::Run<'_, ()>,
    letter_spacing: f32,
    [paragraph, index]: [usize; 2],
    hinting: &mut Hinting,
    atoms: &mut Vec<Atom>,
) {
    let coords: Vec<i16> = run
        .normalized_coords()
        .iter()
        .map(|c| c.to_bits())
        .collect();
    let size = run.font_size();
    let location: Vec<F2Dot14> = run
        .normalized_coords()
        .iter()
        .map(|c| F2Dot14::from_bits(c.to_bits()))
        .collect();
    let font = run.font();
    // FreeType adds a variable font's HVAR delta in whole font units (`FT_fixedToInt`).
    let metrics = skrifa::FontRef::from_index(font.data.as_ref(), font.index)
        .ok()
        .map(|f| {
            let upem = f
                .metrics(Size::unscaled(), LocationRef::new(&location))
                .units_per_em;
            let units = f.glyph_metrics(Size::unscaled(), LocationRef::new(&location));
            (units, size / f32::from(upem.max(1)))
        });
    let k = layout_size(size) / size;
    for cluster in run.clusters() {
        // Parley splits a ligature into one cluster per character; Minikin spaces the
        // HarfBuzz cluster once, so continuations join the cluster that starts them.
        if cluster.is_ligature_continuation()
            && let Some(last) = atoms.last_mut().filter(|a| a.run == index)
        {
            last.range.end = last.range.end.max(cluster.text_range().end);
            continue;
        }
        let hard = cluster.is_hard_line_break();
        let glyphs: Vec<_> = cluster
            .glyphs()
            .map(|g| {
                let base = metrics
                    .as_ref()
                    .and_then(|(m, scale)| {
                        Some(m.advance_width(GlyphId::new(g.id))?.round() * scale)
                    })
                    .unwrap_or(g.advance);
                let hinted = hinting.advance(font, layout_size(size), &coords, g.id);
                let advance = advance(base, hinted, g.advance, size);
                (g.id, g.x * k, g.y * k, advance, (g.advance - base) * k)
            })
            .collect();
        let spacing = if hard { 0.0 } else { letter_spacing * k };
        atoms.push(Atom {
            range: cluster.text_range(),
            advance: if hard {
                0.0
            } else {
                glyphs.iter().map(|g| g.3).sum::<f32>() + spacing
            },
            spacing,
            space: cluster.is_space_or_nbsp(),
            hard,
            rtl: run.is_rtl(),
            paragraph,
            run: index,
            glyphs,
        });
    }
}

/// Kerning from the cluster's last glyph toward whatever follows it.
fn tail_kern(atom: &Atom) -> f32 {
    atom.glyphs.last().map_or(0.0, |g| g.4)
}

/// The order a line's `atoms` are drawn in, left to right, in a paragraph that runs right to left
/// when `rtl`: rule L2 of the Unicode bidi algorithm for the two levels a line has here. Each
/// stretch against the paragraph's direction is reversed, then the whole line when it is `rtl`,
/// so a Hebrew name whose space and parentheses come from another face still reads right to left.
fn visual(atoms: &[Atom], rtl: bool) -> Vec<usize> {
    let mut order: Vec<usize> = (0..atoms.len()).collect();
    let mut i = 0;
    while i < atoms.len() {
        let against = atoms[i..].iter().take_while(|a| a.rtl != rtl).count();
        order[i..i + against].reverse();
        i += against.max(1);
    }
    if rtl {
        order.reverse();
    }
    order
}

/// Position one line's atoms in [`visual`] order from x = 0, with the line's full advance, hanging
/// spaces included. Android shapes each line on its own, so the line's last glyph keeps no kerning
/// toward the next line, and Minikin drops the half letter spacing outside the line's first and
/// last clusters (its LEFT_EDGE and RIGHT_EDGE run flags), in measurement and drawing alike.
fn place(atoms: &[Atom], runs: &[Run], start: usize, rtl: bool) -> (Line, f32) {
    let tail = atoms.iter().rposition(|a| !a.hard);
    let mut lefts = vec![0.0f32; atoms.len()];
    let mut widths = vec![0.0f32; atoms.len()];
    let mut line_runs: Vec<Run> = Vec::new();
    let mut pen = 0.0f32;
    let mut first = true;
    let order = visual(atoms, rtl);
    let mut i = 0;
    while i < order.len() {
        let run = atoms[order[i]].run;
        let end = order[i..]
            .iter()
            .position(|&n| atoms[n].run != run)
            .map_or(order.len(), |n| i + n);
        let mut target = runs[run].clone();
        target.glyphs.clear();
        for &n in &order[i..end] {
            let atom = &atoms[n];
            let lead = if first { 0.0 } else { atom.spacing / 2.0 };
            let kern = if Some(n) == tail {
                tail_kern(atom)
            } else {
                0.0
            };
            first = false;
            if !atom.hard {
                let mut x = pen + lead;
                for (id, dx, dy, advance, _) in &atom.glyphs {
                    target.glyphs.push((*id, x + dx, *dy));
                    x += advance;
                }
            }
            lefts[n] = pen;
            widths[n] = atom.advance - atom.spacing / 2.0 + lead - kern;
            pen += widths[n];
        }
        if !target.glyphs.is_empty() {
            line_runs.push(target);
        }
        i = end;
    }
    let caret = |n: usize, at_start: bool| {
        if atoms[n].rtl == at_start {
            lefts[n] + widths[n]
        } else {
            lefts[n]
        }
    };
    let mut carets: Vec<(usize, f32)> = (0..atoms.len())
        .map(|n| (atoms[n].range.start, caret(n, true)))
        .collect();
    let end = atoms.last().map_or(start, |a| a.range.end);
    carets.push((
        end,
        atoms.len().checked_sub(1).map_or(0.0, |n| caret(n, false)),
    ));
    let visible = atoms.iter().rposition(|a| !a.space && !a.hard);
    let hanging: f32 = visible.map_or(pen, |v| {
        widths[v + 1..].iter().sum::<f32>() + atoms[v].spacing / 2.0
    });
    let line = Line {
        range: start..end,
        top: 0.0,
        baseline: 0.0,
        height: 0.0,
        width: pen - hanging,
        runs: line_runs,
        carets,
    };
    (line, pen)
}

/// Greedy line breaking over atoms; returns atom ranges per line.
fn break_lines(text: &str, atoms: &[Atom], max_width: Option<f32>) -> Vec<Range<usize>> {
    let mut options = LineBreakOptions::default();
    // ICU's default (untailored) rules, which LINE_BREAK_STYLE_NONE uses.
    options.strictness = Some(LineBreakStrictness::Strict);
    let opportunities: Vec<usize> = LineSegmenter::new_for_non_complex_scripts(options)
        .segment_str(text)
        .collect();
    // Minikin's WordBreaker drops ICU breaks after hard and soft hyphens: it leaves those to
    // automatic hyphenation, which Compose's default `Hyphens.None` turns off.
    let allowed = |at: usize| {
        opportunities.binary_search(&at).is_ok()
            && !text[..at].chars().next_back().is_some_and(breaking_hyphen)
    };
    let limit = max_width.unwrap_or(f32::INFINITY) + 1e-3;
    // Edge clusters lose their outer half spacing (see `place`).
    let edges =
        |start: usize, last: &Atom| (atoms[start].spacing + last.spacing) / 2.0 + tail_kern(last);
    let mut lines = Vec::new();
    let mut start = 0;
    let mut i = 0;
    let mut pen = 0.0f32;
    let mut candidate = None;
    while i < atoms.len() {
        let atom = &atoms[i];
        if atom.hard {
            lines.push(start..i + 1);
            start = i + 1;
            pen = 0.0;
            candidate = None;
            i += 1;
            continue;
        }
        if i > start && allowed(atom.range.start) {
            candidate = Some(i);
        }
        pen += atom.advance;
        if !atom.space && pen - edges(start, atom) > limit && i > start {
            let at = candidate.unwrap_or(i);
            lines.push(start..at);
            start = at;
            pen = 0.0;
            candidate = None;
            i = at;
            continue;
        }
        i += 1;
    }
    // A trailing hard break still owns an empty last line, as in StaticLayout.
    if start < atoms.len() || lines.is_empty() || atoms.last().is_some_and(|a| a.hard) {
        lines.push(start..atoms.len());
    }
    lines
}

/// Minikin's `Hyphenator::isLineBreakingHyphen`, plus the soft hyphen.
fn breaking_hyphen(c: char) -> bool {
    matches!(
        c,
        '\u{2d}'
            | '\u{ad}'
            | '\u{58a}'
            | '\u{5be}'
            | '\u{1400}'
            | '\u{2010}'
            | '\u{2013}'
            | '\u{2027}'
            | '\u{2e17}'
            | '\u{2e40}'
    )
}

impl Layout {
    /// The line holding a byte offset, and the caret x there.
    pub fn caret(&self, byte: usize) -> (usize, f32) {
        for (index, line) in self.lines.iter().enumerate() {
            let last = index + 1 == self.lines.len();
            if byte < line.range.end || last || line.range.is_empty() && byte == line.range.start {
                let x = line
                    .carets
                    .iter()
                    .rev()
                    .find(|(at, _)| *at <= byte)
                    .map_or(0.0, |c| c.1);
                return (index, x);
            }
        }
        (0, 0.0)
    }

    /// Nearest caret offset to a point.
    pub fn index_at(&self, x: f32, y: f32) -> usize {
        let Some(line) = self
            .lines
            .iter()
            .find(|l| y < l.top + l.height)
            .or(self.lines.last())
        else {
            return 0;
        };
        line.carets
            .iter()
            .min_by(|a, b| (a.1 - x).abs().total_cmp(&(b.1 - x).abs()))
            .map_or(line.range.start, |c| c.0)
    }

    /// Selection rectangles (left, top, right, bottom) between two byte offsets.
    pub fn selection(&self, a: usize, b: usize) -> Vec<[f32; 4]> {
        let (start, end) = (a.min(b), a.max(b));
        let mut rects = Vec::new();
        for line in &self.lines {
            let lo = start.max(line.range.start);
            let hi = end.min(line.range.end);
            if lo >= hi {
                continue;
            }
            let x = |at: usize| {
                line.carets
                    .iter()
                    .rev()
                    .find(|(c, _)| *c <= at)
                    .map_or(0.0, |c| c.1)
            };
            rects.push([x(lo), line.top, x(hi), line.top + line.height]);
        }
        rects
    }
}
