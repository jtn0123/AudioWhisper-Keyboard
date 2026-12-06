package com.jtn0123.audiowhisper.render

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/**
 * What an EditText announces as it changes, for an edit node of Rust's: [RendererAccessibility] sends each as the
 * EditText's own event. None prints the field's text: [Text.before] is left out of [toString], so a log or a failed
 * assertion that prints one shows only its length.
 */
internal sealed interface EditChange {
    val id: Int

    /** The node took the input focus: `TYPE_VIEW_FOCUSED`. */
    data class Focused(override val id: Int) : EditChange

    /**
     * Its text changed while it held the focus: `TYPE_VIEW_TEXT_CHANGED`, naming the run replaced as an EditText's
     * TextWatcher does: [from], [removed] and [added] in UTF-16 units, and the whole text [before] it.
     */
    data class Text(override val id: Int, val from: Int, val removed: Int, val added: Int, val before: String) : EditChange {
        override fun toString() = "Text(id=$id, from=$from, removed=$removed, added=$added, before=${before.length} units)"
    }

    /** Its cursor or selection moved while it held the focus: `TYPE_VIEW_TEXT_SELECTION_CHANGED`, over [length] units. */
    data class Selection(override val id: Int, val start: Int, val end: Int, val length: Int) : EditChange
}

/**
 * The changes an EditText would announce as node [id] goes from [old] to [new], in the order it sends them. Only an
 * edit node holding the input focus announces anything: the focus as it takes it, then, if it was an edit node
 * before, its text and its selection. A node that has just appeared announces only the focus, as there is nothing
 * to compare it with.
 */
internal fun editChanges(id: Int, old: JsonObject?, new: JsonObject?): List<EditChange> {
    if (new == null || !new.isEdit() || !new.inputFocused()) return emptyList()
    val was = old?.takeIf { it.isEdit() }
    val changes = mutableListOf<EditChange>()
    if (was?.inputFocused() != true) changes += EditChange.Focused(id)
    if (was == null) return changes
    val before = was.text()
    val after = new.text()
    if (before != after) changes += replaced(id, before, after)
    val selection = new.int("anchor") to new.int("focus")
    if (selection != was.int("anchor") to was.int("focus")) {
        changes += EditChange.Selection(id, selection.first, selection.second, after.length)
    }
    return changes
}

/** The shortest run of [before] that [after] replaced, widened so that it never splits a surrogate pair. */
private fun replaced(id: Int, before: String, after: String): EditChange.Text {
    val shorter = minOf(before.length, after.length)
    var start = 0
    while (start < shorter && before[start] == after[start]) start++
    if (start > 0 && Character.isHighSurrogate(before[start - 1])) start--
    var end = 0
    while (end < shorter - start && before[before.length - 1 - end] == after[after.length - 1 - end]) end++
    if (end > 0 && Character.isLowSurrogate(before[before.length - end])) end--
    return EditChange.Text(id, start, before.length - start - end, after.length - start - end, before)
}

private fun JsonObject.isEdit() = this["role"]?.jsonPrimitive?.contentOrNull == "edit"
private fun JsonObject.inputFocused() = this["focused"]?.jsonPrimitive?.booleanOrNull == true
/** An edit node's label is its field's text, empty while the hint shows. */
private fun JsonObject.text() = this["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
