# To do

The owner's list of features and fixes still wanted, newest last. The path for moving code to
Rust is [all-rust.md](all-rust.md); this page is for what the keyboard should do. Under the
[Compose freeze](compose-removal.md#the-freeze) every item here is built in Rust only.
(`ROADMAP.md` is upstream FlorisBoard's and is not ours.)

## Features

* **Number pad** (2026-11-21). A proper number pad; check Gboard's first, as the reference.
  What exists now is FlorisBoard's: the `numericAdvanced` layouts (`western_arabic`,
  `western_arabic_pc`, `bengali`) behind the key with code -205 on the symbols pages, and the
  `numeric` layouts that number fields open on their own. Details to settle with the owner
  before building: [number-pad-proposal](number-pad-proposal.md) compares them with Gboard's and
  asks six questions, each with a recommended answer.
