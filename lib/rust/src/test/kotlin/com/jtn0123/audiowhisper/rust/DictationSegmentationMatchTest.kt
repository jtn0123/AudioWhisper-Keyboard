package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** The audio a test has fed the segmentation, from which it takes each phrase's samples. */
private class Fed {
    private var audio = FloatArray(1 shl 16)
    var size = 0L
        private set
    fun add(samples: FloatArray) {
        val end = (size + samples.size).toInt()
        if (end > audio.size) audio = audio.copyOf(maxOf(end, audio.size * 2))
        samples.copyInto(audio, size.toInt())
        size = end.toLong()
    }
    fun samples(from: Long, until: Long): FloatArray {
        require(from in 0..until && until <= size) { "samples $from until $until of $size fed" }
        return audio.copyOfRange(from.toInt(), until.toInt())
    }
}
/** An answer as its size and content hash: a history slice runs to 400,000 samples. */
private fun FloatArray.answer() = "$size ${contentHashCode()}"
internal object SegmentationNative {
    init { RustLibrary.load() }
    @JvmStatic external fun create(): Long
    @JvmStatic external fun free(handle: Long)
    @JvmStatic external fun call(handle: Long, op: Int, audio: FloatArray, from: Long, until: Long, detected: Boolean): FloatArray
}
/**
 * PhraseListener's arithmetic, now Rust's, driven by deterministic VAD replies: each answer checked
 * against the frozen Kotlin's in golden/segmentation-recorded.txt and golden/segmentation-seeded.txt.
 */
class DictationSegmentationMatchTest {
    @Test fun recordedModelVadTraces() = GoldenTape.check("segmentation-recorded") { tape ->
        val lines=checkNotNull(javaClass.getResourceAsStream("/dictation-vad-traces.tsv")).bufferedReader().use { it.readLines() }.drop(1)
        var fixtures=0;var chunks=0;var previews=0;var phrases=0
        for ((fixture, rows) in lines.groupBy { it.substringBefore('\t').toInt() }) {
            val rng=Random(7000+fixture);val fed=Fed();val handle=SegmentationNative.create()
            fun segments(encoded: String) {
                if (encoded=="-") return
                for (segment in encoded.split(',')) {
                    val (start,length)=segment.split(':').map { it.toLong() }
                    tape.record(SegmentationNative.call(handle,1,fed.samples(start,start+length),start,0,false).answer())
                    phrases++
                }
            }
            try {
                for (row in rows) {
                    val fields=row.split('\t');val end=fields[1].toLong();val detected=fields[2]=="1"
                    val audio=FloatArray((end-fed.size).toInt()) { rng.nextFloat()*2-1 }
                    fed.add(audio);SegmentationNative.call(handle,0,audio,0,0,false)
                    segments(fields[4])
                    val preview=SegmentationNative.call(handle,2,FloatArray(0),0,0,detected)
                    tape.record(preview.answer())
                    assertEquals(fields[3].toInt(),preview.size)
                    if (preview.isNotEmpty()) previews++
                    segments(fields[5]);chunks++
                }
            } finally { SegmentationNative.free(handle) }
            fixtures++
        }
        assertEquals(7,fixtures);assertEquals(315,chunks);assertEquals(14,previews);assertEquals(5,phrases)
    }
    @Test fun seededAudioVadSegmentsAndPreviewTimeouts() = GoldenTape.check("segmentation-seeded") { tape ->
        repeat(200) { seed ->
            val rng=Random(seed);val fed=Fed();val handle=SegmentationNative.create()
            try {
                repeat(250) { step ->
                    val audio=FloatArray(rng.nextInt(1,3201)) { rng.nextFloat()*2-1 }
                    fed.add(audio);SegmentationNative.call(handle,0,audio,0,0,false)
                    if (step%17==0) {
                        val start=maxOf(0,fed.size-rng.nextInt(1,12000))
                        tape.record(SegmentationNative.call(handle,1,fed.samples(start,fed.size),start,0,false).answer())
                    }
                    val detected=step%29!=0
                    tape.record(SegmentationNative.call(handle,2,FloatArray(0),0,0,detected).answer())
                    val from=fed.size-rng.nextInt(0,500000);val until=fed.size+rng.nextInt(-100,100)
                    tape.record(SegmentationNative.call(handle,3,FloatArray(0),from,until,false).answer())
                }
            } finally { SegmentationNative.free(handle) }
        }
    }
    /**
     * Speech held past ten seconds previews only its last 160,000 samples. Neither tape gets that far:
     * the recorded phrases stop at 89,600 samples and the seeded speech resets every 29 steps.
     */
    @Test fun aPhrasePastTenSecondsPreviewsOnlyItsLastTen() {
        val fed=Fed();val handle=SegmentationNative.create()
        var previews=0;var capped=0
        try {
            repeat(150) { chunk ->
                val audio=FloatArray(1600) { (chunk*1600+it).toFloat() }
                fed.add(audio);SegmentationNative.call(handle,0,audio,0,0,false)
                val preview=SegmentationNative.call(handle,2,FloatArray(0),0,0,true)
                if (preview.isEmpty()) return@repeat
                val from=maxOf(0L,fed.size-160_000)
                assertContentEquals(fed.samples(from,fed.size),preview)
                previews++;if (from>0) capped++
            }
        } finally { SegmentationNative.free(handle) }
        assertEquals(15,previews);assertEquals(5,capped)
    }
}
