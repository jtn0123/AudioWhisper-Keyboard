package com.jtn0123.audiowhisper.settingsui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.patrickgold.florisboard.editorInstance
import dev.patrickgold.florisboard.ime.editor.EditorRange
import dev.patrickgold.florisboard.ime.text.key.KeyCode
import dev.patrickgold.florisboard.ime.text.keyboard.TextKeyData
import dev.patrickgold.florisboard.keyboardManager
import org.json.JSONObject

/**
 * The keyboard knows whether the field's text is selected when it shows, though the selection was made, or cleared,
 * after input started (E110, docs/control-start-selection.md). Whether text is selected enables the Copy and Cut keys
 * and the strip's Copy and Cut actions. A selection update sets it, and the view's start set it again from
 * EditorInfo's selection, which is the field's when input started: a selection made or cleared in between was undone
 * until the field's next update.
 *
 * Here input starts on a field with the keyboard held hidden, the selection changes and the keyboard hears of it, and
 * the keyboard shows. Whether the keyboard has text selected is read while it is hidden; as the main thread's next
 * message once the view's start has read the field, before the field can answer anything the start asked of it; and
 * [SETTLE_MS] after the keyboard showed, with whether the strip's Copy action is enabled. Each must match the field.
 * Twice: text selected where the cursor was, then the cursor put where text was selected. The receipt holds booleans
 * only.
 */
internal class SettingsFieldSelectedDevice(private val h: SettingsHarness, private val stage: (String) -> Unit) {
    private val context = h.instrumentation.targetContext
    private val keyboard by context.keyboardManager()
    private val editor by context.editorInstance()
    private val f = SettingsHiddenField(h, "selected")

    fun run(result: JSONObject) = f.use {
        stage("keyboard:field-selected")
        val receipt = JSONObject()
        attempt(receipt, "made", from = TEXT.length to TEXT.length, to = 0 to WORD_END)
        attempt(receipt, "cleared", from = 0 to WORD_END, to = TEXT.length to TEXT.length)
        result.put("field_selected", receipt)
        val matched = receipt.keys().asSequence().all(receipt::getBoolean)
        f.expect(matched, "the keyboard's selection was not the field's: $receipt")
    }

    /**
     * Opens the field with [from] selected, selects [to] with the keyboard hidden, and shows it. Records, as [name]'s
     * booleans, whether the keyboard's selection matched the field's: hidden, as the view started, and settled; and
     * whether the strip's Copy action was enabled only with text selected.
     */
    private fun attempt(receipt: JSONObject, name: String, from: Pair<Int, Int>, to: Pair<Int, Int>) {
        val selected = to.first != to.second
        f.open(TEXT, selection = from) { SettingsReadField(it) }
        f.select(to.first, to.second)
        h.waitFor("the keyboard never heard of the $name selection") { heard(to) }
        h.instrumentation.waitForIdleSync()
        receipt.put("${name}_hidden", keyboard.activeState.isSelectionMode == selected)
        var early: Boolean? = null
        (f.field as SettingsReadField).onRead = {
            Handler(Looper.getMainLooper()).postAtFrontOfQueue { early = keyboard.activeState.isSelectionMode }
        }
        f.show()
        f.expect(early != null, "the step's read as the $name view started never ran")
        SystemClock.sleep(SETTLE_MS)
        h.instrumentation.waitForIdleSync()
        val copy = keyboard.activeSmartbarEvaluator.value.evaluateEnabled(TextKeyData(code = KeyCode.CLIPBOARD_COPY))
        receipt.put("${name}_early", early == selected)
            .put("${name}_settled", keyboard.activeState.isSelectionMode == selected)
            .put("${name}_copy", copy == selected)
        f.hide()
        f.close()
    }

    /** Whether the keyboard's content has the field's selection at [to]. */
    private fun heard(to: Pair<Int, Int>) = editor.activeContent.selection == EditorRange(to.first, to.second)

    private companion object {
        /** Fixture text, never reported: two words, the first selected and not. */
        const val TEXT = "hello wor"
        const val WORD_END = 5
        const val SETTLE_MS = 1000L
    }
}
