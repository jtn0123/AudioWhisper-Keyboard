package com.jtn0123.audiowhisper.settingsui

import dev.patrickgold.florisboard.app.FlorisPreferenceModel
import dev.patrickgold.florisboard.ime.media.emoji.EmojiHistoryHelper
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/** Runs the settings screens' write plans one at a time, in the order queued, in [scope]: a plan
 * still waiting when the screen that queued it is destroyed lands all the same. */
internal class SettingsWriteQueue(scope: CoroutineScope) {
    private val plans = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val screens = CopyOnWriteArrayList<() -> Unit>()
    /** Plans queued and not yet landed, from every screen. */
    var pending = 0
        private set
    init {
        scope.launch {
            for (plan in plans) {
                plan()
                pending--
                if (pending == 0) for (drained in screens) drained()
            }
        }
    }
    /** Calls [drained] each time the last queued plan lands, until [screen] ends. */
    fun attach(screen: CoroutineScope, drained: () -> Unit) {
        screens += drained
        screen.coroutineContext.job.invokeOnCompletion { screens -= drained }
    }
    fun enqueue(plan: suspend () -> Unit) {
        pending++
        plans.trySend(plan).getOrThrow()
    }
    /** Runs [block] as one plan: after every plan queued before it, and before every plan queued after. Returns what
     * it returned, or throws what it threw, and the queue runs on either way. */
    suspend fun <T> exclusive(block: suspend () -> T): T {
        val result = CompletableDeferred<T>()
        enqueue { result.completeWith(runCatching { block() }) }
        return result.await()
    }
}

/** One screen's writes: Rust's `write`, `reset` and `deleteEmojiHistory` effects, applied to [prefs]
 * through the process's [queue]. [persisted] is called each time every queued plan has landed. */
internal class SettingsWrites(private val screen: CoroutineScope, private val prefs: FlorisPreferenceModel, persisted: () -> Unit,
    private val queue: SettingsWriteQueue = settingsWrites) {
    init { queue.attach(screen, persisted) }
    val pending get() = queue.pending
    fun enqueue(effects: List<List<String>>) {
        if (effects.isNotEmpty()) queue.enqueue { apply(effects) }
    }
    private suspend fun apply(plan: List<List<String>>) {
        for (effect in plan) {
            if (effect[0] == "deleteEmojiHistory") {
                if (effect[1] == "pinned") EmojiHistoryHelper.deletePinned(prefs) else EmojiHistoryHelper.deleteHistory(prefs)
                continue
            }
            val pref = prefs.declaredPreferenceEntries.values.single { it.key == effect[1] }
            if (effect[0] == "reset") pref.reset().getOrThrow() else write(pref, effect[2])
        }
    }
    private suspend fun <T : Any> write(pref: PreferenceData<T>, value: String) {
        pref.set(requireNotNull(pref.serializer.deserialize(value))).getOrThrow()
    }
}

/** The process's queue: one per process, so a recreated screen's plans land after the old screen's. */
internal val settingsWrites by lazy { SettingsWriteQueue(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
