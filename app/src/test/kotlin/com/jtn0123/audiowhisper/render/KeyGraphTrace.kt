package com.jtn0123.audiowhisper.render

import com.ibm.icu.lang.UCharacter
import com.ibm.icu.lang.UCharacterCategory
import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyGraph
import com.jtn0123.audiowhisper.rust.KeyGraphLocale
import com.jtn0123.audiowhisper.rust.KeyGraphOp
import com.jtn0123.audiowhisper.rust.KeyGraphQuestion
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.keyboard.KeyData
import dev.patrickgold.florisboard.ime.keyboard.KeyboardState
import dev.patrickgold.florisboard.ime.text.key.KeyCode
import dev.patrickgold.florisboard.ime.text.key.KeyHintConfiguration
import dev.patrickgold.florisboard.ime.text.keyboard.MultiTextKeyData
import java.util.IdentityHashMap
import java.util.Locale
import kotlin.random.Random
import kotlin.test.fail

/** How the traces answer the graph's questions: a code point's text, whether it is a mark, and a resource's string. */
internal class TracePlatform(val codeText: (Int) -> String, val mark: (Int) -> Boolean, val string: (Int) -> String)

/**
 * ICU's casing and mark predicate (icu4j standing in for Android's), and resource strings, each
 * named by its resource's name: an id moves whenever a string is added, and the goldens hold these.
 */
internal val TRACE_PLATFORM = TracePlatform(
    { UCharacter.toString(it) },
    { UCharacter.getType(it).toByte() == UCharacterCategory.NON_SPACING_MARK },
    { "string ${STRING_NAMES.getValue(it)}" },
)

/** Every app string resource's name, by its id. */
private val STRING_NAMES: Map<Int, String> by lazy {
    R.string::class.java.fields.associate { it.getInt(null) to it.name }
}

/** `Subtype.DEFAULT`'s locale, which the smartbar and the symbol hints case in. */
internal val DEFAULT_LOCALE: Locale = Subtype.DEFAULT.primaryLocale.base

/** Answers the Rust graph's questions as Android does, through the production adapter. */
internal fun traceAnswer(subtype: Locale) = { ask: Int, locale: Int, value: String ->
    keyGraphAnswer(ask, value, if (locale == KeyGraphLocale.SUBTYPE) subtype else DEFAULT_LOCALE,
        TRACE_PLATFORM.codeText, TRACE_PLATFORM.mark)
}

/** One build's Rust graph, kept and recomputed as the keyboard cache kept it. */
internal class TracePair(val build: TraceBuild, val keyboard: RustKeyboard) {
    private val ids = IdentityHashMap<Any, Int>()

    /** [what]'s number in the order this pair first saw it: an object recorded as the one it is. */
    fun id(what: Any?) = what?.let { ids.getOrPut(it) { ids.size } }
}

/**
 * Records a computed Rust graph on the golden tape, key by key and field by field: what each key
 * shows and sends, its popup keys for two hint settings, and the layout. Main's Kotlin key graph
 * wrote the same lines, in the same order, before it was deleted (docs/phase6-kotlin-references.md).
 */
internal class TraceRecorder(
    private val random: Random,
    private val seen: MutableMap<String, Int>,
    private val tape: GoldenTape,
) {
    private fun saw(what: String) { seen[what] = (seen[what] ?: 0) + 1 }

    fun record(pair: TracePair, facts: KeyGraphFactsInput, second: KeyHintConfiguration) {
        for ((i, key) in pair.keyboard.keys.withIndex()) {
            count(key)
            record(pair, i, key)
        }
        for (config in listOf(facts.hints, second)) popups(pair, config)
        layout(pair)
    }

    private fun record(pair: TracePair, i: Int, key: RustKey) {
        val base = (key.data as? KeyData)?.code ?: KeyCode.UNSPECIFIED
        tape.record(listOf("key $i", "${key.isVisible} ${key.isEnabled}", describe(pair, key.computedData),
            "${key.label}", "${key.hintedLabel}", "${key.icon} $base"))
    }

    /** What [data] is, and which popup set and multi-text object, by when the pair first saw it. */
    private fun describe(pair: TracePair, data: KeyData): String {
        val multi = (data as? MultiTextKeyData)?.let { " ${it.codePoints.toList()} #${pair.id(it)}" } ?: ""
        return "${data.javaClass.simpleName} ${data.type} ${data.code} ${data.label} ${data.groupId}$multi " +
            "popup ${pair.id(data.popup)}"
    }

    private fun count(key: RustKey) {
        if (!key.isVisible) saw("hidden key") else if (!key.isEnabled) saw("disabled key")
        if (key.label != null) saw("label")
        if (key.hintedLabel != null) saw("hinted label")
        if (key.icon != 0) saw("icon ${key.icon}")
        if (key.computedData is MultiTextKeyData) saw("multi-text key")
        if (key.computedData.popup != null) saw("own popup")
    }

    private fun popups(pair: TracePair, config: KeyHintConfiguration) {
        val flags = pair.keyboard.popupFlags(config)
        val recorded = mutableListOf("popups $config", "")
        for (i in pair.keyboard.keys.indices) {
            recorded[1] += "${flags[i]}"
            if (flags[i] == 0 && random.nextInt(8) != 0) continue
            val keys = pair.keyboard.popupKeys(i, config)
            recorded += "$i: ${keys.prioritized.size}+${keys.other.size} ${keys.map { describe(pair, it) }}"
            if (keys.isNotEmpty()) saw("popup keys") else saw("no popup keys")
        }
        tape.record(recorded)
    }

    private fun layout(pair: TracePair) {
        val width = if (random.nextInt(40) == 0) listOf(0f, -1f).random(random) else 240f + random.nextInt(1400)
        val height = 150f + random.nextInt(900)
        val row = 30f + random.nextInt(150)
        val marginH = random.nextInt(12).toFloat()
        val marginV = random.nextInt(12).toFloat()
        val numbers = pair.keyboard.layout(width, height, row, marginH, marginV)
        tape.record(listOf("layout $width $height $row $marginH $marginV", numbers.joinToString(" ") { it.toRawBits().toString(16) }))
        saw(if (width > 0f) "layout" else "layout of nothing")
    }
}

/**
 * A seeded run of key graph states: each picks a build (often one already computed, as the
 * keyboard cache reuses them) and facts, computes the Rust graph, and records it. Some states
 * first start a computation and abandon it with its questions open (a newer state replaced it),
 * and some drop every keyboard, as a recreated service does.
 */
internal class KeyGraphTrace(private val seed: Long, private val tape: GoldenTape) {
    private val random = Random(seed)
    private val inputs = TraceInputs(random)
    val seen = HashMap<String, Int>()
    private val recorder = TraceRecorder(random, seen, tape)
    private val pairs = LinkedHashMap<TraceBuild, TracePair>()

    private fun saw(what: String) { seen[what] = (seen[what] ?: 0) + 1 }

    fun run(states: Int) {
        repeat(states) { step() }
    }

    private fun step() {
        if (random.nextInt(2_000) == 0) recreate("recreated")
        val build = if (pairs.isNotEmpty() && random.nextInt(5) != 0) pairs.keys.random(random) else inputs.build()
        val facts = inputs.facts(build)
        val pair = pairs[build] ?: pair(build, facts) ?: return count(build, facts)
        while (pairs.size > 40) pairs.remove(pairs.keys.first())
        repeat(if (random.nextInt(20) == 0) 2 else 1) {
            if (crashed(pair, facts)) return count(build, facts)
        }
        count(build, facts)
        recorder.record(pair, facts, inputs.hints())
    }

    /**
     * A new build's pair, or null if building it crashed. Main built its keyboard's hint keys as it
     * built the keyboard, and crashed building when one of their questions threw; the Rust graph
     * asks those questions first, in the default locale, and crashes computing instead.
     */
    private fun pair(build: TraceBuild, facts: KeyGraphFactsInput): TracePair? {
        val fields = keyGraphBuild(build.mode, build.numberRow, build.numberHints, build.files())
        val keyboard = RustKeyboard(KeyGraph.build(*fields), Subtype.DEFAULT)
        if (hintsThrow(fields, facts, build.locale)) {
            val failure = runCatching { keyboard.compute(facts.row(), traceAnswer(build.locale)) }.exceptionOrNull()
                ?: fail("seed $seed: a build whose hint keys throw computed")
            tape.record(listOf("crashed building", failure.javaClass.name))
            recreate("crashed building")
            return null
        }
        saw("built ${build.mode}")
        return TracePair(build, keyboard).also { fresh ->
            pairs[build] = fresh
            if (random.nextInt(3) == 0) { val _ = runCatching { abandon(fresh) } }
        }
    }

    /**
     * Whether a question in the default locale throws while a throwaway graph of [fields] computes.
     * A question in the subtype's locale that throws gets its own text back instead, so the
     * computation goes on to every default-locale question.
     */
    private fun hintsThrow(fields: Array<String>, facts: KeyGraphFactsInput, locale: Locale): Boolean {
        val answer = traceAnswer(locale)
        var threw = false
        runCatching {
            RustKeyboard(KeyGraph.build(*fields), Subtype.DEFAULT).compute(facts.row()) { ask, at, value ->
                runCatching { answer(ask, at, value) }.getOrElse { error ->
                    if (at != KeyGraphLocale.DEFAULT) return@getOrElse value
                    threw = true
                    throw error
                }
            }
        }
        return threw
    }

    /** Computes the Rust graph for [facts]: whether it crashed (and the service, recreated, dropped every keyboard). */
    private fun crashed(pair: TracePair, facts: KeyGraphFactsInput): Boolean {
        val failure = runCatching { pair.keyboard.compute(facts.row(), traceAnswer(pair.build.locale)) }.exceptionOrNull()
            ?: return false
        tape.record(listOf("crashed computing", failure.javaClass.name))
        recreate("crashed computing")
        return true
    }

    private fun recreate(why: String) {
        pairs.clear()
        saw(why)
    }

    /** Starts a computation for other facts and leaves it, its questions open or answered only once. */
    private fun abandon(pair: TracePair) {
        val facts = inputs.facts(pair.build).row()
        val questions = pair.keyboard.graph.call(KeyGraphOp.COMPUTE, *facts)
        if (questions.isEmpty()) return
        saw("abandoned with questions")
        if (random.nextBoolean()) {
            val answer = traceAnswer(pair.build.locale)
            pair.keyboard.graph.call(KeyGraphOp.ANSWER, *Array(questions.size / KeyGraphQuestion.SIZE) {
                val at = it * KeyGraphQuestion.SIZE
                answer(questions[at + KeyGraphQuestion.ASK].toInt(), questions[at + KeyGraphQuestion.LOCALE].toInt(),
                    questions[at + KeyGraphQuestion.VALUE])
            })
            pair.keyboard.graph.call(KeyGraphOp.COMPUTE, *facts)
            saw("abandoned after an answer")
        }
    }

    private fun count(build: TraceBuild, facts: KeyGraphFactsInput) {
        saw("mode ${build.mode}")
        if (build.locale.language in RTL) saw("right-to-left locale")
        if (build.broken != null) saw("broken layout")
        if (build.misnamed != null) saw("misnamed modifier")
        if (build.synthetic != null) saw("synthetic layouts")
        if (build.synthetic?.mapping != null) saw("synthetic popup mapping")
        if (build.synthetic?.modifiers?.isNotEmpty() == true) saw("synthetic modifier")
        if (facts.slots.size < 6) saw("missing currency slots")
        val state = KeyboardState.new().also { it.rawValue = facts.state }
        saw("shift ${state.inputShiftState}")
        saw("variation ${state.keyVariation}")
        saw("ime action ${facts.options and 0xFF}")
        saw("input class ${facts.input and 0xF}")
    }

    private companion object {
        val RTL = setOf("ar", "he", "fa", "ur")
    }
}
