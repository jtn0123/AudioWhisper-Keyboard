package dev.patrickgold.florisboard.ime.core

import com.jtn0123.audiowhisper.render.KeyGraphAssets
import com.jtn0123.audiowhisper.render.LayoutName
import com.jtn0123.audiowhisper.render.keyGraphBuild
import com.jtn0123.audiowhisper.render.subtypeFiles
import com.jtn0123.audiowhisper.render.subtypeKeyboard
import com.jtn0123.audiowhisper.rust.LayoutCache
import dev.patrickgold.florisboard.ime.keyboard.CurrencySet
import dev.patrickgold.florisboard.ime.keyboard.KeyboardMode
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel

/** The keyboard in the trace: its subtypes over its own settings, scope and dispatcher, and what failed. */
internal class TraceSide(raw: String, id: Long, sets: () -> Map<ExtensionComponentName, CurrencySet>?) {
    val store = TraceStore(raw, id)
    val dispatcher = QueueDispatcher()
    val failures = mutableListOf<String>()
    private val scope = CoroutineScope(dispatcher + Job() + CoroutineExceptionHandler { _, error ->
        failures += error.javaClass.name
    })
    val subtypes = TracedSubtypes(store, sets, scope)

    /** The process ends: nothing it was doing runs. */
    fun end() {
        scope.cancel()
        dispatcher.clear()
    }
}

/** The files the key graph reads, from the bundled layouts and popup mappings. */
private val namedModifier = { name: LayoutName -> KeyGraphAssets.layouts[name]?.first?.modifier }
private val layoutText = { name: LayoutName -> KeyGraphAssets.layouts[name]?.second }
private val mappingText = { name: ExtensionComponentName -> KeyGraphAssets.mappings[name] }

/**
 * What the trace reads of the keyboard's subtypes, and asks of them: `SubtypeManager` over Rust's
 * session, and the row `RustKeyGraphs` builds from its facts.
 */
internal class TracedSubtypes(store: SubtypeStore, sets: () -> Map<ExtensionComponentName, CurrencySet>?,
                              scope: CoroutineScope) {
    val manager = SubtypeManager(store, sets, scope)
    val list get() = manager.subtypes
    val active get() = manager.activeSubtype
    fun next() { manager.switchToNextSubtype() }
    fun previous() { manager.switchToPrevSubtype() }
    fun select(id: Long) { manager.switchToSubtypeById(id) }
    fun currencySet(subtype: Subtype) = manager.getCurrencySet(subtype)

    /** The keyboard [cache] keeps for the active subtype and [mode], [build] the first time it is asked for. */
    fun <T : Any> cached(cache: LayoutCache<T>, mode: KeyboardMode, build: () -> T): T =
        cache.subtypeKeyboard(mode, manager.active.facts, build)

    /** The active subtype's `KeyGraphBuild` row for [mode]. */
    fun row(mode: KeyboardMode, numberRow: Boolean, numberHints: Boolean) = keyGraphBuild(
        mode, numberRow, numberHints, subtypeFiles(manager.active.facts, namedModifier, layoutText, mappingText))
}
