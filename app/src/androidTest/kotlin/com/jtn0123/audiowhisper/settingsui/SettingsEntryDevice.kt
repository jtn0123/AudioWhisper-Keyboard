package com.jtn0123.audiowhisper.settingsui

import android.app.Activity
import android.app.UiAutomation
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.patrickgold.florisboard.app.FlorisAppActivity
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.NotificationPermissionState
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/**
 * Every way into settings reaches FlorisAppActivity through Android and opens its Rust screen (E43,
 * docs/settings-entry-device.md). SettingsEntryTest hands the intents to the renderer on the JVM as the activity
 * would; here they are sent, so the activity's onCreate routes the one it starts with and onNewIntent each later one,
 * which `singleTask` delivers to the open activity, and a rotation recreates it on the screens it had, routing no
 * intent again. The intents are the ones stage4-compose-host.md lists: the launcher, the keyboard's settings action,
 * setup's return, the dictation and unknown links, and a `.flex` opened and shared, a provider's file of fixture
 * bytes, which the importer must read.
 *
 * Each case waits for the activity to have its intent, then records whether the screens Rust saves, bottom first, are
 * the ones it should open, and whether the activity was a new one or the open one. The receipt holds booleans only;
 * a failure names the cases and their screens.
 */
internal class SettingsEntryDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val prefs by FlorisPreferenceStore
    private val cases = JSONObject()
    private val failures = mutableListOf<String>()
    private var sent = 0
    private lateinit var file: Uri
    /** Where the app's FileProvider serves the fixture from, a folder closing settings empties (BackupWork.closed). */
    private val document = File(context.cacheDir, "backup-and-restore/aw-entry.flex")

    fun run(report: JSONObject) {
        h.awaitPreferences()
        val setUp = prefs.internal.isImeSetUp.get()
        val notifications = prefs.internal.notificationPermissionState.get()
        try {
            writeFixture()
            file = FileProvider.getUriForFile(context, "${context.packageName}.provider.file", document)
            setUp(true, NotificationPermissionState.GRANTED)
            fresh()
            later()
            setUp(false, NotificationPermissionState.GRANTED)
            setup()
        } finally {
            finish()
            h.automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            document.delete()
            setUp(setUp, notifications)
        }
        val importer = File(context.cacheDir, "importer")
        val end = SystemClock.uptimeMillis() + WAIT_MS
        while (!importer.list().isNullOrEmpty() && SystemClock.uptimeMillis() < end) SystemClock.sleep(40)
        cases.put("importer_left_nothing", importer.list().isNullOrEmpty())
        report.put("entry", cases)
        if (!cases.getBoolean("importer_left_nothing")) failures += "importer_left_nothing"
        h.lastStep = "an intent missed its screen: ${failures.joinToString()}"
        check(failures.isEmpty()) { h.lastStep }
    }

    /** Each intent as the one a new activity starts with: onCreate routes it. */
    private fun fresh() {
        start("launcher", launcher(), HOME)
        start("settings_action", settingsAction(), HOME)
        start("dictation_link", link(DICTATION), HOME, DICTATION)
        start("unknown_link", link(GONE), HOME, NOT_FOUND)
        start("flex_opened", opened(), HOME, IMPORTER)
        back("flex_opened_back", HOME)
        start("flex_shared", shared(), HOME, IMPORTER)
        back("flex_shared_back", HOME)
    }

    /**
     * Each intent reaching the open activity: onNewIntent routes it. Between them, a rotation there and back on the
     * bottom screen, where routing either link the activity was given again, the one it started with or the last,
     * would open another screen over it.
     */
    private fun later() {
        start("later_from", link(DICTATION), HOME, DICTATION)
        // The launcher's intent may only bring the task forward; delivered, a later intent with no link moves nothing.
        open("later_launcher", launcher(), HOME, DICTATION, delivered = false)
        open("later_settings_action", settingsAction(), HOME, DICTATION)
        open("later_unknown_link", link(GONE), HOME, DICTATION, NOT_FOUND)
        open("later_unknown_link_again", link("x"), HOME, DICTATION, NOT_FOUND)
        back("later_back", HOME, DICTATION)
        back("later_back_home", HOME)
        rotate("rotation", HOME)
        open("later_flex_opened", opened(), HOME, IMPORTER)
        back("later_flex_opened_back", HOME)
        open("later_flex_shared", shared(), HOME, IMPORTER)
        back("later_flex_shared_back", HOME)
        open("later_dictation_link", link(DICTATION), HOME, DICTATION)
    }

    /** Setup comes first until it is finished; its return, sent from the activity, leaves it where it was. */
    private fun setup() {
        start("setup_launcher", launcher(), SETUP)
        open("setup_return", setupReturn(), SETUP)
        open("setup_dictation_link", link(DICTATION), SETUP, DICTATION)
    }

    private fun launcher() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName(context.packageName, "dev.patrickgold.florisboard.SettingsLauncherAlias"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /** As FlorisImeService.launchSettings sends it. */
    private fun settingsAction() = Intent(context, FlorisAppActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** As SettingsSetup's RETURN sends it, from the activity. */
    private fun setupReturn() = Intent(context, FlorisAppActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** A settings link, resolved by the app's own `ui://` filter. */
    private fun link(route: String) = Intent(Intent.ACTION_VIEW, "ui://florisboard/$route".toUri())
        .setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun opened() = Intent(Intent.ACTION_VIEW).setDataAndType(file, MIME).setPackage(context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Android moves the stream into the intent's clip, where the activity reads it. */
    private fun shared() = Intent(Intent.ACTION_SEND).setType(MIME).putExtra(Intent.EXTRA_STREAM, file)
        .setPackage(context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Sends [intent] with no activity open, so a new one starts with it. */
    private fun start(name: String, intent: Intent, vararg screens: String) {
        finish()
        val before = runner.resumedActivity
        val mark = send(intent, from = null)
        record(name, screens, mark) { it !== before }
    }

    /** Sends [intent] to the open activity: setup's return from the activity itself, every other from outside it. */
    private fun open(name: String, intent: Intent, vararg screens: String, delivered: Boolean = true) {
        val before = live() ?: return fail(name, screens)
        val mark = send(intent, from = before.takeIf { name == "setup_return" })
        record(name, screens, mark.takeIf { delivered }) { it === before }
    }

    private fun send(intent: Intent, from: Activity?): Int {
        val mark = ++sent
        intent.putExtra(MARK, mark)
        // Each finish closed settings, which deletes the fixture's folder with Restore's copies in it
        // (BackupWork.closed), so the fixture is written again just before an intent hands it over (E124).
        if (intent.data == file || intent.hasExtra(Intent.EXTRA_STREAM)) writeFixture()
        h.main { (from ?: context).startActivity(intent) }
        return mark
    }

    private fun writeFixture() {
        checkNotNull(document.parentFile).mkdirs()
        document.writeBytes(FIXTURE.toByteArray())
    }

    /** Back from the open activity's top screen, as the system's Back does. */
    private fun back(name: String, vararg screens: String) {
        val before = live() ?: return fail(name, screens)
        h.main { before.onBackPressedDispatcher.onBackPressed() }
        record(name, screens, before.intent.getIntExtra(MARK, -1)) { it === before }
    }

    /** Turns the device, and back: each turn makes a new activity, which opens the stack the last one saved. */
    private fun rotate(name: String, vararg screens: String) {
        var activity = live() ?: return fail(name, screens)
        var matched = true
        for (rotation in listOf(UiAutomation.ROTATION_FREEZE_90, UiAutomation.ROTATION_FREEZE_0)) {
            val before = activity
            check(h.automation.setRotation(rotation)) { "$name: the device did not turn" }
            // The new activity is given the intent the last one had: onNewIntent set the latest it was sent.
            matched = matched && settled(screens, before.intent.getIntExtra(MARK, -1)) { it !== before }
            activity = live() ?: return fail(name, screens)
        }
        if (matched) cases.put(name, true) else fail(name, screens)
    }

    private fun record(name: String, screens: Array<out String>, mark: Int?, activity: (Activity) -> Boolean) {
        if (settled(screens, mark, activity)) cases.put(name, true) else fail(name, screens)
    }

    /** Records [name] as failed, with its screens and the live activity's, if one is open. */
    private fun fail(name: String, screens: Array<out String>) {
        cases.put(name, false)
        failures += "$name (wanted ${screens.joinToString("|")}, saw ${stack()?.joinToString("|") { shown(it) }})"
    }

    /**
     * Whether, within [WAIT_MS], a live activity that [activity] accepts has the intent marked [mark] and saves
     * [screens], and still does once the main thread is idle. With no [mark], nothing is delivered to wait for: it
     * waits [QUIET_MS] first.
     */
    private fun settled(screens: Array<out String>, mark: Int?, activity: (Activity) -> Boolean): Boolean {
        if (mark == null) SystemClock.sleep(QUIET_MS)
        fun now(): Boolean {
            val live = live() ?: return false
            val stack = stack() ?: return false
            val delivered = mark == null || live.intent.getIntExtra(MARK, -1) == mark
            return activity(live) && delivered && stack.size == screens.size &&
                stack.zip(screens).all { (open, want) -> open == want || want == IMPORTER && open.startsWith(want) }
        }
        val end = SystemClock.uptimeMillis() + WAIT_MS
        while (SystemClock.uptimeMillis() < end) {
            if (now()) {
                h.instrumentation.waitForIdleSync()
                return now()
            }
            SystemClock.sleep(40)
        }
        return false
    }

    private fun live(): FlorisAppActivity? = runner.resumedActivity?.takeUnless { it.isFinishing || it.isDestroyed }

    /** The screens the live activity's Rust host saves, bottom first, or null before it has one. */
    private fun stack(): List<String>? {
        var stack: List<String>? = null
        h.main { stack = live()?.let(::host)?.save()?.getOrNull(1)?.split("|") }
        return stack
    }

    private fun host(activity: Activity): RustSettingsView? {
        fun walk(view: View): RustSettingsView? = view as? RustSettingsView
            ?: (view as? ViewGroup)?.let { group ->
                (0 until group.childCount).firstNotNullOfOrNull { walk(group.getChildAt(it)) }
            }
        return walk(activity.window.decorView)
    }

    /** A screen's route for a failure, without the value of its query: the importer's workspace id or handle. */
    private fun shown(route: String) = route.substringBefore('=')

    private fun finish() {
        val open = live() ?: return
        h.main { open.finish() }
        h.waitFor("the settings activity did not finish") { open.isDestroyed }
    }

    private fun setUp(setUp: Boolean, notifications: NotificationPermissionState) = runBlocking {
        prefs.internal.isImeSetUp.set(setUp).getOrThrow()
        prefs.internal.notificationPermissionState.set(notifications).getOrThrow()
    }

    private companion object {
        const val MARK = "com.jtn0123.audiowhisper.settingsui.ENTRY_CASE"
        const val MIME = "application/vnd.florisboard.extension+zip"
        /** Fixture bytes, never reported: not an extension, so the importer's read of it fails. */
        const val FIXTURE = "not an extension"
        const val WAIT_MS = 8000L
        const val QUIET_MS = 500L
        const val HOME = "settings/home"
        const val SETUP = "setup"
        const val DICTATION = "settings/dictation"
        const val GONE = "settings/gone"
        const val NOT_FOUND = "settings/not-found"
        /** The importer once it has read the file it was handed into a workspace, which the route names. */
        const val IMPORTER = "ext/import/EXT_ANY?uuid="
    }
}
