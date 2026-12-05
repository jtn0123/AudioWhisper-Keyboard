package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test
import kotlin.test.assertContentEquals

/** Frozen one-line StartEllipsis contract for measured fixed-advance ASCII glyphs. */
class DictationPreviewMatchTest {
    private fun reference(text: String, width: Float, advance: Float): String {
        if (text.length*advance <= width) return text
        if (advance > width) return ""
        return "…" + text.takeLast(((width/advance).toInt()-1).coerceAtLeast(0))
    }
    @Test fun newestWordsRemainVisibleAndNarrowViewportsStayClipped() {
        val tape = GoldenTape.ofReference("dictation-preview-ellipsis")
        val labels=arrayOf("", "a", "aw fixture dictation preview", "the newest words stay visible")
        for (advance in listOf(1f,3f,10f)) for (width in 0..100) {
            val expected = labels.map { reference(it,width.toFloat(),advance) }.toTypedArray()
            assertContentEquals(expected,
                ImeChromeRules.startEllipsis(labels,floatArrayOf(width.toFloat(),advance)))
            tape.record(expected.asList())
        }
        tape.finish()
    }
}
