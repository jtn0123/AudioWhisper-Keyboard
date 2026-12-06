"""Replay the 17 existing extra records with canonical state and hash-only clipboard evidence.

Requires AGENT_DEVICE, ANDROID_SERIAL, DEVICE_BASELINE and rendererFixture APKs installed
through install-dev.sh. All outputs must be under ignored build/.
"""
import argparse
from collections import Counter
from contextlib import contextmanager
import json
import os
from pathlib import Path
import runpy
import subprocess
import time

HERE = Path(__file__).resolve().parent
stores = runpy.run_path(str(HERE / 'store-session.py'))
api = runpy.run_path(str(HERE / 'a11y_device.py'))
panels = runpy.run_path(str(HERE / 'panels.py'))
chrome = runpy.run_path(str(HERE / 'chrome.py'))
clipboard = runpy.run_path(str(HERE / 'clipboard-gif.py'))
learning = runpy.run_path(str(HERE / 'nlp-learning.py'))
PKG, PROBE = api['PKG'], api['PROBE']

# The baseline's list of the records it holds, and how many it must hold.
MANIFEST = 'comparison.json'
RECORDS = 17


def operation(d, op):
    d.shell('am', 'broadcast', '-a', 'com.jtn0123.audiowhisper.RENDER_FIXTURE',
            '-p', PKG, '--es', 'op', op)


def exists(d, path):
    return subprocess.run(['adb', '-s', d.serial, 'shell', 'run-as', PKG, 'test', '-f', path],
                          capture_output=True).returncode == 0


# Clipboard history's files: Room's from before phase 5, and the store that has held it since. The
# replay restores the system clipboard it saved, which the keyboard takes into its history.
HISTORY = tuple('databases/clipboard_history' + suffix for suffix in ('', '-wal', '-shm')) + (
    'no_backup/clipboard.store',)


@contextmanager
def room_baseline(d, renderer):
    """Keep this fresh device's empty baseline on-device, never export database contents."""
    held = 'files/acceptance-room-held-' + renderer
    d.shell('am', 'force-stop', PKG)
    d.shell('run-as', PKG, 'mkdir', '-p', held)
    before = {}
    for path in HISTORY:
        before[path] = d.shell('run-as', PKG, 'sha256sum', path).split()[0] if exists(d, path) else None
        if before[path]:
            d.shell('run-as', PKG, 'cp', path, held + '/' + path.replace('/', '-'))
    d.shell('ime', 'set', PKG + '/dev.patrickgold.florisboard.FlorisImeService')
    try:
        yield
    finally:
        d.shell('am', 'force-stop', PKG)
        after = {}
        for path in HISTORY:
            if before[path]:
                d.shell('run-as', PKG, 'cp', held + '/' + path.replace('/', '-'), path)
            else:
                d.shell('run-as', PKG, 'rm', '-f', path)
            after[path] = d.shell('run-as', PKG, 'sha256sum', path).split()[0] if exists(d, path) else None
        d.save('room-restoration.json', {'before': before, 'after': after, 'identical': before == after})
        assert before == after, 'Room baseline hashes differ'
        d.shell('run-as', PKG, 'rm', '-r', held)


def controller_replay(output, renderer):
    d = panels['Device'](output)
    chrome['KEYS']['clipboard__history_enabled'] = 'b'
    chrome['set_preferences'](d, {'keyboard__rust_renderer_prototype': renderer == 'rust',
        'clipboard__history_enabled': True, 'suggestion__enabled': False, 'emoji__suggestion_enabled': False})
    with room_baseline(d, renderer):
        log_path = d.output / 'controller.log'
        with log_path.open('wb') as log:
            controller = subprocess.Popen(['adb', '-s', d.serial, 'shell', 'am', 'instrument', '-w',
                PKG + '.test/com.jtn0123.audiowhisper.render.FixtureInstrumentation'], stdout=log, stderr=subprocess.STDOUT)
            clipboard_saved = False
            try:
                learning['state'](d)
                assert controller.poll() is None, 'Fixture controller exited'
                assert clipboard['history'](d) == [], 'Dedicated clipboard baseline must be empty'
                d.probe(True)
                d.shell('am', 'broadcast', '-a', PROBE + '.CLIP_STATE', '-p', PROBE, '--es', 'operation', 'snapshot')
                clipboard_saved = True
                d.probe(True, field='batch')
                before = d.digest()
                assert before['batch_depth'] == 0
                d.shell('run-as', PKG, 'rm', '-f', 'files/render-batch-fixture.json')
                operation(d, 'invalid-finalize')
                def reply():
                    result = subprocess.run(['adb', '-s', d.serial, 'exec-out', 'run-as', PKG,
                        'cat', 'files/render-batch-fixture.json'], capture_output=True, text=True)
                    return json.loads(result.stdout) if result.returncode == 0 else None
                assert d.wait(reply, 'Invalid finalize response absent')['accepted'] is False
                time.sleep(.3)
                actual = d.digest()
                assert actual['batch_depth'] == 0
                assert all(actual[key] == before[key] for key in ('sha256', 'selection_start', 'selection_end'))
                d.save('batch.json', actual)
                d.probe(True)
                clipboard['search'](d, renderer)
                clip_output = d.output.parent / ('clipboard-' + renderer)
                d.output = clip_output
                d.output.mkdir(parents=True, exist_ok=True)
                clipboard['workflow'](d, renderer)
                d.output = output
            finally:
                if clipboard_saved:
                    d.shell('am', 'broadcast', '-a', PROBE + '.CLIP_STATE', '-p', PROBE, '--es', 'operation', 'restore')
                operation(d, 'finish')
                controller.wait(timeout=45)
                assert 'fixture_complete=true' in log_path.read_text(), 'Fixture controller incomplete'


def phases(output, visuals=False):
    """The device phases in order, as (name, run) pairs, each run under its own fixture session.
    With visuals, panels.py also screenshots each panel it records, through AGENT_DEVICE."""
    shots = ['--visuals', '--agent', os.environ['AGENT_DEVICE']] if visuals else []

    def panel(renderer):
        def run():
            with stores['fixture_session'](output / ('panels-' + renderer + '-stores')):
                with (output / ('panels-' + renderer + '.log')).open('wb') as log:
                    subprocess.run(['python3', '-I', str(HERE / 'panels.py'), renderer,
                        str(output / ('panels-' + renderer)), *shots], stdout=log, stderr=subprocess.STDOUT,
                        check=True)
        return run

    def chrome_run():
        with stores['fixture_session'](output / 'chrome-stores'):
            with (output / 'chrome.log').open('wb') as log:
                subprocess.run(['python3', '-I', str(HERE / 'chrome.py'), 'workflow', str(output / 'chrome')],
                               stdout=log, stderr=subprocess.STDOUT, check=True)

    def controller(renderer):
        def run():
            with stores['fixture_session'](output / ('controller-' + renderer + '-stores')):
                controller_replay(output / ('controller-' + renderer), renderer)
        return run

    return ([('panels-' + r, panel(r)) for r in ('compose', 'rust')] + [('chrome', chrome_run)]
            + [('controller-' + r, controller(r)) for r in ('compose', 'rust')])


def run_phases(steps, keep_going):
    """Runs each phase in order. A failed phase ends the run, or with keep_going is recorded by its
    error's type and the next phase runs. An interrupt always ends it."""
    failed = {}
    for name, run in steps:
        try:
            run()
        except Exception as error:
            if not keep_going:
                raise
            failed[name] = type(error).__name__
    return failed


def compare(output, baseline, names):
    """Each record's verdict against the baseline: equal, differs, or missing from the output."""
    verdicts = {}
    for name in names:
        if not (output / name).exists():
            verdicts[name] = 'missing'
        elif json.loads((output / name).read_text()) == json.loads((baseline / name).read_text()):
            verdicts[name] = 'equal'
        else:
            verdicts[name] = 'differs'
    return verdicts


def summary(failed, verdicts):
    """A run's report: its counts, then each failed phase, then each record that is not equal."""
    counts = Counter(verdicts.values())
    lines = [f"records {len(verdicts)}: {counts['equal']} equal, {counts['differs']} differ, "
             f"{counts['missing']} missing; phases failed {len(failed)}"]
    lines += [f'failed {name} {kind}' for name, kind in failed.items()]
    lines += [f'{verdict} {name}' for name, verdict in verdicts.items() if verdict != 'equal']
    return lines


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--baseline', required=True, type=Path)
    parser.add_argument('--keep-going', action='store_true',
                        help='after a failed phase, run the rest, then report every record')
    parser.add_argument('--visuals', action='store_true',
                        help="screenshot each panel that panels.py records, beside its records")
    args = parser.parse_args()
    os.environ['AGENT_DEVICE']
    os.environ['DEVICE_BASELINE']
    manifest = json.loads((args.baseline / MANIFEST).read_text())['files']
    assert len(manifest) == RECORDS
    args.output.mkdir(parents=True, exist_ok=False)
    failed = run_phases(phases(args.output, args.visuals), args.keep_going)
    verdicts = compare(args.output, args.baseline, manifest)
    (args.output / 'verdicts.json').write_text(json.dumps({'failed': failed, 'records': verdicts}, indent=2) + '\n')
    if failed or any(verdict != 'equal' for verdict in verdicts.values()):
        raise SystemExit('\n'.join(summary(failed, verdicts)))
    (args.output / 'comparison.json').write_text(json.dumps({'match': True, 'files': manifest}, indent=2) + '\n')
    print('All 17 extra records match; canonical preferences/stores and Room hashes restored')


if __name__ == '__main__':
    main()
