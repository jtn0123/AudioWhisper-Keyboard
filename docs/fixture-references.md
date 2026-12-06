# Fixture reference check (E90, E91)

2026-12-05. Branch `chore/fixture-reference-check`, from 7587aed67. No device. Two checks that the
settings device runs ([settings-device-runs](settings-device-runs.md#what-is-new)) showed were
owed: a build check that a fixture's tests find what they call in the app R8 shrank (E90), and a
check of what a failed settings step leaves on the device (E91).

1. [Why](#why)
2. [What the reference check does](#what-the-reference-check-does)
3. [Where it runs](#where-it-runs)
4. [Each fixture](#each-fixture)
5. [The other tests' references](#the-other-tests-references)
6. [What a failed step leaves (E91)](#what-a-failed-step-leaves-e91)
7. [The icons fixture's drawables (E97)](#the-icons-fixtures-drawables-e97)
8. [Owed](#owed)

## Why

A fixture build (`-P<name>Fixture=true`) shrinks the debug app with R8 and keeps what that
fixture's tests need through its own keep file (`app/<name>-fixture.pro`; the renderer's is
`acceptance-fixture.pro`). Its test APK runs in the app's process and calls the shrunk app
directly. So a method R8 inlined and removed is found only on the device: settings run 1 stopped
on a `NoSuchMethodError` for `ThemeManager.ThemeInfo`'s name getter
([settings-device-runs, what failed](settings-device-runs.md#what-failed-and-why)).

After run 1, a one-off comparison of the two APKs' dex listed 70 references the app does not define
on the class named. Most are defined on a supertype, and that comparison could not tell which.

## What the reference check does

`scripts/fixture_references.py`, for one or more fixtures and the APK pair the build wrote:

1. `dexdump` lists both APKs' classes. Each app class that is not also in the test APK becomes a
   class-file stub: its access flags, superclass, interfaces, fields and methods, and no code (a
   concrete method is written `native`, and the static initialiser is left out). The stubs are
   needed because R8's `TraceReferences` reads its target only as class files. Given the APK it
   ignores it, and reports every app class missing; given a `.dex` it refuses ("Unsupported source
   file type"). R8's own conversion of the app's dex to class files stops at its array
   initialisers (`NewArrayFilledData`).
2. `TraceReferences --check` runs with the test APK as its source, the stubs as its target and the
   SDK's `android.jar` as its library. It resolves each reference the runtime's way, through
   superclasses and interfaces, and names each class, field and method it cannot find. It runs
   from the R8 that AGP builds with (its builder jar, R8 9.5.29), found through
   `com.android.tools.r8.Version` in `app/build.gradle.kts`.
3. A miss counts when it is called from one of the fixture's own test classes: the project classes
   in the test APK (`com.jtn0123.audiowhisper`, `dev.patrickgold`) that its entry classes reach,
   following the class names in their code. Library code in the test APK, `androidx.test` and the
   like, is not followed: 22 to 26 misses per build are in it, counted and not checked.
4. Every target counts, not only the app's own packages. A member the app's copy of a library
   defines is checked too, such as `getOnBackPressedDispatcher`, which `FlorisAppActivity` inherits
   from androidx.
5. A fence: the walk does not enter another fixture's entry package unless that fixture is set as
   well. The renderer's instrumentation has two modes, `-e boundaries` and `-e a1`, that replay the
   suggest fixture's tests, and they run only on the build that sets both (stage2-consolidation,
   [C3](stage2-consolidation.md#c3-retain-the-measured-android-traversal-boundary)).
   So code two fixtures call belongs in a package of neither's: the settings fixture's calls
   into `render.AcceptanceProbe` went unchecked while R8 removed what they called (E19,
   [backup-restore-device](backup-restore-device.md#what-the-device-showed)). They are in
   `acceptance.UtilityCases` now.

| Fixture | Entry classes |
| --- | --- |
| settings | `settingsui.SettingsInstrumentation` |
| tts | `reader.TtsInstrumentation` |
| dictation | `dictation.DictationInstrumentation` |
| renderer | `render.FixtureInstrumentation` |
| suggest | `suggest.A1Instrumentation` |
| stores | `stores.StoresBackupDeviceTest`, `stores.StoresMigrationDeviceTest` |
| icons | `icons.IconGoldenDump` |
| palette | `render.PaletteArtDiff` |

The entries are the instrumentation `app/build.gradle.kts` picks for the fixture, or the classes
its script runs with `-e class` under the default runner. Not covered: the GIF fixture, which is an
app-side receiver with no tests and no keep file, and `jniFree`.

The script prints one line of counts as JSON, then one line per miss: its kind, the member and the
test class that calls it, all code names. It exits 1 on any miss in the fixture's own tests.
`--list-other` also lists the misses in project test classes the fixture does not run.

## Where it runs

* **On every fixture build of the test APK.** When any `-P<name>Fixture=true` is set,
  `assembleDebugAndroidTest` is finalized by `:app:checkFixtureReferences`, for each fixture set.
  So the scripts that build a fixture's two APKs (`icon-golden.sh`, `palette-art.sh`,
  `settings-device-tests.sh`, `dictation-mutations.py`, `store-mutations.py`) stop on a miss before
  anything is installed, and a script that takes a fixture build made by hand gets the check when
  that build is made.
* **On its own:** `./gradlew -P<name>Fixture=true :app:checkFixtureReferences`. Without a fixture
  property it fails, saying it needs a fixture build.
* **Not in the gate**, which makes no fixture build. The gate's `test` runs the script's 19 unit
  tests (`:app:testFixtureReferences`), and the 11 of E91 below (`:app:testSettingsBaseline`).

The proof is a mutant. With the `ThemeInfo` line removed from `settings-fixture.pro`, the settings
fixture build failed in `checkFixtureReferences` with one miss, `ThemeManager$ThemeInfo.getName()`
called from `SettingsOtherThemeDevice`: run 1's `NoSuchMethodError`, found without a device. With
the line back, it passes.

## Each fixture

Each fixture built on its own, and the renderer and suggest fixtures built together, as their
combined device run does.

| Fixture | App classes | Its test classes | Misses |
| --- | ---: | ---: | ---: |
| settings | 16,382 | 216 | 0 |
| tts | 13,669 | 20 | 0 |
| dictation | 13,811 | 29 | 0 |
| renderer | 13,672 | 20 | 0 |
| suggest | 13,894 | 32 | 0 |
| renderer and suggest | 13,900 | 45 | 0 |
| stores | 14,551 | 11 | 0 |
| icons | 25,274 | 5 | **2** |
| palette | 13,801 | 3 | 0 |

Before the fence, the renderer alone counted 45 test classes and 21 misses, all in the suggest
fixture's replay classes, which that build's keep file does not serve and its device run never
calls. The combined build serves them, with 0 misses.

The icons build's two are real. `IconGoldenDump` reads `R.drawable.ic_file_blank` and
`R.drawable.ic_keyboard_keys`. Both drawables are still in `app/src/main/res/drawable`, but since
the Rust `icons` crate took the icons over, no app code uses them, and R8 removes their fields: the
icons build's `R$drawable` keeps 7. `scripts/icon-golden.sh` should therefore stop on a
`NoSuchFieldError`. It was not run here, which needs a device, and it is outside settings, so it
was not fixed here. It is fixed since: see [E97](#the-icons-fixtures-drawables-e97).

## The other tests' references

The one-off comparison after run 1 counted 69 references from the other tests by a different
rule, members not defined on the class named, so it also counted members a supertype defines. In
this branch's settings build, 57 references from project test classes outside the settings fixture
still miss, from 13 classes:

* 37 resolve in the build of the fixture that runs them.
* 2 are the icons fixture's, above.
* 18 are in three classes no fixture runs. `rust.LegacyDictation` and `rust.LegacyLearner` are in
  `lib/rust`'s test fixtures and used only by JVM tests. `suggest.QwertyGeometry` is a JVM test
  source that `app/build.gradle.kts` shares into the instrumented tests, also used only by JVM
  tests. A device never loads them.

So no fixture other than icons misses anything its tests call.

## What a failed step leaves (E91)

`scripts/settings-device-baseline.py` and `SettingsDevice` compared three files, so an editor
workspace, an import workspace or a theme extension that a failed step left went unseen; the first
mutant's workspace was found only by looking. Both now also read three trees in the app's data, as
the app (`run-as`):

| Tree | Path | What leaves it |
| --- | --- | --- |
| editor | `no_backup/editor` | the theme extension editor's workspaces |
| importer | `cache/importer` | the importer's workspaces |
| themes | `files/ime/theme` | installed theme extensions |

Each tree is kept as a count of its top-level entries and a SHA-256 of its sorted listing (each
folder, and each file's own hash), never a name. An absent tree and an empty one are the same.

* The baseline records the trees. `--verify`, and `--restore` through it, fail with
  `Baseline mismatch: tree editor` for each tree that differs. A baseline captured before this has
  no trees, and expects each to be empty.
* `SettingsDevice`'s cleanup reads the same trees through the baseline script's functions, keeps
  the counts and digests in its receipt, and fails with `Left behind: editor (1)` before saving it.
  Neither deletes a leftover: what is in it is the evidence of what failed, so it is removed by
  hand.
* A listing that fails on the device (no `run-as`, a missing `find` or `sha256sum`) fails the
  `adb shell` call, which is checked, rather than reading as an empty tree.

`scripts/test_settings_device_baseline.py` holds 11 tests: the listing command run in this
machine's shell on folders it makes, the leftover rules, `--verify` and the cleanup. The listing
has not run on a device in this branch; the next settings run is its first.

## The icons fixture's drawables (E97)

2026-12-05, branch `fix/icons-fixture-fields`, from b83ce9f60. On that main, the icons fixture
build failed `checkFixtureReferences` with the two fields above, so `icon-golden.sh` stopped before
installing anything.

`IconGoldenDump` stays as it was. It records what Android made of each drawable the app held, so
it has to read the app's own drawables; reading them by name would not help, because resource
shrinking had removed the two drawables from the APK as well as their fields. So the icons
fixture's build keeps, by name, the seven drawables the test reads, whether or not the app still
draws them:

* their R fields, by a rule in `icons-fixture.pro`;
* the drawables themselves, by a `tools:keep` list in `app/src/iconsFixture/res/raw/`, a resource
  folder `app/build.gradle.kts` adds to the debug build only with `-PiconsFixture=true`. The file
  has its own name, so it does not replace the main source set's `keep.xml`.

Each half was tried alone. The R8 rule passed the check, but the two drawables were still missing
from the APK (`aapt2 dump resources`); the resource list kept the drawables, and the check failed
on the same two fields. With both, the check passes, all seven drawables are in the APK, and
`raw/aboutlibraries` is still kept.

`scripts/icon-golden.sh emulator-5556` then passed: `IconGoldenDump` reported `OK (1 test)`, the
script rewrote the goldens from the device's dump of 130 icons, and `git diff` showed both
`golden.tsv` and `keys.tsv` unchanged.

## Owed

* The settings device runs' leftover check runs on the device for the first time at the next
  settings run.
