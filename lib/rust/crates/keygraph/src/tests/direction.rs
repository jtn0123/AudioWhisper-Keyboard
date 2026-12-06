//! Which way a keyboard's letters write (E98), and the key a direction selector computes.

use crate::facts::Facts;
use crate::{Files, Graph, Request};

use super::assets::{assets, compute, layout};

/// Arabic letters beh, teh and alef, and Hebrew alef and bet, as code points.
const ARABIC: [u32; 3] = [0x628, 0x62A, 0x627];
const HEBREW: [u32; 2] = [0x5D0, 0x5D1];
/// Latin q, w and e.
const LATIN: [u32; 3] = [0x71, 0x77, 0x65];

/// The `KeyboardState` bit of a right-to-left layout direction.
const RTL: u64 = 1 << 27;

/// The direction of a letters keyboard of one file whose rows are `rows`, each key typing its
/// code point.
fn letters(rows: &[&[u32]]) -> i32 {
    let key = |&code: &u32| {
        let label = char::from_u32(code).expect("a char").to_string();
        format!(
            r#"{{"code":{code},"label":{}}}"#,
            serde_json::Value::from(label)
        )
    };
    let rows: Vec<String> = rows
        .iter()
        .map(|row| format!("[{}]", row.iter().map(key).collect::<Vec<_>>().join(",")))
        .collect();
    let main = format!("[{}]", rows.join(","));
    Graph::build(&Request {
        layouts: Files {
            main: Some(&main),
            ..Files::default()
        },
        ..Request::default()
    })
    .letters()
}

#[test]
fn every_bundled_letters_layout_writes_left_to_right() {
    let modifier = layout("charactersMod", "default");
    let root = assets().join("org.florisboard.layouts/layouts/characters");
    let mut names = Vec::new();
    for file in std::fs::read_dir(root).expect("layouts") {
        let path = file.expect("a file").path();
        let main = std::fs::read_to_string(&path).expect("text");
        let graph = Graph::build(&Request {
            layouts: Files {
                main: Some(&main),
                modifier: Some(&modifier),
                ..Files::default()
            },
            ..Request::default()
        });
        let name = path
            .file_stem()
            .expect("a name")
            .to_string_lossy()
            .into_owned();
        assert_eq!(graph.letters(), 1, "{name}");
        names.push(name);
    }
    assert!(names.len() > 40, "{} layouts", names.len());
    // Its index entry says "rtl", but its letters are Latin and so is the text typed with them.
    assert!(names.iter().any(|name| name == "german2"));
}

#[test]
fn arabic_and_hebrew_letters_write_right_to_left() {
    assert_eq!(letters(&[&ARABIC, &[0x2C, 0x2E]]), -1);
    assert_eq!(letters(&[&HEBREW]), -1);
}

#[test]
fn digits_and_punctuation_have_no_direction() {
    assert_eq!(letters(&[&[0x31, 0x32, 0x33], &[0x2C, 0x2E, 0x28]]), 0);
    assert_eq!(letters(&[&[ARABIC[0], LATIN[0]]]), 0, "a tie");
}

#[test]
fn most_letters_decide_not_the_first() {
    assert_eq!(letters(&[&[LATIN[0], LATIN[1]], &ARABIC]), -1);
    assert_eq!(letters(&[&[ARABIC[0]], &LATIN]), 1);
}

#[test]
fn keys_after_an_empty_row_are_not_listed_and_do_not_count() {
    assert_eq!(letters(&[&[ARABIC[0]], &[], &LATIN]), -1);
    assert_eq!(letters(&[&[], &ARABIC]), 0);
}

/// The symbols keyboard's bracket keys, computed for `state`: each one's label and code.
fn brackets(state: u64) -> [(String, i32); 2] {
    let (main, modifier) = (
        layout("symbols", "western"),
        layout("symbolsMod", "default"),
    );
    let mut graph = Graph::build(&Request {
        mode: 2,
        layouts: Files {
            main: Some(&main),
            modifier: Some(&modifier),
            ..Files::default()
        },
        ..Request::default()
    });
    compute(
        &mut graph,
        &Facts {
            state,
            ..Facts::default()
        },
    );
    [7, 8].map(|at| {
        let key = &graph.keys()[at];
        let label = String::from_utf16_lossy(key.label.as_deref().unwrap_or_default());
        (label, key.data.code)
    })
}

#[test]
fn the_opening_bracket_key_types_what_a_paragraph_of_its_direction_shows_opening() {
    let shown = |label: &str, code| (label.to_owned(), code);
    assert_eq!(brackets(0), [shown("(", 0x28), shown(")", 0x29)]);
    // A right-to-left paragraph mirrors brackets: U+0029 draws as an opening one.
    assert_eq!(brackets(RTL), [shown("(", 0x29), shown(")", 0x28)]);
}
