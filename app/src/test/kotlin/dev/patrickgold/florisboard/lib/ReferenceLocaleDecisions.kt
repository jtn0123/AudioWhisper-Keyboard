/*
 * Copyright (C) 2021-2025 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.lib

import com.jtn0123.audiowhisper.rust.ReaderRules
import dev.patrickgold.florisboard.ime.core.DisplayLanguageNamesIn
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.nlp.SpellingLanguageMode
import java.util.Locale

/**
 * Main's locale decisions at a794e7512, frozen as the reference [LocaleDecisionsMatchTest] holds Rust's to
 * (docs/phase5-locale.md): the language picker's locales (`FlorisLocale.extendedAvailableLocales`, with the
 * extension manager's language packs given as their locales), the order of subtype presets
 * (`KeyboardManagerResources`), the language key's two name caches (`ComputingEvaluator`'s
 * `computeLanguageDisplayName` and `RustKeyGraphs.defaultLanguage`), spelling's subtype
 * (`FlorisSpellCheckerService`) and the language read-aloud chooses a voice for (`OfflineVoice.choose`).
 */
internal object ReferenceLocaleDecisions {
    fun extendedAvailableLocales(systemLocales: List<FlorisLocale>, packs: List<FlorisLocale>): List<FlorisLocale> {
        val systemLocalesSet = buildSet {
            for (locale in systemLocales) {
                add(locale.localeTag())
            }
        }.toSet()
        val extraLocales = buildList {
            for (locale in packs) {
                if (FlorisLocale.from(locale.language, locale.country).localeTag() in systemLocalesSet) {
                    add(locale.localeTag())
                }
            }
        }.toSet()
        return systemLocales + extraLocales.map { FlorisLocale.fromTag(it) }
    }

    fun <T> sortPresets(localSubtypePresets: MutableList<T>, locale: (T) -> FlorisLocale) {
        localSubtypePresets.sortBy { locale(it).displayName() }
        for (languageCode in listOf("en-CA", "en-AU", "en-UK", "en-US")) {
            val index: Int = localSubtypePresets.indexOfFirst { locale(it).languageTag() == languageCode }
            if (index > 0) {
                localSubtypePresets.add(0, localSubtypePresets.removeAt(index))
            }
        }
    }

    /** `ComputingEvaluator`'s cache, one for each test run instead of the file's one. */
    class SubtypeLanguageName {
        private var cachedDisplayNameState = Triple(FlorisLocale.ROOT, DisplayLanguageNamesIn.SYSTEM_LOCALE, "")

        fun computeLanguageDisplayName(locale: FlorisLocale, displayLanguageNamesIn: DisplayLanguageNamesIn): String {
            val (cachedLocale, cachedDisplayLanguageNamesIn, cachedDisplayName) = cachedDisplayNameState
            if (cachedLocale == locale && cachedDisplayLanguageNamesIn == displayLanguageNamesIn) {
                return cachedDisplayName
            }
            val displayName = when (displayLanguageNamesIn) {
                DisplayLanguageNamesIn.SYSTEM_LOCALE -> locale.displayName()
                DisplayLanguageNamesIn.NATIVE_LOCALE -> locale.displayName(locale)
            }
            cachedDisplayNameState = Triple(locale, displayLanguageNamesIn, displayName)
            return displayName
        }
    }

    /** `RustKeyGraphs`' cache of `Subtype.DEFAULT`'s name. */
    class DefaultLanguageName {
        private var defaultLanguage: Pair<DisplayLanguageNamesIn, String>? = null

        fun defaultLanguage(names: DisplayLanguageNamesIn): String =
            defaultLanguage?.takeIf { it.first == names }?.second ?: Subtype.DEFAULT.primaryLocale
                .let { if (names == DisplayLanguageNamesIn.NATIVE_LOCALE) it.displayName(it) else it.displayName() }
                .also { defaultLanguage = names to it }
    }

    fun spellingSubtype(mode: SpellingLanguageMode, activeSubtype: () -> Subtype): Subtype = when (mode) {
        SpellingLanguageMode.USE_KEYBOARD_SUBTYPES -> {
            activeSubtype()
        }
        else -> {
            Subtype.DEFAULT.copy(primaryLocale = FlorisLocale.default())
        }
    }

    /**
     * Main's choice of language and country, then Rust's choice among the voices, which main called with them and
     * which now takes them as a default voice's.
     */
    fun <V> chooseVoice(voices: List<V>, default: V?, fallback: Locale, facts: (V) -> ReaderRules.VoiceFacts): V? {
        val wanted = default?.let(facts)
        val language = wanted?.language ?: fallback.language
        val country = wanted?.country ?: fallback.country
        val asked = ReaderRules.VoiceFacts(language, country, needsNetwork = false, installed = true, quality = 0, latency = 0)
        val index = ReaderRules.offlineVoice(voices.map(facts), asked, Locale.ROOT, voices.indexOf(default))
        return voices.getOrNull(index)
    }
}
