"""Faults in keeping the renderer's fallback faces between processes, and in giving a keyboard the
rest of them (E73, docs/fresh-process-start.md): each must trip fresh test failures in every target
it names, and the source bytes are always restored. python3 -I.

    python3 -I scripts/font-cache-mutations.py build/font-cache/mutations [case ...]
    python3 -I scripts/font-cache-mutations.py --check     # only whether every case still applies

The targets are the render crate's `font_cache` test (the key and the file's format), its
`font_swap` test (a raster given new fonts draws as one made with them), awnative's
`render_font_cache` unit tests (the file read and written, each font's size and time in the key)
and `render_sizing` ones (what the render thread draws again), and the app's
`RendererFallbacksTest` (what waits for which answer, and a renderer given the rest). The render
thread's swap runs only on Android, and the platform's answer only there: the device check
(scripts/device-goldens.py's `fonts` family) compares the answer a process got, kept or asked a
script at a time, with the platform's asked all at once.

Run with no other Cargo or Gradle operation in this checkout, and do not read the source as the
truth while it runs: it is mutated then. A compilation failure never counts as caught: a Rust case
needs a "panicked at" line, a Kotlin one a failed test in its report.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

sys.dont_write_bytecode = True  # importing mutation_cases would otherwise leave a __pycache__ in scripts/
sys.path.insert(0, str(Path(__file__).resolve().parent))
import mutation_cases

ROOT = Path(__file__).resolve().parent.parent
CACHE = ROOT / 'lib/rust/crates/render/src/font_cache.rs'
RASTER = ROOT / 'lib/rust/crates/render/src/raster.rs'
FILES = ROOT / 'lib/rust/crates/awnative/src/render_font_cache.rs'
SIZING = ROOT / 'lib/rust/crates/awnative/src/render_sizing.rs'
FONTS = ROOT / 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/RendererFonts.kt'
KOTLIN_TEST = 'com.jtn0123.audiowhisper.render.RendererFallbacksTest'
RESULTS = ROOT / 'app/build/test-results/testDebugUnitTest'
# Test targets: Rust ones as (package, cargo test arguments); `app` is the Kotlin test.
TARGETS = {
    'font_cache': ('render', ['--test', 'font_cache']),
    'font_swap': ('render', ['--test', 'font_swap']),
    'render_font_cache': ('awnative', ['--lib', 'render_font_cache']),
    'render_sizing': ('awnative', ['--lib', 'render_sizing']),
}
KEY, SWAP, FILE, REDRAW, APP = 'font_cache', 'font_swap', 'render_font_cache', 'render_sizing', 'app'
SWAPPED = '        self.text = Text::shared(fonts);\n        self.layouts.clear();\n'
CASES = [
    # The key: everything the answer depends on, in any order, each input kept apart.
    ('key-ignores-inputs', CACHE, '        hash.text(input);\n', '        let _ = input;\n', [KEY]),
    ('inputs-run-together', CACHE, '        self.number(text.len() as u64);\n', '', [KEY]),
    ('key-follows-listing-order', CACHE, '    fonts.sort();\n', '', [KEY]),
    ('key-ignores-size', CACHE, '        hash.number(font.size);\n', '', [KEY]),
    ('key-ignores-time', CACHE, '        hash.number(font.modified as u64);\n', '', [KEY]),
    ('key-ignores-face', CACHE, '        hash.number(u64::from(font.face));\n', '', [KEY]),
    # The file: read only whole, for this font set, with every face in a listed file.
    ('any-key-read', CACHE, 'if lines.next()? != format!("key {key:016x}") {', 'if lines.next().is_none() {', [KEY]),
    ('unlisted-face-read', CACHE, 'if !listed.contains(&face.path.as_str()) {', 'if face.path.is_empty() {', [KEY]),
    ('read-without-end', CACHE, 'if lines.next()? != "end" || lines.next().is_some() {',
     'if lines.next().is_some_and(|line| line != "end") {', [KEY]),
    ('read-with-more-after', CACHE, 'if lines.next()? != "end" || lines.next().is_some() {',
     'if lines.next()? != "end" {', [KEY]),
    ('numbers-not-canonical', CACHE, '(value.to_string() == text).then_some(value)', 'Some(value)', [KEY]),
    ('any-letters-a-script', CACHE, "code[0].is_ascii_uppercase() && code[1..].iter().all(u8::is_ascii_lowercase)",
     'code.iter().all(u8::is_ascii_alphabetic)', [KEY]),
    ('relative-path-read', CACHE, "path.len() > 1 && path.starts_with('/')", '!path.is_empty()', [KEY]),
    ('line-break-written', CACHE, " && !path.contains(['\\n', '\\r'])", '', [KEY]),
    # The file on disk, and each font's size and time.
    ('fonts-not-stated', FILES, '        let (size, modified) = stat(Path::new(&path));\n',
     '        let (size, modified) = (0, 0);\n', [FILE]),
    ('refused-file-an-answer', FILES, 'let Some(faces) = decode(&contents, key as u64, &listed) else {\n'
     '        return Ok(Vec::new());', 'let Some(faces) = decode(&contents, key as u64, &listed) else {\n'
     '        return Ok(vec![Vec::new(); 3]);', [FILE]),
    ('any-size-read', FILES, '(contents.len() as u64 <= LARGEST).then_some(contents)', 'Some(contents)', [FILE]),
    ('lists-unmatched', FILES, 'if paths.len() != faces.len() || paths.len() != scripts.len() {',
     'if paths.len() != faces.len() {', [FILE]),
    # A raster given new fonts keeps nothing of the old ones.
    ('text-kept', RASTER, SWAPPED, '        let _: crate::text::Fonts = fonts.into();\n        self.layouts.clear();\n',
     [SWAP]),
    ('layouts-kept', RASTER, SWAPPED, '        self.text = Text::shared(fonts);\n', [SWAP]),
    # What the render thread draws again with them.
    ('nothing-drawn-again', SIZING, '        let newest = newest.or_else(|| self.held.take()).or(drawn);\n',
     '        let newest = newest.or_else(|| self.held.take());\n', [REDRAW]),
    ('drawn-before-held', SIZING, '        let newest = newest.or_else(|| self.held.take()).or(drawn);\n',
     '        let newest = newest.or(drawn).or_else(|| self.held.take());\n', [REDRAW]),
    # What waits for which answer, and the rest given to a renderer made with the first.
    ('renderer-waits-for-whole', FONTS, 'val fonts = await { whole ?: first }', 'val fonts = await { whole }', [APP]),
    ('first-renderers-not-given-rest', FONTS, '            if (whole == null) partial += WeakReference(renderer)\n',
     '', [APP]),
    ('whole-not-signalled', FONTS, '            whole = fonts\n            came.signalAll()\n',
     '            whole = fonts\n', [APP]),
    ('failure-not-given', FONTS,
     '                failure?.let { throw IllegalStateException("the platform\'s fonts could not be asked", it) }\n',
     '', [APP]),
    ('asked-by-every-waiter', FONTS, '        if (claim()) {', '        if (claim() || true) {', [APP]),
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


def app(output, name):
    """The Kotlin test's exit status and how many of its tests failed, from its report."""
    log_path = output / (name + '.app.log')
    report = RESULTS / ('TEST-' + KOTLIN_TEST + '.xml')
    if report.exists():
        report.unlink()
    with log_path.open('wb') as log:
        result = subprocess.run(['./gradlew', '--console=plain', ':app:testDebugUnitTest', '--tests', KOTLIN_TEST],
                                cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, env=env())
    if not report.exists():
        return result.returncode, 0
    head = re.search(r'<testsuite [^>]*>', report.read_text(errors='replace'))
    counts = {k: int(v) for k, v in re.findall(r'(failures|errors)="(\d+)"', head.group(0) if head else '')}
    return result.returncode, counts.get('failures', 0) + counts.get('errors', 0)


def run(output, name, target):
    return app(output, name) if target == APP else rust(output, name, target)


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
    targets = sorted({t for case in cases for t in case[4]})
    for target in targets:
        status, failures = run(output, 'baseline', target)
        assert status == 0 and not failures, 'the unmutated source must pass ' + target
    results = []
    try:
        for name, path, old, new, names in cases:
            source = originals[path].decode()
            assert source.count(old) == 1, 'mutation location changed: ' + name
            mutation_cases.write(path, source.replace(old, new))
            try:
                caught = {}
                for target in names:
                    status, failures = run(output, name, target)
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
    for target in targets:
        status, failures = run(output, 'restored', target)
        assert status == 0 and not failures, 'restored source fails ' + target
        restored[target] = status
    report = {'mutations': results, 'restored_exit': restored,
              'source_sha256': {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in originals}}
    (output / 'result.json').write_text(json.dumps(report, indent=2) + '\n')
    print(f'All {len(results)} mutations caught; restored source passes {sorted(restored)}', flush=True)


if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
