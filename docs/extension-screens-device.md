# The extension screens, on a device (E36)

2026-12-05. Branch `test/extension-screens-device`, from b9beedfb0. E36 owed an instrumented test
of the Rust extension screens. The JVM match tests run the native library against the Compose
reference, but on a device the screens had been checked only by hand
([stage4-extensions, Part 1's device check](stage4-extensions.md#device-check)).
`SettingsExtensionsDevice`, the instrumentation's new `extensions` mode, walks them through the
accessibility tree, on emulator-5556 (`aw_keyboard_ssd`, Android 16), muted. It passed 3 runs of
3, and failed under each of two temporary breaks to the Rust screens.

1. [The test](#the-test)
2. [What the device showed](#what-the-device-showed)
3. [Runs](#runs)
4. [Proof that it catches broken screens](#proof-that-it-catches-broken-screens)
5. [The device afterwards](#the-device-afterwards)
6. [What is not here](#what-is-not-here)
7. [What is new](#what-is-new)

## The test

The test follows the hand check's order, and each step waits for what it names, then for the
screen to settle:

1. **The home** (`ext`). It must show *Visit Addons Store*, *Import*, *Search for Updates* and the
   three lists. *Visit Addons Store* must send the store's host. *Search for Updates* must send
   the store's `check-updates` page, whose fragment names every installed extension's id and
   version.
2. **The theme list.** It must show *Create extension* and the first theme extension's title,
   and no *Edit*: before the walk, no theme extension made here is installed.
3. **That extension's page**, opened by its *View details*. It must show its title,
   *Maintainers*, *ID*, *Version* and *License*. Scrolled through, it must show *Export* and
   *Bundled themes*, and no *Delete*.
4. **The maintainer's dialog**, opened by the first maintainer with an address. It must show their
   name, *Cancel*, and a button labelled with the address, without `mailto:`, whose state is
   *Email* or *Website*. The same holds after a turn to landscape. Back upright, *Cancel* closes
   it.
5. **Up** goes to the theme list, and **Back** goes home.
6. **The first keyboard extension's page**: its title and *ID*, *Export*, and no components
   section, not even the line that says there are none.
7. **The first language pack extension's page**: *Bundled language packs*.
8. **Three routes no row opens.** `ext/view/<an id no extension has>` must show *Extension not
   found*. `ext/check-updates` must show *Search for Updates* without the store's box. And
   `ext/list/EXT_THEME?showUpdate=true` must show the store's and update boxes over the list.
9. **A theme extension made here.** *Create extension* on the theme list opens the editor, and
   *Save* at once must add a theme extension to the index and return to the list. Its box must
   have *Edit*. Its page, opened by the *View details* level with that *Edit*, must show its
   title, *Delete*, and the line that says it bundles nothing.
10. **Deleting it.** *Delete* must ask *Confirm delete*, naming the extension in quotes, and ask
    it still after a turn to landscape. Back upright, the question's *Delete* must remove the
    extension from the index and return to the list.

The `.flex` links the screens open are caught by an `ActivityMonitor`, never started, and only
links to other apps are caught. Titles, ids and addresses are compared, never reported. The
receipt holds 27 booleans, one per step.

An extension the walk made is deleted in its `finally`, whether it passed or not. The rotation is
put back upright, and the activity closed.

`SettingsHarness.launch` takes a label to wait for, for a screen other than settings' home.

## What the device showed

* The app makes its managers once it has started, on the main thread. The test's first version
  read the extension manager on its own thread before any activity opened, and failed there. It
  now opens the home first, then reads the manager on the main thread.
* The maintainer dialog's address button is labelled with the address alone. Rust gives *Email*
  or *Website*, the choice's second line, as its state description.
* A page opened by a link sits over settings' home, not over its list. Deleting it from there
  returned to the home. The made extension's page is opened from its own box instead.

## Runs

Each build was `./gradlew -PsettingsFixture=true :app:assembleDebug :app:assembleDebugAndroidTest`,
and every `checkFixtureReferences` found 0 missing. The APKs were installed with
`scripts/install-dev.sh`, and each run was
`scripts/settings-device-tests.py .device-backup/view-start-selection extensions`.

| Test | Runs | Passed | Steps right |
|---|---:|---:|---:|
| As committed (57d525c1c) | 3 | 3 | 81 of 81 |

Earlier versions ran 9 times without a break:

* The first stopped at the extension manager, as above.
* The second stopped at the maintainer dialog, looking for *Email* in the address's label.
* Three runs carried temporary code that reported the dialog's nodes, with every label not a
  fixed string of the screens masked.
* The sixth stopped at `deleted`: the page opened by its link had returned to the home.
* The last three passed. They ran the committed test but for one line, a guard in the `finally`
  that could never be false, which the committed version drops.

## Proof that it catches broken screens

Each break was made to `lib/rust/crates/render/src/settings_ui/extensions/mod.rs`, built, run once
and reverted with `git checkout`. Both ran on the test before the guard was dropped.

| Break | Stopped at |
|---|---|
| No extension can be deleted: the report's flag read as false | `made_box_edit` |
| The update link leaves out the first extension | `update_link` |

With the first break, the made extension's box had no *Edit*; the same flag gives its page
*Delete*. With the second, the link named every extension but one. Each run deleted the
extension it had made, and the leftover check found nothing.

## The device afterwards

After each of the 14 runs, the 9 earlier, the 2 breaks and the 3 committed, the runner restored
the device, and the settings leftover check found the editor, importer and theme trees empty: 0
entries in all. Then `./gradlew :app:assembleDebug` put the ordinary build back with
`scripts/install-dev.sh`, and `settings-device-baseline.py emulator-5556
.device-backup/view-start-selection --verify` passed.

## What is not here

* **TalkBack.** The test reads the accessibility tree but does not audit it, and nobody listened.
  That is P23's, on the phone, as before. The hand check's last item, each box reading its title
  first, is not asserted.
* **Texts the walk does not compare.** These are not asserted: a page's description, a made
  extension's maintainer shown as text, its empty description left out, and the not-found page's
  sentence naming the id.
* **The importer and *Export***, which are E37's, and the editor's Kotlin, which is E42's. *Import*
  is only seen on the home, never tapped.

## What is new

E36 is closed, and nothing new is owed.
