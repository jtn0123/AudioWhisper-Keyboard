package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test

/**
 * TextKeyButton's telephone pad labels, placed by Compose's BiasAlignment, and every other key's
 * left where it is: each answer checked against the frozen Kotlin's in golden/phone-labels.txt.
 */
class RenderContentMatchTest {
    @Test fun phoneDigitsAndLetterHintsMatchComposeBiasAlignment() = GoldenTape.check("phone-labels") { tape ->
        val random = Random(0x3b05)
        for (mode in listOf("characters", "symbols", "symbols2", "numeric", "numeric_advanced", "phone", "phone2")) {
            for (kind in listOf("numeric", "character", "system_gui")) for (hint in listOf(false, true)) {
                repeat(100) {
                    val v = floatArrayOf(12f, 30f, random.nextInt(200, 900).toFloat(), 180f,
                        random.nextInt(10, 120).toFloat(), random.nextInt(20, 80).toFloat())
                    tape.record(RenderContentRules.phoneLabel(mode, kind, v, hint).contentToString())
                }
            }
        }
    }
}
