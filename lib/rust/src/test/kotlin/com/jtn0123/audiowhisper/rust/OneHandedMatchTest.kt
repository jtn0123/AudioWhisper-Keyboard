package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * FlorisImeUi's row weights, and OneHandedPanel's square close button and the move button that takes
 * the rest, now Rust's, each answer checked against the frozen Kotlin's in
 * golden/one-handed-weights.txt and golden/one-handed-buttons.txt.
 */
class OneHandedMatchTest {
    @Test fun portraitLandscapePhysicalSidesAndScale() = GoldenTape.check("one-handed-weights") { tape ->
        for (enabled in 0..1) for (landscape in 0..1) for (scale in 50..100) for (end in 0..1) {
            tape.record(ImeChromeRules.oneHanded(intArrayOf(enabled, landscape, scale, end)).contentToString())
        }
    }
    @Test fun squareCloseAndWeightedMoveTargets() = GoldenTape.check("one-handed-buttons") { tape ->
        for (density in listOf(.75f,1f,2f,2.625f,3f)) for (width in listOf(0f,24f,72f,120f)) for (height in listOf(20f,100f,280f)) {
            tape.record(ImeChromeRules.sideButtons(floatArrayOf(width*density,height*density)).contentToString())
        }
    }
}
