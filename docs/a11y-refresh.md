# The accessibility tree's refresh (E48)

2026-12-05. Branch `fix/a11y-refresh`, from ff077b046. It owes E48. While accessibility is enabled,
every `RustKeyboardView.updateScene` made `RendererAccessibility.refresh` parse the whole semantic
snapshot on the main thread. The E48 profiles put that at 18 to 36% of the main thread's CPU in
mode and subtype switches.

1. [Who calls refresh, and what each needs](#who-calls-refresh-and-what-each-needs)
2. [Rust sends what changed](#rust-sends-what-changed)
3. [A reader sees one tree](#a-reader-sees-one-tree)
4. [The events](#the-events)
5. [Before and after](#before-and-after)
6. [Tests and mutations](#tests-and-mutations)
7. [E71](#e71)
8. [What is left](#what-is-left)

## Who calls refresh, and what each needs

| Caller | When | What changes in the tree |
|---|---|---|
| `RustKeyboardView.updateScene` | Every scene: mode, subtype, shift, panels, candidates | A layout swap changes the node ids, so the whole tree changes. A subtype on the same ids changes labels. Shift changes labels and states. |
| `RustKeyboardView.invalidateFrame` | Right after `updateScene`, and after every touch and deadline frame | After `updateScene`, nothing: the scene was refreshed a moment before. After a touch, one key's pressed state, or nothing. |
| `RendererMediaBuffers`' callback | A clipboard or GIF image arrives | The panel items whose images arrived |
| `RustChromeView.redraw` | The chrome strip redraws | Its few nodes |
| `RustSettingsView` | The settings screen's state changes | The settings tree. It is built in Kotlin, which this item leaves alone. |

simpleperf's main-thread samples of `refresh` on ff077b046, by caller and by what they spent. The
setup was emulator-5556, 20 switches of each kind, and 1 ms a sample (method below):

| | Mode | Subtype |
|---|---|---|
| From `invalidateFrame` ← `onTouchEvent` | 58 | 55 |
| From `updateScene` | 32 | 28 |
| From `invalidateFrame` ← `updateScene` | 19 | 25 |
| In JSON parsing | 44 | 49 |
| In Rust's snapshot | 32 | 34 |
| In events | 14 | 6 |
| Elsewhere: building the maps and comparing the whole tree | 19 | 19 |

Most refreshes need a few nodes or none. Only a layout swap needs the whole tree, yet every
refresh paid for all of it: Rust serialised every node, Kotlin parsed every node, and Kotlin
compared every node.

## Rust sends what changed

This is option (a) of the brief: Rust works out the change, and Kotlin applies it.
`render::accessibility_changes::Sent` keeps what Android was last sent: each node, its long-press
delay and its JSON, under a generation number. `semanticChanges(since)` replaces
`semanticSnapshot()`. Android names the generation it holds, and Rust answers in one of two ways:

* **`replace: true` and every node.** This happens when Android holds another generation; when
  the ids, in reading order, are not the ones sent (a layout swap, a panel opening); or when an id
  repeats. Android keeps the last node of a repeated id, and a diff by place cannot follow that.
* **`replace: false` and each node whose JSON changed.** Otherwise.

Every refresh moves Rust to a new generation, and the JSON names it. One count serves every
session in the process (`NEXT`), so a generation names one session's tree and no other. A
provider can outlive its session: the chrome view makes a new one each time it is attached, and
keeps the provider. The generation it holds from the old session then names nothing the new one
sent, so it gets the whole tree. A count per session would hand both sessions the same numbers
and let a diff follow a tree Android does not hold. A node equal to the one
sent keeps its old JSON, so an unchanged scene serialises nothing. Each node's JSON has the
snapshot's own keys in the same order, so Kotlin's tree holds what it held before, node for node.
Rust still builds the snapshot itself each time (`Semantics::snapshot`); that is the 5 to 8
samples left in Rust below.

Option (b), parsing off the main thread, was not needed. Once (a) was in place, the parse that
dominated is gone from most refreshes. And Android serves node-provider calls on the main thread,
so main would still have to swap in the result. Doing that later than the scene would leave the
events trailing the frame they describe.

## A reader sees one tree

`RendererSemanticTree` is immutable. `apply` builds a new map from the old one and the changes,
and `RendererAccessibility` takes the new tree in one assignment. Node-provider callbacks run on
the main thread, as `refresh` does, so a callback holds the tree from before an update or the tree
from after it, never part of each. The settings screen's source names no generation and no
`replace`. Kotlin takes that as the whole tree, as it did before. `release()` drops to the empty
tree at generation 0, so the next refresh is a replace.

## The events

Events go out for exactly the same nodes as before. On a replace, the changed ids follow today's
rule: the old ids, then the new ones, where the two trees' JSON differs. Otherwise they are the
sent ids whose JSON differs from the tree held. Focus, popup, hover, mode and shift events read
the same trees as before.

A temporary build, never committed, checked this on emulator-5556. At every refresh it worked out
today's rule from the trees before and after. It also fetched Rust's whole tree. It logged only
counts and booleans. Over 20 mode and 20 subtype switches there were 216 refreshes. In each one,
the changed-ids list equalled today's rule, and the applied tree equalled Rust's whole tree.

| | Refreshes | Replaces | Content-changed events |
|---|---|---|---|
| 20 mode switches | 100 | 20 | 900, 45 a switch |
| 20 subtype switches | 116 | 20 | 320, 16 a switch |

## Before and after

On emulator-5556, in one session: ff077b046's debug build, then this branch's. The setup was the
Rust renderer, two subtypes (en-US QWERTY and de-DE QWERTZ), the language utility key, and
agent-device connected. Its automation keeps `AccessibilityManager.isEnabled` true with no service
turned on, which is the case E48 found. Two measurements, the same scenarios as E48's:

* **`scripts/render-benchmark/switch-cost.py`.** CPU per switch from `/proc`, for all threads and
  for main. It runs 20 mode switches and 20 subtype switches after 15 s idle, and taps the keys
  `rebuild-timing.py` taps.
* **simpleperf.** The command was `simpleperf record --app com.jtn0123.audiowhisper.keyboard -e
  cpu-clock -f 1000 --call-graph dwarf --duration 70`. There is one recording of 20 switches per
  kind, and a sample is about 1 ms of a thread's CPU.

| | Mode, before | Mode, after | Subtype, before | Subtype, after |
|---|---|---|---|---|
| Main thread, ms a switch | 14.5 | 11.5 | 12.5 | 10.0 |
| All threads, ms a switch | 46.0 | 41.5 | 55.0 | 51.5 |
| Main-thread samples | 285 | 254 | 308 | 215 |
| `refresh` samples | 109 (38.2%) | 56 (22.0%) | 108 (35.1%) | 40 (18.6%) |
| In JSON parsing | 44 | 12 | 49 | 11 |
| In Rust | 32 | 8 | 34 | 5 |
| In applying the tree | | 10 | | 11 |
| In events | 14 | 23 | 6 | 13 |
| Elsewhere | 19 | 3 | 19 | 0 |

`refresh` went from about 5.4 ms a switch to 2.8 ms (mode) and 2.0 ms (subtype). E48's own
figures, 18 to 28 ms a switch, were taken with Compose drawing the keyboard. ff077b046 has no
Compose, so its switches cost less, but the share was the same. Events made up more samples after
the change than before, but the counts above show the events themselves did not change. At 1 ms a
sample, on a debug build run by the interpreter, 6 to 23 samples is within the noise between
recordings.

The repeated-id check went in after the profiles. It adds a hash set of the ids at each refresh.
switch-cost on the final build, in the same session, gave these per-switch CPU figures:

* Main thread: 12.0 ms (mode) and 9.5 ms (subtype).
* All threads: 43.0 ms (mode) and 53.5 ms (subtype).

## Tests and mutations

**cargo**, `render/tests/accessibility_changes.rs`, 10 tests:

* the first refresh sends the whole tree;
* an unchanged scene sends no node;
* one relabelled key sends that node alone;
* a pressed key sends its node alone, and so does its release;
* a new long-press delay alone sends the node;
* a layout swap replaces the whole tree;
* a repeated id replaces the whole tree;
* a generation Android does not hold gets the whole tree;
* a generation another session issued gets the whole tree;
* the JSON carries the changes and the tree-wide facts, with a quote in the spoken mode escaped.

**JVM**, `RendererSemanticTreeTest`, 4 tests:

* A reader in the middle of an update holds the old tree whole. The update's node list is a spy
  that, between its first and second node, reads the tree, as a node provider asked mid-update
  would.
* A replace drops what it does not send, and each changed id gets one event.
* The settings screen's source, which names no generation, gets the whole tree each time.
* The native `KeyboardRenderer`, across JNI: an unchanged scene sends nothing, and a relabelled key
  sends one node. The tree that relabel makes equals the whole tree Rust sends.

**Mutations**, `scripts/a11y-refresh-mutations.py`, 15 cases:

* Nine in Rust's diff, against the cargo tests: a stale generation diffed; ids not compared; a
  repeated id diffed; an unchanged node sent; a changed node not sent; a node kept by its id
  alone; the hold delay ignored; the generation not advanced; a count per session.
* One in the JNI bridge, against the JVM tests: Android's generation ignored.
* Five in Kotlin's tree, against the JVM tests: the tree changed in place; a replace that keeps
  the old nodes; the settings source diffed; no event for a node that went; the generation not
  kept.

All 15 are caught. Each mutant compiled and failed at an assertion in a fresh test run (1 to 5
failures each). The restored source passes both targets. The bridge keeps the long-press delay's
expression where phase 6's `hold_delay:delay-read-in-microseconds` case finds it, and that case
is still caught.

Since E100 the script has 11 more cases, 26 in all, on the edit events the same tree now gives a
settings field. They run against their own JVM target, `jvm:edits`
([settings-field-announce, tests](settings-field-announce.md#tests)).

## E71

E71, which covers TalkBack's speech and Switch Access in a Rust settings field, stays owed. This
change makes it no harder. The settings screen's tree and events are what they were, and the
keyboard's nodes and events are the same, as the counts above show. It is a little easier to
reason about: the tree and the ids that get an event now come from one pure function,
`RendererSemanticTree.apply`, which the JVM tests drive directly.

## What is left

* Each `updateScene` still refreshes twice: once itself, and once in `invalidateFrame`. The second
  now costs a call into Rust and an empty parse. Merging the two could merge their events, so it
  was left alone.
* Rust still builds the whole snapshot at each refresh. A scene generation could skip it when
  nothing that feeds it changed; at 5 to 8 samples in 20 switches, that is not worth doing now.
* Events are now the largest part of `refresh`. They are Android's own dispatch, one per changed
  node, and the same in number as before.
