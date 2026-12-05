package dev.patrickgold.florisboard.lib

import dev.patrickgold.florisboard.ime.core.DisplayLanguageNamesIn
import dev.patrickgold.florisboard.ime.nlp.SpellingLanguageMode
import org.florisboard.lib.kotlin.UtilityNamesIn
import org.florisboard.lib.kotlin.UtilitySpellingMode
import kotlin.test.Test
import kotlin.test.assertEquals

/** The locale settings reach Rust by their names, so each value's name is one Rust reads. */
class LocaleRulesTest {
    @Test
    fun theSettingsValuesAreTheNamesRustReads() {
        assertEquals(
            listOf(UtilityNamesIn.SYSTEM_LOCALE, UtilityNamesIn.NATIVE_LOCALE),
            DisplayLanguageNamesIn.entries.map { it.name },
        )
        assertEquals(
            listOf(UtilitySpellingMode.USE_SYSTEM_LANGUAGES, UtilitySpellingMode.USE_KEYBOARD_SUBTYPES),
            SpellingLanguageMode.entries.map { it.name },
        )
    }
}
