"""The frozen functions in lib/rust's Match tests: the cases referenceTarget, referenceEditing,
referenceCells, referenceChoices, referencePhoneLabel and referenceSelection, each declared inside its
test, caught. The crates' own tests cover some of this code."""
CRATES = 'lib/rust/crates/'
PANELS, CHROME = CRATES + 'render/src/panels.rs', CRATES + 'awnative/src/render_chrome.rs'
EDITING, GEOMETRY = CRATES + 'render/src/editing.rs', CRATES + 'render/src/panel_geometry.rs'
CONTENT = CRATES + 'render/src/key_content.rs'
MODULE = ':lib:rust'
TARGETS = {
    'target': ['*ChromeMinimumTargetMatchTest'],
    'editing': ['*PanelPresentationMatchTest.editingHoldRepeatDeletionAndOverflowPolicy'],
    'cells': ['*PanelPresentationMatchTest.adaptiveEmojiOverflowAndEditorCells'],
    'choices': ['*PanelPresentationMatchTest.preferredToneAndVariants'],
    'phone': ['*RenderContentMatchTest'],
    'selection': ['*PanelSelectionMatchTest'],
}
CASES = [
    # The 48dp minimum target of the subtype header and the extract action.
    ('target-minimum-47dp', PANELS, 'let height = (48.0 * self.density).max(r.height());',
     'let height = (47.0 * self.density).max(r.height());', 'target'),
    ('subtype-header-not-a-minimum', PANELS, '|| item.element == "subtype-panel-header";', ';', 'target'),
    ('extract-action-not-a-minimum', PANELS, '|| item.element == "extracted-landscape-input-action"\n', '\n',
     'target'),
    ('header-not-clipped-by-the-rows', PANELS, '&& next.element == "subtype-panel-list-item")',
     '&& next.element == "subtype-panel-list-items")', 'target'),
    ('target-grown-from-the-top', PANELS, '                center.1 - height / 2.0,\n',
     '                r.top,\n', 'target'),
    ('header-flag-inverted', CHROME, 'let header = c[5] == 0.0;', 'let header = c[5] != 0.0;', 'target'),
    # The editing tiles' hold, repeat and close policy.
    ('undo-does-not-repeat', EDITING, '        codes::FORWARD_DELETE,\n        codes::UNDO,\n',
     '        codes::FORWARD_DELETE,\n', 'editing'),
    ('words-setting-ignored', EDITING, 'codes::DELETE if words => codes::DELETE_WORD,',
     'codes::DELETE if false => codes::DELETE_WORD,', 'editing'),
    ('word-repeat-four-times-slower', EDITING, '        5\n    } else {', '        4\n    } else {', 'editing'),
    ('shift-tile-held-as-a-letter', EDITING, 'codes::SPACE | codes::CJK_SPACE | codes::SHIFT => 2.5,',
     'codes::SPACE | codes::CJK_SPACE => 2.5,', 'editing'),
    ('language-switch-tile-held-as-a-letter', EDITING, 'codes::LANGUAGE_SWITCH => 2.0,',
     'codes::LANGUAGE_SWITCH => 1.0,', 'editing'),
    ('overflow-toggle-closes', EDITING, '        && code != codes::TOGGLE_ACTIONS_OVERFLOW\n', '', 'editing'),
    ('select-all-closes', EDITING, '\n        && code != codes::CLIPBOARD_SELECT_ALL\n}', '\n}', 'editing'),
    # The adaptive grid's cells.
    ('remainder-to-the-last-cells', GEOMETRY, 'usize::from(i < remainder)', 'usize::from(i >= count - remainder)',
     'cells'),
    ('remainder-dropped', GEOMETRY, 'let remainder = width % count;', 'let remainder = 0;', 'cells'),
    ('cells-advance-by-the-base', GEOMETRY, '            x += size;', '            x += base;', 'cells'),
    # The emoji's preferred tone and its variants.
    ('base-from-the-last-match', GEOMETRY, 'tones.iter().position(|t| *t == tone).unwrap_or(0)',
     'tones.iter().rposition(|t| *t == tone).unwrap_or(0)', 'choices'),
    ('base-defaults-to-the-last', GEOMETRY, 'tones.iter().position(|t| *t == tone).unwrap_or(0)',
     'tones.iter().position(|t| *t == tone).unwrap_or(tones.len().saturating_sub(1))', 'choices'),
    ('single-tone-has-a-variant', GEOMETRY, 'if tones.len() <= 1 {', 'if tones.len() < 1 {', 'choices'),
    ('matching-tones-kept', GEOMETRY, '.filter(|(_, t)| **t != tone)', '.filter(|(i, _)| *i != base(tones, tone))',
     'choices'),
    # The telephone pad's label placement.
    ('phone-bias-swapped', CONTENT, 'let bias = if hint { 0.75 } else { 0.25 };',
     'let bias = if hint { 0.25 } else { 0.75 };', 'phone'),
    ('phone-left-unrounded', CONTENT, '((area.width() - width) * bias).round()', '((area.width() - width) * bias)',
     'phone'),
    ('phone-top-floored', CONTENT, '((area.height() - height) * 0.5).round()',
     '((area.height() - height) * 0.5).floor()', 'phone'),
    ('second-phone-pad-moved', CONTENT, 'mode == "phone" && kind == "numeric"',
     'mode.starts_with("phone") && kind == "numeric"', 'phone'),
    ('every-phone-key-moved', CONTENT, 'mode == "phone" && kind == "numeric"', 'mode == "phone"', 'phone'),
    ('label-keeps-the-key-width', CONTENT, '        right: left + width,', '        right: area.right,', 'phone'),
    # Manual selection's toggle, collapse and arrow endpoints.
    ('collapse-ignores-manual', EDITING, 'if manual != 0 && start != 0 {', 'if start != 0 {', 'selection'),
    ('select-keeps-manual-on', EDITING, '            [\n                0,\n                start,',
     '            [\n                manual,\n                start,', 'selection'),
    ('empty-range-is-a-selection', EDITING, 'let selected = left >= 0 && right >= 0 && left != right;',
     'let selected = left >= 0 && right >= 0;', 'selection'),
    ('arrow-up-moves-the-end', EDITING, '            codes::ARROW_LEFT,\n            codes::ARROW_UP,\n',
     '            codes::ARROW_LEFT,\n', 'selection'),
    ('arrows-move-flags-over-a-selection', EDITING, '} else if manual != 0 && !selected {',
     '} else if manual != 0 {', 'selection'),
    ('select-turns-manual-on-only', EDITING, '[i32::from(manual == 0), start, end, -1]', '[1, start, end, -1]',
     'selection'),
]
