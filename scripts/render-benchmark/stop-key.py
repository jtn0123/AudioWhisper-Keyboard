"""The keyboard's stop key against a muted reading, on whichever build is installed (E15).

A muted reading is started from the keyboard's Read aloud key, as reader-ui.py starts one, then:
  key      the same key is pressed again while it reads: the keyboard's stop key;
  neutral  the reader field is tapped while it reads, to show that a tap alone does not stop it,
           then the floating Stop reading pill is pressed: reader-ui.py's accepted stop.
The state is read from the system alone, so a build without the renderer fixture is measured the
same way: the pill's window in dumpsys window, the app's started AudioTrack players in dumpsys
audio, and whether the reader service is bound in dumpsys accessibility. Nothing else is read: no
screen text, no snapshot, no setting's value. Every tap goes through the device_open command
(AGENT_DEVICE), via Device.hold. Pill and field are Pixel 8 points, as in reader-ui.py.

ANDROID_SERIAL=<owned emulator> AGENT_DEVICE=<device_open command> \\
  python3 -I -B scripts/render-benchmark/stop-key.py OUTPUT LABEL [--renderers compose,rust]

Install the build first with scripts/install-dev.sh; the render probe's reader field is needed.
The preferences it sets, the accessibility settings and the dictionary are put back afterwards.
Prints one JSON line per case, of counts, booleans and seconds. docs/stage2-tts.md, "Core package
12 again", has the E15 runs and what an old build leaves behind.
"""
import argparse
import json
from pathlib import Path
import re
import runpy
import time

HERE = Path(__file__).resolve().parent
api = runpy.run_path(str(HERE / 'a11y_device.py'))
panels = runpy.run_path(str(HERE / 'panels.py'))
chrome = runpy.run_path(str(HERE / 'chrome.py'))
stores = runpy.run_path(str(HERE / 'store-session.py'))
PKG = api['PKG']
READER = PKG + '/com.jtn0123.audiowhisper.reader.ReadAloudService'
PILL = (540, 135)
FIELD = (540, 480)
# The pill's window as dumpsys window names it: its title, for user 0.
PILL_WINDOW = re.compile(r'Window\{[0-9a-f]+ u0 Stop reading\}')
# The reader service's label in dumpsys accessibility's list of bound services.
BOUND_LABEL = 'label=AudioWhisper Read aloud'
# A player in dumpsys audio's list of current players; its history's lines are indented further.
PLAYER = '  AudioPlaybackConfiguration'


def say(**fields):
    print(json.dumps(fields, sort_keys=True), flush=True)


def app_uid(listing):
    """The keyboard's uid in pm list packages -U, user 0's when it lists one for each user."""
    found = re.search(r'^package:' + re.escape(PKG) + r' uid:(\d+)(?:,\d+)*\s*$', listing, re.M)
    if not found:
        raise RuntimeError(PKG + ' is not installed')
    return found[1]


def pill_shown(windows):
    return bool(PILL_WINDOW.search(windows))


def started_players(audio, uid):
    """How many of the app's AudioTrack players dumpsys audio lists as started."""
    return sum(line.startswith(PLAYER) and f'u/pid:{uid}/' in line and 'type:android.media.AudioTrack' in line
               and 'state:started' in line for line in audio.splitlines())


def reader_bound(accessibility):
    return any('Bound services:' in line and BOUND_LABEL in line for line in accessibility.splitlines())


def state(d, uid):
    return {'pill': pill_shown(d.adb('shell', 'dumpsys', 'window', 'windows')),
            'started': started_players(d.adb('shell', 'dumpsys', 'audio'), uid),
            'bound': reader_bound(d.adb('shell', 'dumpsys', 'accessibility'))}


def reading(now):
    return now['pill'] and now['started'] > 0


def stopped(now):
    return not now['pill'] and now['started'] == 0


def until(d, uid, check, seconds):
    """Poll the state until check holds: the seconds it took, or None, and the states seen."""
    start = time.monotonic()
    seen = []
    while time.monotonic() - start < seconds:
        now = state(d, uid)
        seen.append(now)
        if check(now):
            return round(time.monotonic() - start, 2), seen
        time.sleep(.2)
    return None, seen


def start(d, uid, point, label, renderer):
    """Press Read aloud until a reading starts: a 35 ms press, the same again, then 150 ms. Each
    press that starts nothing is reported with what the polls saw."""
    assert stopped(state(d, uid)), 'a reading was already on'
    for attempt, hold in enumerate((35, 35, 150), 1):
        d.hold(*point, hold)
        took, seen = until(d, uid, reading, 45 if attempt == 1 else 20)
        if took is not None:
            break
        say(build=label, renderer=renderer, case='start-missed', attempt=attempt, hold_ms=hold, polls=len(seen),
            pill_seen=sum(s['pill'] for s in seen), started_seen=sum(s['started'] > 0 for s in seen),
            unbound_seen=sum(not s['bound'] for s in seen))
        time.sleep(1)
    assert took is not None, 'muted reading did not start'
    if attempt > 1:
        say(build=label, renderer=renderer, case='start-took', attempt=attempt, hold_ms=hold)
    time.sleep(1.5)
    now = state(d, uid)
    assert reading(now), 'reading ended before the stop'
    return took, now


def press(d, uid, point, name, wait):
    began = time.monotonic()
    d.hold(*point, 35)
    pressed = round(time.monotonic() - began, 2)
    took, seen = until(d, uid, stopped, wait)
    return {'press': name, 'press_s': pressed, 'stopped_after_s': took,
            'unbound_seen': sum(not s['bound'] for s in seen), 'polls': len(seen), 'last': seen[-1]}


def replay(out, label, renderer):
    d = api['Device'](out / renderer)
    uid = app_uid(d.adb('shell', 'pm', 'list', 'packages', '-U'))
    chrome['set_preferences'](d, {'keyboard__rust_renderer_prototype': renderer == 'rust',
        'theme__mode': 'ALWAYS_DAY', 'theme__day_theme_id': 'org.florisboard.themes:floris_day',
        'suggestion__enabled': False, 'emoji__suggestion_enabled': False})
    d.mute()
    d.probe(True, field='reader')
    d.services(api['SERVICE'])
    tree = d.capture('ready', lambda ns: any(n.get('text') in ('e', 'E') for n in ns))
    point = panels['center'](panels['named'](tree['nodes'], 'Read aloud'))
    panels['observer_off'](d)
    d.shell('settings', 'put', 'secure', 'enabled_accessibility_services', READER)
    d.shell('settings', 'put', 'secure', 'accessibility_enabled', 1)
    d.wait(lambda: state(d, uid)['bound'], 'Reader service not bound', timeout=20)
    # 1. The keyboard's stop key: the same key, pressed while it reads.
    took, before = start(d, uid, point, label, renderer)
    result = press(d, uid, point, 'key', 10)
    say(build=label, renderer=renderer, case='key', started_after_s=took, before=before, **result)
    if result['stopped_after_s'] is None:
        say(build=label, renderer=renderer, case='key-cleanup', **press(d, uid, PILL, 'pill', 15))
    time.sleep(1)
    # 2. A neutral tap on the field, then the pill.
    took, before = start(d, uid, point, label, renderer)
    result = press(d, uid, FIELD, 'neutral', 3)
    say(build=label, renderer=renderer, case='neutral', started_after_s=took, before=before, **result)
    if result['stopped_after_s'] is None:
        say(build=label, renderer=renderer, case='pill', **press(d, uid, PILL, 'pill', 10))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('output', type=Path)
    parser.add_argument('label', help='the build, as the report names it')
    parser.add_argument('--renderers', default='compose,rust')
    args = parser.parse_args()
    d = api['Device'](args.output / 'device')
    original = d.original_accessibility()
    d.save('original-preferences.json', d.prefs())  # kept in the output, never printed
    try:
        for renderer in args.renderers.split(','):
            with stores['fixture_session'](args.output / (renderer + '-stores')):
                replay(args.output, args.label, renderer)
    finally:
        panels['restore_preferences'](d, d.output / 'original-preferences.json', list(chrome['KEYS']))
        d.restore_accessibility(original)
        d.shell('ime', 'set', PKG + '/dev.patrickgold.florisboard.FlorisImeService')


if __name__ == '__main__':
    main()
