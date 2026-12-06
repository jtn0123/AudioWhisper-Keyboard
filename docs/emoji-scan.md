# The emoji glyph scan, off the main thread

2026-12-05. Branch `perf/emoji-scan-off-main`. The emoji panel's glyph scan ran on the main thread
in the root's rebuilds at every fresh and cold start, with no panel open
([render-first-frame](render-first-frame.md#what-is-left)). It now runs on a background thread
after the window's first frame, and only the open panel reads it.

1. [What it was](#what-it-was)
2. [Whether it may leave the main thread](#whether-it-may-leave-the-main-thread)
3. [The change](#the-change)
4. [Before and after](#before-and-after)
5. [What is left](#what-is-left)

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
  before, finds its answer done. The loaded list is kept for the process too, so a new root's
  panel starts with it rather than empty.
* **It runs on `Dispatchers.Default`** once the window has drawn its first frame (the root's
  first pre-draw, then a post, so after that traversal) and the list has loaded, whichever comes
  last, and again whenever a rebuild finds a new key.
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

## What is left

* **The list's load.** `EmojiData.get` reads and parses `root.txt` in the root's scope, which runs
  on the main thread, once per process. It was not measured here. It may be part of the main
  thread's untraced time after the window's first draw
  ([render-first-frame](render-first-frame.md#what-is-left)), which is measured next.
* **EmojiCompat on Android 15 and later** decides nothing, as above, unless the app opts in to
  updatable system fonts. Whether it should is a separate question. The scan already covers
  that case: it keys on EmojiCompat's instance and metadata version, and both checks are safe off
  the main thread.
