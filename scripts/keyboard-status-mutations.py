"""Faults in what the keyboard says as its mode and Shift change (E99): Rust's status node, a live
region the provider sends a content change for whenever its label or its count changes. Each case
must trip a fresh assertion in a test target it names; the source is always restored. python3 -I.

    python3 -I scripts/keyboard-status-mutations.py build/keyboard-status/mutations [case ...]
    python3 -I scripts/keyboard-status-mutations.py --check     # only that every location is still there

Run with no other Cargo or Gradle operation in this checkout. The runner is a11y-refresh-mutations.py's:
a compilation failure never counts as caught.
"""
import importlib.util
import sys
from pathlib import Path

# Loading the runner and mutation_cases as modules would otherwise leave a __pycache__ in scripts/.
sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import mutation_cases

SPEC = importlib.util.spec_from_file_location('a11y_refresh_mutations', Path(__file__).parent / 'a11y-refresh-mutations.py')
RUNNER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RUNNER)

ROOT = RUNNER.ROOT
STATUS = ROOT / 'lib/rust/crates/render/src/accessibility_status.rs'
CHANGES = ROOT / 'lib/rust/crates/render/src/accessibility_changes.rs'
BRIDGE = ROOT / 'lib/rust/crates/awnative/src/render_accessibility.rs'
TREE = ROOT / 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/RendererSemanticTree.kt'
# The targets: the status's own tests, the wire's, and the JVM test of it across JNI into the tree.
SAYS, WIRE, HEARD = 'cargo:status', 'cargo:changes', 'jvm:status'
FIRST = ('let Some((was_mode, was_shift)) = self.seen.replace((mode.into(), shift.into())) else {\n'
         '            return;\n        };')
SAID = ('let said = if labels.mode(&was_mode) != labels.mode(mode) {\n            Some(labels.mode(mode))\n'
        '        } else {\n            shift_said(labels, &was_shift, shift)\n        };')
VISITED = 'return !live || (right > left && bottom > top)'
CASES = [
    # Rust: what is said, and when.
    ('first-look-said', STATUS, FIRST,
     'let (was_mode, was_shift) = self.seen.replace((mode.into(), shift.into())).unwrap_or_default();', [SAYS]),
    ('mode-compared-raw', STATUS, 'if labels.mode(&was_mode) != labels.mode(mode) {', 'if was_mode != mode {', [SAYS]),
    ('shift-said-before-mode', STATUS, SAID,
     'let said = shift_said(labels, &was_shift, shift)\n'
     '            .or_else(|| (labels.mode(&was_mode) != labels.mode(mode)).then(|| labels.mode(mode)));', [SAYS]),
    ('automatic-unshift-said', STATUS, '"unshifted" if was != "shifted_automatic" => {', '"unshifted" => {', [SAYS]),
    ('automatic-shift-said', STATUS, '"shifted_manual" | "caps_lock" =>',
     '"shifted_manual" | "caps_lock" | "shifted_automatic" =>', [SAYS]),
    ('same-words-same-node', STATUS, '            self.count += 1;\n', '', [SAYS]),
    ('quiet-keeps-the-words', STATUS, 'self.said.clear();', '', [SAYS]),
    ('status-has-a-place', STATUS, 'Rect::default(),',
     'Rect {\n                right: 1.0,\n                bottom: 1.0,\n                ..Rect::default()\n            },',
     [SAYS]),
    ('status-acts', STATUS, '        n.actions.clear();\n', '', [SAYS]),
    ('status-not-live', STATUS, '        n.live = Some(self.count);\n', '', [SAYS]),
    # Rust: the wire, and the bridge that adds the status to the keyboard's tree.
    ('live-not-sent', CHANGES, '        node["live"] = true.into();\n', '', [WIRE]),
    ('count-not-sent', CHANGES, 'node["said"] = said.into();', 'node["said"] = said.min(0).into();', [WIRE]),
    ('status-never-observed', BRIDGE, '            s.status.observe(&s.semantics.labels, &s.mode, &s.shift);\n', '',
     [HEARD]),
    ('new-provider-told-old-news', BRIDGE, 'if since == 0 {', 'if since == -1 {', [HEARD]),
    ('chrome-session-speaks', BRIDGE, 'if !s.scene.keys.is_empty() {', 'if true {', [HEARD]),
    ('status-read-first', BRIDGE, 'let last = nodes.last().map(|(n, _)| n.id);',
     'let last = nodes.first().map(|(n, _)| n.id);', [HEARD]),
    # Kotlin: which nodes TalkBack may move to.
    ('status-visited', TREE, VISITED, 'return true', [HEARD]),
    ('empty-nodes-never-visited', TREE, VISITED, 'return right > left && bottom > top', [HEARD]),
    ('live-nodes-never-visited', TREE, VISITED, 'return !live', [HEARD]),
]
JVM = {HEARD: ['*KeyboardStatusAnnouncementTest']}
CARGO = {SAYS: ['-p', 'render', '--test', 'accessibility_status'],
         WIRE: ['-p', 'render', '--test', 'accessibility_changes']}


def check_edits():
    return mutation_cases.rows(CASES)


if __name__ == '__main__':
    mutation_cases.check_flag()
    RUNNER.CASES, RUNNER.JVM, RUNNER.CARGO = CASES, JVM, CARGO
    RUNNER.main()
