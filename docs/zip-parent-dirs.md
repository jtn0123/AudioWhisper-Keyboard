# A ZIP without directory entries extracts

2026-11-23. Branch `fix/zip-parent-dirs`, from main a794e7512.

Many zip tools write no entry for a folder, only for the files in it (`zip -D`, and most
libraries unless asked). `ZipUtils.unzip` made a folder only for an explicit folder entry, with
`mkdir`, and copied a file without making its parents. So `stylesheets/x.json` in an archive that
does not list `stylesheets/` failed with `FileNotFoundException`, and a nested folder entry whose
parents were not listed was silently not made. Three places read archives through it, and main
behaved the same in all three:

* **Theme and extension import** failed, and a theme already installed that way fell back to the
  base style without a log line ([phase3-view-root](phase3-view-root.md#device-checks-emulator-5558)).
* **Restore** read such a backup as "could not be read" ([stage4-backup-restore](stage4-backup-restore.md#owed)).
* **The extension editor** and the cache's unzip had the same failure.

## Where the decision lives

Rust already decided which archive entries are written, in `crates/extensions/src/archive.rs`,
which the backup crate reuses. That is where the parent folder is now decided too. The platform
still canonicalizes each entry's path, which is file-system I/O, and copies the bytes.

| Step | Before | Now |
|---|---|---|
| Admission: name ≤ 255 UTF-16 units, canonical path ≤ 1,023, inside the root | Rust | Rust, unchanged |
| Action: skip, directory, copy, or an empty file over 100,000,000 bytes | Rust | Rust, unchanged |
| The folder to make first | none; Kotlin `mkdir` for a folder entry | Rust names it; Kotlin `mkdirs` it |
| Where the bytes go | the raw `dstDir/name` | the canonical path Rust checked |

`ExtensionOp.ARCHIVE` and `BackupOp.ARCHIVE` now answer an `ExtensionArchivePlan` row per entry
(`wire::extensions::archive_plan`): the action, and the canonical folder to make with its parents
before the entry is written. A folder entry names its own path. A file names its parent, or
nothing when that parent is the root, which `unzip` has already made. A skipped entry names
nothing, so an entry that would escape the root (`../x`, `a/../../x`, a sibling sharing the
root's prefix) makes no folder anywhere. The named folder is always inside the root, because
the path it is cut from starts with the root and a slash. Writing to the canonical path rather
than the raw one means the path written is the path checked. It also lets `gone/../x.txt` land at
`x.txt` without `gone/` existing; the raw path needed `gone/` to open.

Containment was already in place and is unchanged: `..`, absolute names and the root's sibling
are skipped, as `phase6_mutation_cases/lib.py`'s five `zip-*` cases still prove. An absolute
name such as `/abs/x` resolves under the root, as `java.io.File(dstDir, name)` always did, and
lands at `abs/x`.

Production Kotlin shrank by one counted line (`ZipUtils.kt`, 131 to 130); the two policy
wrappers kept their counts.

## Proof

### The failing test first

`ZipParentsTest` (5 tests) extracts real ZIPs made without folder entries:

* a theme's `extension.json` and two stylesheets, one nested;
* folder entries whose parents are not listed;
* `..` through a folder that does not exist;
* traversal (`../made/escape.txt`, `a/../../made2/escape.txt`, `../made3/`) beside an absolute
  name and a plain file, asserting that the destination's parent holds nothing but the
  destination, so no folder was made outside it;
* a backup without folder entries, through `BackupPolicy::archive`.

On main's code all 5 failed, each with `FileNotFoundException`. With the fix all 5 pass.

Rust's `archive::tests` (5 tests) check the plan directly: each action's folder, the root's own
files, every skip naming nothing, the 1,023-unit path limit, and a seeded sweep of 20,000 paths
built from `..`, `.`, empty parts, the root, its sibling and a non-BMP character, asserting that
every named folder is inside the root and is the path itself or its parent.

`ExtensionArchiveMatchTest`'s seeded differential (10,000 entry lists) now also states the folder
each entry names, with nested and sibling paths added to its draw.

### Goldens

Two goldens changed, `extension-unzips` and `backup-unzips`. Before writing them, both tests ran
on main's code and on the fix with each answer's label and hash logged (no values). Exactly two
answers differed in each:

| Golden | Answers | Cohort | Main | Fix |
|---|---|---|---|---|
| `extension-unzips` (29) | 18, 19 | 6, `absent/parent.txt` | unzip failed; tree without the file | unzip `ok`; tree with it |
| `backup-unzips` (67) | 51, 52 | 10, `missing/parent/file` | unzip failed; tree without the file | unzip `kotlin.Unit`; tree with it |

The new unzip answers were confirmed as the success values by recomputing their hashes. Every
other answer, including both tests' traversal cohorts, hashed the same. The goldens were then
written from the Rust after review, as
[phase6-kotlin-references](phase6-kotlin-references.md#goldens) describes. For one run with
`REFERENCE_GOLDEN=write`, each test made its tape with `GoldenTape.ofReference(...)`, and it was
then put back. Counts and file sizes are unchanged. Both tests now also assert that the
cohort's file exists. Write them again the same way.

### Mutations

`scripts/zip-parents-mutations.py` has `check_edits()` and calls `check_flag()`. Each case must
fail `ZipParentsTest`, `ExtensionArchiveMatchTest` or `BackupArchiveMatchTest` with the suites
compiled and run, so a fault that breaks the build does not count. A Rust case also runs the
crate's own tests, recorded alongside. Every mutant and restore goes through
`mutation_cases.write`, and every file is restored byte for byte, after which the suites and the
crate's tests must pass.

Run on the fix, rebased on a794e7512 (`python3 -I scripts/zip-parents-mutations.py
build/zip-parents-mutations`, 5 m 47 s): all 8 caught and restored, then the 9 restored tests and
the crate's passed. "Failing" counts the failing tests of `ZipParentsTest` /
`ExtensionArchiveMatchTest` / `BackupArchiveMatchTest`.

| Case | Fault | Failing | Crate tests |
|---|---|---|---|
| `no-parent` | a file never names its parent | 4 / 2 / 1 | fail |
| `root-as-parent` | a file at the root names the root | 0 / 1 / 0 | fail |
| `first-slash` | the parent cut at the first slash, not the last | 4 / 2 / 1 | fail |
| `directory-made-by-none` | a folder entry names nothing | 1 / 1 / 0 | fail |
| `skip-makes-its-path` | a skipped entry names its own path | 1 / 2 / 2 | fail |
| `mkdir-not-mkdirs` | Kotlin makes only the named folder, not its parents | 2 / 0 / 1 | (Kotlin) |
| `no-directory-made` | Kotlin ignores the named folder | 5 / 1 / 2 | (Kotlin) |
| `raw-destination` | Kotlin writes to the raw path, not the canonical one | 1 / 0 / 0 | (Kotlin) |

`root-as-parent` changes nothing on disk, since the root already exists, so only the seeded
differential, which states each decision, catches it. `raw-destination` differs in effect only
for `..` through a folder that does not exist, which `ZipParentsTest` has. Containment, the
lengths and the size cap keep their five cases in `phase6_mutation_cases/lib.py`, which still
apply: the plan's condition kept its text.

### On emulator-5558

The build from this branch (`assembleDebug`, then `scripts/install-dev.sh emulator-5558`), every
touch through agent-device. The theme is a zip made for the check, never a user file: the bundled
Floris Day stylesheet with `--background` #ff00ff and `--surface` #00ffff, as extension
`local.zipparents.probe`, with two entries (`extension.json`, `stylesheets/probe.json`) and no
folder entry. The app's settings file and theme folder were copied off first; the folder was
empty.

* **Import.** Theme, then Go to Theme extensions, Import, Select files and the zip. The import
  screen showed its id, version and one theme, and Import installed it. The import unzips the
  archive to read it, which is the step main's code fails at, then stores a re-packed copy that
  carries a `stylesheets/` entry.
* **Load.** So that loading also met an archive without folder entries, the installed copy was
  replaced with the original zip (the hashes then matched), and the keyboard's process was
  killed. The new process extracted it 2 s after starting, making `stylesheets/` itself. With the
  probe as the day theme and the mode at Always day, the keyboard drew the probe's colours: of
  60,750 pixels sampled below row 1,500, 26,310 were its #00ffff keys and 19,491 its #ff00ff
  background. Only counts were taken; the field was empty.
* **Restored.** The app was force-stopped, the probe removed, the settings file written back (its
  hash matched the copy, `1826bd9c`), the zip deleted from Downloads, and the keyboard set as the
  input method again. On its first start the keyboard writes `smartbar__shared_actions_expanded`
  from the NLP state (`NlpManager`'s `init`), so that key alone differs from the copy
  afterwards, as after any start.

agent-device's `open` set its own helper as the input method twice; `ime set` put the keyboard
back each time. Main's build was not installed for this check. Main's failure on such a zip is
shown on the host (`ZipParentsTest`, 5 of 5 failing) and was seen on this emulator during
[phase3-view-root](phase3-view-root.md#device-checks-emulator-5558).

## Gate

**The gate**, on 94a3a24c2's tree, rebased on a794e7512 (`--stacktrace test :app:lintDebug
:lib:rust:check :app:checkNativeDeclarations :app:checkJvmLedger :app:checkMutationCases
:app:checkComposeFreeRender assembleDebug :app:assembleDebugAndroidTest`): green in 10 m 40 s,
at a load average of 3.2 at its start and 7.7 at its end. Of 365 actionable tasks 74 ran and 291
were up to date; every JVM test task, the cargo tests, clippy, rustfmt, both lints, the four
checks and R8 on the androidTest APK ran. The commit after it changes only Markdown.

| | This branch | Main (a794e7512) |
|---|---|---|
| JVM | 1,062 tests in 262 result files, 0 failures, 0 errors, 0 skipped | 1,057 in 261 |
| Cargo | 1,655 passed, 0 failed, 0 ignored | 1,650 |
| Natives | 464, none hand-written and none mismatched | 464 |
| Ledger | 405 files, 405 rows | 405 |
| Lint | only the allowed IDs: AndroidGradlePluginVersion ×4, NewerVersionAvailable ×3, ChromeOsAbiSupport ×1, GradleDependency ×1 | the same |
| Mutation cases | 34 scripts, every case applies; the check's 38 unit tests pass | 33 |
| The no-Compose check | 96 classes in the render package, 23 from `ImeRoot` files, none naming Compose | the same |
| The androidTest APK | built and shrunk by R8 | the same |

The five new JVM tests are `ZipParentsTest`'s, in one new result file; the five new cargo tests
are `archive::tests`.
