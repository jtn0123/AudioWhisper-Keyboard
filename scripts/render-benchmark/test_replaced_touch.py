"""Check replaced-touch.py's verdicts on a finger held across a keyboard replacement (E115).
Synthetic traces, logs and dispatcher dumps only; needs no emulator, so the gate runs it."""
from pathlib import Path
import runpy
import unittest

HERE = Path(__file__).resolve().parent
check = runpy.run_path(str(HERE / 'replaced-touch.py'))
RETYPED, REPLACED = 1000, 1100


def motion(action, ms):
    """A recent-queue line as the input dispatcher dumps it; eventTime is in nanoseconds."""
    return ('    MotionEvent(deviceId=-1, eventTime=%d, source=TOUCHSCREEN, displayId=0, action=%s, '
            'actionButton=0x00000000, flags=0x00000000, metaState=0x00000000, buttonState=0x00000000, '
            'classification=NONE, edgeFlags=0x00000000, xPrecision=1.0, yPrecision=1.0, xCursorPosition=nan, '
            'yCursorPosition=nan, pointers=[0: (1.0, 2.0)]), policyFlags=0x62000000, age=5ms'
            ) % (ms * 1_000_000, action)


def digest(units=1088, sha='a', start=1085, end=None):
    return {'utf16_units': units, 'sha256': sha, 'selection_start': start,
            'selection_end': start if end is None else end}


def steps(times, start=1088):
    """Cursor steps one unit left at each time."""
    return [[t, start - i - 1, start - i - 1] for i, t in enumerate(times)]


class ParsingTests(unittest.TestCase):
    def test_only_view_event_12_of_the_profile_tag_is_a_replacement(self):
        log = '\n'.join(['   966.705   676   827 D aw-profile: view event=12 id=7 live=1 released=0',
                         '   966.900   676   827 D aw-profile: view event=9 id=7 live=1 released=0',
                         '   967.001   676   827 D aw-other: view event=12 id=7 live=1 released=0',
                         '--------- beginning of main'])
        self.assertEqual(check['replacements'](log), [966705])

    def test_motion_events_are_read_in_uptime_ms_and_nothing_else(self):
        dump = '\n'.join(['  RecentQueue: length=4', '    DeviceResetEvent(deviceId=3), policyFlags=0x0, age=9ms',
                          motion('DOWN', 2000), '    KeyEvent(deviceId=-1, eventTime=3000000000, action=UP)',
                          motion('UP', 10000)])
        self.assertEqual(check['touches'](dump), [('DOWN', 2000), ('UP', 10000)])

    def test_the_last_gesture_starts_at_its_down(self):
        events = [('DOWN', 10), ('UP', 20), ('DOWN', 1000), ('MOVE', 2000), ('UP', 9000)]
        self.assertEqual(check['gesture'](events), (1000, 9000, True))

    def test_a_gesture_whose_down_dropped_out_starts_at_its_oldest_kept_event(self):
        self.assertEqual(check['gesture']([('MOVE', 1000), ('MOVE', 2000), ('UP', 9000)]), (1000, 9000, False))
        self.assertEqual(check['gesture']([('UP', 20), ('MOVE', 1000), ('UP', 9000)]), (1000, 9000, False))

    def test_no_up_is_no_gesture(self):
        self.assertIsNone(check['gesture']([('DOWN', 1000), ('MOVE', 2000)]))


class SpaceTests(unittest.TestCase):
    def result(self, times, replaced=(REPLACED,), edits=(), after=None, number_pad=True, extra=()):
        selections = steps(times) + list(extra)
        trace = {'edits': list(edits), 'selections': selections, 'retyped': RETYPED}
        after = after or digest(start=selections[-1][1] if selections else 1088)
        return check['space_result'](digest(start=1088), after, trace, list(replaced), number_pad)

    def test_a_swipe_that_goes_on_over_the_new_keys_passes(self):
        result = self.result([500, 800, 1000, 1300, 1800, 2300, 2800])
        self.assertTrue(result['passed'])
        self.assertEqual((result['steps_after_replacement'], result['units_moved_after_replacement']), (3, 3))
        self.assertEqual((result['retype_to_replacement_ms'], result['last_step_after_replacement_ms']), (100, 1700))

    def test_steps_still_in_flight_at_the_replacement_do_not_show_the_swipe_went_on(self):
        # Every finger cancelled, as before the decision: two steps already sent land just after it.
        result = self.result([500, 800, 1000, 1300, 1500])
        self.assertFalse(result['passed'])
        self.assertEqual(result['steps_after_replacement'], 0)

    def test_a_lift_that_types_fails(self):
        self.assertFalse(self.result([500, 800, 1000, 1800, 2300], edits=[[2900, 0, 1]],
                                     after=digest(units=1089, sha='b', start=1084))['passed'])

    def test_an_edit_that_leaves_the_text_as_it_was_still_fails(self):
        self.assertFalse(self.result([500, 800, 1000, 1800, 2300], edits=[[2900, 1, 1]])['passed'])

    def test_no_replacement_fails(self):
        self.assertFalse(self.result([500, 800, 1000, 1800, 2300], replaced=())['passed'])

    def test_no_number_pad_after_fails(self):
        self.assertFalse(self.result([500, 800, 1000, 1800, 2300], number_pad=False)['passed'])

    def test_a_range_selected_fails(self):
        self.assertFalse(self.result([500, 800, 1000, 1800, 2300], extra=[[2400, 1000, 1083]],
                                     after=digest(start=1083))['passed'])

    def test_a_field_not_left_at_the_last_step_fails(self):
        self.assertFalse(self.result([500, 800, 1000, 1800, 2300], after=digest(start=1088))['passed'])


class LetterTests(unittest.TestCase):
    def result(self, events, retype=True, replaced=(REPLACED,), edits=(), units=0):
        trace = {'edits': list(edits), 'selections': [], 'retyped': RETYPED if retype else -1}
        return check['letter_result'](trace, list(replaced), events, units, retype)

    def test_a_finger_on_a_gone_key_held_across_the_replacement_types_nothing(self):
        result = self.result([('DOWN', 500), ('UP', 8500)])
        self.assertTrue(result['passed'])
        self.assertEqual((result['down_before_replacement_ms'], result['up_after_replacement_ms']), (600, 7400))

    def test_a_gone_key_that_types_fails(self):
        self.assertFalse(self.result([('DOWN', 500), ('UP', 8500)], edits=[[8510, 0, 1]], units=1)['passed'])

    def test_a_hold_lifted_before_the_replacement_proves_nothing(self):
        self.assertFalse(self.result([('DOWN', 500), ('UP', 1050)])['passed'])

    def test_a_hold_that_began_after_the_replacement_proves_nothing(self):
        self.assertFalse(self.result([('DOWN', 1200), ('UP', 9200)])['passed'])

    def test_a_replacement_stamped_before_the_retype_fails(self):
        self.assertFalse(self.result([('DOWN', 500), ('UP', 8500)], replaced=(900,))['passed'])

    def test_the_control_types_one_unit(self):
        self.assertTrue(self.result([('DOWN', 500), ('UP', 8500)], retype=False, replaced=(), edits=[[8510, 0, 1]],
                                    units=1)['passed'])

    def test_a_control_that_types_nothing_or_is_replaced_fails(self):
        self.assertFalse(self.result([('DOWN', 500), ('UP', 8500)], retype=False, replaced=())['passed'])
        self.assertFalse(self.result([('DOWN', 500), ('UP', 8500)], retype=False, edits=[[8510, 0, 1]],
                                     units=1)['passed'])


if __name__ == '__main__':
    unittest.main()
