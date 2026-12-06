//! What the keyboard says as its mode or its Shift changes: one status node, a polite live region
//! whose label is the last thing said.
//!
//! LatinIME said these with `announceForAccessibility`, an announcement event that Android 16
//! deprecates, and TalkBack 16 speaks no window-state text an input method sends on Android 13 or
//! later. A live region is what Android offers instead: when its node changes, TalkBack reads it.
//!
//! What is said follows LatinIME, and Gboard as measured under TalkBack 16
//! (docs/keyboard-state-announce.md): a new mode by its name; Shift turned on, locked, or turned
//! off from on or locked; nothing as Shift follows the text by itself.
use crate::{
    accessibility::{Node, Target},
    accessibility_labels::Labels,
};
use keys::Rect;

/// The status node's id, clear of the keys, the Smartbar, popups and panels.
pub const STATUS_ID: i32 = 3_000_000;

/// The keyboard's mode and Shift as last seen, and what has been said of them.
#[derive(Clone, Debug, Default)]
pub struct Status {
    seen: Option<(String, String)>,
    said: String,
    /// How many times something was said, so that saying the same again still changes the node.
    count: u32,
}

impl Status {
    /// Looks at the keyboard's `mode` and `shift` and says what changed since the last look. The
    /// first look says nothing: the keyboard has only just come up.
    pub fn observe(&mut self, labels: &Labels, mode: &str, shift: &str) {
        let Some((was_mode, was_shift)) = self.seen.replace((mode.into(), shift.into())) else {
            return;
        };
        let said = if labels.mode(&was_mode) != labels.mode(mode) {
            Some(labels.mode(mode))
        } else {
            shift_said(labels, &was_shift, shift)
        };
        if let Some(said) = said {
            self.said = said;
            self.count += 1;
        }
    }

    /// Forgets what was said, for a tree Android has not seen: a new provider has nothing to
    /// compare the node with, so its label would be read as news.
    pub fn quiet(&mut self) {
        self.said.clear();
    }

    /// The status node, read after `after`. It has no place on screen and takes no action.
    pub fn node(&self, after: Option<i32>) -> Node {
        let mut n = Node::new(
            STATUS_ID,
            Rect::default(),
            self.said.clone(),
            "status",
            Target::Status,
        );
        n.actions.clear();
        n.after = after;
        n.live = Some(self.count);
        n
    }
}

/// What LatinIME said as Shift went from `was` to `now`: on and locked by name, off only from on
/// or locked. An automatic Shift, on or off, is the text's doing and says nothing.
fn shift_said(labels: &Labels, was: &str, now: &str) -> Option<String> {
    match now {
        _ if now == was => None,
        "shifted_manual" | "caps_lock" => Some(labels.shift(now)),
        "unshifted" if was != "shifted_automatic" => {
            Some(labels.get("access_shift_off", "Shift disabled"))
        }
        _ => None,
    }
}
