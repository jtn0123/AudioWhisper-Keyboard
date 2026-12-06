"""Tests for acceptance-extras.py's run and report (E122): a failed phase can be recorded while the
rest run, and every record is reported as equal, differing or missing. No device is needed."""
import contextlib
import io
import json
import os
from pathlib import Path
import runpy
import sys
import tempfile
import unittest
from unittest import mock

extras = runpy.run_path(str(Path(__file__).with_name('acceptance-extras.py')))


def failing(kind):
    def run():
        raise kind('a phase failed')
    return run


class ExtrasHarnessTests(unittest.TestCase):
    def setUp(self):
        self.ran = []

    def phase(self, name):
        return name, lambda: self.ran.append(name)

    def test_keep_going_runs_every_phase_and_records_each_failure_by_type(self):
        steps = [self.phase('a'), ('b', failing(RuntimeError)), self.phase('c'), ('d', failing(AssertionError))]
        failed = extras['run_phases'](steps, keep_going=True)
        self.assertEqual(['a', 'c'], self.ran)
        self.assertEqual({'b': 'RuntimeError', 'd': 'AssertionError'}, failed)

    def test_without_keep_going_the_first_failure_ends_the_run(self):
        steps = [self.phase('a'), ('b', failing(RuntimeError)), self.phase('c')]
        with self.assertRaises(RuntimeError):
            extras['run_phases'](steps, keep_going=False)
        self.assertEqual(['a'], self.ran)
        self.assertEqual({}, extras['run_phases']([self.phase('d')], keep_going=False))

    def test_an_interrupt_is_never_recorded_as_a_failed_phase(self):
        with self.assertRaises(KeyboardInterrupt):
            extras['run_phases']([('a', failing(KeyboardInterrupt)), self.phase('b')], keep_going=True)
        self.assertEqual([], self.ran)

    def test_the_phases_cover_both_renderers_with_chrome_between(self):
        names = [name for name, _ in extras['phases'](Path('out'))]
        self.assertEqual(5, len(set(names)))
        self.assertEqual({'panels-compose', 'panels-rust'}, set(names[:2]))
        self.assertEqual('chrome', names[2])
        self.assertEqual({'controller-compose', 'controller-rust'}, set(names[3:]))

    def test_visuals_ask_panels_py_for_screenshots_through_agent_device(self):
        module = extras['phases'].__globals__
        session = {'fixture_session': lambda path: contextlib.nullcontext()}
        with tempfile.TemporaryDirectory() as tmp, mock.patch.dict(module, stores=session), \
                mock.patch.dict(os.environ, AGENT_DEVICE='agent'), mock.patch('subprocess.run') as run:
            for visuals in (False, True):
                extras['phases'](Path(tmp), visuals)[0][1]()
        plain, shots = (call.args[0] for call in run.call_args_list)
        self.assertNotIn('--visuals', plain)
        self.assertEqual(['--visuals', '--agent', 'agent'], shots[-3:])
        self.assertEqual(plain, shots[:-3])

    def write(self, root, name, value):
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value))

    def test_each_record_is_equal_differs_or_missing(self):
        with tempfile.TemporaryDirectory() as tmp:
            output, baseline = Path(tmp, 'output'), Path(tmp, 'baseline')
            for name, value in (('a/same.json', {'n': 1}), ('a/changed.json', {'n': 1}), ('gone.json', [])):
                self.write(baseline, name, value)
            self.write(output, 'a/same.json', {'n': 1})
            self.write(output, 'a/changed.json', {'n': 2})
            verdicts = extras['compare'](output, baseline, ['a/same.json', 'a/changed.json', 'gone.json'])
        self.assertEqual({'a/same.json': 'equal', 'a/changed.json': 'differs', 'gone.json': 'missing'}, verdicts)

    def test_the_summary_counts_then_names_failures_and_unequal_records(self):
        lines = extras['summary']({'panels-rust': 'RuntimeError'},
                                  {'a.json': 'equal', 'b.json': 'differs', 'c.json': 'missing'})
        self.assertEqual(['records 3: 1 equal, 1 differ, 1 missing; phases failed 1',
                          'failed panels-rust RuntimeError', 'differs b.json', 'missing c.json'], lines)

    def run_main(self, tmp, steps, *flags):
        baseline, output = Path(tmp, 'baseline'), Path(tmp, 'output')
        names = [f'r{i}.json' for i in range(extras['RECORDS'])]
        self.write(baseline, extras['MANIFEST'], {'files': names})
        for name in names:
            self.write(baseline, name, {'name': name})
        main = extras['main']
        fake = {'phases': lambda out, visuals: [(name, lambda run=run: run(out)) for name, run in steps]}
        argv = ['acceptance-extras.py', str(output), '--baseline', str(baseline), *flags]
        with mock.patch.dict(main.__globals__, fake), mock.patch.object(sys, 'argv', argv), \
                mock.patch.dict(os.environ, AGENT_DEVICE='agent', DEVICE_BASELINE='baseline'), \
                contextlib.redirect_stdout(io.StringIO()):
            main()
        return output

    def records(self, out, names):
        for name in names:
            self.write(out, name, {'name': name})

    def test_main_keeps_going_and_reports_every_record_before_failing(self):
        names = [f'r{i}.json' for i in range(extras['RECORDS'])]
        steps = [('first', lambda out: self.records(out, names[:3])), ('second', lambda out: failing(RuntimeError)()),
                 ('third', lambda out: self.records(out, names[4:]))]
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(SystemExit) as exit_:
                self.run_main(tmp, steps, '--keep-going')
            report = json.loads(Path(tmp, 'output', 'verdicts.json').read_text())
        self.assertEqual({'second': 'RuntimeError'}, report['failed'])
        self.assertEqual(['r3.json'], [n for n, v in report['records'].items() if v != 'equal'])
        self.assertIn('missing r3.json', str(exit_.exception))

    def test_main_passes_when_every_record_is_equal(self):
        names = [f'r{i}.json' for i in range(extras['RECORDS'])]
        with tempfile.TemporaryDirectory() as tmp:
            output = self.run_main(tmp, [('all', lambda out: self.records(out, names))])
            report = json.loads((output / extras['MANIFEST']).read_text())
            verdicts = json.loads((output / 'verdicts.json').read_text())
        self.assertEqual(names, report['files'])
        self.assertEqual({}, verdicts['failed'])


class AppFiles:
    """The app's files as run-as sees them: a path to its contents, and the shell commands on them."""

    def __init__(self, files):
        self.files = dict(files)
        self.saved = {}

    def shell(self, *args):
        if args[0] != 'run-as':
            return ''
        command, *paths = args[2:]
        if command == 'sha256sum':
            return f'{hash(self.files[paths[0]]) & 0xffff:x}  {paths[0]}'
        if command == 'cp':
            self.files[paths[1]] = self.files[paths[0]]
        elif command == 'rm':
            self.files = {path: data for path, data in self.files.items()
                          if path != paths[-1] and not path.startswith(paths[-1] + '/')}
        return ''

    def save(self, name, data):
        self.saved[name] = data


class HistoryBaselineTests(unittest.TestCase):
    """The replay's clipboard history comes back as it was, from Room's files or the store that holds it now."""

    def replay(self, files, changes):
        device = AppFiles(files)
        module = extras['room_baseline'].__wrapped__.__globals__
        with mock.patch.dict(module, exists=lambda d, path: path in d.files):
            with extras['room_baseline'](device, 'rust'):
                device.files.update(changes)
        return device

    def test_the_store_is_restored_when_the_replay_adds_a_clip(self):
        device = self.replay({'no_backup/clipboard.store': 'empty history'},
                             {'no_backup/clipboard.store': 'one clip taken from the system clipboard'})
        self.assertEqual({'no_backup/clipboard.store': 'empty history'}, device.files)
        self.assertTrue(device.saved['room-restoration.json']['identical'])

    def test_files_the_replay_creates_are_removed(self):
        device = self.replay({}, {'no_backup/clipboard.store': 'a new store', 'databases/clipboard_history': 'room'})
        self.assertEqual({}, device.files)
        self.assertIn('no_backup/clipboard.store', device.saved['room-restoration.json']['before'])


if __name__ == '__main__':
    unittest.main()
