package com.jtn0123.audiowhisper.settingsui

import android.Manifest
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.app.UiAutomation
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.FlorisApplication
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisAppActivity
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.NotificationPermissionState
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Setup's notification step on a device, with Android's own permission dialog (E24, docs/stage4-setup.md).
 *
 * The runner revokes the permission first and clears what an answer sets, so Android asks as on a first run. Each
 * [Case] then opens setup at the step and presses *Grant Permission*:
 *
 * * [Case.ROTATE] and [Case.DARK] recreate the activity while the dialog is open, by a rotation or by dark mode, then
 *   answer: *Allow* and *Don't allow*. The step must take the answer in the new activity.
 * * [Case.DISMISS] closes the dialog without an answer. A tap outside it must leave it open with nothing answered,
 *   as Android 16's dialog ignores one. Back must close it, and the step must then read as blocked and open the
 *   app's notification settings.
 *
 * The preferences, the rotation and dark mode are put back afterwards, and the runner puts the permission back. The
 * receipt names each step that passed by a boolean, and a failure names the step. No setting's value is reported.
 */
internal class SettingsSetupDevice(private val h: SettingsHarness, private val case: Case) {
    enum class Case { ROTATE, DARK, DISMISS }

    private val context = h.instrumentation.targetContext
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val prefs by FlorisPreferenceStore
    private val steps = JSONObject()
    private val grant = context.getString(R.string.setup__grant_notification_permission__btn)
    private val title = context.getString(R.string.setup__grant_notification_permission__title)
    private val allowed = context.getString(R.string.setup__notifications__allowed)
    private val off = context.getString(R.string.setup__notifications__off).substringBefore(" {app_name}")
    private val settings = context.getString(R.string.setup__notifications__settings_btn)
    private val finish = context.getString(R.string.setup__finish_up__title)
    private val start = context.getString(R.string.setup__finish_up__finish_btn)

    fun run(report: JSONObject) {
        // The app loads its preferences on a coroutine of its start, over whatever was set before: read or set
        // earlier, a preference is the default, and the test's own values are lost.
        val app = context.applicationContext as FlorisApplication
        h.waitFor(progress("settings_loaded")) { app.preferenceStoreLoaded.value }
        val setUp = prefs.internal.isImeSetUp.get()
        val notifications = prefs.internal.notificationPermissionState.get()
        val night = night()
        try {
            store(false, NotificationPermissionState.NOT_SET)
            h.launch("setup", ready = grant)
            step("unanswered", !granted() && !rationale())
            when (case) {
                Case.ROTATE -> recreated({ h.automation.setRotation(UiAutomation.ROTATION_FREEZE_90) }, allow = true)
                Case.DARK -> recreated({ shell("cmd uimode night ${flipped(night)}") }, allow = false)
                Case.DISMISS -> dismissed()
            }
        } finally {
            // A failure names its step; what is undone here leaves that name in place.
            val failedAt = h.lastStep
            if (button(ALLOW) != null) h.automation.performGlobalAction(GLOBAL_ACTION_BACK)
            if (h.others().firstOrNull()?.packageName == SETTINGS) h.automation.performGlobalAction(GLOBAL_ACTION_BACK)
            // Closed first: put back under a live activity, the rotation or dark mode would make another, which the
            // next case's launch would find in its place.
            close()
            h.automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            if (night() != night) shell("cmd uimode night $night")
            store(setUp, notifications)
            h.lastStep = failedAt
        }
        report.put("setup", steps)
    }

    /** The dialog open while [change] recreates the activity, then answered: *Allow* or *Don't allow*. */
    private fun recreated(change: () -> Unit, allow: Boolean) {
        val first = asked()
        val made = runner.created
        change()
        see("recreated") { runner.created > made && button(ALLOW) != null }
        step("unanswered_before", stored() == NotificationPermissionState.NOT_SET)
        h.press(checkNotNull(button(if (allow) ALLOW else DENY)))
        val answer = if (allow) NotificationPermissionState.GRANTED else NotificationPermissionState.DENIED
        see("answer_stored") { button(ALLOW) == null && stored() == answer }
        h.activity = runner.resumedActivity
        step("answered_in_new", h.activity != null && h.activity !== first)
        step("permission", granted() == allow && rationale() == !allow)
        see("moved_on") { anywhere { header(finish)?.isClickable == false } }
        open()
        // Allowed, the step says so; denied while Android would ask again, it keeps its button.
        see("step_reads") {
            if (allow) anywhere { shows(allowed) }
            else anywhere { shows(grant) } && anywhere { starts(off) } && !anywhere { shows(settings) }
        }
    }

    /** The dialog closed unanswered: a tap outside leaves it open; Back closes it, and the step reads as blocked. */
    private fun dismissed() {
        val first = asked()
        val dialog = h.others().map { Rect().also(it::getBoundsInScreen) }.filter { !it.isEmpty }
            .filter { it.top > 0 }.minBy { it.top }
        h.tapAt(dialog.exactCenterX(), dialog.top / 2f)
        SystemClock.sleep(OUTSIDE_MS)
        step("outside_kept", button(ALLOW) != null && stored() == NotificationPermissionState.NOT_SET)
        h.automation.performGlobalAction(GLOBAL_ACTION_BACK)
        see("back_closed") { button(ALLOW) == null && stored() == NotificationPermissionState.DENIED }
        h.activity = runner.resumedActivity ?: first
        step("permission", !granted() && !rationale())
        see("moved_on") { anywhere { header(finish)?.isClickable == false } }
        open()
        see("blocked") { anywhere { starts(off) } && anywhere { shows(settings) } && !anywhere { shows(grant) } }
        h.top()
        h.reveal(settings)
        h.click(settings)
        see("notification_settings") {
            val nodes = h.others()
            nodes.firstOrNull()?.packageName == SETTINGS && nodes.any { h.label(it).contains(appName()) }
        }
        h.automation.performGlobalAction(GLOBAL_ACTION_BACK)
        see("returned") { h.others().isEmpty() && anywhere { shows(settings) } }
    }

    /** Finishes the live settings activity and waits until it is gone. */
    private fun close() {
        val live = runner.resumedActivity ?: h.activity
        h.activity = null
        if (live == null) return
        h.main { live.finish() }
        h.waitFor("the setup activity did not finish") { var gone = false; h.main { gone = live.isDestroyed }; gone }
    }

    /** Presses *Grant Permission* on the open step: Android's dialog must show. Returns the activity it was in. */
    private fun asked(): FlorisAppActivity? {
        val first = h.activity
        see("step_open") { shows(grant) && !shows(start) }
        h.click(grant)
        see("dialog") { button(ALLOW) != null && button(DENY) != null }
        return first
    }

    /** Opens the notification step again by its header, once the answer moved setup on. */
    private fun open() {
        check(anywhere { header(title)?.isClickable == true }) { "the step's header is not there" }
        check(checkNotNull(header(title)).performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "the header refused" }
    }

    /** The header of the step titled [step], when it is on screen: a button, unless it is the open step. */
    private fun header(step: String) = h.nodes().firstOrNull { h.label(it).endsWith(step) }

    /**
     * Whether [test] holds at some scroll of the screen, from the top down: a rotated screen is short, and what a
     * step says can be below the fold. It stops where [test] held, or at the bottom.
     */
    private fun anywhere(test: () -> Boolean): Boolean {
        h.top()
        repeat(SCROLLS) { if (test()) return true; if (!h.scroll(true)) return test() }
        return test()
    }

    /** Android's permission dialog's button [id], while it is open. */
    private fun button(id: String): AccessibilityNodeInfo? =
        h.others().firstOrNull { it.viewIdResourceName?.endsWith(":id/$id") == true }

    private fun granted() = ContextCompat.checkSelfPermission(context, NOTIFY) == PackageManager.PERMISSION_GRANTED

    private fun rationale(): Boolean {
        val live = runner.resumedActivity ?: h.activity ?: return false
        var shown = false
        h.main { shown = ActivityCompat.shouldShowRequestPermissionRationale(live, NOTIFY) }
        return shown
    }

    private fun stored() = prefs.internal.notificationPermissionState.get()

    private fun store(setUp: Boolean, notifications: NotificationPermissionState) = runBlocking {
        prefs.internal.isImeSetUp.set(setUp).getOrThrow()
        prefs.internal.notificationPermissionState.set(notifications).getOrThrow()
    }

    private fun appName() = context.applicationInfo.loadLabel(context.packageManager).toString()

    /** The other of light and dark, from [night]: dark unless it is dark already. */
    private fun flipped(night: String) = if (night == "yes") "no" else "yes"

    /** Dark mode as `cmd uimode night` reports it: yes, no, or auto. Kept to put back, never reported. */
    private fun night() = shell("cmd uimode night").decodeToString().substringAfter(':').trim()

    /** Waits until [condition] holds and the screen has settled, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor(progress(name), condition = condition)
        h.settle("setup:$name did not settle")
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the case and step, after how many passed. */
    private fun progress(name: String) = "setup-${case.name.lowercase()}:$name after ${steps.length()}"

    /** Whether every one of [labels] is a line of a node's label on screen, or a part of one after a comma. */
    private fun shows(vararg labels: String): Boolean {
        val lines = h.nodes().flatMap { node -> h.label(node).split('\n').flatMap { it.split(", ") } }.toSet()
        return labels.all(lines::contains)
    }

    /** Whether a node's label on screen starts with [text]. */
    private fun starts(text: String) = h.nodes().any { h.label(it).startsWith(text) }

    private fun shell(command: String): ByteArray =
        ParcelFileDescriptor.AutoCloseInputStream(h.automation.executeShellCommand(command)).use { it.readBytes() }

    private companion object {
        const val NOTIFY = Manifest.permission.POST_NOTIFICATIONS
        const val ALLOW = "permission_allow_button"
        const val DENY = "permission_deny_button"
        const val SETTINGS = "com.android.settings"
        /** How long a tap outside the dialog is given to close it, which it must not. */
        const val OUTSIDE_MS = 1500L
        /** More scrolls than setup's screen takes, rotated. */
        const val SCROLLS = 12
    }
}
