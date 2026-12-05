package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The one-line start ellipsis for measured fixed-advance ASCII glyphs: each answer checked against
 * the frozen Kotlin's in golden/dictation-preview-ellipsis.txt.
 */
class DictationPreviewMatchTest {
    @Test fun newestWordsRemainVisibleAndNarrowViewportsStayClipped() = GoldenTape.check("dictation-preview-ellipsis") { tape ->
        val labels=arrayOf("", "a", "aw fixture dictation preview", "the newest words stay visible")
        for (advance in listOf(1f,3f,10f)) for (width in 0..100) {
            tape.record(ImeChromeRules.startEllipsis(labels,floatArrayOf(width.toFloat(),advance)).asList())
        }
    }

    @Test fun onlyTheOldestClusterGoesWhenThatIsEnough() {
        // At one advance a unit, each four-unit label is too wide for 3. Its oldest cluster (an
        // emoji's surrogate pair, or an e with a combining accent) is two units, so dropping just
        // that one for the one-unit ellipsis leaves three units, which fit: nothing newer goes.
        val labels = arrayOf("\uD83D\uDE00ab", "e\u0301ab")
        val shown = ImeChromeRules.startEllipsis(labels, floatArrayOf(3f, 1f)).asList()
        assertEquals(listOf("\u2026ab", "\u2026ab"), shown)
    }
}
