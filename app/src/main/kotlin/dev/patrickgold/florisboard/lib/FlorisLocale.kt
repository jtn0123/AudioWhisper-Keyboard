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

import org.florisboard.lib.kotlin.UtilityLocale
import org.florisboard.lib.kotlin.UtilityLocaleDisplay
import org.florisboard.lib.kotlin.UtilityLocaleTag
import org.florisboard.lib.kotlin.UtilityOp
import org.florisboard.lib.kotlin.UtilityRules
import com.jtn0123.audiowhisper.rust.WireFlag
import android.content.Context
import com.jtn0123.audiowhisper.rust.SpacingRules
import dev.patrickgold.florisboard.extensionManager
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.*

/**
 * Project-specific locale class wrapping [java.util.Locale]. The wrapping is
 * necessary to provide consistent language display names and tags across the
 * whole code base.
 *
 * This class would be ideal for Kotlin's value classes, though AndroidX.Room,
 * which once stored it, did not like this at all, so this is a "normal" class.
 *
 * To construct a FlorisLocale, use one of the many from() methods provided.
 *
 * @see java.util.Locale
 */
@Serializable(with = FlorisLocale.Serializer::class)
class FlorisLocale private constructor(val base: Locale) {
    companion object {
        /** Delimiter for a language tag. */
        private const val DELIMITER_LANGUAGE_TAG = '-'
        /** Delimiter for a locale tag. */
        private const val DELIMITER_LOCALE_TAG = '_'

        /** Constant locale for ROOT */
        val ROOT = from("", "", "")

        /** Constant locale for ENGLISH */
        val ENGLISH = from("en", "", "")

        /**
         * Wraps a [java.util.Locale] and returns the [FlorisLocale].
         *
         * @return The wrapped locale.
         */
        fun from(javaLocale: Locale) = FlorisLocale(javaLocale)

        /**
         * Constructs a new [FlorisLocale] with given [language].
         *
         * @param language A two-letter language code.
         *
         * @return A new [FlorisLocale].
         */
        fun from(language: String) = from(Locale.of(language))

        /**
         * Constructs a new [FlorisLocale] with given [language] and [country].
         *
         * @param language A two-letter language code.
         * @param country A two-letter country code.
         *
         * @return A new [FlorisLocale].
         */
        fun from(language: String, country: String) = from(Locale.of(language, country))

        /**
         * Constructs a new [FlorisLocale] with given [language], [country] and [variant].
         *
         * @param language A two-letter language code.
         * @param country A two-letter country code.
         * @param variant A two-letter variant code.
         *
         * @return A new [FlorisLocale].
         */
        fun from(language: String, country: String, variant: String) = from(Locale.of(language, country, variant))

        /**
         * Constructs a new [FlorisLocale] from given [str].
         *
         * @param str Either a language or locale tag in string form.
         *
         * @return A new [FlorisLocale].
         */
        fun fromTag(str: String): FlorisLocale {
            val parts = UtilityRules.call(UtilityOp.PARSE_LOCALE, str)
            return with(UtilityLocale) { from(parts[LANGUAGE], parts[COUNTRY], parts[VARIANT]) }
        }

        /**
         * Gets the current value of the default locale for this instance of
         * the Java Virtual Machine.
         *
         * @see java.util.Locale.getDefault
         */
        fun default() = FlorisLocale(Locale.getDefault())

        /**
         * Returns a list of all installed locales.
         *
         * @see java.util.Locale.getAvailableLocales
         */
        fun installedSystemLocales(): List<FlorisLocale> = Locale.getAvailableLocales().map { from(it) }

        /**
         * Returns a list of all installed locales and custom locales.
         *
         */
        fun extendedAvailableLocales(context: Context): List<FlorisLocale> {
            val extensionManager by context.extensionManager()
            val packs = extensionManager.languagePacks.value.orEmpty().flatMap { pack -> pack.items.map { it.locale } }
            return extendedAvailableLocales(installedSystemLocales(), packs)
        }

        /** [system], then the [packs] locales Rust lists after them (lib/rust/crates/utilities/src/locale.rs). */
        internal fun extendedAvailableLocales(system: List<FlorisLocale>, packs: List<FlorisLocale>): List<FlorisLocale> {
            val rows = (system + packs).flatMap { it.parts().asList() }.toTypedArray()
            return system + UtilityRules.call(UtilityOp.AVAILABLE_LOCALES, "${system.size}", *rows).map(::fromTag)
        }

        /** The order Rust offers subtype presets of these [locales] in, by their names in the default locale: indices. */
        fun presetOrder(locales: List<FlorisLocale>): List<Int> = UtilityRules.call(UtilityOp.PRESET_ORDER,
            *locales.flatMap { it.displayRow(default()).asList() }.toTypedArray()).map(String::toInt)
    }

    /**
     * Builds a locale or language tag for this locale by using [delimiter].
     *
     * @param delimiter The delimiter to use between the components.
     *
     * @return The generated tag for this locale. May be an empty string if
     *  [language], [country] and [variant] are not specified.
     */
    private fun buildLocaleString(delimiter: Char): String = UtilityRules.call(UtilityOp.LOCALE_TAG, *with(UtilityLocaleTag) {
        row(DELIMITER to "${delimiter.code}", LANGUAGE to base.language, COUNTRY to base.country, VARIANT to base.variant) })[0]

    /**
     * Returns the language code of this locale.
     *
     * @see java.util.Locale.getLanguage
     */
    val language: String get() = base.language

    /**
     * Returns the country/region code for this locale.
     *
     * @see java.util.Locale.getCountry
     */
    val country: String get() = base.country

    /**
     * Returns the variant code for this locale.
     *
     * @see java.util.Locale.getVariant
     */
    val variant: String get() = base.variant

    /** This locale's [language], [country] and [variant] as a Rust locale row. */
    fun parts(): Array<String> = with(UtilityLocale) { row(LANGUAGE to language, COUNTRY to country, VARIANT to variant) }

    /**
     * Returns true if this language has a capitalization concept, false otherwise.
     * TODO: this is absolutely not exhaustive and hard-coded, find solution based on ICU or system
     */
    val supportsCapitalization: Boolean
        get() = WireFlag.decode(UtilityRules.call(UtilityOp.CAPITALIZES, language)[0])

    /**
     * Returns true if suggestions in this language should have spaces added after, false otherwise. Decided in
     * Rust (lib/rust/crates/spacing/src/spaces.rs), which keeps upstream's "jp" for Japanese, whose code is "ja".
     * TODO: this is absolutely not exhaustive and hard-coded, find solution based on ICU or system
     */
    val supportsAutoSpace: Boolean
        get() = SpacingRules.supportsAutoSpace(language)

    /**
     * Generates the language tag for this locale in the format `xx`,
     * `xx-YY` or `xx-YY-zzz` and returns it as a string.
     *
     * xx: Two-letter language code
     * YY: Two-letter country code
     * zzz: Three letter variant
     *
     * @return The language tag for this locale. May be an empty string if
     *  [language], [country] and [variant] are not specified.
     */
    fun languageTag(): String = buildLocaleString(DELIMITER_LANGUAGE_TAG)

    /**
     * Generates the locale tag for this locale in the format `xx`,
     * `xx_YY` or `xx_YY_zzz` and returns it as a string.
     *
     * xx: Two-letter language code
     * YY: Two-letter country code
     * zzz: Three letter variant
     *
     * @return The locale tag for this locale. May be an empty string if
     *  [language], [country] and [variant] are not specified.
     */
    fun localeTag(): String = buildLocaleString(DELIMITER_LOCALE_TAG)

    /**
     * Returns the name of this locale's language, localized to [locale].
     *
     * @see java.util.Locale.getDisplayLanguage
     */
    fun displayLanguage(locale: FlorisLocale = default()): String {
        return base.getDisplayLanguage(locale.base).titlecase(locale)
    }

    /**
     * Returns the name of this locale's country, localized to [locale].
     *
     * @see java.util.Locale.getDisplayCountry
     */
    fun displayCountry(locale: FlorisLocale = default()): String = base.getDisplayCountry(locale.base)

    /**
     * Returns a name for the locale's variant code that is appropriate for
     * display to the user.
     *
     * @see java.util.Locale.getDisplayVariant
     */
    fun displayVariant(locale: FlorisLocale = default()): String = base.getDisplayVariant(locale.base)

    /**
     * Returns the display name for this locale, localized to [locale] in
     * the format `Language`, `Language (Country)` or `Language (Country) \[VARIANT]`.
     *
     * @param locale The locale to use for generating the display name for
     *  this locale, or [default] if otherwise.
     *
     * @return The display name for this locale. May be an empty string if
     *  [language], [country] and [variant] are not specified.
     */
    fun displayName(locale: FlorisLocale = default()): String = UtilityRules.call(UtilityOp.LOCALE_DISPLAY_NAME, *displayRow(locale))[0]

    /** This locale's parts' names in [locale], then its parts, as Rust names a locale. */
    private fun displayRow(locale: FlorisLocale): Array<String> = with(UtilityLocaleDisplay) {
        row(LANGUAGE to displayLanguage(locale), COUNTRY to displayCountry(locale), VARIANT to displayVariant(locale),
        RAW_LANGUAGE to base.language, RAW_COUNTRY to base.country, RAW_VARIANT to base.variant) }

    /**
     * Generate a debug string representing this locale. Not to be confused
     * with [java.util.Locale.toString], which produces a locale tag. If such
     * tag is needed, use [localeTag].
     *
     * @return The debug representation of this locale.
     */
    override fun toString() = "FlorisLocale { l=${base.language} c=${base.country} v=${base.variant} }"

    /**
     * Equality check for this locale.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as FlorisLocale

        if (base != other.base) return false

        return true
    }

    /**
     * Returns the hash code for this locale.
     */
    override fun hashCode(): Int {
        return base.hashCode()
    }

    /**
     * The JSON (de)serializer for FlorisLocale.
     */
    class Serializer : KSerializer<FlorisLocale> {
        override val descriptor: SerialDescriptor =
            PrimitiveSerialDescriptor("FlorisLocale", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: FlorisLocale) {
            encoder.encodeString(value.languageTag())
        }

        override fun deserialize(decoder: Decoder): FlorisLocale {
            return fromTag(decoder.decodeString())
        }
    }
}

@Suppress("NOTHING_TO_INLINE")
inline fun String.lowercase(locale: FlorisLocale): String = this.lowercase(locale.base)

@Suppress("NOTHING_TO_INLINE")
inline fun String.uppercase(locale: FlorisLocale): String = this.uppercase(locale.base)

@Suppress("NOTHING_TO_INLINE")
inline fun String.titlecase(locale: FlorisLocale = FlorisLocale.ROOT): String {
    return this.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale.base) else it.toString() }
}
