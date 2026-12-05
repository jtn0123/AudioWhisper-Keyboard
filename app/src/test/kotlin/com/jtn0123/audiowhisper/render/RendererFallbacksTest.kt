package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * E73: a keyboard made before the platform's whole answer is known draws with the faces of the
 * scripts it needs now and is given the rest when it comes; it then draws as one made with them.
 * Nothing waits for more than it needs, and nothing waits forever.
 */
class RendererFallbacksTest {
    private val roboto = File("../fastlane/staging/fonts/Roboto-Light.ttf").absolutePath
    private val arabic = File("../lib/rust/crates/render/tests/fixtures/noto-naskh-arabic-ui-subset.ttf").absolutePath
    private val first = RendererFonts(arrayOf(roboto), emptyArray(), IntArray(0), emptyArray())
    private val whole = RendererFonts(arrayOf(roboto), arrayOf(arabic), intArrayOf(0), arrayOf("Arab"))
    private val threads = Executors.newCachedThreadPool()

    @AfterTest fun stop() {
        threads.shutdownNow()
    }

    /** The extract view's action button labelled with a word in Arabic script, drawn. */
    private fun KeyboardRenderer.drawn(): IntArray {
        theme("""{"${'$'}schema":"https://schemas.florisboard.org/snygg/v2/stylesheet",
            "extracted-landscape-input-action":{"background":"#ffffff","foreground":"#000000","font-size":"24sp"}}""",
            emptyArray(), intArrayOf(), floatArrayOf(2f, 1f, 1f))
        chrome(floatArrayOf(400f, 120f, 2f, 1f, 0f), arrayOf("العربية"))
        return pixels()
    }

    private fun RendererFonts.give(renderer: KeyboardRenderer) =
        renderer.fallbacks(fallbackPaths, fallbackFaces, fallbackScripts)

    /** What may wait for an answer, waited for at most 5 s: a wait that never ends fails. */
    private fun <T> within(block: () -> T): T = threads.submit<T>(block).get(5, TimeUnit.SECONDS)

    @Test fun aRendererGivenTheRestDrawsAsOneMadeWithIt() {
        val expected = whole.renderer().use { it.drawn() }
        first.renderer().use { renderer ->
            assertFalse(expected.contentEquals(renderer.drawn()), "without the Arabic face it drew the same")
            whole.give(renderer)
            assertContentEquals(expected, renderer.pixels())
            assertContentEquals(expected, renderer.drawn())
        }
    }

    /** The rest comes from the thread that asked the platform, which may find a renderer closed. */
    @Test fun aClosedRendererIgnoresTheRest() {
        val renderer = first.renderer()
        renderer.close()
        whole.give(renderer)
    }

    @Test fun aRendererWaitsOnlyForTheFirstAnswer() {
        val answer = FontAnswer { error("asked twice") }
        assertTrue(answer.claim())
        val made = threads.submit<KeyboardRenderer> { answer.renderer() }
        assertFailsWith<TimeoutException> { made.get(200, TimeUnit.MILLISECONDS) }
        answer.giveFirst(first)
        made.get(5, TimeUnit.SECONDS).use { renderer ->
            assertContentEquals(first.renderer().use { it.drawn() }, renderer.drawn())
        }
    }

    @Test fun aRendererMadeWithTheFirstIsGivenTheWhole() {
        val answer = FontAnswer { error("asked twice") }
        assertTrue(answer.claim())
        answer.giveFirst(first)
        within(answer::renderer).use { renderer ->
            val before = renderer.drawn()
            answer.giveWhole(whole)
            val expected = whole.renderer().use { it.drawn() }
            assertFalse(expected.contentEquals(before))
            assertContentEquals(expected, renderer.pixels())
        }
    }

    @Test fun aRendererMadeAfterTheWholeIsMadeWithIt() {
        val answer = FontAnswer { error("asked twice") }
        assertTrue(answer.claim())
        answer.giveFirst(first)
        answer.giveWhole(whole)
        val expected = whole.renderer().use { it.drawn() }
        within(answer::renderer).use { assertContentEquals(expected, it.drawn()) }
    }

    /** What waits for the whole answer is not given the first. */
    @Test fun theWholeAnswerWaitsForTheWhole() {
        val answer = FontAnswer { error("asked twice") }
        assertTrue(answer.claim())
        answer.giveFirst(first)
        val got = threads.submit<RendererFonts> { answer.awaitWhole() }
        assertFailsWith<TimeoutException> { got.get(200, TimeUnit.MILLISECONDS) }
        answer.giveWhole(whole)
        assertSame(whole, got.get(5, TimeUnit.SECONDS))
    }

    @Test fun aFailedAskReachesEveryoneWaiting() {
        val answer = FontAnswer { error("asked twice") }
        assertTrue(answer.claim())
        val made = threads.submit<KeyboardRenderer> { answer.renderer() }
        val got = threads.submit<RendererFonts> { answer.awaitWhole() }
        answer.failed(IllegalArgumentException("no fonts"))
        for (waiting in listOf(made, got)) {
            val thrown = assertFailsWith<java.util.concurrent.ExecutionException> { waiting.get(5, TimeUnit.SECONDS) }
            assertTrue(thrown.cause is IllegalStateException)
        }
    }

    /** With nothing loading the answer, the first to wait asks the platform, once, for all of it. */
    @Test fun withNothingLoadingTheFirstToWaitAsksOnce() {
        val asked = AtomicInteger()
        val answer = FontAnswer { asked.incrementAndGet(); whole }
        assertSame(whole, within(answer::awaitWhole))
        within(answer::renderer).close()
        assertSame(whole, within(answer::awaitWhole))
        assertEquals(1, asked.get())
        assertFalse(answer.claim(), "the asking was claimed")
    }
}
