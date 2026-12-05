package dev.patrickgold.florisboard.ime.keyboard

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.LayoutCache
import dev.patrickgold.florisboard.ime.core.SubtypeLayoutMap
import dev.patrickgold.florisboard.ime.text.key.KeyHintConfiguration
import dev.patrickgold.florisboard.ime.text.key.KeyHintMode
import dev.patrickgold.florisboard.ime.text.keyboard.TextKeyData
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Rust's layout rules (through [LayoutAssembly]) against main's, frozen in [ReferenceLayoutAssembly],
 * over every bundled layout and seeded oddities. Main's plans, modifiers, merges and hints are also
 * recorded on golden tapes, keys described as their equality sees them ([KeyOrigins]); see
 * docs/phase6-kotlin-references.md.
 */
class LayoutAssemblyMatchTest {
    private val fixtures = LayoutFixtures()
    private var cases = 0
    private var evaluatedKeys = 0
    private val defaultEvaluator = fixtures.evaluator(0)

    /** The golden snapshot tapes, checked while the reference's tapes are written beside them. */
    private val snapshots = object : GoldenTape.Store by GoldenTape.Classpath {
        override val request: String? get() = null
    }

    @Test fun everyBundledLayoutModeAndRetainedPresetMatches() {
        val random = Random(20261113)
        assertEquals(46, fixtures.presets.size)
        assertEquals(fixtures.bundledFiles, fixtures.indexedFiles)
        assertTrue(fixtures.layouts.size >= 93)
        // Each evaluated keyboard's keys are checked against golden digests of the ones the retired
        // `ReferenceTextKeyboard` laid out (docs/phase6-kotlin-references.md).
        val assembly = GoldenTape.ofReference("layout-assembly-bundled")
        GoldenTape.check("layout-snapshots-bundled", snapshots) { tape ->
            fixtures.presets.forEach { preset ->
                val prepared = LayoutFixtures.Prepared(preset.locale)
                for (layout in fixtures.layouts) for (mode in KeyboardMode.entries) for (numberRow in listOf(false, true)) {
                    compare(tape, assembly, preset, prepared, mode, numberRow, true, layout, preset.layouts, random)
                }
            }
        }
        assembly.finish()
        println("Layout assembly: ${fixtures.bundledFiles.size} bundled files, ${fixtures.layouts.size} indexed layouts, ${fixtures.presets.size} presets, $cases complete keyboards, $evaluatedKeys evaluated keys")
    }

    @Test fun seededMissingReferencesEmptyRowsSelectorsAndHintSettingsMatch() {
        val random = Random(2098)
        val assembly = GoldenTape.ofReference("layout-assembly-seeded")
        GoldenTape.check("layout-snapshots-seeded", snapshots) { tape -> repeat(4_000) {
            val preset = fixtures.presets.random(random)
            val prepared = LayoutFixtures.Prepared(preset.locale)
            val type = LayoutType.entries.random(random)
            val missing = ExtensionComponentName("missing-extension", if (it % 2 == 0) "" else "missing-layout")
            val map = preset.layouts.copy(type, missing) ?: preset.layouts
            compare(tape, assembly, preset, prepared, KeyboardMode.entries.random(random), random.nextBoolean(),
                random.nextBoolean(), null, map, random)
            fun rows(): LayoutArrangement? = if (random.nextInt(5) == 0) null else List(random.nextInt(6)) {
                List(random.nextInt(12)) {
                    when (random.nextInt(5)) {
                        0 -> TextKeyData(code = 0)
                        1 -> CaseSelector(TextKeyData(code = 0), TextKeyData(code = 42))
                        2 -> VariationSelector()
                        else -> TextKeyData(code = random.nextInt(-900, 13000), label = "fixture")
                    }
                }
            }
            val main = rows(); val mod = rows(); val extension = rows()
            val expected = ReferenceLayoutAssembly.merge(main, mod, extension)
            val actual = LayoutAssembly.merge(main, mod, extension)
            assertEquals(expected, actual, "seeded merge $it")
            assembly.record(listOf("merge") + KeyOrigins(main, mod, extension).describe(expected))
            val symbols = rows().orEmpty()
            val hints = ReferenceLayoutAssembly.hints(KeyboardMode.CHARACTERS, true, expected, symbols, defaultEvaluator)
            assertEquals(hints, LayoutAssembly.hints(KeyboardMode.CHARACTERS, true, actual, symbols, defaultEvaluator))
            assembly.record(listOf("hints") + origins(symbols).hints(hints))
        } }
        assembly.finish()
        println("Layout assembly random: $cases complete keyboards, $evaluatedKeys evaluated keys, 4000 malformed/empty arrangement sets")
    }

    /** Origins for hints drawn from [symbols]: its keys, then each as the default evaluator computes it. */
    private fun origins(symbols: LayoutArrangement) =
        KeyOrigins(symbols, listOf(symbols.flatten().map { it.compute(defaultEvaluator) }))

    private fun compare(tape: GoldenTape, assembly: GoldenTape, preset: LayoutFixtures.Preset, prepared: LayoutFixtures.Prepared,
                        mode: KeyboardMode, numberRow: Boolean, numberHints: Boolean, candidate: LayoutFixtures.Layout?,
                        map: SubtypeLayoutMap, random: Random) {
        val getLayout = { type: LayoutType -> if (candidate?.type == type && map[type] != null) candidate.name else map[type] }
        /** The arrangement for [mode], and what was planned, which modifier, and the merge, described. */
        fun assemble(mode: KeyboardMode, reference: Boolean): Pair<LayoutArrangement, List<String>> {
            val plan = if (reference) ReferenceLayoutAssembly.plan(mode, numberRow, getLayout) else LayoutAssembly.plan(mode, numberRow, getLayout)
            assertEquals(ReferenceLayoutAssembly.plan(mode, numberRow, getLayout), plan)
            val said = mutableListOf("plan $plan")
            val main = fixtures.load(plan[0], candidate)
            val modifier = main?.meta?.modifier?.let {
                val type = if (reference) ReferenceLayoutAssembly.modifier(main.type) else LayoutAssembly.modifier(main.type)
                said += "modifier $type"
                type to it
            } ?: plan[1]
            val mod = fixtures.load(modifier, candidate)
            val extension = fixtures.load(plan[2], candidate)
            val a = prepared.rows(main?.rows); val b = prepared.rows(mod?.rows); val c = prepared.rows(extension?.rows)
            val merged = if (reference) ReferenceLayoutAssembly.merge(a, b, c) else LayoutAssembly.merge(a, b, c)
            return merged to said + KeyOrigins(a, b, c).describe(merged)
        }
        val (expected, saidExpected) = assemble(mode, true); val (actual, saidActual) = assemble(mode, false)
        assertEquals(expected, actual, "arrangement case $cases")
        assertTrue(saidExpected == saidActual, "arrangement origins case $cases")
        val (symbolsExpected, saidSymbols) = assemble(KeyboardMode.SYMBOLS, true)
        val (symbolsActual, saidSymbolsActual) = assemble(KeyboardMode.SYMBOLS, false)
        assertTrue(saidSymbols == saidSymbolsActual, "symbols origins case $cases")
        val hintsExpected = ReferenceLayoutAssembly.hints(mode, numberHints, expected, symbolsExpected, defaultEvaluator)
        val hintsActual = LayoutAssembly.hints(mode, numberHints, actual, symbolsActual, defaultEvaluator)
        assertEquals(hintsExpected, hintsActual, "hints case $cases")
        val saidHints = origins(symbolsExpected).hints(hintsExpected)
        assertTrue(saidHints == origins(symbolsActual).hints(hintsActual), "hints origins case $cases")
        assembly.record(listOf("arrangement") + saidExpected)
        assembly.record(listOf("symbols") + saidSymbols)
        assembly.record(listOf("hints") + saidHints)
        val raw = (random.nextInt(4).toLong() shl 8) or (random.nextInt(5).toLong() shl 4) or
            (random.nextInt(2).toLong() shl 27) or (random.nextInt(2).toLong() shl 21)
        val evaluator = fixtures.evaluator(raw, preset.currency)
        val mappings = listOf(fixtures.popupMappings[preset.popups.componentId], fixtures.popupMappings["default"])
        val config = KeyHintConfiguration(KeyHintMode.entries.random(random), KeyHintMode.entries.random(random), random.nextBoolean())
        val width = if (random.nextBoolean()) 1080f else 2340f
        val height = random.nextInt(250, 1000).toFloat()
        val keys = LayoutSnapshot.evaluate(actual, hintsActual, mode, evaluator, mappings, prepared, preset.locale, config, width, height)
        for (key in keys) tape.answer("key", key)
        evaluatedKeys += keys.size; cases++
    }

    @Test fun cacheOperationsAndHashCollisionsMatch() {
        // The old cache policy, `ReferenceTextKeyboardCache`, is retired for golden digests of its
        // answers (docs/phase6-kotlin-references.md).
        val random = Random(20261112)
        var checks = 0
        GoldenTape.check("layout-cache") { tape ->
            repeat(200) {
                val actual = LayoutCache<Int>()
                val hashes = intArrayOf(Int.MIN_VALUE, Int.MAX_VALUE, -1, 0, 1, random.nextInt())
                repeat(200) { value ->
                    val mode = KeyboardMode.entries.random(random); val hash = hashes.random(random)
                    when (random.nextInt(8)) {
                        0 -> actual.clear()
                        1 -> actual.clearMode(mode.value)
                        2 -> actual.clearSubtype(hash)
                        3 -> actual.clear(mode.value, hash)
                        else -> actual.set(mode.value, hash, value)
                    }
                    for (m in KeyboardMode.entries) for (h in hashes) {
                        tape.answer("get", actual.get(m.value, h)); checks++
                    }
                }
            }
        }
        println("Layout cache: 40000 operations, $checks lookups, including signed hashes and collisions")
    }
}

/** [this] with [componentName] for [layoutType], or null for a type a subtype doesn't name. */
private fun SubtypeLayoutMap.copy(layoutType: LayoutType, componentName: ExtensionComponentName): SubtypeLayoutMap? =
    when (layoutType) {
        LayoutType.CHARACTERS -> copy(characters = componentName)
        LayoutType.SYMBOLS -> copy(symbols = componentName)
        LayoutType.SYMBOLS2 -> copy(symbols2 = componentName)
        LayoutType.NUMERIC -> copy(numeric = componentName)
        LayoutType.NUMERIC_ADVANCED -> copy(numericAdvanced = componentName)
        LayoutType.NUMERIC_ROW -> copy(numericRow = componentName)
        LayoutType.PHONE -> copy(phone = componentName)
        LayoutType.PHONE2 -> copy(phone2 = componentName)
        else -> null
    }
