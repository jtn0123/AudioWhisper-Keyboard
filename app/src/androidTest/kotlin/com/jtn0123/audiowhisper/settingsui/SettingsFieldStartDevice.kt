package com.jtn0123.audiowhisper.settingsui

import android.os.SystemClock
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

/**
 * A field's first suggestions survive the field's own start (docs/settings-device-runs.md). Starting a field tells the
 * NLP session that the field changed, which drops every suggestion request in flight. Told after the field's content
 * was published, it dropped the request that content had just begun on another thread, whenever that thread got
 * there first, and nothing asked again: the strip showed its actions, not the field's suggestions.
 *
 * Here the main thread is held at the content's publish until that request has begun, as a busy main thread would
 * be, and the step then waits for that request's answer, or a later request's (E94, docs/field-start-reference.md).
 * The generation the request must come after is read before the field's input starts: the keyboard's own collector
 * is told of the content before this step's, so by the publish its request may have begun, or been answered. The
 * field event at input start moves the generation too, but begins no request and leaves no candidates, so the hold
 * counts only a later generation that is pending, or answered with candidates. The keyboard's collector can also ask
 * late, after the view's start has read the field, then ask again when told of the publish, which drops the first
 * request for an equal second (E112): not the loss this step looks for, a request dropped with nothing asked again,
 * which leaves the strip without candidates. The receipt holds booleans, counts, the hold's length and how many times
 * the generation moved before the request; a failure names the session's states from the reference on, from
 * [SettingsNlpTrace].
 */
internal class SettingsFieldStartDevice(
    private val h: SettingsHarness,
    private val stage: (String) -> Unit,
    private val show: () -> Unit,
    private val hide: () -> Unit,
) {
    private val prefs by FlorisPreferenceStore
    private val editor by h.instrumentation.targetContext.editorInstance()

    fun run(result: JSONObject) {
        stage("keyboard:field-start")
        val suggestions = prefs.suggestion.enabled.get()
        val strip = prefs.smartbar.enabled.get()
        setPrefs(suggestions = true, strip = true)
        val hold = Hold()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            // The theme screen, for its preview field: this step comes first in the walk.
            h.launch("settings/theme")
            h.waitFor("the preview field is absent") { h.find("Try out your setup") != null }
            scope.launch { editor.publishedFlow.collect { hold.published(it.second) } }
            hold.before = generation()
            val trace = SettingsNlpTrace().apply { start() }
            hold.armed = true
            val (answeredAt, count) = traced(trace) {
                show()
                h.waitFor("the field's content was not published") { hold.done }
                expect(hold.begun, "no suggestion request began while the field's content was held (${hold.heldMs} ms)")
                var answer: Pair<ULong, Int>? = null
                h.waitFor("the field's first request was never answered (${hold.heldMs} ms, step ${hold.steps()})") {
                    answer = answer()?.takeIf { it.first >= hold.generation.toULong() }
                    answer != null
                }
                checkNotNull(answer)
            }
            hide()
            result.put("field_start", JSONObject().put("held_ms", hold.heldMs).put("answered", true)
                .put("candidates", count).put("answered_when_held", hold.answeredFirst).put("steps", hold.steps())
                .put("later", answeredAt != hold.generation.toULong()))
        } finally {
            scope.cancel()
            setPrefs(suggestions, strip)
        }
    }

    private fun setPrefs(suggestions: Boolean, strip: Boolean) = runBlocking {
        prefs.suggestion.enabled.set(suggestions).getOrThrow()
        prefs.smartbar.enabled.set(strip).getOrThrow()
    }

    /** Runs [block]; if it fails, the failure names the session's states since the reference, from [trace]. */
    private fun <T> traced(trace: SettingsNlpTrace, block: () -> T): T {
        try {
            return block().also { trace.finish() }
        } catch (error: IllegalStateException) {
            h.lastStep = "${h.lastStep} (session ${trace.finish()})"
            throw IllegalStateException(h.lastStep, error)
        }
    }

    /** Fails with [step], naming it as the last step: a check sets none of its own. */
    private fun expect(condition: Boolean, step: String) {
        h.lastStep = step
        check(condition) { step }
    }

    private fun generation() = NlpState.call(NlpOp.SNAPSHOT)[NlpSnapshot.GENERATION]

    /**
     * The session's generation and how many candidates the strip shows for it, once its request is answered and the
     * strip shows them, else null. A request dropped with nothing asked since leaves a generation with none.
     */
    private fun answer(): Pair<ULong, Int>? {
        val snapshot = NlpState.call(NlpOp.SNAPSHOT)
        val generation = snapshot[NlpSnapshot.GENERATION]
        val count = snapshot[NlpSnapshot.COUNT].toInt()
        val shown = count > 0 && snapshot[NlpSnapshot.EXPANDED] == "0" && !pending(generation)
        return if (shown) generation.toULong() to count else null
    }

    /** Whether the request of [generation] has begun and is not yet answered. */
    private fun pending(generation: String) =
        NlpState.call(NlpOp.READY, generation, Long.MAX_VALUE.toString())[0] == WireFlag.TRUE

    /**
     * Holds the main thread, at the first content published once [armed], until a suggestion request past [before]
     * has begun: pending, or already answered with candidates.
     */
    private inner class Hold {
        @Volatile var armed = false
        @Volatile var before = ""
        @Volatile var done = false
        @Volatile var begun = false
        @Volatile var answeredFirst = false
        @Volatile var generation = ""
        @Volatile var heldMs = 0L

        fun published(content: EditorContent) {
            // The start of input publishes no content first; the field's own comes with its view.
            if (!armed || content == EditorContent.Unspecified) return
            armed = false
            val start = SystemClock.uptimeMillis()
            while (!begun && SystemClock.uptimeMillis() - start < HOLD_LIMIT_MS) {
                val now = generation()
                answeredFirst = now != before && answer()?.first == now.toULong()
                begun = now != before && (pending(now) || answeredFirst)
                if (begun) generation = now else SystemClock.sleep(1)
            }
            heldMs = SystemClock.uptimeMillis() - start
            done = true
        }

        /** How many times the generation moved from [before] to the request held for: 0 when none began. */
        fun steps(): Long = if (begun) (generation.toULong() - before.toULong()).toLong() else 0
    }

    private companion object { const val HOLD_LIMIT_MS = 2000L }
}
