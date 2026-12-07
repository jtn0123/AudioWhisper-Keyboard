# Device checks still owed

2026-11-21. Every device or phone check that the docs say is still owed, one entry each. Each
entry says what is owed, which device runs it, and the doc section that owes it. An entry is
removed only when a doc records it as run and passed.

This page does not run anything. It gathers what the docs say.

Two device names are used:

* **Phone** is the owner's Samsung S24 Ultra at 120 Hz.
* **Emulator** is the Android emulator the stage document names. Most use `aw_keyboard_ssd`.

## Confirm on the phone

These four come from the grade report. Where the linked doc does not state a phone check, the
row says so.

| # | What | Owed by |
|---|---|---|
| C1 | **E6.** The read-aloud fallback voice stays on the phone. Reading uses only a voice that needs no network and has its data installed. With none for the language, nothing is read. Check the phone's voice list, and a language with no offline voice. | [decisions: read-aloud's phone voice must work offline](decisions.md#read-alouds-phone-voice-must-work-offline-2026-11-16). The decision states the rule. It has no phone check. |
| C2 | **E7.** Each settings frame fits the screen's buffers before it is copied. Rotate and resize the Rust settings screen on the phone. A blank frame would mean the rule is wrong. Since 2026-12-05 a frame of another size is held until the buffers are resized ([decisions](decisions.md#a-frame-its-buffers-do-not-fit-waits-for-them-2026-12-05)). | [decisions: settings frames copied only into buffers of their own size](decisions.md#settings-frames-copied-only-into-buffers-of-their-own-size-2026-11-16) |
| C3 | **E8.** The GPU drawing path is left out of the shipped library. Check that the phone's build draws the keyboard and settings with the CPU renderer. | [decisions: the GPU renderer is left out of every build that ships](decisions.md#the-gpu-renderer-is-left-out-of-every-build-that-ships-2026-11-16) |
| C4 | **G1.** How often a space or punctuation key reuses the strip's decode on the phone, and what a miss costs on the main thread. The host replay reused it at every word end (259/259); on the phone a fast space can arrive before the last letter's strip is decoded. Type at full speed with auto-correction on and count reuses and misses. | [decisions: the auto-commit reuses the strip's decode](decisions.md#the-auto-commit-reuses-the-strips-decode-when-nothing-has-changed-2026-11-16), which says a low hit rate would change it |

## Phone checks the docs owe

| # | What | Owed by |
|---|---|---|
| P1 | Keyboard: a real TalkBack session on the phone. Swipes follow the reading order. Touch exploration finds a held key's choices over the keys. The one-handed side panel has its place in the order. Right-to-left layouts still read left to right. | [compose-removal, K item 1](compose-removal.md#k-the-compose-keyboard) |
| P2 | Keyboard: the Samsung font check. | [compose-removal, K item 2](compose-removal.md#k-the-compose-keyboard); [rust.md, Milestone A](rust.md#milestone-a-prototype-2026-11-12) |
| P3 | Keyboard: font scale 2.0. | [compose-removal, K item 3](compose-removal.md#k-the-compose-keyboard) |
| P4 | Keyboard: warm scene draw p95 at most 2 ms at 120 Hz on the S24 Ultra. Run `cpu-trials.py` twice, remeasure tap positions for 1440x3120, and take a Perfetto trace. The emulator passed at 1.257 and 1.107 ms. | [compose-removal, K item 4](compose-removal.md#k-the-compose-keyboard); [decisions: the CPU gate](decisions.md#the-keyboards-cpu-gate-stays-2-ms-settled-on-the-phone-at-120-hz-2026-11-17) |
| P5 | Keyboard: the quick hide and show. Shown again within about a second of hiding, the keys must draw. The fix was checked on the emulator only. | [rust.md, shown again quickly](rust.md#shown-again-quickly-drawn-blank-fixed-2026-11-17); [stage4-other-theme, owed](stage4-other-theme.md#owed). [all-rust phase 1](all-rust.md#1-phone-checks-then-the-compose-keyboard-sm-waiting-on-the-owner) asks for it by hand. |
| P6 | Settings: a real TalkBack session on the phone, for each settings screen. It was owed before compose-removal step 12; step 12 went ahead without it and deleted the Compose host, so a screen TalkBack finds wanting is fixed in Rust, and the session now includes the not-found page. | [stage4-followup2, item 5](stage4-followup2.md#still-owed-before-prototype-acceptance); [stage4-followup3](stage4-followup3.md#still-owed); [stage4-followup4](stage4-followup4.md#still-owed); [stage4-licences](stage4-licences.md#device-results) |
| P7 | Settings: the floating selection toolbar on a focused editor, and confirmation of predictive back and system animation. | [stage4-followup2, item 5](stage4-followup2.md#still-owed-before-prototype-acceptance) |
| P8 | Settings: the presenter breakdown (buffer wait, lock, copy, apply) on a device run. Confirm the CPU raster's 1.7–2.0 ms headroom at 120 Hz. | [stage4-followup3, A5](stage4-followup3.md#still-owed) |
| P9 | Other and Theme: every step ran on the emulator. None ran on the phone. | [stage4-other-theme, no phone check](stage4-other-theme.md#owed) |
| P10 | Emoji: pull the Samsung emoji font, inspect it, and render it with the same probe. The probe ran only on the other fonts. | [stage3a, system emoji fonts](stage3a-results.md#system-emoji-fonts) |
| P11 | Back up and Restore: every step ran on the emulator. None ran on the phone. | [stage4-backup-restore, owed](stage4-backup-restore.md#owed) |
| P12 | User dictionaries: every step ran on the emulator. None ran on the phone. | [stage4-user-dictionaries, owed](stage4-user-dictionaries.md#owed) |
| P13 | Keyboard: a top-row key's popup shows whole over the app. Long-press e, p and q with the Smartbar on and off, in portrait and landscape and in one-handed mode, and slide to a choice in the upper row. Tap the app just above the keyboard. Fixed and checked on the emulator, in portrait only. | [rust.md, a top-row key's popup](rust.md#a-top-row-keys-popup-cut-off-fixed-2026-11-21) |
| P14 | Project licence: every step ran on the emulator. None ran on the phone. Long-press a word, drag both handles, hold one at an edge, then Copy and Select all, with the phone's own toolbar. TalkBack's reading by word and line, selecting and copying is part of P6. | [stage4-licences, the project licence screen](stage4-licences.md#the-project-licence-screen) |
| P15 | Theme manager: every step ran on the emulator. None ran on the phone. Choose a day and a night theme, check that the keyboard previews each and goes back to its own theme on leaving, and that TalkBack reads each theme as a day or night theme and says which one is chosen. | [stage4-theme-editor, owed](stage4-theme-editor.md#owed) |
| P16 | Setup: every step ran on the emulator. None ran on the phone. A first run on the phone: enable the keyboard in One UI's keyboard list and check the app comes back, select it in the picker, deny the notification permission twice, then allow notifications in the app's notification page and come back. TalkBack on setup is part of P6. | [stage4-setup, owed](stage4-setup.md#owed) |
| P17 | Theme editor: every step ran on the emulator. None ran on the phone. On an extension made on the phone, open *Manage component*; add, duplicate and edit a rule; delete a property and undo it; change the meta; check the keyboard shows the draft; rotate with a draft and with the rule editor open; *Save*, then save the extension and choose its theme. | [stage4-theme-editor, owed](stage4-theme-editor.md#owed) |
| P18 | Keyboard: the key-press preview bubble on the phone. Type quickly with two thumbs and check that no bubble is left behind; hold a middle, top-row, left-edge and right-edge key in lower case and with shift; slide across a row; long-press a key with choices and check that only the popup shows; turn *Popup Visibility* off and on. In TalkBack, explore the keys by touch and check that no bubble shows. With `log.tag.aw-profile` set to DEBUG, read the press frames (their `bubble_px` is above 0): `draw_ns` against the 2 ms gate, and `draw_ns` less `encode_ns` and `raster_ns`, which is the bubble's own copy and blend (about 0.12 ms on the emulator); set the tag back to empty afterwards. Only the emulator has shown the bubble. | [rust.md, the key-press preview bubble](rust.md#the-key-press-preview-bubble-added-2026-11-22) |
| P19 | Keyboard: a label too big for its key, on the phone. Make a theme extension from Floris Day, delete the space key's font size, and check that the language name ends in an ellipsis inside the space key and draws nothing over the emoji key. Set `key-popup-box` to 60sp and hold a few letters: each bubble's letter stays inside its bubble. Delete the extension afterwards. Only the emulator has shown a fitted label. | [rust.md, a label too big for its key](rust.md#a-label-too-big-for-its-key-fixed-2026-11-22) |
| P21 | Theme editor part 3: the property and code editors on the phone. Every step of part 3's device check ran on the emulator only. On an extension made on the phone, set a colour with the picker's alpha, a shape's corners, a font size and a variable, and check the keyboard shows each before *Apply*; search the names; add a source set to an `@font` rule. Record a key with a real press on this app's keyboard, and check that after it stops a key typed in another app is not taken. Compare the Material You swatches with the keyboard the phone's own palette draws. With TalkBack: *Record a key* is read with its label and its checked state, the low contrast note is read, and disabled *Move up* and *Move down* are skipped. Delete the extension afterwards. | [stage4-theme-editor, part 3](stage4-theme-editor.md#part-3-the-property-editor-done) |
| P22 | Keyboard: the Smartbar's microphone and read-aloud actions on the phone. Dictate and check the microphone action lights while dictating, shows warming and finishing, and moves with the level; read a passage aloud and check its action shows stop and goes back when it ends. Rust chooses these flags and icons now, proven only against a frozen copy of main on the host: the emulator stays muted and has no microphone. | [phase3-typing-fan-out, what is owed](phase3-typing-fan-out.md#what-is-owed) |
| P23 | Extensions part 1 on the phone, with TalkBack heard: the extension home, the lists, an extension's page and *Search for updates*. The emulator check read the accessibility tree, and nobody listened to it. | [stage4-extensions, owed](stage4-extensions.md#owed) |
| P24 | Extensions part 2 on the phone, with TalkBack heard: the importer's boxes, its skip reasons and *Export*'s picker. | [stage4-extensions, owed](stage4-extensions.md#owed) |
| P25 | Keyboard: the key graph Rust builds, on the phone. Rust now builds and computes every key the Rust renderer draws, proven against a frozen copy of main on the host and checked on the emulator's probe field only. In real apps, check the enter key's icon and label in a search box, a messaging app's send field, a browser's address bar (go) and a form's next and done; an email and a URL field's keys; a number, phone and PIN field; long-press popups and their hints on letters and on symbols; shift and caps lock; a second subtype, a non-Latin one if one is installed (none ships with a non-Latin layout); one-handed mode; the overflow's actions dimmed and lit as the clipboard and selection change; and the keyboard after the app is swiped away and reopened. | [phase3-key-graph, what is owed](phase3-key-graph.md#what-is-owed) |
| P26 | Extensions part 3 on the phone, with TalkBack heard: the theme manager's *Create* and *Edit*, a file added from the phone's own picker, *Save* and *Cancel* each back to the manager, the saved theme chosen, and a rotation, a relaunch and the process ending mid-edit, each keeping the draft. It carries P20's check, whose Compose hand-off is deleted. | [stage4-extensions, owed](stage4-extensions.md#owed) |
| P27 | The Compose settings host's deletion on the phone. Every entry point ran on the emulator only: the launcher icon; One UI's keyboard and spell-checker settings, which name the launcher alias; the keyboard's settings key; Dictation's model button (the `ui://florisboard/settings/dictation` link) during setup and after it; a `.flex` opened from My Files and one shared from another app; an unknown `ui://florisboard/` link, whose not-found page TalkBack reads and whose button opens home; and a rotation and the process ending on the not-found page. | [stage4-compose-host, owed](stage4-compose-host.md#owed) |
| P28 | Keyboard: the theme Rust chooses and loads, on the phone. Rust now chooses the active theme, decides what to load, keep or show again, holds the base style and resolves the inline autofill chips' colours, proven against a frozen copy of main on the host and checked on the emulator, which has no autofill service that offers inline suggestions and no theme that is not bundled. Check the inline autofill chips (a password manager that offers them) in a day and a night theme, and in the symbols layout and with caps on; a theme from an imported extension, chosen and drawn, and after the keyboard's process is stopped; *Follow time* changing theme at sunrise and sunset; a Material You theme in the phone's own accent and in one chosen in the settings; and *Follow system* following the phone's dark mode, at its scheduled switch too. | [phase3-theme-subtype, what is owed](phase3-theme-subtype.md#what-is-owed) |
| P29 | The stores' migration on the phone, which holds real clipboard history and dictionary words. Install this build over main's with `scripts/install-dev.sh` and compare by counts only, never by content: the `AwStores` lines' clips, files and words against what main's keyboard and settings showed before, and no database left in `databases/`. Then the keyboard's history and the settings' word list as before, an image shared to the keyboard from the phone's share sheet, pin, delete and clear history, the keyboard after its process is stopped, and the keyboard's cold start against main's. The emulator ran all of it with synthetic data only. | [phase5-stores, owed](phase5-stores.md#owed) |
| P30 | Keyboard: the subtypes Rust holds, on the phone. Rust now keeps the subtype list and the active subtype and answers the language key, the subtype sheet and what each subtype names, proven against a frozen copy of main on the host and checked on the emulator, which has no language pack and no non-Latin layout. With the phone's own subtypes, compared by counts and positions only: the language key forward and the space bar's swipe back, each wrapping; a switch from the subtype sheet; removing the active subtype; a reorder; the active subtype after the keyboard's process is stopped and after it is killed while shown; and a non-Latin or right-to-left layout from a language pack, drawn and switched to. Then time the mode key and the language key with a finger, from the release to the switched keyboard's frame, on main's build and this one: on the emulator those timings measure agent-device's tap injector (E41 and E44, closed), so only the phone shows what the keyboard itself takes. | [phase3-theme-subtype, what is owed from the subtype half](phase3-theme-subtype.md#what-is-owed-from-the-subtype-half) |
| P31 | GIF on the phone, with a GIPHY key held outside the repository. Rust now runs the panel's session: searches and their cache, chips, the search field, recents, the previews kept and each send's steps. It was proven against a frozen copy of main on the host, and on the emulator with local fixtures only, no key and no network. Live, with the screen text unread: trending, a chip, a typed search, paging to the end, cancelling a search by typing, a send into an app that takes GIFs and one that does not, and Recents after a send and after the keyboard's process is stopped. Nothing here claims GIPHY accepts these requests. | [phase5-edges, owed](phase5-edges.md#owed) |
| P32 | Dictation on the phone's real microphone. Rust now decides what each microphone read means, its level and the buffer's size, and whether the model's files are all there and whole. The emulator ran from fixture audio only. On the phone: dictate, cancel while listening, dictate with the model's files held away (missing) and with one cut short (damaged), each compared by counts, never by what was said. | [phase5-edges, owed](phase5-edges.md#owed) |
| P33 | Read-aloud heard on the phone. Rust now sequences every reading and decides how long the neural voice stays loaded. The emulator ran muted, first on a probe screen with no long list; since E49, follow-along through the probe's synthetic 30-row list queued every row once and in order, from the screen and from the top ([phase5-edges](phase5-edges.md#follow-along-through-a-long-list-e49-2026-12-06)), but nothing was heard. On the phone: read a long scrolling list with follow-along, stop with the stop button and from the speaker key, read from the top and a selection, then leave the phone idle and check the voice is freed and loads again at the next reading. | [phase5-edges, owed](phase5-edges.md#owed) |
| P34 | A crash on the phone. Rust now decides whether a crash repeats the last and whether crashes come in a loop, and composes the report the crash screen shows. On the phone: one crash's notification, screen and copied report (checked for its shape, holding no user text), and two crashes inside 5 seconds stepping the keyboard aside. | [phase5-edges, owed](phase5-edges.md#owed) |
| P35 | The plain-View root on the phone. With the Rust renderer on, the input view is now plain Views and Rust plans the window; the emulator checked it in both orientations, with gesture and 3-button navigation, a display cutout, one-handed mode, font scales 1.3 and 2.0, full-screen landscape, a background-image theme, rotation and process death. On the S24 Ultra, against main's build: the keyboard's height and bottom edge with the phone's own cutout and gesture bar; full-screen landscape, a top-row key's popup and press bubble whole; one-handed on both sides; the Samsung font and font scale 2.0; a background-image theme by day and night; inline autofill chips from the phone's password manager, shown, scrolled and tapped; and the input view's cold and warm creation and first frame at 120 Hz, which the emulator measured only on a loaded host. | [phase3-view-root, what remains](phase3-view-root.md#what-remains) |
| P36 | The Compose-free render path on the phone. Rust's icons, Rust's Material You palette and a theme's own fonts were checked on emulator-5558 only. On the S24 Ultra, against main's build: every panel that draws an icon (keys, emoji, the clipboard header, GIF and its search, overflow, the actions editor, one-handed, the subtype sheet, the incognito watermark) by day and by night; a Material You theme on the phone's own wallpaper accent and on two set accents, compared pixel for pixel inside the keyboard, since main's palette came from the phone's libm and Rust's matches the desktop JVM's; a theme extension with an `@font` rule, and one whose font file is broken, which must draw as the theme without it. Delete the extensions afterwards. | [phase3-compose-free-path, what remains](phase3-compose-free-path.md#what-remains) |
| P37 | The device goldens on the phone. Phase 6's device comparisons (E54, closed) now check Rust against golden files written on emulator-5556, an arm64-v8a emulator on Apple Silicon, where the references used to run beside Rust on the same device. The TTS voice's and the dictation fixtures' goldens hold the speech models' floating-point output, which another CPU may compute differently. With a fixture build on the S24 Ultra and its speech models in place, run `scripts/device-goldens.py OUTPUT check FAMILY` for tts and dictation, and for gif, extension, boundary and a1, compared by digests only; the script checks the stores unchanged. If one differs, decide whether the phone needs goldens of its own, written at the family's generator commit, or the tape coarser answers. | [phase6-kotlin-references, what was found](phase6-kotlin-references.md#what-moved-and-what-was-found) |
| P45 | Keyboard and settings: the Rust renderer's script fallback on the phone. Run `scripts/device-goldens.py check fonts` against Samsung's font set. Then draw an Arabic and a Hebrew subtype's names on the space bar and in the settings subtype list, and IPA's hints, beside Compose. Note the query's time from the check's summary. | [script-fallback, what stays owed](script-fallback.md#what-stays-owed) |
| P46 | Keyboard: its first frames on the S24 Ultra at 120 Hz, recorded as on the emulator: five starts after a force-stop and `ime set`, five after a reinstall shown by restarting input, and one warm, each with its empty and black time and its surfaces. | [cold-start-blank, what is left](cold-start-blank.md#what-is-left) |

## Emulator checks the docs owe

| # | What | Owed by |
|---|---|---|
| E3 | Final-source pictures, strict-diffed on `aw_keyboard_ssd`. Captured there on Rust in light, dark and font scale 2, the 198 pairs match none, as on `aw_keyboard`: its status bar is now 74 px, where follow-up 4's was 63, so pages sit 11 px lower and dialogs 5.5 px. Row by row, 12 of 14 pages match in light and dark; keyboard and its lower page differ only by 985137ca4's utility-key defaults and e40a6ca1e's renamed renderer row, shown by a capture with the old defaults; 3 of 52 dialogs match and 33 keep under 400 pixels of half-pixel antialiasing. Font 2 matches no Compose picture, as in follow-up 4, since Rust wraps what Compose ellipsizes, and against follow-up 4's Rust pictures it differs only by those two commits. Owed: a 63 px status bar on `aw_keyboard_ssd` and the capture again, or acceptance after looking at the pictures. | [stage4-followup2, item 1](stage4-followup2.md#still-owed-before-prototype-acceptance); [stage4-followup3, A2](stage4-followup3.md#still-owed); [settings-final-source, E3](settings-final-source.md#e3-the-final-source-pictures); [settings-final-source-ssd, E3](settings-final-source-ssd.md#e3-the-pictures-on-aw_keyboard_ssd) |
| E8 | Presented latency and jank: native SurfaceFrame and input-to-present timing, then a like-for-like comparison. Display-frame statistics from SurfaceFlinger are not enough. | [stage4-followup2, item 3](stage4-followup2.md#still-owed-before-prototype-acceptance); [stage4-settings-results, controlled baseline](stage4-settings-results.md#controlled-baseline-timing-and-memory) |
| E9 | Warm PSS and Perfetto on the final source, then the post-reopen baseline check. Paired PSS is below +10 MiB now, and no newer numbers exist. | [stage4-followup2, item 4](stage4-followup2.md#still-owed-before-prototype-acceptance) |
| E13 | TalkBack explore/lift on the keys: word entry, Shift, an accent and the smartbar. Since 2026-12-05 the settings route works and TalkBack binds on emulator-5558, and the replay as raw touch typed the same digests on both renderers. Explore/lift itself is still not run: agent-device's input, like `input swipe`, is raw touch that the touch explorer never sees (one tap activated a button under TalkBack). It needs real touch: the emulator's own input with leave to use it, or a person (P1 on the phone). Since E99, check three more things: whether a double tap on the focused Shift key speaks the key's own new label on top of the keyboard's spoken status; whether activating Shift twice for Caps lock is heard as *Shift enabled* then *Caps lock enabled* (agent-device's faster double tap lost the first in 2 of 4); and that swiping through the keys never lands on that status. | [stage3b, TalkBack through the settings route](stage3b-results.md#talkback-through-the-settings-route-e13-2026-12-05); [stage3b, TalkBack replay](stage3b-results.md#talkback-replay-and-limits); [keyboard-state-announce, what is left](keyboard-state-announce.md#what-is-left) |
| E15 | The old build's (`dc7256e5`) keyboard stop key on its Rust renderer. On emulator-5556 that renderer took no press through agent-device: five presses on Read aloud started nothing and a letter key typed nothing, where this branch's build typed the letter and started a reading. Pressing it needs a person at the emulator, or an input path the device rules do not allow. The rest of core package 12 passed again on 2026-12-06, the old build's stop key on Compose included. Rerun with `scripts/render-benchmark/stop-key.py OUTPUT dc7256e5 --renderers rust` once that build is installed; the section says what it leaves behind. | [stage2-tts, core package 12 again](stage2-tts.md#core-package-12-again-2026-12-06-e15) |
| E27 | TalkBack touch exploration over the keys shows no press bubble, and a double-tap types without one. The code path is covered by cargo tests (an accessibility click opens no bubble). TalkBack has been enabled on emulator-5558 since 2026-12-05, but this is still not run: exploring needs real touch, and agent-device's taps are raw touch, which the touch explorer never sees (E13). | [rust.md, the key-press preview bubble](rust.md#the-key-press-preview-bubble-added-2026-11-22); [stage3b, TalkBack through the settings route](stage3b-results.md#talkback-through-the-settings-route-e13-2026-12-05) |
| E28 | The CPU gate with the press bubble on, on a quiet host. On 2026-11-22 neither main nor the bubble branch met the 2 ms wall-clock p95 on `aw_keyboard` (main 2.46–2.97 ms, the branch 3.03–3.40 ms), with two other emulators and other agents' Gradle builds running and the same main code measuring about four times slower than on 2026-11-17. The key-label fit's trials the same day, with two other emulators up, missed it too (main 3.16–3.17 ms, the fit 2.82–3.12 ms). Rerun `cpu-trials.py`, main against the bubble build alternately, two trials each, with no other emulator or build running. The bubble build's p95 must be at most 2 ms. | [cpu-p95-results, the key-press bubble's kept image](cpu-p95-results.md#the-key-press-bubbles-kept-image-2026-11-22); [cpu-p95-results, a label too big for its key](cpu-p95-results.md#a-label-too-big-for-its-key-2026-11-22) |
| E30 | agent-device stopped CPU trials with `Error (COMMAND_FAILED): Android automation helper output could not be parsed`, twice on 2026-11-22, the second time at a host load average of 43. A snapshot helper left running had also kept the probe's accessibility service from binding, with `dumpsys accessibility` listing a "Ui Automation" connection, until the session was closed and opened again. [device-steady](device-steady.md) now runs a read the parse error stopped once more, runs a CPU trial it stopped again, and closes the session when a held connection keeps the service from binding. On emulator-5556 on 2026-12-06 a real `cpu-trials.py` run went through the helper and passed, but the parse error did not happen and a held connection did not stop the bind, so those two paths are host-tested only. On 2026-12-06 the parse error was reproduced with `--debug`: the helper, run once and killed mid-gesture, printed only `INSTRUMENTATION_RESULT: shortMsg=Process crashed.` and `INSTRUMENTATION_CODE: 0`, and `am instrument` exited 0. Each parse error's event in the run's report now holds the helper's output as line counts, lengths and `INSTRUMENTATION_*` key names, never values, so the next one tells a crash, which adds a `longMsg` key, from a kill. Still owed: what ended the helper on 2026-11-22. | [cpu-p95-results, the key-press bubble's kept image](cpu-p95-results.md#the-key-press-bubbles-kept-image-2026-11-22); [cpu-p95-results, a label too big for its key](cpu-p95-results.md#a-label-too-big-for-its-key-2026-11-22); [device-steady, on the device](device-steady.md#on-the-device); [device-steady, the parse error, reproduced](device-steady.md#the-parse-error-reproduced); [device-steady, the helper's output, recorded](device-steady.md#the-helpers-output-recorded) |
| E40 | Under host load from other jobs, device steps fail in ways that look like the keyboard's faults but are not. [device-steady](device-steady.md) now covers the `adb shell am force-stop` that timed out at 30 s at load averages of 30 to 78, and at 150 s at 110: a stop that times out runs once more, and every script timeout stretches with the load a core. Still owed: `device_screenshot` failed twice with "The device hub could not complete the request", each time with `device_list` showing the device booted and still open and the next screenshot working; find why. T3 drops the hub's error text. In expo-device-hub 0.26.1 a screenshot fails on `adb devices` over 2 s or not listing the device, on `screencap` failing or over 8 s, or on a stopped stream whose restart fails. On 2026-12-06 at load averages of 20 to 29, `adb devices` took 13 to 23 ms and `screencap` 0.23 to 0.33 s ([device-steady, what it does not cover](device-steady.md#what-it-does-not-cover)). On 2026-12-06, from about 11:22 until about 11:57, one emulator that did not answer stalled the hub's listing for every device: the hub's `adb shell getprop` and `emu avd name` calls to emulator-5558 hung, so `device_list` said the hub did not answer within 40 seconds and showed emulator-5556 as not booted while adb had it booted, and `device_open` could not bind it. Whether a stall like this failed the screenshots is not shown. At about 80, a tap on the language key in the rebuild timings landed as a long press and opened Android's keyboard picker, which blocked agent-device's next tap; it was dispatched, so it is not retried. agent-device stamps a press's DOWN and UP as it sends them (14 to 38 ms apart in ten presses at load 26 to 30), so the dispatcher's recent events, read right after such a tap, would show whether the UP was sent late or handled late. And whether the timing scripts, `cpu-trials.py` among them (from E35), should refuse to start above a load threshold. | [phase3-key-graph, what is owed](phase3-key-graph.md#what-is-owed); [device-steady, what it does not cover](device-steady.md#what-it-does-not-cover) |
| E55 | A strip tap on a kept row, on a device. The fix (`fe49b7f86`) takes a tap on the objects of an earlier, equal list by its place, and the host proves it. On a device no editor change keeps a row: each starts a pass that publishes an empty row first, so 0 of 184 publishes kept old objects and all 30 taps after an edit were found by both lookups (2026-12-06, emulator-5558, both renderers). Only a glide's previews keep one, 4 times a glide, and only while the finger is down; its final list and the commit's pass replace it before a one-finger tap. A person on a phone: glide with one finger and tap the strip with another, on main's build (refused) and this one (goes in), compared by hashes. agent-device cannot express it and `adb emu touch` is barred. | [strip-kept-row](strip-kept-row.md) |
| E70 | Keyboard: an E28 `cpu-trials` run with an Arabic subtype active on the Rust renderer, against main's build, on a quiet host. E46's fix adds no per-frame work: shaping and the script fallback sit behind the label and settings layout caches, and host timings put a miss's extra cost under a microsecond. But the trial did not run, because emulator-5554 and three phase 6 builds were up. | [script-fallback, CPU](script-fallback.md#cpu) |
| E71 | A Rust settings field with TalkBack heard and with Switch Access. Since the E33 fix an edit node reports input focus and takes `ACTION_FOCUS`, `ACTION_SET_TEXT` and `ACTION_SET_SELECTION` as an `EditText` does, and agent-device's `fill` works on Select language's search with TalkBack on and bound. Since E100's fix the field taking focus by a tap is announced as editing, and typing into it is echoed ([settings-field-announce, device](settings-field-announce.md#device)). Still not checked: the field reached by exploring and a double tap, which needs real touch (E13); TalkBack's editing options there, which need its menu gesture; and that Switch Access can focus the field and type into it. That needs a switch that is an input device: agent-device's keys are injected, skip the accessibility input filter and never reach Switch Access ([settings-owed, Switch Access](settings-owed.md#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33)). | [settings-owed, E33](settings-owed.md#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33) |
| E101 | Inline autofill chips missing at the keyboard's first show on the Compose root, with E52's fixture autofill service. Main's build, whose Compose root this branch shares, missed on 2 of 58 shows on emulator-5556 on 2026-12-06, both in a run whose system log was not read. On 30 opens whose log was read the keyboard asked before the service answered and drew the 8 it was sent, and 48 shows in such runs had no miss. Owed: a miss with the log read, to tell a request made late from 8 sent and dropped. Also: on the first open after `am instrument` restarted the keyboard's process, the keyboard did not show within 15 s in 2 of 4 runs; whether a cold start does that without the restart was not tried. | [phase3-view-root, the first show again](phase3-view-root.md#inline-chips-at-the-first-show-e101-2026-12-06) |
| E123 | Early stops in the `editor` and `input` suites. Three causes are found and fixed: a dropped tap on the renderer switch (the harness now reads the switch's own state), keys built from a field start's half-done state (the caps wait), and a probe digest that missed composing-span changes. With all three fixes, 10 `editor` runs and one `input` run passed on emulator-5558. Owed: the one word-delete stop, which did not come back in 19 runs; a stop that keeps the probe's `edits.json` would show how much the hold removed. | [editor-early-stops](editor-early-stops.md) |
| E124 | `entry`'s four `.flex` cases, on `aw_keyboard` and `aw_keyboard_ssd` alike since `1a3bd19c7`: a settings activity that finishes for good now empties `cache/backup-and-restore/`, where the test kept its `.flex`, so the importer's read failed and it stayed on its plain route. The test now writes the file again just before each `.flex` intent, and `entry` passed 25 of 25 on aw_keyboard (emulator-5558). The phone is not affected: a file opened or shared there comes as another app's content Uri, which the importer reads into its own `importer` workspace. Owed: `entry` on aw_keyboard_ssd with the fix. | [settings-final-source, three modes](settings-final-source.md#three-modes-that-fail-on-this-avd-e124-e125); [settings-final-source-ssd](settings-final-source-ssd.md#two-of-the-three-modes-are-regressions-e124-e125) |
| E125 | `editor-add`'s stop at `picker_lists`, on `aw_keyboard` and `aw_keyboard_ssd` alike since `3a1241697` gave the test package a second `GET_CONTENT` picker: DocumentsUI lists one per package, and the window at the stop on aw_keyboard shows the fixture picker listed and not the wrong-type one; `19cff58cf`, its parent, passes. `import`'s *Open with* stop on aw_keyboard was the step's: Android there lists the keyboard and Google Wallet, so *Open with* is the list kind. The step now chooses the app's row, and `import` passed all 19 steps on emulator-5558. Owed: one test picker, or each test enabling only its own, then `editor-add` and `file-choice` on both AVDs; `import` on aw_keyboard_ssd with the new step. | [settings-final-source, three modes](settings-final-source.md#three-modes-that-fail-on-this-avd-e124-e125); [settings-final-source-ssd](settings-final-source-ssd.md#two-of-the-three-modes-are-regressions-e124-e125) |
| E127 | `ui`'s last step on `aw_keyboard` (API 36). Of 5 runs on 2026-12-06 that reached it, 2 (19:51 and 20:19) walked all 102 screens and then stopped because the keyboard picker had not closed within the wait after Back. At each stop the picker's window was focused and settings' was gone, so the Back most likely reached settings before the picker took the focus. Each run's own clean-up restore then found the keyboard's process not started (*The original IME did not start*); the baseline verified after the restore that followed. Owed: wait for the picker's window to take the focus before Back, as the listed-only path waits for the menu, give `SettingsDevice`'s restore E126's start, then several `ui` runs in a row. | [settings-final-source, E4](settings-final-source.md#e4-the-group-1-walk) |

## Not device checks, but still owed

These need no device. They are listed so they are not lost.

* A right-to-left line that does not wrap, in a Rust settings field, starts at the field's left edge; a full-width Compose `TextField` may right-align it. Not checked, and nothing types right-to-left text into a settings field today (E47). Wrapped right-to-left paragraphs end at the right edge since settings-owed-2. ([settings-owed-2, wrapped right-to-left paragraphs](settings-owed-2.md#wrapped-right-to-left-paragraphs-end-at-the-right-edge))
* GIPHY live results need an API key. ([stage2-consolidation, open items](stage2-consolidation.md#open-items))
* The settings renderer has no route transition and no dialog enter animation. TalkBack's page scroll jumps where Compose animates it. ([stage4-licences, device results](stage4-licences.md#device-results))
* Copying the read-only hex value. Step 8 built read-only text selection for the project licence (`project_licence/selection.rs`); the hex field does not use it yet. ([stage4-other-theme, owed](stage4-other-theme.md#owed))
* The English strings Jetpref and Material wrote are not translated. ([stage4-other-theme, owed](stage4-other-theme.md#owed))
* The clock-hand animation and Material's 100 ms pause are not matched. ([stage4-other-theme, owed](stage4-other-theme.md#owed))
* Focus highlights after a touch: whether a tap should hide them is a question for every Rust screen. ([stage4-other-theme, owed](stage4-other-theme.md#owed))
* One colour emoji still makes vello_cpu's 64 MiB atlas page resident. ([stage4-followup3, A6](stage4-followup3.md#still-owed))
* A disabled row's node is clickable on Compose and not on Rust. Neither offers the click action. ([stage4-followup4, still owed](stage4-followup4.md#still-owed))
* Jetpref's store defect is upstream. `SettingsPreference` works around it. ([stage4-followup4, still owed](stage4-followup4.md#still-owed))
* A Merge restore cannot bring back a setting left at its default, because the backup does not hold it. ([stage4-backup-restore, owed](stage4-backup-restore.md#owed))
* The project licence's horizontal scroll clamps at its ends, where Compose's `horizontalScroll` stretches. ([stage4-licences, where it differs from Compose](stage4-licences.md#where-it-differs-from-compose))
* A project licence recreated twice before its text has been read saves the held horizontal scroll as zero, so the text reopens at its left edge. The wait is a few milliseconds. ([stage4-licences, the project licence screen](stage4-licences.md#the-project-licence-screen))
* A hardware keyboard's Ctrl+C and Ctrl+A do nothing on the project licence's selection. ([stage4-licences, where it differs from Compose](stage4-licences.md#where-it-differs-from-compose))
* Setup's paragraphs are ragged right where Compose justified them, and its steps open without Compose's animation. ([stage4-setup, differences from Compose](stage4-setup.md#differences-from-compose))
* The project licence is shaped by parley in DroidSansMono, not by Android's text stack, so glyphs can sit a pixel apart from Compose's. With the Compose screen deleted there is no picture pair to measure it. ([stage4-licences, where it differs from Compose](stage4-licences.md#where-it-differs-from-compose))
* The LatinIME port's golden files have only been written and checked on macOS arm64, as CI runs. No `libm` function is reachable and `mul_add` rounds the same everywhere, so an x86-64 or Linux host should give the same bits, but none has run them. ([phase6-oracle-goldens, owed](phase6-oracle-goldens.md#owed))
* The per-step NLP operations the typing plan replaced (`PICK`, `LEARN`, `KEEP`, the `FIELD` op), the learner's and tap trail's per-step natives, and `WordLearner` and `AutoCorrectionUndo` in the test sources stayed because the frozen fan-out in `TypingTraceMatchTest` called them. Phase 6 retired that fan-out (`7a92198bf`), and `14cc68f54` retired `AIM`, `TALLY` and `TALLY_CHANGED`, which then had no caller. `PICK`, `LEARN`, `KEEP` and `FIELD` are still called by `NlpMatchTest`, `NlpLearningMatchTest` and the NLP binding and harness tests. Retire each op and native once nothing calls it. ([phase3-typing-fan-out, what is owed](phase3-typing-fan-out.md#what-is-owed))

## Notes

* This list has 4 confirm-on-the-phone items, 38 phone checks and 17 emulator checks.
* `SettingsUiOp.ROUTES` is retired (4162584d9). Its tests read the route list from a fixture the
  render crate pins to `catalogue::native_routes()`, and `scripts/settings-routes-mutations.py`
  shows they catch a wrong list ([stage4-compose-host, owed](stage4-compose-host.md#owed)).
* The mutation scripts' missing check that each case still matches its source is closed.
  `:app:checkMutationCases` (`scripts/mutation_cases.py`, in the gate and CI) checks every case of
  every script, and each script takes `--check`. Its first run found 18 stale cases in 10 scripts;
  16 now point at today's lines and were each caught in a real run, and the render path points
  typing-plan's two at the Rust that holds them now, so its `STALE` list is gone
  ([rust.md, checks](rust.md#checks)).
* E90 and E91 are closed by [fixture-references](fixture-references.md). Every fixture build of
  the test APK now runs `:app:checkFixtureReferences`, which checks that each class, method and
  field the fixture's own tests call is in the shrunk app, through supertypes; dropping
  `ThemeInfo`'s keep fails it, and of eight fixtures only icons misses anything (E97).
  `settings-device-baseline.py --verify` and `SettingsDevice` also compare the editor, importer
  and theme trees, as counts and digests, and fail on a leftover; their listing runs on a device
  for the first time at the next settings run.
* E97 is closed ([fixture-references, E97](fixture-references.md#the-icons-fixtures-drawables-e97)):
  the icons fixture's build keeps the seven drawables `IconGoldenDump` reads, their R fields and
  the resources, so `checkFixtureReferences` passes and `icon-golden.sh` passed on emulator-5556
  with both goldens unchanged.
* Four not-device items are closed by the Compose-free render path ([phase3-compose-free-path](phase3-compose-free-path.md)): the Material You palette is made in Rust (`crates/palette`, bit-exact with materialkolor on ART and on the desktop JVM); no class of the render package names Compose, which `:app:checkComposeFreeRender` now gates; a theme's `@font` files are drawn; and `typing-plan-mutations.py`'s `key-label-dropped` and `disabled-keys-enabled` match again, pointed at the Rust that holds their logic, and are caught ([the smartbar's cases](phase3-compose-free-path.md#the-check-no-compose-in-the-render-package)).
* The full-screen landscape clipping of a top-row key's popup and press bubble is closed. The
  plain-View root raises the keyboard's surface above the window's extract view while a finger
  is down or a popup is open, and the device check on emulator-5558 showed both whole
  ([phase3-view-root](phase3-view-root.md#insets-and-the-full-screen-editor)).
* E41, the subtype switch's rebuild slower on the key-graph branch, is closed. simpleperf's
  software clock runs without root, and its profile puts the subtype's own work under a
  millisecond a switch; the one real cost it found, glide rebuilding its index on a subtype
  switch, is fixed, and a subtype switch now costs 48 to 62 ms less CPU than on main
  ([phase3-theme-subtype](phase3-theme-subtype.md#switch-timings-the-profile-e41-and-e44)). P30
  carries the phone's timing.
* E44, the mode switch slower on the theme branch, is closed. A system trace puts the release's
  wait in agent-device's tap injector, before the event reaches system_server, and the frame
  after it waiting for the emulator's vsync, on main as much as on the branch; mode switches
  were level in the final runs
  ([phase3-theme-subtype](phase3-theme-subtype.md#switch-timings-the-profile-e41-and-e44)). P30
  carries the phone's timing.
* E54, phase 6's 19 device comparisons, is closed. Their answers are 17 golden files: 11 written
  on emulator-5556 into the test APK's assets, and a1's and the extension maintainer's JVM one on
  the host. Each family's device fault is caught before and after, and the references are
  deleted ([phase6-kotlin-references](phase6-kotlin-references.md#what-happened)). P37 carries
  the phone's check of the goldens.
* Phase 6's Kotlin half is closed. Of the inventory's 166 `Reference*.kt` files and `ReferenceCaps.java`,
  which it missed, none is left: 164 were retired, `ReferenceEditorRange` was production's
  `EditorRange` but for its name, and the platform stand-ins are fixtures (`FixturePlatform`,
  `FixtureCaps.java`). The one `Reference*` file in the test sources, `ReferenceSnyggPalette`, came
  after the inventory and calls the real materialkolor scheme
  ([phase6-kotlin-references, kept, and why](phase6-kotlin-references.md#kept-and-why)).
* The six frozen copies declared inside test files, which phase 6's inventory missed, are
  retired. `ReferenceSystemQueue`, `ReferenceChromeSizing`, `ReferenceSegmentation`,
  `ReferenceOneHanded`, `ReferencePanelScroll` and `ReferenceSubtypePanel` are 9 goldens now, each
  case 1. The goldens catch every fault the copies caught (51 of 53) and one the fling spline's
  tolerance let through (52 of 53)
  ([phase6-kotlin-references, the seventh branch's verdicts](phase6-kotlin-references.md#the-seventh-branchs-verdicts)).
* `Subtype`'s unused `@Serializable` is gone (`fb85aea46`). The stored subtype list is Rust's
  settings codec's JSON, which never passed through it, and a stored subtype survived the change
  on emulator-5556 under both renderers
  ([phase6-kotlin-references, what moved](phase6-kotlin-references.md#what-moved-and-what-was-found)).
* The 17 frozen functions and inline rules phase 6's inventory missed are settled. 16 are retired
  onto 16 goldens, each case 1, which catch every fault the copies caught: 80 of 81, the 81st an
  equivalent mutant under the test's measure, listed above. `referenceIconPath` stays: it writes
  the icons' golden (`crates/icons/tests/fixtures/golden.tsv`), as `GoldenTape.ofReference` writes
  a JVM one
  ([phase6-kotlin-references, the eighth branch's verdicts](phase6-kotlin-references.md#the-eighth-branchs-verdicts)).
* The seed gap `preview-unbounded` is closed. A cargo test and a JVM check now hold the dictation
  preview to its last 160,000 samples through 15 s of speech (`908aa9630`), and `inline_rules`
  catches it: 41 of 41 ([phase6-kotlin-references, proof](phase6-kotlin-references.md#proof)).
* The smartbar plan's unread `shown::ICON` column is gone (`f7ee3f86b`), as `shown::KEY_ICON` went
  before it: no Kotlin read it, and `DRAWN` carries the token drawn
  ([phase6-kotlin-references, what moved](phase6-kotlin-references.md#what-moved-and-what-was-found)).
* E56, the strip's extra frames on the Compose-free render path, is closed. After a press whose
  words must be found again, Rust's row empties before it refills, and the path's cheaper
  rebuild drew the emptied row more often; padding that rebuild by 8.2 ms brought it back to
  main's count. The strip now keeps its words while their refill is due, for at most 200 ms, and
  one press gives one strip change: 308 strip-only frames for 308 presses, against main's 318 to
  335 and 354 to 361 with the hold bypassed, with the final words no later
  ([cpu-p95-results](cpu-p95-results.md#the-strips-emptied-row-e56-2026-11-23)).
* E46, the Rust renderer drawing an Arabic subtype's name and some IPA hints as boxes, is
  closed. `RendererFonts` asks the platform which face it draws each script with, Rust falls
  back to that face, and a cluster no single face covers is split as Minikin splits it. The
  settings path now draws right-to-left lines in visual order. The space bar matches Compose
  for Arabic and Hebrew on emulator-5558, and every IPA hint draws, three more than Compose
  draws ([script-fallback](script-fallback.md)). P45 carries the phone check and E70 the CPU
  trial.
* P20, the theme manager's *Create* and *Edit* handing the extension editor to Compose, is
  closed: compose-removal step 10 deleted that hand-off, and Rust draws the editor. P26 carries
  its phone check.
* Compose's empty user dictionary route, which handed back to Rust's dictionary list, is
  closed: compose-removal step 12 deleted `Routes.kt` and the route with it
  ([stage4-compose-host](stage4-compose-host.md#what-was-deleted)).
* Two not-device items are closed by [zip-parent-dirs](zip-parent-dirs.md): a ZIP missing its
  folder entries no longer reads as unreadable in Restore and extension import, and a theme
  zipped without directory entries loads. Rust's archive plan names the directory each entry
  needs; `ZipUtils.unzip` makes it and writes to the canonical path Rust checked. A theme zip
  without directory entries, imported on emulator-5558, took effect.
* Phase 6's other uncounted `phase6-mutations.py` cases are closed: the first branch's two
  reader cases, the second branch's 21, the sixth branch's 14 and the eighth branch's one. 22 now
  fail at an assertion in a new test, or in an existing one a family now names. Two of those had
  been caught only by a crash, popups' `grid-initial-index-right` and assembly's
  `merge-an-empty-layout-missing`, and two had been taken for equivalent mutants, accessibility's
  `top-level-domain-read-as-an-action` and the preview's `newest-character-dropped`. Nine are
  caught by a crate's own cargo tests, which no JVM trace reaches, and stay in the cargo scripts
  that run them, and six equivalent mutants left their families with the reason; one of them, the
  key graph's `key-icon-on-every-action`, has since lost the redundant branch it mutated. The
  last, touch's `letter-swipe-after-a-move`, is settled by a production decision: a pointer keeps
  the key it went down on, which leaves the case an equivalent mutant, and eight new touch cases
  ask that rule of each reader that took a key by its index. The runs also found nlp's
  `candidate-id-lost` not compiling since `fe49b7f86`; it compiles and is caught again. No
  production bug was found: Kotlin cancels every pointer when the keyboard is replaced, so no
  reader acted on another key in production. No golden changed ([phase6-kotlin-references, the
  mutation gaps settled](phase6-kotlin-references.md#the-mutation-gaps-settled); [a pointer keeps
  its key](phase6-kotlin-references.md#a-pointer-keeps-its-key)).
* Phase 6's third branch's 14 uncounted `phase6-mutations.py` cases are closed. Each of the 13
  seed gaps has made-up inputs that reach it, with answers recorded from the references at the
  family's generator commit into new goldens, and `time-dot-refused` is caught by an assertion on
  the stored-time rule. Rust matches the references on every new input. All 165 cases of the
  app, lib, rust boundary and settingsui drag and scrollbar families are caught
  ([phase6-kotlin-references, proof](phase6-kotlin-references.md#proof)).
* Six emulator checks are closed by [settings-owed-2](settings-owed-2.md#emulator-checks), on
  emulator-5558 with the Rust renderer: E21 (our keyboard typing into Rust settings fields), E22
  and E26 (a top-row key's popup and the press bubble in landscape without full-screen mode and
  in one-handed mode on both sides), E34 (the smartbar's extended layout, incognito icon and
  text action), E50 (the crash loop) and E38. E38's question is answered: the renderer posts no
  frame without the keys. What it found, the window shown empty after a stop, was E72.
* E72 is closed by [cold-start-blank](cold-start-blank.md#before-and-after), on emulator-5558. After
  a force-stop, the keyboard's first scene had no keys, so it outgrew its first surface and its
  first frame failed to post; a second surface then drew the keys. A frame its buffers do not fit
  now waits while the same surface is resized, and the keyboard and theme managers are made when
  the service starts. Five cold starts went from 82 to 222 ms empty, black in three, and 2
  surfaces each, to 0 to 35 ms empty, never black, and 1 surface. E73 and E74 are what it left.
* E48 is closed by [a11y-refresh](a11y-refresh.md), on emulator-5556. While accessibility is
  enabled, `RendererAccessibility.refresh` parsed the whole semantic snapshot at every scene and
  touch. Now Rust sends the nodes that changed since the generation Android holds, or the whole
  tree on a layout swap. Kotlin applies them to a new, immutable tree, so a node provider reads
  one whole tree. The events are the same: 216 refreshes over 40 switches matched today's rule
  one for one. In the same session, refresh went from 38.2% to 22.0% of the main thread's samples
  in mode switches and from 35.1% to 18.6% in subtype switches. Main-thread CPU went from 14.5 to
  11.5 ms (mode) and from 12.5 to 10.0 ms (subtype) a switch.
* E74 is closed by [first-frame-window](first-frame-window.md), on emulator-5558. Tying the
  window's first frame to the surface's with `surfaceRedrawNeededAsync` was tried and measured.
  On one build, with the wait on and off alternately, it showed the window and its keys 59 ms
  later on average over 8 cold starts (5 to 94 ms), to hide a gap of 0 to 47 ms on the base
  build and none in those 8 starts without it. It is not committed. A sooner first frame from
  the render thread, which would close the gap, is E75.
* E73 is closed by [fresh-process-start](fresh-process-start.md#parts-3-and-1-against-main), on
  emulator-5558. When Android started the keyboard's service only as a field was focused, as
  after a reinstall or an update, the first frame had no keys. The main thread waited 0.65 to
  0.79 s for the fonts in the window's first traversal, and the layouts waited for the main
  thread. The fonts' answer is now kept between processes (part 3), and the layouts reach the
  keyboard off the main thread (part 1). Against main, over six such starts each, the keys came
  913 to 1,030 ms after the process's start instead of 1,423 to 1,718, and the main thread
  waited 0 to 138 ms for the fonts. Cold and warm starts were unchanged. Hiding the keyboard
  until its layouts came (part 2) was measured and not kept. The window now shows without keys
  for 17 to 183 ms on such a start, black on 3 of 6; that gap is E75's.
* E20, E23, E25 and E51 are closed by [settings-device-runs](settings-device-runs.md), on
  emulator-5556. `SettingsOtherThemeDevice`'s Back up and Restore step and its theme manager step
  ran on both clocks and passed, once a kept getter and a scroll to a theme below the fold were
  fixed. A new last step drives the Rust theme editor's Save and reads the stylesheet back from the
  workspace: 264 properties, 263 after deleting one, the rest unchanged; two broken Saves made it
  fail. `crash` mode ran end to end in light and dark and passed. The walk also found a race in the
  keyboard: a field's first suggestion request could be dropped by the field's own start, so the
  strip showed its actions instead. The field is now reported before its content is published,
  and a new first step, which holds the main thread until the request has begun, failed in 3 runs
  of 3 without that fix and passes with it. E90, E91 and E92 are what it left.
* E92 is closed by [field-start-selection](field-start-selection.md), on emulator-5556. A
  selection update can reach the keyboard between a field's input start and its view start, and
  its content starts the field's first suggestion request. The field event at the view's start
  dropped that request, and the view's content, the same whenever the cursor was back where input
  started, asked nothing, so the strip showed its actions; no race was needed. The field event now
  goes at input's start. A new step, `SettingsFieldUpdateDevice`, failed in 3 runs of 3 without
  that and passed 3 of 3, on both clocks, with it. E93, E94, E95 and E96 are what it left.
* E93 is closed by [field-start-cursor](field-start-cursor.md), on emulator-5556. After a move
  between a field's input start and the keyboard's view start, a typed key landed at the cursor,
  since it commits at the field's own; a suggestion taken before the field's next update did not,
  since it replaced the composing region the view's start had set from `EditorInfo`'s stale
  selection. The view's start now reads the field's selection. A new step,
  `SettingsFieldSelectionDevice`, failed in all 5 walks it ran in without that and passed in all
  16 with it, on both clocks. E110 and E111 are what it left, and E96 recurred twice.
* E96 is closed by [configure-order](configure-order.md), on emulator-5556. A refresh of the
  suggestion session's settings, which read the field's content before the keyboard's view
  started, could reach the session after the view's request began, and its changed context
  dropped the request; nothing asked again, so the strip showed its actions. `NlpManager` now
  reads the content and gives it to the session under the lock a request begins under. A new
  step, `SettingsConfigureOrderDevice`, holds both refreshes and the main thread in that window
  and lets them go in any order: without the fix it dropped 12 requests in 72 trials and every
  walk failed; with it, none in 240, on both clocks. Nothing new is owed.
* E95 is closed by [field-move](field-move.md), on emulator-5556. A move to a field whose content
  equalled the last field's asked for no suggestions whenever the keyboard's content collector, on
  `Dispatchers.Default`, missed the cleared content between them: the move clears the content and
  sets the new field's in one message, and the field event had cleared the strip. It needed no busy
  device: one free move in 22 missed it. The keyboard now publishes the content with how many
  times it was cleared. A new step, `SettingsFieldMoveDevice`, failed every walk without that, with
  no held move showing words, 28 of 28, and passed 6 of 6 with it, 72 moves of 72, on both clocks.
  Nothing new is owed.
* E94, E111 and E112 are closed by [field-start-reference](field-start-reference.md), on
  emulator-5556. `SettingsFieldStartDevice` read the generation its request must move past at the
  publish, after the keyboard's collector was told of the content. A probe that let the keyboard's
  request begin first failed it in 3 walks of 3, at the check that a request began. E111 was that
  failure: its receipt named the wait before the check, which had passed. The step now reads its
  reference before input starts and counts a later request, pending or answered: 8 of 8 under the
  same probe. E112, found while reading: a collector that asks late, after the view's start, asks
  twice, and the second request replaces the first, which the hold could take. A probe failed the
  step in 4 of 6 walks that way, and the committed step in 3 of 7. The step now takes a later
  request's answer too, and passed 6 of 6 under that probe. With the field event sent again after
  the publish, the bug it was written for, it still failed 3 of 3. Nothing new is owed.
* E110 is closed by [control-start-selection](control-start-selection.md), on emulator-5556. The
  view's start set whether text is selected, which enables Copy and Cut, from `EditorInfo`'s
  selection, so a selection made or cleared with the keyboard hidden was heard, then undone when it
  showed, and no update set it again: Copy stayed disabled with text selected, or enabled with
  none. The view's start now takes it from the field's selection, read once for the editor's start
  too. A new step, `SettingsFieldSelectedDevice`, failed in both walks it ran in without that, 0 of
  4 attempts right, and passed in all 6 with it, on both clocks. Nothing new is owed.
* E43 is closed by [settings-entry-device](settings-entry-device.md), on emulator-5556.
  `SettingsEntryDevice`, the instrumentation's `entry` mode, sends the launcher's intent, the
  keyboard's settings action, setup's return, the dictation and unknown links and a `.flex` opened
  and shared to `FlorisAppActivity` through Android: to a new activity, to the open one and around
  a rotation, 24 cases and the importer's cleanup. It passed 3 runs of 3. Broken, `onNewIntent`
  failed 11 cases, `onCreate` 22, and routing a recreated activity's intent again 6. The process
  ending is the `death` mode's. Nothing new is owed.
* E36 is closed by [extension-screens-device](extension-screens-device.md), on emulator-5556.
  `SettingsExtensionsDevice`, the instrumentation's `extensions` mode, walks the Rust extension
  screens as their hand check did: the home and its two links, a theme extension's page and its
  maintainer's dialog across a rotation, a keyboard and a language pack extension's pages, three
  routes no row opens, and a theme extension made, given *Edit* and *Delete*, and deleted after
  its question survives a rotation. It passed 3 runs of 3, 27 steps each. Broken, no extension
  deletable stopped it at the made extension's *Edit*, and an update link short of one extension
  at that link. Nothing new is owed.
* E37 is closed by [extension-import-device](extension-import-device.md), on emulator-5556.
  `SettingsImportDevice`, the instrumentation's `import` mode, checks fix 9 in `CacheManager`
  first. With every `Dispatchers.Default` worker held, a read does not return until its workspace
  is listed, and a read that fails part way keeps nothing. Then it makes a theme extension, exports
  it through Android's *Create document* picker into Downloads, deletes it, opens the export from
  the Files app through *Open with*, and imports it back. Last, a shared file the importer cannot
  read is reported and leaves nothing. It passed 3 runs of 3, 19 steps each. Each of five breaks
  stopped it at the step it guards: the read's wait, the failed read's cleanup, the export's
  writing, the `VIEW` route and *Import*'s install. Nothing new is owed.
* E42 is closed by [extension-editor-device](extension-editor-device.md), on emulator-5556.
  `SettingsExtEditorDevice`, the instrumentation's `editor` mode, makes a theme extension and
  saves it, then saves over its installed archive. Each time, the archive must be written in the
  editor's workspace and moved out, then found whole in the theme folder. The runner's half then
  opens it with *Edit* under the stock keyboard, ends the app's process while settings are stopped,
  and opens the app again: the editor must take the same workspace in `noBackupFilesDir` up again,
  and *Cancel* must close it. It passed 3 runs of 3, 17 steps each. Each of three breaks stopped it
  at its own step: workspaces in `cacheDir`, the managers made on first read, and the archive
  zipped straight into the theme folder. E113 is new: the path check and *Add*'s type check, which
  the old entry also named.
* E113 is closed by [extension-editor-device,
  E113](extension-editor-device.md#paths-and-a-picked-documents-type-e113), on emulator-5556.
  `ExtensionEditorInsideTest`, on the JVM, refuses a path that leaves the workspace through `..`,
  a symbolic link or a sibling folder whose name starts with its own. An absolute path is read
  under the workspace, so it stays inside, and the test pins that. On the device,
  `SettingsExtAddDevice` picks a text file for Fonts' *Add* through Android's picker, from a
  picker in the test package, and *Add* refuses it: nothing is copied, the toast says why and the
  sheet stays. It passed 3 runs of 3, 12 steps each. With the type check deleted, it stopped at
  `nothing_copied`. Nothing new is owed.
* E24 is closed by [setup-notifications-device](setup-notifications-device.md), on emulator-5556.
  `SettingsSetupDevice`, the instrumentation's three `setup-*` modes, opens setup's notification
  step with the permission unasked and presses *Grant Permission*. With Android's dialog open, a
  rotation and a switch to dark mode each recreate the activity, and *Allow* and *Don't allow*
  must reach the new one: it stores the answer and reads the step as allowed, or as denied with
  its button kept. Android 16's dialog ignores a tap outside it, so only Back closes it unanswered.
  The step must then read as blocked, and *Open Notification Settings* must open the app's page.
  It passed 3 runs of 3, 30 steps each, and five breaks each stopped it at the step they break.
  The test waits for the app's preferences to load first, and E43's entry test now does too.
  Nothing new is owed.
* E32 is closed by [theme-editor-files-device](theme-editor-files-device.md), on emulator-5556.
  `SettingsFileChoiceDevice`, the instrumentation's `file-choice` mode, adds a font and an image to
  an extension's archive files through Android's pickers, from a picker in the test package. It
  picks the font as two `@font` sets' `src` and the image as the window's background, saves, and
  checks the keyboard draws both: its keys' label areas hash differently on the extension than on
  Floris Day, and the image covers part of its band. Then it moves the bold set above the plain
  one and reads the archive's order back. It passed 3 runs of 3, 32 steps each, and four breaks
  each stopped it at the step they break. It found a Save lost when pressed just after the theme
  editor closed, which 7d189caa9 fixes. E114 is new: the theme editor's value dropdowns have no
  accessible name.
* E31 is closed by [label-fit-device](label-fit-device.md), on emulator-5556.
  `SettingsLabelFitDevice`, the instrumentation's `label-fit` mode, installs a theme extension
  with the space key's font at 36sp and the long-press box's at 96sp, and adds English, Hebrew and
  Chinese subtypes with their names shown in their own language. Each name is cut with an
  ellipsis inside the key as drawn, not a pixel of the other keys changing, and the Hebrew line
  starts at the key's right. *e*'s choices are narrowed to keep clear of their cells' sides, and
  nothing outside the cells changes when the popup opens. It passed 3 runs of 3, 35 steps each,
  and three breaks each stopped it at the step they break. Nothing new is owed on a device; a
  choice still too tall for its cell is cut there, which is owed below as a decision. (Decided
  since: the popup grows, [popup-grows](popup-grows.md).)
* E19 is closed by [backup-restore-device](backup-restore-device.md), on emulator-5556.
  `SettingsBackupDevice`, the instrumentation's `backup-saf` mode, backs up from Other with every
  group ticked, saving in Downloads through Android's *Create document* picker. It swaps a theme
  extension, drops a clip and changes three settings, then restores the archive through Android's
  files picker with Erase. Every preference's stored form, the theme and keyboard folders' files
  and the clipboard's clips must come back, compared by hash. A metadata-only version-63 archive
  must show a846b8ab's message, by hash, and offer nothing, and the MIME, locale and reference
  answers must hash as a846b8ab's did on 2026-11-14. It passed 3 runs of 3, 32 steps each, and
  seven breaks each stopped it. It found that the settings fixture's build removed the members
  the utility questions call, which the reference check could not see; they moved to
  `acceptance.UtilityCases`, and the settings fixture keeps them. Nothing new is owed on a
  device; whether closing settings on Restore should delete the copy it read is owed above as a
  decision. (Decided since: it does, [restore-copy-on-close](restore-copy-on-close.md).)
* E12 is closed by [dial-plural-device](dial-plural-device.md), on emulator-5556. `other-theme`
  passed 3 runs of 3 on both clocks, 14 of 14 booleans each, and its 24-hour walk waits for
  "1 hour" on the dial each time it opens a time dialog. With the hour plural's `one` reading
  "hours", the 24-hour walk stopped at that wait. The step had also passed, unrecorded, in E20's
  four runs of 2026-12-05. Nothing new is owed.
* E114 is closed by [theme-editor-value-names](theme-editor-value-names.md), on emulator-5556.
  The theme editor's value dropdowns, its typed value's field and the property search line had no
  name; the value is now named *Value* and a field with no title by its hint. `file-choice` finds
  the list of values and a colour's dropdown by name, 34 of 34 steps in 3 runs, and a break of the
  name stopped it there. With TalkBack on for those two sheets, it spoke *Value* and *Button* for
  each before the click, and the image and the colour were chosen, in 3 runs of 3. E71's row is
  unchanged: this image has TalkBack, so the heard check ran here. Nothing new is owed.
* Closing settings deletes Restore's copy, decided 2026-12-06
  ([restore-copy-on-close](restore-copy-on-close.md)). When settings finishes for good, not on a
  turn, and no file job runs, `cache/backup-and-restore` goes, all but an archive a share target
  may still be reading. `backup-saf` found the copy kept through two turns and gone after the
  close, 38 of 38 steps in 3 runs, and each of two breaks stopped it. Nothing new is owed.
* A clipboard history lacking a column, as one at version 1 would, is deleted, decided 2026-12-06
  ([phase5-stores](phase5-stores.md#a-history-lacking-a-column-2026-12-06)). It imports as empty,
  so the import deletes it, and it is logged once, "lacks a column: deleted", not at every start.
  A fixture of version 1's table under the history's name, which main never shipped, and a device
  test cover it; both new mutation cases were caught on emulator-5556. Nothing new is owed.
* A swipe goes on across a keyboard replacement, decided 2026-12-06
  ([keyboard-replaced-touch](keyboard-replaced-touch.md)). A finger on a key the new keyboard
  still has, matched by the key's identity and not its index, goes on with that key at its new
  index, its popup and press bubble with it; one on a key that is gone is cancelled, as every
  finger was before. Host tests and six new mutation cases cover it. No device check ran, since
  agent-device cannot keep one finger down while another replaces the keyboard: E115 owes it.
* A long-press choice too tall for its cell grows the popup, decided 2026-12-06
  ([popup-grows](popup-grows.md)). Each row is as tall as its tallest choice's fitted line and
  never shorter than Compose's; the popup grows upward from Compose's bottom row and is moved
  down only to keep its top in the drawing buffer. A theme that sets the choices' text rules
  keeps Compose's clip. Seven host tests and seven new mutation cases cover it. `label-fit`, with
  four new steps, passed 3 runs of 3, 39 steps each, on emulator-5556: rows grew from 125 to
  221 px and every accent was drawn whole. Two device breaks each stopped it. Nothing new is
  owed.
* E75 is closed by [render-first-frame](render-first-frame.md), on emulator-5558. The render
  thread was not the cause: it is ready within 3 ms of the attach and draws in 14 to 25 ms, then
  waits for the main thread's first frame callback, which a fresh or cold start reaches 130 to
  390 ms after the attach. The keyboard now draws its first frame at the attach when the scene
  has keys. Against main, over 12 cold pairs, no start showed the window without keys, where main
  showed it in 5, for up to 116 ms. The time to keys did not change: cold 286 against 280 ms,
  warm 154 against 146 and fresh 1,076 against 1,092 (medians, 12 to 13 pairs each). Again on
  7587aed67, no cold start of 6 showed it, against 2, and fresh starts came out 35 ms later at
  the median over 12 pairs, from when their layouts and theme arrived, before the builds differ.
  Drawing at every attach, keys or not, showed fresh starts black more often and was not kept;
  why a scene without keys shows black is E76.
* E76 is closed by [keyless-black](keyless-black.md), on emulator-5558. The black was the base
  theme, which `ThemeManager` holds until it has loaded the selected one: the window's backdrop
  painted it when the root's first rebuild came before the theme, and painted it again only at
  the next frame callback, often after the window showed. Neither the background a keyless scene
  gets nor the buffer's opacity was the cause. The root now rebuilds before a draw whose theme is
  not the published one, and leaves the backdrop unpainted while the base theme stands in.
  Against main, no fresh start of 8 showed black, against 5, and cold and warm starts were
  unchanged. Drawing at every attach was measured again with the fix: the keys came no sooner and
  2 of 8 fresh starts showed black, so E75's condition stays.
* E47 is closed by [phase3-theme-subtype, E47 on the
  device](phase3-theme-subtype.md#non-latin-and-right-to-left-layouts-on-the-device-e47-2026-12-05),
  on emulator-5558. A local test extension gave a Russian and an Arabic layout; both drew with no
  boxes and typed exact on both renderers, with delete, the globe key, the subtype sheet and a
  rotation on the Rust renderer. The symbols page's brackets in an Arabic subtype follow the
  label-language setting, not the subtype: that is E98.
* E100 is closed by [settings-field-announce](settings-field-announce.md), on emulator-5558. A
  Rust edit node now sends `TYPE_VIEW_FOCUSED` as it takes the input focus, and
  `TYPE_VIEW_TEXT_CHANGED` and `TYPE_VIEW_TEXT_SELECTION_CHANGED` as an `EditText` does while it
  holds it. With TalkBack on, a tap on Select language's search got utterances with *Editing* and
  *Edit box*, and each key typed or deleted got one. E71's explore, editing-menu and Switch Access
  checks stay owed.
* E99 is closed by [keyboard-state-announce](keyboard-state-announce.md), on emulator-5558.
  TalkBack 16 speaks no window-state text from an input method on Android 13 and later, so the Rust
  renderer's state events for Shift, Caps lock and the mode were all heard as nothing. The keyboard
  now says them through a live region in its tree, in LatinIME's words and following Gboard as
  measured, and TalkBack spoke each one. What touch exploration adds is in E13.
* E98 is closed by [subtype-rtl-direction](subtype-rtl-direction.md), on emulator-5558. A
  keyboard now runs the way its subtype's letters write, on both renderers, and the subtype's
  language decides only when its letters have no direction. An Arabic layout's symbols `(` key
  types U+0029, which an Arabic paragraph draws as `(`, whichever way *Display keyboard labels in
  subtype language* is set; an Arabic language on QWERTY types Latin letters into left-to-right
  paragraphs, so its `(` key types U+0028.
* E99 and E100 first met in `RendererAccessibility` on main at 7f62b0f2c, and were checked again
  there on emulator-5558 on 2026-12-06, with TalkBack's log at verbose and only counts and fixed
  words read. Shift on and off, Caps lock, and Symbols then Letters were each heard as on E99's
  branch; a tap into Select language's search was heard with *Editing*, and a typed key was echoed
  once; on the Rust renderer an Arabic layout's `(` typed U+0029 and Arabic on QWERTY U+0028.
  Nothing differed from the branch runs.
* E45 is closed by [phase5-stores, Auto Backup on the
  device](phase5-stores.md#auto-backup-on-the-device-e45-2026-12-06), on emulator-5558. Main's
  backup imported into this build at its first start, and this build's restored its store byte
  for byte. This build's backup restored onto main's build leaves the store out, by main's rules,
  so installing this build again does not bring the words back. The known limit said it would;
  [decisions](decisions.md#the-keyboards-stored-data-is-a-rust-file-format-and-room-leaves-the-build-2026-11-22)
  is corrected.
* E52 is closed by [phase3-view-root, inline autofill on the
  device](phase3-view-root.md#inline-autofill-on-the-device-e52-2026-12-06), on emulator-5558,
  with a fixture autofill service that only a `-PautofillFixture=true` build has. It found the
  plain-View root drawing every chip 0 px wide, now fixed; after the fix both roots placed all
  eight chips 0 px apart, scrolled them and filled the form from the chip tapped. The Compose
  root's empty first show on 2 of 4 opens is owed as E101.
* E49 is closed by [phase5-edges, follow-along through a long
  list](phase5-edges.md#follow-along-through-a-long-list-e49-2026-12-06), on emulator-5558. Four
  readings of the probe's synthetic 30-row list, two from the screen and two from the top,
  queued every row they should, once each and in order, matched by length and hash, while the
  list scrolled on and back.
* E71's Switch Access half was tried on emulator-5558 on 2026-12-06
  ([settings-owed](settings-owed.md#edit-nodes-take-accessibility-actions-as-an-edittext-does-e33))
  and stays owed. Switch Access's setup guide took agent-device's media keys as *Next* and
  *Select*, but in use they never reached it. They are injected events, and only an input
  device's events pass through the accessibility input filter. A person needs a USB or Bluetooth
  switch or keyboard on the phone, or the emulator's window with a hardware keyboard.
* E39 is closed by [dictionary-state](dictionary-state.md), on emulator-5558. The device checks
  that hang on learned words start from the committed fixture, with the device's own files put
  aside and back by hash, or from the device's own state with `--dictionary device`, and print
  which by name and hash. After a backspace had kept "teh", the device run reported that state
  and did not correct; the fixture run corrected on both renderers and put the device's files back.
* E14 is closed by [repeat-timing](repeat-timing.md), on emulator-5558. The probe now records
  when each edit reached its field. On both renderers, three runs each, the 300 ms hold and every
  50 ms repeat deadline held exactly; the first deletion reached the field 304–308 ms after the
  down and the rest 50–61 ms apart. A letter's long-press gave one edit and did not repeat. The
  hooked APK had reached emulator-5556 on 2026-11-14; the 11-13 stall was the emulator's.
* E53 is closed by [status-bar-lag](status-bar-lag.md), on emulator-5558. The keyboard's top
  moved because SystemUI's status bar kept the old cutout's height, 126 or 132 px, after the
  cutout overlay changed with nothing else changing; it held for as long as watched, while the
  window manager had the new one. Both roots read the bar as reported, so there was nothing of
  ours to fix. The harness now nudges the font scale away and back after a cutout change, and
  ten captures of the seeded differential gave one value for every configuration. The settle
  timeout the row also carried is owed as E102.
* E55 stays owed, narrowed by [strip-kept-row](strip-kept-row.md), on emulator-5558. Every
  suggestion pass publishes an empty row before its list, so an editor change cannot keep a row,
  and a build with main's lookup would have found all 30 taps after an edit. Only `directly`,
  which production calls for glide alone and the typing trace for every show, publishes without
  one. A glide kept a row 4 times, only while the finger was down, so the tap that tells the two
  builds apart takes a second finger.
* E29 is closed by [typing-stalls](typing-stalls.md), on emulator-5558. All 60 wrong digests
  kept are explained: 58 as taps typed as their long-press hints, one to five each, the five the
  row named among them, and two as presses that typed nothing. The hints are the harness's. Every
  press drawn with its release was stamped 35 ms down, and the keyboard times a long press from
  the press's arrival, so a hint means agent-device delivered the release 300 ms or more late. A
  finger's touches have no injector, so there is nothing to compare with Gboard's. `run.sh` now
  keeps the probe's edit trace and exits 3 for stalled touches with their units. A trial during
  the full gate typed two hints, each unit 804 ms or more after its press, and was reported so.
* E6 is closed by [fixed-row-switch](fixed-row-switch.md), on emulator-5558. The Smartbar's
  fixed row, a checked and disabled switch, was cut from today's Rust and from follow-up 4's
  kept Compose pictures at 2.625, aligned at the row's top. In both themes none of the box's
  50,820 pixels differs by more than 3, without the edge band, and the track and thumb edges
  agree within 0.06 px. Nothing of ours differed.
* E102 is closed by [bars-settle](bars-settle.md), on emulator-5558. Posed 40 times through
  `put_system` during the full gate, and again with 30 busy processes beside it, at load
  averages up to 57 on 18 cores, all 80 settles held within 4.65 s, none needing a fourth read
  of the ten that 20 s allows. The failure did not come back, and 20 s is not too short. What
  moved the bars on 2026-11-23 is not known; if it happens again, `settle`'s error now gives
  each bar's id and frame at every read.
* E7 is closed by [dialog-title-switch](dialog-title-switch.md), on emulator-5558. The switch
  in a dialog title now sits on Compose's whole pixels: its box and node match Compose's at
  2.625, 3.0 and 3.5, and no pixel of its box differs by more than 3 outside the edge band at
  2.625, 2.8125, 3.0 or 3.5. Two differences in the dialog itself are left, as E103 (narrower
  at a smallest width of 480 dp or more) and E104 (shorter at 2.8125). `wm density` set
  each density, and the baseline now records the override and puts it back.
* E1 is closed by [prefs-restore](prefs-restore.md): follow-up 4 restored and verified the AVD
  on 2026-11-14. On emulator-5558 a pref changed through the app failed `--verify` on the files,
  and `--restore` put it back with every setting as before, with no `SettingsDevice.cleanup`.
* E10 is closed as accepted, a decision the lead made on 2026-12-06 and the owner may
  override ([stage4-followup4, still owed](stage4-followup4.md#still-owed)). Compose's
  screens are deleted at step K, so sub-pixel parity with them has no lasting value, and glyph
  ink about 0.12 px apart, or dialog buttons 1–3 px apart at non-linear font scales, is not a
  legibility problem.
* E103 is closed by [dialog-window-width](dialog-window-width.md), on emulator-5558. Compose's
  dialog window is the platform's `config_prefDialogWidth`: 320 dp, 440 dp on a large screen and
  580 dp from a smallest width of 600 dp. Rust now takes the same width. At 320 dpi, a smallest
  width of 540 dp, no pixel of the dialog differs from Compose's by more than 3 outside the edge
  band, where 123,529 did before, and in landscape at 320 and 420 dpi none does either.
* E104 is closed by [dialog-height](dialog-height.md), on emulator-5558. Compose rounds each
  dp padding to pixels on its own, which at 2.8125 made a list row 1 px and the buttons 0.5 px
  taller than Rust's sums. Rust now rounds each one. At 450 dpi the scroll area and buttons
  start on Compose's rows, and no pixel inside the card differs by more than 3 outside the edge
  band. The title switch's node starts a row above Compose's, which builds it from the track's
  centre; it is left, for E10's reason.
* E18 is closed by [settings-upgrade-device](settings-upgrade-device.md), on emulator-5558. Part A
  passes on both renderers, with the four digests and the long-delete oracle; the backup and
  utility checks are E19's. Settings seeded on 33b8db506 under a throwaway app id keep every
  stored value but `internal__version_last_use` through the upgrade to today's build, and
  removing the active subtype through the Rust screen changes exactly the two keys the old
  build's removal did, to the same bytes. The 17 extra records ran later as E122.
* E122 is closed by [settings-upgrade-device, Part A](settings-upgrade-device.md#part-a), on
  emulator-5558. On 2026-12-06 all 17 extra records matched those accepted on 2026-11-14, once
  `panels.py` reached emoji through the key beside the space bar and found the overflow's targets
  where they are now, and the controller replay put back the clipboard store. The `panels`
  records are byte-equal between Compose and Rust, and the lead looked at the run's screenshots.
* E35 is closed by [device-steady](device-steady.md), on emulator-5556. System UI's *isn't
  responding* dialog is now waited out, never answered: agent-device refuses every touch while a
  system dialog shows, the *Wait* button included, and its `alert dismiss` chooses *Close app*.
  Android took a frozen probe's dialog down 1.2 s after the probe resumed, and the helper, pointed
  at that dialog, saw it go and closed nothing. A command the dialog refused runs again only if it
  only reads, and a CPU trial it stopped runs again. E35's question of a load threshold is now
  E40's.
* E30 and E40 stay owed, narrowed by [device-steady](device-steady.md). The helper covers the
  parse error's retry, the held UiAutomation connection and the force-stop timeouts, and a real
  `cpu-trials.py` run through it passed on emulator-5556. E30 keeps the parse error's cause; E40
  keeps the device hub's failure, the tap the load held into a long press, and a load threshold.
* E16 is closed by [stage2-tts, final hold readback](stage2-tts.md#final-hold-readback-2026-12-06).
  The 2026-11-14 completion had already read the corrected volume and DND back, scanned logcat
  for `FATAL|AndroidRuntime` and shut `aw_keyboard_ssd` down; only the five stage 2 documents
  still called it owed. On 2026-12-06, on emulator-5556, the muted volumes and DND read back as
  the harness sets them, and a literal scan of the last four hours of logcat found no match. The
  five documents now point at both.
* E115 is closed by
  [keyboard-replaced-touch, on the device](keyboard-replaced-touch.md#on-the-device-2026-12-06).
  No hook in the keyboard was needed: the probe's new `RETYPE` broadcast changes its field's type
  and keeps the text, so input restarts and the number pad replaces the letters under one finger.
  On emulator-5556 a space swipe went on across the replacement, 16 more cursor steps and nothing
  typed, and a held `e`, gone from the number pad, was cancelled and typed nothing; the same hold
  with no change of type typed one unit. Built with the old rule, which cancelled every finger, the
  space swipe stopped at the replacement and the check failed.
* E40's hub failure has a second form, seen on 2026-12-06 from about 11:22 until about 11:57:
  one emulator that does not answer stalls the hub's listing for every device. The hub's `adb`
  calls to emulator-5558 hung, `device_list` timed out at 40 s and showed emulator-5556 as not
  booted, and `device_open` could not bind it until the listing recovered. Neither the hub nor
  its waiting calls were touched.
* E30 stays owed, narrowed by [device-steady, the parse error,
  reproduced](device-steady.md#the-parse-error-reproduced). agent-device's parse error is what a
  gesture run through its helper once reports when the helper's process dies before answering.
  Killed 3 s into a long press, the helper printed 2 lines, 73 characters, with no protocol line.
  The dead helper's finger then stayed down, and later gestures failed until the probe restarted.
  What ended the helper on 2026-11-22 is still owed.
* E30's next parse error will show its cause's kind: [device-steady, the helper's output,
  recorded](device-steady.md#the-helpers-output-recorded). The helper adds `--debug` to each
  agent-device call and takes its extra lines off again, so callers see what they saw before. On a
  parse error, the run's report holds the helper's output as counts and key names. On
  emulator-5556 a helper killed mid-gesture gave stdout 2 lines, 73 characters, with keys
  `INSTRUMENTATION_CODE` and `INSTRUMENTATION_RESULT:shortMsg`; a crash adds a `longMsg` key. The
  scripts that send their next gesture into the stuck finger without restarting the probe are
  listed, and nothing was built for it.
* E17 is closed by [stage2-dictation, final restoration on
  aw_keyboard_ssd](stage2-dictation.md#final-restoration-on-aw_keyboard_ssd-2026-12-06). On
  emulator-5556 the dictation fixture ran twice, once from the guest's baseline and once from
  prototype off, Always day and Floris Day, and each time the guest came back to its state before:
  accessibility, the IME, the encoder, and the microphone and notification grants compared by flag
  names, at once; the prefs file byte for byte at the keyboard's next write. No microphone or
  recording was needed. Right after a run the restored rows sit at the file's end, and the app's
  own `smartbar__shared_actions_expand_with_animation` can differ until the smartbar draws. The
  literal logcat scan's 25 lines are five `am instrument` starts, with no crash line.
* E2 is closed by [settings-final-source, E2](settings-final-source.md#e2-the-suite), on
  emulator-5558 (`aw_keyboard`). On the final source `ui`, `text`, `death` and `crash` passed on
  Rust, the only settings renderer since compose-removal step 12, so preference-byte parity between
  renderers has nothing left to compare. The closest check, against follow-up 4's files from its
  start, is E4's. The rest of `all` ran too: `entry`, `import` and `editor-add` fail on this AVD, as E124 and E125.
  The retained Compose path's 23 unlabeled controls are E5's.
* E5 is closed by [settings-final-source, E5](settings-final-source.md#e5-the-23-jetpref-nodes).
  The 23 Jetpref nodes, and the other Compose shapes follow-up 4 named, went with the screens that
  drew them in compose-removal steps 2 to 12: nothing in `app/src/main` builds them, the harness's
  named defects apply only to a screen with no Rust settings view, and E2's `ui` run audited 1015
  Rust nodes at 102 checkpoints with no violation and no known defect. None is Rust's. The real
  TalkBack session stays P6.
* E4 stays owed, narrowed by [settings-final-source, E4](settings-final-source.md#e4-the-group-1-walk).
  The group 1 walk passed on the final source, on Rust, twice, row for row as in follow-up 4's
  receipts for both renderers. Only the preference comparison is left.
* E3 stays owed, narrowed by [settings-final-source, E3](settings-final-source.md#e3-the-final-source-pictures).
  The capture ran on the final source, on Rust, in light, dark and font scale 2, 198 pairs. The
  strict diff can't match on `aw_keyboard`, whose cutout moves every page 69 px, so only the
  diff on `aw_keyboard_ssd`, or acceptance after looking at the pictures, is left.
* E124 and E125 are narrowed by [settings-final-source-ssd, two of the three
  modes](settings-final-source-ssd.md#two-of-the-three-modes-are-regressions-e124-e125). On
  `aw_keyboard_ssd`, at main `34cdd66b9`, `import` passes, so only its *Open with* stop is
  `aw_keyboard`'s. `entry` and `editor-add` fail there as on `aw_keyboard`, and each was pinned to a
  commit whose parent passes: `entry` to `1a3bd19c7`, whose closing of settings now deletes the
  test's `.flex` before it is sent, and `editor-add` to `3a1241697`, whose second test picker hides
  the first in DocumentsUI's list of apps. Both fixes belong to the tests.
* E3 stays owed, narrowed further by [settings-final-source-ssd,
  E3](settings-final-source-ssd.md#e3-the-pictures-on-aw_keyboard_ssd). On `aw_keyboard_ssd` the
  strict diff still matches 0 of 66 per theme, because that AVD's status bar is now 74 px against
  follow-up 4's 63. Row by row, every page matches but keyboard and its lower page, which differ
  only by `985137ca4`'s utility-key defaults and `e40a6ca1e`'s renamed renderer row. The dialogs
  keep the antialiasing of a half-pixel move. Font 2 is as in follow-up 4. emulator-5556 also had
  a display cutout by 20:16 that it lacked at 19:43, which is the lead's to look at.
* E124 is narrowed by [settings-final-source](settings-final-source.md#three-modes-that-fail-on-this-avd-e124-e125).
  The test writes its `.flex` again just before each intent, and `entry` passed all 25 cases on
  emulator-5558. A file opened or shared on the phone comes as another app's content Uri, read into
  the importer's own workspace, so the phone was not affected. Only `entry` on aw_keyboard_ssd with
  the fix is left.
* E126 is closed by [settings-final-source](settings-final-source.md#restoring-after-a-reinstall-on-api-36-e126).
  When the keyboard's process does not appear after `ime set`, `--restore` now opens the app once by
  its launcher entry, puts its files back and sets the keyboard again. After a reinstall on
  emulator-5558 it restored with no agent-device step.
* E125 is narrowed by [settings-final-source](settings-final-source.md#three-modes-that-fail-on-this-avd-e124-e125).
  `import`'s stop was its step: this AVD's *Open with* is the list kind, since Google Wallet is
  offered too. The step now chooses the app's row and still takes the one-app kind, and `import`
  passed on emulator-5558. The window at `editor-add`'s stop confirms the bisect: DocumentsUI lists
  the fixture picker, not the wrong-type one. A failure file now records the other window's
  controls, with any label that could be a file name kept as its length.
* E4 is closed by [settings-final-source, E4](settings-final-source.md#e4-the-group-1-walk).
  From follow-up 4's start, `ui`'s receipt kept its end file's lines by key and length: the two new
  Typing rows' lines are 40 and 33 bytes, the 73, and the other 121 come to 5251, follow-up 4's 5289
  less the removed renderer line's 38. The restore check now leaves out
  `smartbar__shared_actions_expand_with_animation`, the strip's state, as it does
  `smartbar__shared_actions_expanded`. Two of the five `ui` runs stopped at the keyboard picker's
  close, which is E127.
