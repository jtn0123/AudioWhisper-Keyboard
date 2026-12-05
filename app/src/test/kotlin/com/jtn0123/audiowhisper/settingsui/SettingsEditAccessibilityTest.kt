package com.jtn0123.audiowhisper.settingsui

import android.view.accessibility.AccessibilityNodeInfo
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * The Rust edit nodes take accessibility actions as an EditText does (E33): input focus, reported
 * and asked for, and text and selection set on the field the action names. Every one goes through
 * Rust's edit path, so a field saves what an action sets exactly as it saves what is typed.
 */
class SettingsEditAccessibilityTest {
    private val preview = 2
    private val vocabulary = 1000 + 6

    /** The dictation screen: the preview field holds the editor, the vocabulary field is saved. */
    private fun dictation(n: KeyboardRenderer) {
        n.settings(SettingsUiOp.PREFERENCES, arrayOf("dictation__vocabulary", "Kubernetes"))
        n.settings(SettingsUiOp.CONFIG, arrayOf("1080", "8192", "1", "1", "4294967295", "4278190080", "4283782485",
            "4281558681", "4291611852", "4293848814", "true", "true"))
        n.settings(SettingsUiOp.EDIT, arrayOf("commit", "preview", "1"))
        n.settings(SettingsUiOp.NAVIGATE, arrayOf("settings/dictation"))
    }
    private fun state(reply: Array<String>) = Json.parseToJsonElement(reply[0]).jsonObject
    private fun node(s: JsonObject, id: Int) = s.getValue("nodes").jsonArray.map { it.jsonObject }.single { it.getValue("id").jsonPrimitive.int == id }
    private fun focused(s: JsonObject, id: Int) = node(s, id)["focused"]?.jsonPrimitive?.booleanOrNull == true
    private fun accepted(s: JsonObject) = s.getValue("accepted").jsonPrimitive.boolean
    private fun effects(s: JsonObject) = s.getValue("effects").jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.content } }
    private fun act(n: KeyboardRenderer, id: Int, action: Int, text: String? = null, start: Int = 0, end: Int = 0): JsonObject? =
        accessibilityEdit(id, action, text, start, end)?.let { (op, input) -> state(n.settings(SettingsUiOp.EDIT, arrayOf(op.code, *input))) }

    @Test fun anEditNodeTakesAndReportsInputFocus() = KeyboardRenderer(emptyArray()).use { n ->
        dictation(n)
        val before = state(n.settings(SettingsUiOp.SAVE))
        assertEquals("edit", node(before, vocabulary).getValue("role").jsonPrimitive.content)
        assertFalse(focused(before, vocabulary) || focused(before, preview), "no field is focused yet")

        val focus = assertNotNull(act(n, vocabulary, AccessibilityNodeInfo.ACTION_FOCUS), "an edit node takes ACTION_FOCUS")
        assertTrue(accepted(focus))
        assertTrue(focused(focus, vocabulary), "the field reports the focus it took")
        assertFalse(focused(focus, preview))
        assertEquals(listOf(listOf("restartInput")), effects(focus), "focus moves the input, and shows no keyboard, as an EditText's does")

        val cleared = assertNotNull(act(n, vocabulary, AccessibilityNodeInfo.ACTION_CLEAR_FOCUS), "an edit node takes ACTION_CLEAR_FOCUS")
        assertTrue(accepted(cleared))
        assertFalse(focused(cleared, vocabulary))

        val refused = assertNotNull(act(n, 999_999, AccessibilityNodeInfo.ACTION_FOCUS))
        assertFalse(accepted(refused), "a field this screen does not show refuses focus")
        assertFalse(refused.getValue("editor").jsonObject.getValue("focused").jsonPrimitive.boolean, "and focuses nothing")
        assertNull(act(n, vocabulary, AccessibilityNodeInfo.ACTION_CLICK), "a click is the node's own action, not an edit")
    }

    @Test fun setTextReplacesTheNamedFieldAsTypingDoes() {
        val set = KeyboardRenderer(emptyArray()).use { n ->
            dictation(n)
            val s = assertNotNull(act(n, vocabulary, AccessibilityNodeInfo.ACTION_SET_TEXT, "Glossary"))
            assertTrue(accepted(s))
            assertEquals("preview", node(s, preview).getValue("label").jsonPrimitive.content, "the field that held the editor keeps its text")
            s
        }
        val typed = KeyboardRenderer(emptyArray()).use { n ->
            dictation(n)
            n.settings(SettingsUiOp.ACTIVATE, arrayOf("$vocabulary"))
            n.settings(SettingsUiOp.EDIT, arrayOf("select", "0", "${"Kubernetes".length}"))
            state(n.settings(SettingsUiOp.EDIT, arrayOf("commit", "Glossary", "1")))
        }
        assertEquals(listOf(listOf("write", "dictation__vocabulary", "Glossary")), effects(set).filter { it[0] == "write" },
            "the set text is saved")
        assertEquals(effects(typed).filter { it[0] == "write" }, effects(set).filter { it[0] == "write" }, "as typing saves it")
        for (key in listOf("label", "anchor", "focus")) assertEquals(node(typed, vocabulary)[key], node(set, vocabulary)[key], key)
    }

    @Test fun setSelectionSelectsInTheNamedField() = KeyboardRenderer(emptyArray()).use { n ->
        dictation(n)
        val before = node(state(n.settings(SettingsUiOp.SAVE)), preview)
        val s = assertNotNull(act(n, vocabulary, AccessibilityNodeInfo.ACTION_SET_SELECTION, start = 2, end = 5))
        assertTrue(accepted(s))
        assertEquals(listOf(2, 5), listOf("anchor", "focus").map { node(s, vocabulary).getValue(it).jsonPrimitive.int })
        assertEquals(listOf(before["anchor"], before["focus"]), listOf(node(s, preview)["anchor"], node(s, preview)["focus"]),
            "the preview field's selection is left alone")
    }
}
