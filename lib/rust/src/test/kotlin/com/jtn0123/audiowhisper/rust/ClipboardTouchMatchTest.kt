package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * Compose's 48dp minimum target, a later sibling's occlusion and the viewport's intersection:
 * each target checked against the frozen Kotlin's in golden/clipboard-targets.txt.
 */
class ClipboardTouchMatchTest {
    @Test fun minimumTouchAndClippedSiblingTargets() = GoldenTape.check("clipboard-targets") { tape ->
        for(d in listOf(.75f,1f,2f,3f)) for(kind in 0..1) for(w in listOf(20f,40f,80f,160f))
            for(h in listOf(20f,30f,48f,100f)) for(offset in listOf(0f,30f,60f,200f)) {
                val c=floatArrayOf(d,kind.toFloat(),10f,20f,w,h,if(kind==1)10f+offset else 10f,if(kind==0)20f+offset else 20f,w,h,0f,0f,800f,600f)
                tape.record(PanelRules.clipboardTargets(c).contentToString())
            }
    }
}
