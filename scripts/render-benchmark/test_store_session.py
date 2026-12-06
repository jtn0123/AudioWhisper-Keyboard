"""Check the dictionary session against a fake device: which state it says it used, and that the
device's own files come back byte for byte (E39). Needs no emulator, so the gate runs it."""
from contextlib import redirect_stdout
import hashlib
import io
import os
from pathlib import Path
import runpy
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
session = runpy.run_path(str(HERE / 'store-session.py'))
NAMES = session['NAMES']
FIXTURE = {name: (session['FIXTURE'] / name).read_bytes() for name in NAMES}
# Stands in for `adb -s SERIAL shell ...`: `run-as PKG ...` runs in the app's directory, as on a
# device; the other shell commands only leave a line in the log. A script equal to FAKE_SKIP
# reports success without running, as a write that never landed would.
FAKE_ADB = '''#!{python} -I -B
import os, shlex, subprocess, sys
words = shlex.split(' '.join(sys.argv[4:]))
with open(os.environ['FAKE_LOG'], 'a') as log:
    log.write(words[0] + ' ' + words[1] + (' ' + words[4] if words[2:4] == ['sh', '-c'] else '') + '\\n')
if words[2:4] == ['sh', '-c'] and words[4] == os.environ.get('FAKE_SKIP'):
    sys.exit(0)
if words[:2] == ['run-as', {pkg!r}]:
    sys.exit(subprocess.run(words[2:], cwd=os.environ['FAKE_APP']).returncode)
sys.exit(0 if words[0] in ('am', 'ime', 'pm', 'settings') else 2)
'''
FAKE_SHA256SUM = '''#!{python} -I -B
import hashlib, sys
for path in sys.argv[1:]:
    print(hashlib.sha256(open(path, 'rb').read()).hexdigest() + '  ' + path)
'''
OWN = {'learned-words.txt': b'device word one\n', 'kept-as-typed.txt': b'device word two\n'}


def short(data):
    return hashlib.sha256(data).hexdigest()[:12]


class StoreSessionTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.app = self.root / 'app'
        (self.app / 'files').mkdir(parents=True)
        bin_dir = self.root / 'bin'
        bin_dir.mkdir()
        for name, text in (('adb', FAKE_ADB), ('sha256sum', FAKE_SHA256SUM)):
            (bin_dir / name).write_text(text.format(python=sys.executable, pkg=session['PKG']))
            (bin_dir / name).chmod(0o755)
        self.log = self.root / 'adb.log'
        env = {'ANDROID_SERIAL': 'emulator-fake', 'FAKE_APP': str(self.app), 'FAKE_LOG': str(self.log),
               'PATH': str(bin_dir) + os.pathsep + os.environ['PATH']}
        patcher = patch.dict(os.environ, env)
        patcher.start()
        self.addCleanup(patcher.stop)
        for name in ('DEVICE_BASELINE', session['ENCLOSING']):
            os.environ.pop(name, None)

    def own(self, names=NAMES):
        for name in names:
            (self.app / 'files' / name).write_bytes(OWN[name])

    def files(self):
        return {name: (path.read_bytes() if (path := self.app / 'files' / name).exists() else None)
                for name in NAMES}

    def run_session(self, state, body=lambda stores: None):
        out = io.StringIO()
        with redirect_stdout(out), session['dictionary_session'](self.root / 'out', state) as stores:
            body(stores)
        return out.getvalue()

    def calls(self):
        return self.log.read_text().splitlines() if self.log.exists() else []

    def test_fixture_runs_from_the_fixture_and_puts_the_devices_own_files_back(self):
        self.own()
        seen = {}
        printed = self.run_session('fixture', lambda stores: seen.update(
            files=self.files(), enclosing=os.environ[session['ENCLOSING']]))
        self.assertEqual(seen['files'], FIXTURE)
        self.assertEqual(self.files(), OWN)
        self.assertFalse((self.app / 'files' / 'dictionary-aside').exists())
        state = ('fixture learned-words.txt ' + short(FIXTURE['learned-words.txt'])
                 + ' kept-as-typed.txt ' + short(FIXTURE['kept-as-typed.txt']))
        self.assertIn('dictionary state: ' + state + '\n', printed)
        self.assertEqual(seen['enclosing'], state)
        own = 'learned-words.txt ' + short(OWN['learned-words.txt']) + ' kept-as-typed.txt ' + short(OWN['kept-as-typed.txt'])
        self.assertIn('dictionary aside: ' + own + '\n', printed)
        self.assertIn('dictionary restored: ' + own + '\n', printed)
        self.assertNotIn(session['ENCLOSING'], os.environ)

    def steps(self):
        """The calls that stop the app or change its files, in order."""
        names = {session['PUT_ASIDE']: 'put-aside', session['PUT_BACK']: 'put-back'}
        prefix = 'run-as ' + session['PKG'] + ' '
        found = []
        for call in self.calls():
            script = call[len(prefix):] if call.startswith(prefix) else ''
            step = 'stop' if call == 'am force-stop' else names.get(script, 'install' if script.startswith('cat > files/') else '')
            found += [step] if step else []
        return found

    def test_the_app_is_stopped_before_its_files_are_copied_or_swapped(self):
        self.own()
        self.run_session('fixture')
        self.assertEqual(self.steps(), ['stop', 'put-aside', 'stop', 'install', 'install', 'stop', 'put-back'])

    def test_a_file_the_device_lacked_is_removed_again(self):
        self.own(['learned-words.txt'])
        printed = self.run_session('fixture', lambda stores: self.assertEqual(self.files(), FIXTURE))
        self.assertEqual(self.files(), {'learned-words.txt': OWN['learned-words.txt'], 'kept-as-typed.txt': None})
        self.assertIn('kept-as-typed.txt absent\n', printed)

    def test_the_body_failing_still_puts_the_files_back(self):
        self.own()

        def body(stores):
            raise RuntimeError('check failed')
        with self.assertRaisesRegex(RuntimeError, 'check failed'):
            self.run_session('fixture', body)
        self.assertEqual(self.files(), OWN)
        self.assertNotIn(session['ENCLOSING'], os.environ)

    def test_device_runs_from_what_the_device_holds_and_reports_it_before_and_after(self):
        self.own()
        learned = b'device word one\nlearned in the run\n'
        seen = {}

        def body(stores):
            seen['files'] = self.files()
            (self.app / 'files' / 'learned-words.txt').write_bytes(learned)
        printed = self.run_session('device', body)
        self.assertEqual(seen['files'], OWN)
        self.assertEqual(self.files()['learned-words.txt'], learned)
        self.assertIn('dictionary state: device learned-words.txt ' + short(OWN['learned-words.txt']), printed)
        self.assertIn('dictionary after: device learned-words.txt ' + short(learned), printed)
        self.assertEqual(self.steps(), [])

    def test_a_session_inside_another_reports_the_enclosing_state_and_changes_nothing(self):
        self.own()
        inner = {}

        def body(stores):
            calls = len(self.calls())
            inner['printed'] = self.run_session('fixture', lambda s: inner.update(files=self.files()))
            inner['calls'] = self.calls()[calls:]
            with self.assertRaisesRegex(ValueError, 'another dictionary state'):
                self.run_session('device')
        self.run_session('fixture', body)
        self.assertEqual(inner['files'], FIXTURE)
        self.assertEqual(inner['calls'], [])
        self.assertRegex(inner['printed'], r'^dictionary state: fixture learned-words.txt \w{12} '
                                           r'kept-as-typed.txt \w{12} \(enclosing session\)\n$')
        self.assertEqual(self.files(), OWN)

    def test_a_copy_left_aside_by_an_interrupted_run_is_put_back_first(self):
        self.own()
        stores = session['Stores'](self.root / 'interrupted')
        stores.put_aside()
        stores.install('before')
        self.assertEqual(self.files(), FIXTURE)
        seen = {}
        printed = self.run_session('device', lambda s: seen.update(files=self.files()))
        self.assertEqual(seen['files'], OWN)
        self.assertIn('dictionary recovered: learned-words.txt ' + short(OWN['learned-words.txt']), printed)
        self.assertIn('(left aside by an interrupted run)', printed)
        self.assertFalse((self.app / 'files' / 'dictionary-aside').exists())

    def test_a_partial_copy_is_dropped_and_never_put_back(self):
        self.own()
        partial = self.app / 'files' / 'dictionary-aside.new'
        partial.mkdir()
        (partial / 'learned-words.txt').write_bytes(b'half a co')
        printed = self.run_session('fixture')
        self.assertNotIn('recovered', printed)
        self.assertFalse(partial.exists())
        self.assertEqual(self.files(), OWN)

    def test_a_failed_put_back_leaves_the_copy_aside_for_the_next_run(self):
        self.own()
        copy = self.app / 'files' / 'dictionary-aside' / 'learned-words.txt'
        with self.assertRaises(subprocess.CalledProcessError):
            self.run_session('fixture', lambda stores: copy.chmod(0o000))
        self.assertTrue(copy.parent.exists())
        copy.chmod(0o644)
        printed = self.run_session('device')
        self.assertIn('(left aside by an interrupted run)', printed)
        self.assertEqual(self.files(), OWN)

    def test_a_put_back_that_did_not_land_is_caught_and_leaves_the_copy_aside(self):
        self.own()
        os.environ['FAKE_SKIP'] = session['PUT_BACK']
        with self.assertRaisesRegex(RuntimeError, 'differ from their put-aside copy'):
            self.run_session('fixture')
        self.assertTrue((self.app / 'files' / 'dictionary-aside').exists())
        del os.environ['FAKE_SKIP']
        self.run_session('device')
        self.assertEqual(self.files(), OWN)

    def test_a_put_aside_that_did_not_land_stops_before_the_fixture_goes_in(self):
        self.own()
        os.environ['FAKE_SKIP'] = session['PUT_ASIDE']
        with self.assertRaisesRegex(RuntimeError, 'differs from the files it was copied from'):
            self.run_session('fixture', lambda stores: self.fail('the check ran without a copy aside'))
        self.assertEqual(self.files(), OWN)

    def test_a_copy_that_went_during_the_run_fails_the_session(self):
        self.own()

        def body(stores):
            for path in (self.app / 'files' / 'dictionary-aside').iterdir():
                path.unlink()
            (self.app / 'files' / 'dictionary-aside').rmdir()
        with self.assertRaisesRegex(RuntimeError, 'was not put back'):
            self.run_session('fixture', body)

    def test_nothing_printed_or_saved_holds_a_files_contents(self):
        self.own()
        printed = self.run_session('fixture') + self.run_session('device')
        saved = b''.join(path.read_bytes() for path in (self.root / 'out').iterdir())
        # assertFalse, so that a failure prints no file's contents either.
        for data in [*OWN.values(), FIXTURE['learned-words.txt']]:
            for line in data.splitlines():
                self.assertFalse(line.decode() in printed, 'a line of a file was printed')
                self.assertFalse(line in saved, 'a line of a file was saved')

    def test_the_command_line_runs_a_command_whose_own_session_sees_the_enclosing_state(self):
        self.own()
        script = str(HERE / 'store-session.py')
        inner = [sys.executable, '-I', '-B', script, str(self.root / 'inner')]
        result = subprocess.run([sys.executable, '-I', '-B', script, str(self.root / 'outer'), '--dictionary', 'device',
                                 '--', *inner, '--dictionary', 'device'], capture_output=True, text=True, check=True)
        lines = result.stdout.splitlines()
        self.assertTrue(lines[0].startswith('dictionary state: device learned-words.txt '))
        self.assertTrue(lines[1].endswith('(enclosing session)'))
        self.assertTrue(lines[-2].startswith('dictionary after: device '))
        self.assertEqual(self.files(), OWN)


if __name__ == '__main__':
    unittest.main()
