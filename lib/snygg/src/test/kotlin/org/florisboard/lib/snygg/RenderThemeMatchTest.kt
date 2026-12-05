package org.florisboard.lib.snygg

import androidx.compose.ui.graphics.toArgb
import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import java.io.File
import kotlinx.serialization.json.*
import org.florisboard.lib.color.ColorPalette
import org.florisboard.lib.color.getColor
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The renderer's cached resolver, through JNI: every style it gives is held to the one main's Kotlin
 * query gave (golden digests, docs/phase6-kotlin-references.md), and the frozen fixture's subset in
 * full.
 */
class RenderThemeMatchTest {
    private val root = File(requireNotNull(System.getProperty("snygg.repoRoot")))
    private val names = ColorPalette.colorNames
    private val colors = names.map { yellowLightScheme.getColor(it).toArgb() } + names.map { yellowDarkScheme.getColor(it).toArgb() }
    private val elements = listOf("window", "key", "key-hint", "smartbar", "smartbar-candidates-row",
        "smartbar-candidate-word", "smartbar-candidate-word-text", "smartbar-candidate-clip",
        "smartbar-candidate-clip-text", "key-popup-box", "key-popup-element")

    private fun queries(broad: Boolean): List<List<String>> = buildList {
        val codes = if (broad) listOf(97, 10, 32, -11, -201, -255) else listOf(97, 10, -11)
        for (mode in if (broad) listOf("characters", "symbols", "phone") else listOf("characters"))
            for (shift in if (broad) listOf("unshifted", "shifted_manual", "shifted_automatic", "caps_lock") else listOf("unshifted", "caps_lock"))
                for (code in codes) for (name in elements) for (state in if (broad) listOf(0, 1, 2, 4) else listOf(0, 1, 2)) {
                    // Vary candidate auto-commit and key type as well as code and shift.
                    add(listOf(name, mode, shift, code.toString(), if (code > 0) "character" else "function", state.toString(), if (code == 97) "1" else "0"))
                }
    }
    @Test fun `extension popup choices inherit their source key box across cache contexts`() {
        KeyboardRenderer(emptyArray()).close()
        val tape = GoldenTape("snygg-render-popup")
        val source = """{"${'$'}schema":"https://schemas.florisboard.org/snygg/v2/stylesheet","key-popup-box[code=97]":{"font-size":"30sp","foreground":"#123456"},"key-popup-box[code=101]":{"font-size":"18sp","foreground":"#abcdef"}}"""
        val queries = listOf(97, 101, 97).flatMap { code -> listOf(0, 2).map { state ->
            listOf("key-popup-element", "characters", "unshifted", "233", "character", state.toString(), "0", code.toString())
        } }
        val native = RenderThemeProbe.resolve(source, names.toTypedArray(), colors.toIntArray(),
            floatArrayOf(1f, 1f, 1f), queries.map { it.joinToString("\t") }.toTypedArray()).iterator()
        for (q in queries) {
            val actual = buildMap { repeat(native.next().toInt()) { put(native.next(), native.next()) } }
            tape.see("style", actual)
        }
        tape.finish()
    }
    @Test fun `renderer cache matches main's Kotlin answers for every bundled theme and drawing state`() {
        // Load the shared library using its normal wrapper before the test-only declaration.
        KeyboardRenderer(emptyArray()).close()
        val tape = GoldenTape("snygg-render-themes")
        val sheets = SnyggStylesheetMatchTest().sheets()
        assertEquals(13, sheets.size)
        var count = 0
        val fixture = buildJsonObject {
            put("names", JsonArray(names.map(::JsonPrimitive)))
            put("colors", JsonArray(colors.map(::JsonPrimitive)))
            put("themes", buildJsonObject {
                for ((path, source) in sheets) {
                    val resolved = mutableMapOf<List<String>, Map<String, String>>()
                    for (multiplier in listOf(1f, 1.35f)) {
                        val queries = queries(true)
                        val native = RenderThemeProbe.resolve(source, names.toTypedArray(), colors.toIntArray(),
                            floatArrayOf(2.625f, 1.1f, multiplier), queries.map { it.joinToString("\t") }.toTypedArray()).iterator()
                        for (q in queries) {
                            val actual = buildMap { repeat(native.next().toInt()) { put(native.next(), native.next()) } }
                            tape.see("style", actual)
                            if (multiplier == 1f) resolved[q] = actual
                            count++
                        }
                        check(!native.hasNext())
                    }
                    put(path, buildJsonArray {
                        for (q in queries(false)) add(buildJsonObject {
                            put("query", JsonArray(q.map(::JsonPrimitive)))
                            put("expected", buildJsonObject { resolved.getValue(q).forEach { (k, v) -> put(k, v) } })
                        })
                    })
                }
            })
        }
        val output = File(root, "build/stage3b/renderer-themes.json")
        checkNotNull(output.parentFile).mkdirs(); output.writeText(fixture.toString())
        val frozen = File(root, "lib/rust/crates/render/tests/themes.json")
        if (frozen.exists()) assertEquals(Json.parseToJsonElement(frozen.readText()), fixture)
        assertEquals(82368, count)
        tape.finish()
    }
}

internal object RenderThemeProbe {
    external fun resolve(json: String, names: Array<String>, colors: IntArray, scale: FloatArray, queries: Array<String>): Array<String>
}
