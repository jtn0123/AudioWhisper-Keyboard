package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test
import kotlin.test.assertContentEquals

/** Frozen FlorisImeUi Row weights and OneHandedPanel aspectRatio + weighted remainder. */
private object ReferenceOneHanded {
    fun weights(enabled: Boolean, landscape: Boolean, scale: Int, end: Boolean): FloatArray {
        val keyboard = if (!enabled || landscape) 1f else scale / 100f
        return floatArrayOf(keyboard, if (enabled && !landscape && end) 1f - keyboard else 0f,
            if (enabled && !landscape && !end) 1f - keyboard else 0f)
    }
    fun buttons(width: Float, height: Float): FloatArray {
        val close = minOf(width, height)
        return floatArrayOf(0f,0f,width,close,0f,close,width,height)
    }
}
class OneHandedMatchTest {
    @Test fun portraitLandscapePhysicalSidesAndScale() {
        val tape = GoldenTape.ofReference("one-handed-weights")
        for (enabled in 0..1) for (landscape in 0..1) for (scale in 50..100) for (end in 0..1) {
            val expected = ReferenceOneHanded.weights(enabled != 0, landscape != 0, scale, end != 0)
            assertContentEquals(expected, ImeChromeRules.oneHanded(intArrayOf(enabled, landscape, scale, end)))
            tape.record(expected.contentToString())
        }
        tape.finish()
    }
    @Test fun squareCloseAndWeightedMoveTargets() {
        val tape = GoldenTape.ofReference("one-handed-buttons")
        for (density in listOf(.75f,1f,2f,2.625f,3f)) for (width in listOf(0f,24f,72f,120f)) for (height in listOf(20f,100f,280f)) {
            val expected = ReferenceOneHanded.buttons(width*density,height*density)
            assertContentEquals(expected, ImeChromeRules.sideButtons(floatArrayOf(width*density,height*density)))
            tape.record(expected.contentToString())
        }
        tape.finish()
    }
}
