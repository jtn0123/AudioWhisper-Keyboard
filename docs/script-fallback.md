# Script fallback in the Rust renderer (E46)

2026-12-04. Closes E46 from [owed-checks](owed-checks.md), raised by
[phase 3's subtype half](phase3-theme-subtype.md#what-is-owed-from-the-subtype-half). The Rust
renderer drew an Arabic subtype's native name as boxes, on the space bar and in the settings
subtype list, while Compose drew it. Some IPA hint glyphs drew as boxes too. Now the Rust
renderer draws every script Android draws, from the faces Android itself picks. Nothing is
bundled into the APK.

Branch `fix/rust-text-fallback`, from main fb59824e5.

| Commit | What |
|---|---|
| 90b55858d | Each script is drawn from the face Android falls back to |
| 78aa4242f | A cluster that no single face covers is split, as Minikin splits it |
| 636fc3e91 | A settings line's runs are drawn in visual order |
| 6c1cff057 | The device check, and the mutation cases on both sides |

## What was wrong

Reproduced on main's build on emulator-5558 (aw_keyboard, Android 16, 1080x2400). Three
subtypes were set up: a custom one with an Arabic locale over QWERTY, one with a Hebrew locale
over QWERTY, and IPA. On the Rust renderer:

* The space bar drew the Arabic name as seven boxes.
* The settings subtype list drew the Arabic and Hebrew names as boxes.
* The IPA hints on z, x, c and ? were boxes. On v, the tilde drew over a box.

The stills are in `build/script-fallback/device/` and are not committed: `main-01-settings-list`,
`main-02-rust-space-arabic`, `main-03-rust-ipa`, and the crops `crop-space-main` and
`crop-ipa-main`.

There were two causes.

**No face for the script.** The app handed Rust only Roboto, the emoji faces, the symbols faces
and DroidSansMono (`systemRendererFonts` in `RustKeyboardView`). Rust's only fallbacks sent
Latin, Common and Inherited to symbols. Fontique found no family in any chain for an Arabic or
Hebrew character, so the character drew as the first family's `.notdef`. Android's own fallback
chain was never asked. That chain lives in the platform's font configuration, which Rust does
not read, and the Kotlin side handed over only the files it had filtered.

**One face for a whole cluster.** Minikin picks a font for each character. Parley picks one for
a whole grapheme cluster. An IPA hint like ◌̃ is a dotted circle and a combining mark. Roboto
has the mark but not the circle; Noto Sans Symbols has the circle but not the mark. Each covers
one of the two characters, and on that tie Parley keeps the first family it tried, Roboto, so
the circle drew as `.notdef`. This happened on main and on the subtype branch alike.

## The fix

**Ask the platform which face it uses for each script**
(`app/src/main/kotlin/com/jtn0123/audiowhisper/render/RendererFonts.kt`):

* It uses public API only, the same machinery Compose's text goes through.
* For every Unicode script that has characters of its own, it takes up to 128 of them, spread
  across the script's Basic Multilingual Plane characters. A script with none there is sampled
  across all its characters.
* It shapes the sample with `TextRunShaper` at a default `TextPaint`, at weights 400 and 700.
  On the emulator several scripts have a separate bold file, `NotoNaskhArabicUI-Bold` among
  them.
* It records each face outside the base list that Minikin picked: the file, its collection
  index, and the script's ISO 15924 code. Faces are listed most-used first.
* The base list is the same as before; it only moved out of `RustKeyboardView`.

`FlorisApplication.onCreate` starts it off the main thread. In a process that has just started
on the emulator it takes 0.6 to 1.3 s, 0.4 to 1.0 s of it CPU. The 45 to 63 ms first measured
here was the query repeated in a process already warm. The first keyboard of a process started
at the focus used to wait most of that (E73). The answer is now kept in the app's files, keyed by
the device's font set, so it is asked once for each font set rather than once for each process.
When it must be asked, the enabled subtypes' scripts come first, so the first keyboard waits only
for those and is given the rest when it comes. See
[fresh-process-start](fresh-process-start.md#part-3-the-fonts-kept).

The script list is not taken from the fonts' language tags. Some tags name a script variant
that no character carries. Syriac's Syre, Syrj and Syrn are the cases found: the first version
of the device check missed Syrc that way.

**Hand the faces to Rust.** `KeyboardRenderer` takes three more arrays: paths, face indices and
script codes. They come through the boundary generator, so no `external fun` was written by
hand.

`awnative/src/render_fonts.rs` maps each file once per process and shares it with every
renderer. One CJK collection is 32 MB, and a keyboard has three renderers. A file that cannot
be opened is left out, so it costs its script's characters, not the renderer.

`Text::shared` registers each file once. It finds the family holding the face index it was
given, and sets that family as its script's fallback. Latin and the shared scripts keep
symbols first, then whatever the platform added.

**Split a cluster no face covers** (`render/src/font_fallback.rs`). If any cluster in a layout
has more than one character and drew glyph 0, `Text` shapes the text again with a no-op style
change on each character after that cluster's first. The change is a word spacing of
`f32::EPSILON`, which ends Parley's shaping item there, so each character finds its own face.

Word spacing widens only word separators, and a word separator never continues a cluster, so
nothing moves. ASCII text and text with no multi-character cluster skip the check.

**Right to left on the settings path** (`render/src/android_text.rs`).

* Key labels already took Parley's visual order. The settings path used to draw a line's runs
  in logical order, reversing only each right-to-left run's own glyphs.
* That was enough while a line was one run. With the platform's faces, a Hebrew name with a
  region in parentheses is several runs, because Roboto supplies the space and the parentheses.
  Its first word then landed on the left.
* `place` now orders a line by rule L2 of the Unicode bidi algorithm, for the two levels a line
  has here. Each stretch running against the paragraph's direction is reversed, and then the
  whole line is reversed if the paragraph runs right to left.

## Proof

**Fails on main.** `render/tests/script_fallback.rs` has four tests. The IPA test,
`an_ipa_hint_draws_its_dotted_circle_and_its_mark`, uses only API that main has. Cut to that API
and run in a scratch worktree at fb59824e5, it fails with 1 missing glyph on the key-label path
and 1 on the settings path, where the branch has 0 and 0.

The other three tests need the new `Fonts` type:

* `subtype_names_draw_in_their_scripts_faces`: the Arabic and Hebrew names draw with no missing
  glyph on either path. With the base faces alone, which is what main passed, both draw
  missing glyphs.
* `right_to_left_names_run_right_to_left`: on both paths, the names run right to left.
* `mixed_lines_read_each_word_its_own_way`: on both paths, a Latin word beside a Hebrew one reads
  each its own way, with the Latin word on the left, whichever direction the paragraph runs. It
  failed before the visual-order fix: the settings path put the first word of a right-to-left
  line on the left.

The fonts are the device's:

* the repository's Roboto Light;
* Noto subsets cut from the emulator's system fonts: Hebrew, the existing fixture; Arabic and
  symbols, new ones ([NOTO-TEXT-SUBSETS](../lib/rust/crates/render/tests/fixtures/NOTO-TEXT-SUBSETS.md)).

`awnative`'s `render_fonts` has three unit tests:

* each file is mapped once and shared;
* an unreadable file is left out;
* malformed arrays are refused.

**The device check** is `device-goldens.py check fonts`, which runs `RendererFontsDevice` in a
rendererFixture build. It takes every available locale's native name and shapes each character
that Android draws from a face outside the base list, at both weights. That face, with its
collection index, must be among the faces `RendererFonts` gave Rust for the character's script.

The names are a different sample from the characters `RendererFonts` asks about, so a face its
sampling missed shows up. It reports only counts, script codes and timings. On emulator-5558:

| Measure | Result |
|---|---|
| Names | 881 |
| Characters drawn from a non-base face | 5,108, every one from a face Rust was given |
| Scripts | 130 |
| Faces | 139 |
| The query, run again | 63, 48 and 45 ms |

**Mutations.** `scripts/script-fallback-mutations.py` has 13 cases. Each fails fresh assertions,
and the restored source passes both targets:

| Area | Cases | Caught by |
|---|---|---|
| Each script's faces | dropped; filed under Latin; the wrong face of a collection; symbols no longer first for the shared scripts | `script_fallback` |
| The split | never made; made with no style change; made over the whole cluster; pairs never seen as joined | `script_fallback` |
| Settings order | the line not reversed; a stretch not reversed | `script_fallback` |
| The boundary | an unreadable file ends the list; every file mapped again; array lengths unchecked | `render_fonts` |

All 13 were caught on 2026-12-04. The script has since gained seven paragraph-direction cases
against `settings_rtl`,
[settings-owed-2](settings-owed-2.md#wrapped-right-to-left-paragraphs-end-at-the-right-edge).

`scripts/device-mutations.py --family fonts` breaks `RendererFonts` four ways. All four were
caught at the device check, and each restored build passed:

| Mutant | Scripts the device check found without the platform's face |
|---|---|
| Nothing sampled | 32 |
| The regular weight only | 7, Arabic and Hebrew among them: their bold faces are separate files |
| Every collection face read as face 0 | 2, Han and Hangul: CJK's faces share one collection |
| Long script names instead of codes | 31 |

### On the emulator, Rust beside Compose

The stills are in `build/script-fallback/device/`.

| Check | Main's Rust | Branch Rust | Compose |
|---|---|---|---|
| Arabic subtype, space bar | Seven boxes (`crop-space-main`) | The name, right to left, centred (`crop-space-branch`) | The same glyphs, order and centring (`crop-space-compose-arabic`) |
| Hebrew subtype, space bar | Not captured; the list above shows main boxing the name | The name, right to left, centred (`crop-space-hebrew`) | The same (`crop-space-compose-hebrew`) |
| IPA, second and third rows | z, x, c and ? hints boxed; v's tilde over a box (`crop-ipa-main`) | Every hint drawn, circle and mark (`crop-ipa-branch`) | z, c and ? hints boxed; x and v drawn (`crop-ipa-compose`) |
| Settings subtype list | Both names boxed (`main-01-settings-list`) | Both names drawn, right to left, at the row's start like every other title (`branch-01-settings-list`) | No Compose settings screen is left to compare |

Compose's own IPA boxes (◌̈, ◌̠, ◌͡) are not a Rust fault. The branch's Rust draws them, so the
Rust keyboard is now ahead of Compose there.

## CPU

No `cpu-trials` were run. The host was not quiet: emulator-5554 was up, and three phase 6
worktrees were building. E70 owes the trial.

The fallback lookup is not on the per-frame path. A key label is shaped once and then kept in
`Raster`'s layout cache, which holds 256. Settings text is kept in `Text::android`'s cache,
which holds 512. A fitted label is kept in `label_fit`'s cache. A frame that hits these caches
does nothing new.

On a miss there are three possible extra costs. Only non-ASCII text with a multi-character
cluster pays for the split check. Only a cluster that drew glyph 0 pays for a second shaping.
And fontique searches the script's fallback families, which it caches per script.

Host timings, in a release build on the loaded host. The fallback list stands in for the
device's: all 187 non-base Noto faces from the emulator, against the 139 the device chose. The
"base only" column is the branch with no fallbacks, which is main plus the split check.

| Label | Key-label miss, median: base only → with fallbacks | Settings miss, median |
|---|---|---|
| A Latin letter | 0.8 → 0.8 µs | 1.3 µs |
| A Latin name with a region | 1.5 → 1.5 µs | 3.1 µs |
| The Arabic name | 1.5 → 1.8 µs | 3.0 µs |
| The Hebrew name with a region | 1.9 → 2.6 µs | 4.8 µs |
| An IPA hint (shaped twice) | 2.5 → 2.6 µs | 3.3 µs |
| An emoji ZWJ family (the split check, no second shaping) | 2.6 → 2.6 µs | 3.1 µs |
| A Devanagari name | 3.4 → 3.9 µs | 5.3 µs |

Registering the fallbacks (`Text::shared`) takes 0.10 ms at the median against 0.00 without
them, once for each renderer.

Asking the platform costs 0.6 to 1.3 s of a background thread in a process that has just started,
0.4 to 1.0 s of it CPU, once for each font set. A process that finds the answer kept reads it in
0.1 to 0.33 s, 0.04 to 0.19 s of it CPU
([fresh-process-start](fresh-process-start.md#part-3-the-fonts-kept)).

## What stays owed

* **E47**, unchanged: no bundled layout is non-Latin or right-to-left. Only the subtype names
  and IPA hints were drawn here, and no right-to-left typing was done. No language pack was
  installed, because the fix did not need one.
* **P45**: the same checks on the phone. Run the device check (`check fonts`) against Samsung's
  font set, the Arabic and Hebrew subtype names, the IPA hints, and the query's time on the
  S24.
* **E70**: an E28 `cpu-trials` run on a quiet host, with an Arabic subtype active and the Rust
  renderer on, against main's build.
* The settings path still placed every line from the left, so a wrapped right-to-left paragraph
  was not right-aligned. (Fixed since: each paragraph takes its own direction and a wrapped
  right-to-left one ends at the right edge,
  [settings-owed-2](settings-owed-2.md#wrapped-right-to-left-paragraphs-end-at-the-right-edge).
  A field's unwrapped right-to-left line stays owed there.)
