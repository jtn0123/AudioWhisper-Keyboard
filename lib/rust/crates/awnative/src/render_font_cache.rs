//! The renderer's fallback faces kept between processes, for `FontCacheNative`, whose generated
//! entry points call these. `render::font_cache` holds the key rule and the file's format; this
//! reads each listed font's size and time for the key, and reads and writes the file.
//!
//! A file that cannot be read, or that `decode` refuses, reads as no answer, so the app asks the
//! platform again; nothing here throws for a file's contents. The file is written beside itself
//! and renamed over, so a reader sees the old file or the new one. It is not synced: a rename that
//! a power cut leaves pointing at a short file reads as no answer, the same as no file.

use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::time::UNIX_EPOCH;

use render::font_cache::{Face, Listed, decode, encode};

use crate::jni::{Result, decimal, illegal};

/// The largest file read: `font_cache` holds at most 4096 faces, each a line of a path.
const LARGEST: u64 = 1 << 20;

/// The key of the platform's answer for `inputs`, given the fonts it lists: face `faces[i]` of
/// the file `paths[i]`.
pub fn key(inputs: &[Vec<u16>], paths: &[Vec<u16>], faces: &[i32]) -> Result<i64> {
    if paths.len() != faces.len() {
        return Err(illegal("each listed font needs one face"));
    }
    let inputs = inputs.iter().map(|i| text(i)).collect::<Result<Vec<_>>>()?;
    let inputs: Vec<&str> = inputs.iter().map(String::as_str).collect();
    let mut listed = Vec::with_capacity(paths.len());
    for (path, &face) in paths.iter().zip(faces) {
        let path = text(path)?;
        let face = u32::try_from(face).map_err(|_| illegal("a face's index is negative"))?;
        let (size, modified) = stat(Path::new(&path));
        listed.push(Listed {
            path,
            face,
            size,
            modified,
        });
    }
    // The key is the hash's bits; Kotlin carries them as a Long.
    Ok(render::font_cache::key(&inputs, &listed) as i64)
}

/// The faces kept in `file` under `key`, as their paths, their indexes in decimal and their
/// scripts; nothing when the file is missing or refused, or names a file not among `listed`.
pub fn read(file: &[u16], key: i64, listed: &[Vec<u16>]) -> Result<Vec<Vec<Vec<u16>>>> {
    let listed = listed.iter().map(|p| text(p)).collect::<Result<Vec<_>>>()?;
    let listed: Vec<&str> = listed.iter().map(String::as_str).collect();
    let Some(contents) = contents(&PathBuf::from(text(file)?)) else {
        return Ok(Vec::new());
    };
    let Some(faces) = decode(&contents, key as u64, &listed) else {
        return Ok(Vec::new());
    };
    let units = |text: &str| text.encode_utf16().collect::<Vec<u16>>();
    Ok(vec![
        faces.iter().map(|f| units(&f.path)).collect(),
        faces.iter().map(|f| decimal(f.index)).collect(),
        faces
            .iter()
            .map(|f| f.script.map(u16::from).to_vec())
            .collect(),
    ])
}

/// Keeps face `faces[i]` of `paths[i]` for `scripts[i]` in `file` under `key`. False if a face
/// could not be read back or the file could not be written.
pub fn write(
    file: &[u16],
    key: i64,
    paths: &[Vec<u16>],
    faces: &[i32],
    scripts: &[Vec<u16>],
) -> Result<bool> {
    if paths.len() != faces.len() || paths.len() != scripts.len() {
        return Err(illegal("each face needs one path, index and script"));
    }
    let mut kept = Vec::with_capacity(paths.len());
    for ((path, &index), script) in paths.iter().zip(faces).zip(scripts) {
        let (Ok(index), Some(script)) = (u32::try_from(index), code(script)) else {
            return Ok(false);
        };
        kept.push(Face {
            script,
            index,
            path: text(path)?,
        });
    }
    let Some(contents) = encode(key as u64, &kept) else {
        return Ok(false);
    };
    Ok(replace(&PathBuf::from(text(file)?), &contents))
}

/// `units` as text; a lone surrogate is refused.
fn text(units: &[u16]) -> Result<String> {
    String::from_utf16(units).map_err(|_| illegal("not text"))
}

/// A script's four letters, or `None` if it is not four ASCII characters.
fn code(units: &[u16]) -> Option<[u8; 4]> {
    let units = <[u16; 4]>::try_from(units).ok()?;
    let mut code = [0; 4];
    for (byte, unit) in code.iter_mut().zip(units) {
        *byte = u8::try_from(unit).ok().filter(u8::is_ascii)?;
    }
    Some(code)
}

/// The size and modification time of `path` in nanoseconds since the epoch; 0 for what cannot be
/// read, which the key then holds as it is.
fn stat(path: &Path) -> (u64, i64) {
    let Ok(metadata) = fs::metadata(path) else {
        return (0, 0);
    };
    let modified = metadata
        .modified()
        .ok()
        .and_then(|time| time.duration_since(UNIX_EPOCH).ok())
        .and_then(|since| i64::try_from(since.as_nanos()).ok())
        .unwrap_or(0);
    (metadata.len(), modified)
}

/// The file's text, unless it is missing, unreadable, larger than [`LARGEST`] or not UTF-8.
fn contents(path: &Path) -> Option<String> {
    let file = fs::File::open(path).ok()?;
    let mut contents = String::new();
    // One byte past the largest, to tell a file of exactly that size from a larger one.
    file.take(LARGEST + 1).read_to_string(&mut contents).ok()?;
    (contents.len() as u64 <= LARGEST).then_some(contents)
}

/// Writes `contents` beside `path` and renames it over, so a reader never sees half of it.
fn replace(path: &Path, contents: &str) -> bool {
    let mut beside = path.as_os_str().to_owned();
    beside.push(".tmp");
    let beside = PathBuf::from(beside);
    if fs::write(&beside, contents).is_ok() && fs::rename(&beside, path).is_ok() {
        return true;
    }
    // What a failed write or rename left beside it, if anything; there may be nothing to remove.
    let _ = fs::remove_file(&beside);
    false
}

#[cfg(test)]
mod tests {
    use std::sync::atomic::{AtomicU32, Ordering};

    use super::*;

    type Rows = Vec<Vec<Vec<u16>>>;

    /// A directory of its own for one test, removed when it ends.
    struct Dir(PathBuf);

    impl Dir {
        fn new() -> Self {
            static NEXT: AtomicU32 = AtomicU32::new(0);
            let name = format!(
                "aw-font-cache-{}-{}",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            );
            let dir = std::env::temp_dir().join(name);
            fs::create_dir_all(&dir).expect("a temporary directory");
            Self(dir)
        }

        fn font(&self, name: &str, bytes: usize) -> Vec<u16> {
            let path = self.0.join(name);
            fs::write(&path, vec![0u8; bytes]).expect("a font file");
            units(path.to_str().expect("a UTF-8 path"))
        }

        fn file(&self) -> Vec<u16> {
            units(
                self.0
                    .join("renderer-fonts")
                    .to_str()
                    .expect("a UTF-8 path"),
            )
        }
    }

    impl Drop for Dir {
        fn drop(&mut self) {
            fs::remove_dir_all(&self.0).expect("the temporary directory goes");
        }
    }

    fn units(text: &str) -> Vec<u16> {
        text.encode_utf16().collect()
    }

    fn inputs() -> Vec<Vec<u16>> {
        ["fingerprint", "icu", "locales", "probe"]
            .map(units)
            .to_vec()
    }

    #[test]
    fn faces_written_read_back_under_their_key() {
        let dir = Dir::new();
        let (arabic, cjk) = (dir.font("Arabic.ttf", 10), dir.font("CJK.ttc", 20));
        let listed = vec![arabic.clone(), cjk.clone(), cjk.clone()];
        let key = key(&inputs(), &listed, &[0, 0, 2]).expect("a key");
        let (paths, faces, scripts) = (
            vec![arabic, cjk.clone(), cjk],
            vec![0, 2, 0],
            ["Arab", "Hani", "Hira"].map(units).to_vec(),
        );
        assert!(write(&dir.file(), key, &paths, &faces, &scripts).expect("written"));
        let read = read(&dir.file(), key, &listed).expect("read");
        let indexes = ["0", "2", "0"].map(units).to_vec();
        assert_eq!(read, vec![paths, indexes, scripts]);
        // Nothing is left beside the file.
        let names = fs::read_dir(&dir.0).expect("listed").count();
        assert_eq!(names, 3, "two fonts and the file");
    }

    #[test]
    fn no_file_and_a_refused_file_read_as_no_answer() {
        let dir = Dir::new();
        let font = dir.font("Arabic.ttf", 10);
        let key = key(&inputs(), std::slice::from_ref(&font), &[0]).expect("a key");
        assert_eq!(
            read(&dir.file(), key, std::slice::from_ref(&font)).expect("read"),
            Rows::new()
        );
        let scripts = vec![units("Arab")];
        assert!(
            write(
                &dir.file(),
                key,
                std::slice::from_ref(&font),
                &[0],
                &scripts
            )
            .expect("written")
        );
        let other = read(&dir.file(), key ^ 1, &[font]).expect("read");
        assert_eq!(other, Rows::new());
    }

    #[test]
    fn an_answer_with_no_faces_is_not_no_answer() {
        let dir = Dir::new();
        assert!(write(&dir.file(), 7, &[], &[], &[]).expect("written"));
        assert_eq!(
            read(&dir.file(), 7, &[]).expect("read"),
            vec![Vec::<Vec<u16>>::new(); 3]
        );
    }

    /// An updated font is a new file or a changed one: either gives another key.
    #[test]
    fn the_key_changes_when_a_font_file_does() {
        let dir = Dir::new();
        let font = dir.font("Arabic.ttf", 10);
        let fonts = std::slice::from_ref(&font);
        let before = key(&inputs(), fonts, &[0]).expect("a key");
        assert_eq!(key(&inputs(), fonts, &[0]).expect("a key"), before);
        dir.font("Arabic.ttf", 11);
        assert_ne!(key(&inputs(), fonts, &[0]).expect("a key"), before);
        let gone = units(dir.0.join("Gone.ttf").to_str().expect("a UTF-8 path"));
        assert_ne!(key(&inputs(), &[gone], &[0]).expect("a key"), before);
    }

    #[test]
    fn a_face_that_cannot_be_kept_writes_nothing() {
        let dir = Dir::new();
        let font = dir.font("Arabic.ttf", 10);
        for (index, script) in [
            (-1, "Arab"),
            (0, "Ara"),
            (0, "Arabs"),
            (0, "arab"),
            (0, "Ar\u{e9}b"),
        ] {
            let written = write(
                &dir.file(),
                1,
                std::slice::from_ref(&font),
                &[index],
                &[units(script)],
            );
            assert!(!written.expect("no error"), "{index} {script}");
        }
        assert!(fs::metadata(PathBuf::from(text(&dir.file()).expect("text"))).is_err());
    }

    #[test]
    fn a_file_that_cannot_be_written_is_false() {
        let dir = Dir::new();
        let file = units(
            dir.0
                .join("missing")
                .join("renderer-fonts")
                .to_str()
                .expect("UTF-8"),
        );
        assert!(!write(&file, 1, &[], &[], &[]).expect("no error"));
    }

    #[test]
    fn a_file_larger_than_any_answer_is_not_read() {
        let dir = Dir::new();
        let path = PathBuf::from(text(&dir.file()).expect("text"));
        fs::write(&path, vec![b'a'; LARGEST as usize + 1]).expect("written");
        assert_eq!(contents(&path), None);
        fs::write(&path, vec![b'a'; LARGEST as usize]).expect("written");
        assert_eq!(contents(&path).map(|c| c.len()), Some(LARGEST as usize));
    }

    #[test]
    fn mismatched_lists_are_refused() {
        assert!(key(&inputs(), &[units("/a")], &[]).is_err());
        assert!(write(&units("/f"), 1, &[units("/a")], &[0], &[]).is_err());
        assert!(key(&inputs(), &[units("/a")], &[-1]).is_err());
    }
}
