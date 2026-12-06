# A subtype's keyboard runs the way its letters write (E98)

2026-12-05, branch `fix/subtype-rtl-direction` from `b9beedfb0`. Closes E98, found by E47 on the
device ([phase3-theme-subtype](phase3-theme-subtype.md#non-latin-and-right-to-left-layouts-on-the-device-e47-2026-12-05)).

## The problem

Both renderers took the keyboard's direction from the localized resources context.
`ImeRootView.rebuild()` set `activeState.isRtl` from it, and Compose's `FlorisImeUi` set
`activeState.layoutDirection` from its own `LocalLayoutDirection`. That context follows the
subtype's language only while *Display keyboard labels in subtype language* is on. With the setting
off, an Arabic subtype's symbols `(` key typed U+0028, which the Arabic paragraph draws as `)`. With
it on, the key typed U+0029. The direction selectors in the symbols layouts were right; the state
they read was not.

## What decides the direction

The reference is Gboard. In an Arabic subtype, the symbols `(` key shows and types what an Arabic
paragraph displays as an opening bracket, whatever the label-language setting. An Arabic paragraph
mirrors brackets, so that is U+0029.

What matters is the text in the field. A `TextView` lays out each paragraph in the direction of its
first strong character (the default `FIRSTSTRONG` heuristic). The keyboard can't see the paragraph,
but it knows which letters it types. So the decision is:

1. **The letters.** Rust counts the strong bidi classes of the listed keys' base codes in the
   subtype's letters keyboard. `L` counts +1; `R` and `AL` count -1. More left-to-right letters
   means left to right, and fewer means right to left. A tie, or no letters with a direction,
   says nothing.
2. **The language, only when the letters say nothing.** Android decides from the subtype's
   primary locale, with `TextUtils.getLayoutDirectionFromLocale` (core-ktx's
   `Locale.layoutDirection`).

Every mode of the subtype runs in that one direction: symbols, numeric and the rest follow the
letters keyboard.

**An Arabic language on QWERTY runs left to right.** I decided this by what the field's text does.
Its keys type Latin letters, a paragraph of Latin letters runs left to right, and there U+0028 draws
as `(`. Taking the direction from the language would make its `(` key type U+0029, which that
field shows as `)`. That is the E47 bug moved to another subtype.

What was ruled out:

* **The layout index's `direction`.** Kotlin reads it nowhere, and the bundled `german2` is marked
  `rtl` although its letters, and the text typed with them, are Latin. All 43 bundled letters
  layouts run left to right by their letters, and a test pins that, `german2` included.
* **The first letter alone.** A mostly Arabic layout may begin with a Latin letter or a digit. The
  majority decides, and a test pins that too.

## Where it is set

* **Rust.** `Graph::letters()` in `keygraph/src/graph.rs` does the count with `icu_properties`'
  bidi class data. It goes to Kotlin as the new `KeyGraphInfo.LETTERS` field. Only listed keys
  count: keys after an empty row are not listed, so they don't count.
* **Kotlin.** `RustKeyboard.rightToLeft(language)` gives the letters' answer, or asks `language`
  when they have none. `RustKeyGraphs.rightToLeft(entry)` supplies Android's direction for the
  subtype's language.
* **`KeyboardManager.updateActiveEvaluators`** sets `isRtl` on the evaluator's state snapshot. It
  does so on both renderers and for every mode. The Compose path now builds the subtype's Rust
  letters graph for this as well. That graph is cached, and cleared with Compose's own cache.
* **`ImeRootView`** no longer sets the direction from the resources context. Its two lines are
  removed.
* **Compose.** `FlorisImeUi` still writes `activeState.layoutDirection`. Apart from the snapshot
  `KeyboardManager` overrides, nothing reads the active state's direction, so the write now only
  starts a re-evaluation. Its keys come out right with no Compose edit, and nothing is owed on the
  Compose side. Its own chrome still lays out in the UI locale's direction; that is outside E98.

## Tests

* **Cargo** (`keygraph`, `src/tests/direction.rs`). Six tests:
  * all 43 bundled letters layouts write left to right, `german2` among them;
  * Arabic and Hebrew letters write right to left;
  * digits and punctuation, and a tie, have no direction;
  * most letters decide, not the first;
  * keys after an empty row don't count;
  * the western symbols layout's `(` key computes U+0028 in the left-to-right state and U+0029
    with the right-to-left bit. Its label is `(` both times.

  `src/tests/calls.rs` also checks that `INFO` reports the letters.
* **JVM** (`KeyboardDirectionTest`, real natives and bundled assets). Four tests:
  * every bundled letters layout runs left to right even when its language says right to left,
    and never asks the language;
  * Arabic letters run right to left without asking;
  * letters with no direction ask the language once, and follow it;
  * the symbols `(` key types U+0028 for QWERTY with a right-to-left language, U+0029 for Arabic
    letters, and U+0029 for digits with a right-to-left language.
* **Mutations.** `scripts/subtype-direction-mutations.py` has nine cases: six in Rust (which classes
  count, which keys count, what a tie says, the info field) and three in Kotlin (letters reversed,
  language first, language never asked). All nine are caught by an assertion, and the restored
  source passes.
* **`compose-free-mutations.py`.** Three of its cases put Compose into the root at the
  direction line removed here. They now use `rebuild()`'s row-height line, and the direction case
  reads the keyboard's direction through Compose's `LayoutDirection`. All three are still caught.
* **Left to the device.** `RustKeyGraphs.rightToLeft` and the `KeyboardManager` line need a
  `Context`, so the device run below covers them.

## On the device

Emulator-5558, built and installed with `install-dev.sh`. Both subtypes have the language Arabic
(Egypt): one on E47's Arabic test layout (`local.e47.layouts`), one on QWERTY. In the probe app's
text field, each check was one press on the symbols page's `(` key (the same key on both
renderers), then a comparison of the field by code point. Every check left exactly one character.

| Subtype | Renderer | *Labels in subtype language* | `(` key typed |
|---|---|---|---|
| Arabic layout | Rust (53 nodes) | both states | U+0029 |
| Arabic layout | Compose (83 nodes) | both states | U+0029 |
| QWERTY | Rust (46 nodes) | both states | U+0028 |
| QWERTY | Compose (75 nodes) | both states | U+0028 |

The renderer was told apart by the keyboard's node count. Each setting change was confirmed by a
before-and-after comparison that never reads the state.

Afterwards I deleted both subtypes and the extension and restored the baseline, which then
verified. Every system setting hashed as before, and there were 0 crash lines.

One trap for later runs: after agent-device opened an app, our keyboard was no longer the default
input method. Each check therefore set it back with `ime set` first.

## What is left

Nothing from E98, and no new owed row. A layout whose letters split evenly between the two
directions has no direction of its own, so it follows its language. No bundled layout does that.
