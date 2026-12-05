package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * ClipboardInputLayout's callbacks and state, with four opaque synthetic entries: each plan
 * checked against the frozen Kotlin's in golden/clipboard-menu.txt.
 */
class ClipboardMenuMatchTest {
    @Test fun filtersModalSelectionAndClearPlans() = GoldenTape.check("clipboard-menu") { tape ->
        for(enabled in 0..1) for(locked in 0..1) for(row in 0..1) for(filters in 0..7)
            for(popup in -1..3) for(clear in 0..1) for(op in 0..11) for(index in 0..4) {
                val c=intArrayOf(enabled,locked,row,filters,popup,clear,op,index)
                tape.record(PanelRules.clipboardMenu(c).contentToString())
            }
    }
}
