package dev.patrickgold.florisboard.lib

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.reader.OfflineVoice
import com.jtn0123.audiowhisper.rust.ReaderRules.VoiceFacts
import dev.patrickgold.florisboard.ime.core.DisplayLanguageNamesIn
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.keyboard.LanguageName
import dev.patrickgold.florisboard.ime.nlp.SpellingLanguageMode
import dev.patrickgold.florisboard.spellingSubtype
import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Rust's locale decisions (lib/rust/crates/utilities/src/locale.rs and the reader crate's voice language) answer as
 * main's Kotlin did ([ReferenceLocaleDecisions]), on seeded questions: the picker's locales, the preset order, the
 * language key's two names as the system language changes, spelling's subtype and the voice's language.
 *
 * The golden files hold no locale name the JDK gives a real locale, which a JDK update may change: presets are named
 * in American English only, among made-up codes and English, and a language key's name is recorded by where it was
 * made (its own locale, the system's now, or an earlier system language's), not as text.
 */
class LocaleDecisionsMatchTest {
    @Test
    fun pickerLocales() {
        val random = Random(SEED)
        val tape = GoldenTape.ofReference("locale-available")
        repeat(3_000) {
            val system = List(random.nextInt(0, 24)) { FlorisLocale.fromTag(SYSTEM_TAGS.random(random)) }
            val packs = List(random.nextInt(0, 8)) { FlorisLocale.fromTag(PACK_TAGS.random(random)) }
            val expected = ReferenceLocaleDecisions.extendedAvailableLocales(system, packs)
            assertEquals(expected, FlorisLocale.extendedAvailableLocales(system, packs))
            tape.answer("available", expected.map { it.localeTag() })
        }
        tape.finish()
    }

    @Test
    fun presetOrder() = withDefault(Locale.US) {
        val random = Random(SEED)
        val tape = GoldenTape.ofReference("locale-presets")
        repeat(3_000) {
            val presets = List(random.nextInt(0, 40)) { FlorisLocale.fromTag(PRESET_TAGS.random(random)) }
            val expected = presets.indices.toMutableList()
            ReferenceLocaleDecisions.sortPresets(expected) { presets[it] }
            assertEquals(expected, FlorisLocale.presetOrder(presets))
            tape.answer("order", expected)
        }
        tape.finish()
    }

    @Test
    fun languageKeyNames() = withDefault(Locale.US) {
        val random = Random(SEED)
        val tape = GoldenTape.ofReference("locale-names")
        val seen = mutableMapOf<String, Int>()
        repeat(2_000) {
            Locale.setDefault(SYSTEMS.first())
            val subtype = ReferenceLocaleDecisions.SubtypeLanguageName()
            val default = ReferenceLocaleDecisions.DefaultLanguageName()
            val rustSubtype = LanguageName()
            val rustDefault = LanguageName()
            repeat(random.nextInt(1, 30)) {
                val names = DisplayLanguageNamesIn.entries.random(random)
                when (random.nextInt(6)) {
                    0 -> Locale.setDefault(SYSTEMS.random(random))
                    1 -> {
                        val expected = default.defaultLanguage(names)
                        assertEquals(expected, rustDefault.of(Subtype.DEFAULT.primaryLocale, names))
                        tape.answer("default $names", made(expected, Subtype.DEFAULT.primaryLocale).also { seen.count(it) })
                    }
                    else -> {
                        val locale = FlorisLocale.fromTag(NAMED_TAGS.random(random))
                        val expected = subtype.computeLanguageDisplayName(locale, names)
                        assertEquals(expected, rustSubtype.of(locale, names))
                        tape.answer("subtype $names", made(expected, locale).also { seen.count(it) })
                    }
                }
            }
        }
        tape.finish()
        for (made in listOf("own", "system", "earlier")) assertTrue((seen[made] ?: 0) >= MIN_SEEN, "$made only ${seen[made]} times")
    }

    @Test
    fun spellingSubtypes() = withDefault(Locale.US) {
        val tape = GoldenTape.ofReference("locale-spelling")
        val active = Subtype.DEFAULT.copy(id = 7, primaryLocale = FlorisLocale.fromTag("qaa-QM"))
        for (system in SYSTEMS) {
            Locale.setDefault(system)
            for (mode in SpellingLanguageMode.entries) {
                val expected = ReferenceLocaleDecisions.spellingSubtype(mode) { active }
                assertEquals(expected, spellingSubtype(mode) { active })
                tape.answer(mode.name, listOf(expected === active, expected.id, expected.primaryLocale.languageTag()))
            }
        }
        tape.finish()
    }

    @Test
    fun voiceLanguages() {
        val random = Random(SEED)
        val tape = GoldenTape.ofReference("locale-voices")
        repeat(20_000) {
            val voices = List(random.nextInt(0, 7)) { voice(random) }
            val default = when (random.nextInt(4)) {
                0 -> null
                1 -> voice(random)
                else -> voices.randomOrNull(random)
            }
            val fallback = Locale.of(VOICE_LANGUAGES.random(random), VOICE_COUNTRIES.random(random))
            val expected = ReferenceLocaleDecisions.chooseVoice(voices, default, fallback) { it }
            assertSame(expected, OfflineVoice.choose(voices, default, fallback) { it })
            tape.answer("voice", voices.indexOf(expected))
        }
        tape.finish()
    }

    /** Where [name], a name of [locale], was made: in its own locale, the system's now, or an earlier system's. */
    private fun made(name: String, locale: FlorisLocale): String = when (name) {
        locale.displayName(locale) -> "own"
        locale.displayName() -> "system"
        else -> SYSTEMS.indexOfFirst { locale.displayName(FlorisLocale.from(it)) == name }.let { if (it < 0) "other" else "earlier" }
    }

    private fun MutableMap<String, Int>.count(key: String) = merge(key, 1, Int::plus)

    private fun voice(random: Random) = VoiceFacts(
        VOICE_LANGUAGES.random(random), VOICE_COUNTRIES.random(random), random.nextInt(4) == 0, random.nextInt(5) != 0,
        random.nextInt(0, 6) * 100, random.nextInt(0, 6) * 100,
    )

    private inline fun withDefault(locale: Locale, block: () -> Unit) {
        val before = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            block()
        } finally {
            Locale.setDefault(before)
        }
    }

    private companion object {
        const val SEED = 20_261_204
        const val MIN_SEEN = 100

        /** System locales: real ones, the JDK's three that carry an extension, a variant and made-up codes. */
        val SYSTEM_TAGS = listOf(
            "", "en", "en_US", "en_GB", "de", "de_DE", "de_AT", "ja", "ja_JP", "ja_JP_JP", "th_TH", "th_TH_TH",
            "no_NO_NY", "fr_CA", "es_419", "sr_RS", "qaa", "qaa_QM", "qaa_QM_x", "QAB_xa",
        )

        /** Language pack locales: the bundled pack's, and others whose language and country are or are not a system's. */
        val PACK_TAGS = listOf(
            "de_DE_neobone", "ja_JP_jis", "de_DE", "de", "en__y", "en_US_posix", "ja_JP_JP", "th_TH_x", "qaa_QM_x",
            "QAA_qm_z", "qab_XA_x", "fr", "_QM_x", "es_419_x",
        )

        /** Presets: English's four put first and made-up codes, which the JDK names by their code. */
        val PRESET_TAGS = listOf(
            "en-US", "en-UK", "en-CA", "en-AU", "en", "en-QM", "en-US-x", "qaa", "qaa-QM", "qaa-QM-neobone", "qab-XA",
            "qab", "QAC-xb", "qtz-ZZ", "", "-QM",
        )

        /** System languages the language key's names are made in. */
        val SYSTEMS: List<Locale> = listOf(Locale.US, Locale.GERMANY, Locale.FRANCE, Locale.JAPAN)

        /** Languages the language key names. */
        val NAMED_TAGS = listOf("en-US", "de-DE", "de-AT", "fr-CA", "ja", "es-419", "en", "qaa-QM")

        val VOICE_LANGUAGES = listOf("en", "EN", "de", "fr", "", "ja")
        val VOICE_COUNTRIES = listOf("US", "us", "GB", "DE", "", "JP")
    }
}
