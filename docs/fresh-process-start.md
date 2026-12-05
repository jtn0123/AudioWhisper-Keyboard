# The keyboard's first frame when its process starts at the focus

2026-12-05. Branch `fix/first-frame-window`, from 0359d8c34. It owes E73: after the keyboard is
reinstalled or updated, Android starts its service only when input next starts. On that path the
first frame posted has no keys, and the window shows the smartbar over a plain key area until
they come. This page gives the cause, written before any fix, and what a fix needs. No fix is
committed: none is contained (see [what a fix needs](#what-a-fix-needs)).

1. [Method](#method)
2. [Where the time goes](#where-the-time-goes)
3. [When the layouts arrive](#when-the-layouts-arrive)
4. [The cause](#the-cause)
5. [What a fix needs](#what-a-fix-needs)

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
