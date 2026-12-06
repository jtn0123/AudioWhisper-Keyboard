package com.jtn0123.audiowhisper.render

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * The semantic tree [RendererAccessibility] reads, as of one [generation] of Rust's, by node id in reading order.
 * It is never changed in place: an update makes a new tree, so whoever holds one holds a whole tree, the one
 * before an update or the one after it, never part of each.
 */
internal class RendererSemanticTree private constructor(val generation: Long, val nodes: Map<Int, JsonObject>) {
    /**
     * The tree after an update, the ids of the nodes it changed, in the order their events go, and what those of them
     * that are edit nodes announce as an EditText would ([editChanges]).
     */
    class Update(val tree: RendererSemanticTree, val changed: List<Int>, val edits: List<EditChange>)

    /**
     * This tree with [data] applied. Rust sends the nodes that changed since [generation], with `replace` false
     * and the ids as they were; or, with `replace` true, the whole tree. A source that names no generation (the
     * settings screen's) sends the whole tree every time. A node changed when its JSON did.
     */
    fun apply(data: JsonObject): Update {
        val replace = data["replace"]?.jsonPrimitive?.boolean ?: true
        val next: LinkedHashMap<Int, JsonObject> = if (replace) LinkedHashMap() else LinkedHashMap(nodes)
        val sent = mutableListOf<Int>()
        for (element in data.getValue("nodes").jsonArray) {
            val node = element.jsonObject
            val id = node.getValue("id").jsonPrimitive.int
            next[id] = node
            sent += id
        }
        val ids = if (replace) nodes.keys + next.keys else sent
        val generation = data["generation"]?.jsonPrimitive?.long ?: 0L
        val changed = ids.filter { nodes[it] != next[it] }
        return Update(RendererSemanticTree(generation, next), changed, changed.flatMap { editChanges(it, nodes[it], next[it]) })
    }

    companion object {
        val EMPTY = RendererSemanticTree(0L, emptyMap())

        /**
         * Whether TalkBack may move to [node]. A live region with no place on screen, the keyboard's spoken status,
         * is heard as it changes and never visited, as a View with no size is. Every other node is visited.
         */
        fun visited(node: JsonObject): Boolean {
            val live = node["live"]?.jsonPrimitive?.booleanOrNull == true
            val (left, top, right, bottom) = node.getValue("bounds").jsonArray.map { it.jsonPrimitive.float }
            return !live || (right > left && bottom > top)
        }
    }
}
