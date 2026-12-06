"""typing_verdict.py against digests of known variants of run.sh's text (E29): stalled taps typed
as long-press hints, holds typed as taps, a wrong key and dropped presses, with synthetic frame
logs and edit traces. No device."""
import json
from pathlib import Path
import runpy
import sys
import tempfile
import unittest
from unittest import mock

v = runpy.run_path(str(Path(__file__).with_name('typing_verdict.py')))
EXPECTED, HINTS, sha = v['EXPECTED'], v['HINTS'], v['sha']
LETTER, HINT = v['HELD_KEY'], HINTS[v['HELD_KEY']]


def digest(text):
    return {'utf16_units': len(text), 'sha256': sha(text)}


def popup(text, letters=()):
    return digest(text + ''.join(LETTER if i in letters else HINT for i in range(v['HOLDS'])))


def frame_log(stamps_ms):
    """aw-render frame lines whose touch stamps are the given ms, plus a strip frame's zero."""
    lines = [f'12-06 05:00:00.000  1  1 D aw-render: frame draw_ns=1 post_ns=2 touch_ns={int(ms * 1e6)} '
             'choreographer_ns=3 vsync_id=4 worker_ns=5 gpu_wait_ns=6' for ms in stamps_ms]
    return '\n'.join(lines + ['12-06 05:00:00.000  1  1 D aw-render: frame draw_ns=1 touch_ns=0'])


def trace(late_units, presses=300, lag=150, late_lag=400):
    """A frame log stamping each press and its release, and an edit trace that grows a composing
    word by one unit at each release: lag ms after its press, or late_lag for late_units."""
    downs = [1000 + 800 * i for i in range(presses)]
    stamps = [t for d in downs for t in (d, d + 35)]
    edits = [[d + (late_lag if i in late_units else lag), i, i + 1] for i, d in enumerate(downs)]
    return frame_log(stamps), edits


class StalledTouches(unittest.TestCase):
    def test_expected_text_and_holds(self):
        verdict = v['classify'](digest(EXPECTED), popup(EXPECTED))
        self.assertEqual((verdict['kind'], verdict['popup'], v['code'](verdict)), ('expected', 'expected', 0))

    def test_three_hints_anywhere_without_timing(self):
        typed = v['with_hints'](EXPECTED, [100, 102, 117])
        verdict = v['classify'](digest(typed), popup(typed))
        self.assertEqual((verdict['kind'], verdict['hint_units'], verdict['popup']), ('stalled', [100, 102, 117], 'expected'))
        self.assertEqual(v['code'](verdict), v['STALLED'])
        self.assertIn('not a wrong key', v['message'](verdict))

    def test_five_hints_found_among_the_late_units(self):
        hinted = [65, 66, 69, 156, 160]
        log, edits = trace(hinted + [10, 120, 250])
        verdict = v['classify'](digest(v['with_hints'](EXPECTED, hinted)), None, log, edits)
        self.assertEqual((verdict['kind'], verdict['hint_units']), ('stalled', hinted))
        self.assertEqual((verdict['press_stamps'], verdict['late_units'], verdict['hint_lags_ms']), (300, 8, [400] * 5))
        self.assertEqual(verdict['hint_stamped_holds_ms'], [35] * 5)
        self.assertIn('5 of them drew both stamps, 35 ms apart', v['message'](verdict))

    def test_holds_typed_as_taps(self):
        verdict = v['classify'](digest(EXPECTED), popup(EXPECTED, letters=(2, 5)))
        self.assertEqual((verdict['popup'], verdict['short_holds'], v['code'](verdict)), ('short holds', [2, 5], v['STALLED']))
        self.assertIn('typed the letter', v['message'](verdict))


class OtherCauses(unittest.TestCase):
    def assertWrong(self, text, kind, units):
        verdict = v['classify'](digest(text), popup(text))
        self.assertEqual((verdict['kind'], verdict['wrong'], verdict['wrong_units']), ('wrong key', kind, units))
        self.assertEqual(v['code'](verdict), v['OTHER'])
        self.assertIn('not a stalled touch', v['message'](verdict))

    def test_another_character(self):
        self.assertWrong(EXPECTED[:117] + EXPECTED[0] + EXPECTED[118:], 'another character', [117])

    def test_swap_at_a_runs_edge(self):
        self.assertWrong(EXPECTED[:24] + EXPECTED[25] + EXPECTED[24] + EXPECTED[26:], 'two units swapped', [24, 25])

    def test_press_dropped_and_another_key_typed(self):
        rest = EXPECTED[:75] + EXPECTED[76:]
        self.assertWrong(rest[:200] + EXPECTED[0] + rest[200:], 'a press dropped and another key typed', [75, 200])

    def test_dropped_presses_and_a_hint(self):
        short = EXPECTED[:75] + EXPECTED[79:]
        verdict = v['classify'](digest(v['with_hints'](short, [74])), None, frame_log([1000 + 800 * i for i in range(296)]))
        self.assertEqual((verdict['kind'], verdict['hint_units'], verdict['press_stamps']), ('dropped', [74], 296))
        self.assertEqual(verdict['missing_by_run'], [0, 0, 0, 4] + [0] * 8)
        self.assertEqual(v['code'](verdict), v['OTHER'])

    def test_unexplained_digest_and_popup(self):
        verdict = v['classify']({'utf16_units': 300, 'sha256': sha('x')})
        self.assertEqual((verdict['kind'], v['code'](verdict)), ('unexplained', v['OTHER']))
        verdict = v['classify'](digest(EXPECTED), {'utf16_units': 308, 'sha256': sha('x')})
        self.assertEqual((verdict['popup'], v['code'](verdict)), ('unexplained', v['OTHER']))


class Timing(unittest.TestCase):
    def test_press_stamps_take_each_press_once(self):
        # A press drawn with its release, one drawn only once (perhaps its release), and repeats.
        log = frame_log([1000, 1035, 1035, 2000, 2000])
        self.assertEqual(v['press_stamps'](log), [(1000, 35), (1965, None)])

    def test_arrivals_follow_the_length(self):
        # A composing word replaced whole at each key, then shortened and grown past its length.
        edits = [[10, 0, 1], [20, 1, 2], [30, 2, 1], [40, 1, 3], [50, 3, 4]]
        self.assertEqual(v['arrivals'](edits), [10, 20, 40, 50])

    def test_lags_need_every_press_and_unit(self):
        self.assertIsNone(v['lags']([1, 2], [5]))
        self.assertEqual(v['lags']([1000, 2000], [1150, 2400]), [150, 400])


class Command(unittest.TestCase):
    def test_writes_the_verdict_and_exits_three_for_stalled_touches(self):
        typed = v['with_hints'](EXPECTED, [10])
        with tempfile.TemporaryDirectory() as folder:
            out = Path(folder)
            (out / 'rust-typing-digest.json').write_text(json.dumps(digest(typed)))
            (out / 'rust-popup-final-digest.json').write_text(json.dumps(popup(typed)))
            log, edits = trace([10])
            (out / 'rust-typing-timing.log').write_text(log)
            (out / 'rust-typing-edits.json').write_text(json.dumps({'request': '0' * 32, 'edits': edits}))
            with mock.patch.object(sys, 'argv', ['typing_verdict.py', folder, 'rust']), \
                    mock.patch('sys.stderr'):
                self.assertEqual(v['main'](), v['STALLED'])
            saved = json.loads((out / 'rust-typing-verdict.json').read_text())
        self.assertEqual((saved['kind'], saved['hint_units'], saved['late_units']), ('stalled', [10], 1))


if __name__ == '__main__':
    unittest.main()
