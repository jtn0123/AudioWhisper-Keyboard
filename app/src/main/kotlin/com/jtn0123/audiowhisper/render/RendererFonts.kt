package com.jtn0123.audiowhisper.render

import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.SystemFonts
import android.graphics.text.TextRunShaper
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.lang.UScript
import android.icu.text.UnicodeSet
import android.text.TextPaint
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import java.io.File

/**
 * The fonts the Rust renderer draws with, asked of the platform once per process: the base faces
 * (Roboto, emoji, symbols and monospace), then each script's faces as Android's own fallback picks
 * them, which is how Compose's text draws Arabic, Hebrew, CJK and every other script a subtype can
 * name. Font discovery uses Android's public API; XML paths are used only by the offline format
 * probe.
 */
internal class RendererFonts(
    val base: Array<String>,
    val fallbackPaths: Array<String>,
    val fallbackFaces: IntArray,
    val fallbackScripts: Array<String>,
) {
    fun renderer() = KeyboardRenderer(base, fallbackPaths, fallbackFaces, fallbackScripts)

    companion object {
        val system by lazy { queryRendererFonts() }
    }
}

/** The weights labels are drawn at: Compose's default paint picks a script's bold face apart. */
private val WEIGHTS = intArrayOf(400, 700)

/** At most this many of a script's characters are shaped, spread across the script. */
private const val SAMPLE = 128

/** Asks the platform afresh; [RendererFonts.system] keeps the first answer for the process. */
internal fun queryRendererFonts(): RendererFonts {
    val fonts = SystemFonts.getAvailableFonts().filter { it.file != null }
    val base = baseFonts(fonts)
    val skip = base.toSet()
    val samples = scripts().associate { UScript.getShortName(it) to sample(it) }
    val picks = LinkedHashMap<String, MutableMap<Pair<String, Int>, Int>>()
    val paint = TextPaint()
    for (weight in WEIGHTS) {
        paint.typeface = Typeface.create(Typeface.DEFAULT, weight, false)
        for ((script, text) in samples) if (text.isNotEmpty()) {
            val glyphs = TextRunShaper.shapeTextRun(text, 0, text.length, 0, text.length, 0f, 0f, false, paint)
            for (i in 0 until glyphs.glyphCount()) {
                val font = glyphs.getFont(i)
                val path = font.file?.absolutePath?.takeIf { it !in skip } ?: continue
                picks.getOrPut(script) { HashMap() }.merge(path to font.ttcIndex, 1, Int::plus)
            }
        }
    }
    val order = picks.flatMap { (script, faces) ->
        faces.entries.sortedByDescending { it.value }.map { Triple(it.key.first, it.key.second, script) }
    }
    return RendererFonts(base.toTypedArray(), order.map { it.first }.toTypedArray(),
        order.map { it.second }.toIntArray(), order.map { it.third }.toTypedArray())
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
