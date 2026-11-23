"""The theme manager and the base style (ThemeMatchTest): the cases the frozen ReferenceThemeManager
and ReferenceFlorisImeThemeBaseStyle used to catch. theme-subtype-mutations.py covers the same code
through the imetheme crate's tests and the palette and chip legs, which compare with materialkolor and
stay."""
THEME = 'lib/rust/crates/imetheme/src/'
CHOOSE = THEME + 'choose.rs'
SESSION = THEME + 'session.rs'
CALLS = THEME + 'calls.rs'
BASE = THEME + 'base-style.json'
UPDATES = 'app/src/main/kotlin/dev/patrickgold/florisboard/ime/theme/ThemeUpdates.kt'
MODULE = ':app'
TARGETS = {'theme': ['*ThemeMatchTest']}
CASES = [
    # Which theme the settings choose.
    ('preview-id-ignored', CHOOSE, 'if let Some(preview) = &self.preview {',
     'if let Some(preview) = self.preview.as_ref().filter(|_| false) {', 'theme'),
    ('day-and-night-swapped', CHOOSE, 'Mode::AlwaysDay => true,\n            Mode::AlwaysNight => false,',
     'Mode::AlwaysDay => false,\n            Mode::AlwaysNight => true,', 'theme'),
    ('system-night-ignored', CHOOSE, 'Mode::FollowSystem => !self.system_night,', 'Mode::FollowSystem => true,', 'theme'),
    ('sunrise-excluded', CHOOSE, 'self.sunrise <= self.now &&', 'self.sunrise < self.now &&', 'theme'),
    ('sunset-excluded', CHOOSE, '&& self.now <= self.sunset', '&& self.now < self.sunset', 'theme'),
    ('time-wraps-midnight', CHOOSE, 'Mode::FollowTime => self.sunrise <= self.now && self.now <= self.sunset,',
     'Mode::FollowTime => if self.sunrise <= self.sunset { self.sunrise <= self.now && self.now <= self.sunset } '
     'else { self.now >= self.sunrise || self.now <= self.sunset },', 'theme'),
    # What an update does: the cache, the preview, the lookups, the load.
    ('abandoned-load-finishes', SESSION, '        self.pending = None;\n', '', 'theme'),
    ('clear-ignored', SESSION, '        if clear {\n            self.cache.clear();\n        }\n', '', 'theme'),
    ('preview-info-ignored', SESSION, '        if preview_info {\n            return Step::Preview;\n        }\n', '', 'theme'),
    ('cache-ignored', SESSION, '.find(|(cached, _)| cached == name)', '.find(|(cached, _)| cached == name && false)', 'theme'),
    ('keyboard-shadow-ignored', SESSION, 'if index.keyboards.contains(&name.extension) {', 'if false {', 'theme'),
    ('first-component-loaded', SESSION, '.position(|c| c.id == name.component) else {', '.position(|_| true) else {',
     'theme'),
    ('sourceless-loaded', SESSION, 'if !theme.source {', 'if false {', 'theme'),
    ('own-stylesheet-ignored', SESSION, 'let stylesheet = &theme.components[component].stylesheet;',
     'let stylesheet = &Vec::new();', 'theme'),
    ('failure-kept', SESSION, 'if !ok {\n            return Some(Step::Failed);', 'if false {\n            return Some(Step::Failed);',
     'theme'),
    ('slot-reused', SESSION, '        self.next += 1;\n', '', 'theme'),
    # The rows that cross from Android and back.
    ('preview-flag-ignored', CALLS, 'let preview = wire::flag::decode(&row[update::PREVIEW]);', 'let preview = false;', 'theme'),
    ('day-read-as-night', CALLS, 'day: name(update::DAY_EXTENSION, update::DAY_COMPONENT),',
     'day: name(update::NIGHT_EXTENSION, update::NIGHT_COMPONENT),', 'theme'),
    ('keyboards-dropped', CALLS, 'keyboards: rest[..keyboards].to_vec(),', 'keyboards: vec![],', 'theme'),
    ('source-flag-ignored', CALLS, 'source: wire::flag::decode(&head[extension::SOURCE]),', 'source: true,', 'theme'),
    ('clear-not-reported', CALLS, '                clear,\n            ));', '                false,\n            ));', 'theme'),
    # The Kotlin that sends the facts and the index, and holds the loaded themes.
    ('system-night-not-sent', UPDATES, 'ImeThemeUpdate.SYSTEM_NIGHT to WireFlag.encode(facts.systemNight),',
     'ImeThemeUpdate.SYSTEM_NIGHT to WireFlag.encode(false),', 'theme'),
    ('preview-info-not-sent', UPDATES, 'ImeThemeUpdate.PREVIEW_INFO to WireFlag.encode(previewInfo),',
     'ImeThemeUpdate.PREVIEW_INFO to WireFlag.encode(false),', 'theme'),
    ('now-sent-as-sunset', UPDATES, 'ImeThemeUpdate.NOW to facts.now.toString(),', 'ImeThemeUpdate.NOW to facts.sunset.toString(),',
     'theme'),
    ('archive-always-there', UPDATES, 'ImeThemeExtension.SOURCE to WireFlag.encode(theme.hasSource),',
     'ImeThemeExtension.SOURCE to WireFlag.encode(true),', 'theme'),
    ('own-stylesheet-not-sent', UPDATES, 'ImeThemeComponent.STYLESHEET to component.stylesheetPath.orEmpty(),',
     'ImeThemeComponent.STYLESHEET to "",', 'theme'),
    ('cached-not-shown', UPDATES, 'ImeThemeStepKind.CACHED -> loaded.getValue(step[ImeThemeStep.SLOT].toInt())',
     'ImeThemeStepKind.CACHED -> null', 'theme'),
    ('loaded-named-by-component', UPDATES, 'val name = ExtensionComponentName(source.meta.id, config.id)',
     'val name = ExtensionComponentName(config.id, config.id)', 'theme'),
    ('failure-without-cause', UPDATES,
     'loadFailure = ThemeManager.LoadFailure(source.meta, config, checkNotNull(result.exceptionOrNull())),',
     'loadFailure = ThemeManager.LoadFailure(source.meta, config, IllegalStateException()),', 'theme'),
    # The base style Rust holds: one colour and one size.
    ('base-primary-off-by-one', BASE, '"--primary":"rgba(76,175,80,1)"', '"--primary":"rgba(76,175,81,1)"', 'theme'),
    ('base-smallest-font-bigger', BASE, '"font-size":"8sp"', '"font-size":"9sp"', 'theme'),
]
