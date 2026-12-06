package com.jtn0123.audiowhisper.settingsui

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager

/**
 * TalkBack, switched on around a few steps of a walk when the runner asks with `-e talkback 1`, so that its log holds
 * what it read for them (E114). On for a whole walk, it stopped `file-choice` at the walk's second source set, where
 * the walk drags the editor's list. The two settings it changes are put back as they were, and never read out.
 */
internal class SettingsTalkBack(private val h: SettingsHarness) {
    private val asked = (h.instrumentation as SettingsInstrumentation).options.getString("talkback") == "1"
    private val manager = h.instrumentation.targetContext.getSystemService(AccessibilityManager::class.java)

    /** [block] run with TalkBack on, when asked for; otherwise just run. */
    fun <T> around(block: () -> T): T {
        if (!asked) return block()
        val before = KEYS.associateWith { shell("settings get secure $it").trim() }
        shell("settings put secure $SERVICES $TALKBACK")
        shell("settings put secure $ENABLED 1")
        try {
            h.waitFor("TalkBack did not start") { running() }
            SystemClock.sleep(SETTLE_MS)
            return block()
        } finally {
            for ((key, value) in before) {
                shell(if (value == "null") "settings delete secure $key" else "settings put secure $key $value")
            }
            h.waitFor("TalkBack did not stop") { !running() }
        }
    }

    private fun running() = manager.isTouchExplorationEnabled && manager
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { it.id == TALKBACK }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(h.automation.executeShellCommand(command)).use { it.readBytes() }
            .decodeToString()

    private companion object {
        const val SERVICES = "enabled_accessibility_services"
        const val ENABLED = "accessibility_enabled"
        val KEYS = listOf(SERVICES, ENABLED)
        const val TALKBACK = "com.google.android.marvin.talkback/.TalkBackService"
        /** TalkBack's first announcement, as it starts, is over before the steps begin. */
        const val SETTLE_MS = 2000L
    }
}
