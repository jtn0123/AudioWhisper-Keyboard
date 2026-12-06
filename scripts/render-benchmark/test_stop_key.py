"""stop-key.py's reading of the system: the pill's window, the app's started players, the reader
service's binding and the app's uid, from made-up dumpsys and pm texts.

Run with: python3 -I -B -m unittest discover -s scripts/render-benchmark -p test_stop_key.py
"""
from pathlib import Path
import runpy
import unittest

stop_key = runpy.run_path(str(Path(__file__).with_name('stop-key.py')))
PKG = stop_key['PKG']
UID = '10189'


def player(uid=UID, kind='android.media.AudioTrack', state='started', indent='  '):
    return (f'{indent}AudioPlaybackConfiguration piid:63 deviceIds:[2] session:1057 type:{kind} '
            f'u/pid:{uid}/4321 state:{state} attr:AudioAttributes: usage=USAGE_ASSISTANCE_ACCESSIBILITY')


def audio(*players):
    return '\n'.join(['Playback activity manager state:', '  players:', *players,
                      '  ducked players piids:[]', '  muted player piids:[]'])


def windows(*titles):
    return '\n'.join(['WINDOW MANAGER WINDOWS (dumpsys window windows)']
                     + [f'  Window #{n} Window{{3f2a1b{n} u0 {title}}}:' for n, title in enumerate(titles)])


def accessibility(bound, enabled):
    return '\n'.join(['ACCESSIBILITY MANAGER (dumpsys accessibility)', 'User state[',
                      '     attributes:{id=0, touchExplorationEnabled=false}',
                      '     Bound services:{' + bound + '}', '     Enabled services:{' + enabled + '}',
                      '     Binding services:{}', ']'])


READER = 'Service[label=AudioWhisper Read aloud, feedbackType[FEEDBACK_SPOKEN], capabilities=1]'


class AppUidTest(unittest.TestCase):
    def test_the_keyboards_uid_and_not_its_test_packages(self):
        listing = (f'package:{PKG}.test uid:10190\npackage:com.android.settings uid:1000\n'
                   f'package:{PKG} uid:{UID}\n')
        self.assertEqual(UID, stop_key['app_uid'](listing))

    def test_user_zeros_uid_when_one_is_listed_for_each_user(self):
        self.assertEqual(UID, stop_key['app_uid'](f'package:{PKG} uid:{UID},1010189\r\n'))

    def test_a_missing_keyboard_is_an_error_not_another_packages_uid(self):
        with self.assertRaises(RuntimeError):
            stop_key['app_uid'](f'package:{PKG}.test uid:10190\npackage:{PKG}x uid:10191\n')


class PillTest(unittest.TestCase):
    def test_the_pills_window_is_seen(self):
        self.assertTrue(stop_key['pill_shown'](windows('InputMethod', 'Stop reading', 'StatusBar')))

    def test_no_pill_and_titles_that_only_begin_alike(self):
        self.assertFalse(stop_key['pill_shown'](windows('InputMethod', 'StatusBar')))
        self.assertFalse(stop_key['pill_shown'](windows('Stop reading list')))
        self.assertFalse(stop_key['pill_shown']('  Window #3 Window{3f2a1b u10 Stop reading}:'))


class PlayersTest(unittest.TestCase):
    def test_each_started_audio_track_of_the_app_counts(self):
        self.assertEqual(2, stop_key['started_players'](audio(player(), player()), UID))

    def test_paused_tracks_and_other_apps_tracks_do_not(self):
        dump = audio(player(state='paused'), player(state='stopped'), player(uid='10042'), player(uid=UID + '0'))
        self.assertEqual(0, stop_key['started_players'](dump, UID))

    def test_other_player_types_do_not(self):
        self.assertEqual(0, stop_key['started_players'](audio(player(kind='android.media.MediaPlayer')), UID))

    def test_the_history_indented_further_does_not(self):
        self.assertEqual(0, stop_key['started_players'](audio(player(indent='    ')), UID))


class BoundTest(unittest.TestCase):
    def test_the_reader_bound(self):
        self.assertTrue(stop_key['reader_bound'](accessibility(READER, READER)))

    def test_enabled_but_not_bound_is_unbound(self):
        self.assertFalse(stop_key['reader_bound'](accessibility('', READER)))


class VerdictTest(unittest.TestCase):
    def test_reading_needs_the_pill_and_a_started_track(self):
        self.assertTrue(stop_key['reading']({'pill': True, 'started': 1}))
        self.assertFalse(stop_key['reading']({'pill': True, 'started': 0}))
        self.assertFalse(stop_key['reading']({'pill': False, 'started': 1}))

    def test_stopped_needs_neither(self):
        self.assertTrue(stop_key['stopped']({'pill': False, 'started': 0}))
        self.assertFalse(stop_key['stopped']({'pill': True, 'started': 0}))
        self.assertFalse(stop_key['stopped']({'pill': False, 'started': 1}))


if __name__ == '__main__':
    unittest.main()
