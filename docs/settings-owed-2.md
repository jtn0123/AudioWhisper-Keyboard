# Settings items owed, second branch

2026-12-05. Branch `fix/settings-owed-2`, from 881bc40b8, the rebased
[first branch](settings-owed.md).

1. [Backing up runs off the main thread, in its turn among the writes](#backing-up-runs-off-the-main-thread-in-its-turn-among-the-writes)
2. [Wrapped right-to-left paragraphs end at the right edge](#wrapped-right-to-left-paragraphs-end-at-the-right-edge)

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
