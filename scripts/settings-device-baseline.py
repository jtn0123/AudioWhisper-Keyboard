#!/usr/bin/env python3
"""Private baseline of an aw_keyboard_ssd or aw_keyboard emulator for the settings tests.

The baseline is the keyboard app's preference, learned-word and kept-as-typed files plus the
Android settings the tests touch: input methods, accessibility, font scale, rotation,
animations, Do Not Disturb, dark mode, the display density override and the keyboard's log tags.
Output and receipts name which parts differ, never a stored value or any text. A baseline that
records no density came from before it was kept, when the display had no override.

It also holds what a failed step can leave behind (E91): editor workspaces, import workspaces and
installed theme extensions, each as a count and a digest of its listing, never a name. The tests
neither restore nor need these, so a difference is a leftover to remove by hand. A baseline
captured before them expects each to be empty.

Each AVD keeps its own baseline: capture records the AVD, and --verify and --restore refuse a
baseline from the other one. A baseline that records none came from aw_keyboard_ssd, the only
AVD taken before. emulator-5554 is refused before any adb call, so its AVD is never even asked
for, and so is any serial but emulator-PORT: a network serial could reach it under another name.

  SERIAL DIR            capture: save the baseline to DIR, which must not hold one yet, then
                        mute every stream. A baseline is never replaced.
  SERIAL DIR --verify   check only: fail, naming the parts, if the device differs from DIR or a
                        stream is not muted. Changes nothing, so it can't fix a difference.
  SERIAL DIR --restore  put back whatever differs from DIR, mute every stream, then check as
                        --verify does. Leave any text field first: the app is stopped when its
                        files are put back. After the app is installed again, Android 16 may
                        start no keyboard until the app has run once (E126), so when the
                        keyboard's process does not appear, the app is opened once and sent
                        home, and its files and the keyboard are put back again.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
import subprocess
import sys
import time

PKG = 'com.jtn0123.audiowhisper.keyboard'
IME = PKG + '/dev.patrickgold.florisboard.FlorisImeService'
FILES = ['jetpref_datastore/florisboard-app-prefs.jetpref', 'files/learned-words.txt', 'files/kept-as-typed.txt']
KEYS = {'secure': ['default_input_method', 'enabled_input_methods', 'enabled_accessibility_services', 'accessibility_enabled'],
        'system': ['font_scale', 'accelerometer_rotation', 'user_rotation'],
        'global': ['window_animation_scale', 'transition_animation_scale', 'animator_duration_scale', 'zen_mode']}
PROPERTIES = ['log.tag.aw-profile', 'log.tag.aw-settings', 'log.tag.aw-compose']
SILENT = {1: 0, 2: 0, 3: 0, 5: 0, 4: 1, 10: 1}
COMPARED = ('serial', 'secure', 'system', 'global', 'night', 'density', 'properties', 'files')
# What a baseline expects for a part it does not record: no density override.
UNRECORDED = {'density': ''}
TREES = {'editor': 'no_backup/editor', 'importer': 'cache/importer', 'themes': 'files/ime/theme'}
AVDS = ('aw_keyboard_ssd', 'aw_keyboard')
# What a baseline that records no AVD came from.
LEGACY_AVD = 'aw_keyboard_ssd'
RESERVED = 'emulator-5554'


class Device:
    def __init__(self, serial):
        if serial == RESERVED or not re.fullmatch(r'emulator-[0-9]+', serial):
            raise ValueError('Only an emulator-PORT serial, never emulator-5554')
        self.serial = serial
        self.avd = self.adb('emu', 'avd', 'name').decode().splitlines()[0].strip()
        if self.avd not in AVDS:
            raise ValueError('This baseline is only for the aw_keyboard_ssd and aw_keyboard AVDs')

    def adb(self, *arguments, input=None):
        return subprocess.run(['adb', '-s', self.serial, *arguments], input=input,
                              check=True, capture_output=True, timeout=40).stdout

    def shell(self, *words, input=None):
        """One quoted command line, so a value holding `;` or nothing at all arrives whole."""
        return self.adb('shell', shlex.join(words), input=input).decode().strip()

    def read(self, path):
        return self.adb('exec-out', 'run-as', PKG, 'cat', path)

    def write(self, path, data):
        self.shell('run-as', PKG, 'sh', '-c', 'cat > ' + shlex.quote(path), input=data)

    def pid(self):
        return self.adb('shell', f'pidof {PKG} || true').decode().strip()


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def tree_script(path):
    """The shell command, run as the app, that lists a tree: each folder, and each file's hash."""
    return (f'cd {shlex.quote(path)} 2>/dev/null || exit 0; '
            'find . -mindepth 1 -type d; find . -type f -exec sha256sum {} +')


def summary(listing):
    """A tree's count of top-level entries, and a digest of its listing: all a receipt may hold."""
    lines = sorted(line for line in listing.splitlines() if './' in line)
    tops = {line.split('./', 1)[1].split('/', 1)[0] for line in lines}
    return {'count': len(tops), 'sha256': sha256('\n'.join(lines).encode())}


def trees(run):
    """Each tree's summary. `run` takes a shell command, runs it as the app and returns its output."""
    return {name: summary(run(tree_script(path))) for name, path in TREES.items()}


def leftovers(actual, original):
    """The trees that differ from the baseline's, or from empty for a baseline that holds none."""
    expected = original.get('trees', {})
    return [name for name in TREES if actual[name] != expected.get(name, summary(''))]


def density(device):
    """The display's density override, or '' for none: `wm density` also prints the physical one."""
    found = re.search(r'Override density: (\d+)', device.shell('wm', 'density'))
    return found.group(1) if found else ''


def snapshot(device):
    """The device's side of the baseline, and the bytes of each app file."""
    data = {path: device.read(path) for path in FILES}
    state = {'serial': device.serial, 'avd': device.avd,
             'files': {path: {'file': f'file-{index}', 'sha256': sha256(data[path])} for index, path in enumerate(FILES)},
             'properties': {key: device.shell('getprop', key) for key in PROPERTIES},
             'night': device.shell('cmd', 'uimode', 'night'),
             'density': density(device),
             'trees': trees(lambda script: device.shell('run-as', PKG, 'sh', '-c', script))}
    for namespace, keys in KEYS.items():
        state[namespace] = {key: device.shell('settings', 'get', namespace, key) for key in keys}
    return state, data


def mute(device, apply):
    for stream, volume in SILENT.items():
        if apply:
            device.shell('cmd', 'audio', 'set-volume', str(stream), str(volume))
        if not device.shell('cmd', 'audio', 'get-stream-volume', str(stream)).endswith(f'-> {volume}'):
            raise RuntimeError(f'Stream {stream} is not at volume {volume}')


def capture(device, directory):
    state, data = snapshot(device)
    targets = [directory / 'baseline.json'] + [directory / entry['file'] for entry in state['files'].values()]
    if any(target.exists() for target in targets):
        raise ValueError('Baseline already exists; never replace it')
    directory.mkdir(parents=True, exist_ok=True)
    directory.chmod(0o700)
    for path, entry in state['files'].items():
        destination = directory / entry['file']
        destination.write_bytes(data[path])
        destination.chmod(0o600)
    (directory / 'baseline.json').write_text(json.dumps(state, indent=2) + '\n')
    mute(device, apply=True)
    return 'Private baseline captured; all streams muted and verified'


def load(device, directory):
    """DIR's baseline, refused unless it came from the device's AVD. The refusal names neither AVD."""
    original = json.loads((directory / 'baseline.json').read_text())
    if original.get('avd', LEGACY_AVD) != device.avd:
        raise ValueError("This baseline belongs to another AVD; capture this one's own")
    return original


def verify(device, original):
    state, _ = snapshot(device)
    differing = [key for key in COMPARED if state[key] != original.get(key, UNRECORDED.get(key))]
    differing += ['tree ' + name for name in leftovers(state['trees'], original)]
    if differing:
        raise RuntimeError('Baseline mismatch: ' + ', '.join(differing))
    mute(device, apply=False)
    return 'Baseline verified'


def waited(check, timeout):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        if check():
            return True
        time.sleep(.2)
    return False


def wait(check, message, timeout):
    if not waited(check, timeout):
        raise RuntimeError(message)


# The app's launcher entry, opened as the launcher opens it, by its component, then the home screen. An intent
# naming only the package resolves to nothing: a launcher entry's filter has no DEFAULT category.
LAUNCHER = 'dev.patrickgold.florisboard.SettingsLauncherAlias'
LAUNCH = ('am', 'start', '-W', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.LAUNCHER',
          '-n', PKG + '/' + LAUNCHER)
HOME = ('am', 'start', '-W', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.HOME')


def start_keyboard(device, original, directory):
    """Waits for the keyboard's process once it is set. After its APK is installed again, Android 16
    (API 36) may start no keyboard until the app has run once, and setting the keyboard it already
    has changes nothing (E126). So when the process does not appear, the app is opened once and sent
    home, which is what it took by hand; then its files are put back again, as opening it can
    write them, and the keyboard is set again."""
    if waited(device.pid, timeout=12):
        return
    print('The keyboard did not start, so the app is opened once to start it (E126).', file=sys.stderr)
    device.shell(*LAUNCH)
    device.shell(*HOME)
    restore_files(device, original, directory)
    device.shell('ime', 'set', IME)
    wait(device.pid, 'The original keyboard did not start, even after the app was opened once', timeout=12)


def restore_settings(device, original):
    """Each Android setting back as it was, all but the keyboard, which goes last."""
    for namespace in KEYS:
        for key, value in original[namespace].items():
            if key == 'default_input_method' or device.shell('settings', 'get', namespace, key) == value:
                continue
            if value == 'null':
                device.shell('settings', 'delete', namespace, key)
            else:
                device.shell('settings', 'put', namespace, key, value)
    if device.shell('cmd', 'uimode', 'night') != original['night']:
        device.shell('cmd', 'uimode', 'night', original['night'].rsplit(':', 1)[1].strip())
    wanted = original.get('density', UNRECORDED['density'])
    if density(device) != wanted:
        device.shell('wm', 'density', wanted or 'reset')
        if not wanted:
            # `wm density reset` leaves the override's setting behind, empty: a device never given one has none.
            device.shell('settings', 'delete', 'secure', 'display_density_forced')
    for key, value in original['properties'].items():
        if device.shell('getprop', key) != value:
            device.shell('setprop', key, value)


def restore_files(device, original, directory):
    """The app's files back, written while its process is dead.

    A process alive across the write keeps the old values in memory, and Jetpref's next write
    (any preference, the whole file) puts them back over the restored bytes; SettingsDevice
    in render-benchmark/settings_ui_device.py restores the same way for the same reason.
    """
    saved = {}
    for path, entry in original['files'].items():
        saved[path] = (directory / entry['file']).read_bytes()
        if sha256(saved[path]) != entry['sha256']:
            raise RuntimeError('The saved copy of an app file changed')
    if all(sha256(device.read(path)) == entry['sha256'] for path, entry in original['files'].items()):
        return
    for _ in range(5):
        device.shell('am', 'force-stop', PKG)
        for path, data in saved.items():
            device.write(path, data)
        if not device.pid():
            return
    raise RuntimeError('The app restarted during every file restoration')


def restore(device, directory, original):
    if original['serial'] != device.serial:
        raise ValueError('This baseline was captured on another device')
    restore_settings(device, original)
    restore_files(device, original, directory)
    # Bound again even when unchanged, as Android can replace a stopped keyboard. Its process
    # then starts from the restored files; any startup writes land before they are checked.
    ime = original['secure']['default_input_method']
    device.shell('ime', 'set', ime)
    if ime == IME:
        start_keyboard(device, original, directory)
    def settled():
        before = [device.read(path) for path in FILES]
        time.sleep(1.5)
        return before == [device.read(path) for path in FILES]
    wait(settled, 'The restored files kept changing', timeout=20)
    mute(device, apply=True)
    return verify(device, original).replace('verified', 'restored and verified')


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('serial', metavar='SERIAL',
                        help='an aw_keyboard_ssd or aw_keyboard emulator, as emulator-PORT; never emulator-5554')
    parser.add_argument('directory', metavar='DIR', type=Path, help='the private baseline directory, under .device-backup/')
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--verify', action='store_true', help='check the device against DIR; changes nothing')
    mode.add_argument('--restore', action='store_true', help='put back what differs from DIR, then check')
    args = parser.parse_args()
    device = Device(args.serial)
    if not (args.verify or args.restore):
        print(capture(device, args.directory))
        return
    original = load(device, args.directory)
    print(restore(device, args.directory, original) if args.restore else verify(device, original))


if __name__ == '__main__':
    main()
