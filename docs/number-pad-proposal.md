# A number pad: a proposal for the owner

2026-12-06. A proposal only: nothing here is built. [todo](todo.md#features) asks for a proper
number pad, with Gboard's as the reference, and says the details are settled with the owner
before building. This page describes the pads the keyboard has now and Gboard's, then asks the
questions that settle it, each with a recommended answer.

In short, the keyboard's pads already have Gboard's shape, nearly key for key: the same pad on a
number field, the same two phone pages, and the same calculator-style pad behind a key in the same
place on the symbols page. They differ in the operators, in what shows above a pad, and in a few
labels. Neither keyboard mirrors a pad for a left hand.

1. [What the keyboard has now](#what-the-keyboard-has-now)
2. [Gboard's](#gboards)
3. [Where they differ](#where-they-differ)
4. [A left hand](#a-left-hand)
5. [Questions](#questions)

## What the keyboard has now

The pads are FlorisBoard's layouts, in
`app/src/main/assets/ime/keyboard/org.florisboard.layouts/layouts/`. Each subtype picks its own
layout for each pad in the subtype dialog (*Numeric layout*, *Numeric (advanced) layout*, and the
two phone layouts).

### The pad a number field opens (`numeric`)

A field whose input type is a number opens the keyboard in its numeric mode
(`lib/rust/crates/editor/src/attributes.rs`), drawn with the subtype's `numeric` layout. There are
two: `western_arabic`, with 1 2 3 on top as on a phone, and `western_arabic_pc`, with 7 8 9 on top
as on a calculator. Both are four keys by four rows:

| | | | |
|---|---|---|---|
| 1 | 2 | 3 | - |
| 4 | 5 | 6 | space |
| 7 | 8 | 9 | delete |
| , | 0, held for + | . | enter |

* No key leaves the pad. There is no key to the letters or to the symbols.
* The field says whether it takes a decimal point and a sign (`NUMBER_DECIMAL`, `NUMBER_SIGNED`).
  The editor decodes both, and nothing reads them, so `,`, `.` and `-` show on every number field,
  a PIN's too.
* The Smartbar shows above the pad. On emulator-5556 it showed word suggestions over a number
  field: the suggestion policy (`lib/rust/crates/nlp/src/policy.rs`, `allowed()`) rules out only
  password fields and text fields that ask for no suggestions, so a number field gets the
  next-word row.
* A date or time field opens the letters, not a pad.

### The phone pads (`phone`, `phone2`)

A phone field opens `phone/telpad`: the same grid, with a key labelled `* #` in place of `,`.
That key opens `phone2/telpad`, whose key labelled `123` comes back:

| | | | |
|---|---|---|---|
| ( | / | ) | - |
| N | pause | , | space |
| * | wait | # | delete |
| 123 | + | . | enter |

### The pad behind the 1 2 3 4 key (`numericAdvanced`)

The bottom row of both symbols pages has a key labelled *1 2 / 3 4* on two lines (code -205),
between `,` and space on the first page. It opens the subtype's `numericAdvanced` layout:
`western_arabic`, `western_arabic_pc` or `bengali` (Bengali digits). The swipe actions that cycle
the keyboard's modes reach it too.

| | | | | | | |
|---|---|---|---|---|---|---|
| +, held for - * / | 1 | 2 | 3 | % | | |
| (, held for [ { | 4 | 5 | 6 | space | | |
| ), held for ] } | 7 | 8 | 9 | delete | | |
| ABC | , | ?123 | 0 | = | . | enter |

The first three rows are five keys and the last is seven. The operators are a narrow column on
the left, the digits wide keys in the middle, and `%`, space and delete a narrow column on the
right. `?123` goes back to the symbols, `ABC` to the letters.

## Gboard's

Gboard 15.1.08 is preinstalled on the emulator image that emulator-5556 runs (`google_apis`,
Android 16, arm64) and was already enabled there; nothing was downloaded. On 2026-12-06 it was
made the keyboard for this look, on the render probe's fields, and then our keyboard was put back
and the device's settings restored from the baseline. No screenshot of it is kept.

### A number field

A number field and a signed decimal field (`number`, and `numberSigned|numberDecimal`) show the
same pad:

| | | | |
|---|---|---|---|
| 1 | 2 | 3 | − |
| 4 | 5 | 6 | space |
| 7 | 8 | 9 | delete |
| , | 0 | . | enter |

* The right-hand column is tinted, as the letters' function keys are.
* Nothing shows above the pad: no toolbar and no suggestions.
* No key leaves the pad.
* The field's flags change nothing: `,`, `.` and `−` show on a plain number field too.

### A phone field

| | | | |
|---|---|---|---|
| 1 | 2 ABC | 3 DEF | − |
| 4 GHI | 5 JKL | 6 MNO | space |
| 7 PQRS | 8 TUV | 9 WXYZ | delete |
| * # | 0 + | . | enter |

Again nothing shows above the pad. `* #` opens a second page with the same keys as ours, row by
row: `( / ) −`, `N Pause , space`, `* Wait # delete` and `123 + . enter`.

### The pad from the symbols page

Gboard's first symbols page ends in `ABC`, `,`, a key labelled *1 2 / 3 4* on two lines, space,
`.` and enter: the same key in the same place as ours. It opens:

| | | | | | | |
|---|---|---|---|---|---|---|
| + − * / ( ), one scrolling column | 1 | 2 | 3 | % | | |
| | 4 | 5 | 6 | space | | |
| | 7 | 8 | 9 | delete | | |
| ABC | , | !?# | 0 | = | . | enter |

* The operators are one column, three rows tall, that scrolls: `+ − * /` show, and `( )` are a
  swipe up away. Each is one tap.
* As on ours, the digits are wide keys and the side columns narrow.
* `!?#` goes back to the symbols, `ABC` to the letters.
* Held, `.` offers `…`, `0` offers nothing, and `,` offers Gboard's settings and its one-handed
  mode, as on its letters.

### Date and time fields

Not seen: the probe has no date or time field. Gboard's component is still
`com.android.inputmethod.latin.LatinIME`, AOSP's keyboard, which has its own pads for date, time
and date-and-time fields; whether Gboard 15.1 opens one is unknown.

## Where they differ

| | Ours | Gboard's |
|---|---|---|
| Number field pad | the same 16 keys; 0 held for + | the same 16 keys; 0 marks nothing |
| Above a number or phone pad | the Smartbar, with word suggestions on a number field | nothing |
| Phone pad | digits alone | each digit with its letters (2 ABC) |
| Second phone page | `( / ) -`, `N pause , space`, `* wait # delete`, `123 + . enter` | the same |
| Advanced pad's operators | `+ ( )` one tap; `- * /` and the brackets held | `+ − * / ( )` one tap each, in a scrolling column |
| Advanced pad's key back to the symbols | `?123` | `!?#` |
| `.` held on the advanced pad | nothing | `…` |
| The key to the advanced pad | *1 2 / 3 4*, between `,` and space | the same |
| Mirrored for a left hand | no | no |

## A left hand

The owner is left-handed. Gboard is the reference for keyboard behaviour, and where a frequent
control sits at one end of a row, the keyboard puts it on the left
([decisions](decisions.md#words-show-in-gboards-row-mirrored-for-a-left-hand-2026-11-16)). The
strip's mic is on the left while *flipToggles* is on, its default, and the row mirrors when it is
off. The letters are not mirrored: delete and enter stay on the right.

On a pad, the frequent controls are delete and enter, and both pads put them in the right-hand
column, under the right thumb. Gboard mirrors none of its pads. Mirroring ours would move that
column to the left edge and the advanced pad's operators to the right, while the digits keep their
order: 1 2 3 left to right, as every pad and phone writes them. FlorisBoard's one-handed mode
already narrows the whole keyboard to either side, a pad too, but only in portrait.

## Questions

1. **Keep the pads' shape, and take Gboard's small details?** Ours already match Gboard's layouts
   in shape. The details are the letters beside the phone digits, `…` on a held `.` on the
   advanced pad, and `!?#` for `?123`.
   *Recommended:* keep the shape and draw no new pad. Take the phone letters and the `…`. Keep
   `?123`: it is the label of the symbols key everywhere else on our keyboard.
2. **How should the advanced pad's operators fit?** Ours puts three in the column and the rest
   behind a hold. Gboard shows six, one tap each, in a column that scrolls.
   *Recommended:* two narrow columns of three, `+ −`, `* /`, `( )`, all showing and none
   scrolling. Each operator is one tap, as on Gboard. The layout files are rows of keys, so a
   scrolling column would be new to them and to the renderer. The brackets `[ { ] }` stay held on
   `(` and `)`. The digits narrow a little to make room.
3. **What shows above a pad?** Ours shows the Smartbar, and on a number field it suggests words
   for a field meant for digits. Gboard shows nothing above its number and phone pads.
   *Recommended:* no word suggestions on number, phone, date or time fields, by ruling those
   classes out in the suggestion policy. Keep the rest of the Smartbar (mic, clipboard, the
   actions) so a pad changes nothing else you know.
4. **Should a number field's flags change the pad?** A field that takes no decimal point or no
   sign could hide `.` and `,`, or `-`, so a PIN shows only digits. Neither keyboard does this now.
   *Recommended:* no, as Gboard. Revisit only if a field you use shows a key that does nothing
   there.
5. **Should a pad mirror for a left hand?** Gboard mirrors none, and our letters keep delete and
   enter on the right.
   *Recommended:* yes, following *flipToggles*, as the strip's row does. With it on, the default,
   the right-hand column (`-` or `%`, space, delete, enter) moves to the left edge and the
   operators to the right. The digits keep their order, and with it off the pads are Gboard's.
   A number is often typed with one thumb, which is the case the mirrored row was made for. If you
   would rather the pads agree with the letters, the answer is no, and one-handed mode on the left
   stays the left hand's way in.
6. **Should date and time fields open a pad?** They open the letters now, and Gboard's behaviour
   was not seen.
   *Recommended:* not yet. Most apps use a picker for dates and times. Settle it after seeing such
   a field, in an app you use, under Gboard.
