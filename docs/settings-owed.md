# Settings items owed

2026-12-05. Branch `fix/settings-owed`, from main 95acb8763.

Four owed items, one commit each, each with a test that failed before its fix:

1. [Writes outlive their screen](#writes-outlive-their-screen)

## Writes outlive their screen

**Before.** `SettingsPlatform` drained its write queue in the activity's `lifecycleScope`. A
write already running finished, because `SettingsPreference` makes each Jetpref write
non-cancellable. But the plans queued behind it were lost when the activity was destroyed, and a
recreated activity started a second queue that ran beside what was left of the first.

**Now.** `SettingsWrites.kt` holds one `SettingsWriteQueue` for the process (`settingsWrites`),
drained in a process scope on the main thread. Every screen's `write`, `reset` and
`deleteEmojiHistory` plans go through it, so:

* a plan still waiting when its activity is destroyed lands all the same;
* a recreated activity's plans land after the old activity's, in the order queued;
* `pending` counts every screen's plans, so a screen does not refresh from a half-written store;
* each screen is told when the last plan lands, until its activity is destroyed. A destroyed
  screen is not told, and the queue no longer holds a reference to it.

**Test.** `SettingsWritesTest` uses the production model with a writer that holds the first
write. It queues three plans from one screen, destroys that screen's scope, queues a fourth from
a recreated screen, then releases the writer. All four land, in order. The recreated screen is
told; the destroyed one is not. With plans run in the screen's scope, as before, the test fails:
the recreated screen is never told, because the queued plans are lost.

**Mutations** (`settings-ui-mutations.py`, both caught):

| Case | Fault |
|---|---|
| `plans-run-in-the-screen` | each plan runs in its screen's scope, as before the fix |
| `gone-screen-told` | a destroyed screen stays attached and is told |
