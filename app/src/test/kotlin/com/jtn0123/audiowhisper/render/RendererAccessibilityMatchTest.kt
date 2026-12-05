package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SemanticRules
import com.jtn0123.audiowhisper.rust.RenderProtocol.*
import dev.patrickgold.florisboard.ime.text.key.KeyCode
import kotlinx.serialization.json.*
import java.io.File
import java.util.Locale
import kotlin.test.*

/**
 * Rust's spoken labels for every bundled layout key and quick action, checked against the golden
 * tapes the frozen Compose and LatinIME rules recorded before they were deleted
 * (docs/phase6-kotlin-references.md); and the renderer's semantics crossing JNI.
 */
class RendererAccessibilityMatchTest {
    @Test fun everyRetainedLayoutAndPopupLabelMatchesComposeAndLatinImeFallback() {
        val files = File("src/main/assets/ime/keyboard").walkTopDown()
            .filter { it.isFile && it.extension == "json" }.sortedBy { it.path }.toList()
        assertTrue(files.count { "/layouts/" in it.path } > 50)
        val fixtures = files.flatMap { file -> leaves(Json.parseToJsonElement(file.readText())).toList() }
        assertTrue(fixtures.size > 1000)
        var checks = 0
        val tape = GoldenTape("accessibility-keys")
        for (shift in listOf("unshifted", "shifted_manual", "shifted_automatic", "caps_lock")) {
            val data = fixtures.map { n ->
                val code = n["code"]?.jsonPrimitive?.intOrNull ?: -902
                var label = n["label"]?.jsonPrimitive?.contentOrNull ?: ""
                if (n["$"]?.jsonPrimitive?.contentOrNull == "auto_text_key") {
                    label = if (shift == "unshifted") label.lowercase(Locale.ROOT) else label.uppercase(Locale.ROOT)
                }
                code to label
            }
            val actual = SemanticRules.labels(data.map { it.first }.toIntArray(), data.map { it.second }.toTypedArray(), shift)
            data.forEachIndexed { i, (code, _) ->
                tape.record(listOf("$code $shift", actual[i]))
                checks++
            }
        }
        tape.finish()
        println("Accessibility labels: ${files.size} retained JSON files, ${fixtures.size} key/popup leaves, $checks shift cases")
    }
    @Test fun deleteWordEscapeAndDomainKeysAreReadAsTheFrozenRulesReadThem() {
        // ReferenceAccessibilityLabels (deleted in b1ef39dce) read a delete-word key "Delete", an escape key
        // "Escape", and a top-level-domain key by the symbol names, not as an action; no layout has the first two.
        val codes = intArrayOf(KeyCode.DELETE_WORD, KeyCode.ESCAPE, KeyCode.URI_COMPONENT_TLD)
        assertEquals(listOf("Delete", "Escape", "Period"), SemanticRules.labels(codes, arrayOf("", "", "."), "unshifted").toList())
    }
    @Test fun everyComposeQuickActionAndLitStateAndInsertTextMatches() {
        val data = QUICK_ACTIONS.map { it to "" } +
            listOf(0 to "whole text, not its first glyph", 0 to "", -902 to "é🙂")
        val tape = GoldenTape("accessibility-actions")
        for (lit in 0..2) {
            val actual = SemanticRules.labels(data.map { it.first }.toIntArray(), data.map { it.second }.toTypedArray(), "unshifted", lit)
            data.forEachIndexed { i, (code, _) -> tape.record(listOf("$code $lit", actual[i])) }
        }
        tape.finish()
    }
    @Test fun actualSceneSnapshotAndActionPacketsCrossJniWithoutAndroid() {
        KeyboardRenderer(emptyArray()).use { r ->
            r.theme("""{"${'$'}schema":"https://schemas.florisboard.org/snygg/v2/stylesheet"}""",emptyArray(),intArrayOf(),floatArrayOf(1f,1f,1f))
            r.semanticConfig(arrayOf("access_shift_on"),arrayOf("Localized shift"),emptyArray(),intArrayOf(0,1),intArrayOf(),intArrayOf(),intArrayOf(0,0))
            fun update(shift: String) = r.update(floatArrayOf(200f,200f,40f,50f,60f),arrayOf("characters",shift,"modifier","character"),
                intArrayOf(),floatArrayOf(0f,0f,50f,60f,0f,0f,50f,60f,1f,-11f,50f,0f,100f,60f,50f,0f,100f,60f,1f,101f),
                arrayOf("","","","e","",""),emptyArray())
            update("unshifted")
            val first = Json.parseToJsonElement(r.semanticChanges(0)).jsonObject.getValue("nodes").jsonArray
            assertEquals("Shift",first[0].jsonObject.getValue("description").jsonPrimitive.content)
            update("shifted_manual")
            val shifted = Json.parseToJsonElement(r.semanticChanges(0)).jsonObject.getValue("nodes").jsonArray
            assertEquals("Localized shift",shifted[0].jsonObject.getValue("description").jsonPrimitive.content)
            assertEquals(first.map { it.jsonObject["id"] },shifted.map { it.jsonObject["id"] })
            assertContentEquals(intArrayOf(KEY_DOWN,1,-1,KEY_UP,1,-1),r.semanticAction(2,ACCESS_CLICK))
            assertContentEquals(intArrayOf(KEY_DOWN,1,-1,OPEN_POPUP,1,-1),r.semanticAction(2,ACCESS_LONG_CLICK))
            r.popup(1,arrayOf("é","è"),intArrayOf(233,232));r.popupGrid(0,false)
            val all = Json.parseToJsonElement(r.semanticChanges(0)).jsonObject.getValue("nodes").jsonArray
                .map { it.jsonObject }
            val popup = all.filter { it.getValue("role").jsonPrimitive.content == "popup item" }
            assertEquals(2,popup.size)
            // The choices read straight after the held key, each naming the node read before it,
            // and stay drawn on top for touch.
            val ids = all.map { it.getValue("id").jsonPrimitive.int }
            assertEquals(ids.indexOf(2) + 1, ids.indexOf(popup[0].getValue("id").jsonPrimitive.int))
            assertEquals(listOf<Int?>(null) + ids.dropLast(1), all.map { it.getValue("after").jsonPrimitive.intOrNull })
            fun layer(n: JsonObject) = n.getValue("layer").jsonPrimitive.int
            assertTrue(popup.minOf(::layer) > (all - popup.toSet()).maxOf(::layer))
            assertContentEquals(intArrayOf(POPUP_SELECT,0,-1),r.semanticAction(popup[0].getValue("id").jsonPrimitive.int,ACCESS_CLICK))
            assertFalse(Json.parseToJsonElement(r.semanticChanges(0)).jsonObject.getValue("popup").jsonPrimitive
                .boolean)
        }
    }
    private companion object {
        /** Every code a Compose quick action named, in the order the tape asks them. */
        val QUICK_ACTIONS = listOf(
            KeyCode.ARROW_UP, KeyCode.ARROW_DOWN, KeyCode.ARROW_LEFT, KeyCode.ARROW_RIGHT,
            KeyCode.CLIPBOARD_CLEAR_PRIMARY_CLIP, KeyCode.CLIPBOARD_COPY, KeyCode.CLIPBOARD_CUT,
            KeyCode.CLIPBOARD_PASTE, KeyCode.CLIPBOARD_SELECT_ALL, KeyCode.FORWARD_DELETE,
            KeyCode.IME_UI_MODE_CLIPBOARD, KeyCode.IME_UI_MODE_MEDIA, KeyCode.LANGUAGE_SWITCH,
            KeyCode.SETTINGS, KeyCode.UNDO, KeyCode.REDO, KeyCode.TOGGLE_ACTIONS_OVERFLOW,
            KeyCode.TOGGLE_INCOGNITO_MODE, KeyCode.TOGGLE_AUTOCORRECT, KeyCode.VOICE_INPUT,
            KeyCode.READ_ALOUD, KeyCode.IME_HIDE_UI, KeyCode.TOGGLE_COMPACT_LAYOUT, KeyCode.NOOP,
            KeyCode.DRAG_MARKER,
        )
    }
    private fun leaves(value: JsonElement): Sequence<JsonObject> = sequence {
        when (value) {
            is JsonObject -> {
                if ("code" in value || "codePoints" in value) yield(value)
                value.values.forEach { yieldAll(leaves(it)) }
            }
            is JsonArray -> value.forEach { yieldAll(leaves(it)) }
            else -> Unit
        }
    }
}
