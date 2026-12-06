package com.jtn0123.audiowhisper.settingsui

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/*
 * Another app's window over settings, as the device tests that go through Android's own apps drive it: the system's
 * picker, the Files app and *Open with* (E37, E113).
 */

/** The visible nodes of the topmost app window when it is another app's: the picker, Files or *Open with*. */
internal fun SettingsHarness.others(): List<AccessibilityNodeInfo> {
    automation.clearCache()
    val root = automation.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .sortedByDescending { it.layer }.firstNotNullOfOrNull { it.root }
    if (root == null || root.packageName?.toString() == instrumentation.targetContext.packageName) return emptyList()
    val out = mutableListOf<AccessibilityNodeInfo>()
    fun walk(node: AccessibilityNodeInfo?) {
        if (node == null) return
        if (node.isVisibleToUser) out += node
        for (i in 0 until node.childCount) walk(node.getChild(i))
    }
    walk(root)
    return out
}

/** Clicks [node], a button of another app's. */
internal fun SettingsHarness.press(node: AccessibilityNodeInfo) {
    check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "another app's button refused" }
}

/** Taps [node]'s middle as a finger would: an accessibility click on a Files row leaves it closed. */
internal fun SettingsHarness.tap(node: AccessibilityNodeInfo) {
    val at = Rect().also(node::getBoundsInScreen)
    tapAt(at.exactCenterX(), at.exactCenterY())
}

/** Taps the screen at ([x], [y]) as a finger would, whatever is there: outside a dialog, for one. */
internal fun SettingsHarness.tapAt(x: Float, y: Float) {
    val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
    val point = MotionEvent.PointerCoords().also { it.x = x; it.y = y; it.pressure = 1f }
    val down = SystemClock.uptimeMillis()
    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        if (action == MotionEvent.ACTION_UP) SystemClock.sleep(TAP_MS)
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(finger), arrayOf(point),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        check(automation.injectInputEvent(event, true)) { "the tap was refused" }
        event.recycle()
    }
}

private const val TAP_MS = 60L
