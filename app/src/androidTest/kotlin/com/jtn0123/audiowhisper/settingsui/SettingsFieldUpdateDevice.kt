package com.jtn0123.audiowhisper.settingsui

import android.app.Dialog
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.jtn0123.audiowhisper.rust.NlpOp
import com.jtn0123.audiowhisper.rust.NlpSnapshot
import com.jtn0123.audiowhisper.rust.WireFlag
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.editorInstance
import dev.patrickgold.florisboard.ime.editor.EditorContent
import dev.patrickgold.florisboard.ime.nlp.NlpState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
    private val context = h.instrumentation.targetContext
    private val prefs by FlorisPreferenceStore
    private val editor by context.editorInstance()
    private val imm = checkNotNull(context.getSystemService(InputMethodManager::class.java))
    private lateinit var field: EditText
    private var dialog: Dialog? = null
    private val watch = Watch()

    fun run(result: JSONObject) {
        stage("keyboard:field-update")
        val suggestions = prefs.suggestion.enabled.get()
        val strip = prefs.smartbar.enabled.get()
        setPrefs(suggestions = true, strip = true)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            scope.launch { editor.activeContentFlow.collect(watch::published) }
            open()
            val first = generation()
            select(3)
            h.waitFor("the first update's request never finished", 5000) {
                val now = generation()
                now != first && !pending(now)
            }
            watch.before = generation()
            watch.armed = true
            select(TEXT.length)
            expect(watch.heldAt == UPDATE && watch.begun, "no suggestion request began at the second update")
            watch.events.clear()
            show()
            expect(VIEW !in watch.events, "the keyboard's start published new content, so the update's went untested")
            val words = words("the field's suggestions were dropped when the keyboard showed")
            hide()
            watch.events.clear()
            select(3)
            expect(UPDATE !in watch.events, "an update published content while the keyboard was hidden")
            show()
            val again = words("no suggestions when the keyboard showed again in the same field")
            result.put("field_update", JSONObject().put("held_ms", watch.heldMs).put("view_published", false)
                .put("candidates", words).put("hidden_update_published", false).put("reshow_candidates", again))
        } finally {
            scope.cancel()
            close()
            setPrefs(suggestions, strip)
        }
    }

    /** A field with the cursor at its end, focused in a dialog that keeps the keyboard hidden, input started. */
    private fun open() {
        h.main {
            val activity = checkNotNull(h.activity)
            field = EditText(activity).apply { id = View.generateViewId(); setText(TEXT); setSelection(TEXT.length) }
            dialog = Dialog(activity).apply {
                setContentView(field)
                window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                show()
            }
        }
        h.waitFor("the update field never had window focus") { field.hasWindowFocus() }
        h.main { field.requestFocus() }
        // As SettingsHarness.awaitIme: a keyboard bound under 3 s ago serves no field until input starts again.
        var nudged = SystemClock.uptimeMillis()
        var seen = ""
        try {
            h.waitFor("input never started for the update field") {
                var started = false
                h.main {
                    val ime = h.ime()
                    if (ime == null && SystemClock.uptimeMillis() - nudged >= 3500) {
                        nudged = SystemClock.uptimeMillis()
                        imm.restartInput(field)
                    }
                    val ours = ime?.currentInputEditorInfo?.fieldId == field.id
                    seen = "service=${ime != null} started=${ime?.currentInputStarted} " +
                        "shown=${ime?.isInputViewShown} ours=$ours focused=${field.isFocused} " +
                        "window=${field.hasWindowFocus()}"
                    started = ime != null && ime.currentInputStarted && !ime.isInputViewShown && ours
                }
                started
            }
        } catch (error: IllegalStateException) {
            h.lastStep = "${h.lastStep} ($seen)"
            throw IllegalStateException(h.lastStep, error)
        }
        h.instrumentation.waitForIdleSync()
    }

    /** A check whose failure the receipt names: it reports the harness's last step, not the message. */
    private fun expect(condition: Boolean, step: String) {
        h.lastStep = step
        check(condition) { step }
    }

    private fun select(at: Int) {
        h.main { field.setSelection(at) }
        h.instrumentation.waitForIdleSync()
    }

    private fun show() {
        h.main { imm.showSoftInput(field, 0) }
        h.waitFor("the keyboard did not show for the update field") { shown() }
        h.instrumentation.waitForIdleSync()
    }

    private fun hide() {
        h.main { imm.hideSoftInputFromWindow(field.windowToken, 0) }
        h.waitFor("the keyboard did not hide from the update field") { !shown() }
        h.instrumentation.waitForIdleSync()
    }

    private fun shown(): Boolean {
        var shown = false
        h.main { shown = h.ime()?.isInputViewShown == true }
        return shown
    }

    private fun close() {
        h.main { dialog?.dismiss(); dialog = null }
        h.instrumentation.waitForIdleSync()
    }

    private fun setPrefs(suggestions: Boolean, strip: Boolean) = runBlocking {
        prefs.suggestion.enabled.set(suggestions).getOrThrow()
        prefs.smartbar.enabled.set(strip).getOrThrow()
    }

    /** Waits until the strip shows the answer to the session's current request, and returns its candidate count. */
    private fun words(stage: String): Int {
        var count = 0
        h.waitFor(stage, 5000) {
            val snapshot = NlpState.call(NlpOp.SNAPSHOT)
            val answered = !pending(snapshot[NlpSnapshot.GENERATION]) && snapshot[NlpSnapshot.EXPANDED] == "0"
            count = if (answered) snapshot[NlpSnapshot.COUNT].toInt() else 0
            count > 0
        }
        return count
    }

    private fun generation() = NlpState.call(NlpOp.SNAPSHOT)[NlpSnapshot.GENERATION]

    private fun pending(generation: String) =
        NlpState.call(NlpOp.READY, generation, Long.MAX_VALUE.toString())[0] == WireFlag.TRUE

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
                begun = generation() != before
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
