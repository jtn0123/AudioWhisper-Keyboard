//! The semantic tree as Android was last sent it, so that each refresh sends only what changed.
//!
//! Android's node provider keeps the tree it was sent and asks again at every scene and touch.
//! Most of those asks change nothing, or one key's pressed state, so a refresh sends the nodes
//! whose JSON changed since the generation Android holds, or the whole tree when Android holds
//! another generation or the nodes themselves changed (a layout swap, a panel opening), or an
//! id repeats.
use crate::accessibility::Node;
use serde_json::json;
use std::collections::HashSet;
use std::sync::atomic::{AtomicI64, Ordering};

/// The next generation any session issues. One count serves the whole process, so a generation
/// names one session's tree and no other: a provider can outlive its session (the chrome view
/// makes a new one each time it is attached), and the generation it holds from the old session
/// must not name a tree the new one sent. Generation 0, the empty tree, is never issued.
static NEXT: AtomicI64 = AtomicI64::new(1);

/// One node as Android reads it: its JSON object, with the key-specific long-press delay `hold`.
pub fn wire(n: &Node, hold: i64) -> String {
    let mut node = json!({
        "id": n.id, "bounds": [n.bounds.left, n.bounds.top, n.bounds.right, n.bounds.bottom],
        "label": n.label, "description": n.description, "role": n.role, "state": n.state,
        "enabled": n.enabled, "pressed": n.pressed, "selected": n.selected,
        "checked": n.checked, "locked": n.locked, "actions": n.actions, "longClickLabel": n.long_click_label,
        "holdDelayMillis": hold, "after": n.after, "layer": n.layer,
    });
    // Only a live region carries these, so every other node reads as it always has. The count
    // makes the same words said again a change, which Android sends and TalkBack reads.
    if let Some(said) = n.live {
        node["live"] = true.into();
        node["said"] = said.into();
    }
    node.to_string()
}

/// A node as it was sent.
#[derive(Clone, Debug)]
struct Entry {
    node: Node,
    hold: i64,
    wire: String,
}

/// What Android was last sent, and the generation that sent it.
#[derive(Clone, Debug, Default)]
pub struct Sent {
    generation: i64,
    entries: Vec<Entry>,
}

/// What one refresh sends.
#[derive(Clone, Debug, PartialEq)]
pub struct Changes {
    /// The generation Android holds once it has applied these, to name at its next refresh.
    pub generation: i64,
    /// Android drops the tree it holds and takes `nodes` as the whole tree.
    pub replace: bool,
    /// The nodes to send, in reading order, as JSON: all of them on a replace, else each one
    /// whose JSON changed.
    pub nodes: Vec<String>,
}

impl Sent {
    /// The changes that bring Android, holding the tree of generation `since`, to `nodes`: each
    /// node in reading order with its hold delay. What is sent becomes the next generation.
    pub fn changes(&mut self, since: i64, nodes: Vec<(Node, i64)>) -> Changes {
        let old = std::mem::take(&mut self.entries);
        let same_ids =
            old.len() == nodes.len() && old.iter().zip(&nodes).all(|(e, (n, _))| e.node.id == n.id);
        // Android keeps the last node of an id sent twice, which a diff by place cannot follow.
        let mut seen = HashSet::new();
        let distinct = nodes.iter().all(|(n, _)| seen.insert(n.id));
        let replace = since != self.generation || !same_ids || !distinct;
        let mut sent = Vec::new();
        let mut before = old.into_iter().filter(|_| !replace);
        for (node, hold) in nodes {
            // A node equal to the one sent has the same JSON, so only a changed one is written.
            let text = match before.next() {
                Some(e) if e.node == node && e.hold == hold => e.wire,
                was => {
                    let text = wire(&node, hold);
                    if was.is_none_or(|e| e.wire != text) {
                        sent.push(text.clone());
                    }
                    text
                }
            };
            self.entries.push(Entry {
                node,
                hold,
                wire: text,
            });
        }
        self.generation = NEXT.fetch_add(1, Ordering::Relaxed);
        Changes {
            generation: self.generation,
            replace,
            nodes: sent,
        }
    }
}

impl Changes {
    /// The changes as the JSON Android reads, with the tree-wide fact every refresh carries:
    /// whether a `popup` holds focus. The keyboard's mode and Shift are said by its status node
    /// ([`crate::accessibility_status`]).
    pub fn json(&self, popup: bool) -> String {
        format!(
            "{{\"generation\":{},\"replace\":{},\"nodes\":[{}],\"popup\":{}}}",
            self.generation,
            self.replace,
            self.nodes.join(","),
            popup
        )
    }
}
