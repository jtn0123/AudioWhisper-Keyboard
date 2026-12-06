package com.jtn0123.audiowhisper.settingsui

import android.view.accessibility.AccessibilityNodeInfo
import com.jtn0123.audiowhisper.render.EditChange
import com.jtn0123.audiowhisper.render.RendererSemanticTree
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiEdit
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * A Rust settings field announces itself as an EditText does (E100). Each reply of the real native library goes
 * through the tree the node provider holds, and its edit changes are the events TalkBack gets: the focus as the
 * field takes it, then the run each edit replaced, with the text before, and where the cursor went.
 */
class SettingsEditAnnouncementTest {
    private val vocabulary = 1000 + 6
    private val saved = "Kubernetes"
    private var tree = RendererSemanticTree.EMPTY

    /** The dictation screen, its vocabulary field saved and not focused; the provider holds its tree. */
    private fun dictation(n: KeyboardRenderer) {
        n.settings(SettingsUiOp.PREFERENCES, arrayOf("dictation__vocabulary", saved))
        n.settings(SettingsUiOp.CONFIG, arrayOf("1080", "8192", "1", "1", "4294967295", "4278190080", "4283782485",
            "4281558681", "4291611852", "4293848814", "true", "true"))
        assertEquals(emptyList(), apply(n.settings(SettingsUiOp.NAVIGATE, arrayOf("settings/dictation"))))
    }

    private fun apply(reply: Array<String>): List<EditChange> {
        val update = tree.apply(Json.parseToJsonElement(reply[0]).jsonObject)
        tree = update.tree
        return update.edits
    }
    private fun edit(n: KeyboardRenderer, op: SettingsUiEdit, vararg input: String) = apply(n.settings(SettingsUiOp.EDIT, arrayOf(op.code, *input)))
    private fun act(n: KeyboardRenderer, action: Int, text: String? = null, start: Int = 0, end: Int = 0) =
        accessibilityEdit(vocabulary, action, text, start, end)!!.let { (op, input) -> edit(n, op, *input) }

    @Test fun theFieldAnnouncesTakingTheFocusThenEachEditAndWhereTheCursorWent() = KeyboardRenderer(emptyArray()).use { n ->
        dictation(n)
        val len = saved.length
        assertEquals(listOf(EditChange.Focused(vocabulary)), act(n, AccessibilityNodeInfo.ACTION_FOCUS),
            "taking the focus is announced, and nothing else: the field's text and cursor stay as they were")
        assertEquals(listOf(EditChange.Text(vocabulary, len, 0, 1, saved), EditChange.Selection(vocabulary, len + 1, len + 1, len + 1)),
            edit(n, SettingsUiEdit.COMMIT, "s", "1"), "a letter typed at the end")
        assertEquals(listOf(EditChange.Text(vocabulary, len, 1, 0, saved + "s"), EditChange.Selection(vocabulary, len, len, len)),
            edit(n, SettingsUiEdit.DELETE, "1", "0"), "the letter before the cursor deleted")
        assertEquals(listOf(EditChange.Selection(vocabulary, 2, 5, len)), act(n, AccessibilityNodeInfo.ACTION_SET_SELECTION, start = 2, end = 5),
            "a selection made")
        assertEquals(listOf(EditChange.Text(vocabulary, 2, 3, 1, saved), EditChange.Selection(vocabulary, 3, 3, len - 2)),
            edit(n, SettingsUiEdit.COMMIT, "X", "1"), "the selection typed over")
        assertEquals(emptyList(), act(n, AccessibilityNodeInfo.ACTION_CLEAR_FOCUS), "losing the focus is not announced")
        assertEquals(emptyList(), apply(n.settings(SettingsUiOp.SAVE)), "a reply that changes nothing announces nothing")
    }

    @Test fun setTextIsAnnouncedOnlyWhileTheFieldHoldsTheFocus() = KeyboardRenderer(emptyArray()).use { n ->
        dictation(n)
        // SET hands the field the editor, as a tap does, but not the focus; an EditText without it sends no text change.
        assertEquals(emptyList(), act(n, AccessibilityNodeInfo.ACTION_SET_TEXT, "Glossary"))
        assertEquals(listOf(EditChange.Focused(vocabulary)), act(n, AccessibilityNodeInfo.ACTION_FOCUS))
        assertEquals(listOf(EditChange.Text(vocabulary, 0, "Glossary".length, saved.length, "Glossary"),
            EditChange.Selection(vocabulary, saved.length, saved.length, saved.length)),
            act(n, AccessibilityNodeInfo.ACTION_SET_TEXT, saved), "with the focus, the whole text replaced and the cursor at its end")
    }
}
