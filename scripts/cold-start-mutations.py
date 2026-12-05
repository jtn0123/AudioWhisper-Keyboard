"""Faults in which scene the keyboard's render thread draws while the scene and its buffers differ in
size (render_sizing.rs, E72): each must trip fresh panics in its tests; source bytes are always
restored. python3 -I.

    python3 -I scripts/cold-start-mutations.py build/cold-start/mutations [case ...]

The first case is the rule before E72's fix: a scene is drawn whatever its size, so a cold start's
keys, taller than the first surface's buffers, fail to post and end the worker. The render thread
that applies the rule, and the view that attaches the same surface again after a resize, run only
on Android; the emulator's cold starts check them by surfaces per start (docs/cold-start-blank.md).

Run with no other Cargo operation in this checkout. A compilation failure never counts as caught: a
case needs a "panicked at" line.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

sys.dont_write_bytecode = True  # importing mutation_cases would otherwise leave a __pycache__ in scripts/
sys.path.insert(0, str(Path(__file__).resolve().parent))
import mutation_cases

ROOT = Path(__file__).resolve().parent.parent
SIZING = ROOT / 'lib/rust/crates/awnative/src/render_sizing.rs'
DRAW = '            Some((scene, size)) if size == self.buffers => Some(scene),\n'
NEXT = '        let next = newest.or_else(|| self.held.take());\n'
# Each case: name, file, old, new; old must occur exactly once.
CASES = [
    ('drawn-at-any-size', SIZING, DRAW, '            Some((scene, _)) => Some(scene),\n'),
    ('resize-ignored', SIZING, '            self.buffers = size;\n', '            let _ = size;\n'),
    ('held-never-drawn', SIZING, NEXT, '        let next = newest;\n'),
    ('held-before-newest', SIZING, NEXT, '        let next = self.held.take().or(newest);\n'),
    ('superseded-scene-kept', SIZING, '        self.held = None;\n        match next {\n', '        match next {\n'),
    ('width-ignored', SIZING, DRAW, '            Some((scene, size)) if size.1 == self.buffers.1 => Some(scene),\n'),
]


def env():
    e = dict(os.environ)
    e.setdefault('CARGO_BUILD_JOBS', '6')
    return e


def rust(output, name):
    """The exit status of the sizing tests and how many of them panicked."""
    log_path = output / (name + '.log')
    with log_path.open('wb') as log:
        result = subprocess.run(['cargo', 'test', '-q', '-p', 'awnative', '--lib', 'render_sizing'],
                                cwd=ROOT / 'lib/rust', stdout=log, stderr=subprocess.STDOUT, env=env())
    text = log_path.read_text(errors='replace')
    return result.returncode, sum('panicked at' in line for line in text.splitlines())


def check_edits():
    return mutation_cases.rows(CASES)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('output', type=Path)
    parser.add_argument('cases', nargs='*', help='case names to run (default: all)')
    args = parser.parse_args()
    unknown = set(args.cases) - {case[0] for case in CASES}
    assert not unknown, f'unknown cases: {sorted(unknown)}'
    cases = [case for case in CASES if not args.cases or case[0] in args.cases]
    output = ROOT / args.output
    output.mkdir(parents=True, exist_ok=False)
    original = SIZING.read_bytes()
    status, failures = rust(output, 'baseline')
    assert status == 0 and not failures, 'the unmutated source must pass first'
    results = []
    try:
        for name, path, old, new in cases:
            source = original.decode()
            assert source.count(old) == 1, 'mutation location changed: ' + name
            mutation_cases.write(path, source.replace(old, new))
            try:
                status, failures = rust(output, name)
                assert status != 0 and failures, name + ' must fail fresh assertions'
            finally:
                mutation_cases.write(path, original)
            results.append({'mutation': name, 'panics': failures})
            print(f'{name}: caught ({failures} tests panicked)', flush=True)
    finally:
        mutation_cases.write(SIZING, original)
    status, failures = rust(output, 'restored')
    assert status == 0 and not failures, 'the restored source fails'
    report = {'mutations': results, 'restored_exit': status,
              'source_sha256': hashlib.sha256(SIZING.read_bytes()).hexdigest()}
    (output / 'result.json').write_text(json.dumps(report, indent=2) + '\n')
    print(f'All {len(results)} mutations caught; the restored source passes', flush=True)


if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
