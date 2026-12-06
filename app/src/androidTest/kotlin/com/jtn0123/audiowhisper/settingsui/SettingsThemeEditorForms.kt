package com.jtn0123.audiowhisper.settingsui

import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo as Node
import kotlin.math.abs

/**
 * The Rust theme editor's rules and sheets, driven through its accessibility nodes as a person's taps would drive them
 * (E32): a rule found and scrolled to the top of the list, a button on a rule's or a source set's row, and the *Add
 * rule* and *Add property* sheets with their dropdowns.
 */
internal class SettingsThemeEditorForms(private val h: SettingsHarness) {
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val density = h.instrumentation.targetContext.resources.displayMetrics.density
    private val accessibility = h.instrumentation.targetContext.getSystemService(AccessibilityManager::class.java)

    /** [label] on a Rust screen in [activity], the resumed one: the extension editor's, or the theme editor's own. */
    fun on(activity: String, label: String) = h.waitFor("$label is not on $activity") {
        h.activity = runner.resumedActivity
        runner.resumedActivity?.javaClass?.simpleName == activity &&
            h.views(RustSettingsView::class.java).size == 1 && h.find(label) != null
    }

    /**
     * The rule headed [label], scrolled to the top of the list so that its rows below it are on screen: a page at a
     * time until it shows, then dragged up. The list's own scroll moves a page, which can leave a rule cut in two.
     */
    fun toTop(label: String): Node {
        h.top()
        h.reveal(label)
        repeat(DRAGS) {
            val list = bounds(h.nodes().filter { it.isScrollable }.maxBy { area(it) })
            val off = bounds(header(label)).top - list.top - px(MARGIN_DP)
            if (off < px(MARGIN_DP)) return header(label)
            val from = (list.top + px(MARGIN_DP) + off).toFloat()
            h.dragAt(list.left + px(EDGE_DP).toFloat(), from, (list.top + px(MARGIN_DP)).toFloat())
            h.settle("$label did not settle at the top")
        }
        return header(label)
    }

    /** The clickable node labelled [label] on [anchor]'s row: a rule's or a source set's buttons share its line. */
    fun onRow(anchor: Node, label: String): Node {
        val y = bounds(anchor).exactCenterY()
        val near = h.nodes().filter { h.label(it) == label && it.isClickable }
            .minByOrNull { abs(bounds(it).exactCenterY() - y) }
        check(near != null && abs(bounds(near).exactCenterY() - y) < px(ROW_DP)) { "$label is not on its row" }
        return near
    }

    /** The `@font` rules' source sets on screen, top to bottom: the theme copied has no `@font` rule of its own. */
    fun sets(): List<Node> = h.nodes().filter { h.label(it) == SOURCE_SET }.sortedBy { bounds(it).top }

    /** Clicks [node], a button of the editor's. */
    fun press(node: Node) = check(node.performAction(Node.ACTION_CLICK)) { "${h.label(node)} refused" }

    /**
     * Clicks [node] as TalkBack reaches it: its accessibility focus moved there first, which TalkBack reads it by, as
     * a swipe or a touch would move it, and then the click its double tap sends (E114). With TalkBack on, the click
     * waits as a person's double tap does, until TalkBack has read the node: TalkBack reads a node a little after its
     * focus, so a click at once would have it read whatever the screen the click opens has put in its place.
     */
    private fun explore(node: Node) {
        node.performAction(Node.ACTION_CLEAR_ACCESSIBILITY_FOCUS)
        Log.i(HEARD, "focus ${h.label(node)}")
        check(node.performAction(Node.ACTION_ACCESSIBILITY_FOCUS)) { "${h.label(node)} refused the focus" }
        h.waitFor("${h.label(node)} did not take the focus") { node.refresh() && node.isAccessibilityFocused }
        if (accessibility.isTouchExplorationEnabled) SystemClock.sleep(READ_MS)
        press(node)
        Log.i(HEARD, "clicked ${h.label(node)}")
    }

    /** *Add rule*'s sheet: an `@font` rule named [name], added. */
    fun addFontRule(name: String) {
        h.click(ADD_RULE)
        h.waitFor("the add rule sheet did not open") { h.find(KIND) != null && h.find(ADD) != null }
        choose(KIND, FONT)
        h.waitFor("the font name field did not show") { field(FONT_NAME) != null }
        val text = Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, name) }
        check(checkNotNull(field(FONT_NAME)).performAction(Node.ACTION_SET_TEXT, text)) { "the font name refused" }
        h.click(ADD)
        h.waitFor("the font rule was not added") { closed(KIND) }
    }

    /**
     * *Add property*'s sheet, opened by [button]: the property [name], its value of the kind [kind], and [value]
     * chosen from that kind's list, then added.
     */
    fun addProperty(button: Node, name: String, kind: String, value: String) {
        press(button)
        h.waitFor("the add property sheet did not open") { h.find(PROPERTY) != null && h.find(ADD) != null }
        choose(PROPERTY, name)
        choose(VALUE, kind)
        // No title shows over the list of values, but it has a name (E114).
        h.waitFor("the value's list did not show by its name") { valued() != null }
        explore(checkNotNull(valued()))
        pick(value)
        h.click(ADD)
        h.waitFor("the property was not added") { closed(PROPERTY) }
    }

    /**
     * *Add property*'s sheet, opened by [button], with [name] a static colour (E114): its dropdown, found by its name,
     * opens the colour picker, and the picker's OK sets the colour. Cancel then leaves the rule as it was. Whether the
     * dropdown showed a colour after OK.
     */
    fun colourValue(button: Node, name: String): Boolean {
        press(button)
        h.waitFor("the add property sheet did not open") { h.find(PROPERTY) != null && h.find(ADD) != null }
        choose(PROPERTY, name)
        choose(VALUE, SOLID)
        h.waitFor("the colour did not show by its name") { valued() != null }
        explore(checkNotNull(valued()))
        h.waitFor("the colour picker did not open") { h.find(OK) != null }
        h.click(OK)
        h.waitFor("the colour picker did not close") { h.find(OK) == null && h.find(ADD) != null }
        val chosen = valued()?.stateDescription?.isNotBlank() == true
        h.click(CANCEL)
        h.waitFor("the colour's sheet did not close") { closed(PROPERTY) }
        return chosen
    }

    /** The dropdown labelled [dropdown] opened, and [entry] chosen from its list. */
    private fun choose(dropdown: String, entry: String) {
        h.click(dropdown)
        pick(entry)
        h.waitFor("$dropdown did not close") { h.find(dropdown) != null && h.find(ADD) != null }
    }

    /** [entry] chosen from an open dropdown's list. */
    private fun pick(entry: String) {
        h.waitFor("the list did not open for $entry") { h.find(CANCEL) != null && h.find(ADD) == null }
        h.reveal(entry)
        h.click(entry)
        h.waitFor("the list did not close for $entry") { h.find(ADD) != null }
    }

    /**
     * The sheet whose dropdown is [dropdown] closed, back on the list. *Add rule* is no sign of that: it heads the
     * list, and a rule scrolled to the top has taken it off screen.
     */
    private fun closed(dropdown: String) = h.find(dropdown) == null && h.find(ADD) == null

    /** The value's dropdown or colour, found by its name: buttons, where a typed value's field is an edit. */
    private fun valued(): Node? =
        h.nodes().singleOrNull { it.isClickable && !it.isEditable && h.label(it) == VALUE_NAME }

    private fun field(hint: String): Node? = h.nodes().firstOrNull { it.isEditable && h.label(it) == hint }

    private fun header(label: String): Node = checkNotNull(h.find(label)) { "$label is not on screen" }

    private fun bounds(n: Node) = Rect().also(n::getBoundsInScreen)
    private fun area(n: Node) = bounds(n).let { it.width().toLong() * it.height() }
    private fun px(dp: Int) = (dp * density).toInt()

    companion object {
        const val ADD_RULE = "Add rule"
        const val ADD_SET = "Add source set"
        const val ADD_PROPERTY = "Add property"
        const val MOVE_UP = "Move up"
        const val SOURCE_SET = "Source set"
        const val ADD = "Add"
        const val CANCEL = "Cancel"
        const val KIND = "Element / Annotation"
        const val FONT = "Font"
        const val FONT_NAME = "Font name"
        const val PROPERTY = "Property name"
        const val VALUE = "Property value"
        /** The name of the value's dropdown, colour or field, under [VALUE]'s title. */
        const val VALUE_NAME = "Value"
        /** The log tag of [explore]'s marks, which a TalkBack run reads its log against. */
        const val HEARD = "SettingsHeard"
        /**
         * How long TalkBack is given to read a node before its click. It starts within a tenth of a second, but reads
         * the node's state before its name, and a colour's took it longer than 1.5 s.
         */
        const val READ_MS = 4000L
        const val SOLID = "Solid color"
        const val OK = "OK"
        /** How far below the list's top a rule is brought, and the most it may sit below that. */
        const val MARGIN_DP = 16
        /** Where the drag is made: in the list's margin, left of its cards and their buttons. */
        const val EDGE_DP = 8
        /** How far from a row's middle its buttons' middles may be: half a row's height. */
        const val ROW_DP = 24
        const val DRAGS = 3
    }
}
