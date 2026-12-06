"""A finger on the keyboard while the keyboard is replaced, on the device (E115).

    AGENT_DEVICE=... ANDROID_SERIAL=... python3 -I -B scripts/render-benchmark/replaced-touch.py OUTPUT

Needs the current probe (`build.sh`, then `scripts/install-dev.sh --probe`) and a debug build of
the keyboard. The probe's RETYPE broadcast turns its one-line field into a number field and keeps
the text, so input restarts and the keyboard's letters are replaced by its number pad under the
finger, as when an app changes a field's type. Nothing in the keyboard is hooked. On the Rust
renderer (docs/keyboard-replaced-touch.md):

* `space`: a slow space swipe moving the cursor left through the 1,088-unit fixture. The field
  changes type at the swipe's third cursor step. Space is on both keyboards, so the swipe goes on
  over the number pad: the cursor keeps moving, and the lift types nothing.
* `letter`: `e` held in an empty field, which changes type while it is held. `e` is not on the
  number pad, so the hold is cancelled and types nothing.
* `letter-control`: the same hold with no change of type types one unit, so the hold reaches `e`.

The keyboard's `aw-profile` trace stamps the replacement (view event 12) on the uptime clock that
the probe stamps selection changes and edits with, and the input dispatcher's recent events stamp
the hold's touches. Saves and prints counts, offsets, times and booleans only, never the text.
"""
import argparse
from contextlib import contextmanager
import json
from pathlib import Path
import re
import runpy
import subprocess
import sys
import time
import uuid

HERE = Path(__file__).resolve().parent
KEYS = {'gestures__space_bar_swipe_left': 's', 'gestures__space_bar_swipe_right': 's'}
PINNED = {'gestures__space_bar_swipe_left': 'MOVE_CURSOR_LEFT', 'gestures__space_bar_swipe_right': 'MOVE_CURSOR_RIGHT'}
RENDERER = 'keyboard__rust_renderer_prototype'
PROFILE = 'log.tag.aw-profile'
LONG = 1088
PAN_DX, PAN_MS, PAN_STEP = 450, 6000, 3
HOLD_MS, RETYPE_AFTER_MS = 8000, 4000
# A cursor step stamped this long after the replacement was sent by the keyboard after it, not in flight.
IN_FLIGHT_MS = 500
REPLACED = re.compile(r'^\s*(\d+)\.(\d{3})\s+\d+\s+\d+ D aw-profile: view event=12 ')
MOTION = re.compile(r'MotionEvent\(.*?\beventTime=(\d+)\b.*?\baction=([A-Z_]+)')


def replacements(log):
    """Uptime ms of each keyboard replacement (view event 12) in a `logcat -v monotonic` read."""
    return [int(m.group(1)) * 1000 + int(m.group(2)) for m in map(REPLACED.match, log.splitlines()) if m]


def touches(dump):
    """The input dispatcher's recent touch events in a `dumpsys input`, oldest first: (action, uptime ms)."""
    return [(m.group(2), int(m.group(1)) // 1_000_000) for m in map(MOTION.search, dump.splitlines()) if m]


def gesture(events):
    """The last gesture in the recent events: (its first recorded event's ms, its UP's ms, DOWN recorded).

    The dispatcher keeps ten events, so a long gesture's DOWN can have dropped out; its oldest kept
    MOVE still shows the finger down by then.
    """
    ups = [i for i, (action, _) in enumerate(events) if action == 'UP']
    if not ups:
        return None
    end = ups[-1]
    start = end
    while start > 0 and events[start - 1][0] != 'UP' and events[start][0] != 'DOWN':
        start -= 1
    return events[start][1], events[end][1], events[start][0] == 'DOWN'


def space_result(before, after, trace, replaced, number_pad):
    """The space swipe's verdict from the digests either side, the probe's traces and the replacements."""
    at = replaced[0] if replaced else None
    steps = [(t, start) for t, start, end in trace['selections'] if start == end]
    early = [step for step in steps if at is None or step[0] <= at + IN_FLIGHT_MS]
    late = [step for step in steps if at is not None and step[0] > at + IN_FLIGHT_MS]
    result = {
        'replacements': len(replaced),
        'retype_to_replacement_ms': at - trace['retyped'] if at is not None and trace['retyped'] >= 0 else None,
        'steps': len(steps), 'steps_after_replacement': len(late),
        'units_moved_after_replacement': early[-1][1] - late[-1][1] if early and late else 0,
        'last_step_after_replacement_ms': late[-1][0] - at if late else None,
        'ranges_selected': len(trace['selections']) - len(steps), 'edits': len(trace['edits']),
        'text_unchanged': (before['utf16_units'], before['sha256']) == (after['utf16_units'], after['sha256']),
        'cursor_at_last_step': bool(steps) and after['selection_start'] == after['selection_end'] == steps[-1][1],
        'number_pad': number_pad,
    }
    result['passed'] = (result['replacements'] >= 1 and (result['retype_to_replacement_ms'] or 0) >= 0
                        and result['steps_after_replacement'] >= 2 and result['units_moved_after_replacement'] >= 2
                        and result['ranges_selected'] == 0 and result['edits'] == 0 and result['text_unchanged']
                        and result['cursor_at_last_step'] and number_pad)
    return result


def letter_result(trace, replaced, events, units_after, retype):
    """A held letter's verdict: with `retype`, the field changed type while the finger was down."""
    held = gesture(events)
    at = replaced[0] if replaced else None
    result = {'retyped': trace['retyped'] >= 0, 'replacements': len(replaced), 'edits': len(trace['edits']),
              'units_after': units_after, 'down_recorded': bool(held and held[2])}
    if not retype:
        result['passed'] = (not result['retyped'] and not replaced and held is not None
                            and result['edits'] >= 1 and units_after == 1)
        return result
    if at is not None and held is not None:
        result.update({'retype_to_replacement_ms': at - trace['retyped'], 'down_before_replacement_ms': at - held[0],
                       'up_after_replacement_ms': held[1] - at})
    result['passed'] = (result['retyped'] and at is not None and held is not None and at >= trace['retyped']
                        and held[0] < at < held[1] and result['edits'] == 0 and units_after == 0)
    return result


def point(nodes, label):
    """The centre of the keyboard's key [label]: a key's text or its description."""
    for n in nodes:
        if label in (n.get('text'), n.get('description')) and n.get('visible'):
            x, y, right, bottom = n['bounds']
            return (x + right) // 2, (y + bottom) // 2
    raise RuntimeError('No keyboard node for a fixed label')


class Check:
    def __init__(self, output):
        self.api = runpy.run_path(str(HERE / 'a11y_device.py'))
        self.chrome = runpy.run_path(str(HERE / 'chrome.py'))
        self.panels = runpy.run_path(str(HERE / 'panels.py'))
        self.editor = runpy.run_path(str(HERE / 'editor.py'))
        self.chrome['KEYS'].update(KEYS)
        self.d = self.api['Device'](output)

    def broadcast(self, action, *extras):
        probe = self.api['PROBE']
        self.d.shell('am', 'broadcast', '-a', probe + '.' + action, '-p', probe, *extras)

    def trace(self, operation):
        """Clears the probe's traces or publishes them: edits, selection changes and the retype's time."""
        d, probe = self.d, self.api['PROBE']
        request = uuid.uuid4().hex
        self.broadcast('EDITS', '--es', 'operation', operation, '--es', 'request', request)

        def published():
            try:
                data = json.loads(d.adb('exec-out', 'run-as', probe, 'cat', 'files/edits.json'))
            except (ValueError, subprocess.CalledProcessError):
                return None
            return data if data.get('request') == request else None
        return d.wait(published, 'The probe did not answer the edit trace request')

    def ready(self):
        """An empty one-line field with the letters showing; the keys' visible nodes."""
        d = self.d
        d.probe(field='line')
        d.services(self.api['SERVICE'])
        nodes = d.capture('ready', lambda ns: any(n.get('text') == 'e' for n in ns))['nodes']
        self.panels['observer_off'](d)
        return nodes

    def number_pad(self, name):
        d = self.d
        d.services(self.api['SERVICE'])
        def pad(nodes):
            texts = {n.get('text') for n in nodes}
            return '5' in texts and 'e' not in texts
        try:
            d.capture(name, pad)
        except RuntimeError:
            return False
        return True

    @contextmanager
    def profiled(self):
        """The keyboard's view trace on, from a cleared log, for one gesture; the tag is put back after."""
        d = self.d
        original = d.shell('getprop', PROFILE).strip()
        d.adb('logcat', '-c')
        d.shell('setprop', PROFILE, 'DEBUG')
        try:
            yield lambda: replacements(d.adb('logcat', '-d', '-v', 'monotonic', '-s', 'aw-profile:D'))
        finally:
            d.shell('setprop', PROFILE, original)

    def space(self):
        d = self.d
        x, y = point(self.ready(), 'Space')
        self.broadcast('EDITOR', '--es', 'fixture', 'repeat-long')
        d.wait(lambda: d.digest()['utf16_units'] == LONG, 'The long fixture did not load')
        before = self.editor['settled'](d)
        cleared = self.trace('clear')
        assert (cleared['edits'], cleared['selections'], cleared['retyped']) == ([], [], -1), 'Traces not cleared'
        with self.profiled() as replaced:
            self.broadcast('RETYPE', '--es', 'field', 'number', '--ei', 'afterSelections', PAN_STEP)
            d.shell('input', 'swipe', x, y, x - PAN_DX, y, PAN_MS)
            time.sleep(.6)
            after = self.editor['settled'](d)
            stamps = replaced()
        trace = self.trace('publish')
        # The probe's tree has no nodes while its field holds text, so the pad is read once it is emptied.
        self.broadcast('EDITOR', '--es', 'fixture', 'clear')
        d.wait(lambda: d.digest()['utf16_units'] == 0, 'The field did not empty')
        return space_result(before, after, trace, stamps, self.number_pad('number-pad'))

    def letter(self, retype):
        d = self.d
        x, y = point(self.ready(), 'e')
        cleared = self.trace('clear')
        assert (cleared['edits'], cleared['selections'], cleared['retyped']) == ([], [], -1), 'Traces not cleared'
        with self.profiled() as replaced:
            if retype:
                self.broadcast('RETYPE', '--es', 'field', 'number', '--ei', 'afterMs', RETYPE_AFTER_MS)
            d.hold(x, y, HOLD_MS)
            time.sleep(.6)
            after = self.editor['settled'](d)
            stamps = replaced()
            events = touches(d.shell('dumpsys', 'input'))
        return letter_result(self.trace('publish'), stamps, events, after['utf16_units'], retype)

    def run(self):
        d = self.d
        access = d.original_accessibility()
        d.save('original-preferences.json', d.prefs())
        results = {}
        try:
            d.mute()
            self.chrome['set_preferences'](d, PINNED)
            d.renderer('rust')
            for name, case in (('space', self.space), ('letter', lambda: self.letter(True)),
                               ('letter-control', lambda: self.letter(False))):
                results[name] = case()
                d.save('replaced-touch.json', results)
                print(name + ' ' + json.dumps(results[name], sort_keys=True), flush=True)
        finally:
            self.panels['restore_preferences'](d, d.output / 'original-preferences.json', [*KEYS, RENDERER])
            d.shell('ime', 'set', self.api['PKG'] + '/dev.patrickgold.florisboard.FlorisImeService')
            d.restore_accessibility(access)
        return results


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('output', type=Path)
    results = Check(parser.parse_args().output).run()
    passed = all(result['passed'] for result in results.values())
    print('replaced-touch ' + ('passed' if passed else 'FAILED'))
    sys.exit(0 if passed else 1)


if __name__ == '__main__':
    main()
