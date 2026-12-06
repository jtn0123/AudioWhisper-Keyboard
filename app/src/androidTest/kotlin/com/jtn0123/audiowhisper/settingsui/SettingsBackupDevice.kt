package com.jtn0123.audiowhisper.settingsui

import android.app.UiAutomation
import android.content.ContentValues
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo as Node
import com.jtn0123.audiowhisper.acceptance.UtilityCases
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.clipboardManager
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.ime.clipboard.ClipboardManager
import dev.patrickgold.florisboard.ime.clipboard.provider.ClipboardItem
import dev.patrickgold.florisboard.ime.clipboard.provider.ClipboardStoreFile
import dev.patrickgold.florisboard.ime.clipboard.provider.ItemType
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import dev.patrickgold.florisboard.lib.ext.ExtensionDefaults
import dev.patrickgold.florisboard.lib.ext.ExtensionManager
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Back up and Restore through Android's own pickers, an archive Restore cannot use, and the utilities' answers, on a
 * device (E19, docs/backup-restore-device.md).
 *
 * The test installs a theme extension of its own, so that the theme group holds a file, and adds a clip of its own to
 * the clipboard's history. *Back up*, with the clipboard's groups chosen beside the three it starts with, saves through
 * Android's *Create document* picker into Downloads. Then the test deletes that extension and that clip, installs
 * another extension and changes three settings through their setters. *Restore* opens the backup through Android's
 * files picker and restores it whole, erasing first. Every preference must then hold the value it held when backed up,
 * the theme and keyboard folders the files they held, and the clipboard the clips it held. The learned and
 * kept-as-typed stores, which no backup holds, must not change.
 *
 * Then an archive whose metadata names version 63, older than any backup may be, is put in Downloads and opened the
 * same way. Restore must show the message the build before the Rust port showed for it, as recorded on this AVD on
 * 2026-11-14, and offer nothing to restore. Last, UtilityCases' MIME, locale and reference questions must get
 * that build's answers.
 *
 * Values are compared on the device; the receipt holds booleans and counts. What the test made is undone whether it
 * passes or fails: both extensions, its clip, the two archives in Downloads, and the three settings.
 */
internal class SettingsBackupDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val prefs by FlorisPreferenceStore
    private val steps = JSONObject()
    private val measures = JSONObject()
    private lateinit var extensions: ExtensionManager
    private lateinit var clipboard: ClipboardManager
    /** The backup's name in Downloads, once the picker offered to save it. */
    private var saved: String? = null
    /** The archive Restore cannot use, once in Downloads. */
    private var unusable: Uri? = null
    /** The packages of Android's pickers, once seen. */
    private val pickers = mutableSetOf<String>()

    fun run(report: JSONObject) {
        h.awaitPreferences()
        h.main { extensions = context.extensionManager().value; clipboard = context.clipboardManager().value }
        check(TEST_IDS.all(::absent) && gone(UNUSABLE) && !hasClip()) { "the test's files were left" }
        val stores = stores()
        val workspaces = workspaces()
        val history = clips()
        val height = prefs.keyboard.heightFactorPortrait.get()
        val capitals = prefs.correction.autoCapitalization.get()
        val day = prefs.theme.dayThemeId.get()
        try {
            install(EXT_ID)
            addClip()
            val backedUp = backUp()
            change(backedUp)
            restore(backedUp)
            unusable()
            closedOnRestore()
            utilities()
        } finally {
            // A failure names its step; what is undone here leaves that name in place.
            val failedAt = h.lastStep
            (runner.resumedActivity ?: h.activity)?.let { live -> h.main { live.finish() } }
            h.automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            h.activity = null
            pickers.forEach { shell("am force-stop $it") }
            TEST_IDS.forEach(::uninstall)
            dropClip()
            runBlocking {
                prefs.keyboard.heightFactorPortrait.set(height).getOrThrow()
                prefs.correction.autoCapitalization.set(capitals).getOrThrow()
                prefs.theme.dayThemeId.set(day).getOrThrow()
            }
            saved?.let(::forget)
            unusable?.let { context.contentResolver.delete(it, null, null) }
            h.lastStep = failedAt
        }
        see("deleted") { TEST_IDS.all(::absent) }
        see("clipboard_as_before") { clips() == history }
        see("downloads_left_nothing") { listOfNotNull(saved, UNUSABLE).all(::gone) }
        see("stores_untouched") { stores() == stores }
        see("workspaces_left_nothing") { workspaces() == workspaces }
        report.put("backup_saf", steps).put("backup_saf_measures", measures)
    }

    /**
     * *Back up*, every group chosen, saved through Android's *Create document* picker into Downloads: what it backed
     * up. That is read once settings is open, which records this version as the last one used.
     */
    private fun backUp(): Snapshot {
        from(BACKUP_ROW, BACK_UP)
        h.click(CLIPBOARD)
        see("all_chosen_to_back_up") { chosen() }
        val backedUp = Snapshot(preferences(), trees(), clips())
        measures.put("preferences", backedUp.preferences.size).put("clips", backedUp.clips.size)
        h.click(BACK_UP)
        see("save_picker") { offered() != null }
        val name = checkNotNull(offered())
        saved = name
        h.press(h.others().first { it.isClickable && h.label(it).equals(SAVE, ignoreCase = true) })
        // A finished backup says so in a toast, which is not this app's window, and goes back to the screen before.
        see("backed_up") { onOther() }
        var entries = emptyList<String>()
        see("archive_saved") { entries = entries(name); METADATA in entries }
        measures.put("archive_entries", entries.size)
        step("archive_names_this_build", metadata(name) == current())
        return backedUp
    }

    /** The preferences' stored forms, the theme and keyboard folders and the clipboard's clips, each hashed. */
    private data class Snapshot(val preferences: Map<String, String>, val trees: String, val clips: List<String>)

    /** The backup's name when Android's *Create document* picker is open in Downloads, offering to save it. */
    private fun offered(): String? {
        val nodes = h.others()
        val name = nodes.firstOrNull { it.isEditable }?.text?.toString() ?: return null
        val ready = name.startsWith(BACKUP_PREFIX) && name.endsWith(ZIP_SUFFIX) &&
            nodes.any { h.label(it) == DOWNLOADS } && nodes.any { it.isClickable && h.label(it).equals(SAVE, true) }
        if (ready) nodes.mapNotNullTo(pickers) { it.packageName?.toString() }
        return name.takeIf { ready }
    }

    /** After the backup: its extension and clip deleted, another extension installed, and three settings changed. */
    private fun change(backedUp: Snapshot) {
        uninstall(EXT_ID)
        install(OTHER_ID)
        dropClip()
        runBlocking {
            val height = prefs.keyboard.heightFactorPortrait
            height.set(if (height.get() == HEIGHT) HEIGHT - 1 else HEIGHT).getOrThrow()
            prefs.correction.autoCapitalization.set(!prefs.correction.autoCapitalization.get()).getOrThrow()
            val day = prefs.theme.dayThemeId
            day.set(if (day.get() == NIGHT) DAY else NIGHT).getOrThrow()
        }
        val before = backedUp.preferences
        see("changed", { differing(before).sorted().joinToString(",") }) { differing(before) == changed() }
    }

    /** *Restore*, erasing first, from the backup opened through Android's files picker: all of it comes back. */
    private fun restore(backedUp: Snapshot) {
        from(RESTORE_ROW, SELECT_FILE)
        h.click(ERASE)
        see("erase_chosen") { h.find(ERASE)?.let { it.isChecked || it.isSelected } == true }
        open(checkNotNull(saved), "backup")
        see("backup_read") { lines().contains(context.packageName) && restoreButtons().any { it.isEnabled } }
        // The restore screen is longer than the backup's: its last rows are below the fold.
        h.top()
        h.reveal(CLIPBOARD)
        if (h.find(CLIPBOARD)?.isChecked != true) h.click(CLIPBOARD)
        see("all_chosen_to_restore") { chosen() }
        val bar = bounds(restoreButtons().single())
        hit(restoreButtons().single())
        see("asked") { lines().contains(ASKED) && restoreButtons().any { bounds(it) != bar } }
        hit(restoreButtons().first { bounds(it) != bar })
        // As a backup does, a finished restore goes back to Other.
        see("restore_finished") { onOther() }
        val before = backedUp.preferences
        see("preferences_restored", { differing(before).sorted().joinToString(",") }) { differing(before).isEmpty() }
        see("extensions_restored") {
            trees() == backedUp.trees && themes().any { it.meta.id == EXT_ID } && absent(OTHER_ID)
        }
        see("clipboard_restored") { clips() == backedUp.clips }
    }

    /** An archive whose metadata names version 63, opened in *Restore*: it is refused as the old build refused it. */
    private fun unusable() {
        val metadata = JSONObject().put("package", context.packageName).put("versionCode", OLD_VERSION)
            .put("versionName", "0.0.$OLD_VERSION").put("timestamp", System.currentTimeMillis())
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(METADATA))
                zip.write(metadata.toString().toByteArray())
            }
        }.toByteArray()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, UNUSABLE)
            put(MediaStore.MediaColumns.MIME_TYPE, ZIP_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, DOWNLOADS_PATH)
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        unusable = uri
        checkNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(zip) }
        from(RESTORE_ROW, SELECT_FILE)
        open(UNUSABLE, "unusable")
        var message: String? = null
        see("message_as_before") {
            message = h.nodes().map(h::label).firstOrNull { h.sha256(it) == PRE_PORT_MESSAGE }
            message != null
        }
        measures.put("message_units", checkNotNull(message).length)
        step("nothing_offered", restoreButtons().isNotEmpty() && restoreButtons().none { it.isEnabled } &&
            scrolled().none { h.label(it) in CHOICES })
        // Leaving Restore deletes the archive it read, as settings closed on it does (closedOnRestore).
        h.back()
        see("left_restore") { onOther() }
    }

    /**
     * Settings closed for good while Restore shows the backup it read (decided 2026-12-06): the copy Restore read stays
     * while it shows and through two turns of the device, each a new activity, and goes when settings finishes.
     */
    private fun closedOnRestore() {
        from(RESTORE_ROW, SELECT_FILE)
        open(checkNotNull(saved), "again")
        see("read_again") { lines().contains(context.packageName) && restoreButtons().any { it.isEnabled } }
        step("copy_kept_while_open", workspaces().size == 1)
        turn(UiAutomation.ROTATION_FREEZE_90)
        turn(UiAutomation.ROTATION_FREEZE_0)
        see("copy_kept_through_turns") { workspaces().size == 1 && restoreButtons().isNotEmpty() }
        val live = checkNotNull(runner.resumedActivity) { "no settings to close" }
        h.main { live.finish() }
        h.activity = null
        see("closing_deleted_copy") { live.isDestroyed && !File(context.cacheDir, WORKSPACES).exists() }
    }

    /** Turns the device to [rotation]: a new settings activity, which opens the stack the last one saved. */
    private fun turn(rotation: Int) {
        val old = runner.resumedActivity
        check(h.automation.setRotation(rotation)) { "the device did not turn" }
        h.waitFor(progress("turned")) { runner.resumedActivity.let { it != null && it !== old } }
        h.activity = runner.resumedActivity
        h.settle(progress("turn_settled"))
    }

    /** UtilityCases' MIME, locale and reference answers, against those of the build before the Rust port. */
    private fun utilities() {
        val cases = UtilityCases.answers()
        for ((key, expected) in PRE_PORT_UTILITIES) {
            val answers = cases.getJSONArray(key)
            measures.put("${key}_cases", answers.length())
            step("${key}_as_before", h.sha256(answers.toString()) == expected)
        }
    }

    /**
     * Opens Other, then its [row]'s screen, until it shows [ready]: as a person opens Back up or Restore, so that the
     * screen goes back to Other when it is done. Opened alone, it closes settings.
     */
    private fun from(row: String, ready: String) {
        h.launch(OTHER_ROUTE, ready = row)
        h.click(row)
        h.waitFor(progress("screen_opened")) { h.find(ready) != null }
    }

    /** Opens [name] through *Select file*: Android's files picker, in Downloads. */
    private fun open(name: String, stage: String) {
        h.click(SELECT_FILE)
        see("${stage}_picker") { h.others().any { h.label(it) == ROOTS } }
        h.others().mapNotNullTo(pickers) { it.packageName?.toString() }
        if (row(name) == null) {
            h.press(h.others().first { h.label(it) == ROOTS && it.isClickable })
            see("${stage}_roots") { row(DOWNLOADS) != null }
            h.tap(checkNotNull(row(DOWNLOADS)))
        }
        see("${stage}_listed") { row(name) != null }
        h.tap(checkNotNull(row(name)))
    }

    /** The smallest node of the picker's whose label is [name], before a date or a size. */
    private fun row(name: String): Node? =
        h.others().filter { h.label(it).substringBefore('\n').substringBefore(", ") == name }
            .minByOrNull { bounds(it).let { b -> b.width().toLong() * b.height() } }

    /** Every preference's stored form, hashed. */
    private fun preferences(): Map<String, String> =
        prefs.declaredPreferenceEntries.values.associate { it.key to h.sha256(stored(it) ?: NULL) }
    private fun <T : Any> stored(pref: PreferenceData<T>): String? = pref.serializer.serialize(pref.get())
    /** The keys of the three settings [change] sets. */
    private fun changed() = setOf(prefs.keyboard.heightFactorPortrait.key, prefs.correction.autoCapitalization.key,
        prefs.theme.dayThemeId.key)

    /** The keys of the preferences whose stored forms differ from [before]'s. */
    private fun differing(before: Map<String, String>): Set<String> {
        val now = preferences()
        return (before.keys + now.keys).filterTo(mutableSetOf()) { before[it] != now[it] }
    }

    /** The theme and keyboard folders: each file's path and hash, as one hash. */
    private fun trees(): String = TREES.joinToString("\n") { path ->
        val root = File(context.filesDir, path)
        root.walkTopDown().filter(File::isFile).map { "${it.relativeTo(root)} ${digest(it)}" }.sorted()
            .joinToString("\n")
    }.let(h::sha256)

    /** The clipboard's clips, each as its text's hash and its other fields, but not its row's id. */
    private fun clips(): List<String> = ClipboardStoreFile.get(context).items()
        .map { "${h.sha256(it.text)} ${it.kind} ${it.flags} ${it.mimeTypes} ${it.created}" }.sorted()

    /** Adds the test's clip to the history, as a restore adds a clip. */
    private fun addClip() {
        val now = System.currentTimeMillis()
        val clip = ClipboardItem(0, ItemType.TEXT, CLIP_TEXT, null, now, false, listOf(TEXT_TYPE))
        runBlocking { clipboard.restoreHistory(listOf(clip)).join() }
        see("clip_added") { hasClip() && clipboard.currentHistory.all.any { it.text == CLIP_TEXT } }
    }

    /** Deletes the test's clip from the history, if it is there. */
    private fun dropClip() {
        clipboard.clearExactHistory(clipboard.currentHistory.all.filter { it.text == CLIP_TEXT })
        h.waitFor(progress("clip_dropped")) { !hasClip() && clipboard.currentHistory.all.none { it.text == CLIP_TEXT } }
    }

    private fun hasClip() = ClipboardStoreFile.get(context).items().any { it.text == CLIP_TEXT }

    /** The stores no backup holds, hashed. */
    private fun stores(): List<String> =
        STORES.map { File(context.filesDir, it) }.map { if (it.isFile) digest(it) else NULL }

    private fun workspaces(): Set<String> = File(context.cacheDir, WORKSPACES).list().orEmpty().toSet()

    private fun digest(file: File) =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /** A theme extension [id], Floris Day's stylesheet under another name, moved whole into the theme folder. */
    private fun install(id: String) {
        val sheet = context.assets.open(DAY_SHEET).use { it.readBytes() }
        val authors = JSONArray().put(AUTHOR)
        val meta = JSONObject().put("id", id).put("version", "1.0.0").put("title", "AW backup $id")
            .put("maintainers", authors).put("license", LICENSE)
        val theme = JSONObject().put("id", THEME_ID).put("label", "AW backup theme $id").put("authors", authors)
            .put("isNight", false)
        val manifest = JSONObject().put("\$", THEME_TYPE).put("meta", meta).put("themes", JSONArray().put(theme))
        val part = File(context.cacheDir, "$id.part")
        ZipOutputStream(part.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(ExtensionDefaults.MANIFEST_FILE_NAME))
            zip.write(manifest.toString().toByteArray())
            zip.putNextEntry(ZipEntry("stylesheets/$THEME_ID.json"))
            zip.write(sheet)
            zip.closeEntry()
        }
        check(part.renameTo(archive(id))) { "the archive was not moved into place" }
        see("installed_$id") { themes().any { it.meta.id == id } }
    }

    private fun uninstall(id: String) {
        themes().filter { it.meta.id == id }.forEach { ext -> h.main { extensions.delete(ext) } }
        archive(id).delete()
    }

    private fun absent(id: String) = themes().none { it.meta.id == id } && !archive(id).exists()
    private fun archive(id: String) =
        File(File(context.filesDir, ExtensionManager.IME_THEME_PATH), ExtensionDefaults.createFlexName(id))
    private fun themes() = extensions.themes.indexed.value.orEmpty()

    /** The archive [name] in Downloads: its entries, empty while it is not there or not whole. */
    private fun entries(name: String): List<String> = runCatching {
        ZipInputStream(shell("cat $DOWNLOAD/$name").inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
    }.getOrDefault(emptyList())

    /** The package and version the backup [name] names. */
    private fun metadata(name: String): Pair<String, Int>? = runCatching {
        ZipInputStream(shell("cat $DOWNLOAD/$name").inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == METADATA }
            val json = JSONObject(zip.readBytes().decodeToString())
            json.getString("package") to json.getInt("versionCode")
        }
    }.getOrNull()

    /** This build's package and version. */
    private fun current() = context.packageName to
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()

    /** Deletes [name] from Downloads, and has the media store forget it: deleting it from a shell does not. */
    private fun forget(name: String) {
        shell("rm -f $DOWNLOAD/$name")
        shell("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$DOWNLOAD/$name")
    }

    /** Whether [name] is gone from Downloads and from the media store. */
    private fun gone(name: String): Boolean = shell("ls $DOWNLOAD/$name").isEmpty() &&
        "No result found" in shell("content query --uri $MEDIA --projection _id --where _display_name='$name'")
            .decodeToString()

    /** Whether every group is chosen: each of [CHOICES] is a checked box, wherever it is on the screen. */
    private fun chosen(): Boolean {
        val boxes = scrolled().filter { it.isCheckable }.associate { h.label(it) to it.isChecked }
        return CHOICES.all { boxes[it] == true }
    }

    /** The screen's nodes, scrolled through from its top to its end. */
    private fun scrolled(): List<Node> {
        h.top()
        val seen = h.nodes().toMutableList()
        repeat(MAX_SCROLLS) {
            if (!h.scroll(true)) return seen
            seen += h.nodes()
        }
        return seen
    }

    private fun onOther() = h.find(BACKUP_ROW) != null && h.find(RESTORE_ROW) != null && h.find(BACK_UP) == null &&
        restoreButtons().isEmpty()
    private fun restoreButtons() = h.nodes().filter { h.label(it) == RESTORE && it.className?.toString() == BUTTON }
    private fun lines() = h.nodes().flatMap { h.label(it).split('\n') }.toSet()
    private fun bounds(node: Node) = Rect().also(node::getBoundsInScreen)

    /** Clicks [node], one of this app's, as [SettingsHarness.click] clicks a node it finds. */
    private fun hit(node: Node) {
        node.performAction(Node.ACTION_CLEAR_ACCESSIBILITY_FOCUS)
        check(node.performAction(Node.ACTION_ACCESSIBILITY_FOCUS)) { "accessibility focus refused" }
        check(node.performAction(Node.ACTION_CLICK)) { "accessibility click refused" }
    }

    private fun shell(command: String): ByteArray =
        ParcelFileDescriptor.AutoCloseInputStream(h.automation.executeShellCommand(command)).use { it.readBytes() }

    /**
     * Waits until [condition] holds and the screen has settled, and records [name]. A failure names the step and what
     * was on screen, as booleans: another app's window, and which of the screens' landmarks this app showed; then
     * [detail]'s keys, if any.
     */
    private fun see(name: String, detail: () -> String = { "" }, condition: () -> Boolean) {
        try {
            h.waitFor(progress(name), timeout = WAIT_MS, condition = condition)
        } catch (failure: IllegalStateException) {
            val marks = LANDMARKS.joinToString(",") { if (h.find(it) != null) "1" else "0" }
            h.lastStep = "${progress(name)} [other_app=${h.others().isNotEmpty()} landmarks=$marks ${detail()}]"
            throw IllegalStateException(h.lastStep, failure)
        }
        h.settle("backup_saf:$name did not settle")
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the step, after how many passed. */
    private fun progress(name: String) = "backup_saf:$name after ${steps.length()}"

    private companion object {
        const val OTHER_ROUTE = "settings/other"
        const val BACK_UP = "Back up"
        const val RESTORE = "Restore"
        const val SELECT_FILE = "Select file"
        const val ERASE = "Erase and overwrite current data"
        const val CLIPBOARD = "Clipboard history"
        val GROUPS = listOf("Preferences", "Keyboard extensions", "Theme extensions")
        val CLIPS = listOf("Text items", "Images", "Videos")
        val CHOICES = GROUPS + CLIPBOARD + CLIPS
        const val MAX_SCROLLS = 24
        /** Other's rows that open the two screens. */
        const val BACKUP_ROW = "Back up data"
        const val RESTORE_ROW = "Restore data"
        const val ASKED = "Restore this backup?"
        const val SAVE = "Save"
        const val ROOTS = "Show roots"
        /** What a failure reports seeing: Other's two rows, the Back up and Select file rows, and the dialog. */
        val LANDMARKS = listOf(BACKUP_ROW, RESTORE_ROW, BACK_UP, SELECT_FILE, ASKED)
        const val DOWNLOADS = "Downloads"
        const val BUTTON = "android.widget.Button"
        const val BACKUP_PREFIX = "backup_"
        const val ZIP_SUFFIX = ".zip"
        const val ZIP_TYPE = "application/zip"
        const val TEXT_TYPE = "text/plain"
        const val METADATA = "backup_metadata.json"
        const val UNUSABLE = "aw-e19-version-63.zip"
        /** Below 64, the oldest version a backup may name. */
        const val OLD_VERSION = 63
        const val DOWNLOAD = "/sdcard/Download"
        const val DOWNLOADS_PATH = "Download/"
        const val MEDIA = "content://media/external/file"
        const val WORKSPACES = "backup-and-restore"
        val STORES = listOf("learned-words.txt", "kept-as-typed.txt")
        val TREES = listOf(ExtensionManager.IME_THEME_PATH, ExtensionManager.IME_KEYBOARD_PATH)
        const val NULL = "\u0000null"
        const val CLIP_TEXT = "aw-e19-clip"
        const val EXT_ID = "local.aw.backupone"
        const val OTHER_ID = "local.aw.backuptwo"
        val TEST_IDS = listOf(EXT_ID, OTHER_ID)
        const val THEME_ID = "backup_theme"
        const val AUTHOR = "AW test"
        const val LICENSE = "apache-2.0"
        const val THEME_TYPE = "ime.extension.theme"
        const val DAY_SHEET = "ime/theme/org.florisboard.themes/stylesheets/floris_day.json"
        const val HEIGHT = 113
        val DAY = ExtensionComponentName("org.florisboard.themes", "floris_day")
        val NIGHT = ExtensionComponentName("org.florisboard.themes", "floris_night")
        const val WAIT_MS = 20_000L
        /**
         * What the build before the Rust port (a846b8ab) showed and answered on aw_keyboard_ssd, recorded on
         * 2026-11-14 (docs/stage2-backup-utils.md, "Fresh SSD acceptance"): the invalid-metadata message's UTF-8
         * SHA-256, and the SHA-256 of each of UtilityCases' answer arrays as compact JSON.
         */
        const val PRE_PORT_MESSAGE = "c3f124a613693bd014128d55880d716eb53750cbae40f359ffa0a41a599751c9"
        val PRE_PORT_UTILITIES = mapOf(
            "mime" to "a9102ba77137f79f5fb514d52221fba28b22f1545e37669c29729504b22cb4e7",
            "locales" to "c4d69420a419d979203afec3ab6d4f4ec81429a6dc52c009a7c913be8149bfda",
            "refs" to "0ed9f53f0e64836c271b9a9976f0d75be6c85882457834e22bd880a3f3ddade8",
        )
    }
}
