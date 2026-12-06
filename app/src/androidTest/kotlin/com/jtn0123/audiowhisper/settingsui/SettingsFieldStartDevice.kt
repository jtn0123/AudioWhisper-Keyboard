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
 * be, and the step then waits for the same request's answer. The receipt holds booleans, counts and the hold's
 * length only.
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
            hold.armed = true
            show()
            h.waitFor("the field's content was not published") { hold.done }
            check(hold.begun) { "no suggestion request began while the field's content was held" }
            var count = 0
            h.waitFor("the field's first request was never answered") {
                count = answered(hold.generation)
                count > 0
            }
            hide()
            result.put("field_start", JSONObject().put("held_ms", hold.heldMs).put("answered", true)
                .put("candidates", count))
        } finally {
            scope.cancel()
            setPrefs(suggestions, strip)
        }
    }

    private fun setPrefs(suggestions: Boolean, strip: Boolean) = runBlocking {
        prefs.suggestion.enabled.set(suggestions).getOrThrow()
        prefs.smartbar.enabled.set(strip).getOrThrow()
    }

    /**
     * How many candidates the session shows for the request of [generation], once it was answered and the strip shows
     * them, else 0. A request dropped since moved the session to a later generation, so it never counts.
     */
    private fun answered(generation: String): Int {
        val snapshot = NlpState.call(NlpOp.SNAPSHOT)
        val same = snapshot[NlpSnapshot.GENERATION] == generation && !pending(generation)
        return if (same && snapshot[NlpSnapshot.EXPANDED] == "0") snapshot[NlpSnapshot.COUNT].toInt() else 0
    }

    /** Whether the request of [generation] has begun and is not yet answered. */
    private fun pending(generation: String) =
        NlpState.call(NlpOp.READY, generation, Long.MAX_VALUE.toString())[0] == WireFlag.TRUE

    /** Holds the main thread, at the first content published once [armed], until a suggestion request begins. */
    private inner class Hold {
        @Volatile var armed = false
        @Volatile var done = false
        @Volatile var begun = false
        @Volatile var generation = ""
        @Volatile var heldMs = 0L

        fun published(content: EditorContent) {
            // The start of input publishes no content first; the field's own comes with its view.
            if (!armed || content == EditorContent.Unspecified) return
            armed = false
            val start = SystemClock.uptimeMillis()
            val before = NlpState.call(NlpOp.SNAPSHOT)[NlpSnapshot.GENERATION]
            while (!begun && SystemClock.uptimeMillis() - start < HOLD_LIMIT_MS) {
                val now = NlpState.call(NlpOp.SNAPSHOT)[NlpSnapshot.GENERATION]
                begun = now != before && pending(now)
                if (begun) generation = now else SystemClock.sleep(1)
            }
            heldMs = SystemClock.uptimeMillis() - start
            done = true
        }
    }

    private companion object { const val HOLD_LIMIT_MS = 2000L }
}
