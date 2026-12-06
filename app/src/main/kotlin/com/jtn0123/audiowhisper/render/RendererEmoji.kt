package com.jtn0123.audiowhisper.render

import android.app.KeyguardManager
import android.content.Context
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
import kotlinx.coroutines.withContext
import org.florisboard.lib.android.readText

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

/** The panel's emoji list. */
private const val LIST = "ime/media/emoji/root.txt"

/** The list, kept for the process once read. */
private val lists = ScanMemo<String, EmojiData>(1)

/**
 * The panel's list, read and parsed once per process: 10 to 50 ms of a fresh or cold start, so a
 * root starts it on a background thread once its window has drawn its first frame. A panel open
 * before then waits for it, or reads it itself if it has not started.
 */
private fun list(app: Context): EmojiData = lists.get(LIST) { EmojiData.parse(app.assets.readText(LIST)) }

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
 * Once the window has drawn its first frame, the list is read on a background thread, and then
 * which emojis the device draws is scanned on one. Only the open emoji panel reads either. A panel
 * that opens before one is done waits for it, or makes it if it has not started, so it never shows
 * part of the set, or none of it.
 */
internal class EmojiSource(private val r: RootReads, private val loaded: () -> Unit) {
    private var data = EmojiData.Fallback
    private var emojis: Pair<Any, MutableList<Emoji>>? = null
    private var last = RendererEmoji.NONE

    /** Once [root] has drawn its first frame, loads the emoji list off the main thread, then starts the scan. */
    fun attach(root: View) {
        val app = r.service.applicationContext
        root.doOnPreDraw { root.post { r.scope.launch { data = withContext(Dispatchers.Default) { list(app) }; prefetch(); loaded() } } }
    }

    private fun key() = ScanKey(data, FlorisEmojiCompat.instance.value, r.editor.activeInfo.emojiCompatMetadataVersion)

    /** Starts the scan for what decides the set now, once the list is loaded, which is after the window's first draw. */
    private fun prefetch() {
        if (data !== EmojiData.Fallback) key().let { key -> scans.start(key, Dispatchers.Default.asExecutor()) { scan(key) } }
    }

    /** The panel's emojis while it is [open]. Closed, the last read, which nothing binds. */
    fun read(open: Boolean): RendererEmoji {
        if (!open) return last.also { prefetch() }
        if (data === EmojiData.Fallback) data = list(r.service.applicationContext)
        val prefs = r.prefs.emoji
        val key = key()
        val supported = scans.get(key) { scan(key) }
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
