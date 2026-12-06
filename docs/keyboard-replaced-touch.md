# A keyboard replaced under a finger

2026-12-06. Branch `owed/e114-on`, from main df2cfce40. Decided on the owner's behalf: a swipe
goes on when the keyboard object is replaced under it, as upstream's and Gboard's do
([decisions](decisions.md#a-swipe-goes-on-across-a-keyboard-replacement-2026-12-06)). This
settles the bullet [a pointer keeps its key](phase6-kotlin-references.md#a-pointer-keeps-its-key)
left owed.

1. [What it was](#what-it-was)
2. [The rule](#the-rule)
3. [Who does what](#who-does-what)
4. [Tests](#tests)
5. [Breaks](#breaks)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## What it was

`RustKeyboardView.update` cancelled every touch, in Kotlin and natively, whenever the keyboard
object changed. A space swipe moving the cursor stopped there, and so did a delete swipe selecting,
a held letter and a long-press popup. Upstream's `TextKeyboardLayoutController` keeps each
pointer's `TextKey` objects (`initialKey`, `activeKey`) and setting its `keyboard` cancels
nothing, so its swipe goes on. The keyboard object changes when the mode, the subtype, the number
row setting or the extensions change: a new `RustKeyboard` from `RustKeyGraphs`. Shift and the
other computed state keep the object.

## The rule

A finger on a key the new keyboard still has goes on with that key at its new index; a finger on
a key that is gone is cancelled, as before. A key is the same key on both keyboards by its
identity (`RustKey.identity`): the code of its layout entry, so a letter is the same whatever case
it shows, or for a selector, whose entry has no code, the code it computed, so the mode key on the
letters (*?123*) is not the one on the symbols (*ABC*). Where an identity is on a keyboard more
than once, the n-th key of it is the n-th on the other (`keptKeys`). Indexes are never compared:
two keyboards put different keys at the same index.

Every other touch ends as before: a glide under way, since its points so far lie on the old keys,
the smartbar's, a panel's and the search line's, and accessibility's.

## Who does what

| Where | What it does at a replacement |
|---|---|
| `RustKeyboardView.replaceKeys` | Matches the keys (`keptKeys`); gives each kept key the data its old key had at the down (`computedDataOnDown`), so its `KEY_UP` lets go of what went down; calls `keysReplaced` before the snapshot changes, so a cancel names the old key on the old keys; moves the popup's source to the new key |
| `keysReplaced` (`render_input.rs`) | The native: `Touch::keys_replaced` |
| `Touch::keys_replaced` (`touch.rs`) | Ends every touch as `cancel` does, through the same `end`, except the keys', which `KeyboardTouch::replaced` keeps |
| `KeyboardTouch::replaced` (`keyboard_touch.rs`) | Lets go of each finger on a gone key, as `cancel` does, and drops it; moves every other finger's key, the codes held by index, the pressed keys, the popup and the press bubble to the new indexes |

The scene update after it draws the kept popup and bubble on their keys' new places, styled
again, as it does for any update.

## Tests

Each replaces the keyboard mid-gesture with `keysReplaced` and then the new keys' scene update,
as `RustKeyboardView` does, and is reasoned from the rule.

| Test | Asserts |
|---|---|
| `RendererTouchMatchTest.aSpaceSwipeGoesOnAcrossAReplacement` | space moved from index 2 to 0: the replacement cancels nothing; two 10 dp steps after it still move the cursor right; the lift cancels space at its new index and fires no swipe action |
| `RendererTouchMatchTest.aHeldLetterGoesUpAsItsOwnKeyAcrossAReplacement` | a held `e` moved from index 1 to 0, the finger now over `a`: the lift is `KEY_UP` of index 0 and nothing else |
| `RendererTouchMatchTest.aFingerOnAKeyThatIsGoneIsCancelledAtAReplacement` | a held `a` replaced by a `c`: the replacement is `KEY_CANCEL` of its old index, and a slide and the lift after it do nothing |
| `RendererTouchMatchTest.aHeldShiftIsLetGoOfAtItsNewIndexAcrossAReplacement` | shift held, moved from index 4 to 0, and a second finger on delete: shift's lift is `KEY_UP` of index 0, and delete's swipe then selects without shift |
| `KeptKeysTest.eachIdentitysNthKeyIsItsNthAndAnyOtherIsGone` | `keptKeys` on identities with repeats and one gone |
| `KeptKeysTest.aLetterIsKeptWhateverCaseItShows` | a bundled preset's letters keyboard computed unshifted and again shifted, 26 or more keys showing another case: every key kept at its own index |
| `KeptKeysTest.symbolsKeepSpaceDeleteAndEnterAndNoLetter` | the same preset's letters to its symbols: space, delete and enter kept where the symbols have them, and every letter, 26 or more, gone |
| `keys_replaced.rs`, `a_kept_keys_press_popup_and_bubble_follow_it_to_its_new_index` | a held `b` with its popup open, moved from index 1 to 0: the pressed keys, the popup and the bubble are on index 0, and the lift chooses from the popup |
| `keys_replaced.rs`, `a_gone_keys_finger_is_let_go_of_and_takes_its_press_popup_and_bubble_away` | the held `b` replaced: one `KEY_CANCEL` of index 1; no press, popup or bubble; a slide and the lift do nothing |

## Breaks

Six new mutation cases in `scripts/phase6_mutation_cases/touch.py`, run by
`scripts/phase6-mutations.py --family touch` against the new `replaced` target (the four
`RendererTouchMatchTest` replacement tests and `KeptKeysTest`). Each was caught, and the restored
source passes:

| Case | Fault |
|---|---|
| `replacement-cancels-every-finger` | every finger is let go of, as before the decision |
| `replacement-keeps-a-gone-finger` | a finger on a gone key goes on |
| `replacement-keeps-the-old-index` | a kept finger keeps its old index |
| `replacement-loses-the-held-codes` | the codes held by index stay on the old indexes |
| `kept-keys-by-computed-code` | keys are matched by the code they compute, so a letter showing another case is gone |
| `kept-keys-last-first` | an identity's n-th key is matched to another of its keys |

The Rust tests were broken by hand in `KeyboardTouch::replaced`, each once, run once with
`cargo test -p render --test keys_replaced` and reverted with `git checkout`; the restored source
passes:

| Break | Fails |
|---|---|
| the popup keeps its old key | the kept key's test |
| the bubble keeps its old key | both |
| the pressed keys are not moved | both |
| a finger on a gone key is dropped without being let go of | the gone key's test |

## What is not here

* **The device.** No device check ran. A finger has to be down while the keyboard object is
  replaced, and nothing a single finger does replaces it mid-gesture: a mode key and a space or
  letter swipe's subtype switch act at their lift. A second finger tapping the mode key during a
  space swipe would, but agent-device injects one path at a time, and a second injection's down
  ends the first gesture. E115 owes it on an emulator.
* **The long-press timer** of a kept key was started on the old keyboard, and when it fires it asks
  the old keyboard whether the key has choices. The popup it opens is the new keyboard's, at the
  key's new index, since Rust resolves the hold. A key of the same identity has the same choices
  unless the layouts' popup mappings differ.

## What is new

The decision is made, and the bullet leaves the owed list. E115 owes the device check.
