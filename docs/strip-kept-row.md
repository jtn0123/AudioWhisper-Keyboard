# A strip tap on a kept row, on a device (E55)

2026-12-06. Branch `test/e39-dictionary-state`, after the E53 commit 69c43c596, from main
b52cb87bf. On `emulator-5558` (`aw_keyboard`, Android 16).

## The question

`NlpSessionState`'s row is a `StateFlow`, which keeps the objects it holds when an equal list is
published. Main looked a tap up by identity among the session's current objects, so a tap on kept
objects was refused. `fe49b7f86` finds it by its place in the row, and `StripTapTest` and the
typing trace prove that on the host. E55 asked for an editor change that keeps the word and its
list on a device, then a strip tap: refused on main's build, taken on this one.

## What the code allows

Only four calls make new candidate objects: `complete`, `directly`, `clipboard` and
`autoCandidate`. The automatic candidate never joins the row.

* **`complete`** ends a suggestion pass, and every pass starts with `begin`. Rust's
  `Session::begin` calls `invalidate()`, so the row is published empty before the pass's list. An
  empty list never equals a full one, so the next list is always new objects. `KeyboardManager`
  starts a pass at every editor change, so no editor change can keep a row.
* **`clipboard`** follows `beginClipboard`, which clears the clipboard's candidates and publishes
  the row without them. A clipboard chip shows only while the editor's text is blank
  (`clipboard_plan`). So the list with the new chip always differs from the list before it.
* **`directly`** publishes without a `begin`. Production calls it only from glide
  (`GlideTypingManager`), for each preview and for the final list. The typing trace calls it for
  every show (`TypingTraceSides.show`), which is how the trace reaches a kept row in 3% of its
  shows.

## On the device

A temporary build, never committed, logged numbers and flags only:

* each publish: its length, whether the `StateFlow` kept the list it held, and how many of the
  held objects differ from the new list's;
* each tap's lookup: its place, whether it was found, and whether main's lookup would have found
  it.

The preferences were pinned as in `nlp.py`, with the fixture dictionary from `store-session.py`.
Every trial ran on both renderers, with all touches through agent-device. A temporary probe
fixture inserted a space at the start of the field: an edit by the app that keeps the composing
word, the text before it and its list.

| Path | Trials | Publishes logged | Kept with old objects | Taps | Found, this build / main's |
|---|---:|---:|---:|---:|---:|
| A space before the composing word, then a strip tap | 10 | 100 | 0 | 10 | 10 / 10 |
| The last letter typed after a 0.8 s pause, then a tap 0–300 ms later | 20 | 84 | 0 | 20 | 20 / 20 |
| Glide along the top row (a 700 ms pan), then a tap at once or after 1 s | 8 | 240 | 32 | 8 | 8 / 8 |

Publishes and kept objects were counted only in the second run, which had the stale count: 4 of
the space trials and 4 of the retyping ones. Taps cover both runs.

* **After every edit, the row went empty, then the new list came.** Each trial of the second run
  logged two passes after its edit, the edit's and the tap's, and each started with an empty row.
  Every tap after an edit changed the field's hash from the typed text's.
* **Each glide kept a row 4 times.** Four of its one-word previews each held the objects of an
  equal preview before them. The final list (7 words) replaced them when the pan ended, then the
  commit's pass emptied the row and filled it (8). No kept row was left by the time the tap came,
  at once or after 1 s. Both lookups found each tap, at place 0. In the 4 trials that read the
  field after the 1 s wait, its hash was the same before and after the tap.

**Not seen, but possible on the Compose strip.** `collectAsState` skips a value equal to the last
one it emitted. If its collector missed the empty row between two equal lists, the strip would
show the old objects while the session holds new ones. Both builds would then refuse a tap. Every
Compose tap here was found by place.

## What stays owed

The only kept row a device reached is a glide's preview, and it exists only while the gliding
finger is down. Tapping it takes a second finger on the strip during the glide. agent-device's
multi-pointer gestures move or tap their pointers together, and `adb emu touch` is barred. So a
person does it on a phone: glide with one finger and tap the strip with another, on main's build
(refused) and this one (goes in), compared by hashes. E55 stays owed with that path.

**Afterwards:**

* The probe was rebuilt from its committed source (`49243dd8e2e7`). The keyboard was this
  branch's build without the log (`1b57c35cb0d1`), and `log.tag.aw-kept` is `INFO`.
* The private baseline was restored and verified.
* All secure, global and system settings compared equal by hash with the record taken before.
* The dictionary files were at the baseline's hashes.
* Our keyboard was the default input method, the emulator was muted, and no crash was logged.
