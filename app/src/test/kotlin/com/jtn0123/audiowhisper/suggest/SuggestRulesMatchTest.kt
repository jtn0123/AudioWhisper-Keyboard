package com.jtn0123.audiowhisper.suggest

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.TapPositions
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The suggest package's rules in Rust give exactly what the Kotlin they replaced gave (its answers
 * are golden files, docs/phase6-kotlin-references.md), through [SuggestComparison]: every code
 * point and every UTF-16 unit through each rule that judges one, then random words, contexts,
 * corrections, taps and tap trails.
 */
class SuggestRulesMatchTest {
    private fun assertGolden(name: String, body: SuggestComparison.() -> Unit) {
        GoldenTape.check("suggest-rules-$name") { SuggestComparison(sigmaExact = false, it).apply(body) }
    }

    @Test
    fun theLayoutAndNumbersAreTheSame() = assertGolden("constants") { constants() }

    @Test
    fun everyCodePointIsJudgedAsKotlinJudgedIt() = assertGolden("code-points") { everyCodePoint() }

    @Test
    fun everyCharacterIsJudgedAsKotlinJudgedIt() = assertGolden("units") { everyUnit() }

    @Test
    fun randomWordsContextsAndCorrectionsGiveTheSame() = assertGolden("strings") { randomStrings(Random(SEED), 200_000) }

    @Test
    fun randomTapsLandTheSame() = assertGolden("taps") { taps(Random(SEED), 200_000) }

    @Test
    fun randomTapTrailsRememberTheSame() = assertGolden("trails") { trails(Random(SEED), 20_000) }

    @Test
    fun aWordTypedWholeSinceADeletionTeachesWhereItWasTapped() {
        // tap_learning.rs: a kept word teaches the aim only if every character of it was typed
        // since the last deletion. A word typed right after one qualifies, all of it, and two more
        // characters confirm it; the same word with a fix inside it does not.
        fun teaches(fixedInside: Boolean): Boolean {
            val taps = TapPositions()
            fun tap(letter: Char) {
                taps.pressed(letter.code, true, 0.3f, 0.1f)
                taps.typed(letter.toString())
            }
            tap('x')
            taps.deleted()
            tap('c')
            tap('a')
            if (fixedInside) {
                tap('x')
                taps.deleted()
            }
            tap('t')
            taps.kept("cat")
            tap('o')
            tap('n')
            return taps.aimChanged()
        }
        assertTrue(teaches(fixedInside = false))
        assertFalse(teaches(fixedInside = true))
    }

    private companion object {
        const val SEED = 20261108L
    }
}
