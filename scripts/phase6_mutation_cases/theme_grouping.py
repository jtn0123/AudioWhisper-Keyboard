"""The theme manager's grouping (SettingsThemesMatchTest): the cases its private `reference`,
ThemeManagerScreen's buildMap and sortedBy, caught."""
THEMES = 'lib/rust/crates/render/src/settings_ui/themes/mod.rs'
MODULE = ':app'
TARGETS = {
    'grouping': ['*SettingsThemesMatchTest.theBoxesListTheIndexAsThemeManagerScreenGroupedAndSortedIt'],
}
CASES = [
    ('repeated-extension-keeps-its-themes', THEMES, '                        out[i] = ext;\n',
     '                        out[i].title = ext.title;\n', 'grouping'),
    ('repeated-extension-moves-to-the-end', THEMES, '                    Some(i) => {\n                        out[i] = ext;\n'
     '                        i\n                    }',
     '                    Some(i) => {\n                        out.remove(i);\n                        out.push(ext);\n'
     '                        out.len() - 1\n                    }', 'grouping'),
    ('themes-unsorted', THEMES, '    for e in &mut out {\n        e.themes\n'
     '            .sort_by(|a, b| a.label.encode_utf16().cmp(b.label.encode_utf16()));\n    }\n', '', 'grouping'),
    ('themes-sorted-by-id', THEMES, '.sort_by(|a, b| a.label.encode_utf16().cmp(b.label.encode_utf16()));',
     '.sort_by(|a, b| a.id.cmp(&b.id));', 'grouping'),
    ('themes-sorted-backwards', THEMES, '.sort_by(|a, b| a.label.encode_utf16().cmp(b.label.encode_utf16()));',
     '.sort_by(|a, b| b.label.encode_utf16().cmp(a.label.encode_utf16()));', 'grouping'),
]
