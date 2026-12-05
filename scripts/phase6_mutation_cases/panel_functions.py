"""The other frozen rules in lib/rust's Match tests: the cases the private `reference` functions of
ClipboardDialogMatchTest, ClipboardMenuMatchTest, ClipboardPresentationMatchTest,
ClipboardTouchMatchTest, DictationPreviewMatchTest and ExtractChromeMatchTest, and the rules written
inline in PanelPresentationMatchTest's overflow test and SubtypeMatchTest's sheet test, caught."""
CRATES = 'lib/rust/crates/'
RENDER = CRATES + 'render/src/'
DIALOG, CLIPBOARD, PANELS = RENDER + 'clipboard_dialog.rs', RENDER + 'clipboard_panel.rs', RENDER + 'panels.rs'
DECORATIONS, EXTRACT = RENDER + 'ime_decorations.rs', RENDER + 'extract_chrome.rs'
ARRANGEMENT, GEOMETRY = RENDER + 'arrangement.rs', RENDER + 'panel_geometry.rs'
SUBTYPES, MODAL = RENDER + 'subtype_panel.rs', RENDER + 'modal_scene.rs'
MODULE = ':lib:rust'
TARGETS = {
    'dialog': ['*ClipboardDialogMatchTest'],
    'menu': ['*ClipboardMenuMatchTest'],
    'grid': ['*ClipboardPresentationMatchTest'],
    'touch': ['*ClipboardTouchMatchTest'],
    'ellipsis': ['*DictationPreviewMatchTest'],
    'extract': ['*ExtractChromeMatchTest'],
    'overflow': ['*PanelPresentationMatchTest.overflowCountAndHistoryMoveMenuMatchComposePrecedence'],
    'sheet': ['com.jtn0123.audiowhisper.rust.SubtypeMatchTest.sheetAndUnderlyingKeyboardRemainBottomAligned'],
}
CASES = [
    # The clear-all dialog's column and trailing buttons.
    ('dialog-wider-than-the-area', DIALOG, 'let width = width.min(area.width());', 'let width = width;', 'dialog'),
    ('row-as-tall-as-the-first-button', DIALOG, 'm.buttons[0][1].max(m.buttons[1][1])', 'm.buttons[0][1]', 'dialog'),
    ('dialog-top-aligned', DIALOG, 'area.top + (area.height() - height) / 2.0,', 'area.top,', 'dialog'),
    ('buttons-without-the-row-end-padding', DIALOG, 'inner.right - m.row[2] - m.buttons[0][0]',
     'inner.right - m.buttons[0][0]', 'dialog'),
    ('buttons-on-the-message', DIALOG, 'let y = message.bottom + m.row[1];', 'let y = message.bottom;', 'dialog'),
    # The clipboard menu's filters, popup and clear plans.
    ('locked-panel-acts', CLIPBOARD, '        if c.locked {\n            return vec![];\n        }\n', '', 'menu'),
    ('clear-under-a-modal', CLIPBOARD, '2 if c.enabled && !c.modal() && c.entries', '2 if c.enabled && c.entries',
     'menu'),
    ('filter-row-keeps-its-filters', CLIPBOARD, '                if !c.filter_row {\n                    c.filters = 0;\n'
     '                }\n', '', 'menu'),
    ('filter-keeps-the-scroll', CLIPBOARD, 'c.filters ^= 1 << index;\n                self.scroll = 0.0;',
     'c.filters ^= 1 << index;', 'menu'),
    ('pinned-entry-deleted-not-unpinned', CLIPBOARD, 'if op == 7 && c.entries[i].pinned {',
     'if op == 8 && c.entries[i].pinned {', 'menu'),
    ('clear-takes-the-pinned', CLIPBOARD, '.filter(|(_, e)| !e.pinned && c.visible(e))', '.filter(|(_, e)| c.visible(e))',
     'menu'),
    ('popup-past-the-entries', CLIPBOARD, '6 if c.enabled && index < c.entries.len() => {', '6 if c.enabled => {', 'menu'),
    ('dismiss-keeps-the-clear-dialog', CLIPBOARD, '            10 => {\n                c.popup = None;\n'
     '                c.clear = false;\n', '            10 => {\n                c.popup = None;\n', 'menu'),
    # The staggered grid's columns and lanes.
    ('columns-rounded', CLIPBOARD, '(width / (160.0 * density)).floor().max(1.0)',
     '(width / (160.0 * density)).round().max(1.0)', 'grid'),
    ('columns-150dp', CLIPBOARD, '(width / (160.0 * density))', '(width / (150.0 * density))', 'grid'),
    ('fixed-columns-ignored', CLIPBOARD, '    } else {\n        fixed.max(1)\n    }', '    } else {\n        1\n    }',
     'grid'),
    ('ties-to-the-last-lane', CLIPBOARD, 'a.total_cmp(b).then(ia.cmp(ib))', 'a.total_cmp(b).then(ib.cmp(ia))', 'grid'),
    # The clipboard's 48dp targets and their clips.
    ('clipboard-item-not-a-minimum', PANELS, '            Command::Clipboard(5, _) | Command::Clipboard(7..=9, _)\n'
     '        ) || header', '            Command::Clipboard(7..=9, _)\n        ) || header', 'touch'),
    ('header-sibling-never-clips', PANELS, 'if left > r.left {', 'if left > r.right {', 'touch'),
    ('item-below-never-clips', PANELS, 'if b.left < r.right && b.right > r.left && top > r.top {',
     'if b.left < r.right && b.right > r.left && top > r.bottom {', 'touch'),
    ('viewport-ignored', PANELS, 'crate::panel_layout::intersection(r, item.clip)', 'r', 'touch'),
    ('sibling-clips-at-its-own-left', PANELS,
     '(b.left + b.right) / 2.0 - (48.0 * self.density).max(b.width()) / 2.0;', 'b.left;', 'touch'),
    # The dictation preview's start ellipsis.
    ('exact-fit-ellipsized', DECORATIONS, 'if measure(text) <= width {', 'if measure(text) < width {', 'ellipsis'),
    ('ellipsis-in-a-sliver', DECORATIONS, '    if measure("…") > width {\n        return String::new();\n    }\n', '',
     'ellipsis'),
    ('newest-character-dropped', DECORATIONS, 'text.grapheme_indices(true).skip(1)', 'text.grapheme_indices(true).skip(2)',
     'ellipsis'),
    ('nothing-when-only-the-ellipsis-fits', DECORATIONS, '    }\n    "…".into()\n}', '    }\n    String::new()\n}',
     'ellipsis'),
    # The extract row's field and action.
    ('action-margins-halved', EXTRACT, 'button[0].min((width - 16.0 * density).max(0.0))',
     'button[0].min((width - 8.0 * density).max(0.0))', 'extract'),
    ('field-under-the-action', EXTRACT, 'rect(0.0, 0.0, (width - w - 16.0 * density).max(0.0), height)',
     'rect(0.0, 0.0, (width - w).max(0.0), height)', 'extract'),
    ('action-top-aligned', EXTRACT, 'rect(width - w - 8.0 * density, (height - h) / 2.0, w, h)',
     'rect(width - w - 8.0 * density, 0.0, w, h)', 'extract'),
    ('action-flush-right', EXTRACT, 'rect(width - w - 8.0 * density, (height - h) / 2.0, w, h)',
     'rect(width - w, (height - h) / 2.0, w, h)', 'extract'),
    # The quick actions' overflow and the emoji history's move menu.
    ('overflow-takes-every-action', ARRANGEMENT, '.saturating_sub(visible)\n            .min(self.dynamic.len() - 1);',
     '.saturating_sub(visible);', 'overflow'),
    ('overflow-one-short', ARRANGEMENT, '.saturating_sub(visible)\n', '.saturating_sub(visible + 1)\n', 'overflow'),
    ('pinned-strategy-moves-unpinned', GEOMETRY, '(pinned && pinned_strategy >= 2) || recent_strategy >= 2',
     'pinned_strategy >= 2 || recent_strategy >= 2', 'overflow'),
    ('recent-strategy-threshold', GEOMETRY, '(pinned && pinned_strategy >= 2) || recent_strategy >= 2',
     '(pinned && pinned_strategy >= 2) || recent_strategy >= 3', 'overflow'),
    # The subtype sheet and the keyboard under it.
    ('inset-ignored', SUBTYPES, '    (height - inset).max(0.0)', '    height.max(0.0)', 'sheet'),
    ('inset-counted-twice', SUBTYPES, '    (height - inset).max(0.0)', '    (height - 2.0 * inset).max(0.0)', 'sheet'),
    ('sheet-start-unclamped', SUBTYPES, '(height - header - row * count as f32).max(0.0)',
     '(height - header - row * count as f32)', 'sheet'),
    ('one-row-uncounted', SUBTYPES, 'row * count as f32', 'row * (count as f32 - 1.0)', 'sheet'),
    ('keyboard-offset-unclamped', MODAL, '(height - strip - keyboard).max(0.0)', '(height - strip - keyboard)', 'sheet'),
]
