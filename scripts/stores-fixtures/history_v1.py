"""Writes the store fixture history-v1.db: a clipboard history lacking the columns the import reads.

Main never shipped a `clipboard_history` at version 1. Its version 1 was the pinned items' database
(`PinnedItemsDatabase`, table `pins`), which c3130ff06 replaced with the history at version 2. This is
that version-1 entity's table under the history's name, at user_version 1, as Room would have made it:
`_id`, `type`, `uri`, `text` and `mimeTypes`, with no `creationTimestampMs` or `isPinned`. Main's Room has
no migration from version 1, so its destructive fallback would have reset it; the import deletes it
(docs/phase5-stores.md). Main exported no schema for it, so it is made here with the standard library's
sqlite3, not by main's build, and has no `room_master_table`, whose identity hash only that schema gives.
Its rows are synthetic, and none is kept: the import reads the history as empty and deletes it.

Usage: python3 -I -B scripts/stores-fixtures/history_v1.py [out]. Prints only the path written.
"""
import sqlite3
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'app/src/androidTest/assets/stores/history-v1.db'
TABLE = ('CREATE TABLE IF NOT EXISTS `clipboard_history` (`_id` INTEGER PRIMARY KEY AUTOINCREMENT, '
         '`type` INTEGER NOT NULL, `uri` TEXT, `text` TEXT, `mimeTypes` TEXT NOT NULL)')
INDEX = 'CREATE INDEX IF NOT EXISTS `index_clipboard_history__id` ON `clipboard_history` (`_id`)'
TEXT = 1
ROWS = [(TEXT, None, f'synthetic history-v1 clip {n}', 'text/plain') for n in range(1, 4)]


def write(out):
    for path in (out, Path(f'{out}-wal'), Path(f'{out}-shm'), Path(f'{out}-journal')):
        path.unlink(missing_ok=True)
    db = sqlite3.connect(out)
    try:
        db.execute('PRAGMA journal_mode = WAL')
        db.execute('CREATE TABLE android_metadata (locale TEXT)')
        db.execute("INSERT INTO android_metadata VALUES ('en_US')")
        db.execute(TABLE)
        db.execute(INDEX)
        db.executemany('INSERT INTO clipboard_history (type, uri, text, mimeTypes) VALUES (?, ?, ?, ?)', ROWS)
        db.execute('PRAGMA user_version = 1')
        db.commit()
        db.execute('PRAGMA wal_checkpoint(TRUNCATE)')
    finally:
        db.close()
    for path in (Path(f'{out}-wal'), Path(f'{out}-shm')):
        assert not path.exists(), f'{path.name} left beside the fixture'


if __name__ == '__main__':
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    write(target)
    print(target)
