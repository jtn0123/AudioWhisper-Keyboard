# Shift, Caps lock and mode changes heard under TalkBack (E99)

2026-12-05. Branch `fix/keyboard-state-announce`, from main `408054b72`. It owes E99: the Rust
renderer sent Shift, Caps lock and mode changes as `TYPE_WINDOW_STATE_CHANGED` with their words,
and TalkBack 16 received all 7 in the E13 replay but spoke none of them
([stage3b](stage3b-results.md#talkback-through-the-settings-route-e13-2026-12-05)). TalkBack does
not speak an input method's window-state text on Android 13 and later. The keyboard now says these
changes through a live region, and TalkBack speaks every one.

1. [Why nothing was said](#why-nothing-was-said)
2. [What Gboard does](#what-gboard-does)
3. [The fix](#the-fix)
4. [Tests and mutations](#tests-and-mutations)
5. [On the device](#on-the-device)
6. [What is left](#what-is-left)

## Why nothing was said

The reasons come from TalkBack 16.0.0.738667889's Apache 2.0 sources, and the device log agrees
with them:

* `WindowEventInterpreter.shouldAnnounceWindowStateChanged` is true for the volume window. It is
  true for an input method's window only below Android 13 (`isFromIMEWindow && !isAtLeastT`).
  The emulator runs Android 16.
* The window-state feedback rule, `windowStateChangedState`, builds speech only for a drawer, an
  icon menu, a sliding drawer or a list. For the keyboard it builds none. On the device, each of
  the 7 state events went through that rule and came out with empty speech, and nothing was
  spoken.
* LatinIME said these words with `announceForAccessibility`, which sends a `TYPE_ANNOUNCEMENT`.
  TalkBack 16 still speaks those, and Gboard sends them (below). But Android 16 (API 36, our
  compile SDK) deprecates both the method and the event type. Using either would be a deprecation
  warning, and the build allows none.
* A live region is what Android offers instead. TalkBack's
  `EventTypeWindowContentChangedFeedbackRule` speaks a live-region node on any content change,
  `CONTENT_CHANGE_TYPE_UNDEFINED` included, and reads the node's own description.
  `WindowContentChangeAnnouncementFilter` can limit a node to one announcement per 30 s, but only
  when the rate is not unlimited. On the device every repeat was spoken, and each content-changed
  event was marked `nodeNotFrequentAnnounced`, so this TalkBack runs unlimited.

## What Gboard does

These are Gboard's results on emulator-5558, with the same steps and the same counting as below.
Only fixed words and counts were recorded.

| Step | Spoken | From |
|---|---|---|
| Shift on | *Shift enabled* | `TYPE_ANNOUNCEMENT` |
| Shift off | *Shift disabled* | `TYPE_ANNOUNCEMENT` |
| Caps lock (double tap) | *Shift enabled*, then *Caps lock enabled* | 2 × `TYPE_ANNOUNCEMENT` |
| Caps lock off | *Shift disabled* | `TYPE_ANNOUNCEMENT` |
| Symbols | *Showing …* | `TYPE_WINDOWS_CHANGED` |
| Letters | *Showing …* | `TYPE_WINDOWS_CHANGED` |

Gboard says its Shift states through the deprecated announcement. Its mode changes come from
TalkBack's own words for a change of the input method window's title (`detectInputMethodChanged`),
not from Gboard. Changing our window's title for each mode would belong to the service and to
Compose's host. Instead the keyboard says LatinIME's mode names.

## The fix

**What is said.** `render::accessibility_status::Status` looks at the keyboard's mode and Shift
at each refresh, and follows LatinIME and Gboard:

* A new mode is said by its name: *Symbols*, *More symbols*, *Numeric*, *Phone*, *Letters*. Two
  modes with one name, such as `numeric` and `numeric_advanced`, are not a change.
* Shift turned on by hand says *Shift enabled*, and locked says *Caps lock enabled*. Turned off
  from on or from locked, it says *Shift disabled*.
* Shift that follows the text says nothing: automatic on, or off from automatic.
* When the mode and Shift change in one refresh, the mode is said.
* The first look, as the keyboard comes up, says nothing.

**How.** The keyboard's tree has one status node:

* id 3,000,000, role `status`;
* no bounds and no actions;
* read after the last node;
* `live`, so the provider makes it a polite live region, as it already did for settings' status
  lines.

Its label is the last thing said. Its count, `said` on the wire, goes up each time something is
said. So the same words said again still change the node's JSON, the node gets a content-changed
event, and TalkBack reads it again.

A provider holding no tree (generation 0) gets the node with an empty label, so a new provider is
not told old news. Only a session with keys has the node: the chrome view's session copies the
keyboard's mode and Shift, and would say each change twice.

**Kotlin.** `RendererSemanticTree.visited` says a live region with no bounds is not visible to
the user, as a View with no size is not. So TalkBack hears it and never moves to it, and
`refresh` never picks it as the nearest node when focus has to move. Every other node is visited
as before, including settings' status lines on screen.

**Removed.**

* The state events (`stateEvent`).
* The `mode` and `shift` keys of the changes JSON, and settings' empty ones.

`access_shift_off` (*Shift disabled*) joins `access_shift_on` in `renderer_accessibility.xml`.

## Tests and mutations

**cargo**, `render/tests/accessibility_status.rs`, 7 tests:

* the first look says nothing, and the node is a live region with no bounds and no actions, read
  after the node it names;
* Shift turned on, locked and off by hand is said, 7 changes and a count of 7;
* an automatic Shift, on or off, says nothing, including a manual Shift the text turns automatic;
* the same words said again still change the node;
* a new mode is said by its name before any Shift, and `numeric_advanced` reads as *Numeric*, so
  only its Shift is said;
* the words are the configured ones (a localized set);
* `quiet` forgets what was said, and the next change is said.

**cargo**, `render/tests/accessibility_changes.rs`, now 11 tests. The JSON test checks the four
keys the changes carry. A new test checks that only a live region carries `live` and its count.

**JVM**, `KeyboardStatusAnnouncementTest`, 3 tests. They drive the real native library into the
tree `RendererAccessibility` holds:

* Over 12 steps of Shift and mode, the status node is among the changed ids exactly when TalkBack
  should speak, with the words it should speak. One step says *Shift enabled* again after the
  same words, and is still sent.
* A provider holding the tree hears *Caps lock enabled*; a new provider is told nothing. A chrome
  session has no status node and no live node.
* The status is not visited and the keys are. A settings status on screen is visited, and so is a
  node with no bounds that is not live.

`RendererSemanticTreeTest` now expects the status node after the two keys.

**A dictation golden.** `DictationSessionMatchTest`'s tape recorded each dictation problem as its
string resource's id. Adding `access_shift_off` moved those ids, and the test failed at answers 9
to 16. In a commit of its own, the test now tells each problem by its name, and
`dictation-session-streams` was written again at its generator `c8dfa5719`, from the reference,
with the same counts and bytes ([phase 6](phase6-kotlin-references.md#goldens)).

**Mutations**, `scripts/keyboard-status-mutations.py`, 19 cases, with
`a11y-refresh-mutations.py`'s runner:

* Ten in the status, against its cargo tests:
  * the first look said;
  * the mode compared raw;
  * Shift said before the mode;
  * an automatic unshift said;
  * an automatic Shift said;
  * the count not advanced;
  * `quiet` keeping the words;
  * the node given a place;
  * the node given actions;
  * the node not live.
* Two in the wire, against its cargo tests: `live` not sent; the count not sent.
* Four in the bridge, against the JVM tests:
  * the status never observed;
  * a new provider told old news;
  * a chrome session speaking;
  * the status read first.
* Three in Kotlin's `visited`, against the JVM tests:
  * the status visited;
  * every node with no bounds never visited;
  * every live node never visited.

All 19 are caught. Each mutant compiled and failed at an assertion in a fresh test run, with 1 to
5 failures each. The restored source passes all three targets.

## On the device

emulator-5558 (aw_keyboard, Android 16, TalkBack 16.0.0.738667889), with the build installed by
`scripts/install-dev.sh`. TalkBack was turned on through Settings, with its log at verbose. The
keyboard was raised in the render probe's text field, and agent-device touched the keys. Each step
ran from a cleared log, and only event types, rule names, counts and the fixed words of the table
were read from it.

| Step | Before: state events, speech | After: live-region changes, speech |
|---|---|---|
| Shift on | 1, none | 1, *Shift enabled* |
| Shift off | 1, none | 1, *Shift disabled* |
| Caps lock (double tap) | 2, none | 2, *Caps lock enabled* (after *Shift enabled* in 2 of 4) |
| Caps lock off | 1, none | 1, *Shift disabled* |
| Symbols | 1, none | 1, *Symbols* |
| Letters | 1, none | 1, *Letters* |

* **Before** (main `408054b72`): each state event went through `windowStateChangedState`, its
  speech came out empty, and nothing was spoken.
* **After**, in 3 runs of the six steps on the final build: no state events. Each change sent 1
  content change on the status node, `nodeLiveRegion=1`. TalkBack's content-changed rule built
  speech for it, and TalkBack spoke 1 utterance with the words in the table, every time.
* Content changes per step went from 27, 27, 28, 27, 43 and 43 to 28, 28, 30, 28, 45 and 45. Every
  one was marked `nodeNotFrequentAnnounced`, so none was held back.
* **The double tap.** TalkBack built speech for both changes every time. *Caps lock enabled* was
  heard every time. The *Shift enabled* before it was heard in 2 of 4 tries: runs 1 and 2 had
  only *Caps lock enabled*, run 3 and a fourth double tap had both. agent-device's two touches
  come closer together than a TalkBack user's two activations, which is the case E13 checks by
  hand. Gboard spoke both in its one run.

## What is left

* **Explore/lift (E13).** With TalkBack's focus on the Shift key, a double tap also changes that
  key's own label (*Caps lock enabled*, then *Shift*). Whether TalkBack speaks that on top of the
  status needs real touch. So do two more checks: that Shift activated twice is heard as *Shift
  enabled* then *Caps lock enabled*, at a person's pace, and that swiping through the keys never
  lands on the status. All three are added to E13.
* **Switch Access** skips nodes not visible to the user, so it should never reach the status.
  This was not checked.
* **Localized words.** The run was in English, where the string resources and Rust's fallback
  words are the same. A localized build's *Shift disabled* is checked only by the cargo test of
  configured words.
* **Mode words.** Gboard's mode words are TalkBack's *Showing …*, from its window title. Ours are
  LatinIME's mode names. Matching Gboard would mean a window title for each mode.
