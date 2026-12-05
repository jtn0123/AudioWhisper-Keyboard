package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * The extract SnyggRow: a weighted field, 8dp action margins and a vertically centred action, each
 * answer checked against the frozen Kotlin's in golden/chrome-extract.txt.
 */
class ExtractChromeMatchTest {
    @Test fun naturalActionAndWeightedExtractField() = GoldenTape.check("chrome-extract") { tape ->
        for (density in listOf(.75f,1f,2f,2.625f,3f)) for (width in listOf(160f,360f,800f))
            for (height in listOf(80f,160f,300f)) for (button in listOf(40f,80f,200f)) {
                val c = floatArrayOf(width*density,height*density,density,button*density,36f*density)
                tape.record(ImeChromeRules.extract(c).contentToString())
            }
    }
}
