package com.jtn0123.audiowhisper.reader

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.PlaybackQueue
import com.jtn0123.audiowhisper.rust.PlaybackSpeechOp
import kotlin.random.Random
import kotlin.test.Test

/**
 * Speaker.kt's live, start and last-sentence decisions, without constructing Android TTS: each
 * answer checked against the frozen Kotlin's in golden/system-queue.txt.
 */
class SystemProgressMatchTest {
    @Test fun progressLateCallbacksAndStopMatch() = GoldenTape.check("system-queue") { tape ->
        repeat(200) { seed ->
            val rng = Random(seed)
            PlaybackQueue().use { native ->
                repeat(250) {
                    val op = rng.nextInt(5)
                    val id = listOf(rng.nextInt(20), -1, Int.MIN_VALUE, Int.MAX_VALUE)[rng.nextInt(4)]
                    val text = when (rng.nextInt(5)) {
                        0 -> "$id:last"
                        1 -> "$id:0"
                        2 -> "$id"
                        3 -> "bad:last"
                        else -> "$id:2:last"
                    }
                    tape.record(native.system(PlaybackSpeechOp.entries.single { it.code == op }, id, text).contentToString())
                }
            }
        }
    }
}
