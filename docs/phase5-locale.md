# Phase 5: Rust decides locale

2026-11-23 to 2026-12-04. Branch `all-rust/locale`, on main b519ab284. This is the last part of
phase 5's "decisions move to Rust" bullet ([all-rust](all-rust.md#5-platform-edges-m)).

This page starts with the inventory: every place Kotlin handles a locale on main, sorted into
decisions, which move to Rust, and platform calls, which Kotlin keeps. The rule used: a
**decision** chooses among values Kotlin already holds, and any platform would choose the same
way. A **platform call** asks something only Android or ICU can answer: a locale's name in
another language, casing for a language, the system's locales, or how `java.util.Locale` spells
a tag it was given.

Much of this moved before this phase. Tag parsing and building, the display-name format,
capitalization, auto-space, the emoji file for a locale, which personal words apply to a
language, how the words screen groups locales and which preset a picked locale is matched to
are already Rust's (see "Already Rust's" below).

## Inventory

### Decisions still in Kotlin (they move)

| Where (main) | What it decides | Note |
|---|---|---|
| `FlorisLocale.kt:131-150` `extendedAvailableLocales` | Which language-pack locales join the system's list, their tags, and that each is added once | A pack locale is added when its language and country are a system locale; with the bundled pack that adds `de_DE_neobone` and `ja_JP_jis`. A pack locale with no variant would be listed twice; none is bundled. The system's tags are built with one native call per system locale |
| `KeyboardManagerResources.kt:89-95` | The order of subtype presets: by display name, then `en-US`, `en-UK`, `en-AU`, `en-CA` first | `sortBy` compares UTF-16 units and is stable. `en-UK` is the bundled preset's own tag |
| `ComputingEvaluator.kt:109-127`, `RustKeyGraphs.kt:42,76-81` | Which locale names the language key (the language's own or the system's), and when the name is reused | Two one-entry caches, the subtype's and the default subtype's. Neither key holds the system locale, so a change of system language alone does not refresh a name made in it |
| `FlorisSpellCheckerService.kt:67-74` | Which subtype spelling uses: the keyboard's active one, or the default subtype with the system locale | |
| `OfflineVoice.kt:28-34` | The language and country a voice is chosen for: the default voice's, else the system locale's | The choice among voices is already Rust's (`ReaderRules.offlineVoice`) |

Three more look like decisions and are not. `SettingsLanguages.kt:62` and `SettingsWords.kt:104`
send each locale's names once (`distinct`); Rust's screens look names up by tag and decide
everything else. `ImeRootReads.kt:77-79` dates the clipboard in the context's configured locale,
which is Android's to say (its fallback covers an empty list, which Android does not normally
hand an app).

### Platform calls (Kotlin keeps them)

| Where (main) | Call | Why it stays |
|---|---|---|
| `FlorisLocale.kt:68-98`, `fromTag`'s construction | `Locale.of(language, country, variant)` | Android's spelling of a tag: its case, and the old codes `iw`, `ji` and `in` for Hebrew, Yiddish and Indonesian, which Android's `Locale` may use where the host JDK uses the new ones. `SubtypeSession` already asks Kotlin for exactly this |
| `FlorisLocale.kt:118, 125` | `Locale.getDefault()`, `Locale.getAvailableLocales()` | System facts |
| `FlorisLocale.kt:169-183` | `language`, `country`, `variant` | Android's spelling, as above |
| `FlorisLocale.kt:245-262` | `displayLanguage`, `displayCountry`, `displayVariant` | ICU names |
| `FlorisLocale.kt:326-334` | `lowercase`, `uppercase`, `titlecase` | Casing for a language (Turkish dotted i and the like). `crates/utilities`' module doc already leaves casing at the edge; the key graph asks Kotlin for it |
| `FlorisLocale.kt:290-306` | `equals`, `hashCode` | Identity of the wrapped `Locale`, used by caches keyed on it (`EmojiSuggestionProvider`, `TextKeyData`) |
| `FlorisLocale.kt:311-322` | The JSON serializer | Plumbing over `languageTag` and `fromTag`, both Rust's |
| `SettingsLanguages.kt:91-106`, `SettingsWords.kt:105-106`, `SelectSubtypePanel.kt:91`, `RendererSubtypes.kt:10` | Names for rows and panels | ICU names, formatted by Rust |
| `SettingsWords.kt:78, 90`, `SettingsCodecs.kt:26-35`, `SubtypeSession.kt:33,108`, `LanguagePackExtension.kt:33`, `UserDictionary.kt:85`, `FlorisUserDictionaryDatabase.kt:45`, `SettingsExtensions.kt:77` | A stored tag read and written again | Rust's parse and tag around Android's spelling |
| `TextKeyData.kt:186-200`, `KeyGraphRows.kt:115-118`, `KeyboardManager.kt:266` | Casing a key or word | Casing |
| `BreakIteratorGroup.kt`, `EditorPlanExecutor.kt:48-58`, `PageText.kt:93` | ICU break iterators | ICU |
| `TimeUtils.kt:26`, `LatinLanguageProvider.kt:90,306`, `Speaker.kt:60` | A fixed locale for a format or file, the system locale for voices | Constants and a system fact |

`FlorisLocale.kt:190-197` (`iso3Language`, `iso3Country`) has no caller; it goes.
`lib/compose`'s `Resources.kt:64-68` makes the same dates choice as `ImeRootReads`; it is Compose
and stays as it is.

### Already Rust's

| Decision | Where |
|---|---|
| A tag's parts (split on `-` or `_`) | `utilities::locale::parse` (`PARSE_LOCALE`) |
| Language and locale tags | `utilities::locale::tag` (`LOCALE_TAG`) |
| The display-name format: `Language (Country) [VARIANT]`, raw parts for missing names | `utilities::locale::display` (`LOCALE_DISPLAY_NAME`) |
| Whether a language capitalizes | `CAPITALIZES` |
| Whether a language takes auto-space | `crates/spacing` |
| Which emoji file a locale reads, by preference | `EmojiRules.resolveAsset` |
| Which personal words apply to a language | `suggest::personal_words::applies_to` |
| How the words screen groups stored locales | `render::settings_ui::words::group` |
| Which preset a picked locale is matched to, and the names the languages screen shows for a tag | `render::settings_ui::languages` |
| Whether the dictionary and spelling serve a language | `NlpOp.LANGUAGE`, `NlpOp.SPELL` |

### Bundled locales that matter for the proof

The localization extension bundles 46 presets. They include `en-UK` (not `en-GB`), `es-419` (a
numeric region), `IPA-IPA` (an upper-case language), `id` (Indonesian, which Android may spell
`in`), `de-DE-neobone` (a variant) and three-letter languages (`ast`, `kab`). The language pack
adds `de_DE_neobone` and `ja_JP_jis`. No right-to-left language has a preset or a character
layout: the bundled Arabic and Persian layouts are digit rows. A right-to-left check needs a
subtype made for it.

## What moved

Rust's `crates/utilities` keeps the locale rules, so four of the decisions joined `locale.rs`, with
their wire packets in `wire::utilities`; the fifth joined the reader crate, which already chose the
voice. Kotlin keeps every platform call above and asks Rust what to do with the answers.

| Decision | Rust | Kotlin now |
|---|---|---|
| The picker's locales | `AVAILABLE_LOCALES`, `locale::available` | `FlorisLocale.extendedAvailableLocales` sends the system's and the packs' locales as parts, in one call where main made one native call per system locale for its tag |
| The preset order | `PRESET_ORDER`, `locale::preset_order` | `FlorisLocale.presetOrder` sends each preset's names and parts, the packet Rust already formats a name from; `KeyboardManagerResources` publishes the presets in the order it answers |
| Which locale names the language key, and when a name is made again | `LANGUAGE_NAME`, `locale::language_name` | `LanguageName` (in `ComputingEvaluator.kt`) keeps the last name ICU gave under the key Rust answers: one for the subtype, one for the default subtype in `RustKeyGraphs` |
| Spelling's subtype | `SPELLING_FOLLOWS_KEYBOARD`, `locale::spelling_follows_keyboard` | `spellingSubtype` in `FlorisSpellCheckerService.kt` |
| The voice's language | `ReaderRules.offlineVoice`, `voices::wanted` | `OfflineVoice.choose` passes the default voice and the system locale; the native's two strings became two string arrays, so there are still 464 natives |

The setting values reach Rust by their enum names, which are wire constants (`UtilityNamesIn`,
`UtilitySpellingMode`); `LocaleRulesTest` fails if an enum and the wire part ways.

**The memo stays in Kotlin.** A name is ICU's answer, and ICU is slow, so Kotlin keeps the last one,
as main did; Rust decides everything about it but the lookup. The key is the setting's name and the
locale's parts, each prefixed with its length, so no two different keys run together. As ported, it
changed exactly when main's caches missed: main's subtype cache compared the `Locale` and the
setting, and a `Locale` made from parts is equal to another exactly when the parts are; main's
default-subtype cache compared the setting only, and that subtype's locale never changes. Since the
fix (below), a name made in the system's language also holds the system locale's parts, so it is
made again when the system language changes.

`FlorisLocale.iso3Language` and `iso3Country` had no caller and are gone. Production Kotlin is 25
counted lines shorter: 601 to 576 in the six files, with no new file.

## Proof

### Seeded traces against main

`LocaleDecisionsMatchTest` asks each decision seeded questions and records the answers on golden
tapes, by [the phase 6 method](phase6-kotlin-references.md). At the generator commit
(`96363df27`) main's Kotlin, kept as a test reference, wrote the tapes, and Rust's answers matched
every one. The deletion commit (`39ca4ef6a`) deleted the reference, and Rust is recorded against
the frozen tapes.

| Tape | Answers | What the questions vary |
|---|---|---|
| `locale-available` | 3,000 | Up to 23 system locales (real ones, the JDK's three that carry an extension, a variant, made-up codes) and up to 7 pack locales |
| `locale-presets` | 3,000 | Up to 39 presets among English's four, other English tags, made-up codes and empty parts |
| `locale-names` | 25,355 | 2,000 runs of 1 to 29 steps: the system language changes among four, the setting is drawn each step, and the subtype's or the default subtype's name is asked |
| `locale-spelling` | 8 | Both modes under four system languages |
| `locale-voices` | 20,000 | Up to 6 voices, a default voice in the list, outside it or none, and the system locale |

The tapes hold counts and digests, no text. A language key's name is recorded by where it was
made (in its own locale, the system's now, or an earlier system's), and presets are named in
American English among made-up codes, so a JDK update that renames a locale does not move a tape.
The names test also checks that names in their own locale and in the system's are each seen
at least 100 times, and that a name asked again at once is the one Kotlin kept, not a new
lookup.

### The one intended change

Main's two caches, ported exactly first, kept a name made in the system's language after the
system language changed ([decision](decisions.md)). The fix commit (`7da884e50`) puts the system
locale's parts in the key of a name made in the system's language;
`LocaleRulesTest.aNameInTheSystemLanguageFollowsAChangeOfSystemLanguage` failed before it, at its
first assertion. It changes 403 of the 25,355 names answers, every one a name main had made in an
earlier system language: 138 are now in the system's language and 61 in the language's own,
where main's were in an earlier system's, and 204 are now in the system's language, where main's
earlier name happened to be the language's own. The `locale-names` tape was rewritten from Rust
for them, checked twice, and its header says so. The match test now also expects no name from an
earlier system language.

### Faults the tests must catch

`scripts/locale-mutations.py` makes each fault, which must fail `LocaleDecisionsMatchTest` with
an assertion, then restores the file byte for byte and runs the match test, `LocaleRulesTest` and
`OfflineVoiceTest`. It writes through `mutation_cases.write`, and `--check` (`check_edits()`,
`check_flag()`) says whether every case still applies.

| Case | Fault | Generator | Deletion | Fix |
|---|---|---|---|---|
| `available-whole-tag` | A pack locale's variant must match too | caught | caught | caught |
| `available-repeats` | A pack locale listed as often as the packs name it | caught | caught | caught |
| `preset-ties-reversed` | Presets with one name in reverse order | caught | caught | caught |
| `preset-english-order` | `en-AU` before `en-CA` | caught | caught | caught |
| `name-own-swapped` | Own locale and system's swapped | caught | caught | caught |
| `name-key-without-setting` | The setting left out of the name's key | caught | caught | equivalent (below) |
| `name-key-without-locale` | The locale left out of the name's key | | | caught |
| `spelling-swapped` | Spelling follows the keyboard in the other mode | caught | caught | caught |
| `voice-default-ignored` | The system's language despite a default voice | caught | caught | caught |
| `name-key-without-system` | The system locale left out of the name's key (Rust) | | | caught |
| `name-system-not-sent` | The named locale sent where the system's belongs (Kotlin) | | | caught |
| `name-not-kept` | Kotlin keeps no name | caught | caught | caught |

The generator run was at `d8ebe5844`, the same change before the rebase onto `b519ab284`; the
restored suite passed 12 tests there and at the deletion commit, and 13 at the fix. The fix run
was at `22383e329`, which differs from `7da884e50` only in the tape's comment line. The
generator also moved `hardening-mutations.py`'s `read-aloud-default-forgotten` to `OfflineVoice`'s
new call, and that case was caught there.

**Left out as equivalent.** With the system locale in the key, leaving the setting out changes no
answer: a name in the system's language holds the system's parts and one in its own locale holds
none, each part prefixed with its length, so the two settings' keys never meet. That case became
`name-key-without-locale`.

### On the emulator

On emulator-5558, with the fix commit's APK from `scripts/install-dev.sh`. The app's settings and
stores were backed up first.

* **The presets dialog** lists English (United States), (United Kingdom), (Australia) and
  (Canada) first, then the rest by name.
* **The picker** lists German (Germany) [NEOBONE] right after German (Germany), and Japanese
  (Japan) [JIS] after Japanese (Japan), each once.
* **Switching languages.** Three subtypes were added for the check: English (United States)
  QWERTY, German (Germany) QWERTZ and Arabic (Egypt). With the utility key set to switch
  language, it steps English, German, Arabic; the space bar names each, and German draws QWERTZ
  with the euro as the D key's hint.
* **Names in their own locale.** With that setting, the space bar and the subtype list read
  Deutsch (Deutschland); set back to the system's with German still active, the key reads German
  (Germany) again.
* **Right to left.** No right-to-left layout or preset is bundled (above), so the Arabic subtype
  was made for the check from the English preset with its language changed, on QWERTY. Its name
  in its own locale is laid out right to left, but its letters draw as boxes on the space bar
  and in the subtype list: E46 ([owed checks](owed-checks.md)), which still holds. E47 still owes
  a check with a real right-to-left layout.
* **A change of system language (the fix).** With German active and names in the system's
  language, the system language was set to French: the space bar read Allemand (Allemagne) with no
  subtype switch, while the keyboard's process, started before the change, kept running. English
  was then restored as the system language. This shows the fixed build on a device; main's build
  was not put through the same steps.
* **The user dictionary.** Two random words, typed through the helper keyboard and never printed,
  were added under `de-DE`: the words screen showed one German (Germany) group beside For all
  languages, the group listed both, and deleting both removed it.
* **Restored.** The subtypes, the settings and the dictionary store were put back by copying the
  backed-up files with the app stopped. All eight files, the file list and the system locale
  equal the backup by hash.

### Owed

Nothing new. E46 and E47 stand as they were.

### Gate

`./gradlew --stacktrace test :app:lintDebug :lib:rust:check :app:checkNativeDeclarations
:app:checkJvmLedger :app:checkMutationCases :app:checkComposeFreeRender assembleDebug
:app:assembleDebugAndroidTest` passes at `7da884e50`: 1,069 JVM tests in 264 files (main: 1,062
in 262), 1,666 cargo tests (main: 1,655), 464 natives with none hand-written, the ledger's 405
files, and 35 mutation scripts whose cases all apply (main: 34). Lint reports only the allowed
IDs, but NewerVersionAvailable 6 times where 3 are allowed: Kotlin 2.5.0 is out for the jvm,
compose and serialization plugins, which this change leaves alone.
