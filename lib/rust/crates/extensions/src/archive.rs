//! The ZIP extraction policy: which entries are written, and which directory each needs first.
//!
//! The platform canonicalizes each entry's path (file-system I/O) and writes the bytes; this
//! decides everything else. An entry is skipped when its name or canonical path is too long or the
//! path is not inside the root, which is what stops `..` and absolute names escaping (zip slip).
//! Sizes above the per-entry cap truncate to an empty file. Duplicate entries are left to the same
//! file I/O as before: the last one written wins.
//!
//! Many archives list no directory entries, so a written entry names the directory to make first,
//! parents and all: a directory entry its own path, a file its parent. That directory is always
//! inside the root, so a skipped entry, which names none, can make nothing outside it.
use crate::Text;

#[derive(Clone, Debug)]
pub struct Entry<'a> {
    pub name: &'a [u16],
    pub canonical_path: &'a [u16],
    pub size: i64,
    pub directory: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Action {
    Skip,
    Directory,
    Copy,
    Empty,
}

impl Action {
    pub fn name(self) -> &'static str {
        match self {
            Self::Skip => wire::extensions::SKIP,
            Self::Directory => wire::extensions::DIRECTORY,
            Self::Copy => wire::extensions::COPY,
            Self::Empty => wire::extensions::EMPTY,
        }
    }
}

/// What to do with one entry, and the canonical directory to make before it, with its parents
/// (empty if none: the root itself, which the platform has already made, or a skipped entry).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Step<'a> {
    pub action: Action,
    pub directory: &'a [u16],
}

pub fn names(entries: &[Text]) -> Vec<bool> {
    entries.iter().map(|name| name.len() <= 255).collect()
}

pub fn plan<'a>(root: &[u16], entries: &[Entry<'a>]) -> Vec<Step<'a>> {
    let mut prefix = root.to_vec();
    prefix.push(SLASH);
    entries
        .iter()
        .map(|entry| {
            let action = if entry.name.len() > 255
                || entry.canonical_path.len() > 1023
                || !entry.canonical_path.starts_with(&prefix)
            {
                Action::Skip
            } else if entry.directory {
                Action::Directory
            } else if entry.size > 100_000_000 {
                Action::Empty
            } else {
                Action::Copy
            };
            Step {
                action,
                directory: directory(root, action, entry.canonical_path),
            }
        })
        .collect()
}

/// The directory to make before an entry of `action` at `path`, as [`Step`] names it.
fn directory<'a>(root: &[u16], action: Action, path: &'a [u16]) -> &'a [u16] {
    match action {
        Action::Skip => &[],
        Action::Directory => path,
        // The path starts with the root and a slash, so its last slash is at the root's end or
        // after it: the parent is the root or a directory inside it.
        Action::Copy | Action::Empty => match path.iter().rposition(|&unit| unit == SLASH) {
            Some(end) if end > root.len() => &path[..end],
            _ => &[],
        },
    }
}

/// The [`plan`] as the wire answers it: an `ExtensionArchivePlan` row per entry.
pub fn rows(root: &[u16], entries: &[Entry<'_>]) -> Vec<Text> {
    use wire::extensions::archive_plan as row;
    plan(root, entries)
        .into_iter()
        .flat_map(|step| {
            let mut fields = vec![Text::new(); row::SIZE];
            fields[row::ACTION] = crate::text(step.action.name());
            fields[row::DIRECTORY] = step.directory.to_vec();
            fields
        })
        .collect()
}

const SLASH: u16 = b'/' as u16;

#[cfg(test)]
mod tests;
