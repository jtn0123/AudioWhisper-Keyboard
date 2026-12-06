"""Check repeat-timing.py's reading of the field's edit trace against the keyboard's hook (E14).
Synthetic timestamps only; needs no emulator, so the gate runs it."""
from pathlib import Path
import runpy
import unittest

HERE = Path(__file__).resolve().parent
timing = runpy.run_path(str(HERE / 'repeat-timing.py'))
oracle = runpy.run_path(str(HERE / 'delete-timing.py'))
DOWN = 10_000


def hook_log(ticks, up, hold=300, wait=50, lag=0):
    """The aw-delete lines for one hold: each tick logs its attempt, outcome and next deadline."""
    lines = ['down down_ms=%d at_ms=%d' % (DOWN, DOWN),
             'hold down_ms=%d at_ms=%d due_ms=%d reference_due_ms=%d' % (DOWN, DOWN + lag, DOWN + lag + hold, DOWN + lag + 300)]
    for tick in ticks:
        lines += ['attempt down_ms=%d at_ms=%d' % (DOWN, tick), 'tick down_ms=%d at_ms=%d' % (DOWN, tick),
                  'repeat down_ms=%d at_ms=%d due_ms=%d reference_due_ms=%d' % (DOWN, tick, tick + wait, tick + 50)]
    return '\n'.join(lines + ['up down_ms=%d at_ms=%d' % (DOWN, up)])


def ticks(count, start=DOWN + 301, step=52):
    return [start + step * i for i in range(count)]


class DeleteSummaryTests(unittest.TestCase):
    def summary(self, edits, tick_times=None, before=1088, lag=0):
        tick_times = ticks(5) if tick_times is None else tick_times
        hook = oracle['verify'](hook_log(tick_times, DOWN + 2000, lag=lag), before, before - len(tick_times))
        return timing['delete_summary'](hook, edits, before, before - len(tick_times))

    def test_repeat_start_and_interval_come_from_the_fields_own_edit_times(self):
        edits = [[tick + 4, 1, 0] for tick in ticks(5)]
        edits[2][0] += 3
        result = self.summary(edits)
        self.assertEqual(result['field_edits'], 5)
        self.assertEqual(result['hold_due_after_down_ms'], 300)
        self.assertEqual(result['repeat_deadlines_ms'], [50])
        self.assertEqual(result['repeat_start_ms'], 305)
        self.assertEqual(result['interval_ms'], {'n': 4, 'min': 49, 'median': 52, 'max': 55})
        self.assertEqual(result['tick_interval_ms'], {'n': 4, 'min': 52, 'median': 52, 'max': 52})
        self.assertEqual(result['tick_to_field_ms'], {'n': 5, 'min': 4, 'median': 4, 'max': 7})
        self.assertEqual(result['held_ms'], 2000)
        self.assertEqual(result['last_edit_after_up_ms'], ticks(5)[-1] + 4 - DOWN - 2000)

    def test_an_edit_that_is_not_one_unit_deleted_fails(self):
        for wrong in ([2, 0], [1, 1], [0, 1]):
            edits = [[tick + 4, 1, 0] for tick in ticks(5)]
            edits[3][1:] = wrong
            with self.assertRaisesRegex(AssertionError, 'other than one unit deleted'):
                self.summary(edits)

    def test_a_missing_or_extra_field_edit_fails(self):
        edits = [[tick + 4, 1, 0] for tick in ticks(5)]
        for wrong in (edits[:-1], edits + [[edits[-1][0] + 50, 1, 0]]):
            with self.assertRaisesRegex(AssertionError, 'differ from the admitted repeats'):
                self.summary(wrong)

    def test_an_edit_before_its_tick_fails(self):
        edits = [[tick + 4, 1, 0] for tick in ticks(5)]
        edits[0][0] = ticks(5)[0] - 1
        with self.assertRaisesRegex(AssertionError, 'precedes its tick'):
            self.summary(edits)

    def test_edits_out_of_order_fail(self):
        edits = [[tick + 4, 1, 0] for tick in ticks(5)]
        edits[1][0], edits[2][0] = edits[2][0], edits[1][0]
        with self.assertRaisesRegex(AssertionError, 'out of order'):
            self.summary(edits)

    def test_a_changed_hold_or_repeat_deadline_never_reaches_the_summary(self):
        edits = [[tick + 4, 1, 0] for tick in ticks(5)]
        with self.assertRaisesRegex(AssertionError, 'Long-press delay changed'):
            oracle['verify'](hook_log(ticks(5), DOWN + 2000, hold=301), 1088, 1083)
        with self.assertRaisesRegex(AssertionError, 'repeat interval differs'):
            oracle['verify'](hook_log(ticks(5), DOWN + 2000, wait=51), 1088, 1083)
        self.assertEqual(self.summary(edits)['field_edits'], 5)

    def test_the_hold_coroutines_start_lag_shows_in_the_due_after_down(self):
        edits = [[tick + 4, 1, 0] for tick in ticks(5)]
        self.assertEqual(self.summary(edits, lag=1)['hold_due_after_down_ms'], 301)


class LetterSummaryTests(unittest.TestCase):
    def test_one_edit_on_a_long_press_is_no_repeat(self):
        result = timing['letter_summary']([[5000, 0, 1]], 1)
        self.assertEqual(result, {'field_edits': 1, 'units_added': 1, 'units_removed': 0, 'units_after': 1,
                                  'repeated': False, 'interval_ms': {'n': 0}})

    def test_a_letter_that_repeats_is_reported_with_its_interval(self):
        result = timing['letter_summary']([[5000, 0, 1], [5300, 0, 1], [5350, 0, 1]], 3)
        self.assertTrue(result['repeated'])
        self.assertEqual(result['interval_ms'], {'n': 2, 'min': 50, 'median': 175.0, 'max': 300})

    def test_a_replaced_letter_is_not_a_repeat(self):
        result = timing['letter_summary']([[5000, 0, 1], [5400, 1, 1]], 1)
        self.assertFalse(result['repeated'])
        self.assertEqual(result['field_edits'], 2)

    def test_edits_that_do_not_account_for_the_field_fail(self):
        for edits, units in (([[5000, 0, 1]], 2), ([[5000, 0, 2], [5100, 1, 0]], 2)):
            with self.assertRaisesRegex(AssertionError, 'do not account for the field'):
                timing['letter_summary'](edits, units)


if __name__ == '__main__':
    unittest.main()
