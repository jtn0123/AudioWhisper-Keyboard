"""Spoken labels (RendererAccessibilityMatchTest's label tests): the cases the frozen Compose and
LatinIME label rules, ReferenceAccessibilityLabels, caught. Shift states, named keys, symbols,
quick actions and their lit states, and the
delete-word, escape and domain keys no bundled layout carries, which a direct test asks about."""
LABELS = 'lib/rust/crates/render/src/accessibility_labels.rs'
MODULE = ':app'
TARGETS = {
    'labels': ['*RendererAccessibilityMatchTest.everyRetainedLayoutAndPopupLabelMatchesComposeAndLatinImeFallback',
               '*RendererAccessibilityMatchTest.everyComposeQuickActionAndLitStateAndInsertTextMatches',
               '*RendererAccessibilityMatchTest.deleteWordEscapeAndDomainKeysAreReadAsTheFrozenRulesReadThem'],
}
CASES = [
    # Keys: shift states and the keys read by name.
    ('automatic-shift-read-as-off', LABELS,
     '"shifted_manual" | "shifted_automatic" => self.get("access_shift_on", "Shift enabled"),',
     '"shifted_manual" => self.get("access_shift_on", "Shift enabled"),', 'labels'),
    ('enter-named-return-by-its-label', LABELS, 'ENTER if label.trim().is_empty() || label == "enter" =>',
     'ENTER if label.trim().is_empty() =>', 'labels'),
    ('delete-word-read-as-its-label', LABELS, 'DELETE | DELETE_WORD => ("access_delete", "Delete"),',
     'DELETE => ("access_delete", "Delete"),', 'labels'),
    ('cjk-space-read-as-its-label', LABELS, 'SPACE | CJK_SPACE => ("access_space", "Space"),',
     'SPACE => ("access_space", "Space"),', 'labels'),
    ('second-phone-layout-unnamed', LABELS, 'VIEW_PHONE | VIEW_PHONE2 => ("access_phone", "Phone"),',
     'VIEW_PHONE => ("access_phone", "Phone"),', 'labels'),
    ('escape-shortened', LABELS, 'ESCAPE => ("access_escape", "Escape"),', 'ESCAPE => ("access_escape", "Esc"),',
     'labels'),
    ('top-level-domain-read-as-an-action', LABELS,
     'if code < 0 && code != MULTIPLE_CODE_POINTS && code != URI_COMPONENT_TLD {',
     'if code < 0 && code != MULTIPLE_CODE_POINTS {', 'labels'),
    ('percent-renamed', LABELS, '"%" => "Percent",', '"%" => "Percent sign",', 'labels'),
    # Quick actions: their names and their lit states.
    ('stop-dictating-while-reading', LABELS, 'if code == VOICE_INPUT && lit == 1 {',
     'if code == VOICE_INPUT && lit != 0 {', 'labels'),
    ('stop-reading-while-dictating', LABELS, 'if code == READ_ALOUD && lit == 2 {',
     'if code == READ_ALOUD && lit >= 1 {', 'labels'),
    ('drag-marker-named', LABELS, 'DRAG_MARKER => return String::new(),', 'DRAG_MARKER => ("drag_marker", "Drag"),',
     'labels'),
    ('no-op-renamed', LABELS, 'NOOP => ("noop", "None"),', 'NOOP => ("noop", "No action"),', 'labels'),
]
