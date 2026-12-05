package com.jtn0123.audiowhisper.render

import android.graphics.Typeface
import android.graphics.text.TextRunShaper
import android.icu.lang.UScript
import android.os.SystemClock
import android.text.TextPaint
import java.util.Locale

/**
 * E46 on the device: every character of every language's own name that Android draws from a face
 * outside the Rust renderer's base list comes from a face [RendererFonts] gives Rust for that
 * character's script, at both weights labels use. The names are a different sample from the
 * characters [RendererFonts] asks about, so a face its sampling missed shows up here.
 *
 * E73: the answer this process got, kept in the app's files or asked a script at a time with the
 * enabled subtypes' first, is the one the platform gives asked all at once.
 * FixtureInstrumentation runs it with `-e rendererFonts true` in a rendererFixture build.
 *
 * Only counts, timings and script codes are reported: never a name or a character.
 */
object RendererFontsDevice {
    const val FAILURE = "renderer-fonts: "

    @JvmStatic fun check(): String {
        val fonts = RendererFonts.system
        val base = fonts.base.toSet()
        val given = fonts.fallbackPaths.indices.map {
            Triple(fonts.fallbackPaths[it], fonts.fallbackFaces[it], fonts.fallbackScripts[it])
        }.toSet()
        val names = Locale.getAvailableLocales().map { it.getDisplayName(it) }.distinct()
        val paint = TextPaint()
        var fallen = 0
        val missing = sortedSetOf<String>()
        for (weight in intArrayOf(400, 700)) {
            paint.typeface = Typeface.create(Typeface.DEFAULT, weight, false)
            for (name in names) {
                var at = 0
                while (at < name.length) {
                    val cp = name.codePointAt(at)
                    val count = Character.charCount(cp)
                    val script = UScript.getScript(cp)
                    if (script != UScript.COMMON && script != UScript.INHERITED && script != UScript.UNKNOWN) {
                        val glyphs = TextRunShaper.shapeTextRun(name, at, count, at, count, 0f, 0f, false, paint)
                        for (g in 0 until glyphs.glyphCount()) {
                            val font = glyphs.getFont(g)
                            val path = font.file?.absolutePath ?: continue
                            if (path in base) continue
                            fallen++
                            val code = UScript.getShortName(script)
                            if (Triple(path, font.ttcIndex, code) !in given) missing += code
                        }
                    }
                    at += count
                }
            }
        }
        check(missing.isEmpty()) { "$FAILURE${missing.size} scripts without the platform's face: $missing" }
        check(fallen > 0) { "${FAILURE}no name fell back past the base faces" }
        val fresh = queryRendererFonts()
        check(fonts.base.contentEquals(fresh.base) && fonts.fallbackPaths.contentEquals(fresh.fallbackPaths) &&
            fonts.fallbackFaces.contentEquals(fresh.fallbackFaces) && fonts.fallbackScripts.contentEquals(fresh.fallbackScripts)) {
            "${FAILURE}the answer this process got is not the platform's"
        }
        val times = (1..3).map { SystemClock.elapsedRealtimeNanos().let { t0 -> queryRendererFonts(); (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000 } }
        val scripts = given.map { it.third }.toSet().size
        return "names=${names.size} fallen_glyphs=$fallen scripts=$scripts faces=${given.size} query_ms=$times"
    }
}
