//! Scrolling: each axis alone and clamped at its ends, both scrolls kept across recreation,
//! and a reopened screen back at the left with nothing selected.
use super::common::*;

#[test]
fn each_axis_scrolls_alone_and_clamps_at_its_ends() {
    let (mut a, mut text) = screen();
    // Past the slop sideways first: the horizontal scroller owns the drag, by the over-slop.
    touch(&mut a, 0, FRAME, 100.0, 300.0);
    touch(&mut a, 2, 2 * FRAME, 91.0, 305.0);
    assert_eq!(a.project_licence.scroll_x, 1.0);
    touch(&mut a, 2, 3 * FRAME, 91.0, 200.0);
    assert_eq!(a.screen_scroll(), 0.0);
    for k in 4..40 {
        touch(&mut a, 2, k * FRAME, 91.0 - (k as f32) * 40.0, 200.0);
    }
    touch(&mut a, 1, 40 * FRAME, -1500.0, 200.0);
    a.scene(&mut text);
    assert_eq!(a.project_licence.scroll_x, a.project_licence.max_x);
    assert_eq!(a.screen_scroll(), 0.0);
    // Then a vertical drag far past the end: only the vertical scroll moves, and stops there.
    touch(&mut a, 0, 50 * FRAME, 100.0, 600.0);
    for k in 1..80 {
        touch(&mut a, 2, (50 + k) * FRAME, 100.0, 600.0 - k as f32 * 60.0);
    }
    touch(&mut a, 1, 130 * FRAME, 100.0, 600.0 - 79.0 * 60.0);
    let mut now = 130 * FRAME;
    while a.animating() && now < 400 * FRAME {
        now += FRAME;
        a.tick(now);
        a.scene(&mut text);
    }
    assert_eq!(a.screen_scroll(), a.max_scroll);
    assert_eq!(a.project_licence.scroll_x, a.project_licence.max_x);
    // And a horizontal fling back stops at the start.
    touch(&mut a, 0, 500 * FRAME, 20.0, 300.0);
    touch(&mut a, 2, 501 * FRAME, 120.0, 300.0);
    touch(&mut a, 2, 502 * FRAME, 220.0, 300.0);
    touch(&mut a, 1, 502 * FRAME, 220.0, 300.0);
    let mut now = 502 * FRAME;
    while a.animating() && now < 800 * FRAME {
        now += FRAME;
        a.tick(now);
        a.scene(&mut text);
    }
    assert_eq!(a.project_licence.scroll_x, 0.0);
    assert_eq!(a.screen_scroll(), a.max_scroll);
}

#[test]
fn a_saved_state_restores_both_scrolls_once_the_text_is_back() {
    let (mut a, mut text) = screen();
    a.set_scroll(500.0);
    a.accessibility_scroll(SCROLL_ID, true);
    a.scene(&mut text);
    let (vertical, horizontal) = (a.screen_scroll(), a.project_licence.scroll_x);
    assert!(vertical == 500.0 && horizontal > 0.0);
    let saved = a.project_saved();
    // Recreated: the stack and its scrolls come back before the asset does.
    let mut b = App {
        config: a.config,
        stack: a.stack.clone(),
        scrolls: a.scrolls.clone(),
        ..App::default()
    };
    b.project_restored(saved.parse().unwrap());
    b.scene(&mut text);
    assert!(b.effects.iter().any(|e| e[0] == effect::ASSET));
    b.set_asset(&[ASSET.into(), outcome::OK.into(), LICENCE.into()])
        .unwrap();
    b.scene(&mut text);
    assert_eq!(b.screen_scroll(), vertical);
    assert_eq!(b.project_licence.scroll_x, horizontal);
}

#[test]
fn reopening_the_screen_starts_at_the_left_with_nothing_selected() {
    let (mut a, mut text) = screen();
    a.accessibility_scroll(SCROLL_ID, true);
    selection_op(&mut a, &[selection::SELECT_ALL]).unwrap();
    a.back();
    a.navigate(ROUTE);
    a.scene(&mut text);
    assert_eq!(a.project_licence.scroll_x, 0.0);
    assert_eq!(a.project_licence.selection, None);
    // The text stays loaded: no second read.
    assert!(!a.effects.iter().any(|e| e[0] == effect::ASSET));
}
