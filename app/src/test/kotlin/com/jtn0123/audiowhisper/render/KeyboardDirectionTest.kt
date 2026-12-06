package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.rust.KeyGraph
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.core.SubtypeLayoutMap
import dev.patrickgold.florisboard.ime.keyboard.KeyboardMode
import dev.patrickgold.florisboard.ime.keyboard.KeyboardState
import dev.patrickgold.florisboard.ime.keyboard.LayoutType
import dev.patrickgold.florisboard.ime.keyboard.extCorePopupMapping
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Which way a subtype's keyboards run (E98): the way a field's paragraph of its letters runs, and
 * its language's way only when its letters have none. The symbols keyboard's opening-bracket key
 * then types what the field shows as an opening bracket. See docs/subtype-rtl-direction.md.
 */
class KeyboardDirectionTest {
    private val own = ExtensionComponentName("local.e98", "letters")

    /** The keyboard for [mode] of [layouts], its letters layout [letters] when that is given. */
    private fun keyboard(mode: KeyboardMode, layouts: SubtypeLayoutMap = SubtypeLayoutMap(), letters: String? = null): RustKeyboard {
        val files = KeyGraphFiles(
            { type -> if (type == LayoutType.CHARACTERS && letters != null) own else layouts[type] },
            { name -> KeyGraphAssets.layouts[name]?.first?.modifier },
            { name -> if (name.second == own) letters else KeyGraphAssets.layouts[name]?.second },
            KeyGraphAssets.mappings[extCorePopupMapping("default")], null,
        )
        return RustKeyboard(KeyGraph.build(*keyGraphBuild(mode, false, false, files)), Subtype.DEFAULT)
    }

    /** A letters layout of one row, each key typing one of [codes]. */
    private fun row(codes: List<Int>) =
        codes.joinToString(",", "[[", "]]") { """{"code":$it,"label":"${String(Character.toChars(it))}"}""" }

    /** Whether [keyboard] runs right to left when its language says [language], and how often it asked. */
    private fun direction(keyboard: RustKeyboard, language: Boolean): Pair<Boolean, Int> {
        var asked = 0
        return keyboard.rightToLeft { asked++; language } to asked
    }

    @Test fun everyBundledLettersLayoutRunsLeftToRightWhateverItsLanguage() {
        val names = KeyGraphAssets.names.getValue(LayoutType.CHARACTERS)
        for (name in names) {
            val keyboard = keyboard(KeyboardMode.CHARACTERS, SubtypeLayoutMap(characters = name))
            // An Arabic language on QWERTY types Latin letters, whose paragraphs run left to right.
            assertEquals(false to 0, direction(keyboard, language = true), name.componentId)
        }
        assertTrue(names.size > 40, "${names.size} letters layouts")
    }

    @Test fun arabicLettersRunRightToLeftWhateverTheLanguage() {
        val keyboard = keyboard(KeyboardMode.CHARACTERS, letters = row(ARABIC))
        assertEquals(true to 0, direction(keyboard, language = false))
    }

    @Test fun lettersWithNoDirectionLeaveItToTheLanguage() {
        val keyboard = keyboard(KeyboardMode.CHARACTERS, letters = row(DIGITS))
        assertEquals(true to 1, direction(keyboard, language = true))
        assertEquals(false to 1, direction(keyboard, language = false))
    }

    /** The code the symbols keyboard's `(` key types for a subtype of [letters] in a language that writes [language]. */
    private fun openingBracket(letters: String?, language: Boolean): Int {
        val rtl = keyboard(KeyboardMode.CHARACTERS, letters = letters).rightToLeft { language }
        val symbols = keyboard(KeyboardMode.SYMBOLS)
        val state = KeyboardState.new().apply { keyboardMode = KeyboardMode.SYMBOLS; isRtl = rtl }.rawValue
        val facts = TraceInputs(Random(SEED)).facts(BUILD).copy(state = state)
        symbols.compute(facts.row(), traceAnswer(BUILD.locale))
        val opening = symbols.keys.filter { it.computedData.label == "(" }
        assertEquals(1, opening.size, "one key shows the opening bracket")
        return opening.single().computedData.code
    }

    @Test fun theOpeningBracketKeyTypesWhatTheFieldShowsOpening() {
        // Latin letters with an Arabic language: a left-to-right paragraph, where U+0028 opens.
        assertEquals(0x28, openingBracket(null, language = true))
        // Arabic letters: a right-to-left paragraph mirrors brackets, so U+0029 draws as the opening one.
        assertEquals(0x29, openingBracket(row(ARABIC), language = false))
        assertEquals(0x29, openingBracket(row(DIGITS), language = true))
    }

    private companion object {
        const val SEED = 20261205L
        /** Arabic letters beh to dal, as code points. */
        val ARABIC = (0x628..0x62F).toList()
        /** Digits and a comma: no strong direction. */
        val DIGITS = (0x31..0x39).toList() + 0x2C
        val BUILD = KeyGraphAssets.fixtures.presets.first().let { preset ->
            TraceBuild(KeyboardMode.SYMBOLS, false, false, preset.locale, preset.layouts, preset.popups, true, null, null, null)
        }
    }
}
