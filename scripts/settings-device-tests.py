#!/usr/bin/env python3
"""Host orchestration for opt-in instrumentation. Stores stay private; receipts contain hashes only."""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time

sys.dont_write_bytecode = True
SPEC = importlib.util.spec_from_file_location('settings_device', Path(__file__).parent / 'render-benchmark/settings_ui_device.py')
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)
COMPONENT = MODULE.PKG + '.test/com.jtn0123.audiowhisper.settingsui.SettingsInstrumentation'


def known_defects(report):
    """Each named known defect once per control, with every audit checkpoint that saw it."""
    found = {}
    for screen in report['screens']:
        for node in screen['items']:
            defect = node.get('known_defect')
            if defect:
                entry = found.setdefault((defect['name'], defect['for']), {**defect, 'occurrences': 0, 'screens': []})
                entry['occurrences'] += 1
                if screen['screen'] not in entry['screens']:
                    entry['screens'].append(screen['screen'])
    return sorted(found.values(), key=lambda e: (e['name'], e['for']))


EDITOR = 'Manage meta data'
# What the editor says when its take-up failed, by a name for a failure: the extension could not be opened, or
# its copy is gone.
EDITOR_LOST = {'damaged': 'This extension could not be opened for editing. Its file may be damaged.',
               'gone': 'The editing copy of this extension is gone, as when Android closed the app. '
                       'Open the extension again.'}
# The app the settings go behind, so that they stop and keep their state.
OTHER_APP = 'com.android.settings'


def editor_death(d):
    """E42's second half: the extension the instrumentation made is opened with Edit, the settings go behind
    another app, and the app's process is ended. The stock keyboard is selected first, so that ours does not
    start the process again and make its managers. The launcher's icon must bring the editor back on the
    workspace it had, and Cancel must close that workspace. Booleans only."""
    steps = {}

    def step(name, check, why=lambda: ''):
        try:
            d.wait(check, 'editor-death:' + name, timeout=30)
        except RuntimeError:
            raise RuntimeError('editor-death:' + name + why()) from None
        steps[name] = True

    def told():
        # Which failure the editor names, for a failure's message.
        shown = screen()
        return ''.join('_told_' + name for name, text in EDITOR_LOST.items() if text in shown)

    def workspaces():
        return d.as_app('ls no_backup/editor 2>/dev/null || true').split()

    def screen():
        return {d.label(node) for node in d.app_nodes()}

    def stopped():
        records = d.adb('shell', 'dumpsys', 'activity', 'activities').decode().split('* Hist')
        activity = MODULE.PKG + '/dev.patrickgold.florisboard.app.FlorisAppActivity'
        ours = [r for r in records if activity in r.split('\n', 1)[0]]
        return len(ours) == 1 and 'state=STOPPED' in ours[0]

    d.stock_ime()
    try:
        d.launch('ext/list/EXT_THEME')
        d.press('Edit', scroll=True)
        step('editor_open', lambda: EDITOR in screen())
        before = workspaces()
        d.ui('open', OTHER_APP, '--no-test-ime')
        step('stopped', stopped)
        pid = d.pid()
        d.adb('shell', 'am', 'kill', MODULE.PKG)
        if pid and d.pid() == pid:
            d.adb('shell', 'run-as', MODULE.PKG, 'kill', '-9', pid)
        step('process_ended', lambda: not d.pid())
        d.ui('open', MODULE.PKG, '--no-test-ime')
        step('editor_back', lambda: (shown := screen()) and EDITOR in shown and not shown & set(EDITOR_LOST.values()),
             told)
        step('same_workspace', lambda: len(before) == 1 and workspaces() == before)
        d.press('Cancel')
        step('cancel_closed', lambda: 'Theme extensions' in screen() and not workspaces())
    finally:
        d.ui('close')
        d.adb('shell', 'am', 'force-stop', OTHER_APP)
        d.restore_ime()
    return steps


NOTIFY = 'android.permission.POST_NOTIFICATIONS'
# The flags a person's answer sets. Setup's runs clear them, so Android asks as on a first run.
ANSWER_FLAGS = {'USER_SET': 'user-set', 'USER_FIXED': 'user-fixed'}


def notifications(d):
    """The app's notification permission: granted, and its flags. Kept to put back, never printed."""
    lines = [line.strip() for line in d.adb('shell', 'dumpsys', 'package', MODULE.PKG).decode().splitlines()
             if line.strip().startswith(NOTIFY + ':')]
    assert len(lines) == 1, 'The notification permission is not listed once'
    found = re.fullmatch(re.escape(NOTIFY) + r': granted=(true|false)(?:, flags=\[ ?(.*?) ?\])?', lines[0])
    assert found, 'The notification permission did not parse'
    return found.group(1) == 'true', frozenset(f for f in (found.group(2) or '').split('|') if f)


def put_notifications(d, granted, flags):
    """Grants or revokes the permission, and sets the answer's flags among [flags]. Ends the app's process."""
    d.adb('shell', 'pm', 'grant' if granted else 'revoke', MODULE.PKG, NOTIFY)
    d.adb('shell', 'pm', 'clear-permission-flags', MODULE.PKG, NOTIFY, *ANSWER_FLAGS.values())
    kept = [name for flag, name in ANSWER_FLAGS.items() if flag in flags]
    if kept:
        d.adb('shell', 'pm', 'set-permission-flags', MODULE.PKG, NOTIFY, *kept)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('baseline', type=Path)
    parser.add_argument('mode', choices=['all', 'ui', 'text', 'death', 'crash', 'metrics', 'other-theme',
                                         'entry', 'extensions', 'import', 'editor', 'editor-add', 'setup',
                                         'file-choice', 'label-fit', 'backup-saf'])
    args = parser.parse_args()
    d = MODULE.SettingsDevice(os.environ.get('SETTINGS_RECEIPTS', 'build/stage4-followup3/instrumentation'), args.baseline)
    assert d.adb('emu', 'avd', 'name').decode().splitlines()[0] == 'aw_keyboard_ssd'
    for stream, volume in [(1, 0), (2, 0), (3, 0), (5, 0), (4, 1), (10, 1)]:
        d.adb('shell', 'cmd', 'audio', 'set-volume', str(stream), str(volume))
        assert d.adb('shell', 'cmd', 'audio', 'get-stream-volume', str(stream)).decode().strip().endswith(f'-> {volume}')

    def fixture():
        d.fixture()
        d.adb('shell', 'run-as', MODULE.PKG, 'rm', '-f', 'files/settings-device-failure.json')

    def run(mode, label=None):
        fixture()
        if mode == 'crash':
            # The library has to fail before the app starts: the instrumentation takes this file as the ask.
            d.adb('shell', 'run-as', MODULE.PKG, 'touch', 'files/settings-load-failure')
        name = f'rust-{label or mode}'
        # SETTINGS_TALKBACK=1 asks the walk to turn TalkBack on around the steps it hears (file-choice's E114 sheets).
        heard = ['-e', 'talkback', '1'] if os.environ.get('SETTINGS_TALKBACK') == '1' else []
        command = ['adb', '-s', d.serial, 'shell', 'am', 'instrument', '-w', '-e', 'mode', mode, *heard, COMPONENT]
        result = subprocess.run(command, check=True, capture_output=True, timeout=1200).stdout
        (d.output / f'{name}.log').write_bytes(result)
        if b'PASS ' + mode.encode() not in result:
            detail = d.adb('exec-out', 'run-as', MODULE.PKG, 'cat', 'files/settings-device-failure.json')
            (d.output / f'{name}-failure.json').write_bytes(detail)
            raise RuntimeError(f'{name} failed; see sanitized failure receipt')
        report = json.loads(d.adb('exec-out', 'run-as', MODULE.PKG, 'cat', f'files/settings-device-{mode}.json'))
        d.save(f'{name}.json', report)
        return report

    def appearance(mode):
        # Through the agent session, then closed again before UiAutomation claims the device.
        d.launch('settings/home')
        d.ui('settings', 'appearance', mode)
        d.ui('close')

    accessibility_passed = True
    try:
        # Disconnect only this task's automation session before claiming UiAutomation.
        if os.environ.get('SETTINGS_AGENT_CLOSED') != '1':
            d.ui('close')
        # Rust only. Until the Compose settings screens were removed (docs/compose-removal.md),
        # each stage also ran on Compose and the two had to match; those receipts are in
        # docs/stage4-followup3.md and docs/stage4-followup4.md.
        if args.mode in ('all', 'ui'):
            report = run('ui')
            d.save('preferences.json', {'bytes': len(d.read_prefs())})
            # The rows exercised, in order; group 2 also lists every external launch its rows fired.
            d.save('group-one.json', report['group_one'])
            d.save('group-two.json', report['group_two'])
            # Every library row in order, and the first row's licence dialog text and button.
            d.save('licences.json', report['licences'])
            accessibility_passed = report['accessibility_passed'] and report['system_ime_picker']
            known = known_defects(report)
            assert not known, 'The Rust path has no known accessibility defects to excuse'
            d.save('accessibility-result.json', {'passed': accessibility_passed, 'violations': report['accessibility_violations'],
                'picker_presented': report['system_ime_picker'], 'real_talkback_phone_session': 'owed'})
        if args.mode == 'metrics':
            run('metrics')
        if args.mode in ('all', 'extensions'):
            # The Rust extension screens, walked as their hand check was: the steps that passed (E36).
            d.save('extensions.json', run('extensions')['extensions'])
        if args.mode in ('all', 'text'):
            # The vocabulary field: its edits saved, its text restored, its EditorInfo.
            d.save('vocabulary-field.json', run('text')['vocabulary'])
        if args.mode in ('all', 'import'):
            # CacheManager's read, then Export through Android's picker and back in through Files (E37).
            d.save('import.json', run('import')['import'])
        if args.mode in ('all', 'death'):
            fixture()
            for name in ('settings-death-ready', 'settings-death-result.json', 'settings-death-expected.json'):
                d.adb('shell', 'run-as', MODULE.PKG, 'rm', '-f', 'files/' + name)
            run('prepare-death')
            def open_fixture():
                d.ui('open', MODULE.PKG, '--activity', MODULE.PKG + '/com.jtn0123.audiowhisper.settingsui.SettingsDeathActivity', '--no-test-ime')
            open_fixture()
            try:
                def ready():
                    result = subprocess.run(['adb', '-s', d.serial, 'shell', 'run-as', MODULE.PKG, 'test', '-f', 'files/settings-death-ready'], capture_output=True)
                    return result.returncode == 0
                d.wait(ready, 'Background activity did not save its composition', timeout=30)
                expected = json.loads(d.adb('exec-out', 'run-as', MODULE.PKG, 'cat', 'files/settings-death-expected.json'))
                pid = str(expected['pid'])
                d.adb('shell', 'am', 'kill', MODULE.PKG)
                still_alive = pid in subprocess.run(['adb', '-s', d.serial, 'shell', 'pidof', MODULE.PKG], capture_output=True).stdout.decode().split()
                if still_alive:
                    d.adb('shell', 'run-as', MODULE.PKG, 'kill', '-9', pid)
                open_fixture()
                def restored():
                    try:
                        return json.loads(d.adb('exec-out', 'run-as', MODULE.PKG, 'cat', 'files/settings-death-result.json'))
                    except (subprocess.CalledProcessError, json.JSONDecodeError):
                        return None
                result = d.wait(restored, 'No process-death restoration result', timeout=15)
                result['kill'] = 'SIGKILL' if still_alive else 'am kill'
                d.save('process-death.json', result)
                assert result['passed'] and result['restored_bundle']
            finally:
                d.ui('close')
        if args.mode in ('all', 'editor'):
            # Save's archive written beside its parts, then an edit taken up after the process ended (E42).
            try:
                report = run('editor')['editor']
                report.update(editor_death(d))
            finally:
                left = run('editor-clean')['editor_clean']['workspaces_left']
            assert left == 0, 'The editor left a workspace'
            d.save('editor.json', report)
        if args.mode in ('all', 'editor-add'):
            # A folder's Add through Android's picker, answered with a document of the wrong type (E113).
            d.save('editor-add.json', run('editor-add')['editor_add'])
        if args.mode in ('all', 'setup'):
            # Setup's notification step: the answer reaching a recreated activity, and the dialog closed
            # unanswered (E24). Each case starts unasked; the permission is put back after.
            saved = notifications(d)
            try:
                for case in ('rotate', 'dark', 'dismiss'):
                    put_notifications(d, False, frozenset())
                    d.save(f'setup-{case}.json', run(f'setup-{case}')['setup'])
            finally:
                put_notifications(d, *saved)
            assert notifications(d) == saved, 'The notification permission was not put back'
        if args.mode in ('all', 'file-choice'):
            # The theme editor's file choice: a font and an image picked from the extension's files, drawn by the
            # keyboard, and two source sets' order saved (E32).
            report = run('file-choice')
            d.save('file-choice.json', {**report['file_choice'], 'measures': report['file_choice_measures']})
        if args.mode in ('all', 'label-fit'):
            # Labels too big for their boxes: the space key's Hebrew and CJK names and a long-press popup's choices,
            # in a theme extension of the test's own (E31).
            # The popup on each theme, cropped to its cells, is kept beside the receipt and deleted from the device.
            pictures = [f'label-fit-popup-{n}.png' for n in (1, 2)]
            try:
                report = run('label-fit')
                d.save('label-fit.json', {**report['label_fit'], 'measures': report['label_fit_measures']})
                for picture in pictures:
                    (d.output / picture).write_bytes(d.adb('exec-out', 'run-as', MODULE.PKG, 'cat', f'files/{picture}'))
            finally:
                d.adb('shell', 'run-as', MODULE.PKG, 'rm', '-f', *[f'files/{picture}' for picture in pictures])
        if args.mode in ('all', 'backup-saf'):
            # Back up and Restore through Android's pickers, an archive too old to restore, and the utilities'
            # answers, against the build before the Rust port (E19).
            report = run('backup-saf')
            d.save('backup-saf.json', {**report['backup_saf'], 'measures': report['backup_saf_measures']})
        if args.mode in ('all', 'other-theme'):
            # Other and Theme on both clocks: the device's own 12- or 24-hour setting, then the
            # other one, which is put back afterwards (it is not in the device baseline).
            original = d.adb('shell', 'settings', 'get', 'system', 'time_12_24').decode().strip()
            first = 24 if original == '24' else 12
            try:
                for clock in (first, 12 if first == 24 else 24):
                    if clock != first:
                        d.adb('shell', 'settings', 'put', 'system', 'time_12_24', str(clock))
                    report = run('other-theme', label=f'other-theme-{clock}')
                    assert report['other_theme']['clock'] == clock, 'The app did not read the clock setting'
                    assert report['accessibility_violations'] == 0
                    d.save(f'other-theme-{clock}-result.json', report['other_theme'])
            finally:
                if original == 'null':
                    d.adb('shell', 'settings', 'delete', 'system', 'time_12_24')
                else:
                    d.adb('shell', 'settings', 'put', 'system', 'time_12_24', original)
        if args.mode in ('all', 'entry'):
            # Every way into settings, sent to the activity: which screens each opened (E43).
            d.save('entry.json', run('entry')['entry'])
        if args.mode in ('all', 'crash'):
            assert not run('crash')['crash_theme_night']
            # The crash screen follows the system theme: repeat it in dark mode.
            appearance('dark')
            try:
                assert run('crash', label='crash-dark')['crash_theme_night']
            finally:
                appearance('light')
    finally:
        d.cleanup()
        for name in ('settings-death-ready', 'settings-death-result.json', 'settings-death-expected.json', 'settings-death-arm',
                     'settings-device-ui.json', 'settings-device-text.json', 'settings-device-crash.json',
                     'settings-device-other-theme.json', 'settings-device-entry.json',
                     'settings-device-extensions.json', 'settings-device-import.json',
                     'settings-device-editor.json', 'settings-device-editor-clean.json', 'settings-editor-made',
                     'settings-device-editor-add.json',
                     'settings-device-setup-rotate.json', 'settings-device-setup-dark.json',
                     'settings-device-setup-dismiss.json', 'settings-device-file-choice.json',
                     'settings-device-label-fit.json', 'settings-device-backup-saf.json',
                     'settings-device-failure.json',
                     'settings-load-failure'):
            d.adb('shell', 'run-as', MODULE.PKG, 'rm', '-f', 'files/' + name)
    print('Settings action sequences and exact file restoration passed')
    if not accessibility_passed:
        raise SystemExit('Accessibility assertions failed; see accessibility-result.json (not waived)')


if __name__ == '__main__':
    main()
