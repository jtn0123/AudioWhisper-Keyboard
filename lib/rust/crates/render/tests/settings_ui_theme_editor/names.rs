//! Every control the property editor shows has a name, the node's text TalkBack reads: across
//! every property a key rule's Add lists and every encoder each offers, so each kind of value
//! row is reached; and the value's dropdown, colour and field by name, with a static colour
//! picked too, when its dropdown shows the swatch (E114).
use super::{common::*, props::*};
use render::settings_ui::{
    App, catalogue::theme_editor::Part, theme_editor::property_paint::VALUE,
};
use render::text::Text;

/// The property editor's controls with no name, as `name / encoder: id role`.
fn unnamed(a: &App, at: &str) -> Vec<String> {
    let blank = a.controls.iter().filter(|c| c.label.trim().is_empty());
    blank
        .map(|c| format!("{at}: {} {}", c.id, c.role))
        .collect()
}
/// Each of `name`'s encoders chosen in turn: the unnamed controls each shows.
fn swept(a: &mut App, text: &mut Text, name: &str) -> Vec<String> {
    pick(a, text, Part::PropName, name);
    let encoders = listed(a, text, Part::PropEncoder);
    let mut out = vec![];
    for encoder in encoders.iter().skip(1) {
        pick(a, text, Part::PropEncoder, encoder);
        out.extend(unnamed(a, &format!("{name} / {encoder}")));
    }
    out
}

#[test]
fn every_value_row_and_the_rest_of_the_editor_is_named() {
    let (mut a, mut text) = named_app();
    add_to(&mut a, &mut text, 3);
    let mut missing = unnamed(&a, "nothing chosen");
    let names = listed(&mut a, &mut text, Part::PropName);
    assert!(names.len() > 20, "{} names", names.len());
    for name in names.iter().skip(1) {
        missing.extend(swept(&mut a, &mut text, name));
    }
    assert_eq!(missing, Vec::<String>::new());
}

#[test]
fn the_value_dropdowns_and_field_are_named_value_and_the_search_line_by_its_hint() {
    let (mut a, mut text) = named_app();
    add_to(&mut a, &mut text, 3);
    let search = control(&a, part_id(&a, Part::PropSearch)).unwrap();
    let hint = "settings__theme_editor__property_search";
    assert_eq!((search.label.as_str(), search.role), (hint, "edit"));
    choose(&mut a, &mut text, "Foreground", "Variable");
    let list = control(&a, part_id(&a, Part::PropValue)).unwrap();
    assert_eq!((list.label.as_str(), list.role), (VALUE, "button"));
    choose(&mut a, &mut text, "Foreground", "Solid color");
    let colour = control(&a, part_id(&a, Part::PropValue)).unwrap();
    assert_eq!((colour.label.as_str(), colour.role), (VALUE, "button"));
    pick_color(&mut a, &mut text, "#0c2238");
    let swatched = control(&a, part_id(&a, Part::PropValue)).unwrap();
    assert_eq!(swatched.label, VALUE);
    choose(&mut a, &mut text, "Border width", "Size (dp)");
    let size = control(&a, part_id(&a, Part::PropValue)).unwrap();
    assert_eq!((size.label.as_str(), size.role), (VALUE, "edit"));
    // The encoder's dropdown keeps the title it shows over the value.
    let encoder = control(&a, part_id(&a, Part::PropEncoder)).unwrap();
    assert_eq!(encoder.label, "settings__theme_editor__property_value");
}
