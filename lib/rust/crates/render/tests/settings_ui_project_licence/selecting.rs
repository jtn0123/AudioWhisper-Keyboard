//! Selecting by touch: a long press takes a word, dragging extends by words, handles drag by
//! characters and scroll the text at the edges, Select all and Copy, and the toolbar's place.
use super::common::*;

#[test]
fn a_long_press_selects_the_word_under_the_finger_and_a_tap_clears_it() {
    let (mut a, mut text) = screen();
    let apache = LICENCE.find("Apache").unwrap();
    let (x, y) = inside(&a, apache, apache + 6);
    let now = hold(&mut a, &mut text, x, y);
    assert_eq!(selected(&a), Some("Apache"));
    assert!(a.effects.iter().any(|e| e[0] == effect::HAPTIC));
    // No toolbar while the finger is still down; it shows at the lift, with Select all.
    assert_eq!(a.text_toolbar(), None);
    touch(&mut a, 1, now, x, y);
    a.scene(&mut text);
    let bar = a.text_toolbar().unwrap();
    assert_eq!(bar[4], 1.0);
    assert!(
        bar[0] < x && bar[2] > x && bar[1] < y && bar[3] > y,
        "{bar:?}"
    );
    assert!(handle(&a, true).is_some() && handle(&a, false).is_some());
    // A quick tap anywhere on the text clears it.
    touch(&mut a, 0, now + 10 * FRAME, 50.0, 400.0);
    touch(&mut a, 1, now + 12 * FRAME, 50.0, 400.0);
    a.scene(&mut text);
    assert_eq!(selected(&a), None);
    assert_eq!(a.text_toolbar(), None);
    assert!(handle(&a, true).is_none());
}

#[test]
fn a_long_press_between_words_keeps_one_character() {
    let (mut a, mut text) = screen();
    // Line 1 starts with 33 spaces.
    let (x, y) = inside(&a, 10, 11);
    hold(&mut a, &mut text, x, y);
    assert_eq!(selected(&a).map(str::len), Some(1));
}

#[test]
fn dragging_after_a_long_press_extends_by_whole_words() {
    let (mut a, mut text) = screen();
    let start = LICENCE.find("Version").unwrap();
    let (x, y) = inside(&a, start, start + 7);
    let now = hold(&mut a, &mut text, x, y);
    let january = LICENCE.find("January").unwrap();
    let (jx, jy) = inside(&a, january + 1, january + 2);
    touch(&mut a, 2, now + FRAME, jx, jy);
    assert_eq!(selected(&a), Some("Version 2.0, January"));
    // Back before the pressed word: the selection runs from its end back to whole words.
    let apache = LICENCE.find("Apache").unwrap();
    let (ax, ay) = inside(&a, apache + 2, apache + 3);
    touch(&mut a, 2, now + 2 * FRAME, ax, ay);
    let (anchor, focus) = a.project_licence.selection.unwrap();
    assert_eq!((anchor, focus), (start + 7, apache));
}

#[test]
fn handles_drag_across_lines_by_characters_and_may_cross() {
    let (mut a, mut text) = screen();
    let word = LICENCE.find("Version").unwrap();
    let (x, y) = inside(&a, word, word + 7);
    let now = hold(&mut a, &mut text, x, y);
    touch(&mut a, 1, now, x, y);
    a.scene(&mut text);
    // The end handle down to the "TERMS" line, a character into it.
    let (hx, hy) = handle(&a, false).unwrap();
    let terms = LICENCE.find("TERMS").unwrap();
    let (tx, ty) = a.project_point(terms + 1).unwrap();
    let (ex, ey) = a.project_point(word + 7).unwrap();
    touch(&mut a, 0, now + 10 * FRAME, hx, hy);
    assert_eq!(a.text_toolbar(), None, "no toolbar while a handle drags");
    touch(&mut a, 2, now + 11 * FRAME, hx + tx - ex, hy + ty - ey);
    let (anchor, focus) = a.project_licence.selection.unwrap();
    assert_eq!((anchor, focus), (word, terms + 1));
    // Lit as Android lights it: the URL line and the blank line between run edge to edge.
    let rows: Vec<_> = a
        .project_boxes()
        .iter()
        .map(|r| (r.left, r.right))
        .collect();
    assert_eq!(
        rows[1..],
        [(rows[3].0, rows[0].1), (rows[3].0, rows[0].1), rows[3]]
    );
    // On up above the start: the ends cross, and the dragged end leads.
    let apache = LICENCE.find("Apache").unwrap();
    let (px, py) = a.project_point(apache).unwrap();
    touch(&mut a, 2, now + 12 * FRAME, hx + px - ex, hy + py - ey);
    assert_eq!(a.project_licence.selection, Some((word, apache)));
    touch(&mut a, 1, now + 13 * FRAME, hx + px - ex, hy + py - ey);
    a.scene(&mut text);
    assert!(a.text_toolbar().is_some());
}

#[test]
fn a_handle_held_at_an_edge_scrolls_the_text_and_follows_it() {
    let (mut a, mut text) = screen();
    let word = LICENCE.find("Apache").unwrap();
    let (x, y) = inside(&a, word, word + 6);
    let now = hold(&mut a, &mut text, x, y);
    touch(&mut a, 1, now, x, y);
    a.scene(&mut text);
    let (hx, hy) = handle(&a, false).unwrap();
    let t = now + 10 * FRAME;
    touch(&mut a, 0, t, hx, hy);
    // Held still deep in the bottom band: frames keep scrolling down and the end follows.
    touch(&mut a, 2, t + FRAME, hx, 636.0);
    a.scene(&mut text);
    assert!(a.animating());
    let (_, held) = a.project_licence.selection.unwrap();
    let mut now = t + FRAME;
    for _ in 0..60 {
        now += FRAME;
        a.tick(now);
        a.scene(&mut text);
    }
    let down = a.screen_scroll();
    assert!(down > 200.0, "{down}");
    // The end moved on with the text, a line for every line scrolled under the still finger.
    let (_, focus) = a.project_licence.selection.unwrap();
    let lines = LICENCE[held..focus].matches('\n').count();
    assert!(lines > 10, "lines {lines}");
    // Held at the right edge: the text scrolls sideways too, up to its end.
    touch(&mut a, 2, now + FRAME, 239.0, 300.0);
    for _ in 0..120 {
        now += FRAME;
        a.tick(now);
        a.scene(&mut text);
    }
    assert_eq!(a.project_licence.scroll_x, a.project_licence.max_x);
    // Away from the edges it stops, and no frames are asked for.
    touch(&mut a, 2, now + FRAME, 120.0, 300.0);
    let scroll = a.screen_scroll();
    a.tick(now + 2 * FRAME);
    a.scene(&mut text);
    assert_eq!(a.screen_scroll(), scroll);
    assert!(!a.animating());
    // Into the header above the viewport: it scrolls back up.
    touch(&mut a, 2, now + 3 * FRAME, 120.0, 40.0);
    a.tick(now + 4 * FRAME);
    a.tick(now + 5 * FRAME);
    assert!(a.screen_scroll() < scroll);
}

#[test]
fn select_all_and_copy_put_the_text_on_the_clipboard_and_clear() {
    let (mut a, mut text) = screen();
    selection_op(&mut a, &[selection::SELECT_ALL]).unwrap();
    a.scene(&mut text);
    assert_eq!(selected(&a), Some(LICENCE));
    // Everything is selected, so the toolbar offers no Select all.
    assert_eq!(a.text_toolbar().unwrap()[4], 0.0);
    selection_op(&mut a, &[selection::COPY]).unwrap();
    assert_eq!(
        a.effects,
        [vec![effect::CLIP.to_owned(), LICENCE.to_owned()]]
    );
    a.scene(&mut text);
    assert_eq!(a.project_licence.selection, None);
    assert_eq!(a.text_toolbar(), None);
    // Nothing selected copies nothing.
    a.effects.clear();
    selection_op(&mut a, &[selection::COPY]).unwrap();
    assert!(a.effects.is_empty());
    assert!(selection_op(&mut a, &["paste"]).is_err());
}

#[test]
fn a_word_copies_alone() {
    let (mut a, mut text) = screen();
    let word = LICENCE.find("Version").unwrap();
    let (x, y) = inside(&a, word, word + 7);
    let now = hold(&mut a, &mut text, x, y);
    touch(&mut a, 1, now, x, y);
    a.effects.clear();
    selection_op(&mut a, &[selection::COPY]).unwrap();
    assert_eq!(
        a.effects,
        [vec![effect::CLIP.to_owned(), "Version".to_owned()]]
    );
}

#[test]
fn handles_and_the_toolbar_hide_when_the_selection_scrolls_away() {
    let (mut a, mut text) = screen();
    let word = LICENCE.find("Apache").unwrap();
    selection_op(
        &mut a,
        &[selection::SET, &word.to_string(), &(word + 6).to_string()],
    )
    .unwrap();
    a.scene(&mut text);
    assert!(handle(&a, true).is_some() && a.text_toolbar().is_some());
    a.set_scroll(300.0);
    a.scene(&mut text);
    assert!(handle(&a, true).is_none() && handle(&a, false).is_none());
    assert_eq!(a.text_toolbar(), None);
    assert_eq!(selected(&a), Some("Apache"));
}
