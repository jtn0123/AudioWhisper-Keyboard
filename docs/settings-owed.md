# Settings items owed

2026-12-05. Branch `fix/settings-owed`, from main 95acb8763.

Four owed items, one commit each, each with a test that failed before its fix:

1. [Writes outlive their screen](#writes-outlive-their-screen)
2. [Edit nodes take accessibility actions as an EditText does (E33)](#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33)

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

## Edit nodes take accessibility actions as an EditText does (E33)

**Before.** agent-device's `fill` failed on every Rust settings field with *Field focus was
refused*. Its helper asks the node for `ACTION_FOCUS`, checks `isFocused`, then sends
`ACTION_SET_TEXT`. The edit nodes offered neither focus action and never reported `isFocused`,
so the first step was refused. Two faults sat behind it:

* `ACTION_SET_TEXT` and `ACTION_SET_SELECTION` reached Rust with no field named, so they edited
  whichever field held the editor, not the node they were sent to.
* Rust's `FOCUS` with a field the screen does not show was refused, but still set the editor
  focused.

**Now.**

* Rust reports `focused` on an edit node while its field holds the editor and the editor is
  focused, and `RendererAccessibility` sets `isFocused` from it. A focused node offers
  `ACTION_CLEAR_FOCUS`; an unfocused one, `ACTION_FOCUS`, as an `EditText` does.
* `SettingsEditAccessibility.kt` maps the four actions to Rust's edit packets: `FOCUS` with the
  node's id, `BLUR`, and `SET` and `SELECT` with the node's id after their arguments. `FOCUS` also
  takes the view's input focus and shows no keyboard, as an `EditText`'s `ACTION_FOCUS` does.
* `SET` and `SELECT` with a field id hand that field the editor first, as a tap does, then run as
  before. The text goes through `Editor::replace` and `sync_field`, the same path as a commit from
  the keyboard, so the field saves and checks it as it does typing. The settings editor has no
  undo; nothing there changes.
* `FOCUS` with a field this screen does not show focuses nothing.

**Test.** `SettingsEditAccessibilityTest` drives the real native library on the dictation screen,
where the preview field holds the editor and the vocabulary field is saved:

* `ACTION_FOCUS` on the vocabulary node is taken, the node reports it, the preview does not, and
  the only effect is `restartInput`. `ACTION_CLEAR_FOCUS` takes it back. `ACTION_FOCUS` on an id
  the screen does not show is refused and leaves the editor unfocused.
* `ACTION_SET_TEXT` on the vocabulary node writes the same effect as selecting the field's text
  and committing the same string from the keyboard, with the same label and selection, and leaves
  the preview's text alone.
* `ACTION_SET_SELECTION` selects in the vocabulary node and leaves the preview's selection alone.

All three failed before the fix.

**Mutations** (`settings-ui-mutations.py`, all caught):

| Case | Fault |
|---|---|
| `set-ignores-the-field` | `SET` edits the field holding the editor, as before |
| `select-ignores-the-field` | `SELECT` selects in the field holding the editor, as before |
| `owner-reports-focus-unfocused` | an edit node never reports focus, as before |
| `unknown-field-focuses` | `FOCUS` on a field not shown still focuses the editor, as before |
| `set-text-names-no-field` | Kotlin's `ACTION_SET_TEXT` names no field |
