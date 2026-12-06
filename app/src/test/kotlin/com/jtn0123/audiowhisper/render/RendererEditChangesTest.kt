package com.jtn0123.audiowhisper.render

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * What an edit node announces as it changes, as an EditText does (E100): the input focus as the node takes it, and,
 * while it holds it, the run its text replaced with the text before, and where its cursor or selection moved.
 */
class RendererEditChangesTest {
    @Test fun takingTheInputFocusIsAnnounced() {
        assertEquals(listOf(EditChange.Focused(7)), editChanges(7, edit("cat", focused = false), edit("cat")))
        // A field that appears holding the focus, as a dialog's does, announces it too.
        assertEquals(listOf(EditChange.Focused(7)), editChanges(7, null, edit("cat")))
        assertEquals(listOf(EditChange.Focused(7)), editChanges(7, other(), edit("cat")))
        // Holding it is not taking it again.
        assertEquals(emptyList(), editChanges(7, edit("cat"), edit("cat")))
    }

    @Test fun aTextChangeNamesTheRunReplacedAndTheTextBefore() {
        assertEquals(listOf(EditChange.Text(7, 2, 0, 1, "cat"), EditChange.Selection(7, 4, 4, 4)),
            editChanges(7, edit("cat", 3), edit("cart", 4)), "a letter typed in the middle")
        assertEquals(listOf(EditChange.Text(7, 3, 1, 0, "cart"), EditChange.Selection(7, 3, 3, 3)),
            editChanges(7, edit("cart", 4), edit("car", 3)), "the last deleted")
        assertEquals(listOf(EditChange.Text(7, 0, 4, 3, "cart")),
            editChanges(7, edit("cart", 0), edit("dog", 0)), "all of it replaced, the cursor left where it was")
        assertEquals(listOf(EditChange.Text(7, 0, 3, 0, "dog"), EditChange.Selection(7, 0, 0, 0)),
            editChanges(7, edit("dog", 3), edit("", 0)), "cleared, so the hint shows")
    }

    @Test fun theRunReplacedNeverSplitsASurrogatePair() {
        // U+1F600 and U+1F603 share their high surrogate, U+1F200 and U+1F600 their low one.
        assertEquals(listOf(EditChange.Text(7, 1, 2, 2, "a😀b")),
            editChanges(7, edit("a😀b", 0), edit("a😃b", 0)))
        assertEquals(listOf(EditChange.Text(7, 0, 2, 2, "🈀")),
            editChanges(7, edit("🈀", 0), edit("😀", 0)))
    }

    @Test fun aMovedCursorOrSelectionIsAnnouncedWithTheTextsLength() {
        assertEquals(listOf(EditChange.Selection(7, 1, 1, 3)), editChanges(7, edit("cat", 3), edit("cat", 1)))
        // The anchor stays where the selection began, as Selection.getSelectionStart reports it.
        assertEquals(listOf(EditChange.Selection(7, 3, 1, 3)), editChanges(7, edit("cat", 3), edit("cat", 3, 1)))
    }

    @Test fun aFieldWithoutTheFocusOrANodeThatIsNoFieldAnnouncesNothing() {
        assertEquals(emptyList(), editChanges(7, edit("cat", focused = false), edit("cart", 4, focused = false)),
            "an EditText without the focus sends no text change")
        assertEquals(emptyList(), editChanges(7, edit("cat"), edit("cat", focused = false)), "losing the focus")
        assertEquals(emptyList(), editChanges(7, edit("cat"), null), "a field that went")
        assertEquals(emptyList(), editChanges(7, other(), other(focused = true)), "a node that is not a field")
    }

    @Test fun aTextChangePrintsNoText() {
        val change = editChanges(7, edit("secret", 6), edit("secrets", 7)).first()
        assertTrue("secret" !in change.toString(), "the text before is left out of what a log would print")
        assertEquals("Text(id=7, from=6, removed=0, added=1, before=6 units)", change.toString())
    }

    private fun edit(text: String, anchor: Int = text.length, focus: Int = anchor, focused: Boolean = true) = buildJsonObject {
        put("role", "edit"); put("label", text); put("anchor", anchor); put("focus", focus); put("focused", focused)
    }

    private fun other(focused: Boolean = false) = buildJsonObject {
        put("role", "button"); put("label", "Save"); put("anchor", -1); put("focus", -1); put("focused", focused)
    }
}
