package com.jtn0123.audiowhisper.settingsui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import dev.patrickgold.florisboard.editorInstance
import dev.patrickgold.florisboard.ime.nlp.NlpState
import dev.patrickgold.florisboard.ime.text.keyboard.TextKeyData
import dev.patrickgold.florisboard.keyboardManager
import org.json.JSONObject

/**
 * A key typed, or a suggestion taken, as the keyboard shows lands at the field's cursor though the cursor moved
 * after input started (E93, docs/field-start-cursor.md). Android starts input when a field takes focus, and
 * EditorInfo's selection is the field's then; the keyboard's view starts when it shows, which can be later. Its
 * start read the field at EditorInfo's selection, so after a move in between, its content put the cursor, and the
 * composing region it set, where the cursor had been, until the field's next update reached the keyboard. A key
 * commits at the field's own cursor, so it landed right; a taken word replaces the composing region, so it did not.
 *
 * Here input starts on a field with the keyboard held hidden and the cursor at the end, the cursor moves to the end
 * of the first word, and the keyboard shows. As the view's start reads the field, a key, or the strip's first word,
 * is queued as the main thread's next message: handled after the view's start and before the field's answer to it.
 * For the word, the main thread is held until the strip shows words, as an app slow to answer would leave it. The
 * keyboard's cursor must be the field's, the field's composing region the word at the cursor, and the input must
 * land at the cursor. Last, the same key typed once the keyboard has the field's answer. The receipt holds booleans
 * only.
 */
internal class SettingsFieldSelectionDevice(private val h: SettingsHarness, private val stage: (String) -> Unit) {
    private val context = h.instrumentation.targetContext
    private val keyboard by context.keyboardManager()
    private val editor by context.editorInstance()
    private val f = SettingsHiddenField(h, "selection")

    fun run(result: JSONObject) = f.use {
        stage("keyboard:field-selection")
        val receipt = JSONObject()
        val key = attempt(early = true) { observe(receipt, "key"); type() } == TYPED
        var word = ""
        val taken = attempt(early = true) { word = take(receipt) }
        val rest = TEXT.substring(WORD_END)
        val wordAtCursor = word.isNotEmpty() && (taken == word + rest || taken == "$word $rest")
        val settled = attempt(early = false, ::type) == TYPED
        receipt.put("key_at_cursor", key).put("word_taken", word.isNotEmpty())
            .put("word_at_cursor", wordAtCursor).put("settled_key_at_cursor", settled)
        result.put("field_selection", receipt)
        val matched = listOf("key_stale", "key_composing_off", "word_stale", "word_composing_off")
            .none(receipt::getBoolean)
        f.expect(matched && key && wordAtCursor && settled, "input as the keyboard showed missed the cursor: $receipt")
    }

    /**
     * Opens the field, moves its cursor to [WORD_END] with the keyboard hidden, shows the keyboard, and runs [act]
     * on the main thread: queued first as the view's start reads the field ([early]), or once it has settled.
     * Returns the field's text.
     */
    private fun attempt(early: Boolean, act: () -> Unit): String {
        var ran = false
        f.open(TEXT) { Field(it) }
        val before = f.generation()
        f.select(WORD_END)
        f.answeredAfter(before, "the move's suggestion request never finished")
        val field = f.field as Field
        if (early) field.onRead = { Handler(Looper.getMainLooper()).postAtFrontOfQueue { act(); ran = true } }
        f.show()
        if (!early) h.main { act(); ran = true }
        h.instrumentation.waitForIdleSync()
        f.expect(ran, "the step's input never ran")
        val text = f.text()
        f.hide()
        f.close()
        return text
    }

    private fun type() = keyboard.inputEventDispatcher.sendDownUp(TextKeyData(code = KEY.code))

    /**
     * Records, as [name]'s booleans, whether the keyboard's cursor is not the field's, and whether the field's
     * composing region is not the word at its cursor.
     */
    private fun observe(receipt: JSONObject, name: String) {
        val content = editor.activeContent
        val field = f.field
        val composing = BaseInputConnection.getComposingSpanStart(field.text) to
            BaseInputConnection.getComposingSpanEnd(field.text)
        receipt.put("${name}_stale", content.offset + content.localSelection.start != field.selectionStart)
            .put("${name}_composing_off", composing != (0 to WORD_END))
    }

    /** Waits, holding the main thread, for the strip's words; takes the first, and returns it. */
    private fun take(receipt: JSONObject): String {
        val deadline = SystemClock.uptimeMillis() + WORDS_WAIT_MS
        while (NlpState.candidates.value.isEmpty() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(5)
        observe(receipt, "word")
        val candidate = NlpState.candidates.value.firstOrNull() ?: return ""
        keyboard.commitCandidate(candidate)
        return candidate.text.toString()
    }

    /** A field that tells [onRead], once, when the keyboard reads the text after its cursor. */
    private class Field(context: Context) : EditText(context) {
        @Volatile var onRead: (() -> Unit)? = null

        override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
            val connection = super.onCreateInputConnection(outAttrs) ?: return null
            return object : InputConnectionWrapper(connection, false) {
                override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? {
                    onRead?.also { onRead = null }?.invoke()
                    return super.getTextAfterCursor(n, flags)
                }
            }
        }
    }

    private companion object {
        /** Fixture text, never reported: two words, the cursor moved from the end to the end of the first. */
        const val TEXT = "hello wor"
        const val WORD_END = 5
        const val KEY = 'x'
        const val WORDS_WAIT_MS = 3000L
        val TYPED = TEXT.substring(0, WORD_END) + KEY + TEXT.substring(WORD_END)
    }
}
