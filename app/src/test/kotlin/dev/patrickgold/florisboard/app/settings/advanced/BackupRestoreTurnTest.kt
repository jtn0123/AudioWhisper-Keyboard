package dev.patrickgold.florisboard.app.settings.advanced

import com.jtn0123.audiowhisper.rust.SettingsUiDone
import com.jtn0123.audiowhisper.rust.SettingsUiJob
import com.jtn0123.audiowhisper.rust.SettingsUiJobResult
import com.jtn0123.audiowhisper.settingsui.SettingsWriteQueue
import com.jtn0123.audiowhisper.settingsui.SettingsWrites
import dev.patrickgold.florisboard.app.FlorisPreferenceModelImpl
import dev.patrickgold.florisboard.app.SettingsStoreBridge
import dev.patrickgold.jetpref.datastore.runtime.DataStoreWriter
import dev.patrickgold.jetpref.datastore.runtime.LoadStrategy
import dev.patrickgold.jetpref.datastore.runtime.PersistStrategy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.*

/**
 * A restore runs off the main thread, in its turn among the settings writes: the writes queued before it land first,
 * and those queued after wait for it. One that stops part-way says how many steps ran, and the writes go on. A backup
 * copies the store in its turn the same way, so it never reads one plan half-written, then packs off the main thread.
 */
class BackupRestoreTurnTest {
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

    private fun thread(name: String): ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { Thread(it, name) }.asCoroutineDispatcher()

    /** Runs [test] on a thread named main, with the production model writing to a [HeldWriter]. */
    private fun onMain(test: suspend CoroutineScope.(FlorisPreferenceModelImpl, HeldWriter, SettingsWriteQueue, SettingsWrites,
        ExecutorCoroutineDispatcher) -> Unit) {
        val main = thread("main")
        val io = thread("io")
        try { runBlocking(main) {
            val model = FlorisPreferenceModelImpl()
            val writer = HeldWriter()
            SettingsStoreBridge.store(model).init(LoadStrategy.Disabled, PersistStrategy.UseWriter(writer)).getOrThrow()
            val process = CoroutineScope(SupervisorJob() + main)
            val screen = CoroutineScope(Job() + main)
            val queue = SettingsWriteQueue(process)
            try {
                test(model, writer, queue, SettingsWrites(screen, model, {}, queue), io)
            } finally {
                // A preference write cannot be cancelled, so a failed test must still let a held one land.
                writer.release.complete(Unit)
                screen.cancel()
                process.cancel()
            }
        } } finally {
            main.close()
            io.close()
        }
    }

    @Test fun aRestoreRunsOffTheMainThreadInItsTurnAmongTheWrites() = onMain { model, writer, queue, writes, io ->
        val delay = model.keyboard.longPressDelay
        val numberRow = model.keyboard.numberRow
        writer.armed = true
        writes.enqueue(listOf(listOf("write", delay.key, "401")))
        assertNotNull(withTimeoutOrNull(5_000) { writer.entered.await() }, "the first write reached the writer")

        var ranOn = ""
        var landedBefore = false
        // Started at once, as the file work's Main.immediate scope starts it: it queues before the next write.
        val restored = async(start = CoroutineStart.UNDISPATCHED) {
            BackupFiles.restore(queue, io) { step ->
                ranOn = Thread.currentThread().name.substringBefore(" @") // the debug agent appends the coroutine
                landedBefore = writer.writes.any { "${delay.key};401" in it }
                numberRow.set(!numberRow.default).getOrThrow() // the store's own write, as an import makes
                step()
            }
        }
        writes.enqueue(listOf(listOf("write", delay.key, "402")))
        assertEquals("", ranOn, "the restore waits for the write queued before it")
        assertEquals(3, queue.pending, "the restore is one plan among the writes")
        writer.release.complete(Unit)

        val report = assertNotNull(withTimeoutOrNull(5_000) { restored.await() }, "the restore ended")
        assertEquals(SettingsUiJob.RESTORE_APPLY, report[SettingsUiDone.JOB])
        assertEquals(SettingsUiJobResult.OK, report[SettingsUiDone.RESULT])
        assertEquals("io", ranOn, "the restore's file work is off the main thread")
        assertTrue(landedBefore, "the write queued before the restore landed first")
        assertNotNull(withTimeoutOrNull(5_000) { while (queue.pending > 0) kotlinx.coroutines.yield() })
        val states = writer.writes.map { w -> Regex("${delay.key};(-?\\d+)").find(w)?.groupValues?.get(1) to (numberRow.key in w) }
        assertEquals(listOf("401" to false, "401" to true, "402" to true), states.filterIndexed { i, v -> i == 0 || states[i - 1] != v },
            "the write queued after the restore waited for it")
        assertEquals(402, delay.get())
        assertEquals(!numberRow.default, numberRow.get())
    }

    @Test fun aRestoreThatStopsSaysHowManyStepsRanAndTheWritesGoOn() = onMain { model, writer, queue, writes, io ->
        val delay = model.keyboard.longPressDelay
        val report = assertNotNull(withTimeoutOrNull(5_000) {
            BackupFiles.restore(queue, io) { step ->
                step()
                step()
                throw IOException("a clipboard file went missing")
            }
        }, "a restore that throws still reports")
        assertEquals(SettingsUiJobResult.FAILED, report[SettingsUiDone.RESULT])
        assertEquals("2", report[SettingsUiDone.STEPS], "the steps that ran before it stopped")

        writes.enqueue(listOf(listOf("write", delay.key, "405")))
        assertNotNull(withTimeoutOrNull(5_000) { while (queue.pending > 0) kotlinx.coroutines.yield() }, "the queue runs on")
        assertTrue(writer.writes.any { "${delay.key};405" in it }, "a write queued after the failed restore lands")
    }

    @Test fun aBackupCopiesTheStoreInItsTurnAndPacksOffTheMainThread() = onMain { model, writer, queue, writes, io ->
        val delay = model.keyboard.longPressDelay
        val numberRow = model.keyboard.numberRow
        writer.armed = true
        // One plan of two writes, held at its first: a backup between them would read it half-written.
        writes.enqueue(listOf(listOf("write", delay.key, "401"), listOf("write", numberRow.key, "${!numberRow.default}")))
        assertNotNull(withTimeoutOrNull(5_000) { writer.entered.await() }, "the plan's first write reached the writer")

        var copied: Pair<Int, Boolean>? = null
        val ranOn = mutableListOf<String>()
        val made = async(start = CoroutineStart.UNDISPATCHED) {
            BackupFiles.backup(queue, io, copy = {
                ranOn += Thread.currentThread().name.substringBefore(" @")
                copied = delay.get() to numberRow.get()
            }) {
                ranOn += Thread.currentThread().name.substringBefore(" @")
                File("backup.zip")
            }
        }
        writes.enqueue(listOf(listOf("write", delay.key, "402")))
        assertNull(copied, "the backup waits for the plan queued before it")
        assertEquals(3, queue.pending, "the backup's copy is one plan among the writes")
        writer.release.complete(Unit)

        val report = assertNotNull(withTimeoutOrNull(5_000) { made.await() }, "the backup ended")
        assertEquals(SettingsUiJob.BACKUP_PREPARE, report[SettingsUiDone.JOB])
        assertEquals(SettingsUiJobResult.OK, report[SettingsUiDone.RESULT])
        assertEquals("backup.zip", report[SettingsUiDone.NAME])
        assertEquals(401 to !numberRow.default, copied, "the backup read the whole plan before it, and nothing after")
        assertEquals(listOf("io", "io"), ranOn, "copying and packing are off the main thread")
        assertNotNull(withTimeoutOrNull(5_000) { while (queue.pending > 0) kotlinx.coroutines.yield() })
        assertEquals(402, delay.get(), "the write queued after the backup lands")
    }

    @Test fun aBackupThatFailsSaysSoAndTheWritesGoOn() = onMain { model, writer, queue, writes, io ->
        val delay = model.keyboard.longPressDelay
        var packed = false
        val report = assertNotNull(withTimeoutOrNull(5_000) {
            BackupFiles.backup(queue, io, copy = { throw IOException("a theme folder went missing") }) {
                packed = true
                File("backup.zip")
            }
        }, "a backup that throws still reports")
        assertEquals(SettingsUiJobResult.FAILED, report[SettingsUiDone.RESULT])
        assertEquals("", report[SettingsUiDone.NAME])
        assertFalse(packed, "a copy that failed is not packed")

        writes.enqueue(listOf(listOf("write", delay.key, "406")))
        assertNotNull(withTimeoutOrNull(5_000) { while (queue.pending > 0) kotlinx.coroutines.yield() }, "the queue runs on")
        assertTrue(writer.writes.any { "${delay.key};406" in it }, "a write queued after the failed backup lands")
    }
}
