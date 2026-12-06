//! A refresh sends Android only what changed in the semantic tree since the generation it holds,
//! and the whole tree when it holds another generation or the nodes themselves changed.
use keys::{Bounds, Rect, codes::*};
use render::{
    accessibility::{Node, Semantics},
    accessibility_changes::{Changes, Sent, wire},
    scene::{Key, Scene},
};

const HOLD: i64 = 300;

/// One row of keys 50 wide, each a code and its label.
fn scene(keys: &[(i32, &str)]) -> Scene {
    let rect = Rect {
        left: 0.0,
        top: 0.0,
        right: 50.0,
        bottom: 60.0,
    };
    Scene {
        width: 600,
        height: 300,
        desired_key: [50., 60.],
        keys: keys
            .iter()
            .enumerate()
            .map(|(i, &(code, label))| Key {
                code,
                label: label.into(),
                hint: String::new(),
                icon: String::new(),
                bounds: Bounds {
                    touch: Rect {
                        left: i as f32 * 50.,
                        right: (i + 1) as f32 * 50.,
                        ..rect
                    },
                    visible: rect,
                },
                styles: Default::default(),
                hints: Default::default(),
                enabled: true,
            })
            .collect(),
        ..Default::default()
    }
}

fn letters() -> Scene {
    scene(&[
        (SHIFT, ""),
        (113, "q"),
        (119, "w"),
        (DELETE, ""),
        (VIEW_SYMBOLS, ""),
    ])
}

/// The scene's nodes, each with `HOLD`.
fn nodes(s: &Scene) -> Vec<(Node, i64)> {
    let semantics = Semantics::default();
    semantics
        .snapshot(s, "unshifted")
        .into_iter()
        .map(|n| (n, HOLD))
        .collect()
}

fn wires(nodes: &[(Node, i64)]) -> Vec<String> {
    nodes.iter().map(|(n, hold)| wire(n, *hold)).collect()
}

/// The JSON of the node `id` among `nodes`.
fn wire_of(nodes: &[(Node, i64)], id: i32) -> String {
    let (n, hold) = nodes.iter().find(|(n, _)| n.id == id).unwrap();
    wire(n, *hold)
}

/// A tree Android holds: sent whole, at the generation returned.
fn sent(s: &Scene) -> (Sent, i64) {
    let mut sent = Sent::default();
    let generation = sent.changes(0, nodes(s)).generation;
    (sent, generation)
}

/// What a refresh from generation `held` sends: whether it replaces, and the nodes. Its own
/// generation only has to be newer than `held`, because one count serves every session in the
/// process and these tests run at once.
fn after(changes: Changes, held: i64) -> (bool, Vec<String>) {
    assert!(
        changes.generation > held,
        "a refresh names a newer generation"
    );
    (changes.replace, changes.nodes)
}

#[test]
fn the_first_refresh_sends_the_whole_tree() {
    let all = nodes(&letters());
    let changes = Sent::default().changes(0, all.clone());
    // Android holds nothing yet, so every node is new to it.
    assert_eq!(after(changes, 0), (true, wires(&all)));
}

#[test]
fn an_unchanged_scene_sends_no_node() {
    let s = letters();
    let (mut sent, generation) = sent(&s);
    // Nothing changed since the tree Android holds, so nothing is sent but the next generation.
    assert_eq!(
        after(sent.changes(generation, nodes(&s)), generation),
        (false, Vec::new())
    );
}

#[test]
fn a_generation_another_session_issued_gets_the_whole_tree() {
    let s = letters();
    let (_, theirs) = sent(&s);
    let (mut ours, _) = sent(&s);
    let all = nodes(&s);
    // A provider that outlived its session names a generation the old session issued. No other
    // session issues it, so a diff never follows a tree Android does not hold.
    assert_eq!(
        after(ours.changes(theirs, all.clone()), theirs),
        (true, wires(&all))
    );
}

#[test]
fn one_relabelled_key_sends_that_node_alone() {
    let mut s = letters();
    let (mut sent, generation) = sent(&s);
    s.keys[1].label = "Q".into();
    let after = nodes(&s);
    let changes = sent.changes(generation, after.clone());
    // Key ids are scene slots plus one, so slot 1's new label is node 2's, and only node 2's.
    assert!(!changes.replace);
    assert_eq!(changes.nodes, vec![wire_of(&after, 2)]);
}

#[test]
fn a_pressed_key_sends_that_node_alone_and_its_release_the_same_node() {
    let mut s = letters();
    let (mut sent, generation) = sent(&s);
    s.pressed = vec![2];
    let down = nodes(&s);
    let pressed = sent.changes(generation, down.clone());
    // Pressing slot 2 changes node 3's pressed state; letting go changes it back.
    assert_eq!(pressed.nodes, vec![wire_of(&down, 3)]);
    s.pressed.clear();
    let up = nodes(&s);
    let released = sent.changes(pressed.generation, up.clone());
    assert_eq!(
        (released.replace, released.nodes),
        (false, vec![wire_of(&up, 3)])
    );
}

#[test]
fn a_new_hold_delay_alone_sends_the_node() {
    let s = letters();
    let (mut sent, generation) = sent(&s);
    let mut after = nodes(&s);
    after[0].1 = HOLD * 2;
    let id = after[0].0.id;
    // The node is unchanged but its long-press delay, which Android reads from the same JSON.
    let changes = sent.changes(generation, after.clone());
    assert_eq!(
        (changes.replace, changes.nodes),
        (false, vec![wire_of(&after, id)])
    );
}

#[test]
fn a_layout_swap_replaces_the_whole_tree() {
    let (mut sent, generation) = sent(&letters());
    let symbols = nodes(&scene(&[
        (VIEW_CHARACTERS, ""),
        (49, "1"),
        (50, "2"),
        (51, "3"),
        (DELETE, ""),
        (ENTER, ""),
    ]));
    // Six keys where there were five: the ids changed, so Android drops its tree for this one.
    assert_eq!(
        after(sent.changes(generation, symbols.clone()), generation),
        (true, wires(&symbols))
    );
}

#[test]
fn a_repeated_id_replaces_the_whole_tree() {
    let with_twin = || {
        let mut all = nodes(&letters());
        all[2].0.id = all[1].0.id;
        all
    };
    let mut sent = Sent::default();
    let generation = sent.changes(0, with_twin()).generation;
    let mut relabelled = with_twin();
    relabelled[1].0.label = "Q".into();
    // Android keeps the second node of the id, so the first one's change alone would leave it
    // holding the unchanged twin: it gets the whole tree.
    assert_eq!(
        after(sent.changes(generation, relabelled.clone()), generation),
        (true, wires(&relabelled))
    );
}

#[test]
fn a_generation_android_does_not_hold_gets_the_whole_tree() {
    let mut s = letters();
    let (mut sent, first) = sent(&s);
    s.pressed = vec![1];
    let second = sent.changes(first, nodes(&s)).generation;
    s.pressed.clear();
    let all = nodes(&s);
    // Android never applied the second generation (it still names the first), so a diff from the
    // second would leave it wrong: it gets the whole tree.
    assert_eq!(
        after(sent.changes(first, all.clone()), second),
        (true, wires(&all))
    );
}

#[test]
fn the_json_carries_the_changes_and_whether_a_popup_holds_focus() {
    let all = nodes(&letters());
    let changes = Changes {
        generation: 7,
        replace: false,
        nodes: wires(&all[..2]),
    };
    let json: serde_json::Value = serde_json::from_str(&changes.json(true)).unwrap();
    // The sent nodes go as they are. The mode and Shift are no longer sent beside them: the
    // keyboard's status node says them.
    assert_eq!(json["generation"], 7);
    assert_eq!(json["replace"], false);
    assert_eq!(json["nodes"].as_array().unwrap().len(), 2);
    assert_eq!(json["nodes"][1]["id"], all[1].0.id);
    assert_eq!(json["popup"], true);
    assert_eq!(json.as_object().unwrap().len(), 4);
}

#[test]
fn only_a_live_region_carries_live_and_its_count() {
    let (key, _) = nodes(&letters()).remove(0);
    let plain: serde_json::Value = serde_json::from_str(&wire(&key, HOLD)).unwrap();
    assert!(plain.get("live").is_none() && plain.get("said").is_none());
    let mut live = key.clone();
    live.live = Some(3);
    let live: serde_json::Value = serde_json::from_str(&wire(&live, HOLD)).unwrap();
    assert_eq!(live["live"], true);
    assert_eq!(live["said"], 3);
}
