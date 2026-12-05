"""Faults in how the Rust renderer falls back past its base fonts (E46): each must trip fresh test
panics in every target it names, and the source bytes are always restored. python3 -I.

    python3 -I scripts/script-fallback-mutations.py build/script-fallback/mutations [case ...]
    python3 -I scripts/script-fallback-mutations.py --check     # only whether every case still applies

The targets are the render crate's `script_fallback` test (each script's fallback faces, the cluster
split for IPA hints, and right-to-left order on the key-label and settings paths), its
`settings_rtl` test (each settings paragraph's direction, and a right-to-left paragraph's lines
ending at the right edge), and awnative's `render_fonts` unit tests (the faces crossing the
boundary). The Kotlin half, which asks the
platform for those faces, is checked on a device: scripts/device-mutations.py's `fonts` family.

Run with no other Cargo operation in this checkout, and do not read the source as the truth while
it runs: it is mutated then. A compilation failure never counts as caught: a case needs a
"panicked at" line.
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
RENDER = ROOT / 'lib/rust/crates/render/src'
TEXT = RENDER / 'text.rs'
FALLBACK = RENDER / 'font_fallback.rs'
ANDROID = RENDER / 'android_text.rs'
DIRECTION = RENDER / 'text_direction.rs'
FONTS = ROOT / 'lib/rust/crates/awnative/src/render_fonts.rs'
# Test targets: (package, cargo test arguments).
TARGETS = {
    'script_fallback': ('render', ['--test', 'script_fallback']),
    'settings_rtl': ('render', ['--test', 'settings_rtl']),
    'render_fonts': ('awnative', ['--lib', 'render_fonts']),
}
SCRIPTS, BOUNDARY, RTL = 'script_fallback', 'render_fonts', 'settings_rtl'
CASES = [
    # Each script's faces, as the platform hands them over.
    ('fallbacks-dropped', TEXT, 'register(&mut context, &fonts.fallbacks)', 'register(&mut context, &[])', [SCRIPTS]),
    ('faces-under-latin', FALLBACK, 'let script = Script::from_bytes(fallback.script);',
     'let script = Script::from_bytes(*b"Latn");', [SCRIPTS]),
    ('face-index-ignored', FALLBACK, '.find(|(_, i)| i.contains(&fallback.index))',
     '.find(|(_, i)| !i.contains(&fallback.index))', [SCRIPTS]),
    ('symbols-not-shared', TEXT, 'let first = symbols.iter().copied().filter(|_| shared);',
     'let first = symbols.iter().copied().filter(|_| false);', [SCRIPTS]),
    # The split Minikin makes in a cluster no one face covers.
    ('never-split', TEXT, '        if splits.is_empty() {\n            return layout;',
     '        if true {\n            return layout;', [SCRIPTS]),
    ('split-is-no-style', FALLBACK, 'pub(crate) const SPLIT: f32 = f32::EPSILON;', 'pub(crate) const SPLIT: f32 = 0.0;',
     [SCRIPTS]),
    ('split-whole-cluster', FALLBACK, '.char_indices().skip(1);', '.char_indices();', [SCRIPTS]),
    ('pairs-never-joined', FALLBACK, 'g.chars().nth(1).is_some()', 'g.chars().nth(2).is_some()', [SCRIPTS]),
    # Right to left on the settings path (key labels take Parley's own order).
    ('settings-line-not-reversed', ANDROID, '    if rtl {\n        order.reverse();\n    }\n', '', [SCRIPTS]),
    ('settings-stretch-not-reversed', ANDROID, '        order[i..i + against].reverse();\n', '', [SCRIPTS]),
    # Each settings paragraph's direction, and where a right-to-left paragraph's lines end.
    ('rtl-lines-not-moved', DIRECTION, 'let dx = right - advance;', 'let dx = 0.0;', [RTL]),
    ('rtl-box-is-the-widest-line', DIRECTION, '    let right = if wrapped {\n        limit\n    } else {',
     '    let right = if false {\n        limit\n    } else {', [RTL]),
    ('rtl-box-not-whole-pixels', DIRECTION, 'widest.ceil().min(limit)', 'widest.min(limit)', [RTL]),
    ('rtl-hanging-spaces-not-counted', ANDROID, '    (line, pen)\n}', '    (line, pen - hanging)\n}', [RTL]),
    ('first-strong-ignores-latin', DIRECTION, 'BidiClass::LeftToRight if isolated == 0 => return false,',
     'BidiClass::LeftToRight if false => return false,', [RTL]),
    ('direction-of-the-whole-text', ANDROID, 'let rtl = rtl(&text[line.text_range()]);', 'let rtl = shaped.is_rtl();',
     [RTL]),
    ('turned-paragraph-not-reshaped', TEXT, 'crate::text_direction::turned(&shaped, text).then(', 'false.then(', [RTL]),
    # The faces crossing the boundary.
    ('unreadable-ends-the-list', FONTS, 'let Some(font) = mapped(&path) else {\n            continue;',
     'let Some(font) = mapped(&path) else {\n            return Ok(out);', [BOUNDARY]),
    ('mapped-every-time', FONTS, 'if let Some(blob) = files.get(path) {',
     'if let Some(blob) = files.get(path).filter(|_| false) {', [BOUNDARY]),
    ('lengths-unchecked', FONTS, 'if faces.len() != paths.len() || scripts.len() != paths.len() {',
     'if faces.len() != paths.len() {', [BOUNDARY]),
]


def env():
    e = dict(os.environ)
    e.setdefault('CARGO_BUILD_JOBS', '6')
    return e


def rust(output, name, target):
    package, arguments = TARGETS[target]
    log_path = output / (name + '.' + target + '.log')
    with log_path.open('wb') as log:
        result = subprocess.run(['cargo', 'test', '-q', '-p', package, *arguments], cwd=ROOT / 'lib/rust',
                                stdout=log, stderr=subprocess.STDOUT, env=env())
    text = log_path.read_text(errors='replace')
    return result.returncode, sum('panicked at' in line for line in text.splitlines())


def check_edits():
    return mutation_cases.rows(CASES)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('cases', nargs='*', help='case names to run (default: all)')
    args = parser.parse_args()
    unknown = set(args.cases) - {case[0] for case in CASES}
    assert not unknown, f'unknown cases: {sorted(unknown)}'
    cases = [case for case in CASES if not args.cases or case[0] in args.cases]
    output = ROOT / args.output
    output.mkdir(parents=True, exist_ok=False)
    originals = {path: path.read_bytes() for _, path, _, _, _ in cases}
    results = []
    try:
        for name, path, old, new, targets in cases:
            source = originals[path].decode()
            assert source.count(old) == 1, 'mutation location changed: ' + name
            mutation_cases.write(path, source.replace(old, new))
            try:
                caught = {}
                for target in targets:
                    status, failures = rust(output, name, target)
                    assert status != 0 and failures, f'{name} must fail fresh assertions in {target}'
                    caught[target] = failures
                results.append({'mutation': name, 'caught': caught})
            finally:
                mutation_cases.write(path, originals[path])
            print(name + ': caught by ' + ', '.join(f'{t} ({n})' for t, n in caught.items()), flush=True)
    finally:
        for path, original in originals.items():
            mutation_cases.write(path, original)
    restored = {}
    for target in sorted({t for case in cases for t in case[4]}):
        status, failures = rust(output, 'restored', target)
        assert status == 0 and not failures, 'restored source fails ' + target
        restored[target] = status
    report = {'mutations': results, 'restored_exit': restored,
              'source_sha256': {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in originals}}
    (output / 'result.json').write_text(json.dumps(report, indent=2) + '\n')
    print(f'All {len(results)} mutations caught; restored source passes {sorted(restored)}', flush=True)


if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
