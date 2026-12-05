"""Snygg (lib/snygg's match tests): the cases the frozen Snygg references caught. The grammar, the
attributes, the value codec and its number format, URIs, theme resolution, the editor's plans, the
Kotlin adapters over them, and the two places outside the crate that resolve through it: the
renderer's theme cache and the inline autofill chip."""
SNYGG = 'lib/rust/crates/snygg/src/'
GRAMMAR = SNYGG + 'grammar.rs'
ATTRIBUTES = SNYGG + 'attributes.rs'
CODEC = SNYGG + 'value_codec.rs'
SPEC = SNYGG + 'value_spec.rs'
URI = SNYGG + 'value_uri.rs'
RESOLVE = SNYGG + 'resolve.rs'
EDITOR = SNYGG + 'editor.rs'
KOTLIN = 'lib/snygg/src/main/kotlin/org/florisboard/lib/snygg/'
RENDER = 'lib/rust/crates/render/src/theme.rs'
INLINE = 'lib/rust/crates/imetheme/src/inline.rs'
MODULE = ':lib:snygg'
TARGETS = {
    'values': ['*SnyggValueMatchTest', '*SnyggValueEdgesMatchTest', '*SnyggValueCorpusTest'],
    'grammar': ['*SnyggGrammarMatchTest', '*SnyggStylesheetMatchTest'],
    'editor': ['*SnyggEditorMatchTest'],
    'resolve': ['*SnyggCompilationMatchTest', '*RenderThemeMatchTest', '*InlineChipMatchTest'],
}
CASES = [
    # Rules: their order, names and the font annotation.
    ('defines-after-font', GRAMMAR, '(Self::Defines, Self::Font(_)) => -2,', '(Self::Defines, Self::Font(_)) => 2,', 'grammar'),
    ('selectorless-sorts-last', GRAMMAR, 'let selector = if *sa == 0 && *sb != 0 {\n                    -1',
     'let selector = if *sa == 0 && *sb != 0 {\n                    1', 'grammar'),
    ('underscore-in-names', GRAMMAR, 'matches!(c, 0x41..=0x5A | 0x61..=0x7A | 0x30..=0x39 | 0x2D)',
     'matches!(c, 0x41..=0x5A | 0x61..=0x7A | 0x30..=0x39 | 0x2D | 0x5F)', 'grammar'),
    ('font-name-without-spaces', GRAMMAR, '.all(|&c| name_unit(c) || chars::is_regex_space(c))', '.all(|&c| name_unit(c))',
     'grammar'),
    ('empty-font-name', GRAMMAR, 's.len() > prefix.len() + 1 {', 's.len() > prefix.len() {', 'grammar'),
    # Attribute values in rules.
    ('leading-zero-integers', GRAMMAR, 'if !matches!(s.get(*at), Some(0x31..=0x39)) {',
     'if !matches!(s.get(*at), Some(0x30..=0x39)) {', 'grammar'),
    ('empty-backtick-string', GRAMMAR, 'if at == start || s.get(at) != Some(&0x60) {', 'if s.get(at) != Some(&0x60) {', 'grammar'),
    ('range-end-excluded', GRAMMAR, 'for value in a..=b {', 'for value in a..b {', 'grammar'),
    ('repeated-key-replaces', GRAMMAR, '.find(|(k, _)| *k == key)\n', '.find(|(k, _)| *k == key && false)\n', 'grammar'),
    ('rule-values-unsorted', GRAMMAR, '        expanded.sort();\n', '', 'grammar'),
    # The attributes' order, text and edits.
    ('fewer-attributes-later', ATTRIBUTES, 'return if size.is_lt() { -1 } else { 1 };', 'return if size.is_lt() { 1 } else { -1 };',
     'grammar'),
    ('fewer-values-later', ATTRIBUTES, 'std::cmp::Ordering::Less => return -1,', 'std::cmp::Ordering::Less => return 1,', 'grammar'),
    ('no-ranges-written', ATTRIBUTES, '&& last.1.wrapping_add(1) == value', '&& false', 'grammar'),
    ('pair-written-as-range', ATTRIBUTES, 'if start == end.wrapping_sub(1) {', 'if false {', 'grammar'),
    ('toggle-only-adds', ATTRIBUTES, 'if mode == 1 || (mode == 2 && had) {', 'if mode == 1 {', 'grammar'),
    ('edited-values-unsorted', ATTRIBUTES, '            values.sort();\n            values.dedup();\n',
     '            values.dedup();\n', 'grammar'),
    # Values: reading and writing them.
    ('percent-not-scaled', CODEC, '/ if self == Percentage { 100.0 } else { 1.0 },', '/ if self == Percentage { 1.0 } else { 1.0 },',
     'values'),
    ('rgb-transparent', CODEC, 'let mut a = [0.0, 0.0, 0.0, 1.0];\n                        for (n, id)',
     'let mut a = [0.0, 0.0, 0.0, 0.0];\n                        for (n, id)', 'values'),
    ('short-hex-loses-blue', CODEC, '.take(if index == 3 { 3 } else { 4 })', '.take(if index == 3 { 2 } else { 4 })', 'values'),
    ('channels-truncated', CODEC, '*c = ((*c * 255.0 + 0.5) as i32) as f32 / 255.0;', '*c = ((*c * 255.0) as i32) as f32 / 255.0;',
     'values'),
    ('weight-a-hundred-light', CODEC, 'Value::FontWeight(((index % 9 + 1) * 100) as i32)', 'Value::FontWeight(((index % 9) * 100) as i32)',
     'values'),
    ('channel-written-truncated', CODEC, '(n * 255.0 + 0.5).floor()', '(n * 255.0).floor()', 'values'),
    ('weight-in-fifties', CODEC, '*n >= 100 && *n <= 900 && n % 100 == 0', '*n >= 100 && *n <= 900 && n % 50 == 0', 'values'),
    ('zero-lines-written', CODEC, 'if *n < 1 {\n                    return Err(Failure::argument("Failed requirement."));',
     'if *n < 0 {\n                    return Err(Failure::argument("Failed requirement."));', 'values'),
    ('none-one-below-max', CODEC, 'text(&if *n == i32::MAX {', 'text(&if *n == i32::MAX - 1 {', 'values'),
    ('scientific-from-a-million', SPEC, 'let scientific = !(0.001..10_000_000.0).contains(&v.abs());',
     'let scientific = !(0.001..1_000_000.0).contains(&v.abs());', 'values'),
    ('negative-zero-unsigned', SPEC, 'return text(if v.is_sign_negative() { "-0" } else { "0" });',
     'return text(if v.is_sign_negative() { "0" } else { "0" });', 'values'),
    ('eight-digits-at-most', SPEC, 'for digits in if scientific { 2 } else { 1 }..=9 {', 'for digits in if scientific { 2 } else { 1 }..=8 {',
     'values'),
    ('c1-controls-in-uris', URI, 'return u > 159 && !chars::is_whitespace(u);', 'return u > 127 && !chars::is_whitespace(u);', 'values'),
    ('brackets-not-in-queries', URI, 'Self::Query => b";/?:@&=+$,[]",', 'Self::Query => b";/?:@&=+$,",', 'values'),
    ('bad-escapes-accepted', URI, 'if at + 2 >= end || !hex(uri[at + 1]) || !hex(uri[at + 2]) {', 'if at + 2 >= end {', 'values'),
    ('state-failure-as-argument', KOTLIN + 'value/NativeSnyggValues.kt', '"state" -> IllegalStateException(rows[2])',
     '"state" -> IllegalArgumentException(rows[2])', 'values'),
    # Resolving a query against a compiled theme.
    ('sizes-not-scaled', RESOLVE, 'Self::Dimension(Unit::Sp, n) => Self::Dimension(Unit::Sp, n * multiplier),',
     'Self::Dimension(Unit::Sp, n) => Self::Dimension(Unit::Sp, *n),', 'resolve'),
    ('inherit-dropped', RESOLVE, 'Kind::Inherit => get(parent, key).cloned(),', 'Kind::Inherit => None,', 'resolve'),
    ('undefined-kept', RESOLVE, 'Kind::Undefined => None,', 'Kind::Undefined => Some(value.clone()),', 'resolve'),
    ('selector-required', RESOLVE, '&& (*selector == 0 || *selector == query.selector)', '&& *selector == query.selector', 'resolve'),
    ('any-attribute-matches', RESOLVE, '.all(|(key, values)| get(query.attributes, key)', '.any(|(key, values)| get(query.attributes, key)',
     'resolve'),
    ('rules-in-grammar-order', RESOLVE, 'rank(a).cmp(&rank(b)).then_with(|| a.compare(b).cmp(&0))', 'a.compare(b).cmp(&0)', 'resolve'),
    ('own-value-blocks-inheritance', RESOLVE, '        if get(out, key).is_none()\n', '        if get(out, key).is_some()\n',
     'resolve'),
    ('light-and-dark-swapped', RESOLVE, 'get(if is_dark { dark } else { light }, name)', 'get(if is_dark { light } else { dark }, name)',
     'resolve'),
    ('hint-under-window', RENDER, '"key-hint" => Some("key"),', '"key-hint" => Some("window"),', 'resolve'),
    ('chip-window-unkeyed', INLINE, 'let keyed = matches!(*element, "root" | "window");', 'let keyed = matches!(*element, "root");',
     'resolve'),
    # The editor's plans and the Kotlin that carries them out.
    ('duplicates-allowed', EDITOR, 'if rules.iter().any(|r| r.compare(new) == 0) {', 'if false {', 'editor'),
    ('same-rule-not-unchanged', EDITOR, 'if old == new {\n        return RuleEdit::Unchanged;', 'if false {\n        return RuleEdit::Unchanged;',
     'editor'),
    ('add-refused', EDITOR, 'None if allow_add => RuleEdit::Add,', 'None if false => RuleEdit::Add,', 'editor'),
    ('rename-keeps-old-key', KOTLIN + 'SnyggStylesheetEditor.kt', '                rules[new] = set\n', '                rules[key] = set\n',
     'editor'),
    ('added-rule-wrong-set', KOTLIN + 'SnyggStylesheetEditor.kt',
     'SnyggSpecDecl.PropertySet.Type.SINGLE_SET -> SnyggSinglePropertySetEditor()',
     'SnyggSpecDecl.PropertySet.Type.SINGLE_SET -> SnyggMultiplePropertySetsEditor()', 'editor'),
]
