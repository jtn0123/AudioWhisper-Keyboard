"""Tests for calls.py, the reader of the probe's InputConnection call trace (E123)."""
import contextlib
import io
import json
import os
from pathlib import Path
import runpy
import tempfile
import unittest

calls = runpy.run_path(str(Path(__file__).with_name('calls.py')))

# A key as the probe records it: the commit, then the composing span, in one batch.
KEY = [[0, 'beginBatchEdit', True], [0, 'finishComposingText', False], [1, 'selection', False],
       [1, 'commitText', False], [1, 'setComposingRegion', True], [2, 'endBatchEdit:false', True]]


def shifted(key, by):
    return [[at + by, name, composing] for at, name, composing in key]


class CallTraceTest(unittest.TestCase):
    def write(self, trace):
        handle, path = tempfile.mkstemp(suffix='.json')
        with os.fdopen(handle, 'w') as out:
            json.dump(trace, out)
        self.addCleanup(os.remove, path)
        return path

    def test_a_trace_of_names_loads(self):
        trace = {'request': 'r', 'dropped': 0, 'calls': KEY + [[3, 'sendKeyEvent:down:delete', False],
                                                            [4, 'getSelectedText:null', False],
                                                            [5, 'setComposingText+', True]]}
        self.assertEqual(calls['load'](self.write(trace))['calls'][-1][1], 'setComposingText+')

    def test_anything_but_a_name_is_refused_unprinted(self):
        for name in ('commit text', 'commitText:42', 'x"y', '', 'commitText:'):
            path = self.write({'request': 'r', 'dropped': 0, 'calls': [[0, name, False]]})
            with self.assertRaises(ValueError) as caught:
                calls['load'](path)
            self.assertEqual(str(caught.exception), 'a call is not [uptime, name, composing]')

    def test_a_call_must_be_uptime_name_and_flag(self):
        for call in ([0, 'commitText'], ['0', 'commitText', False], [0, 'commitText', 1]):
            with self.assertRaises(ValueError):
                calls['load'](self.write({'request': 'r', 'dropped': 0, 'calls': [call]}))
        with self.assertRaises(ValueError):
            calls['load'](self.write({'request': 'r', 'calls': []}))

    def test_the_summary_marks_composing_changes_and_folds_repeats(self):
        trace = [[10, 'selection', False], [11, 'selection', False], [12, 'selection', False]] + shifted(KEY, 20)
        lines = calls['summary'](trace)
        self.assertEqual(lines[0].split(), ['0', 'selection', 'x3'])
        self.assertIn('beginBatchEdit | +c', lines[1])
        self.assertIn('finishComposingText | -c', lines[2])
        self.assertIn('setComposingRegion | +c', lines[-2])

    def test_writes_leave_out_the_reads_but_keep_their_composing_state(self):
        trace = [[0, 'getTextBeforeCursor', False], [1, 'requestCursorUpdates+', False]] + shifted(KEY, 5)
        names = [line.split()[1] for line in calls['summary'](trace, writes=True)]
        self.assertNotIn('getTextBeforeCursor', names)
        self.assertNotIn('requestCursorUpdates+', names)
        self.assertEqual(names[0], 'beginBatchEdit')

    def test_the_gap_is_the_largest_from_a_commit_to_its_composing_span(self):
        late = shifted(KEY, 100)
        late[4][0] += 13
        self.assertEqual(calls['composing_gap'](KEY + late + shifted(KEY, 200)), 13)

    def test_a_commit_without_a_composing_span_after_it_has_no_gap(self):
        trace = [[0, 'commitText', False], [5, 'deleteSurroundingText', False], [9, 'setComposingRegion', True]]
        self.assertIsNone(calls['composing_gap'](trace))
        self.assertIsNone(calls['composing_gap']([]))

    def test_the_command_prints_counts_lines_and_the_gap(self):
        path = self.write({'request': 'r', 'dropped': 2, 'calls': KEY})
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            calls['main']([path, '--writes'])
        lines = out.getvalue().splitlines()
        self.assertEqual(lines[0], 'calls 6 dropped 2')
        self.assertEqual(lines[-1], 'largest commit to composing gap 0 ms')
        with self.assertRaises(SystemExit):
            calls['main']([])


if __name__ == '__main__':
    unittest.main()
