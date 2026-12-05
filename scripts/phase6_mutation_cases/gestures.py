"""The swipe and glide-start detectors (GesturesMatchTest): the cases the frozen Kotlin detectors,
ReferenceSwipeGesture and ReferenceGlideTypingGesture, caught. Thresholds and units, a swipe's
direction and its relative steps, which pointer a down takes, and when a glide is decided."""
SWIPE = 'lib/rust/crates/gestures/src/swipe.rs'
GLIDE = 'lib/rust/crates/gestures/src/glide_start.rs'
MODULE = ':app'
TARGETS = {
    'gestures': ['*GesturesMatchTest'],
}
CASES = [
    # Swipes: when a move is a step, how far a unit is, and which way it went.
    ('swipe-move-unit-width', SWIPE, 'let unit_width = threshold_width / 4.0;\n        if !(always',
     'let unit_width = threshold_width / 3.0;\n        if !(always', 'gestures'),
    ('swipe-up-unit-width', SWIPE, 'let unit_width = threshold_width / 4.0;\n        if !((abs_diff_x',
     'let unit_width = threshold_width / 5.0;\n        if !((abs_diff_x', 'gestures'),
    ('swipe-move-needs-a-whole-threshold', SWIPE, '|| rel_diff_x.abs() as f64 > threshold_width / 2.0',
     '|| rel_diff_x.abs() as f64 > threshold_width', 'gestures'),
    ('swipe-relative-from-the-first-point', SWIPE, 'let rel_x = abs_x.wrapping_sub(pointer.abs_x);',
     'let rel_x = abs_x;', 'gestures'),
    ('swipe-move-keeps-its-last-x', SWIPE, '        pointer.last_x = current_x;\n', '', 'gestures'),
    ('swipe-up-on-distance-or-speed', SWIPE, '            && (velocity_x.abs() as f64 > threshold_speed',
     '            || (velocity_x.abs() as f64 > threshold_speed', 'gestures'),
    ('swipe-up-direction-flipped', SWIPE, 'let direction = direction(abs_diff_x as f64, abs_diff_y as f64);',
     'let direction = direction(abs_diff_x as f64, -abs_diff_y as f64);', 'gestures'),
    ('swipe-sector-bounds-open-below', SWIPE, 'if diff_angle >= low && diff_angle < high {',
     'if diff_angle > low && diff_angle <= high {', 'gestures'),
    ('swipe-angle-not-wrapped', SWIPE, '(to_degrees(atan2(diff_y, diff_x)) + 360.0) % 360.0',
     'to_degrees(atan2(diff_y, diff_x)).abs()', 'gestures'),
    ('swipe-density-ignored', SWIPE, 'fn dp(px: f32, density: f32) -> f32 {\n    px / density',
     'fn dp(px: f32, _density: f32) -> f32 {\n    px', 'gestures'),
    ('swipe-down-takes-pointer-zero', SWIPE, '.find(|pointer| pointer.id < 0)', '.find(|pointer| pointer.id <= 0)',
     'gestures'),
    # Glides: how long and how fast before a decision, which keys never glide, and what is emitted.
    ('glide-detect-time', GLIDE, 'pub const MAX_DETECT_TIME: i64 = 500;', 'pub const MAX_DETECT_TIME: i64 = 400;',
     'gestures'),
    ('glide-velocity-threshold', GLIDE, 'pub const VELOCITY_THRESHOLD: f64 = 0.10;',
     'pub const VELOCITY_THRESHOLD: f64 = 0.20;', 'gestures'),
    ('glide-from-a-swipe-key', GLIDE, '                    && !swipe_key\n', '', 'gestures'),
    ('glide-distance-in-pixels', GLIDE, 'let dist = distance(self.first, point) / density;',
     'let dist = distance(self.first, point);', 'gestures'),
    ('glide-time-from-zero', GLIDE, 'now.wrapping_sub(self.start_time).wrapping_add(1)',
     'now.wrapping_sub(self.start_time).wrapping_add(2)', 'gestures'),
    ('glide-emits-from-the-next-point', GLIDE, 'emit_from = Some(self.count - 1);', 'emit_from = Some(self.count);',
     'gestures'),
    ('glide-pointer-down-restarts', GLIDE, 'first: action == action::DOWN,', 'first: true,', 'gestures'),
    ('glide-cancel-never-cancels', GLIDE, 'outcome.cancelled = self.decision == Some(true);',
     'outcome.cancelled = false;', 'gestures'),
]
