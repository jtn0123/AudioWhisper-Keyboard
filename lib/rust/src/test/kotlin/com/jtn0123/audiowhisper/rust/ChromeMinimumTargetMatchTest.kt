package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * Compose's minimumInteractiveComponentSize for the subtype sheet's header, clipped by the row
 * after it, and for the extract action: each target checked against the frozen Kotlin's in
 * golden/chrome-minimum-targets.txt.
 */
class ChromeMinimumTargetMatchTest {
    @Test fun disabledHeaderAndExtractActionMatchComposeMinimumTargets() = GoldenTape.check("chrome-minimum-targets") { tape ->
        for (density in listOf(1f,2f,2.625f,3f)) for (height in listOf(16f,36f,48f,80f)) for (header in listOf(true,false)) {
            val width=400f*density;val top=100f*density;val h=height*density;val next=top+h
            tape.record(ImeChromeRules.minimumTarget(floatArrayOf(density,width,top,h,next,if(header) 0f else 1f)).contentToString())
        }
    }
}
