# The keyboard's first frame when its process starts at the focus

2026-12-05. Branch `fix/first-frame-window`, from 0359d8c34. It owes E73: after the keyboard is
reinstalled or updated, Android starts its service only when input next starts. On that path the
first frame posted has no keys, and the window shows the smartbar over a plain key area until
they come. This page gives the cause, written before any fix, and what a fix needs (see
[what a fix needs](#what-a-fix-needs)). The fix is committed a part at a time, the fonts first
([part 3, the fonts kept](#part-3-the-fonts-kept)), then the layouts
([part 1, the layouts off the main thread](#part-1-the-layouts-off-the-main-thread)). Showing
nothing until the layouts come, bounded, was built and measured, and not kept
([part 2, measured and not kept](#part-2-measured-and-not-kept)). Parts 3 and 1 together are
measured against main at the end ([parts 3 and 1 against main](#parts-3-and-1-against-main)).

1. [Method](#method)
2. [Where the time goes](#where-the-time-goes)
3. [When the layouts arrive](#when-the-layouts-arrive)
4. [The cause](#the-cause)
5. [What a fix needs](#what-a-fix-needs)
6. [Part 3, the fonts kept](#part-3-the-fonts-kept)
7. [Part 1, the layouts off the main thread](#part-1-the-layouts-off-the-main-thread)
8. [Part 2, measured and not kept](#part-2-measured-and-not-kept)
9. [Parts 3 and 1 against main](#parts-3-and-1-against-main)

## Method

A temporary build, never committed, logged fixed words at each step of the start: the
application's and the service's creation, the keyboard manager made, input started, the root
view attached, the fonts asked for, the keyboard's view made, the extension index read, the
layouts reaching the keyboard manager, each keyboard it computed (by key count), and each
snapshot the view was given. The render log adds the surface acquired and the first frame posted.

On emulator-5558, four starts. Before each, the build was installed again, the keyboard selected
with `ime set`, and the probe's field shown with its TEXT button, which restarts input. The
process then started at the press, as in [cold-start-blank](cold-start-blank.md#what-is-left).
One cold start, recorded with the stop and `ime set` of E72's method, is the comparison. Times
are from the device's log.

## Where the time goes

From the process's start to the surface's acquiring (ms):

| | 1 | 2 | 3 | 4 |
|---|---|---|---|---|
| Process start to the application's creation | 211 | 172 | 215 | 170 |
| Then to the service's creation | 105 | 151 | 92 | 99 |
| Then to input starting | 256 | 260 | 180 | 216 |
| Then to the root view attached, in the window's first traversal | — | 26 | 11 | 58 |
| Then to the keyboard's view made | — | 697 | 906 | 696 |
| of which waiting for the fonts | — | 694 | 901 | 691 |
| Then to the surface acquired | — | 68 | 79 | 72 |
| **Process start to the surface acquired** | **1582** | **1374** | **1483** | **1311** |

The first start ran before the root view and font lines were added; its first snapshot came
939 ms after input started.

The keyboard manager was made 152, 252, 124 and 137 ms after the application's creation, in the
service's `onCreate` as E72 left it.

**The fonts.** `RendererFonts.system` asks the platform for every script's faces: it builds each
script's character set with ICU and shapes a sample of it twice. The application starts it on a
background thread as it is created. On these starts it took 1,059 to 1,178 ms. The keyboard's view
needs it to make its renderer, so the main thread, attaching the root view in the window's first
traversal, waited 691 to 901 ms for it. The source's note expects about 50 ms. On the cold start
it took 742 ms, but there it finished 3.6 s before the root view was attached.

## When the layouts arrive

The layouts come from the keyboard extensions, which the extension index reads from the assets
on an IO thread. They reach the keyboard manager in two hops through the main thread:
`LiveData.postValue` from the index to `KeyboardManagerResources`, which parses them, then
`anyChanged.postValue` to the keyboard manager, which computes the keyboard again.

From the application's creation (ms):

| | 1 | 2 | 3 | 4 | Cold |
|---|---|---|---|---|---|
| Keyboard extensions read | — | 507 | 519 | 599 | 485 |
| Root view attached | — | 437 | 283 | 373 | 4321 |
| Layouts reach the keyboard manager | 1433 | 1263 | 1337 | 1183 | 486 |
| Surface acquired | 1371 | 1202 | 1268 | 1141 | 4431 |
| First frame posted, no keys | 1493 | 1326 | 1390 | 1233 | (keys) |
| Keyboard with keys computed | 1491 | 1338 | 1401 | 1233 | 502 |
| Window shown without keys (video) | 105 | 100 | 105 | 38 | 0 |

Until the layouts arrived the keyboard manager computed 15 keyboards with none. Every
flow it watches gives a first value, and each one computes the keyboard again.

On the cold start the layouts reached the keyboard manager 1 ms after they were read. On the
fresh starts they waited 584 to 818 ms: the main thread was inside the window's first traversal,
waiting for the fonts. The traversal then went on to make the surface and attach the render
thread, still without keys, before the main thread got to the posted layouts.

## The cause

On this path input starts about 300 ms after the process. The keyboard's first snapshot is taken
when the root view is attached, in the window's first traversal, and nothing makes it wait for
the layouts. They are read off the main thread in about half a second, but reach the keyboard
manager only through the main thread. That thread is waiting for the fonts inside the same
traversal, and then finishes the traversal first. So the first snapshot has no keys, the
surface's first frame is drawn without them, and the keys follow 92 to 136 ms after the surface
is acquired.

The fonts are not why the keys are missing. In every start the root view was attached before
the keyboard extensions had been read (283 to 437 ms against 507 to 599). With instant fonts the
first frame would come sooner and still have no keys, for longer. The fonts are most of the
1.3 to 1.6 s.

## What a fix needs

Three parts. None is contained on its own:

1. **The layouts reach the keyboard manager off the main thread.** The extension index would also
   publish its list to a thread-safe flow. `KeyboardManagerResources` would parse it there and
   keep the layouts and popup mappings in a `StateFlow` that `RustKeyGraphs` reads. The keyboard
   manager would compute the keyboard again from that flow. The LiveData stay for the settings
   screen. That is about four files. Alone, it gives the first frame its keys only while the
   fonts take longer than the index, as they do on this emulator now.
2. **The first snapshot waits for the layouts, whichever comes first, without blocking the main
   thread.** This is a choice of what the window shows meanwhile:
   - *Nothing.* `onEvaluateInputViewShown` returns false until the keyboard has its layouts, then
     `updateInputViewShown` shows it.
   - *Its own frame, held.* The surface's redraw wait of
     [first-frame-window](first-frame-window.md), which on a cold start cost 59 ms to hide up to
     47.
   - *The empty frames, accepted.* This path follows only a reinstall or an update.
3. **The fonts are asked for faster.** The answer could be kept in the app's files, keyed by the
   system's font set: an update keeps it, a first install does not. Or the enabled subtypes'
   scripts could be asked for first. Either makes this path show the keyboard about 0.7 to 0.9 s
   sooner, but without 1 and 2, with no keys for longer.

Part 1 depends on the fonts staying slow, part 2 is a choice of what the window shows, and part 3
changes when it shows. E73 stays owed until that choice is made, then the fix, then five such
starts recorded again.

## Part 3, the fonts kept

**What changed.** `RendererFonts.load` still runs off the main thread as the application is
created. It now keeps the platform's answer in a file, `no_backup/renderer-fonts`, in the app's
device-protected storage. Direct boot can read that, and it is not backed up. A process that finds
an answer kept for the device's font set uses it and asks the platform nothing.

Otherwise it asks a script at a time:

1. Latin first.
2. Once the settings are loaded, the enabled subtypes' scripts.
3. Then the rest.

A keyboard made before the whole answer waits only for its subtypes' scripts. It is given the rest
when they come, and its render thread draws what it last showed again with them. The whole answer
is then kept.

The file's format and the key rule are Rust, tested on the host (`render::font_cache`). Kotlin only
lists the fonts and asks Android. The file holds the key and, for each face, its script code,
collection index and path. Nothing else.

**The key** must change whenever the answer could, so it is made of everything the answer depends
on:

- **The build's fingerprint.** An OTA changes it, and with it `fonts.xml`'s fallback order and
  the system's fonts.
- **The ICU and Unicode versions.** Each script's sample is drawn from them, and an update of the
  i18n module can change them without an OTA.
- **The default locales.** They choose among a CJK collection's faces.
- **The question itself.** That is the weights it shapes at, its sample size and its revision
  (`PROBE`), which changes with any change to how it asks.
- **Every font the platform lists.** That is each one's path, face index, size and modification
  time in nanoseconds. Android 12's updatable fonts install an updated font as a new file, and a
  file replaced in place keeps its path but not its size and time.

The inputs are hashed with their lengths, and the fonts in sorted order, so the listing's order
does not matter. The app's version is left out on purpose. E73's path follows an update, and an
update that changes how the question is asked bumps `PROBE`. The device check
(`RendererFontsDevice`) compares the answer a process got, kept or asked a script at a time, with
the platform's asked all at once. So a change that forgot the bump fails there.

The key would miss only a font file rewritten in place to its old size and modification time.
The platform's own updates never do that.

**Validated on read.** The file is used only when:

- every line is well formed;
- its version and key are this font set's;
- every face is in a file the platform lists now;
- it ends where it says.

A file over 1 MiB is not read. A refused or missing file means the platform is asked again, and
the new answer replaces the file. The file is written beside its place and renamed into it.

**Measured.** Two temporary builds, never committed, logged fixed words with times:

- **A** is the commit before this change, which records E73's cause.
- **B** is this change.

They were installed and recorded alternately on emulator-5558 by E72's method. The host was loaded
by other work throughout, at load averages of 6 to 9.

**Fresh starts.** There were five of each kind: A; B with an answer kept; and B with the kept file
deleted after the install, so it had to ask. Times are from the process's start. On this path the
process starts at the focus, and the system's show request is no fixed point: on some starts it
came after the first traversal, on others during it. Times are in ms:

| | A | B, kept | B, asked |
|---|---|---|---|
| Keys visible | 1,347–1,598 (mean 1,489) | 1,054–1,281 (1,183) | 1,165–1,286 (1,216) |
| Main thread's wait for the fonts | 493–839 | 0–76 | 0–93 |
| Window shown without keys | 0–114 | 184–327 | 223–366 |
| of which black | 0 (no start) | 34 (1 of 5) | 43–126 (3 of 5) |
| Answer ready, wall (CPU) | 793–1,110 (378–563) | 165–330 (44–78) | 807–1,882 (277–690) |

In B, asking, the first keyboard was made with 1 to 13 faces: those of the scripts probed before
the settings were loaded. It was given all 139 between 0.8 and 1.9 s. Every start ended with the
same 139 faces.

**Cold and warm starts.** There were 10 cold and 3 warm pairs, B with its answer kept. Times are
from the system's show request, in ms:

| | A | B |
|---|---|---|
| Cold, keys visible | 245–678 (median 283) | 228–937 (median 269) |
| Cold, window shown without keys | 0–137 | 0–138 |
| Warm, keys visible | 148–1,422 (median 169) | 136–169 (median 161) |
| Black | 0 | 0 |
| Main thread's wait for the fonts | 0 | 0 |
| Answer ready at the process's start, wall (CPU) | 632–1,301 (398–960) | 96–260 (57–189) |

On these paths the fonts were in long before the keyboard was shown, as before, and nothing else
changed. Each column's slowest starts, A's cold 678 and warm 1,422 and B's cold 937, are the
render thread's first frame posting 0.4 to 0.8 s after the keys were computed.

Before, the probe took 0.6 to 1.3 s of a just-started process, 0.4 to 1.0 s of it CPU. Now
reading the kept answer takes 0.1 to 0.33 s, 0.04 to 0.19 s of it CPU. That includes listing the
platform's fonts for the key.

**What it leaves.** As [what a fix needs](#what-a-fix-needs) said, the keys come about 0.3 s
sooner on this path, but nothing brings the layouts sooner. So the window shows the smartbar over
a plain key area for longer: 184 to 366 ms, against 0 to 114. On four of the ten B starts it also
showed black for 34 to 126 ms. By the timing, that is the surface's area before the render
thread's first frame. The window's own frame now comes up to about 110 ms before that frame,
where A's wait for the fonts had held it back. Parts 1 and 2 come next.

## Part 1, the layouts off the main thread

**What changed.** Each extension index now also publishes its list to a `StateFlow`, set before
the `LiveData` posts it. `KeyboardManagerResources` parses the keyboard extensions from that flow
on the keyboard manager's own threads, into one `StateFlow` of everything they give the keyboard
(`KeyboardResources`). The keyboard manager computes the keyboard again from it, and
`RustKeyGraphs`, `LayoutManager`, the subtype manager's currency sets, the editor's composers and
the punctuation rules read it. The `LiveData` stay, posted from the same parse, for the settings
screen. Nothing on the way from the assets to the keyboard waits for the main thread now.

`KeyboardResourcesTest` parses the bundled extensions on a thread standing in for the keyboard
manager's. The host has no main thread to post to, so the old path could not deliver them there
at all.

**Measured.** As for part 3, with two temporary builds alternated on emulator-5558:

- **A** is part 3.
- **B** is part 3 and this change.

Both had the fonts' answer kept. The host was loaded by other work, at load averages of 6 to 9.

**Fresh starts.** There were five of each. Times are from the process's start, in ms:

| | A | B |
|---|---|---|
| Keys visible | 1,154–1,394 (mean 1,229) | 1,021–1,218 (mean 1,102) |
| Layouts reach the keyboard (its first snapshot with keys) | 804–1,267 (mean 1,068) | 649–1,013 (mean 860) |
| Window shown without keys | 114–442 (mean 256) | 55–257 (mean 153) |
| of which black | 152 (1 of 5) | 68 (1 of 5) |
| Main thread's wait for the fonts | 0–82 | 0–85 |

The layouts reach the keyboard about 0.2 s sooner, no longer waiting for the window's first
traversal to end. They came 186 to 583 ms after the system's show request.

**Cold and warm starts.** There were 14 cold and 8 warm pairs. Times are from the show request,
in ms:

| | A | B |
|---|---|---|
| Cold, keys visible | 241–329 (median 250) | 242–345 (median 256) |
| Cold, window shown without keys | 45 (1 of 14) | 17 and 22 (2 of 14) |
| Warm, keys visible | 123–168 (median 144) | 134–198 (median 158) |
| Black | 0 | 0 |

On these paths the layouts were in long before the show, and this change does nothing there. The
first two warm pairs were 19 and 71 ms slower in B. The six recorded after them to check were 150
against 153 ms on average, three of them faster in B, so this is taken to be noise.

**What it leaves.** The keys come about 0.13 s sooner on this path, and the window shows without
them for about 0.1 s less. But the root view is still attached before the extensions are read, so
the first frame still has no keys. Part 2 was to hide the keyboard until they came; it was
measured and not kept.

## Part 2, measured and not kept

**What was tried.** Two versions, both bounded and neither blocking the main thread.

- *Declined, then asked again.* `onShowInputRequested` declined Android's request to show the
  keyboard until a keyboard computed with the layouts was active, then the service asked to be
  shown with `requestShowSelf`. On Android 16 the keyboard never showed. There the app reports
  the input method as requested visible, and the system then asks it to show. After a decline
  the app still counts it as requested visible, so the second request is cancelled in the app's
  own process, at ImeTracker's `PHASE_CLIENT_REPORT_REQUESTED_VISIBLE_TYPES`, with nothing new to
  report, while the system says it is shown (`mInputShown=true`). A declined request is not sent
  again, so this cannot work there.
- *Accepted, input view hidden.* The request was accepted, so the window showed, but
  `onEvaluateInputViewShown` returned false, keeping the input view hidden, until such a
  keyboard was active or 1,200 ms had passed since the first request. 1,200 ms is twice the
  slowest arrival part 1 measured (583 ms), rounded up; the rule was in Rust. Then the service
  had Android evaluate the input view again (`updateInputViewShown`). It applied to both
  renderers. When the layouts were already in, it returned at once and changed nothing.

**Measured.** As for part 1, two builds alternated on emulator-5558:

- **A** is parts 3 and 1.
- **B** is A and the second version.

The host was loaded by other work, at load averages of 9 to 20. One fresh start of B ran about
2.4 times slower throughout, at the highest load, and its recording could not be read; it is left
out.

**Fresh starts.** There were eight of A and seven of B. B held the input view in six, for 196 to
262 ms. Times are from the process's start, in ms:

| | A | B |
|---|---|---|
| Keys visible | 919–1,190 (median 1,080) | 1,017–1,550 (median 1,090) |
| Layouts reach the keyboard | 836–1,059 | 668–839, and 1,074 once |
| From then to the render thread's first frame | 80–138 | 368–461, and 579 once |
| Window shown without keys | 109–260 (mean 174) | 106–224 (mean 163) |
| of which black | 54–140 (5 of 8) | 54 (1 of 7, the start not held) |
| Slide-in | 162–242 | 0–33 when held |

Against the A start recorded next to it, B's keys came +31, −143, +215, −4, +65, +171 and +360 ms
later: +99 ms on average, or +56 ms without the first pair, which was recorded on its own.

**Cold and warm starts.** There were five cold pairs and one warm. B never held the input view.
Cold, the keys came in 260 to 300 ms in A (median 289) and 255 to 274 in B (median 262); warm,
146 and 137 ms.

**Why it lost.** While it is held, the input view does not exist. Its creation, the surface's
acquisition and the render thread's first frame all start only once the layouts are in, where
in A they overlap the wait for them. The layouts came about 0.2 s sooner in B, with the main
thread idle meanwhile, which paid back most of that but not all. Nor did it shorten the window
shown without keys. That gap is now the render thread's first frame landing after the window's
own (E75), not the layouts. It removed most black frames, but also the slide-in. So fresh starts
paid 50 to 100 ms and their slide-in for no shorter keyless window. The decision is in
[decisions](decisions.md#part-2-of-e73-measured-and-not-kept-2026-12-05).

## Parts 3 and 1 against main

**Measured.** As for part 2, two builds alternated on emulator-5558, with the same logging
added to both:

- **A** is main, at ccb3abb70.
- **B** is this branch rebased on it: parts 3 and 1, without part 2.

B had the fonts' answer kept, as after an update; A keeps none. The host was loaded by other work,
at load averages of 3 to 8.

**Fresh starts.** There were six of each. Times are from the process's start, in ms:

| | A | B |
|---|---|---|
| Keys visible | 1,423–1,718 (median 1,476) | 913–1,030 (median 968) |
| Main thread's wait for the fonts | 650–786 | 0–138, and 0 in 4 of 6 |
| Layouts reach the keyboard (its first snapshot with keys) | 1,404–1,682 (median 1,446) | 580–947 (median 920) |
| Window shown without keys | 27–86 (mean 52) | 17–183 (mean 88) |
| of which black | none | 20–52 (3 of 6) |

The keys come about half a second sooner. On main the window showed late, once its main thread
had the fonts, by when the layouts were nearly in, so it was without keys only briefly. Now it
shows well before them, and its surface's first frame comes 80 to 140 ms after them (as measured
for part 2). Shortening that is E75.

**Cold and warm starts.** There were 19 cold and 16 warm pairs. Times are from the show request,
in ms:

| | A | B |
|---|---|---|
| Cold, keys visible | 219–387 (median 264) | 217–484 (median 246) |
| Cold, window shown without keys | 20–52 (3 of 19) | 17–108 (4 of 19) |
| Warm, keys visible | 109–260 (median 128) | 121–284 (median 130) |
| Black | 0 | 0 |

Against the A start recorded next to it, a cold start of B was 12 ms faster on average (median
2 ms). A warm one was 5 ms slower on average (median 8 ms), slower in 11 of 16, within the noise
(standard error 4 ms). The surface's first frame came at the same median, 91 ms after the
request, in both, so the keyboard's own part of a warm start is unchanged.
