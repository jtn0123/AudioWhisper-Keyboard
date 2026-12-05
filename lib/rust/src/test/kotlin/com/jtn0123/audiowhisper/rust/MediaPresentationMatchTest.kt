package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals

/** Frame admission, clocks and the GIF grid as the frozen Kotlin specification answered: golden
 * digests now (docs/phase6-kotlin-references.md). */
class MediaPresentationMatchTest {
    @Test fun categoryAccessibilityScrollMatchesComposeViewportClamp() {
        for(offset in listOf(-100f,0f,100f,300f)) for(width in listOf(100f,360f)) for(extent in listOf(0f,100f,900f)) for(forward in listOf(false,true)) {
            val expected=(offset+if(forward)width else -width).coerceIn(0f,(extent-width).coerceAtLeast(0f))
            assertContentEquals(floatArrayOf(expected),MediaRules.scrollChips(floatArrayOf(offset,width,extent,if(forward)1f else 0f)))
        }
    }
    @Test fun staggeredGifGeometryIncludesAspectClamps() {
        val random=Random(7310)
        val tape=GoldenTape("media-grids")
        for(density in listOf(.75f,1f,2f,3f)) for(width in listOf(200f,360f,1080f)) repeat(200) {
            val c=floatArrayOf(width,density)+FloatArray(30){random.nextInt(1,100)/10f}
            tape.answer("grid",MediaRules.grid(c).toList())
        }
        tape.finish()
    }
    @Test fun lruVictimIdentityIsObservable() {
        val c=intArrayOf(24,16)
        val ops=longArrayOf(0,1,0,100,1,1,1,0,0,2,0,100,1,1,1,0,0,3,0,100,1,1,1,0,
            1,2,0,0,1,1,0,0,0,4,0,100,1,1,1,0,1,1,0,0,1,1,0,0)
        GoldenTape("media-lru").apply { answer("trace",MediaRules.trace(c,ops).toList()) }.finish()
    }
    @Test fun finiteAndInfiniteEncodedRepeatCounts() {
        val tape=GoldenTape("media-repeats")
        for(repeat in listOf(-1,0,1,2,10)) {
            val ops=mutableListOf<Long>(0,1,0,100_000_000,1,1,0,0,0,1,1,200_000_000,1,1,1,0,
                4,1,repeat.toLong(),0,1,1,0,0,1,1,0,0,1,1,0,0)
            for(t in 1..50)ops.addAll(listOf(2,1,0,0,1,1,0,t*100_000_000L))
            ops.addAll(listOf(1,0,0,0,1,1,0,6_000_000_000L,1,1,0,0,1,1,0,7_000_000_000L))
            tape.answer("trace $repeat",MediaRules.trace(intArrayOf(1024,512),ops.toLongArray()).toList())
        }
        tape.finish()
    }
    @Test fun animationVisibilityDeadlinesAndBoundedLruAdmission() {
        val random=Random(7311)
        val tape=GoldenTape("media-animations")
        repeat(400) { run ->
            val c=intArrayOf(listOf(64,256,1024,4096)[run%4],listOf(32,128,512)[run%3])
            val ops=mutableListOf<Long>()
            var time=0L
            repeat(200) {
                time+=random.nextLong(1,200_000_000)
                ops.addAll(listOf(random.nextLong(0,3),random.nextLong(0,6),random.nextLong(0,66),
                    random.nextLong(0,300_000_000),random.nextLong(1,9),random.nextLong(1,9),random.nextLong(2),time))
            }
            // Guaranteed multi-frame playback, hidden pause and visible resume, including exact boundary.
            ops.addAll(listOf(0,9,0,100_000_000,1,1,0,time,0,9,1,200_000_000,1,1,1,time,
                1,9,0,0,1,1,0,time,2,9,0,0,1,1,0,time+100_000_000,1,0,0,0,1,1,0,time+200_000_000))
            tape.answer("trace $run",MediaRules.trace(c,ops.toLongArray()).toList())
        }
        tape.finish()
    }

    /**
     * Two-frame animations with delays below the 10 ms floor, and which entry an eviction takes after a visible one
     * was touched, which the seeded traces never showed (docs/phase6-kotlin-references.md). Each trace ends by
     * asking after every id (a tick changes nothing here), so the entry an eviction took is on the tape.
     */
    @Test fun shortDelaysAndTheEntryAnEvictionTakes() {
        val tape = GoldenTape("media-seed-gaps")
        for (delay in listOf(0L, 1L, 1_000_000L, 5_000_000L, 9_999_999L, 10_000_000L, 10_000_001L, 25_000_000L)) {
            val ops = mutableListOf<Long>(0, 1, 0, delay, 1, 1, 0, 0, 0, 1, 1, delay, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0, 0)
            for (ms in 1..60) ops.addAll(listOf(2, 1, 0, 0, 1, 1, 0, ms * 1_000_000L))
            tape.answer("delay $delay", MediaRules.trace(intArrayOf(1024, 512), ops.toLongArray()).toList())
        }
        for (shown in 1L..3L) for (kept in listOf(false, true)) {
            val ops = mutableListOf<Long>(0, 1, 0, 100, 1, 1, 1, 0, 0, 2, 0, 100, 1, 1, 1, 0, 0, 3, 0, 100, 1, 1, 1, 0, 1, shown, 0, 0, 1, 1, 0, 0)
            if (!kept) ops.addAll(listOf(1, 0, 0, 0, 1, 1, 0, 0))
            ops.addAll(listOf(0, 4, 0, 100, 1, 1, 1, 0))
            for (id in 1L..4L) ops.addAll(listOf(2, id, 0, 0, 1, 1, 0, 0))
            tape.answer("evict $shown $kept", MediaRules.trace(intArrayOf(24, 16), ops.toLongArray()).toList())
        }
        tape.finish()
    }
}
