package dev.patrickgold.florisboard.ime.popup

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.PopupGrid
import com.jtn0123.audiowhisper.rust.PopupRect
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The long-press popup's rules in Rust (lib/rust/crates/popup), driven by [PopupComparison]: random
 * extended popups over odd bounds and keyboards narrower than them, fingers either side of each
 * edge, and random runs of filling, merging and ordering popup sets in every hint mode. Every
 * answer is checked against the golden tape of what the Kotlin they replaced answered before it
 * was deleted (docs/phase6-kotlin-references.md). The tapes record each question with its answer,
 * so they also pin the inputs that reached each of the Kotlin grid's branches at least
 * [MIN_SEEN] times; the outcomes counted here are the ones an answer shows.
 */
class PopupMatchTest {
    @Test
    fun popupsMatch() {
        val comparison = PopupComparison()
        val random = Random(SEED)
        GoldenTape.check("popup-layouts") { comparison.layouts(random, count = 100_000, it) }
        GoldenTape.check("popup-pointers") { comparison.pointers(random, count = 200_000, it) }
        GoldenTape.check("popup-elements") { comparison.elements(random, count = 20_000, it) }
        GoldenTape.check("popup-sets") { comparison.popupSets(random, runs = 6_000, steps = 40, it) }
        val rare = OUTCOMES.filter { (comparison.seen[it] ?: 0) < MIN_SEEN }.map { "$it: ${comparison.seen[it]}" }
        assertEquals(emptyList<String>(), rare, "seen ${comparison.seen}")
        assertEquals(emptySet(), comparison.seen.keys - OUTCOMES.toSet(), "outcomes not listed")
    }

    /**
     * PopupLayout's rule: a popup opens on the place under the finger, the row 0 place over the key.
     * The random layouts reach a wrong place only with prioritized keys, where the crate then
     * indexes past the grid and aborts the JVM; this asks with none, so it fails at an assertion.
     */
    @Test
    fun aPopupOpensOnThePlaceOverTheKeyAtEitherEdge() {
        for (count in 1..9) for (left in listOf(0f, 120f, 240f, 360f)) {
            val key = PopupRect(left, 50f, left + 40f, 100f)
            val layout = PopupGrid.extend(count, 0, key, key, 400f)!!
            val at = layout.initialIndex
            val where = "count $count, key at $left"
            assertTrue(at in 0 until layout.count, "$where: opens on place $at of ${layout.count}")
            assertEquals(0, layout.row(at), where)
            // Row 0 runs from the popup's left edge, one key's width a place.
            assertEquals(left, layout.left + (at - layout.row1Count) * 40f, 0.001f, where)
        }
    }

    private companion object {
        const val SEED = 20_261_108
        const val MIN_SEEN = 100
        val ORDERS = listOf("HINT_PRIORITY", "ACCENT_PRIORITY", "SMART_PRIORITY").let { modes ->
            modes.flatMap { s -> modes.map { n -> "order: both $s $n" } }.filter { !it.endsWith("ACCENT_PRIORITY ACCENT_PRIORITY") } +
                listOf("main", "relevant", "hint").map { "order: both ACCENT_PRIORITY ACCENT_PRIORITY $it" } +
                listOf("symbol", "number").flatMap { hint ->
                    listOf("$hint HINT_PRIORITY", "$hint SMART_PRIORITY") + listOf("main", "relevant", "hint").map { "$hint ACCENT_PRIORITY $it" }
                }.map { "order: $it" } +
                "order: no hints"
        }
        val OUTCOMES = listOf(
            "extend: none", "extend: one row", "extend: two rows odd", "extend: two rows even", "extend: left", "extend: right",
            "element: none", "element: last row", "element: first row",
            "merge: skips a key", "merge: adds main", "merge: sets main",
            "pointer: on", "pointer: off",
        ) + ORDERS
    }
}
