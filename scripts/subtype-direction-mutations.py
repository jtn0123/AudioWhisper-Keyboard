"""Faults in which way a subtype's keyboards run (E98): Rust counts the letters' bidi classes, and
Kotlin lets the letters decide, then the language. Each case must trip a fresh assertion in a test
target it names; the source is always restored. python3 -I.

    python3 -I scripts/subtype-direction-mutations.py build/subtype-direction/mutations [case ...]
    python3 -I scripts/subtype-direction-mutations.py --check     # only that every location is still there

Run with no other Cargo or Gradle operation in this checkout. A compilation failure never counts as
caught: a Rust target needs a "panicked at" line, a JVM target an assertion failure in a fresh report.
Where the direction is used (RustKeyGraphs asking Android for the language's, KeyboardManager
setting the evaluator's state) needs a Context, so the device run checks it: see
docs/subtype-rtl-direction.md.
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
GRAPH = ROOT / 'lib/rust/crates/keygraph/src/graph.rs'
CALLS = ROOT / 'lib/rust/crates/keygraph/src/calls.rs'
KEYBOARD = ROOT / 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/RustKeyboard.kt'
# The targets: the keygraph crate's tests, and the JVM test of RustKeyboard over real layouts.
CRATE, DIRECTION = 'cargo:keygraph', 'jvm:direction'
LTR = 'Some(BidiClass::LeftToRight) => balance += 1,'
RTL = 'Some(BidiClass::RightToLeft | BidiClass::ArabicLetter) => balance -= 1,'
DECIDE = 'if (letters != 0) letters < 0 else language()'
CASES = [
    # Rust: which letters count, which keys, and what a tie or no letters says.
    ('latin-letters-not-counted', GRAPH, LTR, 'Some(BidiClass::LeftToRight) => {}', [CRATE]),
    ('arabic-letters-not-counted', GRAPH, RTL, 'Some(BidiClass::RightToLeft) => balance -= 1,', [CRATE]),
    ('hebrew-letters-not-counted', GRAPH, RTL, 'Some(BidiClass::ArabicLetter) => balance -= 1,', [CRATE]),
    ('unlisted-keys-count', GRAPH, '.into_iter().take(self.listed())', '.into_iter()', [CRATE]),
    ('no-direction-reads-left-to-right', GRAPH, 'balance.signum()', 'if balance < 0 { -1 } else { 1 }', [CRATE]),
    ('info-without-letters', CALLS, '    out[info::LETTERS] = text(graph.letters());\n', '', [CRATE]),
    # Kotlin: the letters decide, and the language only when they say nothing.
    ('letters-reversed', KEYBOARD, DECIDE, 'if (letters != 0) letters > 0 else language()', [DIRECTION]),
    ('language-first', KEYBOARD, DECIDE, 'language()', [DIRECTION]),
    ('language-never-asked', KEYBOARD, DECIDE, 'if (letters != 0) letters < 0 else false', [DIRECTION]),
]
JVM = {DIRECTION: ['*KeyboardDirectionTest']}
CARGO = {CRATE: ['-p', 'keygraph', '--lib']}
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
