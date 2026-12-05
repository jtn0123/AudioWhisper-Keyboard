package com.jtn0123.audiowhisper.settingsui

import dev.patrickgold.florisboard.app.PrettyPrintConfig
import dev.patrickgold.florisboard.cacheManager
import org.florisboard.lib.kotlin.io.subFile
import org.florisboard.lib.snygg.SnyggStylesheet
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The Rust theme editor's Save, end to end (E25, docs/settings-device-runs.md): on the day manager, *Create theme
 * extension*, a bundled theme copied from Floris Day, then its *Edit* (Compose's *Manage component*), which opens the
 * editor in ThemeEditorActivity. There the first property is deleted and *Save* tapped. The stylesheet read back from
 * the extension editor's workspace must be the copy as the app writes it, less that one property, with every other
 * property as it was. The extension is then discarded, and no workspace is left, whether the step passes or fails.
 *
 * The receipt holds counts and booleans only, never a property's name or value.
 */
internal class SettingsThemeEditorDevice(private val h: SettingsHarness, private val stage: (String) -> Unit) {
    private val cacheManager by h.instrumentation.targetContext.cacheManager()
    private val runner get() = h.instrumentation as SettingsInstrumentation

    fun run(result: JSONObject) {
        stage("theme-editor:create")
        h.launch("settings/theme/manage/SELECT_DAY")
        on("FlorisAppActivity", "Create theme extension")
        check(workspaces().isEmpty()) { "an editor workspace was open before the step" }
        // A workspace outlives the process, and the app's start does not clear it, so a step that fails before its
        // Discard deletes the one it made. There was none before it, so every workspace there is its own.
        try {
            edit(result)
        } finally {
            cacheManager.themeExtEditor.deleteOthers(keep = "")
        }
    }

    private fun edit(result: JSONObject) {
        h.click("Create theme extension")
        on("FlorisAppActivity", "Bundled themes")
        h.click("Add")
        on("FlorisAppActivity", "From existing")
        h.click("Floris Day")
        h.click("Create")
        on("FlorisAppActivity", "Edit")
        val file = stylesheet()
        val copied = file.readText()
        val before = properties(JSONObject(canonical(copied)))
        stage("theme-editor:delete")
        h.click("Edit")
        on("ThemeEditorActivity", "Delete")
        h.click("Delete")
        h.waitFor("no undo bar after Delete") { h.find("Undo") != null }
        stage("theme-editor:save")
        h.click("Save")
        on("FlorisAppActivity", "Bundled themes")
        h.waitFor("the workspace's stylesheet is unchanged after Save") { file.readText() != copied }
        val after = properties(JSONObject(file.readText()))
        val removed = before.keys - after.keys
        check(removed.size == 1 && removed.single().substringBefore(SEP) == "@defines") {
            "Save did not remove exactly the deleted property (removed ${removed.size})"
        }
        check(after.keys.all { it in before }) { "Save added properties (${(after.keys - before.keys).size})" }
        check(after.all { (key, value) -> before[key] == value }) {
            "Save changed properties it was not asked to (${after.count { (key, value) -> before[key] != value }})"
        }
        stage("theme-editor:discard")
        h.click("Cancel")
        h.waitFor("Cancel did not ask about the unsaved extension") { h.find("Discard") != null }
        h.click("Discard")
        on("FlorisAppActivity", "Create theme extension")
        h.waitFor("the discarded extension left its workspace") { workspaces().isEmpty() }
        result.put("theme_editor", JSONObject().put("properties_before", before.size)
            .put("properties_after", after.size).put("removed", removed.size).put("others_kept", true)
            .put("workspace_left", false))
    }

    /** [label] on a Rust screen in [activity], the resumed one: the extension editor's, or the theme editor's own. */
    private fun on(activity: String, label: String) = h.waitFor("$label is not on $activity") {
        h.activity = runner.resumedActivity
        runner.resumedActivity?.javaClass?.simpleName == activity &&
            h.views(RustSettingsView::class.java).size == 1 && h.find(label) != null
    }

    private fun workspaces() = cacheManager.themeExtEditor.dir.listFiles()?.filter(File::isDirectory).orEmpty()

    /** The open workspace's one component's stylesheet, once the copy from Floris Day is in it. */
    private fun stylesheet(): File {
        var found: File? = null
        h.waitFor("the copied stylesheet is not in the workspace") {
            val workspace = workspaces().singleOrNull()?.let { cacheManager.themeExtEditor.getWorkspaceByUuid(it.name) }
            val theme = workspace?.editor?.themes?.singleOrNull()
            found = theme?.let { workspace.extDir.subFile(it.stylesheetPath()) }?.takeIf { it.length() > 0 }
            found != null
        }
        return checkNotNull(found)
    }

    /** [text] as the app writes it: the bundled file spells values its own way (`#rrggbb`, one padding for four). */
    private fun canonical(text: String) =
        SnyggStylesheet.fromJson(text, PrettyPrintConfig).getOrThrow().toJson(PrettyPrintConfig).getOrThrow()

    /** Each property of each rule, a font's source sets by place, as `rule SEP property` to its JSON. */
    private fun properties(sheet: JSONObject): Map<String, String> = buildMap {
        for (rule in sheet.keys()) {
            when (val value = sheet.get(rule)) {
                is JSONObject -> value.keys().forEach { put("$rule$SEP$it", value.get(it).toString()) }
                is JSONArray -> for (i in 0 until value.length()) {
                    val set = value.getJSONObject(i)
                    set.keys().forEach { put("$rule$SEP$i$SEP$it", set.get(it).toString()) }
                }
                else -> put(rule, value.toString())
            }
        }
    }

    private companion object { const val SEP = "\u0000" }
}
