"""The semantic snapshot's hold clock (RendererHoldDelayMatchTest): the cases the frozen
referenceHoldDelay, declared inside that test, caught."""
CRATES = 'lib/rust/crates/'
NODE, BIND = CRATES + 'render/src/accessibility.rs', CRATES + 'awnative/src/render_accessibility.rs'
MODULE = ':app'
TARGETS = {
    'hold': ['*RendererHoldDelayMatchTest'],
}
CASES = [
    ('shift-held-as-a-letter', NODE, 'codes::SPACE | codes::CJK_SPACE | codes::SHIFT => 2.5,',
     'codes::SPACE | codes::CJK_SPACE => 2.5,', 'hold'),
    ('cjk-space-held-as-a-letter', NODE, 'codes::SPACE | codes::CJK_SPACE | codes::SHIFT => 2.5,',
     'codes::SPACE | codes::SHIFT => 2.5,', 'hold'),
    ('language-switch-held-as-space', NODE, 'codes::LANGUAGE_SWITCH => 2.0,', 'codes::LANGUAGE_SWITCH => 2.5,',
     'hold'),
    ('delay-rounded-not-truncated', NODE, '(base_millis as f32 * factor) as i64',
     '(base_millis as f32 * factor).round() as i64', 'hold'),
    ('delay-read-in-microseconds', BIND, 's.touch.long_press_delay / 1_000_000)',
     's.touch.long_press_delay / 1_000)', 'hold'),
]
