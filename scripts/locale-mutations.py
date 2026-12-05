"""Faults in the locale decisions Rust took from Kotlin (docs/phase5-locale.md): each must fail
LocaleDecisionsMatchTest with an assertion, and the file is restored byte for byte. Run with
python3 -I scripts/locale-mutations.py <output dir>, or --check to check the cases still apply."""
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
LOCALE = 'lib/rust/crates/utilities/src/locale.rs'
EVALUATOR = 'app/src/main/kotlin/dev/patrickgold/florisboard/ime/keyboard/ComputingEvaluator.kt'
TASK = ':app:testDebugUnitTest'
PATTERN = '*LocaleDecisionsMatchTest'
# label: (file under ROOT, old, new).
CASES = [
    # A pack locale's whole tag, variant and all, must be a system locale's.
    ('available-whole-tag', LOCALE, 'known.contains(&tag_of(row, &[]))', 'known.contains(&tag_of(row, &row[VARIANT]))'),
    # A pack locale listed as often as the packs name it.
    ('available-repeats', LOCALE, ' && !out.contains(&own)', ''),
    # Presets with one name in reverse order.
    ('preset-ties-reversed', LOCALE, 'names[a].cmp(&names[b])', 'names[a].cmp(&names[b]).then(b.cmp(&a))'),
    # en-AU put before en-CA.
    ('preset-english-order', LOCALE, '["en-CA", "en-AU", "en-UK", "en-US"]', '["en-AU", "en-CA", "en-UK", "en-US"]'),
    # The language named in its own locale for the system's setting and the other way round.
    ('name-own-swapped', LOCALE, 'names == text(wire::utilities::NATIVE_LOCALE)', 'names != text(wire::utilities::NATIVE_LOCALE)'),
    # The key leaves the locale out, so a name outlives a change of subtype. Leaving the setting out
    # instead changes no answer: only a name in the system's language holds the system's parts, so
    # the two settings' keys never meet (docs/phase5-locale.md).
    ('name-key-without-locale', LOCALE, 'locale.iter().chain(made_in)', 'locale[..0].iter().chain(made_in)'),
    # Spelling follows the keyboard in the other mode.
    ('spelling-swapped', LOCALE, 'mode == text(wire::utilities::USE_KEYBOARD_SUBTYPES)', 'mode != text(wire::utilities::USE_KEYBOARD_SUBTYPES)'),
    # The system's language even when the engine has a default voice.
    ('voice-default-ignored', 'lib/rust/crates/reader/src/voices.rs', 'default.unwrap_or(fallback)', 'default.filter(|_| false).unwrap_or(fallback)'),
    # The key leaves the system locale out, so a name outlives a change of system language.
    ('name-key-without-system', LOCALE, 'else { system }', 'else { &system[..0] }'),
    # Kotlin sends the named locale where the system's belongs, with the same effect.
    ('name-system-not-sent', EVALUATOR, '*locale.parts(), *FlorisLocale.default().parts())', '*locale.parts(), *locale.parts())'),
    # Kotlin keeps no name, so none is ever stale.
    ('name-not-kept', EVALUATOR, 'if (kept.first != row[UtilityLanguageName.KEY])', 'if (row.isNotEmpty())'),
]

def check_edits():
    return [mutation_cases.Edit(label, ROOT / filename, old, new) for label, filename, old, new in CASES]

def run(output, label, patterns):
    report_dir = ROOT / 'app/build/test-results/testDebugUnitTest'
    for report in report_dir.glob('TEST-*.xml'):
        report.unlink()
    started = time.time()
    tests = [arg for pattern in patterns for arg in ('--tests', pattern)]
    with (output / (label + '.log')).open('wb') as log:
        result = subprocess.run(['./gradlew', '--stacktrace', TASK, *tests], cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
    failures = []
    count = 0
    for report in report_dir.glob('TEST-*.xml'):
        assert report.stat().st_mtime >= started - 1, 'Stale report'
        tree = ET.parse(report).getroot()
        count += int(tree.attrib.get('tests', 0))
        failures += [f.attrib.get('type', '') for f in tree.iter('failure')]
    return {'gradle_exit': result.returncode, 'tests': count,
            'assertion_failures': sum('AssertionFailedError' in f for f in failures)}

def main():
    output = ROOT / sys.argv[1]
    output.mkdir(parents=True, exist_ok=True)
    results = []
    for label, filename, old, new in CASES:
        path = ROOT / filename
        original = path.read_bytes()
        assert original.decode().count(old) == 1, 'Mutation location changed'
        try:
            mutation_cases.write(path, original.decode().replace(old, new))
            result = run(output, label, [PATTERN])
            result.update(mutation=label, restored=False)
            results.append(result)
            assert result['gradle_exit'] != 0 and result['assertion_failures'] > 0, 'Mutation did not fail an assertion'
        finally:
            mutation_cases.write(path, original)
            if results and results[-1]['mutation'] == label:
                results[-1]['restored'] = path.read_bytes() == original
                (output / 'mutations.json').write_text(json.dumps(results, indent=2) + '\n')
        print(label + ': caught and restored', flush=True)
    result = run(output, 'restored', [PATTERN, '*LocaleRulesTest', '*OfflineVoiceTest'])
    assert result['gradle_exit'] == 0 and result['tests'] > 0, 'Restored suite failed'
    print(f'All {len(CASES)} mutations caught and restored; {result["tests"]} tests pass', flush=True)

if __name__ == '__main__':
    mutation_cases.check_flag()
    main()
