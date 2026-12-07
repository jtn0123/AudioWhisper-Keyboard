package com.jtn0123.audiowhisper.settingsui

import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.FileProvider
import dev.patrickgold.florisboard.cacheManager
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.lib.cache.CacheManager
import dev.patrickgold.florisboard.lib.ext.Extension
import dev.patrickgold.florisboard.lib.ext.ExtensionDefaults
import dev.patrickgold.florisboard.lib.ext.ExtensionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * The extension importer and *Export* on a device (E37, docs/extension-import-device.md).
 *
 * First `CacheManager`'s read, fix 9 of stage4-extensions.md's part 2, called as the importer's read job calls it:
 * while the importer's list cannot change, a read does not return, because its workspace is not listed yet; and a read
 * that fails part way deletes what it had copied. Then the screens, end to end through Android's own apps: a theme
 * extension made here is exported through the system's *Create document* picker into Downloads, deleted, opened from
 * the Files app (the `VIEW` filter, through *Open with*) and imported back. Last, a shared file the importer cannot
 * read: it says so, and keeps nothing.
 *
 * The receipt names each step that passed by a boolean, and a failure names the step. Titles, ids and file names are
 * compared, never reported. What the test made is deleted even when it fails: the extension, the export and its media
 * row, and its own files.
 */
internal class SettingsImportDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private lateinit var extensions: ExtensionManager
    private lateinit var cache: CacheManager
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val steps = JSONObject()
    private val fixture = File(context.cacheDir, "backup-and-restore/aw-import.flex")
    private val missing = File(context.cacheDir, "backup-and-restore/aw-import-missing.flex")
    private var before = emptySet<String>()
    /** The export's name in Downloads, once the picker was asked to save it. */
    private var export: String? = null
    /** The package of Android's picker and Files app, once seen. */
    private var files: String? = null

    fun run(report: JSONObject) {
        // The app makes its managers on the main thread once it has started; the list's opening waits for that.
        h.launch("ext/list/EXT_THEME", ready = THEMES)
        h.main { extensions = context.extensionManager().value; cache = context.cacheManager().value }
        before = installed()
        try {
            checkNotNull(fixture.parentFile).mkdirs()
            fixture.writeBytes(FIXTURE.toByteArray())
            missing.delete()
            reads()
            importFromFiles(exportMade())
            unreadable()
        } catch (failure: Throwable) {
            // What another app's window showed at the failed step, before it is closed below (E125).
            h.noteOtherWindow(report)
            throw failure
        } finally {
            // A failure names its step; what is undone here leaves that name in place.
            val failedAt = h.lastStep
            (runner.resumedActivity ?: h.activity)?.let { live -> h.main { live.finish() } }
            // Android's Open with, left open by a failure, then Files and its picker.
            if (h.others().firstOrNull()?.packageName == "android") h.automation.performGlobalAction(GLOBAL_ACTION_BACK)
            files?.let { shell("am force-stop $it") }
            for (id in installed() - before) h.main { extensions.getExtensionById(id)?.let(extensions::delete) }
            export?.let(::forget)
            fixture.delete()
            h.lastStep = failedAt
        }
        export?.let { name -> see("download_left_nothing") { gone(name) } }
        report.put("import", steps)
    }

    /** Fix 9: a read returns only once its workspace is listed, and a read that fails part way keeps nothing. */
    private fun reads() {
        val uri = provided(fixture)
        val release = CountDownLatch(1)
        val held = AtomicInteger()
        val workers = CoroutineScope(Dispatchers.Default)
        var read: CacheManager.ImporterWorkspace? = null
        try {
            // Every worker the list's changes run on is held, so the workspace cannot be listed yet.
            repeat(DEFAULT_WORKERS) { workers.launch { held.incrementAndGet(); release.await() } }
            h.waitFor(progress("workers_held")) { held.get() == DEFAULT_WORKERS }
            val reader = thread { read = runBlocking(Dispatchers.IO) { cache.readFromUriIntoCache(listOf(uri)) } }
            reader.join(HOLD_MS)
            step("read_waits", reader.isAlive)
            release.countDown()
            reader.join(WAIT_MS)
            val workspace = read
            step("read_found", workspace != null && cache.importer.getWorkspaceByUuid(workspace.uuid) === workspace)
        } finally {
            release.countDown()
            workers.cancel()
            read?.close()
        }
        val kept = listed()
        val failed = runCatching {
            runBlocking(Dispatchers.IO) { cache.readFromUriIntoCache(listOf(uri, provided(missing))) }
        }
        step("failed_read_threw", failed.isFailure)
        step("failed_read_left_nothing", listed() == kept)
    }

    /** A theme extension made and saved at once, exported through Android's picker into Downloads, then deleted. */
    private fun exportMade(): Extension {
        h.click(CREATE)
        see("editor") { shows(SAVE, THEME_PARTS) }
        h.click(SAVE)
        var made: Extension? = null
        see("made") { made = themes().firstOrNull { it.meta.id !in before }; made != null && shows(CREATE) }
        val ext = checkNotNull(made)
        // Named as the Rust screens' `flex_name` names it. Kotlin's own namer is the importer's alone, so a build
        // whose importer installs nothing need not keep it.
        val name = "${ext.meta.id}.${ExtensionDefaults.FILE_EXTENSION}"
        h.launch("ext/view/${ext.meta.id}", ready = EXPORT)
        see("page") { shows(ext.meta.title) }
        h.click(EXPORT)
        see("picker") { picker(name) }
        export = name
        h.press(h.others().first { it.isClickable && h.label(it).equals(SAVE, ignoreCase = true) })
        see("exported") { manifestId(name) == ext.meta.id }
        h.main { extensions.delete(ext) }
        see("made_deleted") { extensions.getExtensionById(ext.meta.id) == null }
        return ext
    }

    /** The export opened from the Files app, through Android's *Open with*, and imported back. */
    private fun importFromFiles(ext: Extension) {
        val name = checkNotNull(export)
        finish("closed_for_files")
        val kept = listed()
        val downloads = DocumentsContract.buildRootUri(DOWNLOADS_AUTHORITY, DOWNLOADS_ROOT)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(downloads, DocumentsContract.Root.MIME_TYPE_ITEM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        see("files_lists") { row(name) != null }
        h.tap(checkNotNull(row(name)))
        openWith()
        see("importer") {
            shows(IMPORTER, name, ext.meta.title) && !shows(SELECT) &&
                h.nodes().any { h.label(it) == IMPORT && it.isEnabled }
        }
        h.activity = runner.resumedActivity
        h.click(IMPORT)
        see("imported") { extensions.getExtensionById(ext.meta.id) != null && !shows(IMPORTER) }
        see("import_left_nothing") { listed() == kept }
    }

    /**
     * Answers Android's *Open with* for this app, just once; Android may also open the importer without asking.
     * With this app the only one for the file, Android names it in the title. With others too (Google Wallet on a
     * Play image, E125), it lists them all under a plain title, and this app's row is chosen before *Just once* can
     * be pressed.
     */
    private fun openWith() {
        val label = context.applicationInfo.loadLabel(context.packageManager).toString()
        val app = "Open with $label"
        h.waitFor(progress("open_with")) { shows(IMPORTER) || h.others().any { h.label(it) == ONCE } }
        if (!shows(IMPORTER)) {
            val row = h.others().firstOrNull { it.isClickable && h.label(it).substringBefore('\n') == label }
            step("open_with_this_app", row != null || h.others().any { h.label(it) == app })
            row?.let { h.press(it) }
            h.waitFor(progress("open_with_once")) { shows(IMPORTER) || once() != null }
            once()?.let { h.press(it) }
        }
        steps.put("opened_with", true)
    }

    /** *Open with*'s *Just once*, once it can be pressed. */
    private fun once() = h.others().firstOrNull { it.isClickable && it.isEnabled && h.label(it) == ONCE }

    /** A shared file that cannot be read: the importer says so, and the failed read keeps nothing. */
    private fun unreadable() {
        finish("closed_for_unreadable")
        val kept = listed()
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(provided(missing), FLEX_MIME)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        see("unreadable_told") { shows(IMPORTER, READ_FAILED) }
        h.activity = runner.resumedActivity
        see("unreadable_left_nothing") { listed() == kept }
    }

    /** Whether Android's *Create document* picker is open in Downloads, offering to save [name]. */
    private fun picker(name: String): Boolean {
        val nodes = h.others()
        files = nodes.firstOrNull()?.packageName?.toString()
        return nodes.any { it.isEditable && it.text?.toString() == name } && nodes.any { h.label(it) == DOWNLOADS } &&
            nodes.any { it.isClickable && h.label(it).equals(SAVE, ignoreCase = true) }
    }

    /**
     * Where to touch the Files app's row for [name]: the smallest node whose label starts with the name, before its
     * date and size. The list around the rows starts with it too, as its first row's.
     */
    private fun row(name: String): AccessibilityNodeInfo? =
        h.others().filter { h.label(it).substringBefore('\n').substringBefore(", ") == name }
            .minByOrNull { Rect().also(it::getBoundsInScreen).let { b -> b.width().toLong() * b.height() } }

    /** The id in the manifest of the archive [name] in Downloads; null while it is not there or not whole. */
    private fun manifestId(name: String): String? = runCatching {
        ZipInputStream(shell("cat $DOWNLOAD/$name").inputStream()).use { zip ->
            val entries = generateSequence { zip.nextEntry }
            entries.firstOrNull { it.name == ExtensionDefaults.MANIFEST_FILE_NAME } ?: return null
            JSONObject(zip.readBytes().decodeToString()).getJSONObject("meta").getString("id")
        }
    }.getOrNull()

    /** Deletes the export from Downloads, and has the media store forget it: deleting it from a shell does not. */
    private fun forget(name: String) {
        shell("rm -f $DOWNLOAD/$name")
        shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$DOWNLOAD/$name")
    }

    /** Whether [name] is gone from Downloads and from the media store. */
    private fun gone(name: String): Boolean = shell("ls $DOWNLOAD/$name").isEmpty() &&
        "No result found" in shell("content query --uri $MEDIA --projection _id --where _display_name='$name'")
            .decodeToString()

    /** Finishes the settings activity and waits until it is gone, so the next intent starts a new one. */
    private fun finish(stage: String) {
        val live = runner.resumedActivity ?: h.activity
        h.activity = null
        if (live == null) return
        h.main { live.finish() }
        h.waitFor(progress(stage)) { var gone = false; h.main { gone = live.isDestroyed }; gone }
    }

    /** Waits until [condition] holds and the screen has settled, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor(progress(name), condition = condition)
        h.settle("import:$name did not settle")
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the step, after how many passed. */
    private fun progress(name: String) = "import:$name after ${steps.length()}"

    /** Whether every one of [labels] is a line of a node's label on screen, or a part of one after a comma. */
    private fun shows(vararg labels: String): Boolean {
        val lines = h.nodes().flatMap { node -> h.label(node).split('\n').flatMap { it.split(", ") } }.toSet()
        return labels.all(lines::contains)
    }

    private fun provided(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.provider.file", file)

    private fun listed(): Set<String> = cache.importer.dir.list().orEmpty().toSet()

    private fun shell(command: String): ByteArray =
        ParcelFileDescriptor.AutoCloseInputStream(h.automation.executeShellCommand(command)).use { it.readBytes() }

    private fun themes(): List<Extension> = extensions.themes.indexed.value.orEmpty()

    private fun installed(): Set<String> = (extensions.keyboardExtensions.indexed.value.orEmpty() + themes() +
        extensions.languagePacks.indexed.value.orEmpty()).map { it.meta.id }.toSet()

    private companion object {
        const val THEMES = "Theme extensions"
        const val CREATE = "Create extension"
        const val SAVE = "Save"
        const val EXPORT = "Export"
        const val THEME_PARTS = "Bundled themes"
        const val IMPORTER = "Import extension"
        const val IMPORT = "Import"
        const val SELECT = "Select files"
        const val READ_FAILED = "The selected files could not be read."
        const val DOWNLOADS = "Downloads"
        const val ONCE = "Just once"
        const val FLEX_MIME = "application/vnd.florisboard.extension+zip"
        const val DOWNLOAD = "/sdcard/Download"
        const val MEDIA = "content://media/external/file"
        const val DOWNLOADS_AUTHORITY = "com.android.providers.downloads.documents"
        const val DOWNLOADS_ROOT = "downloads"
        const val FIXTURE = "aw-import fixture, not an archive"
        const val HOLD_MS = 500L
        const val WAIT_MS = 12_000L
        /** Dispatchers.Default's workers: kotlinx's core pool size, the processors, at least two. */
        val DEFAULT_WORKERS = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    }
}
