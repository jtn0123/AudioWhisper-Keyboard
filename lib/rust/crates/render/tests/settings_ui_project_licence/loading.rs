//! The asset read once and drawn: the route and its error string, only the lines on screen
//! in the monospace face, and the error text when the read fails.
use super::common::*;
use render::settings_ui::catalogue;

#[test]
fn the_route_is_native_and_its_error_string_is_asked_for() {
    assert!(catalogue::native_routes().contains(&ROUTE));
    assert!(catalogue::native(ROUTE));
    assert!(App::string_keys().contains(&ERROR_KEY));
}

#[test]
fn the_screen_asks_kotlin_for_the_asset_once_and_draws_only_lines_on_screen() {
    let mut a = App {
        config: [240.0, 640.0, 1.0, 1.0],
        ..App::default()
    };
    a.navigate(ROUTE);
    let mut text = roboto();
    a.scene(&mut text);
    a.scene(&mut text);
    let asks: Vec<_> = a.effects.iter().filter(|e| e[0] == effect::ASSET).collect();
    assert_eq!(asks, [&vec![effect::ASSET.to_owned(), ASSET.to_owned()]]);
    assert!(!a.controls.iter().any(|c| c.id == TEXT_ID));
    a.set_asset(&[ASSET.into(), outcome::OK.into(), LICENCE.into()])
        .unwrap();
    let panel = a.scene(&mut text).panel.unwrap();
    let node = a.controls.iter().find(|c| c.id == TEXT_ID).unwrap();
    assert_eq!(node.label, LICENCE);
    assert_eq!(node.role, "selectable");
    let drawn: Vec<_> = panel
        .items
        .iter()
        .filter(|i| i.text.font == render::text::Font::Mono)
        .collect();
    let lines = LICENCE.lines().count();
    assert!(
        !drawn.is_empty() && drawn.len() < lines / 3,
        "{}",
        drawn.len()
    );
    assert_eq!(drawn[0].label, LICENCE.lines().next().unwrap());
    assert!(
        drawn
            .iter()
            .all(|i| i.text.size == 10.0 && i.text.weight == 400)
    );
    // The text is taller and wider than the viewport, so both axes scroll.
    assert!(a.max_scroll > 1000.0, "{}", a.max_scroll);
    assert!(
        a.project_licence.max_x > 50.0,
        "{}",
        a.project_licence.max_x
    );
    assert_eq!(a.node_can_scroll(SCROLL_ID), [false, true]);
    assert_eq!(a.node_can_scroll(4), [false, true]);
}

#[test]
fn a_failed_read_shows_the_error_string_and_bad_reports_are_refused() {
    let (mut a, mut text) = screen();
    a.set_asset(&[ASSET.into(), outcome::FAILED.into(), "boom".into()])
        .unwrap();
    a.scene(&mut text);
    let node = a.controls.iter().find(|c| c.id == TEXT_ID).unwrap();
    assert_eq!(
        node.label,
        "Error: Failed to load license text.\n-> Reason: boom"
    );
    // An exception without a message reads as an empty reason, as `it.message ?: ""` gives.
    a.set_asset(&[ASSET.into(), outcome::FAILED.into()])
        .unwrap();
    assert!(
        a.project_licence
            .text
            .as_deref()
            .unwrap()
            .ends_with("Reason: ")
    );
    assert!(
        a.set_asset(&["other.txt".into(), outcome::OK.into(), "x".into()])
            .is_err()
    );
    assert!(
        a.set_asset(&[ASSET.into(), "maybe".into(), "x".into()])
            .is_err()
    );
    assert!(a.set_asset(&[ASSET.into()]).is_err());
}
