#!/usr/bin/env -S python3 -I -B
"""agent-device and adb calls that ride out failures of the host and of agent-device itself, so a
device check fails only on the keyboard's own faults (E30, E35, E40; docs/device-steady.md).

Run this file as the agent-device command, with the device_open command in AGENT_DEVICE: it passes
its arguments, output and exit code through. Or load it with runpy and call agent() and adb().

* agent-device's "helper output could not be parsed" is retried once, and so is a command that
  System UI's "isn't responding" dialog blocked, once the dialog has gone. Nothing else is retried.
  A command that changes the screen is retried only when agent-device says it was not dispatched:
  one that may have reached the device could type a key twice.
* System UI's dialog is waited out, as its Wait button would: nothing is pressed (E35).
* A force-stop that times out is retried once, since a second stop is the same stop.
* Every timeout is stretched by the host's load average per core, from 1 to 8 times.
* Each retry, and each of those failures not retried, is added to AW_DEVICE_EVENTS, the run's
  report, as an event name: never a command's arguments or output. A parse error's event also
  holds the helper's output in counts and names (helper_shape): its lines, its length and its
  INSTRUMENTATION_* keys, never their values, so the next one tells a crash from a kill (E30).
* agent-device prints a failure's details, the helper's output among them, only with --debug or
  --json. So --debug is added to every call that has neither, and what it adds to standard error
  is taken off again: callers see what agent-device prints without it. With the device_open
  command, whose daemon is remote, --debug adds to standard error alone; an agent-device with a
  local daemon would copy its daemon's log into standard output too.
"""
import json
import math
import os
from pathlib import Path
import re
import subprocess
import sys
import time

SELF = Path(__file__).resolve()
UNPARSED = re.compile(r'Android (?:automation|snapshot) helper output could not be parsed')
# System UI's ANR dialog's window, as agent-device and dumpsys window name it.
SYSTEM_UI_DIALOG = 'Application Not Responding: com.android.systemui'
SYSTEM_UI_ANR = re.compile(r'Android system dialog is blocking [\w-]+: ' + re.escape(SYSTEM_UI_DIALOG) + r'\b')
NOT_DISPATCHED = 'Not dispatched.'
# Commands that only read, or end the session: a second run changes nothing on the screen.
READS = frozenset({'snapshot', 'screenshot', 'get', 'is', 'appstate', 'close'})
# How long System UI's dialog is waited out when the command gave no timeout, in seconds.
DIALOG_WAIT = 60
MAX_STRETCH = 8.0
# What dumpsys accessibility lists while a UiAutomation connection is held, keeping every
# accessibility service unbound (E30).
UI_AUTOMATION = 'Ui Automation'
DEBUG = '--debug'
JSON = '--json'
# What --debug adds to standard error: a diagnostics line for each step, and after a failure's body
# its details, as indented JSON, and a log tail, before the summary closes the failure.
DIAG = '[agent-device][diag]'
LOG_TAILS = ('[daemon log]\n', '[remote diagnostics]\n')
# An instrumentation line's name, and the key of a key=value line, never the value: shortMsg in
# INSTRUMENTATION_RESULT: shortMsg=Process crashed.
INSTRUMENTATION = re.compile(r'(INSTRUMENTATION_[A-Z_]+):(?: ([A-Za-z][A-Za-z0-9_]{0,63})=)?')
NAME = re.compile(r'[A-Za-z][A-Za-z0-9_]{0,63}')


def stretch(seconds):
    """seconds times the 1-minute load average per core, at least once and at most MAX_STRETCH."""
    if seconds is None:
        return None
    load = os.getloadavg()[0] / (os.cpu_count() or 1)
    return seconds * min(MAX_STRETCH, max(1.0, load))


def record(event, **fields):
    """The event's name to standard error, and with its fields to the run's report."""
    print('device event: ' + event, file=sys.stderr, flush=True)
    path = os.environ.get('AW_DEVICE_EVENTS')
    if path:
        with open(path, 'a') as report:
            report.write(json.dumps({'event': event, **fields}) + '\n')


def report(output):
    """Make output/device-events.jsonl this run's report, for this process and the ones it starts."""
    os.environ['AW_DEVICE_EVENTS'] = str(Path(output).resolve() / 'device-events.jsonl')


def events():
    path = os.environ.get('AW_DEVICE_EVENTS')
    if not path or not Path(path).exists():
        return []
    return [json.loads(line)['event'] for line in Path(path).read_text().splitlines()]


def cause(text):
    if UNPARSED.search(text):
        return 'helper_output_unparsed'
    if SYSTEM_UI_ANR.search(text):
        return 'system_ui_anr'
    return None


def command():
    """The device_open command. AGENT_DEVICE must not name this file, which would call itself."""
    real = os.environ['AGENT_DEVICE']
    if Path(real).resolve() == SELF:
        raise RuntimeError('AGENT_DEVICE must be the device_open command, not ' + SELF.name)
    return real


def path():
    """This file, to run in place of agent-device; fails at once when AGENT_DEVICE is unset."""
    command()
    return str(SELF)


def run(argv, timeout):
    return subprocess.run(argv, capture_output=True, text=True, timeout=stretch(timeout))


def agent(args, timeout=None):
    """Run agent-device, and once more when it fails in one of the ways above."""
    args = list(map(str, args))
    result, details = attempt(args, timeout)
    text = result.stdout + result.stderr
    found = cause(text) if result.returncode else None
    if not found:
        return result
    shape = {'helper_shape': helper_shape(details)} if found == 'helper_output_unparsed' else {}
    if found == 'system_ui_anr' and not outlast(timeout):
        record('no-retry:' + found)
        return result
    if args[0] not in READS and NOT_DISPATCHED not in text:
        record('no-retry:' + found, **shape)
        return result
    record('retry:' + found, **shape)
    return attempt(args, timeout)[0]


def attempt(args, timeout):
    """agent-device run once, with --debug added, and the failure's details. Standard error is
    as agent-device prints it without --debug; a caller's own --debug or --json is left as it is,
    and --json's error carries the details."""
    options = args[:args.index('--')] if '--' in args else args
    if JSON in options:
        result = run([command(), *args], timeout)
        return result, json_details(result.stdout)
    if DEBUG in options:
        result = run([command(), *args], timeout)
        return result, undebugged(result.stderr)[1]
    result = run([command(), *options, DEBUG, *args[len(options):]], timeout)
    result.stderr, details = undebugged(result.stderr)
    return result, details


def json_details(stdout):
    try:
        error = json.loads(stdout).get('error')
    except (ValueError, AttributeError):
        return None
    return error.get('details') if isinstance(error, dict) else None


def undebugged(stderr):
    """--debug's standard error as agent-device prints it without --debug, and the failure's
    details, or None. A failure's summary opens and, when a body follows it, closes it; --debug
    puts the details, then the log tail, between the body and the closing summary."""
    lines = [line for line in stderr.splitlines(keepends=True) if not line.startswith(DIAG)]
    if len(lines) < 2 or lines.count(lines[-1]) < 2:
        return ''.join(lines), None
    end = len(lines) - 1
    start, details = debug_block(lines, end)
    if start is None:
        return ''.join(lines), None
    opened = lines.index(lines[-1])
    return ''.join(lines[:start] + (lines[end:] if start > opened + 1 else [])), details


def debug_block(lines, end):
    """Where --debug's lines begin before the closing summary at lines[end], and the details. The
    log tail begins at a blank line and its header; the details, a line "{" to a line "}", or "{}"
    when empty, end where it begins. (None, None) when --debug added neither."""
    tail = next((i for i in range(end) if log_tail(lines, i)), end)
    if tail and lines[tail - 1] == '{}\n':
        return tail - 1, {}
    for start in range(tail):
        if lines[start] != '{\n' or lines[tail - 1] != '}\n':
            continue
        try:
            details = json.loads(''.join(lines[start:tail]))
        except ValueError:
            continue
        if isinstance(details, dict):
            return start, details
    return (tail, None) if tail < end else (None, None)


def log_tail(lines, start):
    return lines[start] == '\n' and start + 1 < len(lines) and lines[start + 1] in LOG_TAILS


def helper_shape(details):
    """The helper's output in counts and names, never a value: each stream's lines, length and
    INSTRUMENTATION_* keys, and the names in the snapshot helper's parsed instrumentation. None
    when agent-device gave no details."""
    if not isinstance(details, dict):
        return None
    shape = {}
    for stream in ('stdout', 'stderr'):
        text = details.get(stream)
        if isinstance(text, str):
            keys = {':'.join(filter(None, m.groups())) for m in map(INSTRUMENTATION.match, text.splitlines()) if m}
            shape[stream] = {'lines': len(text.splitlines()), 'length': len(text), 'keys': sorted(keys)}
    parsed = details.get('instrumentation')
    if isinstance(parsed, dict):
        shape['instrumentation'] = sorted(str(key) for key in parsed if NAME.fullmatch(str(key)))
    return shape


def outlast(timeout):
    """Wait as the dialog's Wait button would, for System UI to answer again. Android takes an ANR
    dialog down by itself once its app responds: on emulator-5556 a frozen probe's went 1.2 s after
    the probe resumed (docs/device-steady.md). Nothing is pressed: agent-device refuses every touch
    while a system dialog shows, its alert dismiss chooses Close app, and none of its commands
    chooses Wait. Polls dumpsys window about once a second; False when ANDROID_SERIAL is unset or
    the dialog outlasts the stretched timeout."""
    serial = os.environ.get('ANDROID_SERIAL')
    if not serial:
        return False
    for _ in range(math.ceil(stretch(timeout or DIALOG_WAIT))):
        if SYSTEM_UI_DIALOG not in adb(serial, 'shell', 'dumpsys', 'window', 'windows', text=True):
            record('wait:system_ui_anr')
            return True
        time.sleep(1)
    return False


def adb(serial, *args, timeout=30, **kwargs):
    """adb's stdout. A force-stop that times out is run once more; any other timeout is raised."""
    argv = ['adb', '-s', serial, *map(str, args)]
    try:
        return subprocess.run(argv, capture_output=True, check=True, timeout=stretch(timeout), **kwargs).stdout
    except subprocess.TimeoutExpired:
        if ' '.join(map(str, args)).split()[:3] != ['shell', 'am', 'force-stop']:
            raise
    record('retry:force_stop_timeout')
    return subprocess.run(argv, capture_output=True, check=True, timeout=stretch(timeout), **kwargs).stdout


def main(args):
    result = agent(args)
    sys.stdout.write(result.stdout)
    sys.stderr.write(result.stderr)
    return result.returncode


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
