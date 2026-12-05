"""The keyboard's subtypes (SubtypeMatchTest): the cases the frozen main subtypes,
ReferenceKeyboardSubtypes with ReferenceSubtypeBuildRow, caught. They are
scripts/subtype-mutations.py's cases that reach the JVM trace, each run here against
SubtypeMatchTest alone; that script still runs them with SubtypeSessionTest and the crates' tests.

Left out: the active subtype's switch asking for a write. SubtypeSession.active() keeps only the
subtype and drops the flag, so no JVM trace sees it; the imesubtype crate's own test asserts the
flag, and subtype-mutations.py catches it there. This runner counts JVM tests only."""
SESSION = 'lib/rust/crates/imesubtype/src/session.rs'
CALLS = 'lib/rust/crates/imesubtype/src/calls.rs'
DECODE = 'lib/rust/crates/settings/src/subtype.rs'
KOTLIN_SESSION = 'app/src/main/kotlin/dev/patrickgold/florisboard/ime/core/SubtypeSession.kt'
MANAGER = 'app/src/main/kotlin/dev/patrickgold/florisboard/ime/core/SubtypeManager.kt'
ROWS = 'app/src/main/kotlin/com/jtn0123/audiowhisper/render/KeyGraphRows.kt'
MODULE = ':app'
TARGETS = {
    'subtypes': ['*SubtypeMatchTest'],
}
CASES = [
    ('repair-not-reported', SESSION, 'changed |= named != new;',
     'changed |= false;', 'subtypes'),
    ('stored-id-always-written', SESSION, 'write: id != stored,',
     'write: true,', 'subtypes'),
    ('stored-id-never-written', SESSION, 'write: id != stored,',
     'write: false,', 'subtypes'),
    ('evaluate-ignores-stored', SESSION, 'subtype::active(&ids, stored, -1)',
     'subtype::active(&ids, -1, -1)', 'subtypes'),
    ('cycle-without-the-active', SESSION, '.map(|v| i64::from(*v == self.active))',
     '.map(|_| 0_i64)', 'subtypes'),
    ('select-last-match', SESSION, '.position(|&i| i == id) else {',
     '.rposition(|&i| i == id) else {', 'subtypes'),
    ('select-never-stored', SESSION, 'Ok(Some(Switch { write: true, id }))',
     'Ok(Some(Switch { write: false, id }))', 'subtypes'),
    ('every-subtype-one-key', SESSION, '*self.keys.entry(value.clone()).or_insert(next)',
     '*self.keys.entry(value.clone()).or_insert(next) * 0', 'subtypes'),
    ('tags-left-unnamed', SESSION, 'self.names.get(tag).cloned().unwrap_or_else(|| tag.to_vec())',
     'tag.to_vec()', 'subtypes'),
    ('known-tags-asked-again', SESSION, 'if !self.names.contains_key(tag) && !asked',
     'if !asked', 'subtypes'),
    ('names-misaligned', SESSION, '.into_iter().zip(names)',
     '.into_iter().zip(names.iter().rev())', 'subtypes'),
    ('repaired-list-empty', CALLS, 'let list = Value::List(session.list().to_vec());',
     'let list = Value::List(vec![]);', 'subtypes'),
    ('next-is-previous', CALLS, 'let switch = session.cycle(false)?;',
     'let switch = session.cycle(true)?;', 'subtypes'),
    ('characters-and-symbols-swapped', CALLS, '("characters", subtype::CHARACTERS),\n    ("symbols", subtype::SYMBOLS),',
     '("characters", subtype::SYMBOLS),\n    ("symbols", subtype::CHARACTERS),', 'subtypes'),
    ('suggestion-from-spelling', CALLS, 'providers.get("suggestion")?',
     'providers.get("spelling")?', 'subtypes'),
    ('popup-from-punctuation', CALLS, 'out[subtype::POPUP] = text("popupMapping")?;',
     'out[subtype::POPUP] = text("punctuationRule")?;', 'subtypes'),
    ('currency-index-off-by-one', CALLS, 'index.map_or(-1, |i| i as i64)',
     'index.map_or(-1, |i| i as i64 + 1)', 'subtypes'),
    ('secondary-count-zero', CALLS, 'out[subtype::SECONDARY] = number_text(secondary.len());',
     'out[subtype::SECONDARY] = number_text(0);', 'subtypes'),
    ('blank-list-refused', DECODE, 'return Ok(Value::List(vec![]));',
     'return Err("blank");', 'subtypes'),
    ('tags-named-as-given', KOTLIN_SESSION, '*tags.map(name).toTypedArray()',
     '*tags', 'subtypes'),
    ('repair-dropped', KOTLIN_SESSION, '.takeIf { WireFlag.decode(rows[ImeSubtypeLoaded.CHANGED]) }',
     '.takeIf { false }', 'subtypes'),
    ('currency-sets-reported-once', KOTLIN_SESSION, 'if (sets !== reportedMap) {',
     'if (sets !== reportedMap && reportedMap == null) {', 'subtypes'),
    ('every-layout-the-characters', KOTLIN_SESSION, 'field(CHARACTERS + it.ordinal)',
     'field(CHARACTERS)', 'subtypes'),
    ('facts-popup-from-composer', KOTLIN_SESSION, 'layouts, subtype.popupMapping)',
     'layouts, subtype.composer)', 'subtypes'),
    ('key-from-id', KOTLIN_SESSION, 'SubtypeFacts(field(KEY).toInt(),',
     'SubtypeFacts(field(ID).toLong().toInt(),', 'subtypes'),
    ('switch-always-stored', KOTLIN_SESSION, 'Switched(active, WireFlag.decode(rows[ImeSubtypeSwitched.WRITE]))',
     'Switched(active, true)', 'subtypes'),
    ('evaluate-not-stored', MANAGER, 'session.evaluate(store.activeId())\n        if (switched.write) store.setActiveId(switched.active.subtype.id)',
     'session.evaluate(store.activeId())', 'subtypes'),
    ('language-key-not-stored', MANAGER, 'val switched = direction()\n        if (switched.write) store.setActiveId(switched.active.subtype.id)',
     'val switched = direction()', 'subtypes'),
    ('repaired-list-not-stored', MANAGER, '            loaded.repaired?.let { scope.launch { store.setList(it) } }\n',
     '', 'subtypes'),
    ('not-evaluated-on-load', MANAGER, '            evaluateActiveSubtype()\n',
     '', 'subtypes'),
    ('currency-sets-ignored', MANAGER, 'session.currencySet(currencySets(), subtypeToSearch.currencySet)',
     'session.currencySet(null, subtypeToSearch.currencySet)', 'subtypes'),
    ('popup-mapping-always-default', ROWS, 'mapping(facts.popupMapping), mapping(extCorePopupMapping("default")))',
     'mapping(extCorePopupMapping("default")), mapping(extCorePopupMapping("default")))', 'subtypes'),
    ('keyboards-by-mode-only', ROWS, 'get(mode.value, facts.key) ?: build().also { set(mode.value, facts.key, it) }',
     'get(mode.value, 0) ?: build().also { set(mode.value, 0, it) }', 'subtypes'),
]
