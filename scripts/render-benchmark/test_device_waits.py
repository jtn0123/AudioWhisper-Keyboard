"""Unit tests of a11y_device's settings switch and IME tree waits (E123), on a fake probe.

`set_switch` takes a row's own checked state, not a tap, as the sign a switch turned: the screen
can drop a tap. These tests script what the screen does with each tap and check that a dropped
one is made again, that a turned row is never tapped, and that each way of failing says why.
"""
from pathlib import Path
import runpy
import unittest
from unittest import mock

device = runpy.run_path(str(Path(__file__).with_name('a11y_device.py')))
LABEL = 'A switch row'


class FakeDevice(device['Device']):
    """A Device whose clock only moves when it waits or reads, with one scripted switch row.

    TAPS says what the screen does with each tap: 'take' turns the row at once, 'drop' leaves
    it, and an integer turns it only after that many more reads of the row.
    """

    def __init__(self, checked=False, taps=(), found=True):
        self.switch_log, self.saved, self.clock = [], {}, 0.0
        self.checked, self.found, self.script = checked, found, list(taps)
        self.tapped, self.pending = 0, None

    def wait(self, check, message, timeout=10):
        deadline = self.clock + timeout
        while self.clock < deadline:
            result = check()
            if result:
                return result
            self.clock += 0.5
        raise RuntimeError(message)

    def located(self, label):
        assert label == LABEL
        self.clock += 0.3
        if self.pending is not None:
            self.pending -= 1
            if self.pending <= 0:
                self.checked, self.pending = not self.checked, None
        return {'found': self.found, 'visible': self.found, 'checked': self.checked,
                'bounds': [0, 100, 1000, 200]}

    def tap(self, x, y):
        self.tapped += 1
        outcome = self.script.pop(0) if self.script else 'drop'
        if outcome == 'take':
            self.checked = not self.checked
        elif isinstance(outcome, int):
            self.pending = outcome

    def save(self, name, value):
        self.saved[name] = value


class SetSwitchTest(unittest.TestCase):
    def setUp(self):
        patcher = mock.patch.dict('os.environ', {'AGENT_DEVICE': 'fake'})
        patcher.start()
        self.addCleanup(patcher.stop)

    def test_a_tap_that_takes_is_made_once(self):
        d = FakeDevice(taps=['take'])
        d.set_switch(LABEL, True, 'missing')
        self.assertEqual((d.checked, d.tapped), (True, 1))
        self.assertEqual(d.saved['switch-taps.json'], [{'enabled': True, 'taps': [[True]]}])

    def test_a_dropped_tap_is_made_again(self):
        d = FakeDevice(taps=['drop', 'take'])
        d.set_switch(LABEL, True, 'missing')
        self.assertEqual((d.checked, d.tapped), (True, 2))
        first, second = d.switch_log[0]['taps']
        self.assertTrue(first and not any(first), 'the dropped tap read back only the old state')
        self.assertEqual(second, [True])

    def test_a_row_already_turned_is_never_tapped(self):
        d = FakeDevice(checked=True)
        d.set_switch(LABEL, True, 'missing')
        self.assertEqual(d.tapped, 0)

    def test_a_late_update_is_read_before_a_second_tap(self):
        # The row turns on its fourth read after the tap: past the 2 s the tap is given, but
        # the fresh read before any second tap sees it.
        d = FakeDevice(taps=[4])
        d.set_switch(LABEL, True, 'missing')
        self.assertEqual((d.checked, d.tapped), (True, 1))

    def test_a_row_that_never_shows_raises_the_missing_message_alone(self):
        d = FakeDevice(found=False)
        with self.assertRaises(RuntimeError) as raised:
            d.set_switch(LABEL, True, 'Renderer switch not found')
        # renderer() compares the message exactly before writing the setting itself.
        self.assertEqual(str(raised.exception), 'Renderer switch not found')
        self.assertEqual(d.tapped, 0)

    def test_a_switch_that_never_turns_says_how_often_it_was_tapped(self):
        d = FakeDevice(taps=[])
        with self.assertRaises(RuntimeError) as raised:
            d.set_switch(LABEL, True, 'missing')
        self.assertRegex(str(raised.exception), r'^Settings switch did not turn: A switch row \(taps \d+\)$')
        self.assertGreater(d.tapped, 1)
        self.assertFalse(d.checked)

    def test_a_row_without_a_switch_fails_before_any_tap(self):
        d = FakeDevice()
        d.checked = None
        with self.assertRaises(RuntimeError) as raised:
            d.set_switch(LABEL, True, 'missing')
        self.assertEqual(str(raised.exception), 'Settings row has no switch state: ' + LABEL)
        self.assertEqual(d.tapped, 0)


class CaptureTest(unittest.TestCase):
    def capture_failure(self, nodes, **reply):
        d = FakeDevice()
        d.tree = lambda: {'nodes': nodes, 'generation': 4, **reply}
        with self.assertRaises(RuntimeError) as raised:
            d.capture('ready-caps', lambda ns: any(n.get('text') == 'E' for n in ns),
                      describe=lambda ns: {'lower_e_keys': sum(n.get('text') == 'e' for n in ns)})
        return str(raised.exception)

    def test_a_tree_without_the_wanted_key_says_it_did_not_match(self):
        message = self.capture_failure([{'text': 'e', 'visible': True, 'bounds': [0, 0, 10, 10]}])
        self.assertTrue(message.startswith('Expected stable IME state not reached: ready-caps (last: '))
        for part in ('"matched": false', '"on_screen": true', '"lower_e_keys": 1', '"generation": 4',
                     '"nodes": 1', '"error": null'):
            self.assertIn(part, message)

    def test_a_probe_error_is_named(self):
        message = self.capture_failure(None, error='No keyboard window')
        for part in ('"error": "No keyboard window"', '"nodes": 0', '"matched": false'):
            self.assertIn(part, message)


if __name__ == '__main__':
    unittest.main()
