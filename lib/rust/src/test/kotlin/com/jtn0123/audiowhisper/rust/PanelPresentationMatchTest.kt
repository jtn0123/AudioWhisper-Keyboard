package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals

/**
 * The panels' presentation rules. The editing tiles' hold, repeat and close policy
 * (InputEventDispatcher's and QuickAction.InsertKey's, before stage 3B6), Compose GridCells.Adaptive's
 * cells, and EmojiSet's base tone and variants are each checked against the frozen Kotlin's answers
 * in golden/panel-editing.txt, golden/panel-cells.txt and golden/panel-emoji-choices.txt.
 */
class PanelPresentationMatchTest {
    @Test fun overflowCountAndHistoryMoveMenuMatchComposePrecedence() {
        val tape = GoldenTape.ofReference("panel-overflow-moves")
        for (count in 0..32) for (visible in 0..35) for (pinned in 0..1) for (ps in 0..3) for (rs in 0..3) {
            // QuickActionsOverflowPanel and EmojiHistoryPopup frozen Kotlin rules.
            val overflow = if (count == 0) 0 else (count - visible).coerceIn(0 until count)
            val moves = pinned != 0 && ps >= 2 || rs >= 2
            val expected = intArrayOf(overflow, if (moves) 1 else 0)
            assertContentEquals(expected,
                PanelRules.overflowAndHistoryMoves(intArrayOf(count, visible, pinned, ps, rs)))
            tape.record(expected.contentToString())
        }
        tape.finish()
    }

    @Test fun editingHoldRepeatDeletionAndOverflowPolicy() = GoldenTape.check("panel-editing") { tape ->
        for (delay in listOf(1L, 201L, 300L, 501L, 1000L)) for (repeat in listOf(1L, 50L, 100L)) for (words in listOf(false, true)) {
            val codes = IntArray(10001) { it - 9999 }
            tape.record(PanelRules.editing(codes, delay, repeat, if (words) 1 else 0).contentToString())
        }
    }
    @Test fun adaptiveEmojiOverflowAndEditorCells() = GoldenTape.check("panel-cells") { tape ->
        for (density in listOf(1f, 1.5f, 2f, 2.625f, 3f, 3.5f)) for (width in listOf(320f, 411f, 720f, 1080f, 1920f, 2400f)) {
            for (minimum in listOf(42f * density, 48f * density * 1.8f, 48f * density * 2.2f)) {
                tape.record(PanelRules.cells(floatArrayOf(width, minimum)).contentToString())
            }
        }
    }
    @Test fun preferredToneAndVariants() = GoldenTape.check("panel-emoji-choices") { tape ->
        val random = Random(0x3b06)
        for (tone in 0..5) repeat(2000) {
            val tones = IntArray(random.nextInt(1, 14)) { random.nextInt(6) }
            tape.record(PanelRules.emojiChoices(tones, tone).contentToString())
        }
    }
}
