package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals

/**
 * The subtype panel's sheet, and its rows: SelectSubtypePanel's items(subtypes), displayName and
 * currentlySelected == id rule, now Rust's, each row checked against the frozen Kotlin's in
 * golden/subtype-panel-rows.txt. Android Locale supplies localized display names; Rust must
 * preserve them without sorting.
 */
class SubtypeMatchTest {
    /** Frozen bottom-aligned sheet Column plus the unchanged bottom-aligned input-view spacer. */
    @Test fun sheetAndUnderlyingKeyboardRemainBottomAligned() {
        val tape = GoldenTape.ofReference("subtype-sheet-geometry")
        for (height in listOf(100f,400f,800f)) for (header in listOf(40f,48f,60f))
            for (row in listOf(48f,56f,72f)) for (count in 0..20) for (inset in listOf(0f,24f,48f)) {
                val c=floatArrayOf(height,header,row,count.toFloat(),48f,200f,inset)
                val expected=floatArrayOf(maxOf(0f,height-inset-header-row*count),maxOf(0f,height-48f-200f))
                assertContentEquals(expected,SubtypeRules.geometry(c))
                tape.record(expected.contentToString())
            }
        tape.finish()
    }
    @Test fun configuredOrderLocalizedNamesAndSelectedIdentity() = GoldenTape.check("subtype-panel-rows") { tape ->
        val random = Random(80)
        val names = listOf("English (United States)", "English (United Kingdom)", "español", "Tiếng Việt", "français", "😀", "")
        repeat(2000) {
            val ids = LongArray(random.nextInt(0, 50)) { random.nextLong() }
            val labels = Array(ids.size) { names.random(random) }
            val selected = ids.randomOrNull(random) ?: Long.MIN_VALUE
            for (chosen in listOf(selected, Long.MAX_VALUE)) tape.record(SubtypeRules.rows(chosen, ids, labels).asList())
        }
    }
}
