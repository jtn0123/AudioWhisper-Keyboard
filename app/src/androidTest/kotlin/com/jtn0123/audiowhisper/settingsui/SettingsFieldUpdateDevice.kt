package com.jtn0123.audiowhisper.settingsui

import android.os.SystemClock
import dev.patrickgold.florisboard.editorInstance
import dev.patrickgold.florisboard.ime.editor.EditorContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A field's suggestions survive a selection update that comes before the keyboard shows for it (E92,
 * docs/field-start-selection.md). Input starts when a field takes focus, which can be well before the keyboard
 * shows, and an update in between publishes the field's content, which starts the field's first request. Told
 * at the view's start, the field event dropped that request; and the view's own content, read at the selection
 * input started with, was the same whenever the cursor was back there, so it started none: the strip showed its
 * actions.
 *
 * Here input starts on a field with the keyboard held hidden, the cursor moves away and back, the main thread is
 * held at the second update until its request has begun, and the keyboard then shows: the strip must show words.
 * Then, the keyboard hidden, an update publishes nothing, and showing the keyboard again in the same field brings
 * words. The receipt holds booleans, counts and the hold's length only.
 */
internal class SettingsFieldUpdateDevice(private val h: SettingsHarness, private val stage: (String) -> Unit) {
    private val editor by h.instrumentation.targetContext.editorInstance()
    private val f = SettingsHiddenField(h, "update")
    private val watch = Watch()

    fun run(result: JSONObject) = f.use {
        stage("keyboard:field-update")
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            scope.launch { editor.publishedFlow.collect { watch.published(it.second) } }
            f.open(TEXT)
            val first = f.generation()
            f.select(3)
            f.answeredAfter(first, "the first update's request never finished")
            watch.before = f.generation()
            watch.armed = true
            f.select(TEXT.length)
            f.expect(watch.heldAt == UPDATE && watch.begun, "no suggestion request began at the second update")
            watch.events.clear()
            var trace = SettingsNlpTrace().apply { start() }
            f.show()
            f.expect(VIEW !in watch.events, "the keyboard's start published new content, so the update's went untested")
            val words = traced(trace) { f.words("the field's suggestions were dropped when the keyboard showed") }
            f.hide()
            watch.events.clear()
            f.select(3)
            f.expect(UPDATE !in watch.events, "an update published content while the keyboard was hidden")
            trace = SettingsNlpTrace().apply { start() }
            f.show()
            val again = traced(trace) { f.words("no suggestions when the keyboard showed again in the same field") }
            result.put("field_update", JSONObject().put("held_ms", watch.heldMs).put("view_published", false)
                .put("candidates", words).put("hidden_update_published", false).put("reshow_candidates", again))
        } finally {
            scope.cancel()
        }
    }

    /** Runs [block]; if it fails, the failure names the session's states and the entry points that published. */
    private fun <T> traced(trace: SettingsNlpTrace, block: () -> T): T {
        try {
            return block().also { trace.finish() }
        } catch (error: IllegalStateException) {
            h.lastStep = "${h.lastStep} (session ${trace.finish()}; published ${watch.events.joinToString(",")})"
            throw IllegalStateException(h.lastStep, error)
        }
    }

    /**
     * Records which of the keyboard's entry points published each content, from the main thread's stack (the
     * collector runs inside the publish). Once [armed], holds the main thread at the next content until the session's
     * generation moves past [before], which the step reads with nothing pending: a suggestion request has begun, as
     * it would while a busy main thread went on. The keyboard's own collector is notified before this one, so its
     * request may begin first; a generation read here, at the publish, could already be that request's.
     */
    private inner class Watch {
        val events = CopyOnWriteArrayList<String>()
        @Volatile var armed = false
        @Volatile var before = ""
        @Volatile var begun = false
        @Volatile var heldAt = ""
        @Volatile var heldMs = 0L

        fun published(content: EditorContent) {
            if (content == EditorContent.Unspecified) return
            val held = armed
            if (held) hold()
            val entry = Thread.currentThread().stackTrace.filter { it.className == SERVICE }
                .map { it.methodName }.firstOrNull { it == VIEW || it == UPDATE }
            events.add(entry ?: "other")
            if (held) heldAt = entry ?: "other"
        }

        private fun hold() {
            armed = false
            val start = SystemClock.uptimeMillis()
            while (!begun && SystemClock.uptimeMillis() - start < HOLD_LIMIT_MS) {
                begun = f.generation() != before
                if (!begun) SystemClock.sleep(1)
            }
            heldMs = SystemClock.uptimeMillis() - start
        }
    }

    private companion object {
        /** Fixture text, never reported: a word being typed at its end, so the strip has words to show. */
        const val TEXT = "hello wor"
        const val SERVICE = "dev.patrickgold.florisboard.FlorisImeService"
        const val VIEW = "onStartInputView"
        const val UPDATE = "onUpdateSelection"
        const val HOLD_LIMIT_MS = 2000L
    }
}
