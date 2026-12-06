"""Read-aloud's follow-along through a long list (E49): compares the blocks a reading queued with the
rows of the probe's synthetic list, by count and hash only.

Inputs are two files pulled off the emulator after a reading has ended:
  * the probe's files/list.json (ProbeListActivity): each row's UTF-16 length and SHA-256, and the
    rows the list showed;
  * the keyboard's files/reader-heard.json (the renderer fixture's reader-heard op, ReaderTap): each
    block queued, by length and SHA-256, in order, and how many times the screen was walked.

A reading from the screen with row START at the top must queue rows START to the last, each once
and in order; one from the top must queue every row. Prints counts and yes/no answers, never a
hash, and exits 1 unless every block matches.

Run: python3 -I -B scripts/render-benchmark/reader-list.py LIST.json HEARD.json --start N
"""
import argparse
import json
from pathlib import Path
import sys


def compare(listing, heard, start):
    """The comparison as counts and booleans: no hash and no text leaves this function."""
    rows = listing['sha256']
    if len(rows) != listing['rows'] or len(listing['units']) != len(rows):
        raise ValueError('The list file is not whole')
    queued = heard['sha256']
    if len(queued) != heard['queued'] or len(heard['units']) != len(queued):
        raise ValueError('The heard file is not whole')
    expected = rows[start:]
    index = {digest: row for row, digest in enumerate(rows)}
    places = [index.get(digest) for digest in queued]
    matched = [place for place in places if place is not None]
    exact = queued == expected and heard['units'] == listing['units'][start:]
    return {
        'rows': len(rows),
        'start': start,
        'expected': len(expected),
        'queued': len(queued),
        'not_a_row': len(places) - len(matched),
        'repeated': len(matched) - len(set(matched)),
        'missed': len(set(range(start, len(rows))) - set(matched)),
        'in_order': matched == sorted(matched),
        'first_row': matched[0] if matched else None,
        'last_row': matched[-1] if matched else None,
        'exact': exact,
        'walks': heard['walks'],
        'list_lowest': listing['lowest'],
        'list_highest': listing['highest'],
        'list_moves': listing['moves'],
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('listing', type=Path)
    parser.add_argument('heard', type=Path)
    parser.add_argument('--start', type=int, required=True, help='the row at the top when the reading began')
    args = parser.parse_args(argv)
    result = compare(json.loads(args.listing.read_text()), json.loads(args.heard.read_text()), args.start)
    print(json.dumps(result, sort_keys=True))
    return 0 if result['exact'] else 1


if __name__ == '__main__':
    sys.exit(main())
