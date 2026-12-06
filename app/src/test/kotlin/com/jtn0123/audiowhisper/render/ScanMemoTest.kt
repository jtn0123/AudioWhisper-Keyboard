package com.jtn0123.audiowhisper.render

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The emoji scan's memo: each key's answer is computed once, whether started ahead on an executor
 * or needed first, and a thread that needs an answer another thread is computing waits for it
 * rather than returning part of it or computing it again. The last three keys used are kept.
 */
class ScanMemoTest {
    private val memo = ScanMemo<Int, List<Int>>(3)
    private val computed = mutableListOf<Int>()
    private fun compute(key: Int): () -> List<Int> = { synchronized(computed) { computed.add(key) }; listOf(key) }

    @Test
    fun anAnswerIsComputedOnceAndKept() {
        val first = memo.get(1, compute(1))
        assertSame(first, memo.get(1, compute(1)))
        assertEquals(listOf(1), computed)
    }

    @Test
    fun anAnswerStartedAheadIsNotComputedAgain() {
        memo.start(1, { it.run() }, compute(1))
        memo.start(1, { error("a kept key is not started again") }, compute(1))
        assertEquals(listOf(1), memo.get(1, compute(1)))
        assertEquals(listOf(1), computed)
    }

    @Test
    fun anAnswerNeededBeforeItsStartRunsIsComputedByTheThreadThatNeedsIt() {
        val queued = mutableListOf<Runnable>()
        memo.start(1, Executor { queued.add(it) }, compute(1))
        assertEquals(listOf(1), memo.get(1, compute(1)))
        queued.single().run()
        assertEquals(listOf(1), computed)
    }

    @Test
    fun aThreadWaitsForAnAnswerAnotherIsComputing() {
        val running = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val slow = { calls.incrementAndGet(); running.countDown(); release.await(5, TimeUnit.SECONDS); listOf(7) }
        memo.start(7, { thread { it.run() } }, slow)
        assertTrue(running.await(5, TimeUnit.SECONDS))
        var answer: List<Int>? = null
        val waiter = thread { answer = memo.get(7, slow) }
        waiter.join(200)
        assertTrue(waiter.isAlive, "the answer is not ready, so the thread that needs it waits")
        release.countDown()
        waiter.join(5_000)
        assertFalse(waiter.isAlive)
        assertEquals(listOf(7), answer)
        assertEquals(1, calls.get())
    }

    @Test
    fun theLastThreeKeysUsedAreKept() {
        for (key in listOf(1, 2, 3, 1, 4)) memo.get(key, compute(key))
        memo.get(1, compute(1))
        memo.get(3, compute(3))
        memo.get(2, compute(2))
        assertEquals(listOf(1, 2, 3, 4, 2), computed)
    }
}
