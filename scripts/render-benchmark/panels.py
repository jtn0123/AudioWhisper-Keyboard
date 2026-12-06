"""Panel fixtures over the serial-scoped adb harness; screenshots use agent-device only.

Only public, fixed fixture text enters the disposable probe. Results contain digests and
semantic panel trees, never editor contents. Pass the original preference snapshot for cleanup.
"""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import runpy
import shlex
import subprocess
import time
import uuid

api = runpy.run_path(str(Path(__file__).with_name('a11y_device.py')))
SERVICE, PKG, PROBE = (api[k] for k in ('SERVICE', 'PKG', 'PROBE'))

# Rust's description of the emoji key. 985137ca4 (2026-11-16) moved emoji from a Smartbar button,
# which had the same description, to the key just before the space bar.
EMOJI = 'Emoji'


class Device(api['Device']):
    def tap(self, x, y):
        super().tap(x, y)
        # Let a panel's disposal/recreation finish before the next action. Otherwise a
        # close+open within one Compose frame retains the old lazy-grid scroll position.
        time.sleep(.25)

    def reset(self, no_suggestions=False, field='text'):
        super().reset(no_suggestions, field)
        time.sleep(.3)


def named(nodes, label):
    for index, node in enumerate(nodes):
        hashed = label.startswith('aw-test-') and hashlib.sha256(label.encode()).hexdigest() in (
            node.get('textSha256'), node.get('descriptionSha256'))
        if node['visible'] and (label in (node.get('text'), node.get('description')) or hashed):
            target = node
            if node.get('clickable') or node.get('class') in ('android.widget.Button', 'android.widget.Switch', 'android.widget.TextView'):
                return target
            parent = node['parent']
            while parent >= 0:
                ancestor = nodes[parent]
                bounds = ancestor['bounds']
                width, height = bounds[2] - bounds[0], bounds[3] - bounds[1]
                if (ancestor.get('clickable') and width <= 400) or (150 <= width <= 300 and 0 < height <= 300):
                    target = ancestor
                    break
                parent = ancestor['parent']
            return target
    raise RuntimeError('Expected fixed panel target missing')


def center(node):
    x, y, right, bottom = node['bounds']
    return ((x + right) // 2, (y + bottom) // 2)


def tap_name(device, label, nodes=None):
    device.tap(*center(named(nodes or device.tree()['nodes'], label)))


def shown(captures, label):
    """The label's target in the first of the captures that shows it."""
    for data in captures:
        try:
            return named(data['nodes'], label)
        except RuntimeError:
            continue
    raise RuntimeError('Expected fixed panel target missing')


def observer_off(device):
    device.shell('settings', 'put', 'secure', 'enabled_accessibility_services', '')
    device.shell('settings', 'put', 'secure', 'accessibility_enabled', 0)
    device.wait(lambda: not any('label=Renderer probe' in line and 'Bound services:' in line
                               for line in device.shell('dumpsys', 'accessibility').splitlines()),
                'Observer did not unbind')
    time.sleep(.5)


def scroll(device, down=True):
    # The content gutter avoids arming an editing key before the scroll gesture wins.
    # The documented fixed gutter swipe must not attach UiAutomation: that suppresses
    # the observer needed for the following fresh geometry. Other UI uses AGENT_DEVICE.
    device.adb('shell', 'input', 'swipe', 15, 2140 if down else 1760, 15, 1760 if down else 2140, 500)
    time.sleep(.3)


def panel_bounds(reply):
    bounds = reply.get('buttonBounds')
    if bounds is None:
        return None
    if (len(bounds) != 4 or any(type(n) is not int for n in bounds)
        or not (0 <= bounds[0] < bounds[2] <= 1080 and 1675 <= bounds[1] < bounds[3] <= 2274)
        or bounds[2] - bounds[0] > 400 or bounds[3] - bounds[1] > 400):
        raise RuntimeError('Panel target must be inside the visible action viewport, not a root/editor')
    return bounds


def panel_point(device, label):
    # Scrolling a LazyGrid can settle at a different offset after editing. Query only the
    # allowlisted button's current bounds; full tree capture still requires an empty editor.
    if label not in ('Arrow left', 'Arrow right', 'Select all', 'Copy', 'Paste'):
        raise ValueError('Unknown panel action')
    device.services(SERVICE)
    previous = None
    since = time.monotonic()
    def stable():
        nonlocal previous, since
        request = uuid.uuid4().hex
        device.shell('am', 'broadcast', '-a', PROBE + '.IME', '-p', PROBE,
                     '--es', 'request', request, '--es', 'panelTarget', label)
        reply = device.wait(lambda: device.response(request), 'Panel geometry reply absent')
        bounds = panel_bounds(reply)
        if bounds != previous or bounds is None:
            previous = bounds; since = time.monotonic()
        return bounds if bounds and time.monotonic() - since >= .4 else None
    bounds = device.wait(stable, 'Visible panel action absent: ' + label)
    device.save('target-' + label.lower().replace(' ', '-') + '.json', {'bounds': bounds})
    observer_off(device)
    return center({'bounds': bounds})


def overflow(device):
    data = device.tree()
    if not any('More actions' in (n.get('text'), n.get('description')) for n in data.get('nodes', [])):
        device.tap(1018, 1618)
        device.capture('expanded-actions', lambda ns: any('More actions' in (n.get('text'), n.get('description')) for n in ns))
    tap_name(device, 'More actions')
    return device.capture('overflow')


def edit(device):
    for _ in range(5):
        data = device.tree()
        try:
            tap_name(device, 'Reorder actions', data['nodes'])
            return device.capture('edit')
        except RuntimeError:
            scroll(device)
    raise RuntimeError('Customize action not reachable')


def bottom_row(nodes):
    """The keyboard's bottom row, left to right: the lowest of the visible nodes that share the
    parent with the most visible children, which is the key container on both renderers."""
    visible = [n for n in nodes if n['visible']]
    if not visible:
        return []
    parent = Counter(n['parent'] for n in visible).most_common(1)[0][0]
    keys = [n for n in visible if n['parent'] == parent]
    top = max(n['bounds'][1] for n in keys)
    return sorted((n for n in keys if n['bounds'][1] == top), key=lambda n: n['bounds'][0])


def beside_space(nodes):
    """The bottom row's nearest key left of its widest key, the space bar, or None."""
    row = bottom_row(nodes)
    if len(row) < 4:
        return None
    space = max(row, key=lambda n: n['bounds'][2] - n['bounds'][0])
    left = [n for n in row if n['bounds'][0] < space['bounds'][0]]
    return max(left, key=lambda n: n['bounds'][0]) if left else None


def emoji_key(nodes, renderer):
    """The keyboard's emoji key, or None while no keyboard shows it. Every charactersMod layout
    puts it just before the space bar (MicAndEmojiPlacementTest). Rust describes its keys, so
    there it is the key with the emoji description. Compose's keys have no description or view
    id, so there it is the key beside the space bar."""
    if renderer == 'rust':
        return next((n for n in nodes if n['visible'] and n.get('description') == EMOJI), None)
    return beside_space(nodes)


def emoji(device, category, renderer):
    key = device.wait(lambda: emoji_key(device.tree()['nodes'], renderer), 'Emoji key missing')
    device.tap(*center(key))
    device.wait(lambda: any(n.get('text') == 'ABC' or n.get('description') == 'ABC' for n in device.tree().get('nodes', [])), 'Emoji palette absent')
    # Tab cells are equal-weight across the panel, as in Compose PrimaryTabRow.
    device.tap(int((category + .5) * 108), 1610)
    return device.capture('emoji-category-' + str(category))


def screenshot(device, agent, name):
    path = device.output.resolve() / (name + '.png')
    result = subprocess.check_output([agent, 'screenshot', str(path)], text=True)
    path.with_suffix('.capture.json').write_text(result)


def digest(device, expected, name):
    expected_units = len(expected.encode('utf-16-le')) // 2
    result = device.digest()
    device.save(name + '-actual.json', result)
    result = device.wait(lambda: (r if (r := device.digest())['utf16_units'] == expected_units else None), 'Fixture commit did not settle')
    wanted = hashlib.sha256(expected.encode()).hexdigest()
    assert result['sha256'] == wanted and result['utf16_units'] == len(expected.encode('utf-16-le')) // 2, name
    device.save(name + '-digest.json', result)
    return result


def checkpoint(device, name, units, start, end):
    actual = device.digest()
    device.save(name + '-checkpoint.json', actual)
    device.wait(lambda: (d if (d := device.digest())['utf16_units'] == units and d['selection_start'] == start and d['selection_end'] == end else None), 'Editor action checkpoint failed: ' + name)
    # The probe publishes its cursor before the IME receives onUpdateSelection.
    time.sleep(.5)


def restore_preferences(device, original, keys):
    """Restore exact serialized values and absence after stopping the datastore owner."""
    raw = device.adb('exec-out', 'run-as', PKG, 'cat', api['PREFS'])
    rows = raw.splitlines()
    originals = {k: v for k, v in json.loads(Path(original).read_text()).items() if k in keys}
    types = {parts[1]: parts[0] for row in rows if len(parts := row.split(';', 2)) == 3}
    result = [row for row in rows if len(parts := row.split(';', 2)) != 3 or parts[1] not in keys]
    for key, value in originals.items():
        result.append(types.get(key, 'str') + ';' + key + ';' + value)
    device.shell('am', 'force-stop', PKG)
    # stdin is data, not shell code. Preserve the existing preference file's permissions.
    subprocess.run(['adb', '-s', device.serial, 'shell', 'run-as ' + PKG + ' sh -c ' + shlex.quote('cat > ' + api['PREFS'])], input=('\n'.join(result) + '\n').encode(), check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('renderer', choices=('compose', 'rust'))
    parser.add_argument('output')
    parser.add_argument('--agent')
    parser.add_argument('--visuals', action='store_true')
    args = parser.parse_args()
    device = Device(args.output)
    original = device.original_accessibility()
    original_panel_prefs = device.output / 'original-panel-preferences.json'
    device.save(original_panel_prefs.name, device.prefs())
    capture_preferences = device.capture_preferences()
    try:
        device.renderer(args.renderer)
        device.probe(True)
        device.services(SERVICE)
        keyboard = device.capture("preflight", lambda ns: emoji_key(ns, args.renderer) is not None,
                                  lambda ns: {'bottomRow': len(bottom_row(ns))})
        key = emoji_key(keyboard['nodes'], args.renderer)
        device.save('emoji-key.json', {'class': key.get('class'), 'described': bool(key.get('description')),
                                       'besideSpace': key == beside_space(keyboard['nodes'])})
        # Empty-editor captures are taken before any fixture input.
        data = emoji(device, 1, args.renderer)
        if args.visuals:
            screenshot(device, args.agent, 'smileys')
        positions = [center(named(data['nodes'], value)) for value in ('😀', '😃', '😄', '😁')]
        for position in positions:
            device.tap(*position)
        device.tap(270, 1610)
        time.sleep(.6)
        device.hold(60, 1735, 700)
        device.tap(55, 1618)
        digest(device, '😀😃😄😁👋🏻', 'five-emoji')
        device.reset(True)
        device.capture('keyboard-before-recents')
        data = emoji(device, 0, args.renderer)
        if args.visuals:
            screenshot(device, args.agent, 'recents')
        order = [n.get('text') or n.get('description') for n in data['nodes'] if n['visible']]
        seen = [value for value in order if value in ('😀', '😃', '😄', '😁', '👋🏻')]
        assert seen == ['👋🏻', '😁', '😄', '😃', '😀'], 'Recent history order differs'
        device.save('recents-verdict.json', {'matches': True, 'items': len(seen)})
        tap_name(device, 'ABC')
        top = overflow(device)
        for _ in range(3):
            scroll(device)
        bottom = device.capture('editing-buttons')
        if args.visuals:
            screenshot(device, args.agent, 'editing-buttons')
        # Record public geometry while empty, and stop the observer for typed input.
        # A fresh probe and gutter scrolling keep old requests and editing-key holds
        # out of navigation. No tree or geometry query runs while text is selected.
        # The overflow lost its emoji action after 2026-11-14 (985137ca4), moving each later action
        # back one place, so each target is taken from whichever capture shows it.
        points = {label: center(shown((top, bottom), label)) for label in
                  ('More actions', 'Arrow left', 'Arrow right', 'Select all', 'Copy', 'Paste')}
        observer_off(device)
        device.tap(*points['More actions'])
        device.shell('input', 'text', 'abcd')
        device.tap(*points['More actions'])
        device.tap(*panel_point(device, 'Arrow left'))
        checkpoint(device, 'arrow-left', 4, 3, 3)
        for _ in range(3):
            scroll(device)
        device.tap(*panel_point(device, 'Select all'))
        checkpoint(device, 'select-all', 4, 0, 4)
        # Copy now shares the overflow's top row with the arrows, above select all, so go
        # back up for it, as far as the three scrolls down went.
        for _ in range(3):
            scroll(device, down=False)
        device.tap(*panel_point(device, 'Copy'))
        checkpoint(device, 'copy', 4, 4, 4)
        device.tap(*points['More actions'])
        device.tap(*panel_point(device, 'Arrow right'))
        checkpoint(device, 'arrow-right', 4, 4, 4)
        for _ in range(3):
            scroll(device)
        device.tap(*panel_point(device, 'Paste'))
        digest(device, 'abcdabcd', 'editing')
        device.reset(True)
        device.services(SERVICE)
        device.capture('after-editing-reset')
        overflow(device)
        editor = edit(device)
        if args.visuals:
            screenshot(device, args.agent, 'edit')
        source = center(named(editor['nodes'], 'Undo'))
        destination = center(named(editor['nodes'], 'Redo'))
        # A stationary long press followed by moves is required; a plain swipe scrolls.
        device.shell('input', 'motionevent', 'DOWN', *source)
        time.sleep(.7)
        for step in range(1, 9):
            x = round(source[0] + (destination[0] - source[0]) * step / 8)
            y = round(source[1] + (destination[1] - source[1]) * step / 8)
            device.shell('input', 'motionevent', 'MOVE', x, y)
        device.shell('input', 'motionevent', 'UP', *destination)
        # Back is the editor header's leading 48dp target in both implementations.
        header = named(editor['nodes'], 'Customize action order')['bounds']
        device.tap(63, (header[1] + header[3]) // 2)
        device.wait(lambda: 'smartbar__action_arrangement' in device.prefs(), 'Arrangement did not persist')
        stored = device.prefs()['smartbar__action_arrangement']
        device.save('arrangement.json', {'serialized': stored, 'sha256': hashlib.sha256(stored.encode()).hexdigest()})

    finally:
        device.restore_capture_preferences(capture_preferences)
        restore_preferences(device, original_panel_prefs, {'emoji__history_data', 'smartbar__action_arrangement'})
        device.restore_accessibility(original)


if __name__ == '__main__':
    main()
