"""Unit tests for what a failed settings step leaves behind (E91): the trees that
scripts/settings-device-baseline.py records, its --verify, and SettingsDevice.cleanup, which reads
them through the same functions. Also which emulators the baseline takes, that each AVD's
baseline is its own, and the display density it keeps (E7).

Run with: python3 -I -B -m unittest discover -s scripts -p test_settings_device_baseline.py
"""
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest import mock
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True
SCRIPTS = Path(__file__).resolve().parent


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


baseline = load('settings_device_baseline', 'settings-device-baseline.py')
device_module = load('settings_ui_device', 'render-benchmark/settings_ui_device.py')
EMPTY = baseline.summary('')


def listing(folder, path):
    """What the device's command prints for `path` under `folder`, run by this machine's shell."""
    return subprocess.run(['sh', '-c', baseline.tree_script(path)], cwd=folder, capture_output=True,
                          text=True, check=True).stdout


class TreeTest(unittest.TestCase):
    """A tree's count and digest."""

    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.root = Path(self.folder.name)

    def write(self, path, data):
        (self.root / path).parent.mkdir(parents=True, exist_ok=True)
        (self.root / path).write_bytes(data)

    def test_an_absent_or_empty_tree_is_empty(self):
        self.assertEqual(baseline.summary(listing(self.root, 'no_backup/editor')), EMPTY)
        (self.root / 'no_backup/editor').mkdir(parents=True)
        self.assertEqual(baseline.summary(listing(self.root, 'no_backup/editor')), EMPTY)
        self.assertEqual(EMPTY['count'], 0)

    def test_counts_top_level_entries_including_an_empty_workspace(self):
        (self.root / 'no_backup/editor/one/ext').mkdir(parents=True)
        self.write('no_backup/editor/two/saver/state', b'a')
        self.assertEqual(baseline.summary(listing(self.root, 'no_backup/editor'))['count'], 2)

    def test_the_digest_follows_content_names_and_folders(self):
        self.write('files/ime/theme/a.flex', b'one')
        first = baseline.summary(listing(self.root, 'files/ime/theme'))
        self.assertEqual(first['count'], 1)
        self.write('files/ime/theme/a.flex', b'two')
        second = baseline.summary(listing(self.root, 'files/ime/theme'))
        (self.root / 'files/ime/theme/a.flex').rename(self.root / 'files/ime/theme/b.flex')
        third = baseline.summary(listing(self.root, 'files/ime/theme'))
        (self.root / 'files/ime/theme/empty').mkdir()
        fourth = baseline.summary(listing(self.root, 'files/ime/theme'))
        self.assertEqual(len({first['sha256'], second['sha256'], third['sha256'], fourth['sha256']}), 4)

    def test_the_digest_does_not_follow_listing_order(self):
        lines = ['./a', 'abc  ./a/x', './b']
        self.assertEqual(baseline.summary('\n'.join(lines)), baseline.summary('\n'.join(reversed(lines))))

    def test_trees_lists_each_path_as_the_app(self):
        scripts = []
        result = baseline.trees(lambda script: scripts.append(script) or '')
        self.assertEqual(result, {name: EMPTY for name in baseline.TREES})
        self.assertEqual([s.split(';')[0] for s in scripts],
                         ['cd no_backup/editor 2>/dev/null || exit 0', 'cd cache/importer 2>/dev/null || exit 0',
                          'cd files/ime/theme 2>/dev/null || exit 0'])


class LeftoverTest(unittest.TestCase):
    """Which trees differ from the baseline."""

    LEFT = {'count': 1, 'sha256': 'f' * 64}

    def test_a_baseline_without_trees_expects_each_to_be_empty(self):
        actual = {name: EMPTY for name in baseline.TREES}
        self.assertEqual(baseline.leftovers(actual, {}), [])
        actual['importer'] = self.LEFT
        self.assertEqual(baseline.leftovers(actual, {}), ['importer'])

    def test_a_baseline_with_trees_expects_those(self):
        original = {'trees': {'editor': EMPTY, 'importer': EMPTY, 'themes': self.LEFT}}
        actual = {'editor': self.LEFT, 'importer': EMPTY, 'themes': self.LEFT}
        self.assertEqual(baseline.leftovers(actual, original), ['editor'])

    def test_verify_names_a_left_tree(self):
        state = {key: key for key in baseline.COMPARED}
        state['trees'] = {'editor': self.LEFT, 'importer': EMPTY, 'themes': EMPTY}
        original = {key: key for key in baseline.COMPARED}
        with mock.patch.object(baseline, 'snapshot', return_value=(state, {})), \
                mock.patch.object(baseline, 'mute') as mute:
            with self.assertRaisesRegex(RuntimeError, '^Baseline mismatch: tree editor$'):
                baseline.verify(object(), original)
            state['trees']['editor'] = EMPTY
            self.assertEqual(baseline.verify(object(), original), 'Baseline verified')
        mute.assert_called_once()



class DensityDevice:
    """A device's display density: physical 420, with `override` set through `wm density`."""

    def __init__(self, override=''):
        self.override, self.writes = override, []

    def shell(self, *words, input=None):
        if words == ('wm', 'density'):
            return 'Physical density: 420' + (f'\nOverride density: {self.override}' if self.override else '')
        if words[:2] == ('wm', 'density'):
            self.writes.append(words[2])
            self.override = '' if words[2] == 'reset' else words[2]
            return ''
        if words == ('settings', 'delete', 'secure', 'display_density_forced'):
            self.writes.append('delete the setting')
            return ''
        return 'Night mode: no' if words == ('cmd', 'uimode', 'night') else ''


class DensityTest(unittest.TestCase):
    """The display density override (E7): read, compared, and put back."""

    ORIGINAL = {'secure': {}, 'system': {}, 'global': {}, 'night': 'Night mode: no', 'properties': {}}

    def test_reads_the_override_or_none(self):
        self.assertEqual(baseline.density(DensityDevice()), '')
        self.assertEqual(baseline.density(DensityDevice('320')), '320')

    def test_a_baseline_that_records_no_density_expects_no_override(self):
        state = {key: key for key in baseline.COMPARED}
        state['trees'] = {name: EMPTY for name in baseline.TREES}
        original = {key: key for key in baseline.COMPARED if key != 'density'}
        with mock.patch.object(baseline, 'snapshot', return_value=(state, {})), mock.patch.object(baseline, 'mute'):
            with self.assertRaisesRegex(RuntimeError, '^Baseline mismatch: density$'):
                baseline.verify(object(), original)
            state['density'] = ''
            self.assertEqual(baseline.verify(object(), original), 'Baseline verified')

    def test_restore_puts_a_recorded_override_back(self):
        device = DensityDevice()
        baseline.restore_settings(device, dict(self.ORIGINAL, density='480'))
        self.assertEqual((device.writes, device.override), (['480'], '480'))

    def test_restore_resets_an_override_the_baseline_does_not_have(self):
        for original in (dict(self.ORIGINAL, density=''), self.ORIGINAL):
            device = DensityDevice('320')
            baseline.restore_settings(device, original)
            self.assertEqual((device.writes, device.override), (['reset', 'delete the setting'], ''))

    def test_restore_leaves_a_matching_density_alone(self):
        device = DensityDevice('480')
        baseline.restore_settings(device, dict(self.ORIGINAL, density='480'))
        self.assertEqual(device.writes, [])


class StubDevice:
    """A device on `avd` whose settings, properties and files all read as empty."""

    def __init__(self, avd, serial='emulator-5558'):
        self.avd, self.serial = avd, serial

    def read(self, path):
        return b''

    def shell(self, *words, input=None):
        return ''


class AvdTest(unittest.TestCase):
    """The emulators the baseline takes, and the AVD each baseline belongs to."""

    def test_emulator_5554_and_other_serials_are_refused_before_any_adb_call(self):
        for serial in ('emulator-5554', 'localhost:5555', '127.0.0.1:5555', 'emulator-', 'emulator-5558 ', 'R5CW'):
            with self.subTest(serial=serial), mock.patch.object(baseline.subprocess, 'run') as run:
                with self.assertRaisesRegex(ValueError, '^Only an emulator-PORT serial, never emulator-5554$'):
                    baseline.Device(serial)
                run.assert_not_called()

    def test_takes_aw_keyboard_and_aw_keyboard_ssd_and_nothing_else(self):
        for name, taken in (('aw_keyboard', True), ('aw_keyboard_ssd', True), ('aw_keyboard_ssd2', False),
                            ('AW_KEYBOARD', False), ('aw', False), ('Pixel_8_API_36', False)):
            answer = SimpleNamespace(stdout=name.encode() + b'\r\nOK\r\n')
            with self.subTest(name=name), mock.patch.object(baseline.subprocess, 'run', return_value=answer) as run:
                if taken:
                    self.assertEqual(baseline.Device('emulator-5558').avd, name)
                else:
                    with self.assertRaisesRegex(ValueError, 'only for the aw_keyboard_ssd and aw_keyboard AVDs'):
                        baseline.Device('emulator-5558')
                self.assertEqual(run.call_count, 1)
                self.assertEqual(run.call_args.args[0], ['adb', '-s', 'emulator-5558', 'emu', 'avd', 'name'])

    def capture(self, avd):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        directory = Path(folder.name) / avd
        with mock.patch.object(baseline, 'mute'):
            baseline.capture(StubDevice(avd), directory)
        return directory

    def test_each_avd_uses_only_the_baseline_captured_on_it(self):
        for avd in baseline.AVDS:
            directory = self.capture(avd)
            for other in baseline.AVDS:
                with self.subTest(captured=avd, used=other):
                    if other == avd:
                        self.assertEqual(baseline.load(StubDevice(other), directory)['avd'], avd)
                    else:
                        with self.assertRaisesRegex(ValueError, '^This baseline belongs to another AVD'):
                            baseline.load(StubDevice(other), directory)

    def test_a_baseline_that_records_no_avd_is_aw_keyboard_ssds(self):
        directory = self.capture('aw_keyboard_ssd')
        state = json.loads((directory / 'baseline.json').read_text())
        del state['avd']
        (directory / 'baseline.json').write_text(json.dumps(state))
        self.assertNotIn('avd', baseline.load(StubDevice('aw_keyboard_ssd'), directory))
        with self.assertRaisesRegex(ValueError, '^This baseline belongs to another AVD'):
            baseline.load(StubDevice('aw_keyboard'), directory)

    def test_the_refusal_names_neither_avd(self):
        directory = self.capture('aw_keyboard')
        with self.assertRaises(ValueError) as refused:
            baseline.load(StubDevice('aw_keyboard_ssd'), directory)
        self.assertNotIn('aw_keyboard', str(refused.exception))


class KeyboardDevice:
    """A device whose keyboard's process appears at once, once the app has been opened, or never."""

    serial = 'emulator-5558'

    def __init__(self, starts):
        self.starts, self.calls, self.opened = starts, [], False

    def shell(self, *words, input=None):
        self.calls.append(words)
        self.opened = self.opened or words == baseline.LAUNCH
        return ''

    def pid(self):
        return '1' if self.starts == 'now' or self.starts == 'opened' and self.opened else ''

    def read(self, path):
        return b''


class StartKeyboardTest(unittest.TestCase):
    """After a reinstall, API 36 starts no keyboard until the app has run once (E126)."""

    SET = ('ime', 'set', baseline.IME)

    def restore(self, starts, ime=baseline.IME):
        device = KeyboardDevice(starts)
        original = {'serial': device.serial, 'secure': {'default_input_method': ime}}
        clock = [0.0]
        fake_time = SimpleNamespace(monotonic=lambda: clock[0], sleep=lambda s: clock.__setitem__(0, clock[0] + s))
        with mock.patch.object(baseline, 'time', fake_time), \
                mock.patch.object(baseline, 'restore_settings'), \
                mock.patch.object(baseline, 'restore_files') as files, \
                mock.patch.object(baseline, 'mute'), \
                mock.patch.object(baseline, 'verify', return_value='ok'):
            try:
                with contextlib.redirect_stderr(io.StringIO()) as said:
                    baseline.restore(device, Path('unused'), original)
            finally:
                self.files = files.call_count
                self.said = said.getvalue()
        return device.calls

    def test_a_keyboard_that_starts_is_only_set(self):
        self.assertEqual(self.restore('now'), [self.SET])
        self.assertEqual(self.said, '')
        self.assertEqual(self.files, 1)

    def test_one_that_does_not_start_is_started_by_opening_the_app_once(self):
        self.assertEqual(self.restore('opened'), [self.SET, baseline.LAUNCH, baseline.HOME, self.SET])
        self.assertIn('opened once', self.said)
        # Opening the app can write its files, so they are put back again.
        self.assertEqual(self.files, 2)

    def test_one_that_never_starts_fails_naming_it(self):
        with self.assertRaisesRegex(RuntimeError, 'did not start, even after the app was opened once'):
            self.restore('never')
        self.assertEqual(self.files, 2)

    def test_another_keyboard_is_set_without_waiting_for_ours(self):
        self.assertEqual(self.restore('never', ime='other/.Ime'), [('ime', 'set', 'other/.Ime')])

    def test_the_app_is_opened_by_its_launcher_entry_then_sent_home(self):
        self.assertEqual(baseline.LAUNCH[:2], ('am', 'start'))
        self.assertEqual(baseline.LAUNCH[-2:], ('-n', baseline.PKG + '/' + baseline.LAUNCHER))
        self.assertIn('android.intent.category.LAUNCHER', baseline.LAUNCH)
        self.assertIn('android.intent.category.HOME', baseline.HOME)


    def test_the_launcher_entry_is_the_apps(self):
        # The alias is named in the app's manifest with the launcher's filter, so a rename there fails here.
        manifest = ET.parse(SCRIPTS.parent / 'app/src/main/AndroidManifest.xml').getroot()
        name = '{http://schemas.android.com/apk/res/android}name'
        entries = [alias.get(name) for alias in manifest.iter('activity-alias')
                   if any(c.get(name) == 'android.intent.category.LAUNCHER' for c in alias.iter('category'))]
        self.assertEqual(entries, [baseline.LAUNCHER])


class CleanupTest(unittest.TestCase):
    """SettingsDevice.cleanup fails on a leftover and keeps counts and digests in its receipt."""

    def device(self, workspace):
        device = object.__new__(device_module.SettingsDevice)
        device.original = {'secure': {'accessibility_enabled': '0', 'enabled_accessibility_services': 'null'},
                           'system': {'font_scale': '1.0'}}
        device.restore_files = lambda: None
        device.verify_files = lambda: {'file': 'a' * 64}
        device.saved = {}
        device.save = device.saved.__setitem__
        settings = {'accessibility_enabled': b'0\n', 'enabled_accessibility_services': b'null\n', 'font_scale': b'1.0\n'}
        device.adb = lambda *args: settings[args[-1]]
        device.as_app = lambda script: 'abc  ./one/saver/state\n' if workspace and 'editor' in script else ''
        return device

    def test_a_clean_device_passes_with_counts_and_digests(self):
        device = self.device(workspace=False)
        with mock.patch.object(device_module.time, 'sleep'):
            receipt = device.cleanup()
        self.assertEqual(receipt['trees'], {name: EMPTY for name in baseline.TREES})
        self.assertIs(device.saved['cleanup.json'], receipt)

    def test_a_left_workspace_fails_naming_its_tree_and_count(self):
        device = self.device(workspace=True)
        with mock.patch.object(device_module.time, 'sleep'):
            with self.assertRaisesRegex(RuntimeError, r'^Left behind: editor \(1\)$'):
                device.cleanup()
        self.assertNotIn('cleanup.json', device.saved)

    def test_as_app_runs_the_script_as_the_keyboard(self):
        device = object.__new__(device_module.SettingsDevice)
        calls = []
        device.adb = lambda *args: calls.append(args) or b''
        device.as_app(baseline.tree_script('no_backup/editor'))
        self.assertEqual(calls[0][0], 'shell')
        self.assertTrue(calls[0][1].startswith(f"run-as {device_module.PKG} sh -c 'cd no_backup/editor"))


if __name__ == '__main__':
    unittest.main()
