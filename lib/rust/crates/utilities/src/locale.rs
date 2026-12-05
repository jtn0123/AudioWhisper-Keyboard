//! Locale decisions: tags, display-name formats, which locales the picker lists, the preset order,
//! how the language key is named and which locale spelling uses. Locale construction, ICU display
//! names and locale-sensitive casing stay at the platform edge.
use crate::{Text, blank, text};
use std::collections::HashSet;
pub fn parse(tag: &[u16]) -> Vec<Text> {
    use wire::utilities::locale::{COUNTRY, LANGUAGE, SIZE, VARIANT};
    let mut parts = tag.split(|u| *u == 45 || *u == 95);
    let mut row = vec![vec![]; SIZE];
    for field in [LANGUAGE, COUNTRY, VARIANT] {
        row[field] = parts.next().map(<[u16]>::to_vec).unwrap_or_default();
    }
    row
}
pub fn tag(delimiter: u16, language: &[u16], country: &[u16], variant: &[u16]) -> Text {
    let mut out = language.to_vec();
    if !blank(language) && !blank(country) {
        out.push(delimiter);
    }
    out.extend(country);
    if !blank(country) && !blank(variant) {
        out.push(delimiter);
    }
    out.extend(variant);
    out
}
pub fn display(
    language: &[u16],
    country: &[u16],
    variant: &[u16],
    raw_language: &[u16],
    raw_country: &[u16],
    raw_variant: &[u16],
) -> Text {
    let language = if blank(language) {
        raw_language
    } else {
        language
    };
    let country = if blank(country) { raw_country } else { country };
    let variant = if blank(variant) { raw_variant } else { variant };
    let mut out = language.to_vec();
    if !blank(country) {
        if !blank(language) {
            out.push(32);
        }
        out.push(40);
        out.extend(country);
        out.push(41);
    }
    if !blank(variant) {
        if !blank(language) || !blank(country) {
            out.push(32);
        }
        out.extend(text("["));
        out.extend(chars::case::uppercase(variant));
        out.push(93);
    }
    out
}

/// The tags the language picker lists after the system's locales (`extendedAvailableLocales`):
/// each language pack locale whose language and country, as a locale tag, are a system locale's
/// tag, as its own locale tag, once and in the packs' order. `system` and `packs` are
/// [`locale`](wire::utilities::locale) rows.
pub fn available(system: &[Text], packs: &[Text]) -> Vec<Text> {
    use wire::utilities::locale::{COUNTRY, LANGUAGE, SIZE, VARIANT};
    let tag_of =
        |row: &[Text], variant: &[u16]| tag(UNDERSCORE, &row[LANGUAGE], &row[COUNTRY], variant);
    let known: HashSet<Text> = system
        .chunks(SIZE)
        .map(|row| tag_of(row, &row[VARIANT]))
        .collect();
    let mut out = Vec::new();
    for row in packs.chunks(SIZE) {
        let own = tag_of(row, &row[VARIANT]);
        if known.contains(&tag_of(row, &[])) && !out.contains(&own) {
            out.push(own);
        }
    }
    out
}

/// The order subtype presets are offered in (`KeyboardManagerResources`): by display name, unit
/// by unit and keeping ties in their order, then `en-US`, `en-UK`, `en-AU` and `en-CA` first, in
/// that order. `presets` are [`locale_display`](wire::utilities::locale_display) rows; the answer
/// is their indices.
pub fn preset_order(presets: &[Text]) -> Vec<usize> {
    use wire::utilities::locale_display::*;
    let rows: Vec<&[Text]> = presets.chunks(SIZE).collect();
    let names: Vec<Text> = rows
        .iter()
        .map(|row| {
            display(
                &row[LANGUAGE],
                &row[COUNTRY],
                &row[VARIANT],
                &row[RAW_LANGUAGE],
                &row[RAW_COUNTRY],
                &row[RAW_VARIANT],
            )
        })
        .collect();
    let mut order: Vec<usize> = (0..rows.len()).collect();
    order.sort_by(|&a, &b| names[a].cmp(&names[b]));
    for first in ENGLISH_FIRST {
        let wanted = text(first);
        let is_wanted = |&index: &usize| {
            let row = rows[index];
            tag(
                HYPHEN,
                &row[RAW_LANGUAGE],
                &row[RAW_COUNTRY],
                &row[RAW_VARIANT],
            ) == wanted
        };
        if let Some(at @ 1..) = order.iter().position(is_wanted) {
            let index = order.remove(at);
            order.insert(0, index);
        }
    }
    order
}

/// How the language key names `locale` (`computeLanguageDisplayName`): in its own locale when
/// `names` is [`NATIVE_LOCALE`](wire::utilities::NATIVE_LOCALE), else in the system's; and the key
/// a name made so is kept under, from `names`, the locale's parts and, for a name in the system's
/// language, the system locale's, so a change of system language makes that name again. `locale`
/// and `system` are [`locale`](wire::utilities::locale) rows. A
/// [`language_name`](wire::utilities::language_name) row.
pub fn language_name(names: &[u16], locale: &[Text], system: &[Text]) -> Vec<Text> {
    use wire::utilities::language_name::{KEY, OWN, SIZE};
    let own = names == text(wire::utilities::NATIVE_LOCALE);
    let made_in = if own { &[][..] } else { system };
    let mut key = Text::new();
    for part in std::iter::once(names).chain(locale.iter().chain(made_in).map(Vec::as_slice)) {
        key.extend(text(&format!("{}:", part.len())));
        key.extend(part);
    }
    let mut row = vec![Text::new(); SIZE];
    row[OWN] = wire::flag::utf16(own);
    row[KEY] = key;
    row
}

/// Whether spelling follows the keyboard's subtype (`FlorisSpellCheckerService`): only when `mode`
/// is [`USE_KEYBOARD_SUBTYPES`](wire::utilities::USE_KEYBOARD_SUBTYPES); in any other mode it
/// spells in the system locale.
pub fn spelling_follows_keyboard(mode: &[u16]) -> bool {
    mode == text(wire::utilities::USE_KEYBOARD_SUBTYPES)
}

/// The presets `preset_order` puts first, the last of them first of all.
const ENGLISH_FIRST: [&str; 4] = ["en-CA", "en-AU", "en-UK", "en-US"];

const HYPHEN: u16 = b'-' as u16;

const UNDERSCORE: u16 = b'_' as u16;

#[cfg(test)]
mod tests;
