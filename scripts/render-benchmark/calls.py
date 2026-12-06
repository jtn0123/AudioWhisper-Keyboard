#!/usr/bin/env python3
"""Reads the probe's InputConnection call trace (E123), files/calls.json, as names and times only.

The probe records it only when started with `--ez recordCalls true`, and publishes it with
edits.json on the same EDITS broadcast. Each call is [uptime ms, name, composing after it]. A
name is a method's name with fixed suffixes (`:false`, `:null`, `:down:delete`, ...), so this
refuses any other string rather than print it.

    calls.py FILE [--writes]

prints each call's ms since the first, its name, a repeat count, and `+c`/`-c` where the field
starts or stops composing; --writes leaves out the reads. The last line is the largest gap
between a commitText and the setComposingRegion after it, which is what E123's composing stops
turned on.
"""
import json
import re
import sys

NAME = re.compile(r'[A-Za-z]+\+?(:[a-z]+)*')
READS = ('get', 'requestCursorUpdates')


def load(path):
    """The trace, checked so that each name is a method's name and nothing else."""
    with open(path, encoding='utf-8') as source:
        trace = json.load(source)
    calls = trace.get('calls')
    if not isinstance(calls, list) or not isinstance(trace.get('dropped'), int):
        raise ValueError('not a call trace')
    for call in calls:
        valid = (isinstance(call, list) and len(call) == 3 and isinstance(call[0], int)
                 and isinstance(call[1], str) and NAME.fullmatch(call[1]) and isinstance(call[2], bool))
        if not valid:
            raise ValueError('a call is not [uptime, name, composing]')
    return trace


def summary(calls, writes=False):
    """One line per run of equal names: ms since the first call, name, count, composing change."""
    lines, composing, start = [], False, calls[0][0] if calls else 0
    for at, name, now in calls:
        if writes and name.startswith(READS):
            composing = now
            continue
        change = ' | +c' if now and not composing else ' | -c' if composing and not now else ''
        composing = now
        if lines and lines[-1][1] == name and not change and not lines[-1][3]:
            lines[-1][2] += 1
            continue
        lines.append([at - start, name, 1, change])
    return [f'{ms:7d} {name}{f" x{count}" if count > 1 else ""}{change}' for ms, name, count, change in lines]


def composing_gap(calls):
    """The largest ms from a commitText to the next setComposingRegion before any other write."""
    largest, committed = None, None
    for at, name, _ in calls:
        if name.startswith('commitText'):
            committed = at
        elif name.startswith('setComposingRegion') and committed is not None:
            largest = max(largest or 0, at - committed)
            committed = None
        elif not name.startswith(READS) and name not in ('selection', 'endBatchEdit', 'endBatchEdit:false'):
            committed = None
    return largest


def main(argv):
    if not argv or argv[0].startswith('-'):
        raise SystemExit(__doc__)
    trace = load(argv[0])
    calls = trace['calls']
    print(f'calls {len(calls)} dropped {trace["dropped"]}')
    for line in summary(calls, writes='--writes' in argv[1:]):
        print(line)
    gap = composing_gap(calls)
    print('largest commit to composing gap', 'none' if gap is None else f'{gap} ms')


if __name__ == '__main__':
    main(sys.argv[1:])
