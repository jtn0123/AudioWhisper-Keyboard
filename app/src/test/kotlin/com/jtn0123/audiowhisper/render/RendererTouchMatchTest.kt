package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.RenderProtocol.*
import dev.patrickgold.florisboard.ime.text.gestures.SwipeAction
import dev.patrickgold.florisboard.ime.text.key.KeyCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Full JNI touch packets, checked against the golden tapes of the packets the frozen Compose
 * controller, swipe policy and Kotlin detectors gave before they were deleted
 * (docs/phase6-kotlin-references.md).
 */
class RendererTouchMatchTest {
    private val codes=intArrayOf(97,101,KeyCode.SPACE,KeyCode.DELETE,KeyCode.SHIFT,
        KeyCode.LANGUAGE_SWITCH,KeyCode.ARROW_LEFT,KeyCode.ENTER,KeyCode.CJK_SPACE)
    private val defaults=listOf(SwipeAction.SHIFT,SwipeAction.HIDE_KEYBOARD,SwipeAction.SWITCH_TO_NEXT_SUBTYPE,
        SwipeAction.SWITCH_TO_PREV_SUBTYPE,SwipeAction.NO_ACTION,SwipeAction.MOVE_CURSOR_LEFT,
        SwipeAction.MOVE_CURSOR_RIGHT,SwipeAction.SHOW_INPUT_METHOD_PICKER,SwipeAction.DELETE_CHARACTERS_PRECISELY)
    private fun renderer(keyCodes: IntArray=codes)=KeyboardRenderer(emptyArray()).also {r ->
        r.theme("""{"${'$'}schema":"https://schemas.florisboard.org/snygg/v2/stylesheet"}""",
            emptyArray(),intArrayOf(),floatArrayOf(1f,1f,1f))
        r.keys(keyCodes)
    }
    /** Lays out [keyCodes] as a row of 100 px keys under a 20 px strip: the scene update a layout makes. */
    private fun KeyboardRenderer.keys(keyCodes: IntArray) {
        val g=keyCodes.flatMapIndexed {i,code -> listOf(i*100f,0f,(i+1)*100f,100f,i*100f,0f,(i+1)*100f,100f,1f,code.toFloat())}.toFloatArray()
        update(floatArrayOf(keyCodes.size*100f,120f,20f),
            arrayOf("characters","unshifted")+Array(keyCodes.size) {"character"},
            intArrayOf(),g,Array(keyCodes.size*3) {""},emptyArray())
    }
    /** The keys with a letter, `c`, where key [index] was, as an update that moves the keys puts one. */
    private fun letterAt(index: Int)=codes.copyOf().also {it[index]=99}
    /** Runs [block] on a tape of the renderer's packets, then checks it against the golden file. */
    private fun taped(name: String,block: (GoldenTape) -> Unit) = GoldenTape.check(name) {block(it)}
    private class Trace(private val r: KeyboardRenderer,private val actions: List<SwipeAction>,private val tape: GoldenTape) {
        var time=1_000_000_000L
        fun event(action: Int,ids: IntArray,xy: FloatArray,index: Int=0,dt: Long=16_000_000,history: Boolean=false, freshDownTime: Boolean=false, historical: FloatArray?=null) {
            time+=dt
            val times=if(history) longArrayOf(0,time-5_000_000,time) else longArrayOf(0,time)
            if(freshDownTime) times[0]=time
            val points=if(history) (historical ?: xy)+xy else xy
            record(r.touch(intArrayOf(action,index)+ids,times,points))
        }
        fun hold(id: Int,popup: Boolean=false,uninterrupted: Boolean=true) {
            record(r.longPress(id,popup,uninterrupted))
        }
        /** Records a packet, a swipe action by the action it names rather than by its slot. */
        private fun record(packet: IntArray) {
            tape.record(packet.toList().chunked(3).flatMap {
                if(it[0]==SWIPE_ACTION) listOf(it[0],actions[it[1]].ordinal,0) else it
            }.joinToString(","))
        }
    }
    private fun configured(r: KeyboardRenderer,tape: GoldenTape,actions: List<SwipeAction>,glide: Boolean,density: Float=1f,raw: Boolean=false,gif: Boolean=false): Trace {
        configure(r,actions,glide,density,raw,gif)
        return Trace(r,actions,tape)
    }
    /** Ends any touch and sets the gestures: a 32 dp swipe at 1900 dp a second. */
    private fun configure(r: KeyboardRenderer,actions: List<SwipeAction>,glide: Boolean,density: Float=1f,raw: Boolean=false,gif: Boolean=false) {
        r.touch(intArrayOf(3,0),longArrayOf(),floatArrayOf())
        r.gestures(floatArrayOf(density,32f,if(glide) 1f else 0f,if(raw) 1f else 0f,if(gif) 1f else 0f,1f,200f,32f,1900f),actions.map {it.name}.toTypedArray())
    }
    /** One finger's event, with its samples after the down time; the kinds of action it answers. */
    private fun KeyboardRenderer.finger(action: Int,times: LongArray,vararg xy: Float)=
        touch(intArrayOf(action,0,0),longArrayOf(DOWN)+times,xy).toList().chunked(3).map {it[0]}
    /** Fingers 0 and 1 in one packet, [action] for the one at [index], at [time]: the actions it answers. */
    private fun KeyboardRenderer.fingers(action: Int,index: Int,time: Long,vararg xy: Float)=
        touch(intArrayOf(action,index,0,1),longArrayOf(DOWN,time),xy).toList().chunked(3)
    @Test fun scriptedGestureRegressionsAndEveryConfiguredActionMatch(): Unit = taped("renderer-touch-scripted") {tape -> renderer().use {r ->
        // 300-press/e-hold event shape retained from the stage 3 benchmark, scaled to this fixture.
        configured(r,tape,defaults,true).apply {
            repeat(300) {event(0,intArrayOf(0),floatArrayOf(50f,70f),dt=85_000_000);event(1,intArrayOf(0),floatArrayOf(50f,70f),dt=35_000_000)}
            repeat(8) {event(0,intArrayOf(0),floatArrayOf(150f,70f));hold(0,true);event(1,intArrayOf(0),floatArrayOf(150f,70f),dt=500_000_000)}
        }
        for(glide in listOf(false,true)) for(start in codes.indices) configured(r,tape,defaults,glide).apply {
            val x=start*100f+50f
            event(0,intArrayOf(0),floatArrayOf(x,70f))
            event(2,intArrayOf(0),floatArrayOf((x-100).coerceAtLeast(5f),70f),history=true)
            event(2,intArrayOf(0),floatArrayOf((x-180).coerceAtLeast(5f),70f))
            event(1,intArrayOf(0),floatArrayOf((x-180).coerceAtLeast(5f),70f))
        }
        for(action in SwipeAction.entries) for(slot in defaults.indices) configured(r,tape,defaults.toMutableList().also {it[slot]=action},false).apply {
            val x=when(slot) {in 4..7->250f;8->350f;else->150f}
            event(0,intArrayOf(0),floatArrayOf(x,70f))
            if(slot==7) hold(0) else {
                val end=when(slot) {0,4->floatArrayOf(x,21f);1->floatArrayOf(x,119f);3,6->floatArrayOf(x+150,70f);else->floatArrayOf(x-140,70f)}
                event(2,intArrayOf(0),end,dt=5_000_000);event(2,intArrayOf(0),end,dt=5_000_000)
                event(1,intArrayOf(0),end,dt=5_000_000)
            }
            event(3,intArrayOf(0),floatArrayOf(x,70f))
        }
        // Shift held while typing; rolling characters; pointer index reordering and slot reuse.
        configured(r,tape,defaults,true).apply {
            event(0,intArrayOf(0),floatArrayOf(450f,70f));event(5,intArrayOf(0,7),floatArrayOf(450f,70f,50f,70f),1)
            event(6,intArrayOf(7,0),floatArrayOf(50f,70f,450f,70f));event(1,intArrayOf(0),floatArrayOf(450f,70f))
            event(0,intArrayOf(0),floatArrayOf(50f,70f));event(5,intArrayOf(0,7),floatArrayOf(50f,70f,150f,70f),1)
            event(6,intArrayOf(0,7),floatArrayOf(50f,70f,150f,70f));event(5,intArrayOf(7,14),floatArrayOf(150f,70f,50f,70f),1)
            event(3,intArrayOf(7,14),floatArrayOf(150f,70f,50f,70f))
        }
    }}
    @Test fun recordedAndroidBenchmarkTimestampsMatchCompose(): Unit = taped("renderer-touch-recorded") {tape ->
        // The fixed public benchmark targets are normalized to this fixture's 100 px cells.
        // Only MotionEvent timestamps were retained from the device; no user paths or text.
        val keyCodes="qwerasdfzxcv".map {it.code}.toIntArray()
        val recording=checkNotNull(javaClass.getResource("/render/aw-keyboard-benchmark-timestamps.json")).readText()
        val offsets=Json.parseToJsonElement(recording).jsonObject.getValue("touch_offsets_ns").jsonArray
            .map {it.jsonPrimitive.long}
        assertEquals(616,offsets.size)
        renderer(keyCodes).use {r ->
            val trace=configured(r,tape,defaults,true)
            var previous=0L
            for((index,offset) in offsets.withIndex()) {
                val key=if(index<600) index/50 else 2
                if(index>=600 && index%2==1) trace.hold(0,true)
                trace.event(if(index%2==0) 0 else 1,intArrayOf(0),floatArrayOf(key*100f+50f,70f),dt=offset-previous)
                previous=offset
            }
        }
    }
    @Test fun independentlyInjectedMoveDownTimeDoesNotCancelHistoricalGlideSamples(): Unit = taped("renderer-touch-fresh-down-time") {tape -> renderer().use {r ->
        configured(r,tape,defaults,true).apply {
            event(0,intArrayOf(0),floatArrayOf(50f,70f))
            event(2,intArrayOf(0),floatArrayOf(150f,70f),history=true,freshDownTime=true)
            event(1,intArrayOf(0),floatArrayOf(150f,70f))
        }
    }}
    @Test fun resampledOvershootWithInBoundsHistoryDoesNotCancelComposeGlide(): Unit = taped("renderer-touch-overshoot") {tape -> renderer().use {r ->
        configured(r,tape,defaults,true).apply {
            event(0,intArrayOf(0),floatArrayOf(50f,70f))
            event(2,intArrayOf(0),floatArrayOf(1100f,70f),history=true,historical=floatArrayOf(850f,70f))
            event(2,intArrayOf(0),floatArrayOf(150f,70f))
            event(1,intArrayOf(0),floatArrayOf(150f,70f))
        }
    }}
    @Test fun aMoveBatchWhollyOutsideTheKeyboardEndsTheGlide(): Unit = renderer().use {r ->
        // glide_touch's rule: an exit is confirmed by a MOVE batch with every sample outside, not only by a
        // lift, so the glide is cancelled there and the finger coming back completes nothing.
        configure(r,defaults,true)
        r.finger(0,longArrayOf(DOWN),50f,70f)
        assertTrue(GLIDE_POINT in r.finger(2,longArrayOf(DOWN+16*MS),150f,70f)+r.finger(2,longArrayOf(DOWN+32*MS),250f,70f))
        assertTrue(GLIDE_CANCEL in r.finger(2,longArrayOf(DOWN+48*MS),450f,300f))
        val back=r.finger(2,longArrayOf(DOWN+64*MS),350f,70f)+r.finger(1,longArrayOf(DOWN+80*MS),350f,70f)
        assertTrue(back.none {it==GLIDE_POINT||it==GLIDE_COMPLETE},"$back")
    }
    @Test fun aLiftsVelocityFitsTheNewestTwentySamples(): Unit = renderer().use {r ->
        // AOSP's VelocityTracker keeps 20 samples (100 ms); an unweighted quadratic fit of these 20, 8 px/ms
        // for 9 ms then 0.5, reads about -2700 px/s, past the 1900 threshold; the last 10 alone read 500.
        configure(r,defaults,false)
        val y=FloatArray(20).also {for(k in 1 until 20) it[k]=it[k-1]+if(k<=9) 8f else 0.5f}
        r.finger(0,longArrayOf(DOWN),50f,30f)
        r.finger(2,LongArray(19) {DOWN+(it+1)*MS},*FloatArray(38) {if(it%2==0) 50f else 30f+y[it/2+1]})
        val lift=r.finger(1,longArrayOf(DOWN+19*MS),50f,30f+y[19])
        assertTrue(SWIPE_ACTION in lift,"$lift")
    }
    // A gesture belongs to the key it went down on: upstream's pointer keeps that key itself
    // (TextKeyboardLayoutController's initialKey and activeKey), so an update that puts another key at its
    // index hands the gesture to nothing else. Each update below puts a letter where the pressed key was.
    @Test fun aSpaceSwipeGoesOnMovingTheCursorAfterAnUpdate(): Unit = renderer().use {r ->
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),250f,70f)
        assertTrue(CURSOR_RIGHT in r.finger(2,longArrayOf(DOWN+16*MS),290f,70f))
        r.keys(letterAt(2))
        // Steps of 10 dp, under half the swipe distance, each of which only a precise swipe under way takes.
        for((i,x) in listOf(300f,310f).withIndex()) {
            val step=r.finger(2,longArrayOf(DOWN+(32+16*i)*MS),x,70f)
            assertTrue(CURSOR_RIGHT in step,"$step")
        }
        val lift=r.finger(1,longArrayOf(DOWN+64*MS),310f,70f)
        assertTrue(SWIPE_ACTION !in lift,"$lift")
    }
    @Test fun aDeleteSwipeGoesOnSelectingAndDeletesAfterAnUpdate(): Unit = renderer().use {r ->
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),350f,70f)
        assertTrue(SELECT_CHARACTERS in r.finger(2,longArrayOf(DOWN+16*MS),310f,70f))
        r.keys(letterAt(3))
        for((i,x) in listOf(300f,290f).withIndex()) {
            val step=r.finger(2,longArrayOf(DOWN+(32+16*i)*MS),x,70f)
            assertTrue(SELECT_CHARACTERS in step,"$step")
        }
        // DELETE_CHARACTERS_PRECISELY deletes what it selected at the lift.
        val lift=r.finger(1,longArrayOf(DOWN+64*MS),290f,70f)
        assertTrue(DELETE_SELECTION in lift && SWIPE_ACTION !in lift,"$lift")
    }
    @Test fun aHeldSpaceIsHeldAsSpaceAfterAnUpdate(): Unit = renderer().use {r ->
        // input::pointer::hold: space's hold runs its preference, here the input method picker;
        // a letter's opens its popup.
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),250f,70f)
        r.keys(letterAt(2))
        val hold=r.longPress(0,true,true).toList().chunked(3).map {it[0]}
        assertTrue(SWIPE_ACTION in hold && OPEN_POPUP !in hold,"$hold")
    }
    @Test fun aHeldShiftStaysDownForAnotherFingerAfterAnUpdate(): Unit = renderer().use {r ->
        // input::pointer::rolls: a held letter goes up when another finger comes down; a held shift does not.
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),450f,70f)
        r.keys(letterAt(4))
        val second=r.fingers(5,1,DOWN+16*MS,450f,70f,50f,70f).map {it[0]}
        assertTrue(KEY_UP !in second,"$second")
    }
    @Test fun aShiftLetGoOfNoLongerShiftsADeleteSwipeAfterAnUpdate(): Unit = renderer().use {r ->
        // A delete swipe selects with shift while shift is held (keyboard_swipe's `shift`), and not once it is let go.
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),450f,70f)
        r.fingers(5,1,DOWN+16*MS,450f,70f,350f,70f)
        r.keys(letterAt(4))
        r.fingers(6,0,DOWN+32*MS,450f,70f,350f,70f)
        val select=r.touch(intArrayOf(2,0,1),longArrayOf(DOWN,DOWN+48*MS),floatArrayOf(310f,70f)).toList().chunked(3)
            .single {it[0]==SELECT_CHARACTERS}
        assertEquals(0,select[2],"$select")
    }
    @Test fun aShiftSlidOntoSpaceGoesOnAsASpaceSwipeAfterAnUpdate(): Unit = renderer().use {r ->
        // TextKeyboardSwipe: from shift onto space, a move is space's swipe; the finger's key is the
        // space it slid onto.
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),450f,70f)
        r.finger(2,longArrayOf(DOWN+16*MS),250f,70f)
        r.keys(letterAt(2))
        val move=r.finger(2,longArrayOf(DOWN+32*MS),290f,70f)
        assertTrue(CURSOR_RIGHT in move,"$move")
    }
    @Test fun aSpaceSwipeLeavingTheKeyboardIsNoGlideExitAfterAnUpdate(): Unit = renderer().use {r ->
        // glide_touch: delete, shift and space keep their own swipe policies when the finger leaves the keyboard.
        configure(r,defaults,true)
        r.finger(0,longArrayOf(DOWN),250f,70f)
        assertTrue(CURSOR_RIGHT in r.finger(2,longArrayOf(DOWN+16*MS),290f,70f))
        r.keys(letterAt(2))
        val outside=r.finger(2,longArrayOf(DOWN+32*MS),910f,70f)
        assertTrue(CURSOR_RIGHT in outside,"$outside")
    }
    // A keyboard object replaced under a finger (decided 2026-12-06): one on a key the new keyboard still has goes on
    // with it at its new index, as upstream's pointer keeps its TextKey; one on a key that is gone is cancelled.
    // `keysReplaced` runs before the new keys' scene update, as RustKeyboardView calls it.
    /** The keys with keys [a] and [b] swapped, and where each old key is among them. */
    private fun swapped(a: Int,b: Int)=codes.copyOf().also {it[a]=codes[b];it[b]=codes[a]} to
        IntArray(codes.size) {when(it) {a->b;b->a;else->it}}
    /** Replaces the keyboard with [keys], old key i at [kept] i: the actions the replacement makes. */
    private fun KeyboardRenderer.replace(keys: Pair<IntArray,IntArray>)=
        keysReplaced(keys.second).toList().chunked(3).also {keys(keys.first)}
    /** Finger 0's [action] at [x], [ms] after it went down: the actions it makes, whole. */
    private fun KeyboardRenderer.at(action: Int,ms: Long,x: Float)=
        touch(intArrayOf(action,0,0),longArrayOf(DOWN,DOWN+ms*MS),floatArrayOf(x,70f)).toList().chunked(3)
    @Test fun aSpaceSwipeGoesOnAcrossAReplacement(): Unit = renderer().use {r ->
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),250f,70f)
        assertTrue(CURSOR_RIGHT in r.finger(2,longArrayOf(DOWN+16*MS),290f,70f))
        assertEquals(emptyList(),r.replace(swapped(2,0)))
        // Steps of 10 dp, which only a precise swipe under way takes; the finger is over a letter now.
        for((i,x) in listOf(300f,310f).withIndex()) {
            val step=r.finger(2,longArrayOf(DOWN+(32+16*i)*MS),x,70f)
            assertTrue(CURSOR_RIGHT in step,"$step")
        }
        val lift=r.at(1,64,310f)
        assertTrue(listOf(KEY_CANCEL,0,0) in lift && lift.none {it[0]==SWIPE_ACTION},"$lift")
    }
    @Test fun aHeldLetterGoesUpAsItsOwnKeyAcrossAReplacement(): Unit = renderer().use {r ->
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),150f,70f)
        assertEquals(emptyList(),r.replace(swapped(1,0)))
        val lift=r.at(1,16,150f)
        assertEquals(listOf(listOf(KEY_UP,0,0)),lift.filter {it[0]==KEY_UP||it[0]==KEY_CANCEL})
    }
    @Test fun aFingerOnAKeyThatIsGoneIsCancelledAtAReplacement(): Unit = renderer().use {r ->
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),50f,70f)
        // The cancel names the key's old index, which Kotlin reads on the old keys.
        val gone=letterAt(0) to IntArray(codes.size) {if(it==0) -1 else it}
        assertEquals(listOf(listOf(KEY_CANCEL,0,0)),r.replace(gone))
        assertEquals(emptyList(),r.at(2,16,150f)+r.at(1,32,150f))
    }
    @Test fun aHeldShiftIsLetGoOfAtItsNewIndexAcrossAReplacement(): Unit = renderer().use {r ->
        // As aShiftLetGoOfNoLongerShiftsADeleteSwipeAfterAnUpdate, with shift moved: its release lets go of shift.
        configure(r,defaults,false)
        r.finger(0,longArrayOf(DOWN),450f,70f)
        r.fingers(5,1,DOWN+16*MS,450f,70f,350f,70f)
        r.replace(swapped(4,0))
        assertTrue(listOf(KEY_UP,0,0) in r.fingers(6,0,DOWN+32*MS,450f,70f,350f,70f))
        val select=r.touch(intArrayOf(2,0,1),longArrayOf(DOWN,DOWN+48*MS),floatArrayOf(310f,70f)).toList().chunked(3)
            .single {it[0]==SELECT_CHARACTERS}
        assertEquals(0,select[2],"$select")
    }
    @Test fun seededMultiPointerSequencesMatchCompose(): Unit = taped("renderer-touch-seeded") {tape -> renderer().use {r ->
        val random=Random(0x3b0302)
        repeat(1800) {run ->
            val actions=if(run%3==0) defaults else List(9) {SwipeAction.entries[random.nextInt(SwipeAction.entries.size)]}
            val trace=configured(r,tape,actions,run%2==0,listOf(.75f,1f,2.625f)[run%3],run%11==0,run%13==0)
            val ids=mutableListOf(0);val positions=mutableMapOf(0 to (random.nextInt(9)*100f+50f to 70f))
            fun event(action: Int,index: Int=0,history: Boolean=false) {
                trace.event(action,ids.toIntArray(),ids.flatMap {positions.getValue(it).let {p->listOf(p.first,p.second)}}.toFloatArray(),index,
                    dt=listOf(1L,8L,16L,41L,125L,501L)[random.nextInt(6)]*1_000_000,history=history)
            }
            event(0)
            repeat(24) {
                when(random.nextInt(7)) {
                    0 -> if(ids.size<4) {
                        val id=listOf(1,7,14,31).first {it !in ids};ids.add(id);positions[id]=random.nextInt(9)*100f+50f to 70f
                        event(5,ids.lastIndex)
                    }
                    1 -> if(ids.size>1) {val index=random.nextInt(ids.size);event(6,index);positions.remove(ids.removeAt(index))}
                    2 -> trace.hold(ids.random(random),random.nextBoolean(),random.nextBoolean())
                    else -> {
                        for(id in ids) {val p=positions.getValue(id);positions[id]=(p.first+random.nextInt(-170,171)).coerceIn(1f,899f) to random.nextInt(25,116).toFloat()}
                        if(random.nextBoolean()) ids.shuffle(random)
                        event(2,history=random.nextBoolean())
                    }
                }
            }
            event(if(run%5==0) 3 else 1,random.nextInt(ids.size))
        }
    }}
    private companion object {
        const val DOWN=1_000_000_000L
        const val MS=1_000_000L
    }
}
