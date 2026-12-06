package com.jtn0123.audiowhisper.settingsui

import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.cacheManager
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A folder's *Add* in the extension editor, through Android's own picker, answered with a document of the wrong type
 * (E113, docs/extension-editor-device.md).
 *
 * The files screen asks the picker for the folder's media types, and the picker offers only those. A picker in
 * another app need not keep to them. [WrongTypePicker], in this test package, answers with a text file of the app's
 * own, and it is reached as a person reaches one, from the picker's list of other apps. *Add* on Fonts must then check
 * the document's type again with `ContentResolver.getType`, and copy nothing. The test waits for the add's answer,
 * then checks that the workspace holds no new file, that the toast said why, and that the import sheet stayed.
 *
 * Nothing is saved: the editor is cancelled, and a workspace a failure left is deleted. The receipt names each step
 * that passed by a boolean, and a failure names the step. File names are compared, never reported.
 */
internal class SettingsExtAddDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val steps = JSONObject()
    /** The document [WrongTypePicker] hands back: the file provider's `backup` is cache/backup-and-restore. */
    private val document = File(context.cacheDir, "backup-and-restore/${WrongTypePicker.NAME}")
    private val wrongType = context.getString(R.string.settings__ext_editor__wrong_type)
    /** Whether Android has shown the toast for a document of the wrong type. */
    private val told = AtomicBoolean()
    /** The package of Android's picker, once seen. */
    private var picker: String? = null

    fun run(report: JSONObject) {
        h.launch("ext/list/EXT_THEME", ready = THEMES)
        val before = workspaces()
        h.automation.setOnAccessibilityEventListener { event ->
            val toast = event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
            // The toast's text is one of the event's, beside what its icon says.
            if (toast && event.text.any { it.toString() == wrongType }) told.set(true)
        }
        try {
            checkNotNull(document.parentFile).mkdirs()
            document.writeText(FIXTURE)
            add(before)
        } finally {
            // A failure names its step; what is undone here leaves that name in place.
            val failedAt = h.lastStep
            h.automation.setOnAccessibilityEventListener(null)
            if (h.others().isNotEmpty()) picker?.let { shell("am force-stop $it") }
            (runner.resumedActivity ?: h.activity)?.let { live -> h.main { live.finish() } }
            h.activity = null
            for (left in workspaces() - before) left.deleteRecursively()
            document.delete()
            h.lastStep = failedAt
        }
        report.put("editor_add", steps)
    }

    private fun add(before: Set<File>) {
        h.click(CREATE)
        see("editor_open") { shows(SAVE, FILES) && workspaces().size == before.size + 1 }
        val workspace = (workspaces() - before).single()
        h.click(FILES)
        see("files") { shows(FONTS, IMAGES) }
        // Fonts' Add is the first: Fonts is the folder above Images.
        val fontsAdd = h.nodes().filter { h.label(it) == ADD && it.isClickable }.minBy { top(it) }
        check(fontsAdd.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Add refused" }
        see("picker") { h.others().any { h.label(it) == ROOTS } }
        picker = h.others().first().packageName?.toString()
        h.press(h.others().first { h.label(it) == ROOTS && it.isClickable })
        see("picker_lists") { h.others().any { h.label(it) == PICKER } }
        h.tap(h.others().filter { h.label(it) == PICKER }.minBy { area(it) })
        see("named") { shows(IMPORT_FILE) && h.nodes().any { it.isEditable && it.text?.toString() == NAME } }
        h.activity = runner.resumedActivity ?: h.activity
        val files = files(workspace)
        h.click(ADD)
        see("answered") { told.get() || !shows(IMPORT_FILE) }
        step("nothing_copied", files(workspace) == files)
        step("told", told.get())
        step("sheet_kept", shows(IMPORT_FILE))
        h.click(CANCEL)
        see("sheet_closed") { shows(FONTS, IMAGES) && !shows(IMPORT_FILE) }
        h.back()
        see("editor_back") { shows(SAVE, FILES) }
        h.click(CANCEL)
        see("cancel_closed") { shows(CREATE) && workspaces() == before }
    }

    /** Every file in [workspace], by its path there: the extension's own and Add's part alike. */
    private fun files(workspace: File): Set<String> =
        workspace.walk().filter(File::isFile).map { it.relativeTo(workspace).path }.toSet()

    /** The editor's workspaces, wherever `CacheManager` keeps them. */
    private fun workspaces(): Set<File> =
        context.cacheManager().value.themeExtEditor.dir.listFiles().orEmpty().filter(File::isDirectory).toSet()

    private fun top(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen).top

    private fun area(node: AccessibilityNodeInfo) =
        Rect().also(node::getBoundsInScreen).let { it.width().toLong() * it.height() }

    /** Waits until [condition] holds and the screen has settled, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor(progress(name), condition = condition)
        h.settle("editor_add:$name did not settle")
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the step, after how many passed. */
    private fun progress(name: String) = "editor_add:$name after ${steps.length()}"

    /** Whether every one of [labels] is a line of a node's label on screen, or a part of one after a comma. */
    private fun shows(vararg labels: String): Boolean {
        val lines = h.nodes().flatMap { node -> h.label(node).split('\n').flatMap { it.split(", ") } }.toSet()
        return labels.all(lines::contains)
    }

    private fun shell(command: String): ByteArray =
        ParcelFileDescriptor.AutoCloseInputStream(h.automation.executeShellCommand(command)).use { it.readBytes() }

    private companion object {
        const val THEMES = "Theme extensions"
        const val CREATE = "Create extension"
        const val SAVE = "Save"
        const val CANCEL = "Cancel"
        const val FILES = "Manage archive files"
        const val FONTS = "Fonts"
        const val IMAGES = "Images"
        const val ADD = "Add"
        const val IMPORT_FILE = "Import file"
        /** The picker's button that opens its list of places and other apps. */
        const val ROOTS = "Show roots"
        /** [WrongTypePicker]'s label in the test package's manifest. */
        const val PICKER = "AW wrong-type picker"
        const val FIXTURE = "aw-add fixture, not a font"
        const val NAME = WrongTypePicker.NAME
    }
}
