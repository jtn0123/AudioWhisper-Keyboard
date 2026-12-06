package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.rust.KeyGraph
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.input.InputShiftState
import dev.patrickgold.florisboard.ime.keyboard.KeyboardMode
import dev.patrickgold.florisboard.ime.keyboard.KeyboardState
import dev.patrickgold.florisboard.ime.text.key.KeyCode
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Which keys a replaced keyboard still has, so that a finger on one goes on with it (decided 2026-12-06,
 * docs/keyboard-replaced-touch.md): each key by its identity, never by its index, and the n-th key of an identity as
 * the n-th.
 */
class KeptKeysTest {
    @Test fun eachIdentitysNthKeyIsItsNthAndAnyOtherIsGone() {
        assertContentEquals(intArrayOf(1, 0, -1, 3, 2), keptKeys(intArrayOf(5, 7, 9, 7, 5), intArrayOf(7, 5, 5, 7)))
        assertContentEquals(intArrayOf(0, -1), keptKeys(intArrayOf(4, 4), intArrayOf(4)))
    }

    @Test fun aLetterIsKeptWhateverCaseItShows() {
        val lower = keyboard(KeyboardMode.CHARACTERS, InputShiftState.UNSHIFTED)
        val upper = keyboard(KeyboardMode.CHARACTERS, InputShiftState.SHIFTED_MANUAL)
        val cased = lower.keys.indices.count { lower.keys[it].computedData.code != upper.keys[it].computedData.code }
        assertTrue(cased >= 26, "$cased keys show another case")
        assertContentEquals(IntArray(lower.keys.size) { it }, keptKeys(lower.keys, upper.keys))
    }

    @Test fun symbolsKeepSpaceDeleteAndEnterAndNoLetter() {
        val letters = keyboard(KeyboardMode.CHARACTERS)
        val symbols = keyboard(KeyboardMode.SYMBOLS)
        val kept = keptKeys(letters.keys, symbols.keys)
        for (code in listOf(KeyCode.SPACE, KeyCode.DELETE, KeyCode.ENTER)) {
            val at = letters.keys.indexOfFirst { it.computedData.code == code }
            assertEquals(code, symbols.keys[kept[at]].computedData.code)
        }
        val gone = letters.keys.indices.filter { Character.isLetter(letters.keys[it].computedData.code) }
        assertTrue(gone.size >= 26 && gone.all { kept[it] == -1 }, "${gone.size} letters")
    }

    /** The first bundled preset's keyboard for [mode], computed with [shift]. */
    private fun keyboard(mode: KeyboardMode, shift: InputShiftState = InputShiftState.UNSHIFTED): RustKeyboard {
        val preset = KeyGraphAssets.fixtures.presets.first()
        val build = TraceBuild(mode, false, false, preset.locale, preset.layouts, preset.popups, true, null, null, null)
        val keyboard = RustKeyboard(KeyGraph.build(*keyGraphBuild(mode, false, false, build.files())), Subtype.DEFAULT)
        val state = KeyboardState.new().apply { keyboardMode = mode; inputShiftState = shift }.rawValue
        keyboard.compute(TraceInputs(Random(SEED)).facts(build).copy(state = state).row(), traceAnswer(build.locale))
        return keyboard
    }

    private companion object {
        const val SEED = 20261206L
    }
}
