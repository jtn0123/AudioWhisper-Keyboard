package com.jtn0123.audiowhisper.render

import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.SystemFonts
import android.graphics.text.TextRunShaper
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.lang.UScript
import android.icu.text.UnicodeSet
import android.icu.util.VersionInfo
import android.os.Build
import android.os.LocaleList
import android.text.TextPaint
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.RendererFontCache
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The fonts the Rust renderer draws with, asked of the platform once per process: the base faces
 * (Roboto, emoji, symbols and monospace), then each script's faces as Android's own fallback picks
 * them, which is how Compose's text draws Arabic, Hebrew, CJK and every other script a subtype can
 * name. Font discovery uses Android's public API; XML paths are used only by the offline format
 * probe.
 *
 * Asking takes the better part of a second in a process that has just started
 * (docs/fresh-process-start.md), so [load] keeps the answer in the app's files under a key of the
 * device's font set (lib/rust/crates/render/src/font_cache.rs), and asks again only when that
 * changes. When it must ask, it asks for the enabled subtypes' scripts first: a keyboard made
 * before the rest is known draws with those and is given the rest when it comes.
 */
internal class RendererFonts(
    val base: Array<String>,
    val fallbackPaths: Array<String>,
    val fallbackFaces: IntArray,
    val fallbackScripts: Array<String>,
) {
    fun renderer() = KeyboardRenderer(base, fallbackPaths, fallbackFaces, fallbackScripts)

    companion object {
        private val answer = FontAnswer(::queryRendererFonts)

        /** The whole answer, once it has come. */
        val system get() = answer.awaitWhole()

        /** A renderer with the faces known so far; it waits only for the enabled subtypes' scripts'. */
        fun renderer() = answer.renderer()

        /**
         * Gets this process's answer: the one kept in [cache] for this font set, or else the
         * platform's, kept there once whole. [enabled] gives the enabled subtypes' scripts, or null
         * while they are not known; their faces are asked for first once they are.
         */
        fun load(cache: File, enabled: () -> Set<Int>?) {
            if (!answer.claim()) return
            try {
                answer.giveWhole(ask(cache, enabled, answer::giveFirst))
            } catch (e: Exception) {
                answer.failed(e)
            }
        }
    }
}

/**
 * The answer as it comes: first the faces of the scripts a keyboard needs now, then the whole.
 * [renderer] waits only for the first, and a renderer made with it is given the rest. If nothing
 * has claimed the asking, the first to wait asks [ask] itself, all at once, as every process used to.
 */
internal class FontAnswer(private val ask: () -> RendererFonts) {
    private val lock = ReentrantLock()
    private val came = lock.newCondition()
    private var claimed = false
    private var first: RendererFonts? = null
    private var whole: RendererFonts? = null
    private var failure: Exception? = null
    private val partial = ArrayList<WeakReference<KeyboardRenderer>>()

    /** Whether the caller is the one to ask; only the first is. */
    fun claim() = lock.withLock { !claimed.also { claimed = true } }

    fun awaitWhole(): RendererFonts = await { whole }

    fun renderer(): KeyboardRenderer {
        val fonts = await { whole ?: first }
        val renderer = fonts.renderer()
        val rest = lock.withLock {
            if (whole == null) partial += WeakReference(renderer)
            whole.takeIf { it !== fonts }
        }
        rest?.give(renderer)
        return renderer
    }

    /** The faces of the scripts a keyboard needs now. */
    fun giveFirst(fonts: RendererFonts) = lock.withLock {
        first = fonts
        came.signalAll()
    }

    fun giveWhole(fonts: RendererFonts) {
        val given = lock.withLock {
            whole = fonts
            came.signalAll()
            partial.mapNotNull { it.get() }.also { partial.clear() }
        }
        for (renderer in given) fonts.give(renderer)
    }

    fun failed(error: Exception) = lock.withLock {
        failure = error
        came.signalAll()
    }

    private fun await(pick: () -> RendererFonts?): RendererFonts {
        if (claim()) {
            val fonts = try { ask() } catch (e: Exception) { failed(e); throw e }
            giveWhole(fonts)
            return fonts
        }
        lock.withLock {
            while (true) {
                pick()?.let { return it }
                failure?.let { throw IllegalStateException("the platform's fonts could not be asked", it) }
                came.await()
            }
        }
    }

    private fun RendererFonts.give(renderer: KeyboardRenderer) =
        renderer.fallbacks(fallbackPaths, fallbackFaces, fallbackScripts)
}

/** The weights labels are drawn at: Compose's default paint picks a script's bold face apart. */
private val WEIGHTS = intArrayOf(400, 700)

/** At most this many of a script's characters are shaped, spread across the script. */
private const val SAMPLE = 128

/** The question's revision, in the cache's key: change it with anything above that changes the answer. */
private const val PROBE = 1

/** Asks the platform afresh, for every script at once. */
internal fun queryRendererFonts(): RendererFonts = Probe(baseFonts(available())).run {
    for (script in scripts()) ask(script)
    answer()
}

private fun available() = SystemFonts.getAvailableFonts().filter { it.file != null }

/**
 * The answer kept in [cache] for the fonts the platform lists now, or else the platform's, which is
 * then kept. Asking, it gives [first] the faces so far as soon as [enabled]'s scripts are among them.
 */
private fun ask(cache: File, enabled: () -> Set<Int>?, first: (RendererFonts) -> Unit): RendererFonts {
    val listed = available()
    val paths = listed.mapNotNull { it.file?.absolutePath }.toTypedArray()
    val base = baseFonts(listed)
    val inputs = arrayOf(Build.FINGERPRINT, "icu ${VersionInfo.ICU_VERSION} unicode ${UCharacter.getUnicodeVersion()}",
        LocaleList.getDefault().toLanguageTags(), "weights ${WEIGHTS.joinToString()} sample $SAMPLE probe $PROBE")
    val key = RendererFontCache.key(inputs, paths, IntArray(listed.size) { listed[it].ttcIndex })
    val kept = RendererFontCache.read(cache.path, key, paths)
    if (kept.isNotEmpty()) return RendererFonts(base.toTypedArray(), kept[0], kept[1].map(String::toInt).toIntArray(), kept[2])
    val probe = Probe(base)
    val left = ArrayDeque(scripts().sortedBy { it != UScript.LATIN })
    var waiting = true
    var needed: Set<Int>? = null
    while (left.isNotEmpty()) {
        // Until the subtypes are known; if they can't be read, nothing is given before the whole.
        if (waiting) runCatching(enabled).also { waiting = it.isSuccess && it.getOrNull() == null }.getOrNull()?.let { now ->
            needed = now + UScript.LATIN
            left.filter { it in now }.asReversed().forEach { left.remove(it); left.addFirst(it) }
        }
        if (needed?.let { n -> left.none { it in n } } == true) {
            first(probe.answer())
            needed = null
        }
        probe.ask(left.removeFirst())
    }
    return probe.answer().also {
        RendererFontCache.write(cache.path, key, it.fallbackPaths, it.fallbackFaces, it.fallbackScripts)
    }
}

/**
 * Which faces outside [base] the platform's fallback draws each script with, asked a script at a
 * time. Each script's faces depend on nothing asked before, so the answer is the same in any order.
 */
private class Probe(private val base: List<String>) {
    private val skip = base.toSet()
    private val paints = WEIGHTS.map { TextPaint().apply { typeface = Typeface.create(Typeface.DEFAULT, it, false) } }

    /** Each script's faces, by how often each was picked, and the first weight that picked one. */
    private val picks = HashMap<Int, Pair<Int, HashMap<Pair<String, Int>, Int>>>()

    fun ask(script: Int) {
        val text = sample(script)
        if (text.isEmpty()) return
        for ((weight, paint) in paints.withIndex()) {
            val glyphs = TextRunShaper.shapeTextRun(text, 0, text.length, 0, text.length, 0f, 0f, false, paint)
            for (i in 0 until glyphs.glyphCount()) {
                val font = glyphs.getFont(i)
                val path = font.file?.absolutePath?.takeIf { it !in skip } ?: continue
                picks.getOrPut(script) { weight to HashMap() }.second.merge(path to font.ttcIndex, 1, Int::plus)
            }
        }
    }

    /**
     * The faces asked so far: by script, those first picked at the regular weight before those
     * first picked bold, then in ICU's order; within a script, the most picked first.
     */
    fun answer(): RendererFonts {
        val order = picks.entries.sortedWith(compareBy({ it.value.first }, { it.key })).flatMap { (script, picked) ->
            picked.second.entries.sortedByDescending { it.value }.map { Triple(it.key.first, it.key.second, UScript.getShortName(script)) }
        }
        return RendererFonts(base.toTypedArray(), order.map { it.first }.toTypedArray(),
            order.map { it.second }.toIntArray(), order.map { it.third }.toTypedArray())
    }
}

/** Roboto first, then emoji, then symbols, then the rest by name: the faces every script shares. */
private fun baseFonts(fonts: List<Font>): List<String> {
    val files = fonts.mapNotNull { it.file }.distinctBy { it.path }
    return files.sortedWith(compareBy({ when {
        it.name == "Roboto-Regular.ttf" -> 0
        it.name.contains("Emoji") -> 1
        it.name.contains("Symbols") -> 2
        else -> 3
    } }, { it.name })).filter { it.name.startsWith("Roboto") || it.name.contains("Emoji") || it.name.contains("Symbols") || it.name == "DroidSansMono.ttf" }
        .map(File::getAbsolutePath)
}

/**
 * Every script with characters of its own. Fonts are tagged with languages, not scripts, and some
 * tags name a script variant no character has (Syriac's Syre, Syrj and Syrn), so each script is
 * asked about directly; one the platform has no face for costs a shaping run and adds nothing.
 */
private fun scripts(): List<Int> = (0..UCharacter.getIntPropertyMaxValue(UProperty.SCRIPT)).filter {
    it != UScript.COMMON && it != UScript.INHERITED && it != UScript.UNKNOWN
}

/**
 * Up to [SAMPLE] of `script`'s characters, spread evenly across those in the Basic Multilingual
 * Plane, where a living script's everyday ones are, or across all of them for a script with none
 * there. The rarer planes' characters then only add faces after the everyday ones.
 */
private fun sample(script: Int): String {
    val all = UnicodeSet().applyIntPropertyValue(UProperty.SCRIPT, script)
    if (all.isEmpty) return ""
    val set = UnicodeSet(all).retain(0, 0xFFFF).takeIf { !it.isEmpty } ?: all
    val size = set.size()
    return buildString { for (i in 0 until size step maxOf(1, size / SAMPLE)) appendCodePoint(set.charAt(i)) }
}
