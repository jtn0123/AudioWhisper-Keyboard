package com.jtn0123.audiowhisper.settingsui

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import dev.patrickgold.florisboard.extensionManager
import dev.patrickgold.florisboard.lib.ext.Extension
import dev.patrickgold.florisboard.lib.ext.ExtensionMaintainer
import dev.patrickgold.florisboard.lib.ext.ExtensionManager
import org.json.JSONObject
import kotlin.math.abs

/**
 * The Rust extension screens on a device (E36, docs/extension-screens-device.md), walked through the accessibility
 * tree as stage4-extensions.md's Part 1 check walked them by hand: the home, with where extensions come from, the
 * update box and the three lists, and its two links; the theme list and a built-in theme extension's page, its
 * maintainer's dialog across a rotation, Up and Back; a keyboard extension's page, which lists no components, and a
 * language pack extension's; the not-found page, *Check for Updates*, and a list that asks for the home's boxes; and a
 * theme extension made with *Create extension* and saved at once, whose box has *Edit* and whose page has *Delete*,
 * deleted after its question survives a rotation. A link that leaves the app is caught, never opened.
 *
 * The receipt names each step that passed by a boolean, and a failure names the step. Extension titles and ids are
 * compared, never reported. An extension the step made is deleted even when it fails.
 */
internal class SettingsExtensionsDevice(private val h: SettingsHarness) {
    private val context = h.instrumentation.targetContext
    private lateinit var extensions: ExtensionManager
    private val runner get() = h.instrumentation as SettingsInstrumentation
    private val steps = JSONObject()
    private val links = Links(context.packageName)
    private var before = emptySet<String>()

    fun run(report: JSONObject) {
        // The app makes its managers on the main thread once it has started; the home's opening waits for that.
        h.launch("ext", ready = HOME)
        h.main { extensions = context.extensionManager().value }
        before = installed().map { it.meta.id }.toSet()
        check(themes().none(extensions::canDelete)) { "a theme extension made here was installed before the step" }
        h.instrumentation.addMonitor(links)
        try {
            home()
            themePage()
            pages()
            routes()
            made()
        } finally {
            h.instrumentation.removeMonitor(links)
            h.automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
            h.close()
            installed().filter { it.meta.id !in before }.forEach { made -> h.main { extensions.delete(made) } }
        }
        report.put("extensions", steps)
    }

    /** The home's boxes and lists, and its two links: the store, and the store's update check for every extension. */
    private fun home() {
        see("home") { shows(STORE, IMPORT, SEARCH, THEMES, KEYBOARDS, PACKS) }
        h.click(STORE)
        see("store_link") { links.last()?.data?.host == STORE_HOST }
        h.click(SEARCH)
        see("update_link") { links.last()?.let(::updates) == true }
    }

    /** The theme list, a built-in theme extension's page and its maintainer's dialog; Up, then Back, home. */
    private fun themePage() {
        val first = themes().first()
        val maintainer = first.meta.maintainers.first { it.email != null || it.url != null }
        h.click(THEMES)
        see("theme_list") { shows(CREATE, DETAILS, first.meta.title) && !shows(EDIT) }
        h.click(DETAILS)
        see("theme_page") { shows(first.meta.title, MAINTAINERS, ID, VERSION, LICENSE) }
        see("theme_page_whole") { anywhere(EXPORT) && anywhere(THEME_PARTS) && !anywhere(DELETE) }
        h.top()
        h.click(maintainer.name)
        see("maintainer_dialog") { shows(maintainer.name, CANCEL) && address(maintainer) }
        rotate(UiAutomation.ROTATION_FREEZE_90)
        see("maintainer_dialog_rotated") { shows(maintainer.name, CANCEL) && address(maintainer) }
        rotate(UiAutomation.ROTATION_FREEZE_0)
        h.click(CANCEL)
        see("maintainer_dialog_closed") { !address(maintainer) && shows(MAINTAINERS) }
        h.click(UP)
        see("up_to_list") { shows(CREATE, first.meta.title) }
        h.back()
        see("back_to_home") { shows(STORE, THEMES) }
    }

    /** A keyboard extension's page lists no components; a language pack extension's lists its packs. */
    private fun pages() {
        val keyboard = extensions.keyboardExtensions.indexed.value.orEmpty().first()
        h.click(KEYBOARDS)
        h.click(DETAILS)
        see("keyboard_page") { shows(keyboard.meta.title, ID) }
        see("keyboard_page_whole") { anywhere(EXPORT) && !anywhere(THEME_PARTS) && !anywhere(PACK_PARTS) }
        see("keyboard_page_no_components") { !anywhere(NONE_FOUND) }
        h.back()
        h.back()
        val pack = extensions.languagePacks.indexed.value.orEmpty().first()
        see("back_to_home_again") { shows(PACKS) }
        h.click(PACKS)
        h.click(DETAILS)
        see("pack_page") { shows(pack.meta.title, ID) }
        see("pack_page_whole") { anywhere(PACK_PARTS) }
    }

    /** Routes no row opens from the home: a page with no extension, *Check for Updates*, and a list's store boxes. */
    private fun routes() {
        h.launch("ext/view/$MISSING", ready = NOT_FOUND)
        see("not_found") { shows(NOT_FOUND) }
        h.launch("ext/check-updates", ready = UPDATES)
        see("check_updates") { shows(SEARCH) && !shows(STORE) }
        h.launch("ext/list/EXT_THEME?showUpdate=true", ready = THEMES)
        see("theme_list_with_store") { shows(STORE, SEARCH, CREATE) }
    }

    /** A theme extension made and saved at once: Edit in its box, Delete on its page, and its question. */
    private fun made() {
        h.launch("ext/list/EXT_THEME", ready = THEMES)
        h.click(CREATE)
        see("editor") { shows(SAVE, THEME_PARTS) }
        h.click(SAVE)
        var made: Extension? = null
        see("made") { made = themes().firstOrNull { it.meta.id !in before }; made != null && shows(CREATE) }
        val title = checkNotNull(made).meta.title
        see("made_box_edit") { anywhere(EDIT) }
        detailsBeside(EDIT)
        see("made_page") { shows(title) && anywhere(NONE_FOUND) && anywhere(DELETE) }
        h.reveal(DELETE)
        h.click(DELETE)
        val asks = { shows(CONFIRM) && h.nodes().any { "\"$title\"" in h.label(it) } }
        see("delete_question") { asks() }
        rotate(UiAutomation.ROTATION_FREEZE_90)
        see("delete_question_rotated") { asks() }
        rotate(UiAutomation.ROTATION_FREEZE_0)
        val confirm = h.nodes().filter { h.label(it) == DELETE && it.isClickable }.lastOrNull()
        check(confirm?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) { "the question's Delete refused" }
        see("deleted") { themes().none { it.meta.id !in before } && shows(CREATE) }
    }

    /** Opens the page of the box whose [label] button is on screen first: its View details, level with it. */
    private fun detailsBeside(label: String) {
        h.reveal(label)
        val nodes = h.nodes()
        fun middle(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen).centerY()
        val beside = middle(nodes.first { h.label(it) == label && it.isClickable })
        val details = nodes.filter { h.label(it) == DETAILS && it.isClickable }.minBy { abs(middle(it) - beside) }
        check(details.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "View details refused" }
    }

    /** Waits until [condition] holds and the screen has settled, and records [name]. */
    private fun see(name: String, condition: () -> Boolean) {
        h.waitFor("extensions:$name", condition = condition)
        h.settle("extensions:$name did not settle")
        check(condition()) { "extensions:$name" }
        steps.put(name, true)
    }

    /** Whether every one of [labels] is a line of a node's label on screen, or a part of one after a comma. */
    private fun shows(vararg labels: String): Boolean {
        val lines = h.nodes().flatMap { node -> h.label(node).split('\n').flatMap { it.split(", ") } }.toSet()
        return labels.all(lines::contains)
    }

    /**
     * Whether the maintainer's dialog offers their first address as a button labelled with it, without `mailto:`, that
     * says what it is (Email or Website) as its state.
     */
    private fun address(maintainer: ExtensionMaintainer): Boolean {
        val (kind, link) = maintainer.email?.let { EMAIL to it.removePrefix("mailto:") } ?: (WEBSITE to maintainer.url)
        return h.nodes().any { it.isClickable && it.stateDescription?.toString() == kind && h.label(it) == link }
    }

    /** Whether [label] is anywhere on the screen, scrolling from the top to the end. Leaves it at the top. */
    private fun anywhere(label: String): Boolean {
        h.top()
        var found = shows(label)
        while (!found && h.scroll(true)) found = shows(label)
        h.top()
        return found
    }

    private fun rotate(rotation: Int) {
        val old = runner.resumedActivity
        check(h.automation.setRotation(rotation)) { "the device did not turn" }
        h.waitFor("rotation did not recreate the activity") {
            runner.resumedActivity.let { it != null && it !== old }
        }
        h.activity = runner.resumedActivity
        h.settle("rotation did not settle")
    }

    /** The update link: the store's check-updates page, naming every installed extension's id and version. */
    private fun updates(intent: Intent): Boolean {
        val link = intent.data ?: return false
        val fragment = link.fragment ?: return false
        return link.host == STORE_HOST && link.path == "/check-updates" &&
            installed().all { "\"${it.meta.id}\":\"${it.meta.version}\"" in fragment }
    }

    private fun themes(): List<Extension> = extensions.themes.indexed.value.orEmpty()

    private fun installed(): List<Extension> = extensions.keyboardExtensions.indexed.value.orEmpty() + themes() +
        extensions.languagePacks.indexed.value.orEmpty()

    /** Catches what leaves the app, a browser or a mail app, and keeps its intent; lets the app's own pass. */
    private class Links(private val pkg: String) : Instrumentation.ActivityMonitor() {
        private val seen = mutableListOf<Intent>()

        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.component?.packageName == pkg || intent.`package` == pkg) return null
            synchronized(seen) { seen.add(intent) }
            return Instrumentation.ActivityResult(0, null)
        }

        fun last(): Intent? = synchronized(seen) { seen.lastOrNull() }
    }

    private companion object {
        const val HOME = "Addons & Extensions"
        const val STORE = "Visit Addons Store"
        const val IMPORT = "Import"
        const val SEARCH = "Search for Updates"
        const val UPDATES = "Check for Updates"
        const val THEMES = "Theme extensions"
        const val KEYBOARDS = "Keyboard extensions"
        const val PACKS = "Language pack extensions"
        const val CREATE = "Create extension"
        const val DETAILS = "View details"
        const val EDIT = "Edit"
        const val DELETE = "Delete"
        const val EXPORT = "Export"
        const val SAVE = "Save"
        const val CANCEL = "Cancel"
        const val UP = "Back"
        const val MAINTAINERS = "Maintainers"
        const val ID = "ID"
        const val VERSION = "Version"
        const val LICENSE = "License"
        const val EMAIL = "Email"
        const val WEBSITE = "Website"
        const val THEME_PARTS = "Bundled themes"
        const val PACK_PARTS = "Bundled language packs"
        const val NONE_FOUND = "This extension archive does not contain any bundled components."
        const val NOT_FOUND = "Extension not found"
        const val CONFIRM = "Confirm delete"
        const val STORE_HOST = "beta.addons.florisboard.org"
        /** An id no extension has. */
        const val MISSING = "aw-missing"
    }
}
