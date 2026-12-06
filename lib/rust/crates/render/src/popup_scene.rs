//! Reuse the popup crate's Compose grid for rendering, hit testing and flattened choice handles.
use crate::{label_fit, scene::Scene, text::Text};
use keys::Rect;
use popup::grid::{self, Bounds, Extended};
#[derive(Clone, Debug, PartialEq)]
pub struct Geometry {
    pub key: usize,
    pub key_bounds: Bounds,
    pub base: Bounds,
    pub layout: Extended,
    pub order: Vec<usize>,
    /// Each row's height: Compose's, [`ROW`] of the base's, or taller where a choice is ([`grow`]).
    pub row: f32,
}

/// A popup row's height, as a share of the base's, as Compose laid it out.
pub const ROW: f32 = 0.4;

impl Geometry {
    /// The popup's box in a scene whose keys start `strip` down and whose drawing buffer reaches
    /// `headroom` above its top: Compose's, grown upward by each row's growth, then moved down as
    /// far as it must be to keep its top in the buffer. A popup that has not grown is not moved.
    pub fn bounds(&self, strip: f32, headroom: f32) -> Rect {
        let r = self.layout.bounds;
        let rows = if self.layout.grid.row1_count > 0 {
            2.0
        } else {
            1.0
        };
        let grown = (self.row - self.base.height() * ROW).max(0.0) * rows;
        let top = r.top + strip;
        let down = (top.min(-headroom) - (top - grown)).max(0.0);
        Rect {
            left: r.left,
            top: top - grown + down,
            right: r.right,
            bottom: r.bottom + strip + down,
        }
    }
}
fn bounds(r: Rect) -> Bounds {
    Bounds {
        left: r.left,
        top: r.top,
        right: r.right,
        bottom: r.bottom,
    }
}
/// The preview box a key's popup grows from, as `TextKeyboardLayout` sized it from the desired
/// key: 1.1 by 2.5 of it in portrait, 1 by 3 in landscape, centred over the key and ending at its
/// bottom. None until the desired key has a size.
fn base(key: Bounds, [width, height]: [f32; 2], landscape: bool) -> Option<Bounds> {
    if width <= 0.0 || height <= 0.0 {
        return None;
    }
    let width = width * if landscape { 1.0 } else { 1.1 };
    let height = height * if landscape { 3.0 } else { 2.5 };
    let left = key.left + (key.width() - width) / 2.0;
    Some(Bounds {
        left,
        top: key.bottom - height,
        right: left + width,
        bottom: key.bottom,
    })
}

/// The preview box (`base`) for a key's `visible` bounds, as a scene rectangle: where a press
/// bubble draws before it is kept on screen (`Scene::bubble_bounds`).
pub(crate) fn preview(visible: Rect, desired: [f32; 2], landscape: bool) -> Option<Rect> {
    let b = base(bounds(visible), desired, landscape)?;
    Some(Rect {
        left: b.left,
        top: b.top,
        right: b.right,
        bottom: b.bottom,
    })
}

/// Six choices are the fewest that take two rows, the most a popup has: the tallest popup.
const TALLEST: i32 = 6;

/// The rows the drawing buffer keeps above the scene so that any key's popup, laid out for
/// `landscape`, is drawn whole: how far the tallest popup of the highest key reaches above the
/// scene's top. A popup is drawn above the key it belongs to, over the app, as Compose drew it.
/// None while a panel fills the screen (kind 3), which shows no keys, and none before the
/// desired key has a size.
pub fn headroom(scene: &Scene, landscape: bool) -> u16 {
    if scene.panel.as_ref().is_some_and(|p| p.kind == 3) {
        return 0;
    }
    let top = scene
        .keys
        .iter()
        .filter(|k| !k.bounds.visible.is_empty())
        .filter_map(|k| {
            let key = bounds(k.bounds.visible);
            let base = base(key, scene.desired_key, landscape)?;
            grid::extend(TALLEST, 0, key, base, scene.width as f32)
        })
        .map(|popup| popup.bounds.top + scene.strip)
        .filter(|top| top.is_finite())
        .fold(0.0, f32::min);
    (-top).ceil().clamp(0.0, 8192.0) as u16
}

pub fn configure(scene: &mut Scene, prioritized: i32, landscape: bool) -> Option<Vec<usize>> {
    let popup = scene.popup.as_mut()?;
    let key = bounds(scene.keys.get(popup.key)?.bounds.visible);
    if !(0..=3).contains(&prioritized) || prioritized as usize > popup.labels.len() {
        return None;
    }
    let base = base(key, scene.desired_key, landscape)?;
    let layout = grid::extend(
        popup.labels.len() as i32,
        prioritized,
        key,
        base,
        scene.width as f32,
    )?;
    let order: Vec<_> = layout
        .popup_indices
        .iter()
        .map(|&i| {
            if i < 0 {
                (-i - 1) as usize
            } else {
                (prioritized + i) as usize
            }
        })
        .collect();
    if order.iter().any(|&i| i >= popup.labels.len()) {
        return None;
    }
    popup.labels = order.iter().map(|&i| popup.labels[i].clone()).collect();
    popup.selected = layout.initial_index as usize;
    if !scene.popup_styles.is_empty() {
        scene.popup_styles = order
            .iter()
            .map(|&i| scene.popup_styles[i].clone())
            .collect();
    }
    scene.popup_geometry = Some(Geometry {
        key: popup.key,
        key_bounds: key,
        base,
        layout,
        order: order.clone(),
        row: base.height() * ROW,
    });
    Some(order)
}

/// Grows the open popup's rows to its tallest choice (decided 2026-12-06). A choice whose theme
/// sets neither `text-max-lines` nor `text-overflow` is fitted to its cell as a suggestion is, and
/// one still taller than the cell at the fit's floors was cut at the cell's top and bottom, where
/// Gboard's accent popup never cuts a glyph. Each row grows to the tallest such choice's fitted
/// line, in either state's style, but no taller than lets the popup fit the drawing buffer. A
/// theme that sets either rule keeps Compose's clip, as it asked.
pub fn grow(scene: &mut Scene, text: &mut Text) {
    let (Some(popup), Some(g)) = (&scene.popup, &scene.popup_geometry) else {
        return;
    };
    let cell = [g.base.width(), g.base.height() * ROW];
    let mut tallest = cell[1];
    for (i, label) in popup.labels.iter().enumerate() {
        let styles = scene
            .popup_styles
            .get(i)
            .map_or(std::slice::from_ref(&scene.popup_style), |s| &s[..]);
        for style in styles.iter().filter(|s| !s.rules.set()) {
            tallest = tallest.max(label_fit::fit(text, label, style, cell).height);
        }
    }
    let rows = if g.layout.grid.row1_count > 0 {
        2.0
    } else {
        1.0
    };
    let room = (f32::from(scene.headroom) + f32::from(scene.height)) / rows;
    if let Some(g) = &mut scene.popup_geometry {
        g.row = tallest.min(room).max(cell[1]);
    }
}
impl Scene {
    pub fn popup_choice_index(&self, selected: usize) -> usize {
        self.popup_geometry
            .as_ref()
            .and_then(|g| g.order.get(selected))
            .copied()
            .unwrap_or(selected)
    }
    pub fn popup_choice_bounds(&self, index: usize) -> Option<Rect> {
        let popup = self.popup.as_ref()?;
        let bounds = self.popup_bounds()?;
        if let Some(g) = &self.popup_geometry {
            let row1 = g.layout.grid.row1_count as usize;
            let top = index < row1;
            let column = if top { index } else { index - row1 };
            let pad = if top && !g.layout.grid.anchor_left {
                (g.layout.grid.row0_count - g.layout.grid.row1_count) as f32 * g.base.width()
            } else {
                0.0
            };
            let left = bounds.left + pad + column as f32 * g.base.width();
            let height = g.row;
            let y = if top {
                bounds.top
            } else {
                bounds.bottom - height
            };
            Some(Rect {
                left,
                top: y,
                right: left + g.base.width(),
                bottom: y + height,
            })
        } else {
            let width = bounds.width() / popup.labels.len() as f32;
            Some(Rect {
                left: bounds.left + index as f32 * width,
                right: bounds.left + (index + 1) as f32 * width,
                ..bounds
            })
        }
    }
    /// None means the finger left the popup; the controller cancels and hit-tests a new key.
    pub fn popup_pointer(&self, x: f32, y: f32) -> Option<usize> {
        if let Some(g) = &self.popup_geometry {
            grid::pointer(g.key_bounds, g.base, g.layout.grid, x, y - self.strip)
                .map(|i| i as usize)
        } else {
            let p = self.popup.as_ref()?;
            let r = self.popup_bounds()?;
            Some(
                (((x - r.left) / r.width() * p.labels.len() as f32)
                    .floor()
                    .max(0.0) as usize)
                    .min(p.labels.len().saturating_sub(1)),
            )
        }
    }
}
