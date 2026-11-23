"""Faults in the archive plan's parent directories, each caught by the JVM suites, then restored.

    python3 -I scripts/zip-parents-mutations.py build/zip-parents-mutations
    python3 -I scripts/zip-parents-mutations.py --check     # only whether every case still applies

Rust names the directory each entry needs (crates/extensions/src/archive.rs); ZipUtils makes it and
writes the bytes to the canonical path Rust checked. Each case changes one of those and must fail
ZipParentsTest or the archive match tests with the tests compiled and run, so a fault that breaks
the build does not count as caught. A Rust case also runs the extensions crate's own tests, and its
result is recorded. Every file is restored byte for byte, and the restored suites must pass.
Containment, the lengths and the size cap have their cases in phase6_mutation_cases/lib.py.
"""
import json
from pathlib import Path
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True  # importing mutation_cases would otherwise leave a __pycache__ in scripts/
sys.path.insert(0, str(Path(__file__).resolve().parent))
import mutation_cases

ROOT = Path(__file__).resolve().parents[1]
PLAN = 'lib/rust/crates/extensions/src/archive.rs'
ZIP = 'app/src/main/kotlin/dev/patrickgold/florisboard/lib/io/ZipUtils.kt'
MKDIRS = 'step[ExtensionArchivePlan.DIRECTORY].takeIf { it.isNotEmpty() }?.let { FsDir(it).mkdirs() }'
# label: (file, old, new).
CASES = {
    'no-parent': (PLAN, 'Some(end) if end > root.len() => &path[..end],', 'Some(end) if end > path.len() => &path[..end],'),
    'root-as-parent': (PLAN, 'Some(end) if end > root.len() => &path[..end],', 'Some(end) if end >= root.len() => &path[..end],'),
    'first-slash': (PLAN, 'path.iter().rposition(|&unit| unit == SLASH)', 'path.iter().position(|&unit| unit == SLASH)'),
    'directory-made-by-none': (PLAN, 'Action::Directory => path,', 'Action::Directory => &[],'),
    'skip-makes-its-path': (PLAN, 'Action::Skip => &[],', 'Action::Skip => path,'),
    'mkdir-not-mkdirs': (ZIP, MKDIRS, MKDIRS.replace('.mkdirs()', '.mkdir()')),
    'no-directory-made': (ZIP, MKDIRS, 'Unit'),
    'raw-destination': (ZIP, 'flexFile.copy(entry, FsFile(canonical))', 'flexFile.copy(entry, FsFile(dstDir, entry.name))'),
}
JVM = ['*ZipParentsTest', '*ExtensionArchiveMatchTest', '*BackupArchiveMatchTest']
REPORTS = ROOT / 'app/build/test-results/testDebugUnitTest'


def check_edits():
    return [mutation_cases.Edit(label, ROOT / path, old, new) for label, (path, old, new) in CASES.items()]


def jvm(output, label):
    for report in REPORTS.glob('TEST-*.xml'):
        report.unlink()
    started = time.time()
    tests = ['--tests' if i % 2 == 0 else JVM[i // 2] for i in range(2 * len(JVM))]
    with (output / (label + '.log')).open('wb') as log:
        result = subprocess.run(['./gradlew', '--stacktrace', ':app:testDebugUnitTest', *tests],
                                cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
    count, failures = 0, []
    for report in REPORTS.glob('TEST-*.xml'):
        assert report.stat().st_mtime >= started - 1, 'Stale report'
        tree = ET.parse(report).getroot()
        count += int(tree.attrib.get('tests', 0))
        failures += [(tree.attrib['name'].rsplit('.', 1)[-1], f.attrib.get('type', '')) for f in tree.iter('failure')]
    return {'gradle_exit': result.returncode, 'tests': count, 'failures': failures}


def cargo(output, label):
    with (output / (label + '.cargo.log')).open('wb') as log:
        return subprocess.run(['cargo', 'test', '--locked', '-p', 'extensions'], cwd=ROOT / 'lib/rust',
                              stdout=log, stderr=subprocess.STDOUT).returncode


def main():
    output = ROOT / sys.argv[1]
    output.mkdir(parents=True, exist_ok=True)
    results = []
    for label, (relative, old, new) in CASES.items():
        path = ROOT / relative
        original = path.read_bytes()
        assert original.decode().count(old) == 1, 'Mutation location changed: ' + label
        try:
            mutation_cases.write(path, original.decode().replace(old, new).encode())
            result = dict(mutation=label, **jvm(output, label))
            if relative == PLAN:
                result['cargo_exit'] = cargo(output, label)
            results.append(result)
        finally:
            mutation_cases.write(path, original)
            if results and results[-1]['mutation'] == label:
                results[-1]['restored'] = path.read_bytes() == original
                (output / 'mutations.json').write_text(json.dumps(results, indent=2) + '\n')
        assert result['tests'] > 0, label + ': the suites did not compile or run'
        assert result['gradle_exit'] != 0 and result['failures'], label + ': not caught'
        assert results[-1]['restored'], label + ': not restored'
        print(f"{label}: caught by {len(result['failures'])} failing test(s), cargo exit "
              f"{result.get('cargo_exit', '-')}, restored", flush=True)
    restored = jvm(output, 'restored')
    assert restored['gradle_exit'] == 0 and restored['tests'] > 0 and not restored['failures'], 'Restored suites failed'
    assert cargo(output, 'restored') == 0, 'Restored crate tests failed'
    print(f"All {len(CASES)} mutations caught and restored; {restored['tests']} restored tests and the crate's passed",
          flush=True)


if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
