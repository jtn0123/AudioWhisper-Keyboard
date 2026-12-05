package dev.patrickgold.florisboard.lib

import dev.patrickgold.florisboard.ime.core.DisplayLanguageNamesIn
import dev.patrickgold.florisboard.ime.keyboard.LanguageName
import dev.patrickgold.florisboard.ime.nlp.SpellingLanguageMode
import org.florisboard.lib.kotlin.UtilityNamesIn
import org.florisboard.lib.kotlin.UtilitySpellingMode
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** The locale settings reach Rust by their names, so each value's name is one Rust reads; and a kept name is fresh. */
class LocaleRulesTest {
    @Test
    fun aNameInTheSystemLanguageFollowsAChangeOfSystemLanguage() {
        val before = Locale.getDefault()
        try {
            val german = FlorisLocale.fromTag("de-DE")
            val key = LanguageName()
            val own = LanguageName()
            Locale.setDefault(Locale.US)
            val inEnglish = key.of(german, DisplayLanguageNamesIn.SYSTEM_LOCALE)
            val inGerman = own.of(german, DisplayLanguageNamesIn.NATIVE_LOCALE)
            Locale.setDefault(Locale.FRANCE)
            val inFrench = key.of(german, DisplayLanguageNamesIn.SYSTEM_LOCALE)
            assertNotEquals(inEnglish, inFrench)
            assertEquals(german.displayName(), inFrench)
            assertEquals(inGerman, own.of(german, DisplayLanguageNamesIn.NATIVE_LOCALE))
            assertEquals(german.displayName(german), inGerman)
        } finally {
            Locale.setDefault(before)
        }
    }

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
