# The window's first frame and the surface's

2026-12-05. Branch `fix/first-frame-window`, from 0359d8c34, after
[cold-start-blank](cold-start-blank.md). It owed E74: in 2 of 5 cold starts the keyboard's window
showed its backdrop for one or two frames before the surface's first frame, which holds the keys.
The decision was to try tying the window's first frame to the surface's, and to keep it only if
it hid more than it cost and showed no empty or black frame. It cost more, so it is not committed.

1. [How the window would wait](#how-the-window-would-wait)
2. [Before and after](#before-and-after)
3. [The same build, with the wait on and off](#the-same-build-with-the-wait-on-and-off)
4. [Why it costs more than it hides](#why-it-costs-more-than-it-hides)
5. [The bound](#the-bound)
6. [The settings screen](#the-settings-screen)
7. [What is left](#what-is-left)

## How the window would wait

A SurfaceView asks its holder's callbacks to redraw when its surface is made or resized. With
`SurfaceHolder.Callback2.surfaceRedrawNeededAsync` the window holds back the frame it has drawn
until the callback's `drawingFinished` runs, then shows its own frame and the surface's together.
Gboard needs none of this: its keys are views, drawn in the window's own frame.

The change tried:

* **Rust decided.** A pure rule (`render_redraw.rs`) answered a redraw when the render thread had
  posted a frame in the buffers attached last, or a later attach's. It also answered when the
  thread held a scene its buffers did not fit, since the resize that fits them waits for the
  window's own frame, and when the thread ended on an error, since no frame would come. A frame
  drawn in older buffers did not answer.
* **Kotlin let the window go.** Rust wrote an eventfd. The main looper listened on a duplicate and
  ran `drawingFinished` on the main thread. Every path that would leave the window waiting also
  ran it: detach, release and `surfaceDestroyed` before any frame, a replaced or dead worker, a
  held scene, no snapshot yet.
* **A bound.** The wait ended 100 ms after the window's own frame was committed, or 1 s after the
  request if that was never reported. Without one, a path that never answered would leave the
  window to the system's sync timeout, about 5 s.

It had 10 host tests, each reasoned from the rule. A mutation script with 8 cases caught all 8,
and the restored source passed.

## Before and after

On emulator-5558 by the method of [cold-start-blank](cold-start-blank.md#before): the process
force-stopped, the keyboard selected again and the probe's field focused, recorded at about 55
frames a second. "Shown" is from the show request to the first video frame with the window in it.
It is measured from the system's IME tracker: its show request, and its "shown" at the end of the
slide-in, matched to the frame where the slide-in stops. That gives a constant offset, so only
differences mean anything.

| | Before (0359d8c34) | After (the wait) |
|---|---|---|
| Window shown, 5 cold | 312, 331, 295, 317, 312 ms | 336, 324, 329, 323, 330 ms |
| Keys shown, 5 cold | 312, 351, 295, 356, 359 ms | 336, 324, 329, 323, 330 ms |
| Empty, 5 cold | 0, 20, 0, 39, 47 ms | 0 in all |
| Black | 0 in all | 0 in all |
| Warm: shown, keys | 140, 140 ms | 186, 186 ms |

Each redraw in the after set was answered by a posted frame. The waits ran 72 to 80 ms after the
window's own frame, except one that reached the 100 ms bound; that start's frame came 121 ms
after. The warm start waited 15 ms.

The two sets were recorded about fifteen minutes apart, under other jobs' builds. The surface's
first frame came 68 ms sooner after the request in the after set than in the before set, which
the change cannot explain. So the two sets do not measure the change alone.

## The same build, with the wait on and off

A temporary build, never committed, could turn the wait off by a log tag and lengthen the bound
to 400 ms by another. Starts alternated, wait on then off, then off then on, so both saw the same
conditions: 8 cold pairs and 2 warm.

| | Wait on | Wait off |
|---|---|---|
| Shown, keys with it, 8 cold | 329, 308, 327, 315, 354, 317, 323, 318 ms (mean 324) | 281, 303, 262, 264, 260, 255, 247, 245 ms (mean 265) |
| Later by, each pair | 48, 5, 65, 51, 94, 62, 76, 73 ms (mean 59) | |
| Empty or black, 8 cold | none | none |
| Shown, 2 warm | 145, 165 ms | 146, 131 ms |
| Surface's first frame posted, mean | 272 ms | 268 ms |

The wait ran 71 to 85 ms after the window's own frame. The surface's first frame came no sooner
and no later with it, so the 59 ms is the wait's own cost. Without the wait these 8 starts showed
no empty frame at all; the gap it would hide was 0 to 47 ms on the base build. By the rule set
for it, the wait is not kept.

## Why it costs more than it hides

On a cold start the window's own frame is ready 71 to 85 ms before the surface's first frame.
Without the wait, Android uses that time: the window reports its draw and the system starts the
slide-in. The surface's frame usually arrives as the window comes into view, so most starts show
no empty frame. With the wait, all of that starts
only when the surface's frame is posted, and the keys come into view about 60 ms later.

## The bound

With Rust's answers ignored, a temporary build's wait ended at the bound, exactly 100 ms after
the window's frame, and the window showed with its keys. But at 100 ms the bound also cut one
normal start short of 121, so on this emulator it would need about 200 ms.

## The settings screen

It does not get the wait. The wait costs the keyboard more than it hides. The settings screen
also presents its frames through a SurfaceControl presenter (its timeline), not the SurfaceView's
own queue, so a wait on the SurfaceView's redraw would not cover them.

## What is left

**The render thread's first frame.** What would close the gap without holding the window back is
a sooner first frame. On a cold start the render thread posts it 123 to 222 ms after acquiring
the surface, but drawing it takes 12 to 38 ms. [render-first-frame](render-first-frame.md) found
where the rest goes (E75): not the worker's start, which takes at most 3 ms, but the wait for the
main thread's first frame callback. The keyboard now draws at the attach when the scene has keys.

**The phone.** All of this ran on the emulator. P46 owes the cold starts on the S24 Ultra at
120 Hz.
