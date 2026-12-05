package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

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
}
