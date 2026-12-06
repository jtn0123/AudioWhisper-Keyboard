"""device_steady.py, on agent-device's and adb's own failure texts, made up after those E30, E35 and
E40 recorded: what is retried, what is not, and what the run's report holds. No device."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import tempfile
import time
import unittest
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
steady = runpy.run_path(str(HERE / 'device_steady.py'))
a11y = runpy.run_path(str(HERE / 'a11y_device.py'))
trials = runpy.run_path(str(HERE / 'cpu-trials.py'))

UNPARSED = 'Android automation helper output could not be parsed'
SYSTEM_UI = 'Android system dialog is blocking longpress: Application Not Responding: com.android.systemui (package android).'
KEYBOARD = 'Android system dialog is blocking press: Application Not Responding: com.jtn0123.audiowhisper.keyboard.'
OK = subprocess.CompletedProcess([], 0, 'done\n', '')
D = '--debug'
SYSTEM_UI_WINDOW = 'Application Not Responding: com.android.systemui'
DUMPSYS = ['-s', 'emulator-5556', 'shell', 'dumpsys', 'window', 'windows']


def windows(*titles):
    """dumpsys window windows, listing a launcher and the titled windows."""
    lines = ['  Window #0 Window{1 u0 com.android.launcher3}'] + [f'  Window #{i} Window{{2 u0 {t}}}'
                                                                for i, t in enumerate(titles, 1)]
    return subprocess.CompletedProcess([], 0, '\n'.join(lines) + '\n', '')


def summary(message, dispatch=''):
    return 'Error (COMMAND_FAILED): ' + message + (' ' + dispatch if dispatch else '') + ' Next step: retry.\n'


def failure(message, dispatch=''):
    """agent-device's summary: printed first and last on stderr, with the dispatch when known."""
    line = summary(message, dispatch)
    return subprocess.CompletedProcess([], 1, '', line + 'Log: diagnostics.json\n' + line)


# A killed helper's output as E30 reproduced it, and a crashed one's as AOSP reports it.
KILLED = 'INSTRUMENTATION_RESULT: shortMsg=Process crashed.\nINSTRUMENTATION_CODE: 0'
CRASHED = ('INSTRUMENTATION_RESULT: shortMsg=java.lang.IllegalStateException\n'
           'INSTRUMENTATION_RESULT: longMsg=private words at a private place\nINSTRUMENTATION_CODE: 0\n')
DIAG = '[agent-device][diag] {"command":"longpress","phase":"daemon_request","level":"info"}\n'


def debugged(message, dispatch='', details=None, tail=(), body='Log: diagnostics.json\n'):
    """agent-device's standard error with --debug: diagnostics lines, the summary, the body, the
    details as indented JSON and the log's tail, and the summary again."""
    line = summary(message, dispatch)
    text = DIAG + line + body
    if details is not None:
        text += json.dumps(details, indent=2) + '\n'
    if tail:
        text += '\n[remote diagnostics]\n' + ''.join(row + '\n' for row in tail)
    return subprocess.CompletedProcess([], 1, '', text + DIAG + line)


class Steady(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.report = Path(folder.name) / 'device-events.jsonl'
        env = patch.dict(os.environ, {'AGENT_DEVICE': '/bound/agent-device', 'AW_DEVICE_EVENTS': str(self.report),
                                      'ANDROID_SERIAL': 'emulator-5556'})
        env.start()
        self.addCleanup(env.stop)
        sleep = patch.object(time, 'sleep')
        sleep.start()
        self.addCleanup(sleep.stop)
        load = patch.object(os, 'getloadavg', return_value=(9.0, 9.0, 9.0))
        load.start()
        self.addCleanup(load.stop)

    def agent(self, args, *results):
        with patch.object(os, 'cpu_count', return_value=18), \
                patch.object(subprocess, 'run', side_effect=list(results)) as run:
            result = steady['agent'](args, timeout=60)
        return result, [call.args[0][1:] for call in run.call_args_list]

    def events(self):
        return [json.loads(line) for line in self.report.read_text().splitlines()] if self.report.exists() else []


class Retries(Steady):
    def test_a_read_that_could_not_be_parsed_runs_once_more(self):
        result, calls = self.agent(('snapshot',), failure(UNPARSED), OK)
        self.assertEqual(0, result.returncode)
        self.assertEqual([['snapshot', D], ['snapshot', D]], calls)
        self.assertEqual([{'event': 'retry:helper_output_unparsed', 'helper_shape': None}], self.events())

    def test_a_press_not_dispatched_runs_once_more(self):
        result, calls = self.agent(('press', 1, 2), failure(UNPARSED, 'Not dispatched.'), OK)
        self.assertEqual(0, result.returncode)
        self.assertEqual([['press', '1', '2', D]] * 2, calls)

    def test_a_press_that_may_have_reached_the_device_is_not_run_again(self):
        result, calls = self.agent(('press', 1, 2), failure(UNPARSED, 'May have reached the device.'))
        self.assertEqual(1, result.returncode)
        self.assertEqual([['press', '1', '2', D]], calls)
        self.assertEqual([{'event': 'no-retry:helper_output_unparsed', 'helper_shape': None}], self.events())

    def test_a_press_with_no_word_of_its_dispatch_is_not_run_again(self):
        _, calls = self.agent(('press', 1, 2), failure(UNPARSED))
        self.assertEqual(1, len(calls))

    def test_a_second_failure_is_returned(self):
        result, calls = self.agent(('screenshot', 'x.png'), failure(UNPARSED), failure(UNPARSED))
        self.assertEqual(1, result.returncode)
        self.assertEqual(2, len(calls))

    def test_other_failures_are_returned_at_once(self):
        result, calls = self.agent(('snapshot',), failure('Element not found', 'Not dispatched.'))
        self.assertEqual(1, result.returncode)
        self.assertEqual(1, len(calls))
        self.assertEqual([], self.events())

    def test_success_is_returned_as_it_came(self):
        result, calls = self.agent(('press', 1, 2), OK)
        self.assertIs(OK, result)
        self.assertEqual(1, len(calls))


class SystemUiNotResponding(Steady):
    """System UI's dialog is waited out, reading dumpsys window, never pressed (E35)."""

    def test_the_blocked_command_runs_again_once_the_dialog_has_gone(self):
        result, calls = self.agent(('longpress', 3, 4, 500), failure(SYSTEM_UI, 'Not dispatched.'),
                                   windows(SYSTEM_UI_WINDOW), windows(), OK)
        self.assertEqual(0, result.returncode)
        self.assertEqual([['longpress', '3', '4', '500', D], DUMPSYS, DUMPSYS, ['longpress', '3', '4', '500', D]],
                         calls)
        self.assertEqual(['wait:system_ui_anr', 'retry:system_ui_anr'], [e['event'] for e in self.events()])

    def test_a_command_that_may_have_reached_the_device_is_waited_out_but_not_run_again(self):
        result, calls = self.agent(('longpress', 3, 4, 500), failure(SYSTEM_UI, 'May have reached the device.'),
                                   windows())
        self.assertEqual(1, result.returncode)
        self.assertEqual(DUMPSYS, calls[1])
        self.assertEqual(['wait:system_ui_anr', 'no-retry:system_ui_anr'], [e['event'] for e in self.events()])

    def test_a_dialog_that_outlasts_the_timeout_is_not_run_again_and_nothing_is_pressed(self):
        calls = []

        def device(argv, **kwargs):
            calls.append(argv[1:])
            return failure(SYSTEM_UI, 'Not dispatched.') if len(calls) == 1 else windows(SYSTEM_UI_WINDOW)
        with patch.object(os, 'cpu_count', return_value=18), patch.object(subprocess, 'run', side_effect=device):
            result = steady['agent'](('press', 1, 2), timeout=60)
        self.assertEqual(1, result.returncode)
        self.assertEqual([DUMPSYS] * 60, calls[1:])
        self.assertEqual(['no-retry:system_ui_anr'], [e['event'] for e in self.events()])

    def test_another_apps_dialog_does_not_hold_the_retry(self):
        result, calls = self.agent(('press', 1, 2), failure(SYSTEM_UI, 'Not dispatched.'),
                                   windows('Application Not Responding: com.jtn0123.renderprobe'), OK)
        self.assertEqual(0, result.returncode)
        self.assertEqual(3, len(calls))

    def test_without_a_serial_the_dialog_is_not_waited_for(self):
        with patch.dict(os.environ):
            del os.environ['ANDROID_SERIAL']
            result, calls = self.agent(('press', 1, 2), failure(SYSTEM_UI, 'Not dispatched.'))
        self.assertEqual(1, result.returncode)
        self.assertEqual(1, len(calls))
        self.assertEqual(['no-retry:system_ui_anr'], [e['event'] for e in self.events()])

    def test_the_keyboard_not_responding_is_its_fault_and_is_not_answered(self):
        result, calls = self.agent(('press', 1, 2), failure(KEYBOARD, 'Not dispatched.'))
        self.assertEqual(1, result.returncode)
        self.assertEqual(1, len(calls))
        self.assertEqual([], self.events())


class Load(Steady):
    def stretch(self, load, seconds):
        with patch.object(os, 'getloadavg', return_value=(load, 0.0, 0.0)), patch.object(os, 'cpu_count', return_value=18):
            return steady['stretch'](seconds)

    def test_a_host_at_most_one_job_per_core_keeps_each_timeout(self):
        self.assertEqual(30, self.stretch(9, 30))
        self.assertEqual(30, self.stretch(18, 30))

    def test_a_loaded_host_stretches_each_timeout_by_its_load_per_core(self):
        # E40: at a load of 78 on 18 cores a 30 s force-stop timed out and 150 s passed.
        self.assertAlmostEqual(130, self.stretch(78, 30))

    def test_the_stretch_stops_at_eight_times(self):
        self.assertEqual(240, self.stretch(500, 30))

    def test_no_timeout_stays_none(self):
        self.assertIsNone(self.stretch(78, None))

    def test_agent_device_gets_the_stretched_timeout(self):
        with patch.object(os, 'getloadavg', return_value=(36.0, 0.0, 0.0)), patch.object(os, 'cpu_count', return_value=18), \
                patch.object(subprocess, 'run', return_value=OK) as run:
            steady['agent'](('snapshot',), timeout=60)
        self.assertEqual(120, run.call_args.kwargs['timeout'])


class Adb(Steady):
    def adb(self, args, *results):
        with patch.object(os, 'cpu_count', return_value=18), \
                patch.object(subprocess, 'run', side_effect=list(results)) as run:
            output = steady['adb']('emulator-5556', *args, timeout=30)
        return output, run

    def test_a_force_stop_that_timed_out_runs_once_more(self):
        output, run = self.adb(('shell', 'am', 'force-stop', 'pkg'),
                               subprocess.TimeoutExpired('adb', 30), subprocess.CompletedProcess([], 0, b'', b''))
        self.assertEqual(b'', output)
        self.assertEqual(2, run.call_count)
        self.assertEqual([{'event': 'retry:force_stop_timeout'}], self.events())

    def test_a_force_stop_in_one_shell_word_runs_once_more_too(self):
        _, run = self.adb(('shell', 'am force-stop pkg'),
                          subprocess.TimeoutExpired('adb', 30), subprocess.CompletedProcess([], 0, b'', b''))
        self.assertEqual(2, run.call_count)

    def test_a_force_stop_that_times_out_twice_raises(self):
        with self.assertRaises(subprocess.TimeoutExpired):
            self.adb(('shell', 'am', 'force-stop', 'pkg'), subprocess.TimeoutExpired('adb', 30),
                     subprocess.TimeoutExpired('adb', 30))

    def test_any_other_timeout_raises_at_once(self):
        with self.assertRaises(subprocess.TimeoutExpired):
            self.adb(('shell', 'dumpsys', 'input_method'), subprocess.TimeoutExpired('adb', 30))
        self.assertEqual([], self.events())

    def test_adb_gets_the_stretched_timeout_and_the_callers_arguments(self):
        with patch.object(os, 'getloadavg', return_value=(54.0, 0.0, 0.0)), patch.object(os, 'cpu_count', return_value=18), \
                patch.object(subprocess, 'run', return_value=subprocess.CompletedProcess([], 0, 'out', '')) as run:
            self.assertEqual('out', steady['adb']('emulator-5556', 'shell', 'ls', text=True, timeout=30))
        self.assertEqual(['adb', '-s', 'emulator-5556', 'shell', 'ls'], run.call_args.args[0])
        self.assertEqual((90, True, True), (run.call_args.kwargs['timeout'], run.call_args.kwargs['text'],
                                            run.call_args.kwargs['check']))


class Report(Steady):
    def test_the_report_holds_event_names_and_nothing_of_the_command(self):
        self.agent(('type', 'private words'), failure(UNPARSED, 'Not dispatched.'), OK)
        text = self.report.read_text()
        self.assertNotIn('private', text)
        self.assertEqual([['event', 'helper_shape']], [list(json.loads(line)) for line in text.splitlines()])

    def test_report_points_this_process_and_its_children_at_the_runs_folder(self):
        steady['report'](self.report.parent / 'run')
        self.assertEqual(str((self.report.parent / 'run' / 'device-events.jsonl').resolve()), os.environ['AW_DEVICE_EVENTS'])


class HelperShape(Steady):
    """E30: a parse error's report holds the helper's output in counts and names, never a value;
    agent-device prints it only with --debug or --json."""

    def test_the_report_tells_a_killed_helper_by_its_keys_and_nothing_of_their_values(self):
        details = {'stdout': KILLED, 'stderr': '', 'exitCode': 0, 'dispatched': 'unknown'}
        self.agent(('longpress', 1, 2, 8000), debugged(UNPARSED, 'May have reached the device.', details))
        self.assertEqual([{'event': 'no-retry:helper_output_unparsed', 'helper_shape': {
            'stdout': {'lines': 2, 'length': 73, 'keys': ['INSTRUMENTATION_CODE', 'INSTRUMENTATION_RESULT:shortMsg']},
            'stderr': {'lines': 0, 'length': 0, 'keys': []}}}], self.events())
        self.assertNotIn('crashed', self.report.read_text())

    def test_a_crashed_helper_adds_its_long_message_key_and_no_value_reaches_the_report(self):
        details = {'stdout': CRASHED, 'stderr': 'private words\n'}
        self.agent(('fill', 'private words'), debugged(UNPARSED, 'Not dispatched.', details), OK)
        shape = self.events()[0]['helper_shape']
        self.assertEqual(['INSTRUMENTATION_CODE', 'INSTRUMENTATION_RESULT:longMsg', 'INSTRUMENTATION_RESULT:shortMsg'],
                         shape['stdout']['keys'])
        self.assertEqual({'lines': 1, 'length': 14, 'keys': []}, shape['stderr'])
        for value in ('private', 'IllegalState', 'java'):
            self.assertNotIn(value, self.report.read_text())

    def test_the_snapshot_helpers_parsed_instrumentation_gives_its_names_only(self):
        details = {'stderr': '', 'exitCode': 0, 'instrumentation': {'resultCode': 0, 'shortMsg': 'Process crashed.',
                                                                    'private words': 1}}
        self.agent(('snapshot',), debugged(UNPARSED.replace('automation', 'snapshot'), '', details), OK)
        shape = self.events()[0]['helper_shape']
        self.assertEqual(['resultCode', 'shortMsg'], shape['instrumentation'])
        self.assertNotIn('crashed', self.report.read_text())

    def test_a_callers_json_is_left_as_it_is_and_its_error_gives_the_shape(self):
        error = {'success': False, 'error': {'message': UNPARSED, 'details': {'stdout': KILLED}}}
        output = subprocess.CompletedProcess([], 1, json.dumps(error), '')
        result, calls = self.agent(('snapshot', '--json'), output, OK)
        self.assertEqual((0, [['snapshot', '--json']] * 2), (result.returncode, calls))
        self.assertEqual(2, self.events()[0]['helper_shape']['stdout']['lines'])

    def test_a_parse_error_without_details_records_none(self):
        self.agent(('snapshot',), failure(UNPARSED), OK)
        self.assertEqual([None], [event['helper_shape'] for event in self.events()])


class DebugTakenOff(Steady):
    """What --debug adds to standard error is taken off: callers see what agent-device prints
    without it."""

    def test_debug_goes_before_a_bare_double_dash(self):
        _, calls = self.agent(('type', '--', '--json'), OK)
        self.assertEqual([['type', D, '--', '--json']], calls)

    def test_a_failure_reaches_the_caller_as_without_debug(self):
        tail = ['{', '"phase": "daemon_request"', '}', 'Not dispatched.']
        result, _ = self.agent(('press', 1, 2), debugged('Element not found', 'Not dispatched.', {'ref': 'e1'}, tail))
        self.assertEqual(failure('Element not found', 'Not dispatched.').stderr, result.stderr)

    def test_a_log_tail_with_no_details_is_taken_off(self):
        result, _ = self.agent(('press', 1, 2), debugged('Element not found', '', None, ['{', '}']))
        self.assertEqual(failure('Element not found').stderr, result.stderr)

    def test_a_failure_with_no_body_keeps_its_one_summary(self):
        line = summary('Element not found')
        result, _ = self.agent(('press', 1, 2), subprocess.CompletedProcess([], 1, '', line + '{\n}\n' + line))
        self.assertEqual(line, result.stderr)

    def test_the_log_tail_is_not_read_as_the_dispatch(self):
        # The tail is an earlier command's log: its Not dispatched. is not this press's.
        result, calls = self.agent(('press', 1, 2), debugged(UNPARSED, 'May have reached the device.', {},
                                                             ['Not dispatched.']))
        self.assertEqual((1, 1), (result.returncode, len(calls)))
        self.assertEqual(failure(UNPARSED, 'May have reached the device.').stderr, result.stderr)

    def test_a_body_quoting_braces_is_kept(self):
        body = 'Message: the helper said\n{\nnothing\n}\nLog: diagnostics.json\n'
        result, _ = self.agent(('press', 1, 2), debugged('Element not found', '', {'ref': 'e1'}, ['x'], body))
        self.assertEqual(summary('Element not found') + body + summary('Element not found'), result.stderr)

    def test_success_loses_only_the_diagnostics_lines(self):
        result, _ = self.agent(('press', 1, 2), subprocess.CompletedProcess([], 0, 'done\n', DIAG + 'note\n' + DIAG))
        self.assertEqual(('done\n', 'note\n'), (result.stdout, result.stderr))

    def test_a_callers_own_debug_output_is_left_as_it_is(self):
        output = debugged(UNPARSED, 'Not dispatched.', {'stdout': KILLED})
        text = output.stderr
        result, calls = self.agent(('press', 1, 2, D), output, OK)
        self.assertEqual([['press', '1', '2', D]] * 2, calls)
        self.assertEqual(2, self.events()[0]['helper_shape']['stdout']['lines'])
        self.assertEqual(text, output.stderr)


class Command(Steady):
    def test_run_as_agent_device_it_passes_output_and_exit_code_through(self):
        with patch.object(subprocess, 'run', return_value=subprocess.CompletedProcess([], 3, 'out\n', 'err\n')), \
                patch('sys.stdout') as out, patch('sys.stderr') as err:
            self.assertEqual(3, steady['main'](['screenshot', 'x.png']))
        out.write.assert_called_once_with('out\n')
        err.write.assert_called_once_with('err\n')

    def test_agent_device_naming_this_file_is_refused(self):
        with patch.dict(os.environ, {'AGENT_DEVICE': str(HERE / 'device_steady.py')}):
            with self.assertRaisesRegex(RuntimeError, 'device_open command'):
                steady['agent'](('snapshot',))


class UiAutomationHeld(Steady):
    """E30: a UiAutomation connection agent-device's helper left keeps every service unbound."""

    def services(self, dumpsys, waits):
        device = object.__new__(a11y['Device'])
        device.shell = lambda *args: dumpsys if args[0] == 'dumpsys' else ''
        close = unittest.mock.Mock(return_value='')
        with patch.object(a11y['Device'], 'wait', side_effect=waits), patch.dict(a11y['agent_ui'], {'run': close}):
            device.services(a11y['SERVICE'])
        return close

    def test_a_held_connection_is_closed_and_the_bind_waited_for_again(self):
        close = self.services('Ui Automation[eventTypes=TYPES_ALL_MASK]', [RuntimeError('no bind'), True])
        close.assert_called_once_with('close')
        self.assertEqual([{'event': 'retry:ui_automation_held'}], self.events())

    def test_without_one_the_unbound_service_is_a_failure(self):
        with self.assertRaisesRegex(RuntimeError, 'no bind'):
            self.services('Bound services:{}', [RuntimeError('no bind'), True])
        self.assertEqual([], self.events())


class TrialRunAgain(Steady):
    """A CPU trial agent-device stopped runs once more in a folder of its own; a keyboard fault does not."""

    def attempt(self, outcomes):
        folders = []

        def record(agent, renderer, folder):
            folders.append(folder.name)
            outcome = outcomes.pop(0)
            if isinstance(outcome, str):
                if outcome != 'keyboard':
                    steady['record'](outcome)
                raise RuntimeError('Trial failed')
            return outcome
        names = {'prepare': lambda *args: None, 'record': record}
        with patch.dict(trials['attempt'].__globals__, names):
            result = trials['attempt'](None, 'agent', 'rust', {}, 1, self.report.parent / 'rust-1')
        return result, folders

    def test_a_trial_agent_device_stopped_runs_again_in_a_new_folder(self):
        (folder, digests), folders = self.attempt(['no-retry:helper_output_unparsed', {'typing': 1}])
        self.assertEqual(['rust-1', 'rust-1-again'], folders)
        self.assertEqual(('rust-1-again', {'typing': 1}), (folder.name, digests))
        self.assertIn({'event': 'retry:trial'}, self.events())

    def test_a_trial_the_keyboard_failed_is_not_run_again(self):
        with self.assertRaisesRegex(RuntimeError, 'Trial failed'):
            self.attempt(['keyboard', {'typing': 1}])
        self.assertEqual([], self.events())

    def test_a_trial_that_failed_after_agent_device_recovered_is_not_run_again(self):
        with self.assertRaisesRegex(RuntimeError, 'Trial failed'):
            self.attempt(['retry:helper_output_unparsed', {'typing': 1}])
        self.assertNotIn({'event': 'retry:trial'}, self.events())


if __name__ == '__main__':
    unittest.main()
