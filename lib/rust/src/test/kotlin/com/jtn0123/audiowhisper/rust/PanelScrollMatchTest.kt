package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * The panels' fling: Compose's AndroidFlingSpline and FlingCalculator (Apache 2.0), now Rust's, each
 * answer checked against a frozen copy's in golden/panel-scroll-spline.txt. The copy's test allowed
 * 0.003 on the two positions; the golden holds them exactly, as Rust's matched it bit for bit.
 */
class PanelScrollMatchTest {
    @Test fun splineDecayMatchesComposeReferenceAcrossDensitiesVelocitiesAndTimes() = GoldenTape.check("panel-scroll-spline") { tape ->
        for (density in listOf(.75f, 1f, 1.5f, 2.625f, 3f, 4f)) {
            for (velocity in listOf(-12000f, -4000f, -760f, -50f, 0f, 50f, 760f, 4000f, 12000f)) {
                for (step in -1..101) {
                    tape.record(PanelRules.scroll(floatArrayOf(density, velocity, step / 100f)).contentToString())
                }
            }
        }
    }
}
