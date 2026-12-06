package com.jtn0123.audiowhisper.settingsui

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo
import com.jtn0123.audiowhisper.rust.NlpOp
import com.jtn0123.audiowhisper.rust.NlpSnapshot
import com.jtn0123.audiowhisper.rust.WireFlag
import dev.patrickgold.florisboard.ime.nlp.NlpState

/**
 * The keyboard as the Other and Theme walk and its field steps see it (from SettingsOtherThemeDevice): shown on
 * the preview field, its own pixels once settled, what its strip shows, and hidden again.
 */
internal class SettingsKeyboardCapture(private val h: SettingsHarness) {
    /** The strip at a capture: words, actions, or a request still pending. */
    fun stripShows(): String {
        val snapshot = NlpState.call(NlpOp.SNAPSHOT)
        val generation = snapshot[NlpSnapshot.GENERATION]
        return when {
            NlpState.call(NlpOp.READY, generation, Long.MAX_VALUE.toString())[0] == WireFlag.TRUE -> "pending"
            snapshot[NlpSnapshot.EXPANDED] == "0" -> "words"
            else -> "actions"
        }
    }
    /** The keyboard on the preview field. */
    fun showOnPreview() {
        // The keyboard may have just hidden, as it does when a dialog opens. Shown again within about a
        // second of hiding, the keyboard never re-attaches its key surface and stays blank, accent or no
        // accent (owed: docs/stage4-other-theme.md), so this waits that out to keep the check on the accent.
        SystemClock.sleep(1500)
        val field = checkNotNull(h.nodes().firstOrNull { it.isEditable && h.label(it) == "Try out your setup" }) {
            "preview field absent"
        }
        check(field.performAction(Node.ACTION_CLICK))
        imeShown()
    }
    /**
     * The keyboard's own pixels, once its keys are drawn and two screenshots 150 ms apart agree:
     * the band at the bottom of the app's window that the keyboard's inset covers. (The
     * keyboard's window, and its input area, reach over the whole app, whose blinking cursor
     * would count as a change.) [drawnShades] is how many shades make it a drawn keyboard: a theme of flat colours,
     * Floris Day, draws its keys in fewer (about 350), so a caller that checks its labels itself passes 0.
     */
    fun keyboardPixels(capture: Int, drawnShades: Int = DRAWN_SHADES): IntArray {
        var last: IntArray? = null
        val shades = mutableListOf<Int>()
        repeat(30) {
            val r = Rect()
            h.main {
                val root = host().rootView
                val keyboard = root.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.ime())?.bottom ?: 0
                val at = IntArray(2).also(root::getLocationOnScreen)
                if (keyboard > 0) r.set(at[0], at[1] + root.height - keyboard, at[0] + root.width, at[1] + root.height)
            }
            if (!r.isEmpty) {
                val shot = checkNotNull(h.automation.takeScreenshot())
                val hardware = shot.config == Bitmap.Config.HARDWARE
                val soft = if (hardware) shot.copy(Bitmap.Config.ARGB_8888, false) else shot
                val pixels = IntArray(r.width() * r.height())
                soft.getPixels(pixels, 0, r.width(), r.left, r.top, r.width(), r.height())
                if (soft !== shot) soft.recycle()
                shot.recycle()
                // Drawn keys, not the blank window shown before the first frame: anti-aliased key
                // labels give a drawn keyboard several hundred shades (about 870 here), a blank
                // one only its background and the navigation icons' (about 250).
                val drawn = pixels.distinct().size.also(shades::add) >= drawnShades
                if (drawn && last?.contentEquals(pixels) == true) return pixels
                last = pixels
            }
            SystemClock.sleep(150)
        }
        h.lastStep = "keyboard capture $capture did not settle (shades ${shades.joinToString()})"
        error("the keyboard did not settle")
    }
    /** The keyboard hides itself, as its own hide key does. (UiAutomation's global Back does not reach it.) */
    fun hideIme() {
        h.main { checkNotNull(h.ime()).requestHideSelf(0) }
        h.waitFor("the keyboard did not hide") {
            var hidden = false
            h.main {
                hidden = h.ime()?.isInputViewShown != true &&
                    host().rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) != true
            }
            hidden
        }
    }
    /**
     * Where the keyboard draws its letter keys' labels, as its own accessibility nodes place the keys: the middle half
     * of each, clear of its corners, its hint and the gaps around it. Top to bottom, then left to right. Keys only:
     * the strip's words are buttons, and a word can be one letter too.
     */
    fun labelAreas(): List<Rect> {
        h.automation.clearCache()
        val root = h.automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root
        val out = mutableListOf<Rect>()
        fun walk(n: Node?) {
            if (n == null) return
            val label = n.text?.toString().orEmpty()
            if (n.className?.toString() == KEY && label.length == 1 && label[0].isLetter()) {
                val key = Rect().also(n::getBoundsInScreen)
                out += Rect(key).apply { inset(key.width() / 4, key.height() / 4) }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return out.sortedWith(compareBy({ it.top }, { it.left }))
    }
    /** The screen's pixels inside [areas], area after area, from one screenshot. */
    fun pixels(areas: List<Rect>): IntArray {
        val shot = checkNotNull(h.automation.takeScreenshot())
        val soft = if (shot.config == Bitmap.Config.HARDWARE) shot.copy(Bitmap.Config.ARGB_8888, false) else shot
        val off = areas.filterNot { it.left >= 0 && it.top >= 0 && it.right <= soft.width && it.bottom <= soft.height }
        if (off.isNotEmpty()) {
            h.lastStep = "key areas off the ${soft.width}x${soft.height} screen: ${off.joinToString()}"
            error(h.lastStep)
        }
        val out = IntArray(areas.sumOf { it.width() * it.height() })
        var at = 0
        for (r in areas) {
            soft.getPixels(out, at, r.width(), r.left, r.top, r.width(), r.height())
            at += r.width() * r.height()
        }
        if (soft !== shot) soft.recycle()
        shot.recycle()
        return out
    }
    fun difference(a: IntArray, b: IntArray): Double {
        check(a.size == b.size) { "the keyboard changed size" }
        return a.indices.count { a[it] != b[it] }.toDouble() / a.size
    }

    private fun imeShown() = h.awaitIme("the keyboard did not show", multiLine = false)
    private fun host() = h.views(RustSettingsView::class.java).single()

    private companion object {
        const val DRAWN_SHADES = 500
        /** The class the keyboard gives a key's node. */
        const val KEY = "android.inputmethodservice.Keyboard\$Key"
    }
}
