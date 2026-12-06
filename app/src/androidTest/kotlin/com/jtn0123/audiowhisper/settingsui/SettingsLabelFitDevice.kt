package com.jtn0123.audiowhisper.settingsui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.util.TypedValue
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo
import com.jtn0123.audiowhisper.settings.SettingsCodecs
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.ime.core.DisplayLanguageNamesIn
import dev.patrickgold.florisboard.lib.FlorisLocale
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import dev.patrickgold.florisboard.lib.ext.ExtensionDefaults
import dev.patrickgold.florisboard.lib.ext.ExtensionManager
import dev.patrickgold.florisboard.subtypeManager
import dev.patrickgold.florisboard.themeManager
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A label too big for its box, on a device (E31, docs/label-fit-device.md).
 *
 * The test installs a theme extension of its own: Floris Day's stylesheet, with the space key's font at [SPACE_SP]
 * and the long-press box's at [POPUP_SP]. It adds three subtypes on the active one's layout, English (US), Hebrew
 * (Israel) and Chinese (China), and has language names shown in their own language, so the space key holds an
 * English name, a Hebrew one and a CJK one, each too wide for it at that size. (The active subtype may be the
 * keyboard's default, which is in no list and cannot be chosen by its id, so English is added too.) On the day
 * manager it chooses Floris Day, then the extension, and shows the keyboard on the preview field. For each subtype it
 * reads the keys, as the keyboard's own nodes place them, and their pixels. On English it also holds *e* until its
 * long-press popup opens, reads the choices' cells, and cancels the touch, so nothing is typed.
 *
 * On the extension each name must change the space key, and not a pixel of the keys outside the key as drawn. Its
 * line must start at the key's left for English and Chinese, and at its right for Hebrew. Each popup choice must
 * change its cell and keep clear of its sides; and, too tall for Compose's cell at the fit's floors, its row must
 * grow so that it keeps clear of its cell's top and bottom too (decided 2026-12-06). With the popup open, not a pixel
 * outside the cells and the held key may differ from the keyboard closed again, round the popup or over the keys.
 *
 * The extension is deleted, and the subtypes, the language names and the day theme put back, whether the test
 * passes or fails. The receipt names each step that passed by a boolean; its measures are the space key's size, the
 * margins of its lines and the choices' least clearance in pixels, and a count of cells. No setting's value and no
 * label is reported.
 */
internal class SettingsLabelFitDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val prefs by FlorisPreferenceStore
    private val keyboard = SettingsKeyboardCapture(h)
    private val steps = JSONObject()
    private val measures = JSONObject()
    private val subtypes get() = context.subtypeManager().value
    private lateinit var extensions: ExtensionManager
    private val archive get() = File(File(context.filesDir, ExtensionManager.IME_THEME_PATH),
        ExtensionDefaults.createFlexName(EXT_ID))

    /** The keys, the popup's cells when one is open, and the screen's pixels over all of them. */
    private class Shot(val keys: List<Rect>, val cells: List<Rect>, val area: Rect, val pixels: IntArray) {
        fun at(x: Int, y: Int) = pixels[(y - area.top) * area.width() + (x - area.left)]
        val space get() = keys.maxBy { it.width() }
        val keyArea get() = Rect().also { r -> keys.forEach(r::union) }
    }

    /**
     * One theme's shots: a shot for each subtype, in [LOCALES]' order; the popup's, open over [held], the key held for
     * it; and the keyboard closed again, read over the popup's place.
     */
    private class Drawn(val names: List<Shot>, val popup: Shot, val closed: Shot, val held: Rect)

    fun run(report: JSONObject) {
        h.awaitPreferences()
        val day = prefs.theme.dayThemeId.get()
        val saved = prefs.localization.subtypes.get()
        val active = prefs.localization.activeSubtypeId.get()
        val names = prefs.localization.displayLanguageNamesIn.get()
        h.main { extensions = context.extensionManager().value }
        check(themes().none { it.meta.id == EXT_ID } && !archive.exists()) { "the test's extension was installed" }
        try {
            install()
            val ids = addSubtypes(active)
            h.launch("settings/theme/manage/SELECT_DAY", ready = FLORIS_DAY)
            val plain = drawn(ExtensionComponentName(BUNDLED_THEMES, FLORIS_DAY_ID), FLORIS_DAY, ids, 1)
            val big = drawn(ExtensionComponentName(EXT_ID, THEME_ID), LABEL, ids, 2)
            names(plain, big)
            popup(plain, big)
        } finally {
            // A failure names its step; what is undone here leaves that name in place.
            val failedAt = h.lastStep
            finishAll()
            themes().filter { it.meta.id == EXT_ID }.forEach { ext -> h.main { extensions.delete(ext) } }
            archive.delete()
            runBlocking {
                prefs.localization.subtypes.set(saved).getOrThrow()
                prefs.localization.activeSubtypeId.set(active).getOrThrow()
                prefs.localization.displayLanguageNamesIn.set(names).getOrThrow()
                prefs.theme.dayThemeId.set(day).getOrThrow()
            }
            h.lastStep = failedAt
        }
        see("deleted") { themes().none { it.meta.id == EXT_ID } && !archive.exists() }
        see("restored") {
            prefs.localization.subtypes.get() == saved && prefs.localization.activeSubtypeId.get() == active &&
                prefs.localization.displayLanguageNamesIn.get() == names && prefs.theme.dayThemeId.get() == day &&
                subtypes.activeSubtype.id == active
        }
        report.put("label_fit", steps).put("label_fit_measures", measures)
    }

    /**
     * The extension's archive: Floris Day's stylesheet with the two sizes raised, written beside the theme folder
     * and moved into it whole, which the extension index watches for.
     */
    private fun install() {
        val sheet = JSONObject(context.assets.open(DAY_SHEET).use { it.readBytes().decodeToString() })
        sheet.getJSONObject(SPACE_RULE).put(FONT_SIZE, "${SPACE_SP}sp")
        sheet.getJSONObject(POPUP_RULE).put(FONT_SIZE, "${POPUP_SP}sp")
        val authors = JSONArray().put(AUTHOR)
        val meta = JSONObject().put("id", EXT_ID).put("version", "1.0.0").put("title", TITLE)
            .put("maintainers", authors).put("license", LICENSE)
        val theme = JSONObject().put("id", THEME_ID).put("label", LABEL).put("authors", authors).put("isNight", false)
        val manifest = JSONObject().put("\$", THEME_TYPE).put("meta", meta).put("themes", JSONArray().put(theme))
        val part = File(context.cacheDir, "$EXT_ID.part")
        ZipOutputStream(part.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(ExtensionDefaults.MANIFEST_FILE_NAME))
            zip.write(manifest.toString().toByteArray())
            zip.putNextEntry(ZipEntry("$STYLESHEETS/$THEME_ID.json"))
            zip.write(sheet.toString().toByteArray())
            zip.closeEntry()
        }
        check(part.renameTo(archive)) { "the archive was not moved into place" }
        see("installed") { themes().any { it.meta.id == EXT_ID } }
    }

    /**
     * A subtype for each of [LOCALES] on the layout of [active], the active subtype, and language names in their own
     * language: their ids, in that order. The subtype manager is made on first use, so this first waits until it has
     * read the active subtype.
     */
    private fun addSubtypes(active: Long): List<Long> {
        see("subtypes_read") { subtypes.activeSubtype.id == active }
        val base = subtypes.activeSubtype
        val taken = subtypes.subtypesFlow.value.map { it.id }.toSet()
        val ids = generateSequence(FIRST_ID) { it + 1 }.filter { it !in taken }.take(LOCALES.size).toList()
        val added = LOCALES.zip(ids) { tag, id ->
            base.copy(id = id, primaryLocale = FlorisLocale.fromTag(tag))
        }
        runBlocking {
            prefs.localization.displayLanguageNamesIn.set(DisplayLanguageNamesIn.NATIVE_LOCALE).getOrThrow()
            prefs.localization.subtypes.set(SettingsCodecs.subtypes(subtypes.subtypesFlow.value + added)).getOrThrow()
        }
        see("subtypes_added") { subtypes.subtypesFlow.value.map { it.id }.containsAll(ids) }
        return ids
    }

    /** The theme [name], labelled [label] on the manager, chosen and shown: each subtype's shot, and *e*'s popup. */
    private fun drawn(name: ExtensionComponentName, label: String, ids: List<Long>, n: Int): Drawn {
        switch(ids.first())
        h.top()
        h.reveal(label)
        // The radio button, not the box's title over it.
        val radio = h.nodes().filter { h.label(it) == label && it.className?.toString() == RADIO }
            .minBy { bounds(it).top }
        check(radio.performAction(Node.ACTION_CLICK)) { "$label refused" }
        see("previewed_$n") {
            prefs.theme.dayThemeId.get() == name && context.themeManager().value.previewThemeId.value == name
        }
        keyboard.showOnPreview()
        val shots = mutableListOf(read("${LOCALES.first()}_$n", popup = false) { true })
        val held = bounds(imeNodes().single { it.className?.toString() == KEY && it.text?.toString() == HELD })
        val popup = h.holdAt(held.exactCenterX(), held.exactCenterY()) { read("popup_$n", popup = true) { true } }
        picture(popup, n)
        val closed = read("closed_$n", popup = false, also = around(popup.cells)) { true }
        for ((tag, id) in LOCALES.zip(ids).drop(1)) {
            val before = shots.last()
            switch(id)
            shots += read("${tag}_$n", popup = false) { !same(before, it, before.space) }
        }
        keyboard.hideIme()
        return Drawn(shots, popup, closed, held)
    }

    /**
     * The space key's language names on both themes: each too wide for the key at the extension's size, drawn inside
     * the key as drawn, and from the start of its direction, Hebrew's at the right.
     */
    private fun names(plain: Drawn, big: Drawn) {
        val all = listOf(plain, big).flatMap { it.names + it.popup + it.closed }
        step("keys_found", all.all { it.keys == all.first().keys })
        val space = plain.names.first().space
        val key = drawnKey(plain.names.first(), space)
        measures.put("space_key", JSONArray(listOf(key.width(), key.height())))
        step("names_too_wide", LOCALES.all { natural(name(it), SPACE_SP) > key.width() })
        step("names_differ", listOf(plain, big).all { d ->
            d.names.indices.all { i -> d.names.indices.all { j -> i == j || !same(d.names[i], d.names[j], space) } }
        })
        for ((i, tag) in LOCALES.withIndex()) {
            step("space_drawn_$tag", !same(plain.names[i], big.names[i], space))
            step("space_inside_$tag", sameOutside(plain.names[i], big.names[i], listOf(key), plain.names[i].keyArea))
            val (left, right) = margins(big.names[i], key)
            measures.put("margins_$tag", JSONArray(listOf(left, right)))
            if (tag == HEBREW) step("from_right_$tag", right < left) else step("from_left_$tag", left < right)
        }
    }

    /**
     * The space key as drawn inside its touch box [touch] on [s]: the extent of the key's own colour, the commonest
     * there. The touch boxes tile the keyboard, gaps and all.
     */
    private fun drawnKey(s: Shot, touch: Rect): Rect {
        val fill = commonest(s, touch)
        val rows = touch.top until touch.bottom
        val columns = touch.left until touch.right
        val xs = columns.filter { x -> rows.any { s.at(x, it) == fill } }
        val ys = rows.filter { y -> columns.any { s.at(it, y) == fill } }
        return Rect(xs.first(), ys.first(), xs.last() + 1, ys.last() + 1)
    }

    /** [tag]'s language in its own language, as the space key names it. */
    private fun name(tag: String) = Locale.forLanguageTag(tag).let { it.getDisplayName(it) }

    /** The width of [label] on one line at [sp], in the system's font. */
    private fun natural(label: String, sp: Int): Float {
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), context.resources.displayMetrics)
        return Paint().apply { textSize = size }.measureText(label)
    }

    private fun commonest(s: Shot, box: Rect): Int =
        (box.top until box.bottom).flatMap { y -> (box.left until box.right).map { s.at(it, y) } }
            .groupingBy { it }.eachCount().maxBy { it.value }.key

    /**
     * *e*'s popup on both themes: as many cells, in the same columns, each choice too wide for its cell at the
     * extension's size, drawn anew and narrowed to keep clear of its cell's sides. At the fit's floors a choice is
     * still taller than Compose's cell, so the extension's rows are grown, the popup is on screen, and every choice
     * keeps clear of its cell's top and bottom (decided 2026-12-06). On each theme, not a pixel outside its cells and
     * the held key differs from the keyboard closed again, round the popup or over the keys.
     */
    private fun popup(plain: Drawn, big: Drawn) {
        val (compose, cells) = plain.popup.cells to big.popup.cells
        measures.put("cells", cells.size)
        val columns = { c: List<Rect> -> c.map { it.left to it.right } }
        step("cells_found", cells.size >= MIN_CELLS && columns(compose) == columns(cells))
        step("choices_too_wide", natural(HELD, POPUP_SP) > cells.maxOf { it.width() })
        step("choices_too_tall", line(POPUP_SP * MIN_TEXT_SCALE) > compose.maxOf { it.height() })
        measures.put("rows", JSONArray(listOf(compose.maxOf { it.height() }, cells.minOf { it.height() })))
        step("rows_grown", cells.indices.all { cells[it].height() > compose[it].height() })
        val screen = checkNotNull(runner.resumedActivity).windowManager.maximumWindowMetrics.bounds
        step("popup_on_screen", cells.all(screen::contains))
        step("choices_drawn", cells.all { plain.popup.area.contains(it) && !same(plain.popup, big.popup, it) })
        val clear = cells.minOf { clearance(big.popup, it) }
        measures.put("choice_clearance", clear)
        step("choices_narrowed", clear > 0 && compose.all { clearance(plain.popup, it) > 0 })
        val whole = cells.minOf { rowClearance(big.popup, it) }
        measures.put("choice_row_clearance", whole)
        step("choices_whole", whole > 0 && compose.all { rowClearance(plain.popup, it) > 0 })
        // Open against closed on each theme: the app behind the popup differs between the themes' shots.
        val changed = { d: Drawn, over: Rect -> !sameOutside(d.closed, d.popup, d.popup.cells + d.held, over) }
        step("choices_inside", listOf(plain, big).none { changed(it, around(it.popup.cells)) })
        step("popup_contained", listOf(plain, big).none { changed(it, it.popup.keyArea) })
    }

    /**
     * [s]'s popup, cropped to its cells, as a picture the runner takes and deletes: `files/label-fit-popup-[n].png`.
     * Nothing but the choices is in it.
     */
    private fun picture(s: Shot, n: Int) {
        val box = Rect().also { r -> s.cells.forEach(r::union) }
        val (width, height) = box.width() to box.height()
        val crop = IntArray(width * height) { s.at(box.left + it % width, box.top + it / width) }
        val bitmap = Bitmap.createBitmap(crop, width, height, Bitmap.Config.ARGB_8888)
        File(context.filesDir, "$PICTURE$n.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    /** The height of a line at [sp], from its font's ascent to its descent, in the system's font. */
    private fun line(sp: Float): Float {
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
        return Paint().apply { textSize = size }.fontMetrics.let { it.descent - it.ascent }
    }

    /**
     * How far the choice in cell [c] of [s] keeps from the cell's top and bottom, in pixels, over the cell's middle
     * half across: 0 when its ink reaches one, as a choice cut at its cell's edge does. The edges are taken [EDGE_PX]
     * in, clear of the cells' rounded bounds.
     */
    private fun rowClearance(s: Shot, c: Rect): Int {
        val rows = (c.top + EDGE_PX) until (c.bottom - EDGE_PX)
        val columns = (c.left + c.width() / 4) until (c.right - c.width() / 4)
        val fill = commonest(s, c)
        val inked = rows.filter { y -> columns.any { s.at(it, y) != fill } }
        check(inked.isNotEmpty()) { "no choice in a popup cell" }
        return minOf(inked.first() - rows.first, rows.last - inked.last())
    }

    /**
     * How far the choice in cell [c] of [s] keeps from the cell's sides, in pixels, over the cell's middle half: 0 when
     * its ink reaches one. A choice too wide is narrowed to fit its cell ([rowClearance] asks the top and bottom). The
     * sides are taken [EDGE_PX] in, clear of the cells' rounded bounds.
     */
    private fun clearance(s: Shot, c: Rect): Int {
        val columns = (c.left + EDGE_PX) until (c.right - EDGE_PX)
        val rows = (c.top + c.height() / 4) until (c.bottom - c.height() / 4)
        val fill = commonest(s, c)
        val inked = columns.filter { x -> rows.any { s.at(x, it) != fill } }
        check(inked.isNotEmpty()) { "no choice in a popup cell" }
        return minOf(inked.first() - columns.first, columns.last - inked.last())
    }

    /**
     * The popup's [cells] and [AROUND_DP] round them: where a choice drawn too big would reach. Above the keyboard it
     * is the app's window, the preview field's cursor clear of it.
     */
    private fun around(cells: List<Rect>) =
        Rect().also { r -> cells.forEach(r::union) }.apply { inset(-px(AROUND_DP), -px(AROUND_DP)) }

    /**
     * The keys, with the popup's cells when [popup] and with no popup open otherwise, and their pixels over them,
     * round the popup's cells, and over [also]: once they lie on screen, [accept] takes them, and two reads [READ_MS]
     * apart agree.
     */
    private fun read(name: String, popup: Boolean, also: Rect? = null, accept: (Shot) -> Boolean): Shot {
        val screen = checkNotNull(runner.resumedActivity).windowManager.maximumWindowMetrics.bounds
        var last: Shot? = null
        var steady: Shot? = null
        h.waitFor(progress(name)) {
            val keys = imeNodes().filter { it.className?.toString() == KEY }.map(::bounds)
                .sortedWith(compareBy({ it.top }, { it.left }))
            val cells = cells()
            val area = Rect().also { r -> keys.forEach(r::union) }.apply {
                if (popup && cells.isNotEmpty()) union(around(cells))
                also?.let(::union)
            }
            val open = if (popup) cells.size >= MIN_CELLS else cells.isEmpty()
            val placed = keys.size >= MIN_KEYS && open && screen.contains(area)
            val now = if (placed) Shot(keys, cells, area, pixels(area)) else null
            val agreed = now != null && last?.let {
                it.keys == now.keys && it.cells == now.cells && it.pixels.contentEquals(now.pixels)
            } == true
            last = now
            if (agreed && accept(checkNotNull(now))) steady = now
            if (steady == null) SystemClock.sleep(READ_MS)
            steady != null
        }
        step(name, true)
        return checkNotNull(steady)
    }

    /** The open popup's choices, as the keyboard's nodes place them, left to right and top to bottom. */
    private fun cells(): List<Rect> = imeNodes().filter { it.isTextEntryKey && it.className?.toString() == BUTTON }
        .map(::bounds).sortedWith(compareBy({ it.top }, { it.left }))

    private fun imeNodes(): List<Node> {
        h.automation.clearCache()
        val root = h.automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root
        val out = mutableListOf<Node>()
        fun walk(n: Node?) {
            if (n == null) return
            out += n
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return out
    }

    /** The screen's pixels in [area], from one screenshot. */
    private fun pixels(area: Rect): IntArray {
        val shot = checkNotNull(h.automation.takeScreenshot())
        val soft = if (shot.config == Bitmap.Config.HARDWARE) shot.copy(Bitmap.Config.ARGB_8888, false) else shot
        val out = IntArray(area.width() * area.height())
        soft.getPixels(out, 0, area.width(), area.left, area.top, area.width(), area.height())
        if (soft !== shot) soft.recycle()
        shot.recycle()
        return out
    }

    /** Whether [a] and [b] hold the same pixels in [box]. */
    private fun same(a: Shot, b: Shot, box: Rect): Boolean =
        (box.top until box.bottom).all { y -> (box.left until box.right).all { x -> a.at(x, y) == b.at(x, y) } }

    /** Whether [a] and [b] hold the same pixels in [over], outside every one of [boxes]. */
    private fun sameOutside(a: Shot, b: Shot, boxes: List<Rect>, over: Rect): Boolean =
        (over.top until over.bottom).all { y ->
            (over.left until over.right).all { x -> boxes.any { it.contains(x, y) } || a.at(x, y) == b.at(x, y) }
        }

    /**
     * Where the label's ink lies across [key], the key as drawn, in [s]: the columns left of it and right of it. The
     * rows taken are clear of the key's rounded corners, and the ink is whatever differs from the key's own colour.
     */
    private fun margins(s: Shot, key: Rect): Pair<Int, Int> {
        val rows = (key.top + px(CORNER_DP)) until (key.bottom - px(CORNER_DP))
        val fill = commonest(s, key)
        val inked = (key.left until key.right).filter { x -> rows.any { s.at(x, it) != fill } }
        check(inked.isNotEmpty()) { "no label on the space key" }
        return (inked.first() - key.left) to (key.right - 1 - inked.last())
    }

    /** The subtype [id] made active, as the language key would. */
    private fun switch(id: Long) {
        h.main { subtypes.switchToSubtypeById(id) }
        h.waitFor(progress("subtype")) { subtypes.activeSubtype.id == id }
    }

    private fun themes() = extensions.themes.indexed.value.orEmpty()

    /** Finishes the settings activity still open. */
    private fun finishAll() {
        val live = runner.resumedActivity?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        h.main { live.finish() }
        h.waitFor("a settings activity did not finish") {
            var gone = false
            h.main { gone = live.isDestroyed }
            gone
        }
        h.activity = null
    }

    private fun bounds(node: Node) = Rect().also(node::getBoundsInScreen)
    private fun px(dp: Int) = (dp * context.resources.displayMetrics.density).toInt()

    /** Waits until [condition] holds, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor(progress(name), condition = condition)
        step(name, condition())
    }

    /** Records [name] when it [passed]; a failure names it. */
    private fun step(name: String, passed: Boolean) {
        h.lastStep = progress(name)
        check(passed) { h.lastStep }
        steps.put(name, true)
    }

    /** A step's name for a failure: the step, after how many passed. */
    private fun progress(name: String) = "label_fit:$name after ${steps.length()}"

    private companion object {
        const val EXT_ID = "local.aw.labelfit"
        const val THEME_ID = "label_fit"
        /** The extension's theme's label on the manager; it is no setting's value. */
        const val LABEL = "AW label fit"
        /** The extension's title, over its box on the manager. */
        const val TITLE = "AW label fit extension"
        const val AUTHOR = "AW test"
        const val LICENSE = "apache-2.0"
        const val THEME_TYPE = "ime.extension.theme"
        const val BUNDLED_THEMES = "org.florisboard.themes"
        const val FLORIS_DAY_ID = "floris_day"
        const val FLORIS_DAY = "Floris Day"
        /** Where a theme extension keeps a theme's stylesheet, unless its manifest names another place. */
        const val STYLESHEETS = "stylesheets"
        const val DAY_SHEET = "ime/theme/$BUNDLED_THEMES/$STYLESHEETS/$FLORIS_DAY_ID.json"
        const val SPACE_RULE = "key[code=32]"
        const val POPUP_RULE = "key-popup-box"
        const val FONT_SIZE = "font-size"
        /** The space key's size, three times Floris Day's: no language name here fits on one line. */
        const val SPACE_SP = 36
        /** The long-press box's, four times Floris Day's: a choice is twice as wide as its cell. */
        const val POPUP_SP = 96
        /** The fit's floor on a label's size, `smartbar_fit::MIN_TEXT_SCALE`. */
        const val MIN_TEXT_SCALE = 0.75f
        const val PICTURE = "label-fit-popup-"
        const val HEBREW = "he-IL"
        /**
         * The added subtypes' languages, in the order the test shows them. With their countries, so that each name has
         * a second word, in brackets, and is too wide for the space key.
         */
        val LOCALES = listOf("en-US", HEBREW, "zh-CN")
        const val FIRST_ID = 31_001L
        /** The key held for its popup: on QWERTY, *e* has the most choices. */
        const val HELD = "e"
        const val KEY = "android.inputmethodservice.Keyboard\$Key"
        const val BUTTON = "android.widget.Button"
        const val RADIO = "android.widget.RadioButton"
        /** A letter layout's keys, at least; and a popup's cells. */
        const val MIN_KEYS = 30
        const val MIN_CELLS = 2
        /** More than the key's corner radius. */
        const val CORNER_DP = 8
        /** Room round the popup's cells: its box's padding, and more. */
        const val AROUND_DP = 16
        const val EDGE_PX = 2
        const val READ_MS = 150L
    }
}
