# The render thread's first frame

2026-12-05. Branch `fix/render-first-frame`, on 7587aed67; first measured on 7d901d201. It owes
E75: on a cold start the render thread posted its first frame 123 to 222 ms after acquiring the
surface, though drawing it takes 12 to 38 ms, and in some starts the window showed without keys
before it ([first-frame-window](first-frame-window.md#what-is-left)). The hypothesis was the
worker's own start: its renderer, fonts and buffers. It is not. The worker is ready within 3 ms and
then waits for the main thread.

1. [How it was measured](#how-it-was-measured)
2. [Where the time goes](#where-the-time-goes)
3. [Drawing at attach](#drawing-at-attach)
4. [Before and after](#before-and-after)
5. [What is left](#what-is-left)

## How it was measured

On emulator-5558 (Android 16, muted), with debug builds of 7d901d201, and the A/B again on
7587aed67 once the branch was rebased there ([Before and after](#before-and-after)). Their
temporary logs gave times only, under log tags of their own, and are not committed. They stamped
each step of the render thread (`Worker::new`, the thread's start, `Raster::shared`, the presenter,
the first wake, draw and post) and the main thread's side (the attach, the frame callback posted,
the Choreographer's frame time and the callback itself), all on the monotonic clock, so the two
line up with each other and with the system's log. Starts were recorded as in
[fresh-process-start](fresh-process-start.md): fresh (the first start after an install), cold
(after a force-stop) and warm, 6 of each. Seven more starts (5 fresh, 2 cold) were traced with
`atrace`, with trace sections in the main thread's rebuild and the keyboard's scene update, and the
scheduler's switches.

## Where the time goes

Times are from `native.attach`.

**The render thread** is not the cause:

| Step | Time |
|---|---|
| Acquire the window, configure its buffers, spawn the thread | at most 1 ms |
| The thread's start, `Raster::shared` and the presenter | at most 3 ms |
| The first frame's shaping and cold glyphs | 0.3 to 5 ms |
| Drawing it, fresh and cold medians | 14 to 25 ms |
| Posting it, fresh and cold medians | 11 to 29 ms |

Everything else is waiting. The thread sleeps until the main thread's first frame callback calls
`native.frame`. From the callback being posted to its frame's vsync took 81 to 215 ms (medians,
fresh and cold), and the callback then ran 39 to 150 ms after that vsync because the main thread
was busy. Warm, the same two took 2 to 10 and 8 to 15 ms. On fresh and cold starts the main thread
reaches that callback 130 to 390 ms after the attach.

**The main thread**, in the traced starts, in order:

1. The keyboard window's first draw: 31 to 67 ms. Of that, 30 to 55 ms allocates and uploads
   four hardware bitmaps (76 × 80 and 55 × 59 pixels). They are not ours: `ImeRootView`'s
   `dispatchDraw` takes 0.7 ms and they come after it. Their sizes fit the system's IME
   navigation-bar buttons.
2. Idle for 21 to 35 ms, until the render thread of the window's own frame wakes it.
3. 25 to 45 ms of work no trace section covers. The next frame then runs 20 to 33 ms late.
4. The first rebuild after the attach, in that frame and ahead of the keyboard's callback:
   * The emoji panel's glyph check, `EmojiSource.supported()` through `rendererPanels`: a
     `Paint.hasGlyph` or EmojiCompat check of every emoji, which also loads the emoji fonts.
     59 to 78 ms fresh, 22 to 24 ms cold, with no panel open.
   * `RendererAccessibility.refresh`: 10 to 14 ms, and 7 to 31 ms during the layout before the
     attach. It costs this only because an accessibility service is enabled on the emulator;
     without one it returns at once.
   * Theme resolution: 92 ms in one fresh start of five, otherwise under 3 ms.
5. The keyboard's callback: `native.frame` in 0.1 to 7 ms. The render thread wakes within 3 ms.

**Against the window**, in ms from the show request (medians of the 18 starts):

| | Attach | Window shown | Keys in the scene | First frame posted |
|---|---|---|---|---|
| Cold | 128 | 274 | 65 to 113 ms before the attach | 286 |
| Fresh | about 700 | about 915 | about 985 | about 1,090 |
| Warm | 60 to 80 | about 150 | before the attach | about 110 |

So on a cold start the keys are in the scene before the surface exists, and the first frame
waits only for the main thread. On a fresh start the keys come after the window, so no frame of
ours could show them sooner. The render thread's first frame then lands before or after the
window, with or without keys, depending on whether the main thread's callback beats the layouts.

## Drawing at attach

`RustKeyboardView.attachIfReady` now calls `native.frame` as soon as the render thread is started,
when the scene has keys. The frame callback that `updateScene` posts still runs, and redraws only
what changed by then. Keyboard frames carry no vsync id, so a frame drawn outside a callback
loses nothing, and nothing that animates is timed from the first frame: the glide trail is empty
after an attach, and the gif and warming phases are periodic.

Without the condition, every attach drew at once. On fresh starts that drew a scene without keys,
and it showed black until the keys came. Over 6 pairs against main, black frames went from 3 to 5
starts (median 9 to 186 ms) and the keys came at a median of 1,105 ms against 1,015. Why a keyless
frame shows black is E76.

## Before and after

Each pair installed main and the change in turn, alternating which went first, both with the same
temporary logs. Cold and warm pool two runs: the first run's build drew at every attach, which on
those starts is the same as the condition, since their keys are always in the scene by then. Fresh
pools the two runs with the condition (one pair's recording was unreadable).

| | Main | Drawn at attach | Each pair |
|---|---|---|---|
| Cold, 12 pairs: keys, median | 286 ms | 280 ms | median −3.5 ms, sooner in 6 |
| Cold: shown without keys | 5 of 12 starts, up to 116 ms | none | |
| Cold: first frame after the surface, median | 224 and 155 ms | 29 and 36 ms | |
| Warm, 12 pairs: keys, median | 154 ms | 146 ms | median −6 ms, sooner in 8 |
| Fresh, 13 pairs: keys, median (mean) | 1,076 (1,139) ms | 1,092 (1,078) ms | median −5 ms, sooner in 7 |
| Fresh: without keys, median | 129 ms | 120 ms | |
| Fresh: black | 8 of 13 starts, median 17 ms | 3 of 13, median 0 | |

The first run alone showed cold keys 76 ms sooner. The second did not, and main's own cold median
moved from 352 to 268 ms between the runs, so that difference was the runs, not the change. The
time to keys is unchanged, because a cold start's keys are on screen when the window is: what the
change removes is the gap some cold starts showed before the surface's first frame, which E74
measured at 0 to 47 ms and these runs at up to 116. On fresh starts the change draws only once the
keys are in, at the attach that resizes the surface for their headroom, and black frames there
became rarer.

**Again on 7587aed67**, with main's side built from it:

| | Main | Drawn at attach | Each pair |
|---|---|---|---|
| Cold, 6 pairs: keys, median | 270 ms | 272 ms | median −20 ms, sooner in 4 |
| Cold: shown without keys | 2 of 6 starts, up to 54 ms | none | |
| Cold: attach to the first frame posted, median | 127 ms | 28 ms | |
| Warm, 6 pairs: keys, median | 140 ms | 138 ms | median −5 ms, sooner in 3 |
| Fresh, 12 pairs: keys, median (mean) | 1,035 (1,034) ms | 1,046 (1,063) ms | median +35 ms, sooner in 4 |
| Fresh: black | 2 of 12 starts, up to 84 ms | 5 of 12, up to 243 ms | |

Fresh starts came out later and black more often, and neither is the change. The two builds
differ only at an attach whose scene has keys. In 17 of the 24 fresh starts the keys came after
the attach, and until they came both builds ran the same code, so their time to keys follows when
the layouts arrived. Whether a start showed black follows whether the selected theme reached the
root before its first rebuild (E76): every black start, on either side, is one where it did not,
3 of main's 12 starts and 7 of the change's. Both are settled before the attach. Where the keys
were in the scene at the attach, main showed the window without keys for 55 to 162 ms in all 4
such starts, and the change in none of its 3.

What the change trades there: if the layouts reach the root before the selected theme does, the
keys it draws at the attach are in the base theme, dark, until the next rebuild applies the
selected one. That happened in 1 of those 3 starts, for about 100 ms, and in 3 of the 21 fresh
starts on 7d901d201. Main shows the dark window without keys there instead. The sampler counts
those frames as keys.

## What is left

* **E76**, closed by [keyless-black](keyless-black.md). The black was the base theme, painted by
  the window's backdrop before the selected theme reached the root; the keys drawn in the base
  theme, above, were the same late theme. With its fix the condition above was measured again
  and stays.
* **The emoji glyph check**, 22 to 78 ms of the main thread at every fresh and cold start with
  no panel open, now runs on a background thread after the window's first draw, and only the
  open panel reads it ([emoji-scan](emoji-scan.md)).
* **The main thread's untraced 25 to 45 ms** after the window's first draw was mostly the emoji
  panel's list, read and parsed there at every fresh and cold start, 10 to 50 ms. It now loads on
  a background thread after the first draw, and the keyboard's first frame callback after that
  draw comes 33 to 46 ms sooner at the median
  ([emoji-scan](emoji-scan.md#the-lists-load)). What is left there is under 15 ms each.
