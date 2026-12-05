//! The platform's fallback faces, as it last answered for this device's font set, kept in the
//! app's files so that a new process need not ask again.
//!
//! The app's `RendererFonts` asks the platform which face its own fallback draws each script
//! with, by shaping a sample of every script (docs/script-fallback.md). In a process that has just
//! started that takes 0.7 to 1.2 s on the emulator, and the keyboard's first frame waited for it
//! (docs/fresh-process-start.md). The answer changes only when what it was asked of changes, so
//! it is kept under a key made of all of that ([`key`]):
//!
//! * the build's fingerprint, which an OTA changes, and with it `fonts.xml`'s fallback order;
//! * the ICU and Unicode versions the samples are drawn from, which an update of the i18n module
//!   can change without an OTA;
//! * the default locales, which choose among a CJK collection's faces;
//! * the question itself: the weights it shapes at, its sample size and its revision;
//! * every font the platform lists: its file, face, size and modification time. An updated font
//!   (Android 12's updatable fonts) is installed as a new file, and a file replaced in place keeps
//!   its path but not its size and time.
//!
//! The file holds the key and each face's script, index and path, nothing else ([`encode`]). It is
//! used only if every line of it is well formed, its key is this font set's, and every face is in
//! a file the platform lists now ([`decode`]). Otherwise the app asks the platform again.

/// The file's format. A file of another version is not read.
pub const VERSION: u32 = 1;

/// The most faces a file may hold: the emulator's answer has about 150.
const MOST: usize = 4096;

/// A font the platform lists, as the key sees it.
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub struct Listed {
    pub path: String,
    /// The face's index in its file.
    pub face: u32,
    /// The file's size in bytes; 0 for a file that could not be read.
    pub size: u64,
    /// The file's modification time in nanoseconds since the epoch; 0 for a file that could not
    /// be read.
    pub modified: i64,
}

/// A face the platform falls back to for one script.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Face {
    /// The ISO 15924 code: `Arab`, `Hani` and so on.
    pub script: [u8; 4],
    /// The face's index in its file.
    pub index: u32,
    /// The file's absolute path.
    pub path: String,
}

/// The key of the answer the platform gives for `inputs`, everything the question depends on
/// besides the fonts, and the fonts it `listed`, in any order.
pub fn key(inputs: &[&str], listed: &[Listed]) -> u64 {
    let mut hash = Fnv::default();
    hash.number(u64::from(VERSION));
    hash.number(inputs.len() as u64);
    for input in inputs {
        hash.text(input);
    }
    let mut fonts: Vec<&Listed> = listed.iter().collect();
    fonts.sort();
    hash.number(fonts.len() as u64);
    for font in fonts {
        hash.text(&font.path);
        hash.number(u64::from(font.face));
        hash.number(font.size);
        hash.number(font.modified as u64);
    }
    hash.0
}

/// The file for `faces` under `key`, or `None` if a face could not be read back: a script that is
/// not four letters, or a path that is not absolute or has a line break in it.
pub fn encode(key: u64, faces: &[Face]) -> Option<String> {
    if faces.len() > MOST {
        return None;
    }
    let mut text = format!(
        "aw-renderer-fonts {VERSION}\nkey {key:016x}\nfaces {}\n",
        faces.len()
    );
    for face in faces {
        if !script(&face.script) || !path(&face.path) {
            return None;
        }
        let script = std::str::from_utf8(&face.script).ok()?;
        text.push_str(&format!("{script} {} {}\n", face.index, face.path));
    }
    text.push_str("end\n");
    Some(text)
}

/// The faces in the file `text`, if it is whole and well formed, its key is `key`, and each face
/// is in one of the files the platform `listed`.
pub fn decode(text: &str, key: u64, listed: &[&str]) -> Option<Vec<Face>> {
    let mut lines = text.strip_suffix('\n')?.split('\n');
    if lines.next()? != format!("aw-renderer-fonts {VERSION}") {
        return None;
    }
    if lines.next()? != format!("key {key:016x}") {
        return None;
    }
    let count: usize = number(lines.next()?.strip_prefix("faces ")?)?;
    if count > MOST {
        return None;
    }
    let mut faces = Vec::with_capacity(count);
    for _ in 0..count {
        let face = self::face(lines.next()?)?;
        if !listed.contains(&face.path.as_str()) {
            return None;
        }
        faces.push(face);
    }
    if lines.next()? != "end" || lines.next().is_some() {
        return None;
    }
    Some(faces)
}

/// A face's line: its script, index and path.
fn face(line: &str) -> Option<Face> {
    let mut parts = line.splitn(3, ' ');
    let script = <[u8; 4]>::try_from(parts.next()?.as_bytes()).ok()?;
    let index = number(parts.next()?)?;
    let path = parts.next()?;
    (self::script(&script) && self::path(path)).then(|| Face {
        script,
        index,
        path: path.to_owned(),
    })
}

/// Whether `code` is an ISO 15924 code: a capital and three small letters.
fn script(code: &[u8; 4]) -> bool {
    code[0].is_ascii_uppercase() && code[1..].iter().all(u8::is_ascii_lowercase)
}

/// Whether `path` is absolute and on one line.
fn path(path: &str) -> bool {
    path.len() > 1 && path.starts_with('/') && !path.contains(['\n', '\r'])
}

/// A number written as [`encode`] writes it: digits only, without a sign or a leading zero.
fn number<T: std::str::FromStr + ToString>(text: &str) -> Option<T> {
    let value = text.parse::<T>().ok()?;
    (value.to_string() == text).then_some(value)
}

/// FNV-1a over 64 bits: stable across builds and toolchains, unlike std's `DefaultHasher`, so a
/// file written by one build is read by the next.
#[derive(Debug)]
struct Fnv(u64);

impl Default for Fnv {
    fn default() -> Self {
        Self(0xcbf2_9ce4_8422_2325)
    }
}

impl Fnv {
    fn bytes(&mut self, bytes: &[u8]) {
        for &byte in bytes {
            self.0 = (self.0 ^ u64::from(byte)).wrapping_mul(0x0000_0100_0000_01b3);
        }
    }

    fn number(&mut self, value: u64) {
        self.bytes(&value.to_le_bytes());
    }

    /// `text` after its length, so that no two lists of texts hash the same bytes.
    fn text(&mut self, text: &str) {
        self.number(text.len() as u64);
        self.bytes(text.as_bytes());
    }
}
