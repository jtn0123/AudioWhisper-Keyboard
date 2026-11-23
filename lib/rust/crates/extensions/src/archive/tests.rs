use super::*;
use crate::text;

const ROOT: &str = "/data/user/0/app/cache/import";

fn step(name: &str, path: &str, size: i64, directory: bool) -> (Action, String) {
    let (name, path) = (text(name), text(path));
    let entry = Entry {
        name: &name,
        canonical_path: &path,
        size,
        directory,
    };
    let plan = plan(&text(ROOT), &[entry]);
    (
        plan[0].action,
        String::from_utf16(plan[0].directory).unwrap(),
    )
}

#[test]
fn a_file_without_a_directory_entry_names_its_parent() {
    let at = |rest: &str| format!("{ROOT}/{rest}");
    assert_eq!(
        step("stylesheets/a.json", &at("stylesheets/a.json"), 2, false),
        (Action::Copy, at("stylesheets"))
    );
    assert_eq!(
        step("a/b/c/d.txt", &at("a/b/c/d.txt"), 2, false),
        (Action::Copy, at("a/b/c"))
    );
    // Over the cap the file is still made, empty, so it still needs its parent.
    assert_eq!(
        step("big/x.bin", &at("big/x.bin"), 100_000_001, false),
        (Action::Empty, at("big"))
    );
}

#[test]
fn a_directory_entry_names_itself_and_a_file_at_the_root_names_none() {
    let at = |rest: &str| format!("{ROOT}/{rest}");
    assert_eq!(
        step("a/b/c/", &at("a/b/c"), 0, true),
        (Action::Directory, at("a/b/c"))
    );
    assert_eq!(
        step("x.txt", &at("x.txt"), 1, false),
        (Action::Copy, String::new())
    );
    assert_eq!(
        step("big", &at("big"), 100_000_001, false),
        (Action::Empty, String::new())
    );
}

#[test]
fn a_skipped_entry_names_no_directory() {
    // `..` resolved past the root, an absolute path elsewhere, a sibling sharing the root's
    // prefix, the root itself, and names and paths over their lengths.
    for (name, path, directory) in [
        (
            "../made/escape.txt",
            "/data/user/0/app/cache/made/escape.txt",
            false,
        ),
        ("../made/", "/data/user/0/app/cache/made", true),
        ("x", "/data/user/0/app/cache/import2/x", false),
        ("./", ROOT, true),
        ("/etc/x", "/etc/x", false),
    ] {
        assert_eq!(
            step(name, path, 1, directory),
            (Action::Skip, String::new()),
            "{name}"
        );
    }
    let long = "x".repeat(256);
    assert_eq!(
        step(&long, &format!("{ROOT}/a/{long}"), 1, false),
        (Action::Skip, String::new())
    );
    let deep = format!("{ROOT}/a/{}", "y".repeat(1023 - ROOT.len() - 2));
    assert_eq!(deep.len(), 1024);
    assert_eq!(step("a/y", &deep, 1, false), (Action::Skip, String::new()));
    assert_eq!(step("a/y", &deep[..1023], 1, false).1, format!("{ROOT}/a"));
}

/// Seeded paths of every shape: whatever directory a step names is inside the root, and is the
/// path itself or its parent.
#[test]
fn every_named_directory_is_inside_the_root() {
    let parts = [
        "a", "b", "..", ".", "", ROOT, "/", "import", "import2", "😀",
    ];
    let mut seed = 0x2545_f491_4f6c_dd1d_u64;
    let mut next = |n: usize| {
        seed ^= seed << 13;
        seed ^= seed >> 7;
        seed ^= seed << 17;
        (seed % n as u64) as usize
    };
    let prefix: Vec<u16> = text(&format!("{ROOT}/"));
    for _ in 0..20_000 {
        let path: String = (0..next(6))
            .map(|_| parts[next(parts.len())])
            .collect::<Vec<_>>()
            .join("/");
        let path = if next(2) == 0 {
            format!("{ROOT}/{path}")
        } else {
            path
        };
        let (name, canonical) = (text("n"), text(&path));
        let entry = Entry {
            name: &name,
            canonical_path: &canonical,
            size: 1,
            directory: next(2) == 0,
        };
        let step = plan(&text(ROOT), &[entry])[0];
        if step.directory.is_empty() {
            continue;
        }
        assert!(step.directory.starts_with(&prefix), "{path}");
        assert!(canonical.starts_with(step.directory), "{path}");
        let rest = &canonical[step.directory.len()..];
        assert!(
            rest.is_empty() || (rest[0] == SLASH && !rest[1..].contains(&SLASH)),
            "{path}"
        );
    }
}

#[test]
fn rows_hold_each_action_and_directory() {
    let (a, b) = (text("d/f"), text(&format!("{ROOT}/d/f")));
    let (c, d) = (text("../x"), text("/elsewhere/x"));
    let entries = [
        Entry {
            name: &a,
            canonical_path: &b,
            size: 1,
            directory: false,
        },
        Entry {
            name: &c,
            canonical_path: &d,
            size: 1,
            directory: false,
        },
    ];
    let rows = rows(&text(ROOT), &entries);
    assert_eq!(rows.len(), 2 * wire::extensions::archive_plan::SIZE);
    let strings: Vec<String> = rows
        .iter()
        .map(|t| String::from_utf16(t).unwrap())
        .collect();
    assert_eq!(
        strings,
        [
            "copy".to_string(),
            format!("{ROOT}/d"),
            "skip".into(),
            String::new()
        ]
    );
}
