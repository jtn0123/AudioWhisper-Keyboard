"""reader-list.py's comparison: exact readings pass, and each way a reading can go wrong is counted.

Run with: python3 -I -B -m unittest discover -s scripts/render-benchmark -p test_reader_list.py
"""
import contextlib
import hashlib
import io
import json
from pathlib import Path
import runpy
import tempfile
import unittest

reader = runpy.run_path(str(Path(__file__).with_name('reader-list.py')))
compare = reader['compare']


def digest(n):
    return hashlib.sha256(b'row %d' % n).hexdigest()


def listing(rows=10):
    return {'rows': rows, 'units': [5 + n % 3 for n in range(rows)], 'sha256': [digest(n) for n in range(rows)],
            'first': 0, 'last': 3, 'lowest': 0, 'highest': rows - 1, 'moves': 4}


def heard(order, rows=10):
    units = listing(rows)['units']
    return {'queued': len(order), 'units': [units[n] if n < rows else 1 for n in order],
            'sha256': [digest(n) for n in order], 'walks': 3}


class ReaderListTest(unittest.TestCase):
    def test_from_the_top_every_row_once_in_order_is_exact(self):
        result = compare(listing(), heard(range(10)), 0)
        self.assertTrue(result['exact'])
        self.assertEqual((10, 10, 0, 0, 0), (result['expected'], result['queued'], result['missed'],
                                             result['repeated'], result['not_a_row']))

    def test_from_the_screen_starts_at_the_row_on_top(self):
        self.assertTrue(compare(listing(), heard(range(4, 10)), 4)['exact'])
        early = compare(listing(), heard(range(3, 10)), 4)
        self.assertFalse(early['exact'])
        self.assertEqual(3, early['first_row'])

    def test_a_row_skipped_by_a_scroll_is_missed(self):
        result = compare(listing(), heard([0, 1, 2, 4, 5, 6, 7, 8, 9]), 0)
        self.assertFalse(result['exact'])
        self.assertEqual(1, result['missed'])
        self.assertTrue(result['in_order'])

    def test_a_row_read_again_after_a_scroll_is_repeated(self):
        result = compare(listing(), heard([0, 1, 2, 3, 3, 4, 5, 6, 7, 8, 9]), 0)
        self.assertFalse(result['exact'])
        self.assertEqual(1, result['repeated'])

    def test_rows_out_of_order_and_text_from_elsewhere_are_counted(self):
        result = compare(listing(), heard([0, 2, 1, 3, 4, 5, 6, 7, 8, 9, 42]), 0)
        self.assertFalse(result['in_order'])
        self.assertEqual(1, result['not_a_row'])
        self.assertFalse(result['exact'])

    def test_same_hashes_with_other_lengths_are_not_exact(self):
        bad = heard(range(10))
        bad['units'] = [u + 1 for u in bad['units']]
        self.assertFalse(compare(listing(), bad, 0)['exact'])

    def test_a_cut_short_file_is_refused(self):
        bad = heard(range(10))
        bad['queued'] = 9
        with self.assertRaises(ValueError):
            compare(listing(), bad, 0)

    def test_the_output_holds_no_hash(self):
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            (folder / 'list.json').write_text(json.dumps(listing()))
            (folder / 'heard.json').write_text(json.dumps(heard(range(10))))
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                code = reader['main']([str(folder / 'list.json'), str(folder / 'heard.json'), '--start', '0'])
        self.assertEqual(0, code)
        printed = out.getvalue()
        self.assertTrue(all(digest(n) not in printed for n in range(10)))
        self.assertTrue(json.loads(printed)['exact'])


if __name__ == '__main__':
    unittest.main()
