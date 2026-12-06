# The emoji glyph scan and its list, off the main thread

2026-12-05. Branches `perf/emoji-scan-off-main` and, for the list, `perf/emoji-list-off-main`. The
emoji panel's glyph scan ran on the main thread in the root's rebuilds at every fresh and cold
start, with no panel open ([render-first-frame](render-first-frame.md#what-is-left)). It now runs
on a background thread after the window's first frame, and only the open panel reads it. So does
the load of the list it scans, which was most of the main thread's untraced time after the
window's first draw ([below](#the-lists-load)).

1. [What it was](#what-it-was)
2. [Whether it may leave the main thread](#whether-it-may-leave-the-main-thread)
3. [The change](#the-change)
4. [Before and after](#before-and-after)
5. [The list's load](#the-lists-load)
6. [What is left](#what-is-left)

## What it was

`EmojiSource` decides which emojis the panel offers: each one in `ime/media/emoji/root.txt`
that EmojiCompat supports or the system font has a glyph for. Every rebuild of the root read it,
through `snapshot` and `rendererPanels`, though only the emoji panel binds it and only an emoji
tap uses it. Its one cached answer was keyed by the list, EmojiCompat's font and the field's
metadata version, so a full scan ran at the next rebuild after any of them changed:

* the list loading, which a root starts at its attach, once per root;
* EmojiCompat publishing its instance, once per process, or the field's replace-all flag
  flipping, either of which made a new font;
* the field's metadata version changing, so two fields that differ rescanned at every switch.

On emulator-5558 every fresh and cold start ran it twice on the main thread: once on the empty
fallback list, in 0 to 4 ms, and once when the list loaded, the real one. Over 48 fresh starts the
real one took 21 to 153 ms, median 41, and over 16 cold starts 15 to 72, median 21. It landed in
the first rebuild after the list, usually the main thread's first frame callback after the
attach, and on fresh starts that is often the rebuild that carries the keys (32 of 48).

On Android 15 and later, emoji2 1.7.0 makes EmojiCompat a no-op unless the app opts in with
`setUseAfterUpdatableSystemFonts(true)`, which this one does not: its match answers
`EMOJI_UNSUPPORTED` for everything. So on 5558, Android 16, every one of the 3,772 emojis is
decided by `Paint.hasGlyph`. That is unchanged here.

## Whether it may leave the main thread

Both checks are safe on another thread, from their sources:

* **`EmojiCompat.getEmojiMatch`** (emoji2 1.7.0). The class is `@AnyThread`. Once loaded, its
  processor and metadata are published through volatile fields, and the processor's exclusion
  marks are written in its constructor, before that. A match builds a state machine of its own
  for the call and only reads the metadata's trie, through a reader held per thread
  (`TypefaceEmojiRasterizer`'s `ThreadLocal`). The one other write to shared metadata,
  `setHasGlyph`, is in `process`, which the scan does not call, and goes to a volatile field.
* **`Paint.hasGlyph`** (AOSP `libs/hwui/jni/Paint.cpp`). It treats the paint as `const` and lays
  the text out with minikin, whose shared state is locked: `LayoutCache` behind its mutex, and
  `FontCollection`'s extent cache behind its own. Each scan makes its own `Paint`, so no paint is
  shared between threads either.

## The change

* **The scan** is a function of a key: the list, EmojiCompat's instance and the metadata
  version. The replace-all flag is no longer part of it. It chooses only how `EmojiFont.process`
  replaces emojis, not whether one is supported, so a flip no longer rescans.
* **Its answers** are kept in `ScanMemo` for the last three keys used, for the process: one
  `FutureTask` per key. A new root, after a rotation say, or a field back on a version seen
  before, finds its answer done. The list is kept for the process too
  ([below](#the-lists-load)), so a new root's panel finds it read.
* **It runs on `Dispatchers.Default`** once the list has loaded, which starts once the window
  has drawn its first frame (the root's first pre-draw, then a post, so after that traversal),
  and again whenever a rebuild finds a new key.
* **Only the open panel reads it.** A rebuild with the panel closed carries the last panel's
  emojis, which nothing binds, and does none of the panel's work. When the panel opens, the
  answer for the current key is taken: if it is done it is used; if the background thread is
  running it, the main thread waits for it; if it has not started, the main thread runs it, as
  before. The panel never shows part of the set.

## Before and after

Two builds, main (b83ce9f60) and the change, each with temporary logs of times and counts only,
alternated on emulator-5558, a then b and then b then a, in two rounds. Fresh starts are a just
installed process, cold starts a force-stopped one, warm starts the same root. Keys on screen are
read from the screen recording, as before. In ms from the field's show request, medians over 18
fresh pairs and 12 cold:

| | Main | Change | Pairs, change − main | Change sooner |
|---|---|---|---|---|
| Fresh: keys on screen | 1,052 (908–1,272) | 1,036 (917–1,418) | −28 | 12 of 18 |
| Fresh: keys after the window's first draw | 357 | 267 | −122 | 13 of 18 |
| Fresh: the first frame callback's rebuild, its length | 96 (3–216) | 26 (4–76) | −63 | 16 of 18 |
| Fresh: the first 15 rebuilds, their length | 181 | 127 | −81 | 16 of 18 |
| Fresh: the window's first draw | 730 | 739 | −2 | 9 of 18 |
| Cold: keys on screen | 277 (249–562) | 299 (254–352) | −12 | 8 of 12 |
| Cold: keys after the window's first draw | 178 | 182 | +1 | 6 of 12 |
| Cold: the first frame callback's rebuild, its length | 38 (22–70) | 6 (2–19) | −33 | 12 of 12 |
| Cold: the first 15 rebuilds, their length | 70 | 39 | −28 | 12 of 12 |

* **The main thread** no longer scans. On main it scanned for 54 ms (31 to 85) on fresh starts and
  30 (16 to 55) on cold ones. The first frame callback's rebuild is shorter by about that much,
  in 16 of 18 fresh pairs and all 12 cold ones. It does not start sooner: 20 ms later on fresh
  starts and 13 sooner on cold ones, at the median, both within noise.
* **The keys** came no later. The two rounds disagreed on fresh starts, 31 ms later over 8 pairs
  and 111 sooner over 10, and pooled they are 28 ms sooner in 12 of 18, which a sign test cannot
  tell from noise (p 0.24). Two of the change's fresh starts in the first round drew their window
  late, 1,232 and 973 ms, before the scan could start. Counted from the first draw, fresh keys
  came 122 ms sooner, in 13 of 18 (p 0.10). Cold keys were 12 ms sooner in 8 of 12 (p 0.39), and
  4 warm pairs were unchanged.
* **The scan** now takes longer, 97 ms (44 to 178) fresh and 51 (24 to 229) cold, sharing four
  CPUs with the rest of the start. It starts 1,019 ms after the show request on fresh starts,
  usually around when the keys appear, and 255 on cold ones.

**A panel opened during the scan** was checked with a third build, whose background scan was held
for 4 s. On a fresh process the emoji panel was opened 582 ms after the scan started. Its read
waited 3,462 ms, until the scan finished, and got all 3,772 emojis. Opened again on the same
root, it read the kept answer in 13 µs. The other path, a panel that needs an answer whose scan
has not started, runs the scan itself; `ScanMemoTest` covers both, and that only one scan runs.

## The list's load

The main thread's untraced 25 to 45 ms after the window's first draw
([render-first-frame](render-first-frame.md#what-is-left)) was mostly the list's load. A temporary
debug build of main traced every main-looper message as a section named by its class names only,
with markers at the root's attach and first draw, the frame callbacks and the load's steps. Over
13 starts on emulator-5558, 8 fresh and 5 cold, `EmojiSource` loaded `root.txt` on the main thread
in every one: launched in the root's scope at the attach, it waited behind the first traversal and
ran just after the frame that first drew the window. It took 10.5 to 49.5 ms on fresh starts,
median 30.5, and 12.7 to 27.7 on cold ones, median 14.8: the Rust parse 10.8 to 17.1, making the
3,772 `Emoji` objects 3.2 to 13.5, and the asset read under 1. The keyboard's next frame then
started 18 to 33 ms late. The rest of that window was the system's `restartInput`, 9 to 15 ms in 3
of the 13 starts; up to four of the root's watchers starting, 0.5 to 3 ms each; and 3 to 15 ms in
pieces under 5.5 ms that no section covered.

Like the scan, only the open panel needs the list. It is now read and parsed on
`Dispatchers.Default` once the window has drawn its first frame, kept for the process in a
`ScanMemo` of one, and the scan starts when it is done. A panel that opens before then waits for
it, or reads it itself if it has not started. The suggestions read their own language's list on a
background thread already, so they share none of this. The old Compose view, behind the renderer
prototype setting, still loads the list through `EmojiData.get`'s own cache, so a process that
switched views would parse it once for each.

Loading it from the attach, which was built first, was measured and not kept. The parse then
shared the four CPUs with the attach and the first traversal: over 10 fresh and 6 cold pairs the
window's first draw came 51 and 25 ms later at the median, and the keys 30 and 37 ms later, sooner
in 4 of 10 and 2 of 6.

Loading it after the first draw was alternated with the scan's change alone on emulator-5558, as
above, in two rounds. Medians over 20 fresh pairs and 12 cold, in ms:

| | Scan alone | With the list | Pairs, with − without | With the list sooner or shorter |
|---|---|---|---|---|
| Fresh: keys on screen | 1,087 (886–1,991) | 972 (802–1,803) | −67 | 14 of 20 |
| Fresh: keys after the window's first draw | 289 | 276 | +12 | 9 of 20 |
| Fresh: the first frame callback after the first draw | 191 | 158 | −33 | 15 of 20 |
| Fresh: the first 15 rebuilds, their length | 110 | 131 | +8 | 9 of 20 |
| Cold: keys on screen | 335 (239–993) | 282 (242–411) | −11 | 8 of 12 |
| Cold: keys after the window's first draw | 200 | 189 | −10 | 9 of 12 |
| Cold: the first frame callback after the first draw | 148 | 115 | −46 | 10 of 12 |
| Cold: the first 15 rebuilds, their length | 42 | 41 | +12 | 5 of 12 |

* **The main thread** no longer loads the list, which took it 41 ms (25 to 73) on fresh starts and
  27 (14 to 44) on cold ones in the build without the change. The keyboard's first frame callback
  after the window's first draw came 33 ms sooner on fresh starts and 46 on cold ones (sign test
  p 0.04 for each).
* **The keys** came no later. On fresh starts they were 67 ms sooner in 14 of 20 (p 0.12), but the
  window's first draw, which the change does not touch, was itself 95 ms sooner there at the
  median; counted from it they were 12 ms later, in 11 of 20 (p 0.82). Cold keys were 11 ms
  sooner, in 8 of 12, and 10 sooner counted from the first draw, in 9 of 12 (p 0.15).
* **The rebuilds** were a little longer, 8 ms on fresh starts and 12 on cold ones at the median,
  shorter in 9 of 20 and 5 of 12, within noise. The parse runs beside them on a background
  thread, 71 ms (30 to 149) fresh and 27 (19 to 53) cold.

**A panel opened during the load** was checked as the scan was, with the background load held for
4 s. On a fresh process the panel opened 767 ms after the load started. Its read waited 3,266 ms
for it, then scanned on the main thread, in 20 ms, since the background scan had not started, and
got all 3,772 emojis. The next rebuild read the kept answer in 23 µs.

## What is left

* **The rest of the window after the first draw**: the system's `restartInput` in some starts,
  with this keyboard's `onStartInput` and `onStartInputView` inside it untraced, the root's
  watchers starting, and pieces under 5.5 ms. None was over 15 ms.
* **EmojiCompat on Android 15 and later** decides nothing, as above, unless the app opts in to
  updatable system fonts. Whether it should is a separate question. The scan already covers
  that case: it keys on EmojiCompat's instance and metadata version, and both checks are safe off
  the main thread.
