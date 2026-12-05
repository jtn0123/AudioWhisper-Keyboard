package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * AppPrefs.fontSizeMultiplier and ProvideKeyboardRowBaseHeight's arithmetic, now Rust's, each answer
 * checked against the frozen Kotlin's in golden/chrome-font-scale.txt and golden/chrome-row-heights.txt.
 */
class ChromeSizingMatchTest {
    @Test fun fontScaleMatchesEveryConfiguredCompactPercentageAndBothOrientations() = GoldenTape.check("chrome-font-scale") { tape ->
        for(base in 40..160) for(compact in 50..100) for(enabled in 0..1) for(portrait in 0..1) {
            tape.record("${ImeChromeRules.fontMultiplier(intArrayOf(base,compact,enabled,portrait))}")
        }
    }
    @Test fun compactRowsAndSmartbarPreserveMultiplicationOrderAndLandscapeExclusion() = GoldenTape.check("chrome-row-heights") { tape ->
        for(base in listOf(40f,101.3f,180.7f)) for(portrait in listOf(80,100,130))
            for(landscape in listOf(80,100,130)) for(compact in listOf(50,80,100))
                for(enabled in 0..1) for(isLandscape in 0..1) {
                    tape.record(ImeChromeRules.rowHeights(base,intArrayOf(portrait,landscape,compact,enabled,isLandscape)).contentToString())
                }
    }
}
