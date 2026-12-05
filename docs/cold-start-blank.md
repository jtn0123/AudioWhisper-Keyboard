# The keyboard's first frames after a cold start

2026-12-05. Branch `fix/cold-start-blank`, from fa794a0ce, the
[second settings branch](settings-owed-2.md). It owes E72: after the keyboard's process is
stopped and a field is focused, the keyboard window slides in with no keys, sometimes black.

1. [Why the window slides in empty](#why-the-window-slides-in-empty)
2. [A frame its buffers do not fit waits for them](#a-frame-its-buffers-do-not-fit-waits-for-them)
3. [The layouts are read when the service starts](#the-layouts-are-read-when-the-service-starts)
4. [The theme is loaded when the service starts](#the-theme-is-loaded-when-the-service-starts)
5. [Warm starts](#warm-starts)
6. [The settings screen](#the-settings-screen)
7. [Gboard](#gboard)
8. [Before and after](#before-and-after)
9. [What is left](#what-is-left)

## Why the window slides in empty

On emulator-5558 (Android 16, muted), with a debug build of fa794a0ce and the Rust renderer. Its
temporary logs gave sizes, counts and times only, under a log tag of their own, and are not
committed. Each start was recorded the way E38 was ([settings-owed-2](settings-owed-2.md#emulator-checks)):
the keyboard's process force-stopped, the keyboard selected again with `ime set`, then the probe
app's field focused while the screen was recorded at about 55 frames a second. A script, not
committed, reduced each frame of the keyboard's band to one of five states: the app; the window's
top edge alone, too little of it to tell whether it has keys; an empty window; a black window; or
keys. A frame has keys when there are key rows below its smartbar; the smartbar over a plain key
area is empty. A first version of the script counted the smartbar as keys when it slid through
the key rows, and the window's top edge as empty. Every recording here was read again with the
script as it now is; this section's numbers did not change.

### Which size is wrong

At the first post of every cold start:

| | Size | Where it comes from |
|---|---|---|
| Buffers | 1080 × 712 | `Worker::new` (`render_window.rs`) sets them from the scene when the view attaches, `setBuffersGeometry(scene.width, scene.buffer_height())`. The scene has no keys yet, so no headroom. |
| Scene | 1080 × 895 | The same 712 rows and 183 rows of headroom above them, which `popup_scene::headroom` keeps for the QWERTY top row's popups once the keys are in the scene. |
| View | 1080 × 712 | The keyboard's height. Its surface is 712 rows tall too: `onLayout` sized it with the headroom it had then, 0. |

The scene is what changed: it grew by its headroom when the keys came. The buffers and the surface
were right for the scene they were made for. `Window::post` found the locked buffer 712 rows tall
and the scene 895, copied nothing, and returned false; the render thread logged `post_error` and
ended. All five cold starts below logged exactly these sizes. Posting the larger frame would not
have helped: the surface was still 712 rows tall, and its buffer queue drops a buffer of another
size.

### Why the first scene has no keys

`KeyboardManager` and `ThemeManager` are `lazy` in `FlorisApplication`, and nothing touches them
until `onCreateInputView` builds the view. Created there, the keyboard manager starts reading the
layouts out of the keyboard extensions (`KeyboardManagerResources`, off the main thread). Until
they are posted back, every keyboard it computes has no rows. So the first snapshot that
`ImeRootView.rebuild` hands the view has no keys: the smartbar over an empty key area, with no
headroom.

In the five cold starts:

* the first keyboard with rows was computed 132 to 325 ms after `onCreateInputView`;
* the rebuild that carried it to the view started 2 to 194 ms after that, and took 54 to 128 ms.
  The first rebuild, without keys, took 38 to 81 ms;
* the first surface was acquired between those two rebuilds.

### Why a second surface

When the keys come, the headroom goes from 0 to 183 rows, and `updateScene` asks for a layout.
Then:

1. the next frame submits the 895-row scene to the worker, whose buffers are 712 rows tall. It
   draws the frame, cannot post it, and ends;
2. the layout makes the surface 183 rows taller, and `surfaceChanged` detaches the worker, which
   joins its thread on the main thread. That took 25 to 48 ms, mostly waiting for the frame it
   could not post;
3. `attach` then acquires the surface again (generation 2), sets 895-row buffers, and starts a new
   render thread and renderer. Its first frame, with the keys, posted 50 to 133 ms after it was
   acquired.

In these five starts the first worker never posted a frame: the main thread was busy until the
keys came, so the first frame it was given was the 895-row one.

### Why black

The black is the backdrop, not the keyboard's surface: it also covers the navigation bar's strip,
which the keyboard's surface does not reach. `ImeRootBackdrop` paints the theme's background
colour. On a cold start, its first paints can use `ThemeInfo.DEFAULT`, the dark base theme,
because `ThemeManager` has not yet loaded the selected theme from the extensions. The selected
theme, light here, replaces it at the rebuild that carries the keys. Of the five starts, the
three with black frames painted the dark base first; the two without had the light theme by their
first paint.

### What settings-owed-2 said

It said the first frame the renderer posts holds the keys. That held in the starts recorded, but
only because the main thread was too busy to run the first worker's first frame before the keys
came. Nothing stops the keyless scene from posting when the main thread is free: with the
profiling log on, which shifts these times, the first worker posted the keyless scene first. The
window looks empty either way.

### Before

Five cold starts and one warm, on this branch's base with the temporary logs. *Empty* runs from
the first recorded frame in which the window shows to the first with keys; *black* is the part of
that time the key area is black.

| Start | Empty | Black | Surfaces |
|---|---|---|---|
| Cold 1 | 222 ms | 52 ms (3 frames) | 2 |
| Cold 2 | 218 ms | 72 ms (4 frames) | 2 |
| Cold 3 | 82 ms | 0 | 2 |
| Cold 4 | 201 ms | 0 | 2 |
| Cold 5 | 208 ms | 34 ms (2 frames) | 2 |
| Warm | 0 | 0 | 1 |

Every cold start logged `post_error` on its first surface.

## A frame its buffers do not fit waits for them

**Before.** The render thread drew every scene it was given. A scene taller than its buffers could
not be posted, so the thread logged `post_error` and ended. `surfaceChanged` then detached the
worker, joining its thread on the main thread, and attached a new one, which acquired the surface
again.

**Now.**

* The render thread draws a scene only when its buffers are the scene's size (`Sizing` in
  `render_sizing.rs`). A scene of another size is held, undrawn; a newer scene takes its place.
* `surfaceChanged` no longer detaches: it attaches again. `render::attach` finds the worker
  already drawing to that native window, as a SurfaceView keeps its surface when it is resized,
  and tells its thread the new size (`Worker::resized`). The thread makes its buffers and its CPU
  renderer that size and draws the held scene, or a newer one, whole.
* A new worker is still made for a new surface, for a worker whose thread has ended on an error,
  and for the GPU renderer (`hybrid`, in no build that ships), which cannot be resized.
* The Rust settings screen attaches on every `surfaceChanged` too, so its worker is now resized
  rather than replaced. Its frame of the new size, made in `onSizeChanged`, is held until then
  ([decisions](decisions.md#a-frame-its-buffers-do-not-fit-waits-for-them-2026-12-05)).

**Test.** `render_sizing.rs` has 6 tests:

* a cold start, replayed with the native session's own scenes. The buffers are made for the scene
  without keys. The scene with q above a, whose popups need headroom, is held. The resize draws
  it, once;
* a newer scene that comes with the resize is drawn in the held one's place;
* a scene that fits drops one held before it;
* a held scene waits for the resize that fits it;
* a scene of another width, or a shorter one, is held too;
* a resize with nothing held draws nothing.

With the old rule, every scene drawn whatever its size, five of the six fail, the cold start among
them. The thread and the view that use the rule run only on Android; the emulator's cold starts
check them.

**Mutations** (`cold-start-mutations.py`, all caught):

| Case | Fault |
|---|---|
| `drawn-at-any-size` | every scene is drawn whatever its size, the rule before |
| `resize-ignored` | a resize does not change the buffers' size |
| `held-never-drawn` | a held scene is dropped at the resize, not drawn |
| `held-before-newest` | the held scene is drawn before a newer one |
| `superseded-scene-kept` | a scene that fits does not drop the one held before it |
| `width-ignored` | only the heights are compared |

**Measured**, as [before](#before), with this change alone. The second cold start is left out: the
keyboard showed itself on the field after `ime set`, before recording began, so its slide-in was
not recorded. The sampler now checks for that and records such a start again.

| Start | Empty | Black | Surfaces | Resizes |
|---|---|---|---|---|
| Cold 1 | 0 | 0 | 1 | 1 |
| Cold 3 | 220 ms | 66 ms (4 frames) | 1 | 1 |
| Cold 4 | 149 ms | 51 ms (3 frames) | 1 | 1 |
| Cold 5 | 0 | 0 | 1 | 1 |
| Warm | 0 | 0 | 1 | 0 |

No start logged `post_error` or `resize_error`. Each cold start's first scene still had no keys, so
each resized its surface once; the window could still slide in before its keys.

## The layouts are read when the service starts

**Before.** The keyboard manager was made by the first thing to ask for it, the input view, built
in `onCreateInputView` once a field was focused. Only then did it start reading the layouts, so the
view's first keyboard had no rows (see [above](#why-the-first-scene-has-no-keys)).

**Now.** `FlorisImeService.onCreate` makes it, so the layouts are read from the moment the
service starts. On these cold starts the system started the keyboard's process, for its service,
when `ime set` bound it: at least 3.5 s before the field was focused, and 4.4 to 4.7 s before the
view's surface was acquired. By then the layouts had been read, and every cold start's first scene
had its keys. A start in which the service starts only as a field is focused is
[what is left](#what-is-left).

**Test.** None on the host: the service runs only on Android, and the app's unit tests have no
Android runtime. The emulator checks it: with A alone each cold start's first scene had no keys and
resized its surface once; with B no cold start did.

**Measured**, with A and B:

| Start | Empty | Black | Surfaces | Resizes |
|---|---|---|---|---|
| Cold 1 | 82 ms | 0 | 1 | 0 |
| Cold 2 | 190 ms | 52 ms (3 frames) | 1 | 0 |
| Cold 3 | 22 ms | 0 | 1 | 0 |
| Cold 4 | 154 ms | 73 ms (4 frames) | 1 | 0 |
| Cold 5 | 42 ms | 0 | 1 | 0 |
| Warm | 0 | 0 | 1 | 0 |

The keys no longer wait for a resize, but the window can still show before the surface's first
frame. From the surface's acquiring to its first frame took 199 to 326 ms on a cold start and 55 ms
warm. The black frames are still the backdrop's dark base theme.

## The theme is loaded when the service starts

**Before.** The theme manager, like the keyboard manager, was first made by the input view. Until it
had loaded the selected theme out of the extensions, the backdrop painted `ThemeInfo.DEFAULT`, the
dark base theme ([above](#why-black)).

**Now.** `FlorisImeService.onCreate` makes it too, after the keyboard manager, so the selected
theme is loaded before a field is focused.

**Test.** As for the layouts, none on the host. The emulator checks it by black frames.

**Measured**, with A, B and C. Two cold starts were recorded again because the keyboard showed
itself before recording began. The warm start was recorded five times ([below](#warm-starts)).

| Start | Empty | Black | Surfaces | Resizes |
|---|---|---|---|---|
| Cold 1 | 23 ms (1 frame) | 0 | 1 | 0 |
| Cold 2 | 0 | 0 | 1 | 0 |
| Cold 3 | 35 ms (2 frames) | 0 | 1 | 0 |
| Cold 4 | 0 | 0 | 1 | 0 |
| Cold 5 | 0 | 0 | 1 | 0 |
| Warm 1 to 5 | 0 | 0 | 1 | 0 |

No start was black, and none logged `post_error` or `resize_error`. The empty frames of cold 1 and
3 are the window's backdrop, before the surface's first frame; that frame held the keys in every
start. It came sooner too: 113 to 212 ms after the surface was acquired, against 199 to 326 ms
with A and B.

## Warm starts

The first warm recordings with the fixes seemed to show one empty frame where the base had none.
That was the first version of the script, counting the window's top edge as empty. So five warm
starts were recorded on the base build too (fce541caf, without the temporary logs) and all ten
read with the script as it now is. None has an empty or black frame: in each, the first frame that
shows anything below the smartbar has the keys. The surface's first frame came 30 to 51 ms after
it was acquired on the base build, and 41 to 56 ms with the fixes.

## The settings screen

The Rust settings screen attaches its worker on every `surfaceChanged` too, so it now resizes the
worker rather than replacing it. On its home screen, with our keyboard selected again after the
reinstall, the try-out field was focused, so the keyboard shrank the screen, and the keyboard was
then hidden. The settings worker was resized in place twice, to 1080 × 1430 and back to
1080 × 2205, with no new settings surface and no `post_error` or `resize_error`. Screenshots showed
the screen drawn whole at each size.

## Gboard

Gboard on the same emulator and probe field, recorded and read the same way. It binds only when
input starts afresh, so each start was shown with the probe's TEXT button, which restarts input on
the field; after a force-stop, its process started at that press. In 5 cold starts and 1 warm its
window never showed without its keys and was never black: the first frame showing anything below
its top edge had the keys. Gboard draws its keys as views, in the window's own first frame. Ours
are in a SurfaceView, whose first frame the render thread posts apart from the window's.

## Before and after

By the method of [Before](#before): the process force-stopped, the keyboard selected again, the
field focused.

| | Before | After (A, B and C) |
|---|---|---|
| Empty, 5 cold starts | 222, 218, 82, 201, 208 ms | 23, 0, 35, 0, 0 ms |
| Black, 5 cold starts | 52, 72, 0, 0, 34 ms | 0 in all |
| Surfaces per cold start | 2 | 1 |
| `post_error` | every cold start | none |
| Empty or black, warm | none in 6 | none in 5 |

Each cold start's first frame now goes to its first surface and holds the keys. What empty time is
left is the backdrop for one or two frames before that frame, in 2 of 5 starts.

## What is left

**A start in which the service starts at the focus.** In the starts above, `ime set` started the
keyboard's service seconds before the field was focused. After the keyboard is reinstalled, or
updated, Android starts it only when input next starts. Recorded as Gboard was (reinstalled,
selected with `ime set`, shown with the probe's TEXT button), five starts each:

| | Base build | After (A, B and C) |
|---|---|---|
| Empty | 14, 96, 146, 61, 155 ms | 43, 162, 67, 79, 80 ms |
| Black | 0 in all | 0 in all |
| Surfaces per start | 2 | 1 |
| Resizes per start | none | 1 |

On this path the first frame posted still has no keys: it drew in under 3 ms, where a first frame
with keys took 12 to 51 ms. The window shows it, the smartbar over a plain key area, until the
keys come. A spares the second surface; the empty time is no shorter. Not established: where the
1.4 to 1.6 s from the process's start to the surface's acquiring goes, and so when the keyboard
manager is made on this path and how long its layouts take. E73 found the cause and shortened
it ([fresh-process-start](fresh-process-start.md)).

**The backdrop before the surface's first frame.** Android can tie a window's first frame to its
SurfaceView's: with `SurfaceHolder.Callback2.surfaceRedrawNeededAsync`, the window reports its
first draw only once the surface's frame is posted. That would hold the window back by those one or
two frames, which this branch was told not to do to hide the gap. E74 owes the decision and, if it
is taken, cold starts recorded again.

**The phone.** All of this ran on the emulator at about 55 recorded frames a second. P46 owes the
same recordings on the S24 Ultra at 120 Hz.
