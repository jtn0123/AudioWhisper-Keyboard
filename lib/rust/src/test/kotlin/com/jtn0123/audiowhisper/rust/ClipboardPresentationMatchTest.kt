package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test

/**
 * The Compose panel's StaggeredGridCells and shortest lane: each answer checked against the
 * frozen Kotlin's in golden/clipboard-grid.txt.
 */
class ClipboardPresentationMatchTest {
    @Test fun adaptiveFixedAndUnequalItemHeights() = GoldenTape.check("clipboard-grid") { tape ->
        val r=Random(7309)
        for(density in listOf(.75f,1f,2f,3f)) for(width in listOf(100f,160f,319f,320f,360f,1080f)) for(fixed in 0..5) {
            repeat(40) {
                val c=floatArrayOf(width,density,fixed.toFloat())+FloatArray(40){r.nextInt(1,500).toFloat()}
                tape.record(PanelRules.clipboardGrid(c).contentToString())
            }
        }
    }
}
