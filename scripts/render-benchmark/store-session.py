"""Run device checks from one known dictionary state, and say which (E39).

python3 -I scripts/render-benchmark/store-session.py OUTPUT [--dictionary fixture|device] -- COMMAND [ARG ...]

The app keeps the words it learned and the words it was told to keep as typed in two files.
`fixture`, the default, puts the device's own copies aside inside the app's files, installs the
committed fixture, and afterwards puts the device's copies back, checked by hash. `device` runs
with whatever the device holds and changes nothing. Either way the session prints the state it
used, as the state's name and each file's SHA-256, and writes the full hashes to OUTPUT. No
file's contents are read, logged or saved.

A session inside another, such as a check run by typing-suite.py, reports the enclosing state
and changes nothing. A copy left aside by an interrupted run is put back before anything else.
Device unavailability is a hard failure, never a successful restoration. Keep agent-device idle
during replay commands.
"""
import argparse
from contextlib import contextmanager
import hashlib
import json
import os
from pathlib import Path
import runpy
import shlex
import subprocess
import sys

PKG = 'com.jtn0123.audiowhisper.keyboard'
IME = PKG + '/dev.patrickgold.florisboard.FlorisImeService'
FIXTURE = Path(__file__).resolve().with_name('store-fixture')
NAMES = ('learned-words.txt', 'kept-as-typed.txt')
# adb calls with timeouts stretched by the host's load, a timed-out force-stop retried (E40).
STEADY = runpy.run_path(str(Path(__file__).with_name('device_steady.py')))
STATES = ('fixture', 'device')
ENCLOSING = 'AW_DICTIONARY_STATE'
ABSENT = 'absent'
ASIDE = 'files/dictionary-aside'
EACH = 'for n in ' + ' '.join(NAMES) + '; do '
# The copy is made in ASIDE.new and renamed only once whole, so ASIDE is never a partial copy.
# A file the device lacks is recorded by a marker, so that putting back removes it again.
PUT_ASIDE = ('set -e; mkdir -p files; rm -rf ' + ASIDE + '.new; [ ! -e ' + ASIDE + ' ]; mkdir ' + ASIDE
             + '.new; ' + EACH + 'if [ -e files/$n ]; then cat files/$n > ' + ASIDE + '.new/$n; else : > '
             + ASIDE + '.new/$n.' + ABSENT + '; fi; done; mv ' + ASIDE + '.new ' + ASIDE)
PUT_BACK = ('set -e; ' + EACH + 'if [ -e ' + ASIDE + '/$n.' + ABSENT + ' ]; then rm -f files/$n; '
            'else cat ' + ASIDE + '/$n > files/$n; fi; done')
# Drops a partial copy, which the files it was copied from still match, and says whether a whole one exists.
FIND_ASIDE = 'rm -rf ' + ASIDE + '.new; if [ -d ' + ASIDE + ' ]; then echo aside; fi'


def hash_script(directory):
    """Prints each file's SHA-256 and name, or `absent` and its name; never its contents."""
    return ('set -e; ' + EACH + 'if [ -e ' + directory + '/$n ]; then sha256sum ' + directory + '/$n; else echo '
            + ABSENT + ' ' + directory + '/$n; fi; done')


def describe(hashes):
    return ' '.join(name + ' ' + hashes[name][:12] for name in NAMES)


class Stores:
    def __init__(self, output):
        self.serial = os.environ['ANDROID_SERIAL']
        if self.serial == 'emulator-5554':
            raise ValueError('Reserved emulator')
        self.output = Path(output)
        self.output.mkdir(parents=True, exist_ok=True)
        self.expected = {name: hashlib.sha256((FIXTURE / name).read_bytes()).hexdigest() for name in NAMES}
        self.record = {}

    def adb(self, *args, **kwargs):
        return STEADY['adb'](self.serial, *args, timeout=30, **kwargs)

    def run_as(self, script, **kwargs):
        return self.adb('shell', 'run-as ' + PKG + ' sh -c ' + shlex.quote(script), **kwargs)

    def stop(self):
        self.adb('shell', 'am', 'force-stop', PKG)

    def hashes(self, directory='files'):
        found = {}
        for line in self.run_as(hash_script(directory)).decode().splitlines():
            digest, _, path = line.partition(' ')
            found[path.strip().rpartition('/')[2]] = digest
        if set(found) != set(NAMES) or any(len(d) != 64 and d != ABSENT for d in found.values()):
            raise RuntimeError('Dictionary hash listing has an unexpected shape')
        return found

    def save(self, key, hashes):
        self.record[key] = hashes
        (self.output / 'dictionary.json').write_text(json.dumps(self.record, indent=2) + '\n')

    def restore_baseline(self, phase):
        baseline = Path(os.environ['DEVICE_BASELINE'])
        state = json.loads((baseline / 'baseline.json').read_text())
        if state['serial'] != self.serial:
            raise ValueError('Restore baseline belongs to another device')
        prefs = (baseline / 'preferences.jetpref').read_bytes()
        if hashlib.sha256(prefs).hexdigest() != state['preferences_sha256']:
            raise ValueError('Restore baseline hash changed')
        path = 'jetpref_datastore/florisboard-app-prefs.jetpref'
        self.run_as('cat > ' + path, input=prefs)
        actual = self.adb('shell', 'run-as', PKG, 'sha256sum', path).decode().split()[0]
        if actual != state['preferences_sha256']:
            raise RuntimeError('Preference restoration hash mismatch')
        for key, value in state['accessibility'].items():
            self.adb('shell', 'settings', 'delete' if value == 'null' else 'put',
                     'secure', key, *([] if value == 'null' else [value]))
        access = {key: self.adb('shell', 'settings', 'get', 'secure', key).decode().strip()
                  for key in state['accessibility']}
        if access != state['accessibility']:
            raise RuntimeError('Accessibility restoration mismatch')
        self.adb('shell', 'pm', 'grant', PKG, 'android.permission.RECORD_AUDIO')
        (self.output / ('state-' + phase + '.json')).write_text(
            json.dumps({'preferences_sha256': actual, 'accessibility': access}, indent=2) + '\n')

    def install(self, phase):
        """Installs the fixture over whatever the device holds, with the app stopped."""
        self.stop()
        if os.environ.get('DEVICE_BASELINE'):
            self.restore_baseline(phase)
        for name in NAMES:
            self.run_as('cat > files/' + name, input=(FIXTURE / name).read_bytes())
        self.save('fixture-' + phase, self.verify())
        self.adb('shell', 'ime', 'set', IME)

    def verify(self):
        actual = self.hashes()
        if actual != self.expected:
            raise RuntimeError('Canonical store hash verification failed')
        return actual

    def put_aside(self):
        """Copies the device's own files aside, with the app stopped, and returns their hashes."""
        self.stop()
        own = self.hashes()
        self.run_as(PUT_ASIDE)
        if self.hashes(ASIDE) != own:
            raise RuntimeError('The put-aside copy differs from the files it was copied from')
        return own

    def put_back(self):
        """Puts back a copy left aside, checked by hash, and returns its hashes; None if there is none."""
        if self.run_as(FIND_ASIDE).decode().split() != ['aside']:
            return None
        self.stop()
        aside = self.hashes(ASIDE)
        self.run_as(PUT_BACK)
        if self.hashes() != aside:
            raise RuntimeError('The files put back differ from their put-aside copy')
        self.run_as('rm -r ' + ASIDE)
        return aside


def report(stores, key, hashes, state='', note=''):
    """Prints one line: what the hashes are, the state's name, and each file's name and hash."""
    stores.save(key, hashes)
    print('dictionary ' + key + ': ' + (state + ' ' if state else '') + describe(hashes) + note, flush=True)


@contextmanager
def dictionary_session(output, state='fixture'):
    """Runs its body from `state`, printing the state by name and hash, and leaves the device's own files."""
    if state not in STATES:
        raise ValueError('Unknown dictionary state')
    stores = Stores(output)
    if enclosing := os.environ.get(ENCLOSING):
        if enclosing.split()[0] != state:
            raise ValueError('An enclosing session already runs from another dictionary state')
        print('dictionary state: ' + enclosing + ' (enclosing session)', flush=True)
        yield stores
        return
    if recovered := stores.put_back():
        report(stores, 'recovered', recovered, note=' (left aside by an interrupted run)')
    if state == 'device':
        yield from device_state(stores)
        return
    own = stores.put_aside()
    report(stores, 'aside', own)
    try:
        stores.install('before')
        used = stores.verify()
        with announced('fixture', used):
            report(stores, 'state', used, 'fixture')
            yield stores
    finally:
        if os.environ.get('DEVICE_BASELINE'):
            stores.stop()
            stores.restore_baseline('restored')
        restored = stores.put_back()
        if restored != own:
            raise RuntimeError('The device\'s own dictionary was not put back')
        report(stores, 'restored', restored)
        stores.adb('shell', 'ime', 'set', IME)


def device_state(stores):
    used = stores.hashes()
    with announced('device', used):
        report(stores, 'state', used, 'device')
        try:
            yield stores
        finally:
            report(stores, 'after', stores.hashes(), 'device')


@contextmanager
def announced(state, hashes):
    """Tells sessions this one encloses, including those of child processes, which state it uses."""
    os.environ[ENCLOSING] = state + ' ' + describe(hashes)
    try:
        yield
    finally:
        del os.environ[ENCLOSING]


def fixture_session(output):
    return dictionary_session(output, 'fixture')


def add_dictionary_option(parser):
    parser.add_argument('--dictionary', choices=STATES, default='fixture',
                        help='run from the committed fixture (default) or from the device\'s own words')


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('output')
    add_dictionary_option(parser)
    # Split at the first `--` by hand: argparse would hand the command's own options to this parser.
    argv = sys.argv[1:]
    split = argv.index('--') if '--' in argv else len(argv)
    args, command = parser.parse_args(argv[:split]), argv[split + 1:]
    with dictionary_session(args.output, args.dictionary):
        if command:
            result = subprocess.run(command, check=False)
            if result.returncode:
                raise SystemExit(result.returncode)
    print('Dictionary session finished; the device\'s own files are in place')


if __name__ == '__main__':
    main()
