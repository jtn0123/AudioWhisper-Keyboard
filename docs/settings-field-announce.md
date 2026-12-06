# A Rust settings field announces itself as an EditText does (E100)

2026-12-05. Branch `fix/settings-field-focus-announce`, from main 408054b72.

## Before

E71's run on `emulator-5558` found that Select language's search, a Rust edit node, said nothing
when it took the input focus ([settings-owed, E71](settings-owed.md#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33)).
TalkBack received only content-changed events from the app, and its one utterance came from a
windows-changed event, with *Showing*. An `EditText` taking focus, the control, got an utterance
with *Editing*. `RendererAccessibility` set `isFocused` on the node, but never sent the events an
`EditText` sends and TalkBack speaks from:

* `TYPE_VIEW_FOCUSED` as it takes the input focus;
* `TYPE_VIEW_TEXT_CHANGED` as its text changes;
* `TYPE_VIEW_TEXT_SELECTION_CHANGED` as its cursor or selection moves.

## Now

`RendererEditChanges.kt` holds `editChanges(id, old, new)`: what an `EditText` would announce as an
edit node goes from one tree to the next, in the order it sends them.

* **Focus.** `Focused` when the node takes the input focus. A node that appears holding it, as a
  dialog's field does, announces that too.
* **Text.** While the node holds the focus, `Text` gives the run its text replaced: where it
  starts, how many UTF-16 units went, how many came, and the whole text before. The run is the
  shortest that explains the change, widened so that it never splits a surrogate pair.
* **Selection.** While the node holds the focus, `Selection` gives the anchor, the focus end and
  the text's length.
* **Without the focus, nothing.** An `EditText` sends no text change without the focus, and a
  field that has just appeared has nothing to compare with, so it announces only the focus.

`RendererSemanticTree.apply` works these out for the nodes an update changed. `RendererAccessibility`
sends each as the `EditText`'s own event. Each event carries the node's text, or its hint while it
has none, as `TextView.getTextForAccessibility` does:

| Change | Event | Fields |
|---|---|---|
| `Focused` | `TYPE_VIEW_FOCUSED` | none |
| `Text` | `TYPE_VIEW_TEXT_CHANGED` | `fromIndex`, `removedCount`, `addedCount`, `beforeText` |
| `Selection` | `TYPE_VIEW_TEXT_SELECTION_CHANGED` | `fromIndex`, `toIndex`, `itemCount` |

They go before the content-changed events, as an `EditText`'s own events go before its throttled
content change.

Two properties to keep:

* **Nothing logs them.** `EditChange.Text.toString` leaves the text out and prints only its
  length, so a log line or a failed assertion that prints one cannot show what was typed.
* **The keyboard sends none.** Only the settings screens have edit nodes; the keyboard's trees
  have none.

**Why the comparison is in Kotlin.** The settings view's tree source hands back the same state
whenever it is asked. `refresh` runs on it again, for example when TalkBack asks for the host's
node. Events carried in Rust's reply would be sent again at each such refresh. Comparing the tree
the provider holds with the next one is the comparison that already gives the content-changed ids,
and a second refresh of the same state announces nothing. The new file is in the ledger as
portable (`P`), so it moves to Rust with the tree.

## Tests

`RendererEditChangesTest`, 6 tests, on the comparison alone:

* taking the focus is announced, also by a field that appears holding it, and holding it is not
  taking it again;
* a letter typed in the middle, the last one deleted, the whole text replaced, and the text
  cleared, each with its run, the text before, and the cursor;
* runs that would split a surrogate pair at either end;
* a cursor moved, and a selection whose anchor stays where it began;
* nothing for a field without the focus, a field losing it, a field that went, or a node that is
  not a field;
* a text change prints no text.

`SettingsEditAnnouncementTest`, 2 tests, drives the real native library's dictation screen
through the tree the provider holds:

* `ACTION_FOCUS` on the vocabulary field announces `Focused` and nothing else;
* then each edit announces its own changes:

  | Edit | Changes announced |
  |---|---|
  | a letter typed | `Text` (from 10, 0 removed, 1 added), then the cursor |
  | a delete | `Text` (1 removed), then the cursor |
  | a selection set | the selection |
  | the selection typed over | `Text` (3 removed, 1 added), then the cursor |
  | `ACTION_CLEAR_FOCUS`, or a reply that changes nothing | nothing |

* `ACTION_SET_TEXT` on the field without the focus announces nothing, since SET hands it the
  editor but not the focus. With the focus, it announces the whole text replaced and the cursor
  at its end.

With the tree giving no edit changes, as before the fix (the `tree-sends-no-edits` mutation),
both settings tests fail.

**Mutations.** `scripts/a11y-refresh-mutations.py` has 11 new cases, run against the two test
classes (`jvm:edits`). All are caught, each by at least one failed assertion in a fresh test
report, and the restored source passes:

| Case | Fault |
|---|---|
| `tree-sends-no-edits` | the tree gives no edit changes, as before the fix |
| `edits-compare-new-with-new` | each node is compared with itself |
| `focus-gain-not-announced` | only a new node announces the focus |
| `unfocused-field-announces` | a field without the focus announces changes |
| `text-change-not-sent` | no text change |
| `run-not-trimmed-at-end` | the run runs to the text's end |
| `prefix-splits-surrogates` | the run may start inside a surrogate pair |
| `suffix-splits-surrogates` | the run may end inside a surrogate pair |
| `selection-focus-end-ignored` | a selection's moved focus end is missed |
| `selection-counts-text-before` | the length is the text's before the change |
| `text-printed` | a text change prints the text before |

## Device

**Setup.** On `emulator-5558` (`aw_keyboard`, Android 16, run with `-no-audio`), with this branch's
debug build installed by `scripts/install-dev.sh`:

* TalkBack 16 was turned on through Settings → Accessibility → TalkBack → Use TalkBack → Allow.
* Its log was set to verbose for the run, and only fixed words and counts were read from it. The
  field's contents were compared by length and hash.
* The field was Select language's search, in a new subtype that was then cancelled.
* Each step started from a cleared log. Each focus step also got the windows-changed utterance
  with *Showing*, as the keyboard came up.

**What TalkBack got and said:**

* **A tap, from blurred.** TalkBack received 1 `TYPE_VIEW_FOCUSED` from the app and moved its own
  focus to the field.
  * It spoke 1 utterance from `TYPE_VIEW_FOCUSED`, naming the field by its hint.
  * It then spoke 3 utterances from the focus move: one with *Editing*, one with *Edit box*, one
    with the field's name.
* **Three letters typed on the keyboard.** TalkBack received 3 `TYPE_VIEW_TEXT_CHANGED` and 3
  `TYPE_VIEW_TEXT_SELECTION_CHANGED`.
  * It spoke 3 utterances, one per text change. That is the typed echo.
  * It spoke none from the selection changes.
* **The delete key.** TalkBack received 1 text change and 1 selection change, and spoke 1
  utterance, from the text change.
* **agent-device's `focus`, from blurred.** TalkBack's own focus was still on the field. It
  received 1 `TYPE_VIEW_FOCUSED` and spoke 1 utterance from it.

So the field is now announced as editing, as the `EditText` control was in E71's run.

**Still not checked.** These stay with E71:

* the field reached by exploring and a double tap, which needs real touch (E13);
* TalkBack's editing options, which need its menu gesture;
* Switch Access, which agent-device's injected keys cannot drive
  ([settings-owed](settings-owed.md#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33)).

**Afterwards:**

* TalkBack was turned off and unbound, touch exploration was off, and its log was back to ERROR.
* No crash was logged, the log was cleared, and our keyboard was the default input method.
* The private baseline verified, with the smartbar exemption. Before that, the preferences
  file's `internal__version_last_use` was put back, since opening settings rewrites it.
* All 372 secure, global and system settings compared equal by hash, after two that the run had
  changed only in form were written back:
  * the enabled accessibility services, to their saved short component form;
  * the subtype history, to its saved order.
