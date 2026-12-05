package com.jtn0123.audiowhisper.settingsui

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import com.jtn0123.audiowhisper.rust.SettingsUiWordEffect
import dev.patrickgold.florisboard.ime.dictionary.RecordingUserDictionaryDao
import dev.patrickgold.florisboard.ime.dictionary.UserDictionaryEntry
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Rust's settings drag and fling, recorded on a golden tape written from the frozen Compose 1.12.1
 * verticalScroll drag, tracker, decay and stretch overscroll (docs/phase6-kotlin-references.md).
 */
class SettingsDragMatchTest {
    private sealed interface Step
    private data class Down(val ms: Long, val y: Float) : Step
    private data class Move(val samples: List<Pair<Long, Float>>, val x: Float = 20f) : Step
    private data class Up(val ms: Long) : Step

    private fun frames(start: Long, y: Float, step: Long, deltas: List<Float>): List<Step> {
        var at = y
        return deltas.mapIndexed { i, d -> at += d; Move(listOf(start + step * (i + 1) to at)) }
    }

    private val gestures: Map<String, List<Step>> = mapOf(
        "fast flick at 120 Hz" to listOf(Down(1000, 1800f)) + frames(1000, 1800f, 8, List(8) { -70f }) + Up(1068),
        "slow drag, then a 60 ms rest" to listOf(Down(3000, 1600f)) + frames(3000, 1600f, 16, List(10) { -20f }) + Up(3220),
        "downward flick slowing" to listOf(Down(5000, 600f)) +
            frames(5000, 600f, 8, listOf(90f, 70f, 50f, 30f, 15f)) + Up(5042),
        // History batched three to an event; the first event crosses the slop on its middle sample.
        "batched history" to listOf(
            Down(7000, 1500f),
            Move(listOf(7004L to 1490f, 7008L to 1470f, 7012L to 1430f)),
            Move(listOf(7016L to 1380f, 7020L to 1320f, 7024L to 1250f)),
            Move(listOf(7028L to 1170f, 7032L to 1080f, 7036L to 980f)),
            Up(7038),
        ),
        "up exactly 40 ms after the last move" to listOf(Down(9000, 1700f)) +
            frames(9000, 1700f, 10, List(6) { -40f }) + Up(9100),
        "up 41 ms after the last move" to listOf(Down(11000, 900f)) +
            frames(11000, 900f, 10, List(6) { 40f }) + Up(11101),
        "samples sharing a millisecond" to listOf(
            Down(13000, 1600f),
            Move(listOf(13008L to 1560f, 13008L to 1540f)),
            Move(listOf(13016L to 1480f)),
            Move(listOf(13016L to 1450f, 13024L to 1400f)),
            Up(13026),
        ),
        "reversal" to listOf(Down(15000, 1200f)) + frames(15000, 1200f, 8, listOf(-60f, -60f, -30f, 20f, 60f, 80f)) + Up(15050),
        "long drag past the 20-sample ring" to listOf(Down(17000, 1900f)) + frames(17000, 1900f, 4, List(30) { -12f - it }) + Up(17122),
        // Unmoved events never reach the tracker, so the up is 58 ms after the last change.
        "hold before lifting" to listOf(Down(19000, 1500f)) + frames(19000, 1500f, 8, List(6) { -60f }) +
            (1..5).map { Move(listOf(19048L + 10 * it to 1140f)) } + Up(19106),
        // A sideways move with no vertical change still counts: Compose tracks it.
        "sideways wiggle while holding" to listOf(Down(21000, 1500f)) + frames(21000, 1500f, 8, List(6) { -60f }) +
            (1..5).map { Move(listOf(21048L + 10 * it to 1140f), if (it % 2 == 1) 24f else 20f) } + Up(21106),
    )

    /**
     * Gestures for the tracker's batched samples, its 20-sample ring, the 40 ms stop and the velocity cap, which the
     * gestures above cannot show: they fling into the bottom edge, where every velocity rests alike
     * (docs/phase6-kotlin-references.md). Each starts [Seed.from] SCROLL steps (0.6 of the screen's height each) from
     * the top of a list long enough that no gesture here reaches either end, so where they rest depends on neither the
     * list's length nor the gestures before.
     */
    private class Seed(val from: Int, val steps: List<Step>)
    private fun seed(at: Long, from: Int, y: Float, step: Long, deltas: List<Float>, upAfter: Long = 2) =
        Seed(from, listOf(Down(at, y)) + frames(at, y, step, deltas) + Up(at + step * deltas.size + upAfter))
    private val seeds: Map<String, Seed> = mapOf(
        "batched history" to Seed(2, listOf(Down(100_000, 1500f),
            Move(listOf(100_004L to 1490f, 100_008L to 1470f, 100_012L to 1430f)),
            Move(listOf(100_016L to 1380f, 100_020L to 1320f, 100_024L to 1250f)),
            Move(listOf(100_028L to 1170f, 100_032L to 1080f, 100_036L to 980f)), Up(100_038))),
        "batched history, slowing" to Seed(2, listOf(Down(200_000, 1500f),
            Move(listOf(200_004L to 1450f, 200_008L to 1410f, 200_012L to 1380f)),
            Move(listOf(200_016L to 1360f, 200_020L to 1345f, 200_024L to 1335f)), Up(200_026))),
        "samples sharing a millisecond" to Seed(2, listOf(Down(300_000, 1600f),
            Move(listOf(300_008L to 1560f, 300_008L to 1540f)), Move(listOf(300_016L to 1480f)),
            Move(listOf(300_016L to 1450f, 300_024L to 1400f)), Up(300_026))),
        "long drag past the 20-sample ring" to seed(400_000, 2, 1900f, 4, List(30) { -12f - it }),
        "long drag past the ring, slowing" to seed(500_000, 2, 1900f, 4, List(30) { -40f + it }),
        "up exactly 40 ms after the last move" to seed(600_000, 2, 1700f, 10, List(6) { -40f }, upAfter = 40),
        "up exactly 40 ms, downward" to seed(700_000, 20, 900f, 10, List(6) { 40f }, upAfter = 40),
        "up 39 ms after the last move" to seed(800_000, 2, 1700f, 10, List(6) { -40f }, upAfter = 39),
        "fast flick at 120 Hz" to seed(900_000, 2, 1800f, 8, List(8) { -70f }),
        "flick at 15,000 px/s" to seed(1_000_000, 2, 1900f, 8, List(8) { -120f }),
        "flick past the cap" to seed(1_100_000, 2, 2000f, 8, List(8) { -200f }),
        "downward flick past the cap" to seed(1_200_000, 20, 400f, 8, List(8) { 200f }),
        "downward flick slowing" to seed(1_300_000, 20, 600f, 8, listOf(90f, 70f, 50f, 30f, 15f)),
        "reversal" to seed(1_400_000, 20, 1200f, 8, listOf(-60f, -60f, -30f, 20f, 60f, 80f)),
    )

    @Test fun dragsAndFlingsLandWhereComposeScrollStateDoes() {
        KeyboardRenderer(emptyArray()).use { native ->
            fun state(reply: Array<String>) = Json.parseToJsonElement(reply[0]).jsonObject
            fun call(op: SettingsUiOp, vararg args: String) = state(native.settings(op, arrayOf(*args)))
            call(SettingsUiOp.CONFIG, "1080", "2340", "2.625", "1", "4294967295", "4278190080", "4283782485", "4281558681", "4291611852", "4293848814", "true", "true")
            var now = call(SettingsUiOp.NAVIGATE, "settings/keyboard")
            val max = now.getValue("maxScroll").jsonPrimitive.float
            assertTrue(max > 2000f, "the keyboard screen scrolls: $max")
            // A varying sub-millisecond phase: MotionEvent nanoseconds truncate to Compose's millis.
            fun ns(ms: Long) = ms * 1_000_000 + ms % 7 * 130_000 + 1_123
            fun touch(action: Int, samples: List<Pair<Long, Float>>, downMs: Long, x: Float = 20f) = state(native.settingsTouch(
                intArrayOf(action, 0, 0),
                longArrayOf(ns(downMs)) + samples.map { ns(it.first) },
                samples.flatMap { listOf(x, it.second) }.toFloatArray(),
            ))
            val tape = GoldenTape("settings-drag")
            var moved = 0
            for ((name, steps) in gestures) {
                val downMs = (steps.first() as Down).ms
                var lastX = 20f
                var lastY = 0f
                for (step in steps) when (step) {
                    is Down -> { lastX = 20f; lastY = step.y; now = touch(0, listOf(step.ms to step.y), downMs) }
                    is Move -> {
                        lastX = step.x; lastY = step.samples.last().second
                        now = touch(2, step.samples, downMs, step.x)
                        tape.answer("$name drag", now.getValue("scroll").jsonPrimitive.float)
                    }
                    is Up -> {
                        val before = now.getValue("scroll").jsonPrimitive.float
                        touch(1, listOf(step.ms to lastY), downMs, lastX)
                        call(SettingsUiOp.FRAME, ns(step.ms + 1).toString())
                        now = call(SettingsUiOp.FRAME, ns(step.ms + 30_000).toString())
                        val rust = now.getValue("scroll").jsonPrimitive.float
                        if (rust != before) moved++
                        tape.answer("$name fling", rust)
                        tape.answer("$name shown", Math.round(rust))
                    }
                }
            }
            // The 60 ms rest, the 41 ms pause and the hold stop; "batched history" and "up exactly 40 ms"
            // fling forward from the end. The other six ups move the content.
            assertEquals(6, moved)
            tape.finish()
        }
    }

    @Test fun velocityRulesShowMidContent() {
        KeyboardRenderer(emptyArray()).use { native ->
            fun state(reply: Array<String>) = Json.parseToJsonElement(reply[0]).jsonObject
            fun call(op: SettingsUiOp, vararg args: String) = state(native.settings(op, arrayOf(*args)))
            val max = longList(native)
            fun ns(ms: Long) = ms * 1_000_000 + ms % 7 * 130_000 + 1_123
            fun touch(action: Int, samples: List<Pair<Long, Float>>, downMs: Long, x: Float = 20f) = state(native.settingsTouch(
                intArrayOf(action, 0, 0),
                longArrayOf(ns(downMs)) + samples.map { ns(it.first) },
                samples.flatMap { listOf(x, it.second) }.toFloatArray(),
            ))
            val tape = GoldenTape("settings-drag-seed-gaps")
            for ((name, seed) in seeds) {
                call(SettingsUiOp.SCROLL, "-1000")
                call(SettingsUiOp.SCROLL, seed.from.toString())
                val downMs = (seed.steps.first() as Down).ms
                var lastX = 20f
                var lastY = 0f
                for (step in seed.steps) when (step) {
                    is Down -> { lastX = 20f; lastY = step.y; touch(0, listOf(step.ms to step.y), downMs) }
                    is Move -> {
                        lastX = step.x; lastY = step.samples.last().second
                        tape.answer("$name drag", touch(2, step.samples, downMs, step.x).getValue("scroll").jsonPrimitive.float)
                    }
                    is Up -> {
                        touch(1, listOf(step.ms to lastY), downMs, lastX)
                        call(SettingsUiOp.FRAME, ns(step.ms + 1).toString())
                        val rust = call(SettingsUiOp.FRAME, ns(step.ms + 30_000).toString()).getValue("scroll").jsonPrimitive.float
                        // Where every velocity rests alike, a velocity fault shows nothing.
                        assertTrue(rust > 0f && rust < max, "$name rests mid-content")
                        tape.answer("$name fling", rust)
                        tape.answer("$name shown", Math.round(rust))
                    }
                }
            }
            tape.finish()
        }
    }

    /** The FLORIS dictionary's American English words, 300 made up, loaded as SettingsWords answers them; the list's maxScroll. */
    private fun longList(native: KeyboardRenderer): Float {
        fun state(reply: Array<String>) = Json.parseToJsonElement(reply[0]).jsonObject
        val words = List(300) { UserDictionaryEntry(it + 1L, "zq" + ('a' + it / 26) + ('a' + it % 26), 100, "en_US", null) }
        val dao = RecordingUserDictionaryDao(words)
        val colors = listOf("4294967295", "4278190080", "4283782485", "4281558681", "4291611852", "4293848814")
        native.settings(SettingsUiOp.CONFIG, (listOf("1080", "2340", "2.625", "1") + colors + listOf("true", "true") + colors +
            (0..32).map { (it * 2.625f).toString() } + listOf("0", "4294967295", "true", "true")).toTypedArray())
        native.settings(SettingsUiOp.FACTS, arrayOf("package", "com.jtn0123.audiowhisper.keyboard"))
        var s = JsonObject(emptyMap())
        for (route in listOf("FLORIS", "FLORIS/words/en_US")) {
            s = state(native.settings(SettingsUiOp.NAVIGATE, arrayOf("settings/dictionary/user-dictionary/$route")))
            for (effect in s.getValue("effects").jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.content } })
                if (effect[0] == SettingsUiWordEffect.LOAD) s = state(native.settings(SettingsUiOp.WORDS, wordAnswer(effect, dao)))
        }
        val max = s.getValue("maxScroll").jsonPrimitive.float
        assertTrue(max > 30_000f, "the words list is long enough for every seed: $max")
        return max
    }
}
