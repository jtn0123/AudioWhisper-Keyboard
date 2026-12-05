package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * KeyboardEditing.handleClipboardSelect's and handleArrow's manual-selection flags, each answer
 * checked against the frozen Kotlin's in golden/panel-selection.txt.
 */
class PanelSelectionMatchTest {
    @Test fun manualSelectionToggleCollapseAndArrowEndpoints() = GoldenTape.check("panel-selection") { tape ->
        for (manual in 0..1) for (start in 0..1) for (end in 0..1) for (left in -2..30) for (right in -2..30) {
            for (code in listOf(-34, -21, -22, -23, -24, -25, -26, -27, -28)) {
                tape.record(PanelRules.selection(intArrayOf(manual, start, end, left, right, code)).contentToString())
            }
        }
    }
}
