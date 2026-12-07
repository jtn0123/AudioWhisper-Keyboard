"""Settings runner regressions: nested Compose targets and stock-IME ownership."""
from pathlib import Path
import re
import runpy
import unittest
import json
import os
import tempfile
from unittest.mock import patch

api = runpy.run_path(str(Path(__file__).with_name('settings_ui_device.py')))


class SettingsUiTests(unittest.TestCase):
    def test_fresh_owned_runtime_id_is_admitted_by_avd_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            (base/'baseline.json').write_text(json.dumps({'serial': 'emulator-5558'}))
            with patch.dict(os.environ, {'ANDROID_SERIAL': 'emulator-5558', 'AGENT_DEVICE': '/unused'}), \
                 patch.object(api['SettingsDevice'], 'adb', return_value=b'aw_keyboard_ssd\nOK\n') as adb:
                device = api['SettingsDevice'](base/'out', base)
                self.assertEqual('emulator-5558', device.serial)
                adb.assert_called_once_with('emu', 'avd', 'name')

    def test_reused_serial_cannot_admit_another_avd_or_the_reserved_device(self):
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            for serial in ('emulator-5556', 'emulator-5554'):
                (base/'baseline.json').write_text(json.dumps({'serial': serial}))
                with patch.dict(os.environ, {'ANDROID_SERIAL': serial, 'AGENT_DEVICE': '/unused'}), \
                     patch.object(api['SettingsDevice'], 'adb', return_value=b'another_avd\nOK\n') as adb:
                    with self.assertRaisesRegex(ValueError, 'aw_keyboard_ssd'):
                        api['SettingsDevice'](base/'out', base)
                    if serial == 'emulator-5554':
                        adb.assert_not_called()

    def test_the_avd_must_be_the_one_its_baseline_was_taken_on(self):
        # (what the baseline records, what the emulator reports, admitted)
        cases = (
            ({'avd': 'aw_keyboard'}, b'aw_keyboard\nOK\n', True),
            ({'avd': 'aw_keyboard_ssd'}, b'aw_keyboard_ssd\nOK\n', True),
            ({'avd': 'aw_keyboard'}, b'aw_keyboard_ssd\nOK\n', False),
            ({'avd': 'aw_keyboard_ssd'}, b'aw_keyboard\nOK\n', False),
            # A baseline that records none came from aw_keyboard_ssd.
            ({}, b'aw_keyboard\nOK\n', False),
            ({'avd': 'another_avd'}, b'another_avd\nOK\n', False),
        )
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            for recorded, reported, admitted in cases:
                with self.subTest(recorded=recorded, reported=reported):
                    (base/'baseline.json').write_text(json.dumps({'serial': 'emulator-5558', **recorded}))
                    with patch.dict(os.environ, {'ANDROID_SERIAL': 'emulator-5558', 'AGENT_DEVICE': '/unused'}), \
                         patch.object(api['SettingsDevice'], 'adb', return_value=reported):
                        if admitted:
                            self.assertEqual(recorded['avd'], api['SettingsDevice'](base/'out', base).avd)
                        else:
                            with self.assertRaisesRegex(ValueError, 'AVD its baseline was taken on'):
                                api['SettingsDevice'](base/'out', base)

    def test_the_editor_walk_reads_the_saved_state_version_rust_writes(self):
        # SettingsEditorDevice reads Rust's saved state by slot and pins its version, which Rust bumps
        # when the layout changes. Only a device run checked the pin, so a bump failed `text` there,
        # for weeks, on its first check (v6 pinned against v11).
        root = Path(__file__).resolve().parents[2]
        rust = (root / 'lib/rust/crates/awnative/src/render_settings_state.rs').read_text()
        walk = (root / 'app/src/androidTest/kotlin/com/jtn0123/audiowhisper/settingsui/'
                'SettingsEditorDevice.kt').read_text()
        version = re.findall(r'^const VERSION: &str = "(\d+)";$', rust, re.M)
        pinned = re.findall(r'^\s*const val SAVED_VERSION = "(\d+)"$', walk, re.M)
        self.assertEqual(1, len(version))
        self.assertEqual(version, pinned)

    def test_nested_compose_label_uses_specific_semantic_selector(self):
        device = object.__new__(api['SettingsDevice'])
        node = {'ref': 'e27', 'kind': 'text', 'label': 'Cancel'}
        device.find = lambda label: node
        commands = []

        def ui(*args):
            commands.append(args)
            if args[1].startswith('@'):
                raise RuntimeError('Ref has no parent-owned touch point outside its interactive descendants')

        device.ui = ui
        device.press('Cancel')
        self.assertEqual([('press', 'role=text label="Cancel"')], commands)

    def test_native_combined_label_keeps_its_role_and_complete_label(self):
        device = object.__new__(api['SettingsDevice'])
        device.find = lambda label: {'ref': 'e4', 'kind': 'switch', 'label': 'Number row, Show a number row'}
        commands = []
        device.ui = lambda *args: commands.append(args)
        device.press('Number row')
        self.assertEqual([('press', 'role=switch label="Number row, Show a number row"')], commands)

    def test_stock_keyboard_must_be_system_installed_and_not_our_package(self):
        device = object.__new__(api['SettingsDevice'])
        calls = []
        def adb(*args):
            calls.append(args)
            if args == ('shell', 'ime', 'list', '-a', '-s'):
                return b'com.jtn0123.audiowhisper.keyboard/.Ime\ncom.agent.helper/.Ime\ncom.android.inputmethod.latin/.LatinIME\n'
            if args == ('shell', 'pm', 'list', 'packages', '-s'):
                return b'package:com.android.inputmethod.latin\n'
            if args == ('shell', 'settings', 'get', 'secure', 'default_input_method'):
                return b'com.android.inputmethod.latin/.LatinIME\n'
            return b''
        device.adb = adb
        self.assertEqual('com.android.inputmethod.latin/.LatinIME', device.stock_ime())
        self.assertIn(('shell', 'ime', 'set', 'com.android.inputmethod.latin/.LatinIME'), calls)

    def test_absent_system_keyboard_refuses_without_switching(self):
        device = object.__new__(api['SettingsDevice'])
        calls = []
        def adb(*args):
            calls.append(args)
            return b'com.agent.helper/.Ime\n' if 'ime' in args else b'package:com.agent.helper\n'
        device.adb = adb
        with self.assertRaisesRegex(RuntimeError, 'No stock system keyboard'):
            device.stock_ime()
        self.assertFalse(any('set' in c for c in calls))


    def test_the_restore_check_leaves_out_the_strips_state_and_nothing_else(self):
        """Both keys the keyboard writes from the strip at each start may differ after a restore (E4)."""
        def line(key, value):
            return f'b;{key};{value}'.encode()
        keys = ('smartbar__shared_actions_expanded', 'smartbar__shared_actions_expand_with_animation',
                'smartbar__enabled')
        original = b'\n'.join(line(key, 'true') for key in keys) + b'\n'
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory)/'prefs').write_bytes(original)
            device = object.__new__(api['SettingsDevice'])
            device.baseline = Path(directory)
            device.original = {'files': {api['PREFS']: {'file': 'prefs'}}}
            for key, matches in zip(keys, (True, True, False)):
                now = original.replace(line(key, 'true'), line(key, 'false'))
                with patch.object(device, 'read_prefs', return_value=now):
                    self.assertEqual(matches, device.prefs_match(), key)


if __name__ == '__main__':
    unittest.main()
