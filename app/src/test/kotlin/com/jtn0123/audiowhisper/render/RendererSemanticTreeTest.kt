package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * The accessibility tree as RendererAccessibility holds it: Rust's changes applied to a new tree, never to the one a
 * reader holds, with one content-changed event for each node whose JSON changed.
 */
class RendererSemanticTreeTest {
    @Test fun aReaderInTheMiddleOfAnUpdateHoldsTheOldTreeWhole() {
        val tree = RendererSemanticTree.EMPTY.apply(whole(1, node(1, "a"), node(2, "b"), node(3, "c"))).tree
        val before = tree.nodes.toMap()
        var seen: Map<Int, JsonObject>? = null
        // The second sent node is read only once the first is applied: a reader then, as a node provider
        // asked mid-update would be, still holds the old tree whole.
        val sent = listOf(node(1, "A"), node(3, "C"))
        val spy = JsonArray(object : AbstractList<JsonElement>() {
            override val size get() = sent.size
            override fun get(index: Int): JsonElement { if (index == 1) seen = tree.nodes.toMap(); return sent[index] }
        })
        val update = tree.apply(changes(2, replace = false, spy))
        assertEquals(before, seen)
        assertEquals(before, tree.nodes.toMap())
        // The new tree keeps the reading order, takes the two changed nodes, and names its generation.
        assertEquals(listOf(1, 2, 3), update.tree.nodes.keys.toList())
        assertEquals(listOf("A", "b", "C"), update.tree.nodes.values.map { it.getValue("label").jsonPrimitive.content })
        assertEquals(2L, update.tree.generation)
        assertEquals(listOf(1, 3), update.changed)
    }

    @Test fun aReplaceDropsWhatItDoesNotSendAndEachChangedIdGetsOneEvent() {
        val tree = RendererSemanticTree.EMPTY.apply(whole(1, node(1, "a"), node(2, "b"), node(3, "c"))).tree
        val update = tree.apply(whole(2, node(2, "b"), node(3, "C"), node(4, "d")))
        assertEquals(listOf(2, 3, 4), update.tree.nodes.keys.toList())
        // Node 1 went, node 3 changed and node 4 came, in the old order then the new; node 2 is the same JSON.
        assertEquals(listOf(1, 3, 4), update.changed)
    }

    @Test fun aSourceThatNamesNoGenerationSendsTheWholeTreeEachTime() {
        val tree = RendererSemanticTree.EMPTY.apply(whole(5, node(1, "a"), node(2, "b"))).tree
        // The settings screen's state names no generation and no replace: each refresh is the whole tree.
        val data = buildJsonObject { put("nodes", JsonArray(listOf(node(2, "b")))) }
        val update = tree.apply(data)
        assertEquals(listOf(2), update.tree.nodes.keys.toList())
        assertEquals(0L, update.tree.generation)
        assertEquals(listOf(1), update.changed)
    }

    @Test fun rustSendsWhatChangedSinceTheGenerationHeldAndTheResultIsItsWholeTree() {
        KeyboardRenderer(emptyArray()).use { r ->
            r.theme("""{"${'$'}schema":"https://schemas.florisboard.org/snygg/v2/stylesheet"}""", emptyArray(),
                intArrayOf(), floatArrayOf(1f, 1f, 1f))
            r.semanticConfig(emptyArray(), emptyArray(), emptyArray(), intArrayOf(0, 0), intArrayOf(), intArrayOf(),
                intArrayOf(0, 0))
            fun update(label: String) = r.update(floatArrayOf(200f, 200f, 40f, 50f, 60f),
                arrayOf("characters", "unshifted", "modifier", "character"), intArrayOf(),
                floatArrayOf(0f, 0f, 50f, 60f, 0f, 0f, 50f, 60f, 1f, -11f,
                    50f, 0f, 100f, 60f, 50f, 0f, 100f, 60f, 1f, 101f),
                arrayOf("", "", "", label, "", ""), emptyArray())
            fun read(generation: Long) = Json.parseToJsonElement(r.semanticChanges(generation)).jsonObject
            update("e")
            val first = read(0)
            val tree = RendererSemanticTree.EMPTY.apply(first).tree
            assertTrue(first.getValue("replace").jsonPrimitive.boolean)
            // The two keys, then the keyboard's spoken status (KeyboardStatusAnnouncementTest).
            assertEquals(listOf(1, 2, 3_000_000), tree.nodes.keys.toList())
            // Nothing changed: Rust sends no node, and the tree stays as it was.
            val same = read(tree.generation)
            assertFalse(same.getValue("replace").jsonPrimitive.boolean)
            assertTrue(same.getValue("nodes").jsonArray.isEmpty())
            val unchanged = tree.apply(same)
            assertEquals(tree.nodes, unchanged.tree.nodes)
            assertEquals(emptyList(), unchanged.changed)
            // Key 2 relabelled: only node 2 is sent, and the tree it makes is the whole tree Rust would send.
            update("f")
            val relabelled = unchanged.tree.apply(read(unchanged.tree.generation))
            assertEquals(listOf(2), relabelled.changed)
            assertEquals(RendererSemanticTree.EMPTY.apply(read(0)).tree.nodes, relabelled.tree.nodes)
        }
    }

    private fun node(id: Int, label: String) = buildJsonObject { put("id", id); put("label", label) }

    private fun changes(generation: Long, replace: Boolean, nodes: JsonArray) = buildJsonObject {
        put("generation", generation); put("replace", replace); put("nodes", nodes)
    }

    private fun whole(generation: Long, vararg nodes: JsonObject) = changes(generation, true, JsonArray(nodes.toList()))
}
