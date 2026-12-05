package dev.patrickgold.florisboard.ime.keyboard

import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import dev.patrickgold.florisboard.lib.ext.ExtensionJsonConfig
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * E73 part 1: the keyboard's layouts reach it as soon as the extensions are read, parsed on the
 * keyboard manager's own threads. The host has no main thread to post to, so a path through one
 * could not deliver them here at all.
 */
class KeyboardResourcesTest {
    private val bundled = File("src/main/assets/ime/keyboard").listFiles()!!.sorted().map { dir ->
        ExtensionJsonConfig.decodeFromString(KeyboardExtension.serializer(), File(dir, "extension.json").readText())
    }
    /** The scope's one thread. (Its name is no test: coroutine debugging appends to it.) */
    private val managerThread = AtomicReference<Thread>()
    private val threads = Executors.newSingleThreadExecutor { Thread(it, "keyboard-manager").also(managerThread::set) }
    private val scope = CoroutineScope(threads.asCoroutineDispatcher() + SupervisorJob())
    private val source = MutableStateFlow<List<KeyboardExtension>?>(null)
    private val parsedOn = CopyOnWriteArrayList<Thread>()
    private val current = parsedOffMain(source.onEach { if (it != null) parsedOn += Thread.currentThread() }, scope)

    @AfterTest fun stop() {
        scope.cancel()
        threads.shutdownNow()
    }

    /** Whatever the scope's thread had queued has run. */
    private fun settled() = threads.submit { }.get()

    private fun next(): KeyboardResources = runBlocking { withTimeout(5_000) { current.first { it != null }!! } }

    @Test fun untilTheExtensionsAreReadTheKeyboardHasNothing() {
        settled()
        assertNull(current.value)
    }

    @Test fun theLayoutsArriveOnTheKeyboardManagersThread() {
        source.value = bundled
        val parsed = next()
        assertEquals(listOf(managerThread.get()), parsedOn)
        val characters = assertNotNull(parsed.layouts[LayoutType.CHARACTERS])
        assertTrue(ExtensionComponentName("org.florisboard.layouts", "qwerty") in characters, "no qwerty")
        assertTrue(parsed.popupMappings.isNotEmpty(), "no popup mappings")
    }

    @Test fun aNewIndexReplacesTheLast() {
        source.value = bundled.filter { it.meta.id == "org.florisboard.layouts" }
        val first = next()
        assertTrue(first.composers.isEmpty())
        source.value = bundled
        val whole = runBlocking { withTimeout(5_000) { current.first { it !== first && it != null }!! } }
        assertEquals(2, whole.composers.size)
        assertEquals(first.layouts, whole.layouts)
    }

    /** Every component of every extension, under its extension's id and its own. */
    @Test fun everyComponentIsKeptByName() {
        val parsed = KeyboardResources.of(bundled)
        for (extension in bundled) {
            val id = extension.meta.id
            for ((type, layouts) in extension.layouts) for (layout in layouts) {
                assertEquals(layout, parsed.layouts[LayoutType.entries.first { it.id == type }]?.get(ExtensionComponentName(id, layout.id)))
            }
            for (c in extension.composers) assertEquals(c, parsed.composers[ExtensionComponentName(id, c.id)])
            for (c in extension.currencySets) assertEquals(c, parsed.currencySets[ExtensionComponentName(id, c.id)])
            for (c in extension.popupMappings) assertEquals(c, parsed.popupMappings[ExtensionComponentName(id, c.id)])
            for (c in extension.punctuationRules) assertEquals(c, parsed.punctuationRules[ExtensionComponentName(id, c.id)])
        }
        assertEquals(bundled.sumOf { it.subtypePresets.size }, parsed.subtypePresets.size)
        assertEquals(bundled.flatMap { it.subtypePresets }.toSet(), parsed.subtypePresets.toSet())
    }
}
