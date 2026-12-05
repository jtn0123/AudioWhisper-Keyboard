package com.jtn0123.audiowhisper.rust

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.Test

/**
 * The clear dialog's Compose column and trailing ButtonDefaults row, placed with measured text
 * sizes: each answer checked against the frozen Kotlin's in golden/clipboard-dialog.txt.
 */
class ClipboardDialogMatchTest {
    @Test fun naturalConfirmationHeightAndTrailingButtons() = GoldenTape.check("clipboard-dialog") { tape ->
        for(d in listOf(.75f,1f,2f,2.625f,3f)) for(width in listOf(160f,240f,360f))
            for(message in listOf(40f,100f,180f)) for(root in listOf(0f,8f)) for(row in listOf(0f,4f,12f)) {
                val c=floatArrayOf(240f,10f,48f,width,300f,root,root,root,root,row,row,row,row,
                    message,66f,34f,70f,36f).map {it*d}.toFloatArray()
                tape.record(PanelRules.clipboardDialog(c).contentToString())
            }
    }
}
