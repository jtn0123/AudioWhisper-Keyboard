# Phase 5: Rust decides locale

2026-11-23. Branch `all-rust/locale`, from main a794e7512. This is the last part of phase 5's
"decisions move to Rust" bullet ([all-rust](all-rust.md#5-platform-edges-m)).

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

## Plan

Rust's `crates/utilities` keeps the locale rules, so the decisions above join `locale.rs`, with
their wire packets in `wire::utilities`:

* **The locales the picker lists.** Kotlin sends each system locale's and pack locale's parts;
  Rust answers the tags to add after the system's. One call instead of one a locale.
* **The preset order.** Kotlin sends each preset's names and parts (the display-name packet Rust
  already formats); Rust answers the order.
* **Which locale names a language.** Rust answers, from the setting, whether the language key and
  the default subtype are named in their own locale or the system's. The names stay a memo of
  ICU in Kotlin, one instead of two.
* **Spelling's subtype.** Rust answers whether spelling follows the keyboard's subtype or the
  system locale.
* **The voice's language.** `ReaderRules.offlineVoice` takes the system locale's parts too and
  chooses between them and the default voice's.

Proof, as the phase asks: seeded traces of each against main's Kotlin, kept as a test reference;
a mutation script with `check_edits()` and `check_flag()`; JVM tests and the boundary generator;
and on emulator-5558, switching languages, a right-to-left subtype made for the check, and the
user dictionary's words per locale with synthetic words only, all restored afterwards.
