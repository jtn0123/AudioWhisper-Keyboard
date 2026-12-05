# Settings items owed, second branch

2026-12-05. Branch `fix/settings-owed-2`, from 881bc40b8, the rebased
[first branch](settings-owed.md).

1. [Backing up runs off the main thread, in its turn among the writes](#backing-up-runs-off-the-main-thread-in-its-turn-among-the-writes)
2. [Wrapped right-to-left paragraphs end at the right edge](#wrapped-right-to-left-paragraphs-end-at-the-right-edge)
3. [Emulator checks](#emulator-checks): E21, E22, E26, E34, E38 and E50 closed; E72 owed, since closed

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

## Wrapped right-to-left paragraphs end at the right edge

**Before.** The Rust settings path (`Text::android`) shaped the whole text with one base
direction, the first strong character's, and placed every line from x = 0. Since
[script-fallback](script-fallback.md) its lines were in visual order, but a wrapped right-to-left
paragraph was still left-aligned, and a paragraph that ran the other way from the text's first was
resolved against the wrong base.

**Now.** Each paragraph takes its direction as Android's `TextView` and Compose's `Text` take it
(`FIRSTSTRONG_LTR`, Compose's `TextDirection.Content`): the first character whose bidi class is
L, R or AL, outside isolates, and left to right when there is none (`text_direction::rtl`, from
`icu_properties`, already in the tree through Parley).

* A right-to-left paragraph that wraps ends every line at the box's right edge, as
  `ALIGN_NORMAL` places it. The box is the width Compose gives a `Text` that wraps: the maximum.
* A right-to-left paragraph that does not wrap keeps its place at the text's start. Compose sizes
  such a `Text` to its own width, rounded up to whole pixels, so a one-line name is not pushed
  across its row. Its hanging spaces sit at the left, so the line starts at the box minus its full
  advance.
* Mixed lines follow their paragraph's direction. A paragraph that runs the other way from the
  text's first is taken from a second layout shaped with the opposite base
  (`BaseDirection`), so its spaces and brackets resolve as they would in that paragraph alone.
  Text whose paragraphs all run one way is shaped once, as before.
* A left-to-right paragraph is laid out exactly as before.

**Test.** `render/tests/settings_rtl.rs` (5 tests), with made-up Hebrew and Latin paragraphs
and the device's faces, as `script_fallback.rs` uses them:

* a wrapped Hebrew paragraph starts every line at the right edge, and its short last line does
  not touch the left;
* an unwrapped Hebrew line starts at the text start, and its box is whole pixels;
* a Hebrew-first paragraph with Latin in it starts at the right with the Latin reading left to
  right; a Latin-first one with Hebrew in it starts at the left;
* in a two-paragraph text, each paragraph's lines are the lines that paragraph has alone, either
  way round, including bracketed words, which are mirrored only in a right-to-left paragraph;
* four left-to-right layouts match, by a digest of every glyph, line and caret, the layouts
  this branch's base drew.

At the base, the first four failed and the fifth passed. Every settings golden is unchanged.

**Mutations** (`script-fallback-mutations.py`, all caught, with the two settings-order cases it
already had):

| Case | Fault |
|---|---|
| `rtl-lines-not-moved` | right-to-left lines placed from the left, as before |
| `rtl-box-is-the-widest-line` | a wrapped paragraph's box is its widest line, not the maximum |
| `rtl-box-not-whole-pixels` | an unwrapped line's box is not rounded up |
| `rtl-hanging-spaces-not-counted` | the hanging spaces are left out of the line's advance |
| `first-strong-ignores-latin` | a Latin first strong character is skipped |
| `direction-of-the-whole-text` | every paragraph takes the text's direction |
| `turned-paragraph-not-reshaped` | a turned paragraph is resolved against the text's base |

The last one first survived: paragraphs whose only base-dependent characters were spaces drew
the same glyphs at the same places either way. The bracketed paragraphs now catch it.

**Still owed.** A right-to-left line in a Rust settings field that does not wrap starts at the
field's left edge. A full-width Compose `TextField` lays its text out at the field's width, so it
may right-align that line; not checked. Nothing types right-to-left text into a settings field
today, because no bundled layout is right-to-left (E47).

## Emulator checks

On emulator-5558 (Android 16, muted), with this branch's debug build and the Rust renderer,
driven with agent-device. adb was used only for what agent-device cannot do: `ime set`,
`am force-stop`, `am crash`, `wm user-rotation`, `settings put` to restore the rotation, `run-as`
reads and writes of the app's files, and `logcat`. No adb input. Every typed string was made up,
and fields were compared by value, never printed.

**This branch's two items.**

* **Backing up.** Other → Back up data → Back up, saved through the document picker: a
  1,501-byte archive holding the preferences (871 bytes), the keyboard and theme folders and
  `backup_metadata.json`. Its preferences match the device's by hash. No crash, FATAL or ANR. The
  archive was deleted from the emulator and from the host.
* **A wrapped right-to-left paragraph.** With agent-device's own keyboard, a made-up Hebrew
  paragraph filled into Dictation → Custom vocabulary, a multi-line field, wrapped onto two
  lines, both ending at the field's right edge, with the caret at the left end of the last line.
  The field was cleared after.

**E21, closed.** Our keyboard types into the Rust settings fields. agent-device refuses its
element taps inside the keyboard, so its coordinate presses hit the centre of each key the
snapshot reports: real touches, through our keys.

* Languages & Layouts → Add subtype → Primary language → the search field: our keys typed a
  made-up four-letter query. The field held it, and the list narrowed to the 9 matching rows.
  Four presses of Delete emptied the field.
* User dictionaries → the internal dictionary → Add word: our keys typed a made-up four-letter
  word into Word. The dialog was cancelled, and the dictionary file is unchanged by hash.

**E34, closed.** The smartbar's three Rust-drawn states the match test alone had shown:

* the extended layout: the unfold-more icon on the toggle while collapsed, unfold-less while
  expanded, with the extended action row above;
* the incognito indicator set to replace the shared-actions toggle, with incognito forced on:
  the incognito icon in the toggle's place;
* a text action first among the shared actions, written into the actions' arrangement in the
  preferences file, as `render-benchmark/chrome.py` writes preferences: its label drawn in the
  expanded row, and its accessibility node named by its whole text.

The layout, the expanded state, the indicator and incognito were put back through the screens
and checked against the stored values; the arrangement went back with the whole preferences file.

**E22 and E26, closed.** A top-row key's popup and the press bubble. e, q and p were each held
for 1.5 s while the screen was recorded:

* **Landscape without full-screen mode** (*landscape input* set to never show the extract view,
  rotation locked to landscape). Each key showed its bubble first: e's whole above its key; q's
  kept inside the screen at the left edge; p's at the right edge. Then each popup showed whole:
  e's two rows over the app's field; q's and p's single choice at the edges.
* **One-handed mode, on each side.** The same, whole each time: on either side, the edge key
  beside the side panel and the one at the screen's edge kept their bubbles and popups over
  themselves, inside the keyboard.

The releases typed six characters into the home screen's try-out field; they were deleted, and
the field was checked empty.

**E38, answered: the renderer draws no frame without the keys; the empty window is E72.** Five
cold starts and one warm show. A cold start force-stops the keyboard, selects it again with
`ime set` (a force-stop makes Android pick another keyboard), then focuses the probe app's
field. The screen was recorded at about 55 frames a second, beside the renderer's log.

* In all six, the first frame the renderer posts holds the keys.
* Cold, the keyboard window slides in with no keys for 116 to 254 ms, before that first frame.
  In four starts the key area is the backdrop's grey. In one, it is black for about 100 ms and
  then grey for about 100 ms more. Warm, the keys are in the first frame the window shows.
* Every cold start acquires a first surface whose first frame fails to post (`post_error`), 166
  to 297 ms after it was acquired. The view then attaches a second surface, and its first frame
  posts 56 to 98 ms later. The warm show used one surface, and its first frame posted 47 ms
  after it was acquired.

So the blank seen before was the window, shown before any frame of ours. The Compose keyboard
is gone, so main has nothing to compare against. Why the first surface's frame fails is not
established. One candidate, unconfirmed: the view resizes after the first attach, and
`Window::post` refuses a buffer whose size is not the scene's. E72 owes the cause and a fix.
Closed since by [cold-start-blank](cold-start-blank.md): the candidate was the cause. The first
scene had no keys because the layouts were read only once the input view asked for them, and the
keys' headroom then outgrew the first surface.

**E50, closed.** With the keyboard bound, `am crash` ran twice, 1.7 s apart: the second time
in the process Android restarted 1.2 s after the first crash. The "seems to stop working
repeatedly" notification was posted, saying it falls back to the previous keyboard, and the
previous keyboard became the default (`e50-1-loop-notification.png`, not committed). Only one
new report was kept, as the rules drop the last one when the next is the same crash.
Notifications were already allowed when the check started, and were left that way.

**Put back.** The preferences file was restored byte for byte: before the next start it equals
the saved copy, and after the start its 21 rows match. The crash report was deleted and the
last-crash time file restored. The notification was swiped away. Our keyboard is the default
again. The default and enabled keyboards, rotation, accessibility services and stay-awake
setting match the saved values. The learned, kept-as-typed, tap-aim, typing-counter and user
dictionary files match by hash. The volume is 0.
