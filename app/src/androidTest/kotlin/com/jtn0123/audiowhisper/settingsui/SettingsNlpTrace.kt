package com.jtn0123.audiowhisper.settingsui

import android.os.SystemClock
import com.jtn0123.audiowhisper.rust.NlpOp
import com.jtn0123.audiowhisper.rust.NlpSnapshot
import com.jtn0123.audiowhisper.rust.WireFlag
import dev.patrickgold.florisboard.ime.nlp.NlpState

/**
 * The suggestion session's states, polled every millisecond from its own thread until [finish]: each change as the
 * generation's step since the first poll, `p` while that generation's request is pending, and the count the strip
 * shows. So `1p:0 1:3` is a request begun and answered with three words, and `1p:0 2:0` one dropped by whatever moved
 * the generation on. It stops by itself after [LIMIT_MS], should a failed step never finish it. Counts and steps
 * only, never a word.
 */
internal class SettingsNlpTrace : Thread("settings-nlp-trace") {
    @Volatile private var running = true
    private val states = StringBuilder()

    init {
        isDaemon = true
    }

    override fun run() {
        var base: ULong? = null
        var last = ""
        val end = SystemClock.uptimeMillis() + LIMIT_MS
        while (running && SystemClock.uptimeMillis() < end) {
            val snapshot = NlpState.call(NlpOp.SNAPSHOT)
            val generation = snapshot[NlpSnapshot.GENERATION]
            val step = generation.toULong() - (base ?: generation.toULong().also { base = it })
            val pending = NlpState.call(NlpOp.READY, generation, Long.MAX_VALUE.toString())[0] == WireFlag.TRUE
            val state = "$step${if (pending) "p" else ""}:${snapshot[NlpSnapshot.COUNT]}"
            if (state != last) synchronized(states) { states.append(state).append(' ') }
            last = state
            SystemClock.sleep(1)
        }
    }

    /** Stops polling and returns the states seen. */
    fun finish(): String {
        running = false
        join(1000)
        return synchronized(states) { states.toString().trim() }
    }

    private companion object { const val LIMIT_MS = 20_000L }
}
