"""Unit tests for what a failed settings step leaves behind (E91): the trees that
scripts/settings-device-baseline.py records, its --verify, and SettingsDevice.cleanup, which reads
them through the same functions.

Run with: python3 -I -B -m unittest discover -s scripts -p test_settings_device_baseline.py
"""
import importlib.util
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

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
