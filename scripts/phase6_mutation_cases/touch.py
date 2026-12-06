"""The keyboard's touch handling in the native renderer (RendererTouchMatchTest): the cases the
frozen Compose controller, ReferenceRendererTouch with its swipe, velocity and model files, caught.
Swipes on letters, delete, space and shift, the pointers it takes, its glide handoff, and the
velocity a lift reports. A pointer keeps the codes of its keys across a scene update, asked
directly by the tests that put a letter where the pressed key was, run alone. A finger goes on
with its key when the keyboard object is replaced under it, if the new keyboard has that key
(docs/keyboard-replaced-touch.md), asked by the tests that replace it mid-gesture and the
matching of keys, run alone.

Left out as equivalent: letting a letter's swipe fire after a move. Only a pointer that went down
on a letter reaches the letter's arm, and none of its moves is handled (every other arm needs
another key's code or the lift), so `moved` is never set there."""
SWIPE = 'lib/rust/crates/render/src/keyboard_swipe.rs'
TOUCH = 'lib/rust/crates/render/src/keyboard_touch.rs'
GLIDE = 'lib/rust/crates/render/src/glide_touch.rs'
VELOCITY = 'lib/rust/crates/render/src/velocity.rs'
KEYBOARD = 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/RustKeyboard.kt'
MODULE = ':app'
TARGETS = {
    'touch': ['*RendererTouchMatchTest'],
    # The tests that put a letter where the pressed key was, mid-gesture.
    'update': ['*RendererTouchMatchTest.*AfterAnUpdate'],
    # The tests that replace the keyboard object mid-gesture, and the matching of its keys.
    'replaced': ['*RendererTouchMatchTest.*AReplacement', '*KeptKeysTest'],
}
CASES = [
    # Swipes: which preference a letter swipe reads, and delete, space and shift swipes.
    ('swipe-up-reads-swipe-down', SWIPE, 'Direction::Up => PREF_SWIPE_UP,', 'Direction::Up => PREF_SWIPE_DOWN,',
     'touch'),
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
    # A pointer's keys across a scene update: each read the key now at the index instead.
    ('swipe-reads-the-key-now-at-its-index', SWIPE, '    let Some(initial) = p.initial else {',
     '    let Some(initial) = p.active.and_then(|i| scene.keys.get(i)).map(|k| k.code) else {', 'update'),
    ('shift-swipe-reads-the-key-now-at-its-index', SWIPE, '    let active = p.active_code;',
     '    let active = p.active.and_then(|i| scene.keys.get(i)).map(|k| k.code);', 'update'),
    ('precise-swipe-reads-the-key-now-at-its-index', TOUCH, 'let code = p.initial.unwrap_or(0);',
     'let code = p.active.and_then(|k| scene.keys.get(k)).map_or(0, |k| k.code);', 'update'),
    ('deletes-by-the-key-now-at-its-index', TOUCH, '&& p.initial == Some(DELETE)',
     '&& p.active.and_then(|k| scene.keys.get(k)).is_some_and(|k| k.code == DELETE)', 'update'),
    ('holds-the-key-now-at-its-index', TOUCH, 'let plan = input::pointer::hold(\n            code,',
     'let plan = input::pointer::hold(\n            scene.keys[index].code,', 'update'),
    ('rolls-the-key-now-at-its-index', TOUCH,
     'if p.active_code\n                            .is_some_and(|code| input::pointer::rolls(code, still))',
     'if p.active\n                            .and_then(|k| scene.keys.get(k))\n'
     '                            .is_some_and(|k| input::pointer::rolls(k.code, still))', 'update'),
    ('lets-go-of-the-key-now-at-its-index', TOUCH, '&& let Some(code) = at_down.remove(&key)',
     '&& let Some(code) = scene.keys.get(key).map(|k| k.code)', 'update'),
    ('glide-reads-the-key-now-at-its-index', GLIDE, 'let initial = pointer.and_then(|p| p.initial);',
     'let initial = pointer.and_then(|p| p.active).and_then(|i| scene.keys.get(i)).map(|k| k.code);',
     'update'),
    # A replaced keyboard: which fingers go on, at which index, with which held codes, by which keys.
    ('replacement-cancels-every-finger', TOUCH, 'if p.active.is_some_and(|key| new(key).is_none()) {',
     'if p.active.is_some() {', 'replaced'),
    ('replacement-keeps-a-gone-finger', TOUCH, 'if p.active.is_some_and(|key| new(key).is_none()) {',
     'if p.active.is_some_and(|key| kept.get(key).is_none()) {', 'replaced'),
    ('replacement-keeps-the-old-index', TOUCH, 'p.active = p.active.and_then(new);',
     'p.active = p.active.and_then(Some);', 'replaced'),
    ('replacement-loses-the-held-codes', TOUCH, '.filter_map(|(key, code)| Some((new(key)?, code)))',
     '.filter_map(|(key, code)| Some((key, code)))', 'replaced'),
    ('kept-keys-by-computed-code', KEYBOARD, 'if (base != 0) base else computedData.code', 'computedData.code',
     'replaced'),
    ('kept-keys-last-first', KEYBOARD, 'free[old[it]]?.removeFirstOrNull()', 'free[old[it]]?.removeLastOrNull()',
     'replaced'),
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
