"""The seeded differential's system poses against a fake device whose SystemUI lags a cutout
change the way aw_keyboard's does (E53): it sizes the status bar from the display's cutout when
the configuration changes, and a cutout overlay changes the configuration before the cutout."""
from pathlib import Path
import runpy
import unittest
from unittest import mock

diff = runpy.run_path(str(Path(__file__).with_name('view-root-diff.py')))
CUTOUT = diff['CUTOUT']
# aw_keyboard's status bar in portrait: its own cutout, or the tall emulated one; landscape's is fixed.
PORTRAIT = {False: 132, True: 126}
LANDSCAPE = 74


class FakeDevice:
    def __init__(self, cutout=False, font='1.0', rotation='0'):
        self.overlay = self.display_cutout = cutout
        self.font, self.rotation = font, rotation
        self.calls = []
        self.configuration_changed()

    def configuration_changed(self):
        self.bar = PORTRAIT[self.display_cutout] if self.rotation in ('0', '2') else LANDSCAPE

    def adb(self, *args):
        self.calls.append(args)
        a = list(args[1:]) if args[0] == 'shell' else list(args)
        if a == ['cmd', 'overlay', 'list']:
            return ('[x] ' if self.overlay else '[ ] ') + CUTOUT + '\n'
        if a[:2] == ['cmd', 'overlay'] and a[-1] == CUTOUT:
            if (a[2] == 'enable') != self.overlay:
                self.overlay = a[2] == 'enable'
                self.configuration_changed()
                self.display_cutout = self.overlay
            return ''
        if a[:3] == ['cmd', 'overlay', 'enable-exclusive']:
            return ''
        if a[:2] == ['wm', 'user-rotation']:
            if a[2] == 'lock' and a[3] != self.rotation:
                self.rotation = a[3]
                self.configuration_changed()
            return ''
        if a[0] == 'settings' and a[1] in ('put', 'delete') and a[2] == 'system':
            value = a[4] if a[1] == 'put' else 'null'
            if a[3] == 'font_scale' and value != self.font:
                self.font = value
                self.configuration_changed()
            return ''
        if a == ['dumpsys', 'window', 'displays']:
            return 'mCurrentRotation=ROTATION_' + {'0': '0', '1': '90', '2': '180', '3': '270'}[self.rotation] + '\n'
        if a == ['dumpsys', 'window']:
            return 'InsetsSource id=1 type=statusBars frame=[0,0][1080,%d] visible=true\n' % self.bar
        raise AssertionError('unexpected adb call')

    def wait(self, check, message, timeout=10):
        if not check():
            raise RuntimeError(message)

    def font_writes(self):
        return [c[5] if c[2] == 'put' else 'null' for c in self.calls
                if c[:2] == ('shell', 'settings') and c[2] in ('put', 'delete') and c[4] == 'font_scale']


def pose(device, cutout, font='2.0', rotation='0'):
    with mock.patch('time.sleep'):
        diff['put_system'](device, {'font_scale': font, 'accelerometer_rotation': '0', 'user_rotation': rotation,
                                    'nav': 'buttons', 'cutout': cutout})


class StatusBarTests(unittest.TestCase):
    def test_bar_takes_the_cutout_switched_off_in_the_same_rotation(self):
        device = FakeDevice(cutout=True, font='2.0')
        pose(device, cutout=False)
        self.assertEqual(PORTRAIT[False], device.bar)

    def test_bar_takes_the_cutout_switched_on_in_the_same_rotation(self):
        device = FakeDevice(cutout=False, font='1.0')
        pose(device, cutout=True, font='1.3')
        self.assertEqual(PORTRAIT[True], device.bar)

    def test_bar_takes_the_cutout_switched_off_after_a_rotation(self):
        # f8a19a8b16 then fd44adddbc: landscape with the cutout, then portrait without it.
        device = FakeDevice(cutout=True, font='2.0', rotation='1')
        pose(device, cutout=False)
        self.assertEqual(PORTRAIT[False], device.bar)

    def test_no_cutout_change_writes_the_font_scale_once(self):
        device = FakeDevice(cutout=True, font='1.0')
        pose(device, cutout=True, font='2.0')
        self.assertEqual(['2.0'], device.font_writes())
        self.assertEqual(PORTRAIT[True], device.bar)

    def test_nudge_ends_on_the_pose_font_scale(self):
        device = FakeDevice(cutout=False, font='2.0')
        pose(device, cutout=True, font='2.0')
        self.assertEqual(['2.0', '1.15', '2.0'], device.font_writes())
        self.assertEqual('2.0', device.font)

    def test_nudge_moves_away_from_a_pose_at_the_nudge_value(self):
        device = FakeDevice(cutout=True, font='1.15')
        pose(device, cutout=False, font='1.15')
        self.assertEqual(['1.15', '1.0', '1.15'], device.font_writes())
        self.assertEqual(PORTRAIT[False], device.bar)

    def test_nudge_puts_an_unset_font_scale_back_unset(self):
        device = FakeDevice(cutout=True, font='1.3')
        pose(device, cutout=False, font='null')
        self.assertEqual(['null', '1.15', 'null'], device.font_writes())
        last = [c for c in device.calls if c[1] == 'settings' and c[4] == 'font_scale'][-1]
        self.assertEqual('delete', last[2])
        self.assertEqual(PORTRAIT[False], device.bar)

    def test_bars_settle_after_the_overlay_and_between_the_nudges(self):
        device = FakeDevice(cutout=True, font='2.0')
        pose(device, cutout=False)
        steps = [('overlay' if c[1] == 'cmd' and c[-1] == CUTOUT else 'font' if c[1] == 'settings' and c[4] == 'font_scale'
                  else 'bars' if c[1:] == ('dumpsys', 'window') else None) for c in device.calls]
        steps = [s for s in steps if s]
        cut = steps.index('overlay')
        self.assertEqual(['overlay', 'bars', 'bars', 'font', 'bars', 'bars', 'font', 'bars', 'bars'], steps[cut:])

    def test_bars_that_never_hold_still_are_reported_by_source(self):
        # E102: a status bar that flips between two heights at every read, and a held navigation bar.
        device, heights, clock = FakeDevice(), iter([132, 126] * 20), [0.0]
        device.adb = lambda *args: ('InsetsSource id=7 type=statusBars frame=[0,0][1080,%d] visible=true\n'
                                    'InsetsSource id=9 type=navigationBars frame=[0,2337][1080,2400]\n' % next(heights))
        with mock.patch('time.sleep', lambda s: clock.__setitem__(0, clock[0] + s)), \
                mock.patch('time.monotonic', lambda: clock[0]):
            with self.assertRaises(RuntimeError) as raised:
                diff['settle'](device)
        tall, short = 'id=7 frame=[0,0][1080,132]', 'id=7 frame=[0,0][1080,126]'
        self.assertEqual('System bars did not settle in 20 s: 11 reads 2 s apart; statusBars moved '
                         + ' -> '.join([tall, short] * 5 + [tall])
                         + '; navigationBars held id=9 frame=[0,2337][1080,2400]', str(raised.exception))


if __name__ == '__main__':
    unittest.main()
