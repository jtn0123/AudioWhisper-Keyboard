package com.jtn0123.audiowhisper.settingsui

import android.widget.EditText
import dev.patrickgold.florisboard.editorInstance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A move to a field with the same content as the last asks for the new field's suggestions (E95,
 * docs/field-move.md). A move clears the content and the strip at input start, and the view's start publishes the
 * new field's content, which asks for its suggestions, both in one message on the main thread. The keyboard hears of
 * the content on `Dispatchers.Default`, after both, and a collector of a state hears only of a value unlike the last
 * it heard of: missing the cleared content, it heard nothing new, and nothing asked.
 *
 * Here a dialog holds two fields with the same text and the keyboard shows on one. Focus moves to the other and back
 * [TRIALS] times: two moves with every `Dispatchers.Default` thread held until the keyboard's view has started on the
 * new field, which always misses the clear, then two with nothing held, which can, and so on. After each, the strip
 * must show words. The receipt holds counts only.
 */
internal class SettingsFieldMoveDevice(private val h: SettingsHarness, private val stage: (String) -> Unit) {
    private val editor by h.instrumentation.targetContext.editorInstance()
    private val f = SettingsHiddenField(h, "move")

    fun run(result: JSONObject) = f.use {
        stage("keyboard:field-move")
        f.open(TEXT, pair = true)
        f.show()
        f.words("no suggestions in the first field")
        // Two held moves, then two free ones, and so on: each pair goes there and back.
        val trials = List(TRIALS) { trial(if (it % 2 == 0) f.other else f.field, hold = it / 2 % 2 == 0) }
        val (held, free) = trials.partition { it.hold }
        val receipt = JSONObject().put("trials", TRIALS).put("held_trials", held.size)
            .put("held", held.count { it.held }).put("same_content", trials.count { it.same })
            .put("words_held", held.count { it.words > 0 }).put("words_free", free.count { it.words > 0 })
        result.put("field_move", receipt)
        val sessions = trials.joinToString(" | ") { it.states }
        f.expect(trials.all { (it.held || !it.hold) && it.same && it.words > 0 },
            "a move held no words: $receipt (sessions $sessions)")
    }

    private class Trial(val hold: Boolean, val held: Boolean, val same: Boolean, val words: Int, val states: String)

    private fun trial(to: EditText, hold: Boolean): Trial {
        val before = editor.activeContent
        val trace = SettingsNlpTrace().apply { start() }
        val busy = if (hold) Hold() else null
        var same: Boolean
        try {
            f.moveTo(to)
            same = editor.activeContent == before
        } finally {
            busy?.release()
        }
        val words = try {
            f.words("no suggestions after the move")
        } catch (_: IllegalStateException) {
            0
        }
        return Trial(hold, busy?.held == true, same, words, trace.finish())
    }

    /**
     * Every `Dispatchers.Default` thread, waiting until [release]. [held] says a task sent to it after the hold began
     * ran only once it was let go.
     */
    private class Hold {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val gate = CountDownLatch(1)
        private val probe = CountDownLatch(1)
        @Volatile private var released = false
        @Volatile private var early = false
        var held = false
            private set

        init {
            val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
            val started = CountDownLatch(threads)
            repeat(threads) { scope.launch { started.countDown(); gate.await() } }
            check(started.await(WAIT_MS, TimeUnit.MILLISECONDS)) { "Dispatchers.Default was not held" }
            scope.launch { early = !released; probe.countDown() }
        }

        fun release() {
            released = true
            gate.countDown()
            held = probe.await(WAIT_MS, TimeUnit.MILLISECONDS) && !early
            scope.cancel()
        }
    }

    private companion object {
        /** Fixture text, never reported: a word being typed at its end, so the strip has words to show. */
        const val TEXT = "hello wor"
        const val TRIALS = 12
        const val WAIT_MS = 2000L
    }
}
