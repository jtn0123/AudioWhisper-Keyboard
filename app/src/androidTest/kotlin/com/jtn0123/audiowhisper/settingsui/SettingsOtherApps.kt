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
    val down = SystemClock.uptimeMillis()
    finger(down, MotionEvent.ACTION_DOWN, x, y)
    SystemClock.sleep(TAP_MS)
    finger(down, MotionEvent.ACTION_UP, x, y)
}

/**
 * Drags a finger at [x] from [fromY] to [toY], then holds it still before lifting it, so that a list moves by the
 * distance dragged and does not fling on.
 */
internal fun SettingsHarness.dragAt(x: Float, fromY: Float, toY: Float) {
    val down = SystemClock.uptimeMillis()
    finger(down, MotionEvent.ACTION_DOWN, x, fromY)
    for (step in 1..DRAG_STEPS) {
        SystemClock.sleep(FRAME_MS)
        finger(down, MotionEvent.ACTION_MOVE, x, fromY + (toY - fromY) * step / DRAG_STEPS)
    }
    SystemClock.sleep(HOLD_MS)
    finger(down, MotionEvent.ACTION_MOVE, x, toY)
    finger(down, MotionEvent.ACTION_UP, x, toY)
}

/**
 * Holds a finger down at ([x], [y]) while [block] runs, then cancels the touch: a long press that leaves its popup
 * open for [block] to read, and chooses nothing.
 */
internal fun <T> SettingsHarness.holdAt(x: Float, y: Float, block: () -> T): T {
    val down = SystemClock.uptimeMillis()
    finger(down, MotionEvent.ACTION_DOWN, x, y)
    try {
        return block()
    } finally {
        finger(down, MotionEvent.ACTION_CANCEL, x, y)
    }
}

/** One touch event of a finger that went down at [down], at ([x], [y]). */
private fun SettingsHarness.finger(down: Long, action: Int, x: Float, y: Float) {
    val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
    val point = MotionEvent.PointerCoords().also { it.x = x; it.y = y; it.pressure = 1f }
    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(finger), arrayOf(point),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    check(automation.injectInputEvent(event, true)) { "the touch was refused" }
    event.recycle()
}

private const val TAP_MS = 60L
private const val DRAG_STEPS = 12
private const val FRAME_MS = 16L
/** Long enough that no move is left for a fling to be measured from. */
private const val HOLD_MS = 300L
