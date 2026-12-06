package com.jtn0123.audiowhisper.settingsui

import android.os.FileObserver
import dev.patrickgold.florisboard.cacheManager
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.lib.cache.CacheManager
import dev.patrickgold.florisboard.lib.ext.Extension
import dev.patrickgold.florisboard.lib.ext.ExtensionDefaults
import dev.patrickgold.florisboard.lib.ext.ExtensionManager
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.zip.ZipFile

/**
 * The extension editor's Kotlin on a device (E42, docs/extension-editor-device.md).
 *
 * *Save* as `ExtensionEditorWork` makes it, first for a theme extension made here and then over its installed archive:
 * the archive must be written in the workspace, beside the parts it is zipped from, and only then renamed into the
 * theme folder, so a save cut short leaves the old archive whole. The workspace is closed afterwards.
 *
 * The extension is left installed, and named in [MADE], for the runner's second half: there, the app's process ends
 * with the extension open in the editor, and the editor must take its workspace up again
 * (scripts/settings-device-tests.py). [clean] then deletes the extension and any workspace left open.
 *
 * The receipt names each step that passed by a boolean, and a failure names the step. Ids and file names are compared,
 * never reported.
 */
internal class SettingsExtEditorDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private lateinit var extensions: ExtensionManager
    private lateinit var cache: CacheManager
    private val steps = JSONObject()
    private val made = File(context.filesDir, MADE)
    private val themeDir = File(context.filesDir, ExtensionManager.IME_THEME_PATH)

    fun run(report: JSONObject) {
        // The app makes its managers on the main thread once it has started; the list's opening waits for that.
        h.launch("ext/list/EXT_THEME", ready = THEMES)
        h.main { extensions = context.extensionManager().value; cache = context.cacheManager().value }
        val before = themes().map { it.meta.id }.toSet()
        val files = themeDir.list().orEmpty().toSet()
        var id: String? = null
        try {
            h.click(CREATE)
            see("create_open") { shows(SAVE, THEME_PARTS) && workspaces().size == 1 }
            id = saved("create") {
                h.click(SAVE)
                see("made") { themes().count { it.meta.id !in before } == 1 && shows(CREATE) }
                themes().single { it.meta.id !in before }.meta.id
            }
            made.writeText(id)
            h.launch("ext/edit/$id", ready = EDITOR)
            see("edit_open") { shows(SAVE) && workspaces().size == 1 }
            saved("edit") { h.click(SAVE); checkNotNull(id) }
            see("edit_left") { !shows(EDITOR) }
            step("edit_archive_whole", manifestId(archive(id)) == id)
        } catch (failure: Throwable) {
            // Only a whole first half leaves the extension for the second; the id may not be known yet.
            val failedAt = h.lastStep
            themeDir.listFiles().orEmpty().filter { it.name !in files }.forEach { it.delete() }
            made.delete()
            h.lastStep = failedAt
            throw failure
        }
        report.put("editor", steps)
    }

    /**
     * Deletes the extension [run] made and every editor workspace, open or left by an ended process. The receipt
     * says how many workspaces were left, which the runner expects to be none after a passing run.
     */
    fun clean(report: JSONObject) {
        val id = made.takeIf { it.exists() }?.readText()
        val left = workspaces().size
        val deleted = id == null || archive(id).let { !it.exists() || it.delete() }
        context.cacheManager().value.themeExtEditor.deleteOthers(keep = "")
        made.delete()
        report.put("editor_clean", JSONObject().put("made", id != null).put("workspaces_left", left))
        check(deleted && workspaces().isEmpty()) { "editor-clean left something" }
    }

    /**
     * Runs [save], which saves the open edit and returns the extension's id, and checks how its archive got into the
     * theme folder: written whole in the workspace and moved from it, then found whole in the theme folder, and the
     * workspace closed after.
     *
     * Only the workspace is watched. Android gives a process one watch per folder, shared by all its watchers, and
     * the extension index already watches the theme folder: a second watcher there would take the index's watch
     * over, and the index would stop seeing new archives.
     */
    private fun saved(stage: String, save: () -> String): String {
        val workspace = workspaces().single()
        val events = Collections.synchronizedList(mutableListOf<Pair<Int, String?>>())
        val watcher = object : FileObserver(workspace, WATCHED) {
            override fun onEvent(event: Int, path: String?) { events += (event and ALL_EVENTS) to path }
        }.apply { startWatching() }
        try {
            val id = save()
            val name = "$id.${ExtensionDefaults.FILE_EXTENSION}"
            see("${stage}_closed") { !workspace.exists() && archive(id).exists() }
            val written = synchronized(events) { events.filter { it.second == name }.map { it.first } }
            step("${stage}_written_beside", written.indexOf(FileObserver.CLOSE_WRITE) in 0 until
                written.indexOf(FileObserver.MOVED_FROM))
            step("${stage}_moved_in", manifestId(archive(id)) == id)
            return id
        } finally {
            watcher.stopWatching()
        }
    }

    /** The id in the manifest of [file], or null when it is not a whole archive. */
    private fun manifestId(file: File): String? = runCatching {
        ZipFile(file).use { zip ->
            val manifest = zip.getEntry(ExtensionDefaults.MANIFEST_FILE_NAME) ?: return null
            val text = zip.getInputStream(manifest).use { it.readBytes().decodeToString() }
            JSONObject(text).getJSONObject("meta").getString("id")
        }
    }.getOrNull()

    private fun archive(id: String) = File(themeDir, "$id.${ExtensionDefaults.FILE_EXTENSION}")

    /** The editor's workspaces, wherever `CacheManager` keeps them: the runner's second half checks where. */
    private fun workspaces(): List<File> =
        context.cacheManager().value.themeExtEditor.dir.listFiles().orEmpty().filter(File::isDirectory)

    /** Waits until [condition] holds and the screen has settled, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor(progress(name), condition = condition)
        h.settle("editor:$name did not settle")
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the step, after how many passed. */
    private fun progress(name: String) = "editor:$name after ${steps.length()}"

    /** Whether every one of [labels] is a line of a node's label on screen, or a part of one after a comma. */
    private fun shows(vararg labels: String): Boolean {
        val lines = h.nodes().flatMap { node -> h.label(node).split('\n').flatMap { it.split(", ") } }.toSet()
        return labels.all(lines::contains)
    }

    private fun themes(): List<Extension> = extensions.themes.indexed.value.orEmpty()

    private companion object {
        const val THEMES = "Theme extensions"
        const val CREATE = "Create extension"
        const val SAVE = "Save"
        const val THEME_PARTS = "Bundled themes"
        const val EDITOR = "Manage meta data"
        /** The extension [run] made, for [clean]; never read by the runner. */
        const val MADE = "settings-editor-made"
        const val WATCHED = FileObserver.CREATE or FileObserver.MODIFY or FileObserver.CLOSE_WRITE or
            FileObserver.MOVED_FROM or FileObserver.MOVED_TO or FileObserver.DELETE
    }
}
