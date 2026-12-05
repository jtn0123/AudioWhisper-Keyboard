//! ProjectLicenseScreen drawn natively: the asset asked for once, the unwrapped text scrolling
//! both ways with each axis clamped, long-press word selection, handles dragged across lines and
//! past the edges, Select all and Copy, the toolbar's place, TalkBack's selection and traversal,
//! the error text and the saved scrolls.
mod accessibility;
mod common;
mod loading;
mod scrolling;
mod selecting;
