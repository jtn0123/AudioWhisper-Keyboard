package com.jtn0123.audiowhisper.settingsui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import com.jtn0123.audiowhisper.rust.NlpOp
import com.jtn0123.audiowhisper.rust.NlpSnapshot
import com.jtn0123.audiowhisper.rust.WireFlag
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.ime.nlp.NlpState
import kotlinx.coroutines.runBlocking

/**
 * The field steps' fixture (SettingsFieldUpdateDevice, SettingsFieldSelectionDevice): an [EditText] focused in a
 * dialog that keeps the keyboard hidden, with input started on it, so a step can move its cursor before the keyboard
 * shows; and the suggestion session's state, read as the strip reads it. Its text is fixture text, never reported.
 */
internal class SettingsHiddenField(private val h: SettingsHarness, private val name: String) {
    private val prefs by FlorisPreferenceStore
    private val imm = checkNotNull(h.instrumentation.targetContext.getSystemService(InputMethodManager::class.java))
    private var dialog: Dialog? = null
    lateinit var field: EditText
        private set
    /** With [open]'s pair, a second field below [field], holding the same text. */
    lateinit var other: EditText
        private set

    /** Runs [block] with suggestions and the strip on, then closes the field and puts both back. */
    fun <T> use(block: () -> T): T {
        val suggestions = prefs.suggestion.enabled.get()
        val strip = prefs.smartbar.enabled.get()
        setPrefs(suggestions = true, strip = true)
        try {
            return block()
        } finally {
            close()
            setPrefs(suggestions, strip)
        }
    }

    /**
     * A field made by [make] holding [text], [selection] selected (by default the cursor at its end), focused with the
     * keyboard hidden, input started; and, with [pair], [other] below it, made the same way.
     */
    fun open(
        text: String,
        pair: Boolean = false,
        selection: Pair<Int, Int> = text.length to text.length,
        make: (Activity) -> EditText = { EditText(it) },
    ) {
        h.main {
            val activity = checkNotNull(h.activity)
            val made = {
                make(activity).apply {
                    id = View.generateViewId()
                    setText(text)
                    setSelection(selection.first, selection.second)
                }
            }
            field = made()
            val content = if (!pair) field else LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                other = made()
                addView(field)
                addView(other)
            }
            dialog = Dialog(activity).apply {
                setContentView(content)
                window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                show()
            }
        }
        h.waitFor("the $name field never had window focus") { field.hasWindowFocus() }
        h.main { field.requestFocus() }
        // As SettingsHarness.awaitIme: a keyboard bound under 3 s ago serves no field until input starts again.
        var nudged = SystemClock.uptimeMillis()
        var seen = ""
        try {
            h.waitFor("input never started for the $name field") {
                var started = false
                h.main {
                    val ime = h.ime()
                    if (ime == null && SystemClock.uptimeMillis() - nudged >= 3500) {
                        nudged = SystemClock.uptimeMillis()
                        imm.restartInput(field)
                    }
                    val ours = ime?.currentInputEditorInfo?.fieldId == field.id
                    seen = "service=${ime != null} started=${ime?.currentInputStarted} " +
                        "shown=${ime?.isInputViewShown} ours=$ours focused=${field.isFocused} " +
                        "window=${field.hasWindowFocus()}"
                    started = ime != null && ime.currentInputStarted && !ime.isInputViewShown && ours
                }
                started
            }
        } catch (error: IllegalStateException) {
            h.lastStep = "${h.lastStep} ($seen)"
            throw IllegalStateException(h.lastStep, error)
        }
        h.instrumentation.waitForIdleSync()
    }

    /** A check whose failure the receipt names: it reports the harness's last step, not the message. */
    fun expect(condition: Boolean, step: String) {
        h.lastStep = step
        check(condition) { step }
    }

    /** Selects from [start] to [end]: by default, puts the cursor at [start]. */
    fun select(start: Int, end: Int = start) {
        h.main { field.setSelection(start, end) }
        h.instrumentation.waitForIdleSync()
    }

    /** The field's text, which the caller compares and never reports. */
    fun text(): String {
        var text = ""
        h.main { text = field.text.toString() }
        return text
    }

    fun show() {
        h.main { imm.showSoftInput(field, 0) }
        awaitShown()
    }

    /** Asks for the keyboard and returns at once: for a step that holds something the show needs. */
    fun requestShow() {
        Handler(Looper.getMainLooper()).post { imm.showSoftInput(field, 0) }
    }

    fun awaitShown() {
        h.waitFor("the keyboard did not show for the $name field") { shown() }
        h.instrumentation.waitForIdleSync()
    }

    /** Moves focus to [to], with the keyboard shown, and waits until the keyboard's view has started on it. */
    fun moveTo(to: EditText) {
        h.main { to.requestFocus() }
        h.waitFor("the keyboard's view did not start on the $name field's other") {
            var started = false
            h.main {
                val ime = h.ime()
                started = ime != null && ime.isInputViewShown && ime.currentInputEditorInfo?.fieldId == to.id
            }
            started
        }
        h.instrumentation.waitForIdleSync()
    }

    fun hide() {
        h.main { imm.hideSoftInputFromWindow(field.windowToken, 0) }
        h.waitFor("the keyboard did not hide from the $name field") { !shown() }
        h.instrumentation.waitForIdleSync()
    }

    private fun shown(): Boolean {
        var shown = false
        h.main { shown = h.ime()?.isInputViewShown == true }
        return shown
    }

    fun close() {
        h.main { dialog?.dismiss(); dialog = null }
        h.instrumentation.waitForIdleSync()
    }

    private fun setPrefs(suggestions: Boolean, strip: Boolean) = runBlocking {
        prefs.suggestion.enabled.set(suggestions).getOrThrow()
        prefs.smartbar.enabled.set(strip).getOrThrow()
    }

    /** Waits until the session's generation has moved past [before] and nothing is pending. */
    fun answeredAfter(before: String, stage: String) = h.waitFor(stage, 5000) {
        val now = generation()
        now != before && !pending(now)
    }

    /** Waits until the strip shows the answer to the session's current request, and returns its candidate count. */
    fun words(stage: String): Int {
        var count = 0
        h.waitFor(stage, 5000) {
            val snapshot = NlpState.call(NlpOp.SNAPSHOT)
            val answered = !pending(snapshot[NlpSnapshot.GENERATION]) && snapshot[NlpSnapshot.EXPANDED] == "0"
            count = if (answered) snapshot[NlpSnapshot.COUNT].toInt() else 0
            count > 0
        }
        return count
    }

    fun generation(): String = NlpState.call(NlpOp.SNAPSHOT)[NlpSnapshot.GENERATION]

    private fun pending(generation: String) =
        NlpState.call(NlpOp.READY, generation, Long.MAX_VALUE.toString())[0] == WireFlag.TRUE
}

/**
 * A field that tells [onRead], once, when the keyboard reads the text after its cursor: once the field has
 * settled, only the start of the keyboard's view does.
 */
internal class SettingsReadField(context: Context) : EditText(context) {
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
