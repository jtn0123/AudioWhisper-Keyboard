//! What the keyboard's status node says as its mode and Shift change: what LatinIME said, and
//! Gboard says under TalkBack 16 (docs/keyboard-state-announce.md).
use keys::Rect;
use render::{
    accessibility::Target,
    accessibility_labels::Labels,
    accessibility_status::{STATUS_ID, Status},
};

/// A status that has had its first look, at letters with Shift as `shift`.
fn seen(shift: &str) -> Status {
    let mut s = Status::default();
    s.observe(&Labels::default(), "characters", shift);
    s
}

/// What the status says after looking at letters with Shift as each of `shifts` in turn.
fn says(s: &mut Status, shifts: &[&str]) -> Vec<String> {
    shifts
        .iter()
        .map(|shift| {
            s.observe(&Labels::default(), "characters", shift);
            s.node(None).label
        })
        .collect()
}

#[test]
fn the_first_look_says_nothing_and_the_node_is_a_live_region_off_screen() {
    let s = seen("caps_lock");
    let n = s.node(Some(41));
    assert_eq!((n.id, n.role, n.label.as_str()), (STATUS_ID, "status", ""));
    assert_eq!(n.live, Some(0));
    assert_eq!(n.after, Some(41));
    assert_eq!(n.bounds, Rect::default());
    assert!(n.actions.is_empty());
    assert_eq!(n.target, Target::Status);
}

#[test]
fn shift_turned_on_locked_and_off_by_hand_is_said() {
    let mut s = seen("unshifted");
    let said = says(
        &mut s,
        &[
            "shifted_manual",
            "unshifted",
            "shifted_manual",
            "caps_lock",
            "unshifted",
            "caps_lock",
            "unshifted",
        ],
    );
    let on = "Shift enabled";
    let off = "Shift disabled";
    let locked = "Caps lock enabled";
    assert_eq!(said, [on, off, on, locked, off, locked, off]);
    assert_eq!(s.node(None).live, Some(7));
}

#[test]
fn an_automatic_shift_on_or_off_says_nothing() {
    let mut s = seen("unshifted");
    let said = says(
        &mut s,
        &["shifted_automatic", "unshifted", "shifted_automatic"],
    );
    assert_eq!(said, ["", "", ""]);
    assert_eq!(s.node(None).live, Some(0));
    // A manual Shift that the text turns automatic says nothing either.
    let said = says(&mut s, &["shifted_manual", "shifted_automatic"]);
    assert_eq!(said, ["Shift enabled", "Shift enabled"]);
    assert_eq!(s.node(None).live, Some(1));
}

#[test]
fn the_same_words_said_again_still_change_the_node() {
    let mut s = seen("unshifted");
    s.observe(&Labels::default(), "characters", "shifted_manual");
    let first = s.node(None);
    says(
        &mut s,
        &["shifted_automatic", "unshifted", "shifted_manual"],
    );
    let again = s.node(None);
    assert_eq!(
        (first.label.as_str(), again.label.as_str()),
        ("Shift enabled", "Shift enabled")
    );
    assert_ne!(first, again);
}

#[test]
fn a_new_mode_is_said_by_its_name_before_any_shift() {
    let mut s = seen("shifted_manual");
    let labels = Labels::default();
    let mut said = Vec::new();
    for (mode, shift) in [
        ("symbols", "unshifted"),
        ("symbols2", "unshifted"),
        ("numeric", "unshifted"),
        ("numeric_advanced", "shifted_manual"),
        ("phone", "shifted_manual"),
        ("characters", "unshifted"),
    ] {
        s.observe(&labels, mode, shift);
        said.push(s.node(None).label);
    }
    // numeric_advanced reads as Numeric, so only its Shift is news.
    let modes = [
        "Symbols",
        "More symbols",
        "Numeric",
        "Shift enabled",
        "Phone",
        "Letters",
    ];
    assert_eq!(said, modes);
}

#[test]
fn the_words_are_the_configured_ones() {
    let labels = Labels(
        [
            ("access_shift_off", "Umschalt aus"),
            ("access_shift_on", "Umschalt an"),
            ("access_symbols", "Symbole"),
        ]
        .map(|(k, v)| (k.to_string(), v.to_string()))
        .into(),
    );
    let mut s = Status::default();
    let mut said = Vec::new();
    for (mode, shift) in [
        ("characters", "unshifted"),
        ("characters", "shifted_manual"),
        ("characters", "unshifted"),
        ("symbols", "unshifted"),
    ] {
        s.observe(&labels, mode, shift);
        said.push(s.node(None).label);
    }
    assert_eq!(said, ["", "Umschalt an", "Umschalt aus", "Symbole"]);
}

#[test]
fn quiet_forgets_what_was_said_and_the_next_change_is_said() {
    let mut s = seen("unshifted");
    s.observe(&Labels::default(), "characters", "caps_lock");
    s.quiet();
    assert_eq!(s.node(None).label, "");
    assert_eq!(s.node(None).live, Some(1));
    s.observe(&Labels::default(), "characters", "unshifted");
    assert_eq!(s.node(None).label, "Shift disabled");
}
