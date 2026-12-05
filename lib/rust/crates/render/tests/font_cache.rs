//! E73: the renderer's fallback faces kept between processes (`render::font_cache`). A file is used
//! only for the font set it was written for, and only whole: anything else sends the app back to
//! the platform, which is slow but never wrong.
use render::font_cache::{Face, Listed, decode, encode, key};

const INPUTS: [&str; 4] = ["fingerprint", "icu 76.1 unicode 16.0", "locales", "probe 1"];

fn listed() -> Vec<Listed> {
    let font = |path: &str, face, size| Listed {
        path: path.into(),
        face,
        size,
        modified: 1_700_000_000_000_000_000,
    };
    vec![
        font("/system/fonts/Roboto-Regular.ttf", 0, 1_000),
        font("/system/fonts/NotoNaskhArabicUI-Regular.ttf", 0, 2_000),
        font("/system/fonts/NotoSansCJK-Regular.ttc", 0, 3_000),
        font("/system/fonts/NotoSansCJK-Regular.ttc", 2, 3_000),
        font("/data/fonts/files/~~a b/NotoColorEmoji.ttf", 0, 4_000),
    ]
}

fn paths(listed: &[Listed]) -> Vec<&str> {
    listed.iter().map(|f| f.path.as_str()).collect()
}

fn face(script: &[u8; 4], index: u32, path: &str) -> Face {
    Face {
        script: *script,
        index,
        path: path.into(),
    }
}

fn faces() -> Vec<Face> {
    vec![
        face(b"Arab", 0, "/system/fonts/NotoNaskhArabicUI-Regular.ttf"),
        face(b"Hani", 2, "/system/fonts/NotoSansCJK-Regular.ttc"),
        face(b"Hira", 0, "/system/fonts/NotoSansCJK-Regular.ttc"),
        // A path with a space, as an updated font's directory can have.
        face(b"Zsye", 0, "/data/fonts/files/~~a b/NotoColorEmoji.ttf"),
    ]
}

fn written() -> (u64, String) {
    let key = key(&INPUTS, &listed());
    (
        key,
        encode(key, &faces()).expect("well-formed faces are written"),
    )
}

#[test]
fn a_file_reads_back_as_written() {
    let (key, text) = written();
    let listed = listed();
    assert_eq!(decode(&text, key, &paths(&listed)), Some(faces()));
}

#[test]
fn an_answer_with_no_faces_reads_back() {
    let key = key(&INPUTS, &listed());
    let text = encode(key, &[]).expect("no faces is an answer");
    assert_eq!(decode(&text, key, &[]), Some(Vec::new()));
}

#[test]
fn the_key_does_not_depend_on_the_order_fonts_are_listed_in() {
    let mut reversed = listed();
    reversed.reverse();
    assert_eq!(key(&INPUTS, &listed()), key(&INPUTS, &reversed));
}

/// A new fingerprint (an OTA), new ICU data (an i18n module update), new locales or a new
/// question each give another key.
#[test]
fn the_key_changes_with_each_input() {
    let base = key(&INPUTS, &listed());
    for at in 0..INPUTS.len() {
        let mut inputs = INPUTS;
        let changed = format!("{} changed", INPUTS[at]);
        inputs[at] = &changed;
        assert_ne!(key(&inputs, &listed()), base, "input {at}");
    }
    // The inputs are kept apart: two inputs are not their concatenation.
    assert_ne!(key(&["ab", "c"], &[]), key(&["a", "bc"], &[]));
    assert_ne!(key(&["abc"], &[]), key(&["ab", "c"], &[]));
}

/// A font added, removed, moved, or replaced in place gives another key.
#[test]
fn the_key_changes_with_the_fonts() {
    let base = key(&INPUTS, &listed());
    let changed: [fn(&mut Vec<Listed>); 6] = [
        |l| {
            l.push(Listed {
                path: "/data/fonts/files/~~c/New.ttf".into(),
                face: 0,
                size: 1,
                modified: 1,
            })
        },
        |l| {
            l.pop();
        },
        |l| l[1].path = "/system/fonts/NotoNaskhArabicUI-Bold.ttf".into(),
        |l| l[3].face = 3,
        |l| l[1].size += 1,
        |l| l[1].modified += 1,
    ];
    for (at, change) in changed.iter().enumerate() {
        let mut fonts = listed();
        change(&mut fonts);
        assert_ne!(key(&INPUTS, &fonts), base, "change {at}");
    }
}

#[test]
fn a_file_for_another_font_set_is_not_read() {
    let (key, text) = written();
    let listed = listed();
    assert_eq!(decode(&text, key ^ 1, &paths(&listed)), None);
}

#[test]
fn a_file_of_another_version_is_not_read() {
    let (key, text) = written();
    let listed = listed();
    let other = text.replacen(
        &format!("aw-renderer-fonts {}", render::font_cache::VERSION),
        &format!("aw-renderer-fonts {}", render::font_cache::VERSION + 1),
        1,
    );
    assert_ne!(other, text);
    assert_eq!(decode(&other, key, &paths(&listed)), None);
}

/// A write cut short at any byte, by a full disk or a crash, is not read.
#[test]
fn no_part_of_a_file_is_read() {
    let (key, text) = written();
    let listed = listed();
    for end in 0..text.len() {
        if text.is_char_boundary(end) {
            assert_eq!(
                decode(&text[..end], key, &paths(&listed)),
                None,
                "{end} bytes"
            );
        }
    }
}

#[test]
fn a_file_with_more_after_its_end_is_not_read() {
    let (key, text) = written();
    let listed = listed();
    for extra in ["\n", "end\n", "x"] {
        assert_eq!(
            decode(&format!("{text}{extra}"), key, &paths(&listed)),
            None,
            "{extra:?}"
        );
    }
}

#[test]
fn a_file_whose_count_differs_from_its_faces_is_not_read() {
    let (key, text) = written();
    let listed = listed();
    for count in [3, 5, 0] {
        let other = text.replacen("faces 4\n", &format!("faces {count}\n"), 1);
        assert_ne!(other, text);
        assert_eq!(decode(&other, key, &paths(&listed)), None, "{count}");
    }
}

/// A face whose file the platform no longer lists is not read, even under the right key.
#[test]
fn a_face_in_a_file_no_longer_listed_is_not_read() {
    let (key, text) = written();
    let mut listed = listed();
    listed.retain(|f| !f.path.contains("Arabic"));
    assert_eq!(decode(&text, key, &paths(&listed)), None);
}

#[test]
fn a_malformed_face_is_not_read() {
    let (key, text) = written();
    let listed = listed();
    let line = "Arab 0 /system/fonts/NotoNaskhArabicUI-Regular.ttf";
    assert!(text.contains(line));
    let bad = [
        "arab 0 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "ARAB 0 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Ara 0 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Ar4b 0 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Arab -1 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Arab +0 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Arab 00 /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Arab x /system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Arab 0 system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "Arab 0",
        "Arab",
    ];
    for bad in bad {
        let other = text.replacen(line, bad, 1);
        assert_eq!(decode(&other, key, &paths(&listed)), None, "{bad}");
    }
}

#[test]
fn a_face_that_could_not_be_read_back_is_not_written() {
    let bad = [
        face(b"arab", 0, "/system/fonts/A.ttf"),
        face(b"Ar4b", 0, "/system/fonts/A.ttf"),
        face(b"Arab", 0, "system/fonts/A.ttf"),
        face(b"Arab", 0, "/"),
        face(b"Arab", 0, "/system/fonts/A\n.ttf"),
        face(b"Arab", 0, "/system/fonts/A\r.ttf"),
    ];
    for bad in bad {
        assert_eq!(encode(1, std::slice::from_ref(&bad)), None, "{bad:?}");
    }
}
