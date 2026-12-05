"""Faults in the list of routes Rust draws, each caught by the settings JVM match tests or the render
crate's tests, then restored.

    python3 -I scripts/settings-routes-mutations.py build/settings-routes-mutations
    python3 -I scripts/settings-routes-mutations.py --check     # only whether every case still applies

The list has two copies that must agree: `catalogue::native_routes()` in Rust, and the fixture
`native-routes.txt`, which the JVM tests read. The render crate's
`group_one_routes_are_native_and_the_native_list_names_every_screen` pins the Rust to the fixture;
SettingsGroupOneMatchTest pins the fixture to the golden `settings-routes`, the routes the frozen
app had, and the group 2, Other and Theme tests check each row they open is on it. A fixture case
must fail both sides: the JVM suites, with assertion failures and SettingsGroupOneMatchTest among
them, and that render test. A Rust case or a fault in the Rust reader must fail that render test.
A fault in the Kotlin reader must fail the JVM suites. A case only counts when the tests compiled
and ran. Every file is restored byte for byte, and the restored suites and the render tests must
pass.
"""
import json
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True  # importing mutation_cases would otherwise leave a __pycache__ in scripts/
sys.path.insert(0, str(Path(__file__).resolve().parent))
import mutation_cases

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = 'lib/rust/crates/render/tests/fixtures/native-routes.txt'
CATALOGUE = 'lib/rust/crates/render/src/settings_ui/catalogue.rs'
RUST_READER = 'lib/rust/crates/render/tests/settings_ui_screens.rs'
KOTLIN_READER = 'app/src/test/kotlin/com/jtn0123/audiowhisper/settingsui/SettingsGroupOneMatchTest.kt'
LICENCES = 'settings/about/third-party-licenses\nsettings/about/project-license\n'
IMPORTS = '    extensions::IMPORT_THEMES,\n    extensions::IMPORT_PACKS,\n'
# label: (file, old, new, what must catch it).
CASES = {
    'fixture-drops-project-licence': (FIXTURE, 'settings/about/project-license\n', '', 'both'),
    'fixture-drops-backup': (FIXTURE, 'settings/other/backup\n', '', 'both'),
    'fixture-licences-swapped': (FIXTURE, LICENCES, '\n'.join(reversed(LICENCES.split('\n')[:2])) + '\n', 'both'),
    'fixture-unknown-route': (FIXTURE, 'settings/not-found\n', 'settings/not-found\nsettings/not-a-screen\n', 'both'),
    'kotlin-reads-comments': (KOTLIN_READER, '.filterNot { it.startsWith("#") }',
                              '.filterNot { it.startsWith("##") }', 'jvm'),
    'rust-reads-comments': (RUST_READER, ".filter(|line| !line.starts_with('#'))",
                            '.filter(|line| !line.starts_with("##"))', 'cargo'),
    'rust-drops-component-add': (CATALOGUE, '    ext_editor::COMPONENT_ADD,\n', '', 'cargo'),
    'rust-imports-swapped': (CATALOGUE, IMPORTS, '\n'.join(reversed(IMPORTS.split('\n')[:2])) + '\n', 'cargo'),
    'rust-no-home': (CATALOGUE, 'std::iter::once(HOME_ROUTE)', 'std::iter::empty()', 'cargo'),
}
JVM = ['*SettingsGroupOneMatchTest', '*SettingsGroupTwoMatchTest', '*SettingsOtherThemeMatchTest']
REPORTS = ROOT / 'app/build/test-results/testDebugUnitTest'
RENDER_TEST = 'group_one_routes_are_native_and_the_native_list_names_every_screen'


def check_edits():
    return [mutation_cases.Edit(label, ROOT / path, old, new) for label, (path, old, new, _) in CASES.items()]


def jvm(output, label):
    for report in REPORTS.glob('TEST-*.xml'):
        report.unlink()
    started = time.time()
    tests = [arg for name in JVM for arg in ('--tests', name)]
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
    """The render crate's settings_ui_screens tests: exit status, and how RENDER_TEST ended ('ok',
    'FAILED', or None when it did not run)."""
    path = output / (label + '.cargo.log')
    with path.open('wb') as log:
        exit_code = subprocess.run(['cargo', 'test', '--locked', '-p', 'render', '--test', 'settings_ui_screens'],
                                   cwd=ROOT / 'lib/rust', stdout=log, stderr=subprocess.STDOUT).returncode
    ended = re.search(rf'^test {RENDER_TEST} \.\.\. (ok|FAILED)$', path.read_text(errors='replace'), re.MULTILINE)
    passed = re.search(r'^test result: \w+\. (\d+) passed; (\d+) failed', path.read_text(errors='replace'),
                       re.MULTILINE)
    return {'cargo_exit': exit_code, 'render_test': ended and ended.group(1),
            'cargo_passed': passed and int(passed.group(1)), 'cargo_failed': passed and int(passed.group(2))}


def caught(label, runs, result):
    """Asserts the case was caught as its row says, by tests that compiled and ran."""
    if runs in ('both', 'jvm'):
        assert result['tests'] > 0, label + ': the JVM suites did not compile or run'
        assert result['gradle_exit'] != 0 and result['failures'], label + ': not caught by the JVM suites'
        assert all('Assertion' in kind for _, kind in result['failures']), label + ': a failure is not an assertion'
        suites = {suite for suite, _ in result['failures']}
        assert 'SettingsGroupOneMatchTest' in suites, label + ': missed the full list'
    if runs in ('both', 'cargo'):
        assert result['cargo_exit'] != 0 and result['render_test'] == 'FAILED', label + ': not caught by ' + RENDER_TEST


def main():
    output = ROOT / sys.argv[1]
    output.mkdir(parents=True, exist_ok=True)
    results = []
    for label, (relative, old, new, runs) in CASES.items():
        path = ROOT / relative
        original = path.read_bytes()
        assert original.decode().count(old) == 1, 'Mutation location changed: ' + label
        result = {'mutation': label, 'runs': runs}
        try:
            mutation_cases.write(path, original.decode().replace(old, new).encode())
            if runs in ('both', 'jvm'):
                result.update(jvm(output, label))
            if runs in ('both', 'cargo'):
                result.update(cargo(output, label))
        finally:
            mutation_cases.write(path, original)
            result['restored'] = path.read_bytes() == original
            results.append(result)
            (output / 'mutations.json').write_text(json.dumps(results, indent=2) + '\n')
        caught(label, runs, result)
        assert result['restored'], label + ': not restored'
        jvm_part = f"{len(result['failures'])} failing JVM test(s)" if 'failures' in result else 'no JVM run'
        render = result.get('render_test') or 'not run'
        print(f"{label}: caught: {jvm_part}, {RENDER_TEST} {render}; restored", flush=True)
    restored = jvm(output, 'restored')
    assert restored['gradle_exit'] == 0 and restored['tests'] > 0 and not restored['failures'], 'Restored suites failed'
    crate = cargo(output, 'restored')
    assert crate['cargo_exit'] == 0 and crate['render_test'] == 'ok', 'Restored render tests failed'
    (output / 'restored.json').write_text(json.dumps({'jvm': restored, 'cargo': crate}, indent=2) + '\n')
    print(f"All {len(CASES)} mutations caught and restored; {restored['tests']} restored JVM tests and "
          f"{crate['cargo_passed']} settings_ui_screens tests passed", flush=True)


if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
