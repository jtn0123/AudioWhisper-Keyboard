//! TalkBack and the keyboard: the selection set and traversed at each granularity, the
//! horizontal scroller paged by its width, and keyboard focus reaching the text.
use super::common::*;

#[test]
fn talkback_sets_the_selection_and_traverses_by_each_granularity() {
    let (mut a, _) = screen();
    let apache = LICENCE.find("Apache").unwrap();
    let first_newline = LICENCE.find('\n').unwrap();
    assert_eq!(a.node_selection(TEXT_ID), (-1, -1));
    let node = a.text_node(TEXT_ID).unwrap();
    assert_eq!(node["granularities"], 31);
    assert!(a.text_node(SCROLL_ID).is_none());
    // Word by word from the start, then back.
    selection_op(&mut a, &[selection::TRAVERSE, "2", "1", "0"]).unwrap();
    assert_eq!(
        a.project_licence.traversed,
        Some([apache as i32, apache as i32 + 6, 2, 256])
    );
    selection_op(&mut a, &[selection::TRAVERSE, "2", "1", "0"]).unwrap();
    let license = apache as i32 + 7;
    assert_eq!(
        a.project_licence.traversed,
        Some([license, license + 7, 2, 256])
    );
    assert_eq!(
        a.node_selection(TEXT_ID),
        (license as i64 + 7, license as i64 + 7)
    );
    selection_op(&mut a, &[selection::TRAVERSE, "1", "0", "0"]).unwrap();
    assert_eq!(
        a.project_licence.traversed,
        Some([license + 6, license + 7, 1, 512])
    );
    // Extending from a cursor selects what it passes over.
    selection_op(
        &mut a,
        &[selection::SET, &apache.to_string(), &apache.to_string()],
    )
    .unwrap();
    selection_op(&mut a, &[selection::TRAVERSE, "2", "1", "1"]).unwrap();
    assert_eq!(
        a.node_selection(TEXT_ID),
        (apache as i64, apache as i64 + 6)
    );
    assert_eq!(selected(&a), Some("Apache"));
    // Lines include their newline; paragraphs pass over blank lines.
    selection_op(&mut a, &[selection::SET, "0", "0"]).unwrap();
    selection_op(&mut a, &[selection::TRAVERSE, "4", "1", "0"]).unwrap();
    assert_eq!(
        a.project_licence.traversed,
        Some([0, first_newline as i32 + 1, 4, 256])
    );
    let terms = LICENCE.find("   TERMS").unwrap();
    let blank = LICENCE.find("\n\n").unwrap();
    selection_op(
        &mut a,
        &[selection::SET, &blank.to_string(), &blank.to_string()],
    )
    .unwrap();
    selection_op(&mut a, &[selection::TRAVERSE, "8", "1", "0"]).unwrap();
    let end = terms + LICENCE[terms..].find('\n').unwrap();
    assert_eq!(
        a.project_licence.traversed,
        Some([terms as i32, end as i32, 8, 256])
    );
    // A page is the lines the viewport holds.
    selection_op(&mut a, &[selection::SET, "0", "0"]).unwrap();
    selection_op(&mut a, &[selection::TRAVERSE, "16", "1", "0"]).unwrap();
    let [_, to, ..] = a.project_licence.traversed.unwrap();
    let lines = LICENCE[..to as usize].matches('\n').count();
    assert!((30..70).contains(&lines), "{lines}");
    // At the end there is nothing more, so TalkBack moves on.
    let len = LICENCE.len().to_string();
    selection_op(&mut a, &[selection::SET, &len, &len]).unwrap();
    selection_op(&mut a, &[selection::TRAVERSE, "1", "1", "0"]).unwrap();
    assert_eq!(a.project_licence.traversed, None);
    // A negative selection clears; one past the end is refused.
    selection_op(&mut a, &[selection::SET, "-1", "-1"]).unwrap();
    assert_eq!(a.node_selection(TEXT_ID), (-1, -1));
    let past = (LICENCE.len() + 1).to_string();
    selection_op(&mut a, &[selection::SET, "0", &past]).unwrap();
    assert_eq!(a.project_licence.selection, None);
    assert!(selection_op(&mut a, &[selection::TRAVERSE, "3", "1", "0"]).is_err());
    assert!(selection_op(&mut a, &[selection::SET, "x", "1"]).is_err());
}

#[test]
fn talkback_pages_the_horizontal_scroller_by_its_width() {
    let (mut a, mut text) = screen();
    a.accessibility_scroll(SCROLL_ID, true);
    a.scene(&mut text);
    let max = a.project_licence.max_x;
    assert_eq!(a.project_licence.scroll_x, max.min(240.0));
    assert_eq!(a.screen_scroll(), 0.0);
    assert_eq!(a.node_can_scroll(SCROLL_ID), [true, max > 240.0]);
    a.accessibility_scroll(SCROLL_ID, false);
    assert_eq!(a.project_licence.scroll_x, 0.0);
}

#[test]
fn keyboard_focus_reaches_the_text() {
    let (mut a, _) = screen();
    a.focus_next(false);
    a.focus_next(false);
    assert_eq!(a.focus, TEXT_ID);
}
