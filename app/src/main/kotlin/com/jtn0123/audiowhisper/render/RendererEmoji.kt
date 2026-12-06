package com.jtn0123.audiowhisper.render

import android.app.KeyguardManager
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.core.view.doOnPreDraw
import androidx.emoji2.text.EmojiCompat
import com.jtn0123.audiowhisper.gif.GifSearch
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.ime.media.emoji.*
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.launch

internal data class RendererEmoji(val emojis: List<Emoji>, val config: IntArray, val groups: IntArray,
    val history: IntArray, val labels: Array<String>) {
    fun bind(native: KeyboardRenderer, refresh: Boolean = false) {
        val c = config.copyOf(); c[7] = if (refresh) 1 else 0
        native.emoji(c, groups, emojis.map { it.value }.toTypedArray(), history, labels)
    }

    companion object {
        /** What a rebuild carries while the panel is closed and has never been read. Nothing binds it. */
        val NONE = RendererEmoji(emptyList(), IntArray(8), IntArray(0), IntArray(1), emptyArray())
    }
}

/**
 * Answers kept for the last [size] keys used, each computed once: ahead of need on an executor
 * ([start]), or by the thread that needs it ([get]), which waits instead while another computes it.
 */
internal class ScanMemo<K : Any, V>(private val size: Int) {
    private val kept = ArrayDeque<Pair<K, FutureTask<V>>>()

    /** [key]'s task, now the last used, made from [compute] when it was not kept; and whether it was made. */
    @Synchronized
    private fun task(key: K, compute: () -> V): Pair<FutureTask<V>, Boolean> {
        val found = kept.indexOfFirst { it.first == key }.takeIf { it >= 0 }?.let { kept.removeAt(it).second }
        val task = found ?: FutureTask(compute)
        kept.addLast(key to task)
        if (kept.size > size) kept.removeFirst()
        return task to (found == null)
    }

    /** Starts computing [key]'s answer on [executor], unless it is kept. */
    fun start(key: K, executor: Executor, compute: () -> V) {
        val (task, made) = task(key, compute)
        if (made) executor.execute(task)
    }

    /** [key]'s answer: kept, waited for while another thread computes it, or computed on this thread. */
    fun get(key: K, compute: () -> V): V = task(key, compute).first.also { it.run() }.get()
}

private typealias Supported = List<Pair<Int, List<Emoji>>>

/**
 * What decides which emojis the device draws: the list, EmojiCompat once it has loaded, and the
 * field's metadata version. The field's replace-all flag is left out: it chooses only how
 * [EmojiFont.process] replaces, not whether an emoji is supported.
 */
private data class ScanKey(val data: EmojiData, val compat: EmojiCompat?, val version: Int)

/** Kept for the process, so a new root, or a field back on an earlier version, finds its answer done. */
private val scans = ScanMemo<ScanKey, Supported>(3)

/** The emoji list once a root has loaded it, which the next root starts with. */
private var loadedData: EmojiData? = null

/**
 * The emojis [key] draws, by category: those EmojiCompat supports or the system font has a glyph
 * for. It checks every emoji, 15 to 153 ms on a fresh start, so it runs off the main thread, with a
 * paint of its own. Both checks are safe there: EmojiCompat's only reads the metadata it loaded,
 * and `hasGlyph` lays the text out with minikin, which locks its shared caches.
 */
private fun scan(key: ScanKey): Supported {
    val paint = Paint().apply { typeface = Typeface.DEFAULT }
    fun draws(emoji: String) = key.compat?.getEmojiMatch(emoji, key.version) == EmojiCompat.EMOJI_SUPPORTED || paint.hasGlyph(emoji)
    return key.data.byCategory.flatMap { (category, sets) -> sets.mapNotNull { set ->
        set.emojis.filter { draws(it.value) }.takeIf { it.isNotEmpty() }?.let { category.ordinal to it }
    } }
}

/**
 * Android glyph support, font metadata and preferences only. Rust selects bases/variants/pages.
 * Which emojis the device draws is scanned on a background thread once the window has drawn its
 * first frame, and read only while the emoji panel is open. A panel that opens before then waits
 * for the scan, or runs it if it has not started, so it never shows part of the set.
 */
internal class EmojiSource(private val r: RootReads, private val loaded: () -> Unit) {
    private var data = loadedData ?: EmojiData.Fallback
    private var drawn = false
    private var emojis: Pair<Any, MutableList<Emoji>>? = null
    private var last = RendererEmoji.NONE

    /** Loads the emoji list, and lets the scan start once [root] has drawn its first frame. */
    fun attach(root: View) {
        r.scope.launch { data = EmojiData.get(r.service, "ime/media/emoji/root.txt").also { loadedData = it }; prefetch(); loaded() }
        root.doOnPreDraw { root.post { drawn = true; prefetch() } }
    }

    private fun key() = ScanKey(data, FlorisEmojiCompat.instance.value, r.editor.activeInfo.emojiCompatMetadataVersion)

    /** Starts the scan for what decides the set now, once the window has drawn and the list is loaded. */
    private fun prefetch() {
        if (drawn && data !== EmojiData.Fallback) key().let { key -> scans.start(key, Dispatchers.Default.asExecutor()) { scan(key) } }
    }

    /** The panel's emojis while it is [open]. Closed, the last read, which nothing binds. */
    fun read(open: Boolean): RendererEmoji {
        if (!open) return last.also { prefetch() }
        val prefs = r.prefs.emoji
        val key = key()
        val supported = if (data === EmojiData.Fallback) emptyList() else scans.get(key) { scan(key) }
        // Stable opaque ids preserve a frozen recents page even when a history limit
        // drops an unsupported glyph that remains visible until the next category entry.
        val emojis = emojis?.takeIf { it.first === supported }?.second
            ?: supported.flatMap { it.second }.toMutableList().also { emojis = supported to it }
        val groups = mutableListOf<Int>()
        var start = 0
        for ((category, entries) in supported) { groups.addAll(listOf(category, start, entries.size)); start += entries.size }
        val history = prefs.historyData.get()
        for (emoji in history.pinned + history.recent) if (emoji !in emojis) emojis.add(emoji)
        val keyguard = r.service.getSystemService(KeyguardManager::class.java)
        val config = listOf(if (prefs.historyEnabled.get()) 1 else 0, if (keyguard.isDeviceLocked || keyguard.isKeyguardLocked) 1 else 0,
            prefs.preferredSkinTone.get().ordinal, prefs.historyPinnedUpdateStrategy.get().ordinal,
            prefs.historyRecentUpdateStrategy.get().ordinal, (r.rowHeight * 0.8f).toInt(),
            if (GifSearch.available) 1 else 0, 0) + emojis.map { it.skinTone.ordinal }
        val labels = EmojiCategory.entries.map { it.id.replace('_', ' ') } + listOf(R.string.emoji__history__phone_locked_message,
            R.string.emoji__history__empty_message, R.string.emoji__history__usage_tip, R.string.emoji__history__pinned,
            R.string.emoji__history__recent).map { r.string(it) }
        return RendererEmoji(emojis, config.toIntArray(), groups.toIntArray(),
            (listOf(history.pinned.size) + history.pinned.map { emojis.indexOf(it) } + history.recent.map { emojis.indexOf(it) }).toIntArray(), labels.toTypedArray())
            .also { last = it }
    }
}
