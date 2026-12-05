package com.jtn0123.audiowhisper.settingsui

import dev.patrickgold.florisboard.app.FlorisPreferenceModelImpl
import dev.patrickgold.florisboard.app.SettingsStoreBridge
import dev.patrickgold.jetpref.datastore.runtime.DataStoreWriter
import dev.patrickgold.jetpref.datastore.runtime.LoadStrategy
import dev.patrickgold.jetpref.datastore.runtime.PersistStrategy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.*

/**
 * A settings screen's writes outlive the screen. Plans queued behind a write still running land when
 * the screen that queued them is destroyed, and a recreated screen's plans land after the old ones.
 */
class SettingsWritesTest {
    /** Holds the first write once armed, so plans queue behind it. */
    private class HeldWriter : DataStoreWriter {
        @Volatile var armed = false
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val writes = CopyOnWriteArrayList<String>()
        override suspend fun write(content: String) {
            if (armed && entered.complete(Unit)) release.await()
            writes += content
        }
    }

    private fun write(key: String, raw: String) = listOf("write", key, raw)

    @Test fun plansQueuedWhenTheirScreenIsDestroyedStillLandInOrder() {
        val executor = Executors.newSingleThreadExecutor()
        val main = executor.asCoroutineDispatcher()
        try { runBlocking(main) {
            val model = FlorisPreferenceModelImpl()
            val writer = HeldWriter()
            SettingsStoreBridge.store(model).init(LoadStrategy.Disabled, PersistStrategy.UseWriter(writer)).getOrThrow()
            val delay = model.keyboard.longPressDelay
            val numberRow = model.keyboard.numberRow
            val history = model.clipboard.historyEnabled
            history.set(!history.default).getOrThrow() // not the default, so the reset has something to write

            val process = CoroutineScope(SupervisorJob() + main)
            val queue = SettingsWriteQueue(process)
            val gone = CoroutineScope(Job() + main)
            var goneTold = 0
            val old = SettingsWrites(gone, model, { goneTold++ }, queue)
            writer.armed = true
            old.enqueue(listOf(write(delay.key, "401")))
            old.enqueue(listOf(write(delay.key, "402"), write(numberRow.key, "${!numberRow.default}")))
            old.enqueue(listOf(listOf("reset", history.key), write(delay.key, "403")))
            assertNotNull(withTimeoutOrNull(5_000) { writer.entered.await() }, "the first write reached the writer")
            assertEquals(3, old.pending, "two plans wait behind the held write")

            gone.cancel() // the activity is destroyed
            val recreated = CoroutineScope(Job() + main)
            val told = CompletableDeferred<Unit>()
            val new = SettingsWrites(recreated, model, { told.complete(Unit) }, queue)
            new.enqueue(listOf(write(delay.key, "404")))
            assertEquals(4, new.pending, "one queue for the process")
            writer.release.complete(Unit)

            assertNotNull(withTimeoutOrNull(5_000) { told.await() }, "the recreated screen is told every plan landed")
            assertEquals(0, queue.pending)
            val delays = writer.writes.mapNotNull { Regex("${delay.key};(-?\\d+)").find(it)?.groupValues?.get(1)?.toInt() }
            assertEquals(listOf(401, 402, 403, 404), delays.filterIndexed { i, v -> i == 0 || delays[i - 1] != v },
                "every plan landed, in the order queued")
            assertEquals(404, delay.get())
            assertEquals(!numberRow.default, numberRow.get())
            assertEquals(history.default, history.get())
            assertEquals(0, goneTold, "a destroyed screen is not told")
            recreated.cancel()
            process.cancel()
        } } finally {
            main.close()
        }
    }
}
