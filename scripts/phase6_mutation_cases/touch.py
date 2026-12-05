"""The keyboard's touch handling in the native renderer (RendererTouchMatchTest): the cases the
frozen Compose controller, ReferenceRendererTouch with its swipe, velocity and model files, caught.
Swipes on letters, delete, space and shift, the pointers it takes, its glide handoff, and the
velocity a lift reports."""
SWIPE = 'lib/rust/crates/render/src/keyboard_swipe.rs'
TOUCH = 'lib/rust/crates/render/src/keyboard_touch.rs'
GLIDE = 'lib/rust/crates/render/src/glide_touch.rs'
VELOCITY = 'lib/rust/crates/render/src/velocity.rs'
MODULE = ':app'
TARGETS = {
    'touch': ['*RendererTouchMatchTest'],
}
CASES = [
    # Swipes: which preference a letter swipe reads, and delete, space and shift swipes.
    ('swipe-up-reads-swipe-down', SWIPE, 'Direction::Up => PREF_SWIPE_UP,', 'Direction::Up => PREF_SWIPE_DOWN,',
     'touch'),
    ('letter-swipe-after-a-move', SWIPE, '&& !p.moved && up =>', '&& up =>', 'touch'),
    ('delete-selects-one-more-character', SWIPE, 's.abs_x.wrapping_neg().wrapping_sub(1)', 's.abs_x.wrapping_neg()',
     'touch'),
    ('delete-word-steps', SWIPE, '(s.abs_x.wrapping_neg() / 2).wrapping_sub(1)',
     '(s.abs_x.wrapping_neg() / 3).wrapping_sub(1)', 'touch'),
    ('delete-select-ignores-shift', SWIPE, '            i32::from(shift),\n', '            0,\n', 'touch'),
    ('space-up-threshold', SWIPE, 'if up && s.abs_y < -6 {', 'if up && s.abs_y < -5 {', 'touch'),
    ('space-cursor-counts-the-first-step', SWIPE, 's.rel_x.wrapping_abs().wrapping_sub(i32::from(!p.moved))',
     's.rel_x.wrapping_abs()', 'touch'),
    ('space-mass-begins-every-step', SWIPE, 'if !p.mass {\n                    p.mass = true;',
     'if true {\n                    p.mass = true;', 'touch'),
    ('shift-swipe-cancels-space', SWIPE, 'out.push(Action(KEY_CANCEL_CODE, SHIFT, p.id));',
     'out.push(Action(KEY_CANCEL_CODE, SPACE, p.id));', 'touch'),
    # Pointers: how many it takes, and when a move cancels the key.
    ('three-pointers', TOUCH, 'if self.pointers.len() < 4 && y >= scene.strip {',
     'if self.pointers.len() < 3 && y >= scene.strip {', 'touch'),
    ('a-moved-pointer-keeps-its-key', TOUCH, 'if handled || p.moved {', 'if handled {', 'touch'),
    # The glide handoff: when it leaves the keyboard, its clock and where its points are.
    ('glide-cancels-outside-on-pointer-up-only', GLIDE, '&& matches!(event.action, 1 | 2 | 6)',
     '&& matches!(event.action, 1 | 6)', 'touch'),
    ('glide-clock-in-microseconds', GLIDE, 'event.times.last().copied().unwrap_or(0) / 1_000_000,',
     'event.times.last().copied().unwrap_or(0) / 1_000,', 'touch'),
    ('glide-down-above-the-strip', GLIDE, 'points.extend([x, y - scene.strip]);', 'points.extend([x, y]);', 'touch'),
    # Velocity: how many samples and how long it keeps, and when a lift has stopped.
    ('velocity-ten-samples', VELOCITY, 'while trace.len() > 20 ||', 'while trace.len() > 10 ||', 'touch'),
    ('velocity-half-the-horizon', VELOCITY, 'now - p.0 > 100_000_000', 'now - p.0 > 50_000_000', 'touch'),
    ('velocity-stops-later', VELOCITY, 'if event.times.last().copied().unwrap_or(0) - self.last > 40_000_000 {',
     'if event.times.last().copied().unwrap_or(0) - self.last > 80_000_000 {', 'touch'),
]
