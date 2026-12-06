//! The theme editor's shell (stage4-theme-editor.md, part 2): loading a component from the
//! extension editor's workspace, the stylesheet error page, the rules in `compare_order` with
//! their properties, the rule and meta editors, Delete with Undo, Duplicate, fine-tune, Save and
//! Back's discard question, and the draft kept across a saved state; the property editor (part 3):
//! its value kinds, a static colour through the colour picker, the dynamic colours' swatches,
//! every kind's value icon, the low contrast note, a font's source sets, the Errors box and the
//! live preview; and the code editor (part 3): a rule's codes, *record a key* and the key data
//! preview.
mod codes;
mod colour;
mod common;
mod contrast;
mod dynamic;
mod form;
mod icons;
mod meta;
mod names;
mod preview;
mod property;
mod props;
mod rules;
mod saved;
mod sets;
mod values;
