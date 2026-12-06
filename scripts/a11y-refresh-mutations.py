"""Faults in the accessibility tree's refresh (E48): Rust sends only the nodes that changed since the
generation Android holds, and Kotlin applies them to a new tree; and in what the tree's edit nodes
announce as an EditText would (E100). Each case must trip a fresh assertion in a test target it names;
the source is always restored. python3 -I.

    python3 -I scripts/a11y-refresh-mutations.py build/a11y-refresh/mutations [case ...]
    python3 -I scripts/a11y-refresh-mutations.py --check     # only that every location is still there

Run with no other Cargo or Gradle operation in this checkout. A compilation failure never counts as
caught: a Rust target needs a "panicked at" line, a JVM target an assertion failure in a fresh report.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True  # importing mutation_cases would otherwise leave a __pycache__ in scripts/
sys.path.insert(0, str(Path(__file__).resolve().parent))
import mutation_cases

ROOT = Path(__file__).resolve().parent.parent
CHANGES = ROOT / 'lib/rust/crates/render/src/accessibility_changes.rs'
BRIDGE = ROOT / 'lib/rust/crates/awnative/src/render_accessibility.rs'
TREE = ROOT / 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/RendererSemanticTree.kt'
EDITS = ROOT / 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/RendererEditChanges.kt'
# The targets: the render crate's diff tests, and the JVM tests of the tree and of Rust across JNI.
DIFF, APPLY = 'cargo:changes', 'jvm:tree'
# What edit nodes announce: the planner's own tests, and the real settings screen's replies through the tree.
ANNOUNCE = 'jvm:edits'
EDITED = 'changed.flatMap { editChanges(it, nodes[it], next[it]) }'
REPLACE = 'let replace = since != self.generation || !same_ids || !distinct;'
REUSE = 'Some(e) if e.node == node && e.hold == hold => e.wire,'
NEXT = 'if (replace) LinkedHashMap() else LinkedHashMap(nodes)'
CASES = [
    # Rust: when Android gets the whole tree, and which nodes it gets otherwise.
    ('stale-generation-diffed', CHANGES, REPLACE, 'let replace = !same_ids || !distinct;', [DIFF]),
    ('ids-not-compared', CHANGES, REPLACE, 'let replace = since != self.generation || !distinct;', [DIFF]),
    ('repeated-ids-diffed', CHANGES, REPLACE, 'let replace = since != self.generation || !same_ids;', [DIFF]),
    ('unchanged-node-sent', CHANGES, REUSE,
     'Some(e) if e.node == node && e.hold == hold => {\n                    sent.push(e.wire.clone());\n'
     '                    e.wire\n                }', [DIFF]),
    ('changed-node-not-sent', CHANGES, 'if was.is_none_or(|e| e.wire != text) {', 'if was.is_none() {', [DIFF]),
    ('same-id-keeps-its-json', CHANGES, REUSE, 'Some(e) if e.node.id == node.id => e.wire,', [DIFF]),
    ('hold-delay-ignored', CHANGES, REUSE, 'Some(e) if e.node == node => e.wire,', [DIFF]),
    ('generation-not-advanced', CHANGES, '        self.generation = NEXT.fetch_add(1, Ordering::Relaxed);\n', '',
     [DIFF]),
    ('generation-per-session', CHANGES, 'self.generation = NEXT.fetch_add(1, Ordering::Relaxed);',
     'self.generation += 1;', [DIFF]),
    ('android-generation-ignored', BRIDGE, 'let changes = s.sent.changes(since, nodes);',
     'let changes = s.sent.changes(0, nodes);', [APPLY]),
    # Kotlin: a new tree each update, what a replace keeps, and which ids get an event.
    ('tree-changed-in-place', TREE, NEXT,
     'if (replace) LinkedHashMap() else nodes as LinkedHashMap<Int, JsonObject>', [APPLY]),
    ('replace-keeps-old-nodes', TREE, NEXT, 'LinkedHashMap(nodes)', [APPLY]),
    ('whole-tree-source-diffed', TREE, 'data["replace"]?.jsonPrimitive?.boolean ?: true',
     'data["replace"]?.jsonPrimitive?.boolean ?: false', [APPLY]),
    ('gone-node-no-event', TREE, 'val ids = if (replace) nodes.keys + next.keys else sent',
     'val ids = if (replace) next.keys else sent', [APPLY]),
    ('generation-not-kept', TREE, 'val generation = data["generation"]?.jsonPrimitive?.long ?: 0L',
     'val generation = 0L', [APPLY]),
    # Kotlin: what an edit node announces, as an EditText would (E100). The first is the code before the fix.
    ('tree-sends-no-edits', TREE, EDITED, 'emptyList()', [ANNOUNCE]),
    ('edits-compare-new-with-new', TREE, EDITED, 'changed.flatMap { editChanges(it, next[it], next[it]) }', [ANNOUNCE]),
    ('focus-gain-not-announced', EDITS, 'if (was?.inputFocused() != true) changes += EditChange.Focused(id)',
     'if (was == null) changes += EditChange.Focused(id)', [ANNOUNCE]),
    ('unfocused-field-announces', EDITS, 'if (new == null || !new.isEdit() || !new.inputFocused()) return emptyList()',
     'if (new == null || !new.isEdit()) return emptyList()', [ANNOUNCE]),
    ('text-change-not-sent', EDITS, '    if (before != after) changes += replaced(id, before, after)\n', '', [ANNOUNCE]),
    ('run-not-trimmed-at-end', EDITS,
     '    while (end < shorter - start && before[before.length - 1 - end] == after[after.length - 1 - end]) end++\n', '',
     [ANNOUNCE]),
    ('prefix-splits-surrogates', EDITS, '    if (start > 0 && Character.isHighSurrogate(before[start - 1])) start--\n', '',
     [ANNOUNCE]),
    ('suffix-splits-surrogates', EDITS, '    if (end > 0 && Character.isLowSurrogate(before[before.length - end])) end--\n', '',
     [ANNOUNCE]),
    ('selection-focus-end-ignored', EDITS, 'if (selection != was.int("anchor") to was.int("focus")) {',
     'if (selection.first != was.int("anchor")) {', [ANNOUNCE]),
    ('selection-counts-text-before', EDITS, 'EditChange.Selection(id, selection.first, selection.second, after.length)',
     'EditChange.Selection(id, selection.first, selection.second, before.length)', [ANNOUNCE]),
    ('text-printed', EDITS,
     '        override fun toString() = "Text(id=$id, from=$from, removed=$removed, added=$added, before=${before.length} units)"\n',
     '', [ANNOUNCE]),
]
JVM = {APPLY: ['*RendererSemanticTreeTest'], ANNOUNCE: ['*RendererEditChangesTest', '*SettingsEditAnnouncementTest']}
CARGO = {DIFF: ['-p', 'render', '--test', 'accessibility_changes']}
REPORTS = ROOT / 'app/build/test-results/testDebugUnitTest'


def env():
    e = dict(os.environ)
    e.setdefault('CARGO_BUILD_JOBS', '6')
    e.setdefault('ANDROID_HOME', str(Path.home() / 'Library/Android/sdk'))
    return e


def log_of(output, name, target):
    return output / (name + '.' + target.replace(':', '-') + '.log')


def compiled(log_path):
    """False when the build failed: a mutant that doesn't compile is no test's catch."""
    text = log_path.read_text(errors='replace')
    return not any(sign in text for sign in ('could not compile', '\ne: ', 'Compilation error'))


def rust(output, name, target):
    log_path = log_of(output, name, target)
    with log_path.open('wb') as log:
        result = subprocess.run(['cargo', 'test', '-q'] + CARGO[target], cwd=ROOT / 'lib/rust', stdout=log,
                                stderr=subprocess.STDOUT, env=env())
    text = log_path.read_text(errors='replace')
    return result.returncode, sum('panicked at' in line for line in text.splitlines())


def assertion(failure):
    kind = failure.attrib.get('type', '')
    return 'AssertionFailedError' in kind or kind == 'java.lang.AssertionError'


def jvm(output, name, target):
    started = time.time()
    command = ['./gradlew', '--stacktrace', ':app:testDebugUnitTest']
    for pattern in JVM[target]:
        command += ['--tests', pattern]
    with log_of(output, name, target).open('wb') as log:
        result = subprocess.run(command, cwd=ROOT, stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                                env=env())
    failures = 0
    for report in REPORTS.glob('TEST-*.xml'):
        if report.stat().st_mtime >= started:
            failures += sum(assertion(f) for f in ET.parse(report).getroot().iter('failure'))
    return result.returncode, failures


def run(output, name, target):
    return (rust if target.startswith('cargo:') else jvm)(output, name, target)


def check(cases):
    originals = {path: path.read_bytes() for _, path, _, _, _ in cases}
    for name, path, old, new, _ in cases:
        assert originals[path].decode().count(old) == 1, 'mutation location changed: ' + name
        assert old != new, 'mutation changes nothing: ' + name
    names = [case[0] for case in cases]
    assert len(names) == len(set(names)), 'case names repeat'
    return originals


def check_edits():
    return mutation_cases.rows(CASES)


def mutate(output, cases, originals):
    results = []
    for name, path, old, new, targets in cases:
        mutation_cases.write(path, originals[path].decode().replace(old, new))
        try:
            outcome = {}
            for target in targets:
                status, failures = run(output, name, target)
                outcome[target] = {'exit': status, 'assertion_failures': failures,
                                   'compiled': compiled(log_of(output, name, target))}
        finally:
            mutation_cases.write(path, originals[path])
        caught = [t for t, o in outcome.items() if o['exit'] != 0 and o['assertion_failures'] > 0]
        results.append({'mutation': name, 'file': str(path.relative_to(ROOT)), 'targets': outcome, 'caught_by': caught})
        (output / 'result.json').write_text(json.dumps({'mutations': results}, indent=2) + '\n')
        broken = [t for t, o in outcome.items() if not o['compiled']]
        missed = 'NOT CAUGHT' + (' (did not compile for ' + ', '.join(broken) + ')' if broken else '')
        print(name + ': ' + ('caught by ' + ', '.join(caught) if caught else missed), flush=True)
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('cases', nargs='*', help='case names to run (default: all)')
    args = parser.parse_args()
    unknown = set(args.cases) - {case[0] for case in CASES}
    assert not unknown, f'unknown cases: {sorted(unknown)}'
    cases = [case for case in CASES if not args.cases or case[0] in args.cases]
    originals = check(cases)
    output = ROOT / args.output
    output.mkdir(parents=True, exist_ok=False)
    try:
        results = mutate(output, cases, originals)
    finally:
        for path, original in originals.items():
            mutation_cases.write(path, original)
    restored = {}
    for target in sorted({t for case in cases for t in case[4]}):
        status, failures = run(output, 'restored', target)
        restored[target] = {'exit': status, 'assertion_failures': failures}
    missed = [r['mutation'] for r in results if not r['caught_by']]
    report = {'mutations': results, 'missed': missed, 'restored': restored,
              'source_sha256': {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in originals}}
    (output / 'result.json').write_text(json.dumps(report, indent=2) + '\n')
    assert all(r['exit'] == 0 and r['assertion_failures'] == 0 for r in restored.values()), 'restored source fails'
    assert not missed, f'not caught: {missed}'
    print(f'All {len(results)} mutations caught; restored source passes {sorted(restored)}', flush=True)


if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
