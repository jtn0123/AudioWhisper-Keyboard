package com.jtn0123.audiowhisper.settingsui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.jtn0123.audiowhisper.rust.NlpOp
import dev.patrickgold.florisboard.ime.nlp.NlpState
import dev.patrickgold.florisboard.keyboardManager
import org.json.JSONObject

/**
 * A refresh of the suggestion session's settings that read the field before the keyboard's view started does not
 * drop the request the view's content begins (E96, docs/configure-order.md). NlpManager refreshes the session's
 * settings on its own threads whenever the keyboard's state, the field's attributes or a setting changes, from the
 * field's content as it reads it then, and the session drops its pending request whenever its settings change. So a
 * refresh that read the content before the view started, and reached the session after the view's request began,
 * dropped that request for content already gone, and nothing asked again: the strip showed its actions.
 *
 * Here the keyboard is hidden from a field, so it holds no content, and the step holds the session. A change to the
 * keyboard's state sets off a refresh, which reads the empty content and waits. The keyboard is then asked to show.
 * The view's start sets the field's attributes, whose refresh reads the empty content and waits as well, and then
 * the main thread waits too: it asks the session whether suggestions are on before the view's content is read. The
 * waiting threads are let go in about the order they came, so the refreshes would go first; the step takes the
 * session again and again once it lets go, as a busy device's threads would, so they go in any order. The strip must
 * then show words. [TRIALS] times; the receipt holds counts only.
 */
internal class SettingsConfigureOrderDevice(private val h: SettingsHarness, private val stage: (String) -> Unit) {
    private val keyboard by h.instrumentation.targetContext.keyboardManager()
    private val f = SettingsHiddenField(h, "order")
    private val main = Handler(Looper.getMainLooper())

    fun run(result: JSONObject) = f.use {
        stage("keyboard:configure-order")
        f.open(TEXT)
        val trials = List(TRIALS) { trial() }
        f.close()
        val receipt = JSONObject().put("trials", TRIALS).put("refresh_waited", trials.count { it.refresh })
            .put("view_refresh_waited", trials.count { it.viewRefresh }).put("main_waited", trials.count { it.main })
            .put("words", trials.count { it.words > 0 })
        result.put("configure_order", receipt)
        val sessions = trials.joinToString(" | ") { it.states }
        val mains = trials.joinToString(" | ") { it.mainAt }
        f.expect(trials.all { it.refresh && it.viewRefresh && it.words > 0 },
            "held refreshes left no words: $receipt (sessions $sessions; main waited at $mains)")
    }

    private class Trial(
        val refresh: Boolean, val viewRefresh: Boolean, val main: Boolean, val words: Int, val states: String,
        val mainAt: String,
    )

    private fun trial(): Trial {
        f.show()
        f.words("no suggestions before the step held the session")
        f.hide()
        // The hide's own refresh, from the content the hide cleared, goes first.
        SystemClock.sleep(SETTLE_MS)
        val state = keyboard.activeState
        val trace = SettingsNlpTrace()
        var refresh: Boolean
        var viewRefresh: Boolean
        var mainAt: String
        synchronized(NlpState) {
            main.post { state.isCharHalfWidth = !state.isCharHalfWidth }
            refresh = until { waiting(CONFIGURE) > 0 }
            f.requestShow()
            until { mainWaits() }
            mainAt = if (mainWaits()) frames(Looper.getMainLooper().thread) else ""
            // The view's start set the field's attributes before it asked the session, and their refresh read the
            // content the hidden keyboard had too.
            viewRefresh = until { waiting(CONFIGURE) >= 2 }
            trace.start()
        }
        churn()
        h.main { state.isCharHalfWidth = !state.isCharHalfWidth }
        f.awaitShown()
        val words = try {
            f.words("no suggestions once the session was let go")
        } catch (_: IllegalStateException) {
            0
        }
        val states = trace.finish()
        f.hide()
        return Trial(refresh, viewRefresh, mainAt.isNotEmpty(), words, states, mainAt)
    }

    /** The threads that wait for a lock inside NlpManager's [method]. */
    private fun waiting(method: String) = Thread.getAllStackTraces().count { (thread, stack) ->
        thread.state == Thread.State.BLOCKED && stack.any { it.className == MANAGER && it.methodName == method }
    }

    private fun mainWaits() = Looper.getMainLooper().thread.state == Thread.State.BLOCKED

    /** Takes the session again and again for [CHURN_MS], as a busy device's threads would: waiters go in any order. */
    private fun churn() {
        val end = SystemClock.uptimeMillis() + CHURN_MS
        while (SystemClock.uptimeMillis() < end) NlpState.call(NlpOp.SNAPSHOT)
    }

    /** The app's innermost frames on [thread]'s stack, as code names. */
    private fun frames(thread: Thread) = thread.stackTrace
        .filter { it.className.startsWith("dev.patrickgold") || it.className.startsWith("com.jtn0123") }
        .take(FRAMES).joinToString(">") { "${it.className.substringAfterLast('.')}.${it.methodName}" }

    private fun until(condition: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + WAIT_MS
        while (SystemClock.uptimeMillis() < end) {
            if (condition()) return true
            SystemClock.sleep(1)
        }
        return false
    }

    private companion object {
        /** Fixture text, never reported: a word being typed at its end, so the strip has words to show. */
        const val TEXT = "hello wor"
        const val TRIALS = 20
        const val WAIT_MS = 2000L
        const val SETTLE_MS = 300L
        const val FRAMES = 5
        const val CHURN_MS = 300L
        const val MANAGER = "dev.patrickgold.florisboard.ime.nlp.NlpManager"
        const val CONFIGURE = "configure"
    }
}
