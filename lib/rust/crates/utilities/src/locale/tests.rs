use super::*;
use wire::utilities as ops;

fn rows(locales: &[(&str, &str, &str)]) -> Vec<Text> {
    locales
        .iter()
        .flat_map(|&(language, country, variant)| [text(language), text(country), text(variant)])
        .collect()
}

fn strings(texts: &[Text]) -> Vec<String> {
    texts
        .iter()
        .map(|t| String::from_utf16(t).unwrap())
        .collect()
}

#[test]
fn a_pack_locale_is_listed_when_its_language_and_country_are_a_system_locale() {
    let system = rows(&[("de", "DE", ""), ("ja", "JP", ""), ("en", "", "")]);
    let packs = rows(&[
        ("de", "DE", "neobone"),
        ("fr", "FR", "x"),
        ("ja", "JP", "jis"),
        ("de", "DE", "neobone"),
        ("en", "", "y"),
    ]);
    // A variant with no country follows the language directly, as `tag` writes every tag.
    assert_eq!(
        strings(&available(&system, &packs)),
        ["de_DE_neobone", "ja_JP_jis", "eny"]
    );
}

#[test]
fn a_pack_locale_matches_whole_system_tags_only() {
    // The system's own variant is part of its tag, and a pack locale with no variant that is
    // already a system locale is listed again, as main's set did.
    let system = rows(&[("ja", "JP", "JP"), ("de", "DE", "")]);
    let packs = rows(&[("ja", "JP", "jis"), ("de", "DE", ""), ("de", "", "")]);
    assert_eq!(strings(&available(&system, &packs)), ["de_DE"]);
    assert!(available(&[], &packs).is_empty());
}

fn display_rows(presets: &[(&str, &str, &str, &str)]) -> Vec<Text> {
    presets
        .iter()
        .flat_map(|&(name, language, country, variant)| {
            [
                text(name),
                vec![],
                vec![],
                text(language),
                text(country),
                text(variant),
            ]
        })
        .collect()
}

#[test]
fn presets_sort_by_name_with_ties_kept_and_english_first() {
    let presets = display_rows(&[
        ("German", "de", "DE", ""),
        ("English", "en", "CA", ""),
        ("Basque", "eu", "", ""),
        ("English", "en", "UK", ""),
        ("Zulu", "zu", "", ""),
        ("Basque", "eu", "ES", ""),
        ("English", "en", "US", ""),
        ("English", "en", "NZ", ""),
    ]);
    // Sorted: Basque, Basque (ES), English (CA), English (NZ), English (UK), English (US),
    // German (DE), Zulu; then en-CA, en-UK and en-US move to the front.
    assert_eq!(preset_order(&presets), [6, 3, 1, 2, 5, 7, 0, 4]);
}

#[test]
fn a_preset_already_first_stays_and_ties_keep_their_order() {
    let presets = display_rows(&[
        ("A", "en", "CA", ""),
        ("B", "x", "", ""),
        ("B", "y", "", ""),
    ]);
    assert_eq!(preset_order(&presets), [0, 1, 2]);
    // Two presets with one tag: only the first found moves.
    let twice = display_rows(&[
        ("B", "en", "US", ""),
        ("A", "x", "", ""),
        ("C", "en", "US", ""),
    ]);
    assert_eq!(preset_order(&twice), [0, 1, 2]);
    assert!(preset_order(&[]).is_empty());
}

#[test]
fn units_order_names_as_kotlin_strings_compare() {
    // A shorter name sorts before a longer one it begins, and code units compare as numbers, so
    // an upper-case letter comes before a lower-case one and a surrogate after both.
    let presets = display_rows(&[("ab", "a", "", ""), ("a", "b", "", ""), ("B", "c", "", "")]);
    assert_eq!(preset_order(&presets), [2, 1, 0]);
    let mut surrogate = display_rows(&[("x", "d", "", "")]);
    surrogate[0] = vec![0xd83d, 0xde00];
    surrogate.extend(display_rows(&[("z", "e", "", "")]));
    assert_eq!(preset_order(&surrogate), [1, 0]);
}

#[test]
fn a_language_is_named_in_its_own_locale_only_for_native_locale() {
    let de = rows(&[("de", "DE", "")]);
    let system = rows(&[("en", "US", "")]);
    for (names, own) in [
        (ops::NATIVE_LOCALE, true),
        (ops::SYSTEM_LOCALE, false),
        ("", false),
    ] {
        let row = language_name(&text(names), &de, &system);
        assert_eq!(row.len(), ops::language_name::SIZE);
        assert_eq!(
            row[ops::language_name::OWN],
            wire::flag::utf16(own),
            "{names}"
        );
    }
}

#[test]
fn a_name_is_kept_under_its_setting_and_locale() {
    let key = |names: &str, locale: (&str, &str, &str)| {
        language_name(&text(names), &rows(&[locale]), &rows(&[("en", "", "")]))
            [ops::language_name::KEY]
            .clone()
    };
    let de = key(ops::SYSTEM_LOCALE, ("de", "DE", ""));
    assert_eq!(de, key(ops::SYSTEM_LOCALE, ("de", "DE", "")));
    assert_ne!(de, key(ops::NATIVE_LOCALE, ("de", "DE", "")));
    assert_ne!(de, key(ops::SYSTEM_LOCALE, ("de", "", "")));
    // Parts are kept apart, so moving a letter between them is another locale.
    assert_ne!(
        key(ops::SYSTEM_LOCALE, ("en", "", "x")),
        key(ops::SYSTEM_LOCALE, ("enx", "", ""))
    );
    assert_ne!(
        key(ops::SYSTEM_LOCALE, ("a", "b", "")),
        key(ops::SYSTEM_LOCALE, ("a", "", "b"))
    );
}

#[test]
fn a_name_in_the_system_language_is_kept_under_the_system_locale_too() {
    let key = |names: &str, system: (&str, &str, &str)| {
        language_name(&text(names), &rows(&[("de", "DE", "")]), &rows(&[system]))
            [ops::language_name::KEY]
            .clone()
    };
    let english = key(ops::SYSTEM_LOCALE, ("en", "US", ""));
    assert_eq!(english, key(ops::SYSTEM_LOCALE, ("en", "US", "")));
    assert_ne!(english, key(ops::SYSTEM_LOCALE, ("fr", "FR", "")));
    assert_ne!(english, key(ops::SYSTEM_LOCALE, ("en", "US", "x")));
    // A name in its own locale is the same whatever the system's.
    assert_eq!(
        key(ops::NATIVE_LOCALE, ("en", "US", "")),
        key(ops::NATIVE_LOCALE, ("fr", "FR", ""))
    );
}

#[test]
fn spelling_follows_the_keyboard_only_in_its_mode() {
    assert!(spelling_follows_keyboard(&text(ops::USE_KEYBOARD_SUBTYPES)));
    for mode in [ops::USE_SYSTEM_LANGUAGES, "", "use_keyboard_subtypes"] {
        assert!(!spelling_follows_keyboard(&text(mode)), "{mode}");
    }
}

#[test]
fn the_calls_check_their_rows() {
    let call =
        |op, values: &[&str]| crate::call(op, &values.iter().map(|v| text(v)).collect::<Vec<_>>());
    assert!(call(ops::AVAILABLE_LOCALES, &[]).is_err());
    assert!(call(ops::AVAILABLE_LOCALES, &["2", "de", "DE", ""]).is_err());
    assert!(call(ops::AVAILABLE_LOCALES, &["0", "de", "DE"]).is_err());
    assert!(call(ops::AVAILABLE_LOCALES, &["-1"]).is_err());
    assert_eq!(
        call(
            ops::AVAILABLE_LOCALES,
            &["1", "de", "DE", "", "de", "DE", "n"]
        )
        .unwrap(),
        [text("de_DE_n")]
    );
    assert!(call(ops::PRESET_ORDER, &["a"]).is_err());
    assert_eq!(
        call(
            ops::PRESET_ORDER,
            &["b", "", "", "x", "", "", "a", "", "", "y", "", ""]
        )
        .unwrap(),
        [text("1"), text("0")]
    );
    assert!(call(ops::LANGUAGE_NAME, &[ops::NATIVE_LOCALE, "de", "DE", ""]).is_err());
    assert!(call(ops::SPELLING_FOLLOWS_KEYBOARD, &[]).is_err());
}
