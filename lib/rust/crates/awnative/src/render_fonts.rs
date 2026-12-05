//! The platform's fallback faces for `render::create`: each file mapped once per process and
//! shared by every renderer, since one CJK collection is 32 MB and a keyboard has three renderers.
use crate::jni::{Result, illegal};
use render::text::{Fallback, FontBlob};
use std::collections::HashMap;
use std::sync::{Arc, Mutex, OnceLock};

/// The face `faces[i]` of the file `paths[i]` for the script `scripts[i]`, each an ISO 15924 code.
/// A file that cannot be opened is left out: one unreadable font costs its script's characters,
/// not the renderer.
pub(crate) fn fallbacks(
    paths: &[Vec<u16>],
    faces: &[i32],
    scripts: &[Vec<u16>],
) -> Result<Vec<Fallback>> {
    if faces.len() != paths.len() || scripts.len() != paths.len() {
        return Err(illegal(
            "fallback fonts, faces and scripts differ in length",
        ));
    }
    let mut out = Vec::with_capacity(paths.len());
    for ((path, &face), script) in paths.iter().zip(faces).zip(scripts) {
        let path = String::from_utf16(path).map_err(|_| illegal("invalid font path"))?;
        let script = String::from_utf16(script).ok();
        let script = script
            .as_deref()
            .and_then(|s| <[u8; 4]>::try_from(s.as_bytes()).ok());
        let script = script.ok_or_else(|| illegal("a script is not a four-letter code"))?;
        let index = u32::try_from(face).map_err(|_| illegal("negative font face"))?;
        let Some(font) = mapped(&path) else {
            continue;
        };
        out.push(Fallback {
            font,
            index,
            script,
        });
    }
    Ok(out)
}

/// The font file at `path`, mapped the first time any renderer asks for it.
fn mapped(path: &str) -> Option<FontBlob> {
    static MAPPED: OnceLock<Mutex<HashMap<String, FontBlob>>> = OnceLock::new();
    let mut files = MAPPED
        .get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    if let Some(blob) = files.get(path) {
        return Some(blob.clone());
    }
    let file = std::fs::File::open(path).ok()?;
    // SAFETY: the platform's font files are never written in place: the system partitions are
    // read-only, and an updated font is installed as a new file. A test's fixture is not changed
    // while it runs.
    let map = unsafe { memmap2::Mmap::map(&file) }.ok()?;
    let blob = FontBlob::new(Arc::new(map));
    files.insert(path.to_owned(), blob.clone());
    Some(blob)
}

#[cfg(test)]
mod tests {
    use super::fallbacks;

    const HEBREW: &str = concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/../render/tests/fixtures/noto-sans-hebrew-subset.ttf"
    );

    fn utf16(s: &str) -> Vec<u16> {
        s.encode_utf16().collect()
    }

    #[test]
    fn each_face_is_mapped_once_and_shared() {
        let paths = [utf16(HEBREW), utf16(HEBREW)];
        let scripts = [utf16("Hebr"), utf16("Hebr")];
        let faces = fallbacks(&paths, &[0, 0], &scripts).unwrap();
        assert_eq!(faces.len(), 2);
        assert_eq!(faces[0].font.id(), faces[1].font.id());
        let again = fallbacks(&paths[..1], &[0], &scripts[..1]).unwrap();
        assert_eq!(again[0].font.id(), faces[0].font.id());
        assert_eq!((faces[0].index, &faces[0].script), (0, b"Hebr"));
    }

    #[test]
    fn an_unreadable_file_is_left_out() {
        let paths = [utf16("/nonexistent/font.ttf"), utf16(HEBREW)];
        let scripts = [utf16("Arab"), utf16("Hebr")];
        let faces = fallbacks(&paths, &[0, 0], &scripts).unwrap();
        assert_eq!(faces.len(), 1);
        assert_eq!(&faces[0].script, b"Hebr");
    }

    #[test]
    fn malformed_arrays_are_refused() {
        let path = [utf16(HEBREW)];
        assert!(fallbacks(&path, &[0, 1], &[utf16("Hebr")]).is_err());
        assert!(fallbacks(&path, &[0], &[]).is_err());
        assert!(fallbacks(&path, &[0], &[utf16("Hebrew")]).is_err());
        assert!(fallbacks(&path, &[-1], &[utf16("Hebr")]).is_err());
    }
}
