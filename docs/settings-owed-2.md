# Settings items owed, second branch

2026-12-05. Branch `fix/settings-owed-2`, from 881bc40b8, the rebased
[first branch](settings-owed.md).

1. [Backing up runs off the main thread, in its turn among the writes](#backing-up-runs-off-the-main-thread-in-its-turn-among-the-writes)

## Backing up runs off the main thread, in its turn among the writes

**Before.** `BackupWork.prepare` ran `BackupIO.backup` on the main thread, as Compose did: the
preference export and the keyboard, theme and clipboard copies. Only the zip was on the IO
dispatcher. The copy also ran beside the settings write queue, so a backup taken while a plan of
several writes was landing could hold some of that plan's writes and not the rest.

**Now.** `BackupFiles.backup` takes the same shape as the restore
([settings-owed](settings-owed.md#restoring-runs-off-the-main-thread-in-its-turn-among-the-writes)):

* the copy runs as one plan on the process's write queue (`SettingsWriteQueue.exclusive`), on
  the IO dispatcher. It reads the store as the plans queued before it left it, and the plans
  queued after it wait;
* the zip runs after that turn, also on the IO dispatcher. It reads only the copy, so a large
  clipboard does not hold up the writes behind it;
* a backup that fails reports `FAILED`, its workspace is deleted, nothing is packed, and the
  queue runs on.

**Test.** `BackupRestoreTurnTest` gained two tests, on the production model with a writer that
holds the first write:

* a plan of two writes is held at its first, a backup starts, then a third write is queued.
  The backup waits for the whole plan, reads both of its values and not the third, and copies
  and packs on the `io` thread. Before the fix it read the plan half-written: the first value
  set and the second still at its default;
* a copy that throws reports `FAILED` with no archive name, is not packed, and a write queued
  after it still lands.

**Mutations** (`settings-ui-mutations.py`, all caught):

| Case | Fault |
|---|---|
| `backup-skips-the-queue` | the copy runs beside the queue, as before |
| `backup-copies-on-main` | the copy runs on the main thread, as before |
| `backup-packs-on-main` | the zip runs on the main thread |
| `backup-failure-names-nothing-packed` | a copy that throws is packed and reported `OK` |
