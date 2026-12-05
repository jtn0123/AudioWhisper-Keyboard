"""Extended popups and popup sets (PopupMatchTest, RendererPopupMatchTest): the cases the frozen
Compose popup grid and popup set, ReferencePopupGrid and ReferencePopupSet, caught. The grid's
rows, anchor and bounds, which element a finger is over, finding an element by index, and the
order hints and accents take. The place a popup opens on is also asked directly, at both edges."""
GRID = 'lib/rust/crates/popup/src/grid.rs'
ORDER = 'lib/rust/crates/popup/src/order.rs'
MODULE = ':app'
TARGETS = {
    'popups': ['*PopupMatchTest', '*RendererPopupMatchTest'],
    # Alone, so the seeded test's abort under a wrong initial place cannot take its report with it.
    'opening': ['*PopupMatchTest.aPopupOpensOnThePlaceOverTheKeyAtEitherEdge'],
}
CASES = [
    # The grid: one row or two, where it anchors, its prioritized keys and its bounds.
    ('grid-anchors-left-of-a-third', GRID, 'let anchor_left = key.left < keyboard_width / 2.0;',
     'let anchor_left = key.left < keyboard_width / 3.0;', 'popups'),
    ('grid-one-row-up-to-four', GRID, '1..=5 => (0, n),', '1..=4 => (0, n),', 'popups'),
    ('grid-odd-rows-swapped', GRID, '_ if n % 2 == 1 => ((n - 1) / 2, (n + 1) / 2),',
     '_ if n % 2 == 1 => ((n + 1) / 2, (n - 1) / 2),', 'popups'),
    ('grid-even-offset', GRID, '(row0_count / 2) - 1', 'row0_count / 2', 'popups'),
    ('grid-space-strictly-more', GRID, 'if available_space >= offset as f32 * base.width() {',
     'if available_space > offset as f32 * base.width() {', 'popups'),
    ('grid-initial-index-right', GRID, '(row0_count - 1)\n            .wrapping_sub(anchor_offset)',
     'row0_count\n            .wrapping_sub(anchor_offset)', 'opening'),
    ('grid-second-prioritized-left', GRID,
     '} else if initial >= 1 {\n                set(initial - 1, SECOND_PRIORITIZED);',
     '} else if initial >= 2 {\n                set(initial - 1, SECOND_PRIORITIZED);', 'popups'),
    ('grid-third-prioritized-around', GRID,
     'set(initial + 1, SECOND_PRIORITIZED);\n                set(initial - 1, THIRD_PRIORITIZED);',
     'set(initial + 1, THIRD_PRIORITIZED);\n                set(initial - 1, SECOND_PRIORITIZED);', 'popups'),
    ('grid-two-row-height', GRID, 'base.height() * 0.4 * 2.0', 'base.height() * 0.5 * 2.0', 'popups'),
    # A finger over the grid: how far above and below it counts, and which element it is over.
    ('pointer-reaches-the-key-bottom', GRID, 'if y < -base_height || y > 0.9 * base_height {',
     'if y < -base_height || y > base_height {', 'popups'),
    ('pointer-right-row-one-left-of-the-key', GRID, 'row1.wrapping_sub(2).wrapping_add(k).wrapping_sub(ao)',
     'row1.wrapping_sub(1).wrapping_add(k).wrapping_sub(ao)', 'popups'),
    ('element-rows-forward', GRID, 'for (row, &size) in sizes.iter().enumerate().rev() {',
     'for (row, &size) in sizes.iter().enumerate() {', 'popups'),
    # Popup sets: the order each pair of hint modes gives, and what merging the hint popups adds.
    ('order-accent-then-hint', ORDER, '(AccentPriority, HintPriority) => keys(&[NumberHint, Main, SymbolHint]),',
     '(AccentPriority, HintPriority) => keys(&[Main, NumberHint, SymbolHint]),', 'popups'),
    ('order-both-hints-first', ORDER, '(HintPriority, HintPriority) => keys(&[SymbolHint, NumberHint, Main]),',
     '(HintPriority, HintPriority) => keys(&[NumberHint, SymbolHint, Main]),', 'popups'),
    ('order-always-merges-hint-popups', ORDER, 'if config.merge_hint_popups {\n            if symbols {',
     'if true {\n            if symbols {', 'popups'),
    ('order-own-popups-unmerged', ORDER, '            Other::Keys(Vec::new())\n        }\n    };',
     '            list\n        }\n    };', 'popups'),
    ('order-accent-keeps-the-first-relevant', ORDER, '(Key::Relevant(0), 1)', '(Key::Relevant(0), 0)', 'popups'),
    ('order-no-hints-no-others', ORDER, '            other: Other::Relevant,\n        }\n    }\n}',
     '            other: Other::Keys(Vec::new()),\n        }\n    }\n}', 'popups'),
]
