package dev.patrickgold.florisboard.ime.core

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.render.KeyGraphFactsInput
import com.jtn0123.audiowhisper.render.RustKeyboard
import com.jtn0123.audiowhisper.render.TRACE_PLATFORM
import com.jtn0123.audiowhisper.render.referenceLabelResource
import com.jtn0123.audiowhisper.render.traceAnswer
import com.jtn0123.audiowhisper.rust.InputProtocol
import com.jtn0123.audiowhisper.rust.InputRules
import com.jtn0123.audiowhisper.rust.KeyGraph
import com.jtn0123.audiowhisper.rust.KeyGraphOp
import com.jtn0123.audiowhisper.rust.LayoutCache
import dev.patrickgold.florisboard.ime.input.InputShiftState
import dev.patrickgold.florisboard.ime.keyboard.KEY_LABEL_RESOURCES
import dev.patrickgold.florisboard.ime.keyboard.KeyboardMode
import dev.patrickgold.florisboard.ime.keyboard.KeyboardState
import dev.patrickgold.florisboard.ime.text.key.KeyHintConfiguration
import dev.patrickgold.florisboard.ime.text.key.KeyHintMode
import kotlin.random.Random

/**
 * The keyboard's key graphs, kept in a `LayoutCache` under Rust's cache key for its subtype as
 * `RustKeyGraphs` keeps them, and computed for facts that take the subtype count, language and
 * currency set from the keyboard. Recorded on [tape]: each row by its size and content hash, and
 * each computation's keys.
 */
internal class SubtypeTraceGraphs(
    private val random: Random,
    private val tape: GoldenTape,
    private val saw: (String) -> Unit,
) {
    private class Served(val row: Array<String>, val keyboard: RustKeyboard)

    private var cache = LayoutCache<Served>()

    /** Resources changed: every keyboard is dropped. */
    fun clear() { cache.clear() }

    /** The number row changed: the characters keyboards are dropped. */
    fun clearCharacters() { cache.clearMode(KeyboardMode.CHARACTERS.value) }

    /** The process ended: the cache went with it. */
    fun reset() { cache = LayoutCache() }

    /**
     * Serves the active subtype's keyboard for [mode] and records whether the cache had it and its
     * row; when [compute], computes it too and records its keys, or what it threw.
     */
    fun record(mode: KeyboardMode, numberRow: Boolean, numberHints: Boolean, compute: Boolean, side: TracedSubtypes) {
        val (found, served) = serve(mode, numberRow, numberHints, side)
        saw(if (found) "keyboard from the cache" else "keyboard built")
        tape.record(listOf("served $mode", hit(found), "${served.row.size} ${served.row.contentHashCode()}"))
        if (!compute) return
        val keys = keys(served.keyboard, facts(mode), side)
        saw("keyboard computed")
        tape.record(listOf("keys") + (keys.getOrNull()?.toList() ?: listOf("${keys.exceptionOrNull()?.javaClass?.name}")))
    }

    private fun serve(mode: KeyboardMode, numberRow: Boolean, numberHints: Boolean, side: TracedSubtypes): Pair<Boolean, Served> {
        var built = false
        val served = side.cached(cache, mode) {
            built = true
            val row = side.row(mode, numberRow, numberHints)
            Served(row, RustKeyboard(KeyGraph.build(*row), side.active))
        }
        return !built to served
    }

    private fun keys(keyboard: RustKeyboard, base: KeyGraphFactsInput, side: TracedSubtypes) = runCatching {
        val active = side.active
        val facts = base.copy(subtypes = side.list.size, language = active.primaryLocale.displayName(),
            slots = side.currencySet(active).slots)
        keyboard.compute(facts.row(), traceAnswer(active.primaryLocale.base))
        keyboard.graph.call(KeyGraphOp.KEYS)
    }

    /** The facts no subtype decides, for [mode]. */
    private fun facts(mode: KeyboardMode): KeyGraphFactsInput {
        val state = KeyboardState.new().also {
            it.keyboardMode = mode
            it.inputShiftState = InputShiftState.entries.random(random)
        }
        val evaluated = InputRules.control(longArrayOf(InputProtocol.CONTROL_EVALUATOR.toLong(), state.rawValue.toLong()))
        return KeyGraphFactsInput(
            evaluated[0].toULong(), 1, random.nextInt(8), random.nextBoolean(), random.nextInt(5), random.nextBoolean(),
            random.nextBoolean(), false, random.nextBoolean(), 0, false, 0, random.nextBoolean(), "", "English",
            KeyHintConfiguration(KeyHintMode.entries.random(random), KeyHintMode.entries.random(random), random.nextBoolean()),
            emptyList(), KEY_LABEL_RESOURCES.map { TRACE_PLATFORM.string(referenceLabelResource(it)) },
        )
    }

    private fun hit(hit: Boolean) = if (hit) "found" else "built"
}
