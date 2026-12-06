package com.jtn0123.audiowhisper.settingsui

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo as Node
import com.jtn0123.audiowhisper.settingsui.SettingsThemeEditorForms.Companion.ADD_PROPERTY
import com.jtn0123.audiowhisper.settingsui.SettingsThemeEditorForms.Companion.ADD_RULE
import com.jtn0123.audiowhisper.settingsui.SettingsThemeEditorForms.Companion.ADD_SET
import com.jtn0123.audiowhisper.settingsui.SettingsThemeEditorForms.Companion.MOVE_UP
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.cacheManager
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.ime.theme.ThemeExtension
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import dev.patrickgold.florisboard.lib.ext.ExtensionDefaults
import dev.patrickgold.florisboard.lib.ext.ExtensionManager
import dev.patrickgold.florisboard.themeManager
import kotlinx.coroutines.runBlocking
import org.florisboard.lib.kotlin.io.subFile
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * The theme editor's file choice, end to end (E32, docs/theme-editor-files-device.md).
 *
 * On the day manager, *Create theme extension* copies Floris Day. A font and an image go into its archive files
 * through each folder's *Add*, Android's picker and [FixturePicker], as a person adds them. For the image, Android's
 * photo picker comes first, and its *Browse…* opens the files picker. In the theme editor, an `@font` rule gets two
 * source sets that differ, the second bold, each with the font chosen as its `src` from the files; the `key` rule
 * takes that font's family, and `window` the image as its background. Save, then the extension's Save. On the
 * manager the keyboard previews bundled Floris Day, the extension's copy, and Floris Day again: the middle of each
 * letter key, where its label is drawn, must hash differently on the copy and the same on Floris Day twice, and the
 * image's colour must cover part of the copy's keyboard and none of Floris Day's. Last, the extension is edited
 * again, the bold set moved up, and both saved: the archive must hold the sets in the new order, as the first save's
 * held them in the old.
 *
 * The extension is deleted and the day theme put back, whether the test passes or fails. The receipt names each step
 * that passed by a boolean. Its measures are fractions of pixels, and whether each file came through the photo
 * picker. No setting's value is reported.
 */
internal class SettingsFileChoiceDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val prefs by FlorisPreferenceStore
    private val forms = SettingsThemeEditorForms(h)
    private val keyboard = SettingsKeyboardCapture(h)
    private val talkBack = SettingsTalkBack(h)
    private val steps = JSONObject()
    private val measures = JSONObject()
    /** Where [FixturePicker]'s documents are: the file provider's `backup`, cache/backup-and-restore. */
    private val shared = File(context.cacheDir, "backup-and-restore")
    private val font = File(shared, FixturePicker.FONT)
    private val image = File(shared, FixturePicker.IMAGE)
    private lateinit var extensions: ExtensionManager
    private var before = emptySet<String>()
    /** The packages of Android's pickers, once seen: the files picker, and for images the photo picker. */
    private val pickers = mutableSetOf<String>()

    private class Capture(val band: IntArray, val keys: List<Rect>, val labels: IntArray)

    fun run(report: JSONObject) {
        h.awaitPreferences()
        val day = prefs.theme.dayThemeId.get()
        h.launch("settings/theme/manage/SELECT_DAY", ready = CREATE)
        h.main { extensions = context.extensionManager().value }
        before = themes().map { it.meta.id }.toSet()
        check(workspaces().isEmpty()) { "an editor workspace was open before the step" }
        try {
            fixtures()
            create()
            edit()
            drawn()
            moved()
        } finally {
            // A failure names its step; what is undone here leaves that name in place.
            val failedAt = h.lastStep
            if (h.others().isNotEmpty()) pickers.forEach { shell("am force-stop $it") }
            finishAll()
            context.cacheManager().value.themeExtEditor.deleteOthers(keep = "")
            made().forEach { ext -> h.main { extensions.delete(ext) } }
            runBlocking { prefs.theme.dayThemeId.set(day).getOrThrow() }
            font.delete()
            image.delete()
            h.lastStep = failedAt
        }
        see("deleted") { made().isEmpty() && archives().none { it.nameWithoutExtension !in before } }
        report.put("file_choice", steps).put("file_choice_measures", measures)
    }

    /** The font, a copy of one of Android's, and the image, a square of one colour, where [FixturePicker] looks. */
    private fun fixtures() {
        shared.mkdirs()
        File(SYSTEM_FONT).copyTo(font, overwrite = true)
        val square = Bitmap.createBitmap(SQUARE, SQUARE, Bitmap.Config.ARGB_8888).apply { eraseColor(MAGENTA) }
        image.outputStream().use { check(square.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        square.recycle()
    }

    /** The extension copied from Floris Day, and the font and the image added to its files. */
    private fun create() {
        h.click(CREATE)
        forms.on(APP, BUNDLED)
        h.click(ADD)
        forms.on(APP, FROM_EXISTING)
        h.click(FLORIS_DAY)
        h.click(CREATE_ONE)
        forms.on(APP, EDIT)
        step("created", workspaces().size == 1)
        h.click(FILES)
        see("files") { shows(FONTS, IMAGES) }
        add(fonts = true)
        add(fonts = false)
        h.back()
        see("editor_back") { shows(SAVE, FILES) }
    }

    /** A folder's *Add*, answered by [FixturePicker] from the picker's list of other apps: the file must be copied. */
    private fun add(fonts: Boolean) {
        val (what, fixture) = if (fonts) "font" to font else "image" to image
        // Fonts' Add is the first: Fonts is the folder above Images.
        val adds = h.nodes().filter { h.label(it) == ADD && it.isClickable }
        forms.press(if (fonts) adds.minBy(::top) else adds.maxBy(::top))
        see("${what}_picker") { h.others().any { h.label(it) == ROOTS || h.label(it) == MORE } }
        pickers += h.others().mapNotNull { it.packageName?.toString() }.toSet()
        // Android sends a request for images to its photo picker, whose menu browses the files picker instead.
        val photos = h.others().none { h.label(it) == ROOTS }
        measures.put("${what}_photo_picker", photos)
        if (photos) {
            // Clicked, not tapped: the sheet is still sliding up when its menu shows, so a tap at the menu's
            // bounds lands where it was.
            h.press(h.others().first { h.label(it) == MORE && it.isClickable })
            see("${what}_photo_menu") { h.others().any { h.label(it) == BROWSE && it.isClickable } }
            h.press(h.others().first { h.label(it) == BROWSE && it.isClickable })
            see("${what}_browse") { h.others().any { h.label(it) == ROOTS } }
            pickers += h.others().mapNotNull { it.packageName?.toString() }.toSet()
        }
        h.press(h.others().first { h.label(it) == ROOTS && it.isClickable })
        see("${what}_picker_lists") { h.others().any { h.label(it) == PICKER } }
        h.tap(h.others().filter { h.label(it) == PICKER }.minBy(::area))
        see("${what}_named") {
            shows(IMPORT_FILE) && h.nodes().any { it.isEditable && it.text?.toString() == fixture.name }
        }
        h.activity = runner.resumedActivity ?: h.activity
        h.click(ADD)
        val copy = File(workspaces().single(), "ext/${if (fonts) "fonts" else "images"}/${fixture.name}")
        see("${what}_added") {
            !shows(IMPORT_FILE) && copy.isFile && copy.readBytes().contentEquals(fixture.readBytes())
        }
    }

    /** The theme editor: the `@font` rule and its two sets, the key's font and the window's image; both saves. */
    private fun edit() {
        h.click(EDIT)
        forms.on(EDITOR, ADD_RULE)
        forms.addFontRule(FAMILY)
        for (n in 1..2) {
            forms.press(forms.onRow(forms.toTop(RULE), ADD_SET))
            h.waitFor("source set $n was not added") { forms.sets().size == n }
        }
        step("font_rule", true)
        for (n in 0..1) {
            forms.toTop(RULE)
            forms.addProperty(forms.onRow(forms.sets()[n], ADD_PROPERTY), SOURCE, URI, "flex:/fonts/${font.name}")
        }
        forms.toTop(RULE)
        forms.addProperty(forms.onRow(forms.sets()[1], ADD_PROPERTY), WEIGHT, WEIGHT, BOLD)
        forms.addProperty(forms.onRow(forms.toTop(KEY), ADD_PROPERTY), FAMILY_PROPERTY, CUSTOM, FAMILY)
        // Each list of values was found by its name; a static colour's dropdown is too, and opens the picker (E114).
        // With TalkBack asked for, it is on for these two sheets, once each button is on screen.
        val background = forms.onRow(forms.toTop(WINDOW), ADD_PROPERTY)
        talkBack.around { forms.addProperty(background, BACKGROUND, URI, "flex:/images/${image.name}") }
        step("value_named", true)
        val foreground = forms.onRow(forms.toTop(KEY), ADD_PROPERTY)
        step("colour_named", talkBack.around { forms.colourValue(foreground, FOREGROUND) })
        h.click(SAVE)
        forms.on(APP, BUNDLED)
        see("saved_sets") { bold(stylesheet()) == listOf(false, true) }
        val sheet = checkNotNull(stylesheet())
        step("saved_font", sets(sheet).all { it.optString("src").contains("flex:/fonts/${font.name}") } &&
            sheet.optJSONObject("key")?.optString("font-family")?.contains(FAMILY) == true)
        step("saved_image", sheet.optJSONObject("window")?.optString("background-image")
            ?.contains("flex:/images/${image.name}") == true)
        h.click(SAVE)
        forms.on(APP, CREATE)
        see("extension_saved") { made().size == 1 && workspaces().isEmpty() }
        see("archived_order") { bold(archived()) == listOf(false, true) }
    }

    /** The keyboard on Floris Day, on the extension's copy, and on Floris Day again. */
    private fun drawn() {
        val copy = made().single()
        val mine = ExtensionComponentName(copy.meta.id, (copy as ThemeExtension).themes.single().id)
        val day = ExtensionComponentName(BUNDLED_THEMES, FLORIS_DAY_ID)
        val first = capture(day, 1)
        val custom = capture(mine, 2)
        val again = capture(day, 3)
        keyboard.hideIme()
        step("keys_found", listOf(first, custom, again).all { it.keys.size == LETTERS && it.keys == first.keys })
        val changed = keyboard.difference(first.labels, custom.labels)
        measures.put("label_changed", changed)
        step("font_drawn", !hash(custom.labels).contentEquals(hash(first.labels)) && changed > MIN_CHANGED)
        step("default_repeats", hash(again.labels).contentEquals(hash(first.labels)))
        val covered = magenta(custom.band)
        measures.put("image_covered", covered).put("image_on_default", magenta(first.band) + magenta(again.band))
        step("image_drawn", covered > MIN_COVERED && magenta(first.band) == 0.0 && magenta(again.band) == 0.0)
    }

    /** The theme [name] chosen on the manager, and the keyboard shown on its preview field: its pixels. */
    private fun capture(name: ExtensionComponentName, n: Int): Capture {
        if (shown()) keyboard.hideIme()
        val bundled = name.extensionId == BUNDLED_THEMES
        if (bundled) h.top() else bottom()
        // Floris Day's copy has Floris Day's label, and it is the last theme listed.
        val radios = h.nodes().filter { h.label(it) == FLORIS_DAY && it.isClickable }
        forms.press(if (bundled) radios.minBy(::top) else radios.maxBy(::top))
        see("previewed_$n") {
            prefs.theme.dayThemeId.get() == name && context.themeManager().value.previewThemeId.value == name
        }
        keyboard.showOnPreview()
        val (keys, labels) = labels(n)
        // Its labels are drawn, checked above, so no count of the band's shades is asked for.
        return Capture(keyboard.keyboardPixels(n, drawnShades = 0), keys, labels)
    }

    /**
     * The letter keys' label areas and their pixels, once the keyboard has slid into place, each key holds a
     * letter and not only its own colour, and two reads agree. While it slides up, its keys lie below the screen.
     */
    private fun labels(n: Int): Pair<List<Rect>, IntArray> {
        val screen = checkNotNull(runner.resumedActivity).windowManager.maximumWindowMetrics.bounds
        var keys = emptyList<Rect>()
        var last = IntArray(0)
        h.waitFor(progress("labels_$n")) {
            val now = keyboard.labelAreas()
            val still = now.size == LETTERS && now == keys && now.all { screen.contains(it) }
            keys = now
            val pixels = if (still) keyboard.pixels(now) else IntArray(0)
            (still && lettered(now, pixels) && pixels.contentEquals(last)).also { last = pixels }
        }
        step("labels_$n", true)
        return keys to last
    }

    /** Whether each of [keys]' areas in [pixels], laid out area after area, has a letter's shades in it. */
    private fun lettered(keys: List<Rect>, pixels: IntArray): Boolean {
        var at = 0
        return keys.all { key ->
            val end = at + key.width() * key.height()
            val shades = pixels.copyOfRange(at, end).distinct().size
            at = end
            shades >= LETTER_SHADES
        }
    }

    /** The extension edited again: the bold set moved up, both saved, and the archive's order read back. */
    private fun moved() {
        if (shown()) keyboard.hideIme()
        bottom()
        h.click(EDIT)
        forms.on(APP, BUNDLED)
        h.click(EDIT)
        forms.on(EDITOR, ADD_RULE)
        forms.toTop(RULE)
        forms.press(forms.onRow(forms.sets()[1], MOVE_UP))
        see("moved") { forms.sets().size == 2 && h.find(WEIGHT)?.let(::top)?.let { it < top(forms.sets()[1]) } == true }
        h.click(SAVE)
        forms.on(APP, BUNDLED)
        h.click(SAVE)
        // The manager comes back where it was left, at the extension: its Create is off screen.
        forms.on(APP, VIEW_DETAILS)
        see("order_saved") { workspaces().isEmpty() && bold(archived()) == listOf(true, false) }
    }

    /** Each source set of the test's `@font` rule in [sheet], in order; none when it has no such rule. */
    private fun sets(sheet: JSONObject?): List<JSONObject> {
        val rule = sheet?.keys()?.asSequence()?.firstOrNull { it.startsWith("@font") && it.contains(FAMILY) }
        val sets = rule?.let(sheet::optJSONArray) ?: return emptyList()
        return (0 until sets.length()).map(sets::getJSONObject)
    }

    /** Whether each set is the bold one, in order. */
    private fun bold(sheet: JSONObject?) = sets(sheet).map { it.has("font-weight") }

    /** The workspace's one component's stylesheet. */
    private fun stylesheet(): JSONObject? {
        val dir = workspaces().singleOrNull() ?: return null
        val workspace = context.cacheManager().value.themeExtEditor.getWorkspaceByUuid(dir.name) ?: return null
        val theme = workspace.editor?.themes?.singleOrNull() ?: return null
        return workspace.extDir.subFile(theme.stylesheetPath()).takeIf { it.isFile }?.readText()?.let(::JSONObject)
    }

    /** The saved archive's stylesheet; none while it is not there whole. */
    private fun archived(): JSONObject? {
        val file = archives().singleOrNull { it.nameWithoutExtension !in before } ?: return null
        return try {
            ZipFile(file).use { zip ->
                // The archive holds its folders as entries of their own, stylesheets/ among them.
                val entry = zip.entries().asSequence()
                    .singleOrNull { !it.isDirectory && it.name.startsWith(STYLESHEETS) } ?: return null
                JSONObject(zip.getInputStream(entry).use { it.readBytes().decodeToString() })
            }
        } catch (_: java.io.IOException) {
            null // Read while Save put it into place: the next look finds it whole.
        }
    }

    private fun archives(): List<File> = File(context.filesDir, ExtensionManager.IME_THEME_PATH).listFiles().orEmpty()
        .filter { it.extension == ExtensionDefaults.FILE_EXTENSION }

    private fun themes() = extensions.themes.indexed.value.orEmpty()
    private fun made() = themes().filter { it.meta.id !in before }

    private fun workspaces(): List<File> =
        context.cacheManager().value.themeExtEditor.dir.listFiles().orEmpty().filter(File::isDirectory)

    /** Finishes the settings activities still open: the theme editor's, then the one under it. */
    private fun finishAll() {
        repeat(2) {
            val live = runner.resumedActivity?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@repeat
            h.main { live.finish() }
            h.waitFor("a settings activity did not finish") {
                var gone = false
                h.main { gone = live.isDestroyed }
                gone
            }
        }
        h.activity = null
    }

    private fun shown(): Boolean {
        var shown = false
        h.main { shown = h.ime()?.isInputViewShown == true }
        return shown
    }

    /** The manager scrolled to its end, where the extensions made on the device are listed. */
    private fun bottom() {
        repeat(SCROLLS) { if (!h.scroll(true)) return }
    }

    /** The fraction of [pixels] in the image's colour, allowing for the screen's rounding. */
    private fun magenta(pixels: IntArray) = pixels.count { p ->
        (p shr 16 and 0xff) >= NEAR_FULL && (p shr 8 and 0xff) <= NEAR_NONE && (p and 0xff) >= NEAR_FULL
    }.toDouble() / pixels.size

    private fun hash(pixels: IntArray): ByteArray = MessageDigest.getInstance("SHA-256")
        .digest(ByteBuffer.allocate(pixels.size * Int.SIZE_BYTES).apply { asIntBuffer().put(pixels) }.array())

    private fun top(node: Node) = Rect().also(node::getBoundsInScreen).top
    private fun area(node: Node) = Rect().also(node::getBoundsInScreen).let { it.width().toLong() * it.height() }

    /** Waits until [condition] holds and the screen has settled, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor(progress(name), condition = condition)
        h.settle("file_choice:$name did not settle")
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the step, after how many passed. */
    private fun progress(name: String) = "file_choice:$name after ${steps.length()}"

    /** Whether every one of [labels] is a line of a node's label on screen, or a part of one after a comma. */
    private fun shows(vararg labels: String): Boolean {
        val lines = h.nodes().flatMap { node -> h.label(node).split('\n').flatMap { it.split(", ") } }.toSet()
        return labels.all(lines::contains)
    }

    private fun shell(command: String): ByteArray =
        ParcelFileDescriptor.AutoCloseInputStream(h.automation.executeShellCommand(command)).use { it.readBytes() }

    private companion object {
        const val APP = "FlorisAppActivity"
        const val EDITOR = "ThemeEditorActivity"
        const val CREATE = "Create theme extension"
        const val VIEW_DETAILS = "View details"
        const val BUNDLED = "Bundled themes"
        const val FROM_EXISTING = "From existing"
        const val CREATE_ONE = "Create"
        const val FLORIS_DAY = "Floris Day"
        const val BUNDLED_THEMES = "org.florisboard.themes"
        const val FLORIS_DAY_ID = "floris_day"
        const val ADD = "Add"
        const val EDIT = "Edit"
        const val SAVE = "Save"
        const val FILES = "Manage archive files"
        const val FONTS = "Fonts"
        const val IMAGES = "Images"
        const val IMPORT_FILE = "Import file"
        /** The files picker's button that opens its list of places and other apps. */
        const val ROOTS = "Show roots"
        /** The photo picker's menu, and its entry that opens the files picker. */
        const val MORE = "More"
        const val BROWSE = "Browse\u2026"
        /** [FixturePicker]'s label in the test package's manifest. */
        const val PICKER = "AW fixture picker"
        const val FAMILY = "AwChoice"
        const val RULE = "@font `$FAMILY`"
        const val SOURCE = "Source"
        const val URI = "URI reference"
        const val WEIGHT = "Font weight"
        const val BOLD = "bold"
        const val KEY = "Key"
        const val WINDOW = "Window"
        const val FAMILY_PROPERTY = "Font family"
        const val FOREGROUND = "Foreground"
        const val CUSTOM = "Font family (custom)"
        const val BACKGROUND = "Background image"
        const val STYLESHEETS = "stylesheets/"
        /** A script font of Android's own, unlike the keyboard's in every letter. */
        const val SYSTEM_FONT = "/system/fonts/DancingScript-Regular.ttf"
        const val SQUARE = 64
        const val MAGENTA = 0xFFFF00FF.toInt()
        const val NEAR_FULL = 0xf0
        const val NEAR_NONE = 0x10
        /** English's QWERTY letters. */
        const val LETTERS = 26
        /** An anti-aliased letter's shades: a key with none drawn is one colour. */
        const val LETTER_SHADES = 4
        /** The least of the keys' middles another font changes, and of the keyboard the image covers. */
        const val MIN_CHANGED = 0.01
        const val MIN_COVERED = 0.01
        const val SCROLLS = 24
    }
}
