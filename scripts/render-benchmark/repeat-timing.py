"""Key repeat on the device, timed by when each edit reached the field (E14).

    AGENT_DEVICE=... ANDROID_SERIAL=... python3 -I -B scripts/render-benchmark/repeat-timing.py OUTPUT

Needs the current probe (`build.sh`, then `scripts/install-dev.sh --probe`) and a debug build of
the keyboard. On each renderer it holds Delete for two seconds at the end of the probe's
1,088-unit fixture, then a letter for two seconds in an empty field. The probe records when each
edit reached its field, in uptime milliseconds, with how many UTF-16 units it removed and added,
never the text. The keyboard's debug hook (`aw-delete`, read by delete-timing.py) gives Delete's
down and up times, its repeat ticks and its deadlines on the same clock. The field's no-suggestions
flag keeps the dictionary out of it. Saves and prints numbers only.
"""
import argparse
import json
from pathlib import Path
import runpy
import statistics
import subprocess
import time
import uuid

HERE = Path(__file__).resolve().parent
delete_timing = runpy.run_path(str(HERE / 'delete-timing.py'))
KEYS = {'keyboard__hinted_number_row_enabled': 'b', 'keyboard__hinted_symbols_enabled': 'b',
        'gestures__delete_key_long_press': 's', 'keyboard__long_press_delay': 'i',
        'correction__auto_capitalization': 'b'}
PINNED = {'keyboard__hinted_number_row_enabled': False, 'keyboard__hinted_symbols_enabled': False,
          'gestures__delete_key_long_press': 'NO_ACTION', 'keyboard__long_press_delay': 300,
          'correction__auto_capitalization': False}
RENDERER = 'keyboard__rust_renderer_prototype'
DELETE, LETTER = (1015, 2060), (110, 1900)
HOLD_MS, LONG = 2000, 1088


def spread(values):
    if not values:
        return {'n': 0}
    return {'n': len(values), 'min': min(values), 'median': statistics.median(values), 'max': max(values)}


def gaps(times):
    return [b - a for a, b in zip(times, times[1:])]


def delete_summary(hook, edits, before, after):
    """Delete's repeat start and interval as the field saw them, checked against the keyboard's hook.

    `hook` is delete-timing.py's verified result. Both processes read the same uptime clock, so an
    edit cannot reach the field before the tick that sent it.
    """
    assert all(len(row) == 3 and list(row[1:]) == [1, 0] for row in edits), 'A field edit other than one unit deleted'
    assert len(edits) == hook['expected_deletes'] == before - after, 'Field edits differ from the admitted repeats'
    times = [row[0] for row in edits]
    assert times == sorted(times), 'Field edits out of order'
    assert all(edit >= tick for edit, tick in zip(times, hook['ticks_ms'])), 'A field edit precedes its tick'
    down = hook['down_ms']
    # delete-timing.py has checked the hold's due is exactly 300 ms after the hold was scheduled; the
    # due measured from the key's down adds the hold coroutine's start lag.
    return {'field_edits': len(edits), 'skipped_attempts': len(hook['skipped_ms']),
            'held_ms': hook['up_ms'] - down, 'hold_due_after_down_ms': hook['deadlines_ms'][0] - down,
            'repeat_deadlines_ms': sorted({due - at for due, at in zip(hook['deadlines_ms'][1:], hook['waits_ms'])}),
            'repeat_start_ms': times[0] - down, 'interval_ms': spread(gaps(times)),
            'tick_interval_ms': spread(gaps(hook['ticks_ms'])),
            'tick_to_field_ms': spread([edit - tick for edit, tick in zip(times, hook['ticks_ms'])]),
            'last_edit_after_up_ms': times[-1] - hook['up_ms']}


def letter_summary(edits, units_after):
    """A letter's long-press in an empty field: how many edits reached it, and whether any repeated."""
    assert all(len(row) == 3 for row in edits), 'Malformed edit trace'
    assert sum(row[2] - row[1] for row in edits) == units_after, 'The edits do not account for the field'
    times = [row[0] for row in edits]
    assert times == sorted(times), 'Field edits out of order'
    return {'field_edits': len(edits), 'units_added': sum(row[2] for row in edits),
            'units_removed': sum(row[1] for row in edits), 'units_after': units_after,
            'repeated': units_after > 1, 'interval_ms': spread(gaps(times))}


class Check:
    def __init__(self, output):
        self.api = runpy.run_path(str(HERE / 'a11y_device.py'))
        self.chrome = runpy.run_path(str(HERE / 'chrome.py'))
        self.panels = runpy.run_path(str(HERE / 'panels.py'))
        self.editor = runpy.run_path(str(HERE / 'editor.py'))
        self.chrome['KEYS'].update(KEYS)
        self.d = self.api['Device'](output)

    def trace(self, operation):
        """Clears the probe's edit trace or publishes it; returns its [uptime_ms, removed, added] rows."""
        d, probe = self.d, self.api['PROBE']
        request = uuid.uuid4().hex
        d.shell('am', 'broadcast', '-a', probe + '.EDITS', '-p', probe, '--es', 'operation', operation,
                '--es', 'request', request)

        def published():
            try:
                data = json.loads(d.adb('exec-out', 'run-as', probe, 'cat', 'files/edits.json'))
            except (ValueError, subprocess.CalledProcessError):
                return None
            return data if data.get('request') == request else None
        return d.wait(published, 'The probe did not answer the edit trace request')['edits']

    def ready(self):
        d = self.d
        d.probe(no_suggestions=True)
        d.services(self.api['SERVICE'])
        tree = d.capture('ready', lambda ns: any(n.get('text') in ('e', 'E') for n in ns))
        if any(n.get('text') == 'E' for n in tree['nodes']):
            d.tap(70, 2060)
        self.panels['observer_off'](d)

    def delete_hold(self):
        d = self.d
        self.ready()
        d.shell('am', 'broadcast', '-a', self.api['PROBE'] + '.EDITOR', '-p', self.api['PROBE'],
                '--es', 'fixture', 'repeat-long')
        d.wait(lambda: d.digest()['utf16_units'] == LONG, 'The long fixture did not load')
        assert self.trace('clear') == [], 'The edit trace did not clear'
        d.adb('logcat', '-c')
        d.shell('setprop', 'log.tag.aw-delete', 'DEBUG')
        try:
            d.hold(*DELETE, HOLD_MS)
            after = self.editor['settled'](d)['utf16_units']
            hook = delete_timing['verify'](d.adb('logcat', '-d', '-s', 'aw-delete:D', '*:S'), LONG, after)
        finally:
            d.shell('setprop', 'log.tag.aw-delete', 'INFO')
        return delete_summary(hook, self.trace('publish'), LONG, after)

    def letter_hold(self):
        d = self.d
        self.ready()
        assert self.trace('clear') == [], 'The edit trace did not clear'
        d.hold(*LETTER, HOLD_MS)
        time.sleep(.6)
        after = self.editor['settled'](d)['utf16_units']
        return letter_summary(self.trace('publish'), after)

    def run(self):
        d = self.d
        access = d.original_accessibility()
        d.save('original-preferences.json', d.prefs())
        results = {}
        try:
            d.mute()
            self.chrome['set_preferences'](d, PINNED)
            for renderer in ('compose', 'rust'):
                d.renderer(renderer)
                results[renderer] = {'delete': self.delete_hold(), 'letter': self.letter_hold()}
                d.save('repeat-timing.json', results)
        finally:
            self.panels['restore_preferences'](d, d.output / 'original-preferences.json', [*KEYS, RENDERER])
            d.shell('ime', 'set', self.api['PKG'] + '/dev.patrickgold.florisboard.FlorisImeService')
            d.restore_accessibility(access)
        return results


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('output', type=Path)
    results = Check(parser.parse_args().output).run()
    for renderer, result in results.items():
        print(renderer + ' ' + json.dumps(result, sort_keys=True))


if __name__ == '__main__':
    main()
