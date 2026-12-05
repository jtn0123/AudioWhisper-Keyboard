"""Layout assembly (LayoutAssemblyMatchTest's layout tests): the cases the frozen main assembly,
ReferenceLayoutAssembly, caught. Which layouts a mode loads, which modifier a main layout names,
how main, modifier and extension rows merge, and which symbol keys give each key its hints; the
Kotlin adapter over them too. An empty layout's merge is also asked directly."""
RULES = 'lib/rust/crates/keys/src/assembly.rs'
ADAPTER = 'app/src/main/kotlin/dev/patrickgold/florisboard/ime/keyboard/LayoutAssembly.kt'
MODULE = ':app'
TARGETS = {
    'assembly': ['*LayoutAssemblyMatchTest.everyBundledLayoutModeAndRetainedPresetMatches',
                 '*LayoutAssemblyMatchTest.seededMissingReferencesEmptyRowsSelectorsAndHintSettingsMatch'],
    # Alone, as the seeded tests' hints throw through the JNI when an empty layout reads as missing.
    'empty': ['*LayoutAssemblyMatchTest.anEmptyLayoutMergesAsALayoutNotAsAMissingOne'],
}
CASES = [
    # The plan: each mode's main, modifier and extension, and a main layout's own modifier.
    ('plan-number-row-ignored', RULES, 'if number_row { NUMERIC_ROW } else { -1 },', '-1,', 'assembly'),
    ('plan-symbols-without-the-number-row', RULES, 'mode::SYMBOLS => [SYMBOLS, SYMBOLS_MOD, NUMERIC_ROW],',
     'mode::SYMBOLS => [SYMBOLS, SYMBOLS_MOD, -1],', 'assembly'),
    ('plan-symbols2-letters-modifier', RULES, 'mode::SYMBOLS2 => [SYMBOLS2, SYMBOLS2_MOD, -1],',
     'mode::SYMBOLS2 => [SYMBOLS2, CHARACTERS_MOD, -1],', 'assembly'),
    ('modifier-of-symbols2-is-symbols', RULES, 'SYMBOLS2 => SYMBOLS2_MOD,', 'SYMBOLS2 => SYMBOLS_MOD,', 'assembly'),
    ('plan-missing-layout-named-otherwise', ADAPTER, 'extCoreLayout("default")', 'extCoreLayout("missing")',
     'assembly'),
    # The merge: which row the modifier replaces, where main's row goes, and what is kept.
    ('merge-into-two-rows', RULES, 'if i + 1 < main.len() {', 'if i + 2 < main.len() {', 'assembly'),
    ('merge-at-every-special-key', RULES, 'if mod_codes[(key - mod_start) as usize] == 0 {',
     'if mod_codes[(key - mod_start) as usize] <= 0 {', 'assembly'),
    ('merge-drops-a-modifier-row', RULES, 'out.extend(modifier.into_iter().skip(1));',
     'out.extend(modifier.into_iter().skip(2));', 'assembly'),
    ('merge-a-lone-modifier-dropped', RULES, '(Some(rows), None) | (None, Some(rows)) => out.extend(rows),',
     '(Some(rows), None) => out.extend(rows),\n        (None, Some(_)) => {}', 'assembly'),
    ('merge-an-empty-layout-missing', RULES, 'if sizes == [-1] {', 'if sizes.is_empty() || sizes == [-1] {',
     'empty'),
    ('merge-selectors-as-placeholders', ADAPTER, '(it as? TextKeyData)?.code ?: Int.MIN_VALUE',
     '(it as? TextKeyData)?.code ?: 0', 'assembly'),
    # Hints: which row and type each comes from, when, and in which order the adapter pairs them.
    ('hints-without-the-setting', RULES, 'out.push(if enabled && number_hints && r == 0 {',
     'out.push(if enabled && r == 0 {', 'assembly'),
    ('hints-number-of-any-character', RULES, 'at(0, 7)', 'at(0, 0)', 'assembly'),
    ('hints-symbols-of-a-number-type', RULES, '.filter(|&key| types[key as usize] == kind)',
     '.filter(|&key| types[key as usize] == kind || kind == 0 && types[key as usize] == 7)', 'assembly'),
    ('hints-in-every-mode', RULES, 'let enabled = mode == mode::CHARACTERS;', 'let enabled = mode != mode::PHONE;',
     'assembly'),
    ('hints-top-aligned', RULES, 'let offset = main.len() as i64 - symbols.len() as i64;', 'let offset = 0i64;',
     'assembly'),
    ('hints-skip-the-first-symbol-row', RULES, 'out.push(if enabled && symbol_row >= 0 {',
     'out.push(if enabled && symbol_row > 0 {', 'assembly'),
    ('hints-paired-backwards', ADAPTER, 'evaluated.getOrNull(number) to evaluated.getOrNull(symbol)',
     'evaluated.getOrNull(symbol) to evaluated.getOrNull(number)', 'assembly'),
]
