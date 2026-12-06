package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * E99: the keyboard's mode and Shift are said through its status node, a live region, as the real native library
 * hands it to the tree [RendererAccessibility] holds. Each change TalkBack should read changes that node, and so is
 * among the ids the provider sends a content change for; a change it should not read leaves the node alone. TalkBack
 * hears the node and never moves to it.
 * docs/keyboard-state-announce.md has the rules and the device run.
 */
class KeyboardStatusAnnouncementTest {
    @Test fun eachSpokenChangeChangesTheLiveStatusNodeAndNoOtherDoes() = keyboard { r ->
        var tree = RendererSemanticTree.EMPTY.apply(changes(r, 0)).tree
        val first = tree.nodes.values.last()
        assertEquals("status", first.string("role"))
        assertEquals("", first.string("label"))
        assertEquals(true, first.getValue("live").jsonPrimitive.boolean)
        assertEquals(listOf(0f, 0f, 0f, 0f), first.getValue("bounds").jsonArray.map { it.jsonPrimitive.float })
        assertEquals(tree.nodes.keys.elementAt(tree.nodes.size - 2), first.getValue("after").jsonPrimitive.int)
        assertEquals(emptyList(), first.getValue("actions").jsonArray.toList())
        val said = mutableListOf<String?>()
        for ((mode, shift) in STEPS) {
            r.update(mode, shift)
            val update = tree.apply(changes(r, tree.generation))
            tree = update.tree
            val status = tree.nodes.entries.single { it.value.string("role") == "status" }
            said += if (status.key in update.changed) status.value.string("label") else null
        }
        val on = "Shift enabled"
        val off = "Localized off"
        assertEquals(listOf(on, off, null, null, on, null, null, on, "Caps lock enabled", off, "Symbols", "Letters"), said)
    }

    @Test fun aTreeAndroidHasNotSeenSaysNothingAndAChromeSessionHasNoStatus() = keyboard { r ->
        // A provider holding the tree hears caps lock; a new one, holding none, is told nothing old.
        val held = RendererSemanticTree.EMPTY.apply(changes(r, 0)).tree
        r.update("characters", "caps_lock")
        assertEquals("Caps lock enabled", status(held.apply(changes(r, held.generation)).tree))
        assertEquals("", status(RendererSemanticTree.EMPTY.apply(changes(r, 0)).tree))
        KeyboardRenderer(emptyArray()).use { chrome ->
            chrome.theme(THEME, emptyArray(), intArrayOf(), floatArrayOf(1f, 1f, 1f))
            for (shift in listOf("unshifted", "shifted_manual", "caps_lock")) {
                chrome.chrome(floatArrayOf(200f, 60f, 1f, 0f, 0f), arrayOf("", ""), arrayOf("characters", shift))
                val nodes = changes(chrome, 0).getValue("nodes").jsonArray.map { it.jsonObject }
                assertTrue(nodes.none { it.string("role") == "status" || "live" in it })
            }
        }
    }

    @Test fun theStatusIsHeardAndNeverVisitedAndEveryOtherNodeIsVisited() = keyboard { r ->
        val nodes = RendererSemanticTree.EMPTY.apply(changes(r, 0)).tree.nodes.values
        assertEquals(listOf("key", "key", "status"), nodes.map { it.string("role") })
        assertEquals(listOf(true, true, false), nodes.map(RendererSemanticTree::visited))
        // A settings status on screen is a live region too, and a node with no size that is not live is visited
        // as it always was.
        val shown = """{"live":true,"bounds":[0,0,100,20]}"""
        val empty = """{"live":false,"bounds":[0,0,0,0]}"""
        val bare = """{"bounds":[5,5,5,9]}"""
        assertEquals(listOf(true, true, true), listOf(shown, empty, bare).map { RendererSemanticTree.visited(Json.parseToJsonElement(it).jsonObject) })
    }

    private fun keyboard(test: (KeyboardRenderer) -> Unit) = KeyboardRenderer(emptyArray()).use { r ->
        r.theme(THEME, emptyArray(), intArrayOf(), floatArrayOf(1f, 1f, 1f))
        r.semanticConfig(arrayOf("access_shift_off"), arrayOf("Localized off"), emptyArray(), intArrayOf(0, 1),
            intArrayOf(), intArrayOf(), intArrayOf(0, 0))
        r.update("characters", "unshifted")
        test(r)
    }

    /** Shift and a letter in one row, in [mode] with Shift as [shift]. */
    private fun KeyboardRenderer.update(mode: String, shift: String) = update(floatArrayOf(200f, 200f, 40f, 50f, 60f),
        arrayOf(mode, shift, "modifier", "character"), intArrayOf(),
        floatArrayOf(0f, 0f, 50f, 60f, 0f, 0f, 50f, 60f, 1f, -11f, 50f, 0f, 100f, 60f, 50f, 0f, 100f, 60f, 1f, 101f),
        arrayOf("", "", "", "e", "", ""), emptyArray())

    private fun changes(r: KeyboardRenderer, since: Long) = Json.parseToJsonElement(r.semanticChanges(since)).jsonObject
    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private fun status(tree: RendererSemanticTree) = tree.nodes.values.single { it.string("role") == "status" }.string("label")

    private companion object {
        const val THEME = """{"${'$'}schema":"https://schemas.florisboard.org/snygg/v2/stylesheet"}"""

        /**
         * Shift on and off by hand; on and off by the text, which says nothing; on by hand, turned automatic by the
         * text and off from there, which says nothing; on by hand again, the same words as before; locked; off; then
         * two modes.
         */
        val STEPS = listOf(
            "characters" to "shifted_manual", "characters" to "unshifted",
            "characters" to "shifted_automatic", "characters" to "unshifted",
            "characters" to "shifted_manual", "characters" to "shifted_automatic", "characters" to "unshifted",
            "characters" to "shifted_manual", "characters" to "caps_lock", "characters" to "unshifted",
            "symbols" to "unshifted", "characters" to "unshifted",
        )
    }
}
