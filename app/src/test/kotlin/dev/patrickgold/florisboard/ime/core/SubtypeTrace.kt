package dev.patrickgold.florisboard.ime.core

import com.jtn0123.audiowhisper.golden.GoldenTape
import dev.patrickgold.florisboard.ime.keyboard.CurrencySet
import dev.patrickgold.florisboard.ime.keyboard.KeyboardMode
import dev.patrickgold.florisboard.lib.ext.ExtensionComponentName
import kotlin.random.Random
import kotlin.test.fail

/**
 * A seeded trace of the keyboard's subtypes (`SubtypeManager` over Rust's session) over its own
 * settings and dispatcher, fed edits, language-key presses, switches by id, currency sets,
 * cancellations and process deaths. After every state it records on [tape] the list, the active
 * subtype, the settings and their writes, what failed, and the key graph it serves and computes,
 * checked against the answers main's subtypes gave before they were deleted
 * (docs/phase6-kotlin-references.md). The tape holds only a digest: the stored list is a setting.
 */
internal class SubtypeTrace(private val seed: Long, private val tape: GoldenTape) {
    private val random = Random(seed)
    private val inputs = SubtypeTraceInputs(random)
    val seen = HashMap<String, Int>()
    private val graphs = SubtypeTraceGraphs(random, tape) { saw(it) }
    private var sets: Map<ExtensionComponentName, CurrencySet>? = inputs.currencySets()
    private var numberRow = false
    private var numberHints = false
    /** How many of the keyboard's writes [count] has counted. */
    private var counted = 0
    private lateinit var side: TraceSide

    private fun saw(what: String) { seen[what] = (seen[what] ?: 0) + 1 }

    fun run(states: Int) {
        start(inputs.raw(List(random.nextInt(4)) { inputs.subtype(it.toLong() + 1) }), -1)
        for (state in 0 until states) {
            step()?.let { fail("seed $seed state $state: $it") }
        }
    }

    private fun start(raw: String, id: Long) {
        side = TraceSide(raw, id) { sets }
        graphs.reset()
        counted = 0
    }

    private fun step(): String? {
        event()
        drain()
        if (side.failures.isNotEmpty()) {
            failed()
            return null
        }
        record()?.let { return it }
        graphs.record(mode(), numberRow, numberHints, random.nextInt(3) == 0, side.subtypes)
        return null
    }

    private fun event() {
        when (random.nextInt(100)) {
            in 0..24 -> edit()
            in 25..44 -> act("next") { side.subtypes.next() }
            in 45..54 -> act("previous") { side.subtypes.previous() }
            in 55..64 -> inputs.id(inputs.list(side.store.lists.value)).let { id -> act("switch by id") { side.subtypes.select(id) } }
            in 65..69 -> inputs.id(inputs.list(side.store.lists.value)).let { id -> act("active id stored") { side.store.putId(id) } }
            in 70..74 -> { sets = inputs.currencySets(); saw("currency sets loaded") }
            in 75..77 -> { numberRow = !numberRow; graphs.clearCharacters(); saw("number row") }
            78 -> { numberHints = !numberHints; saw("number hints") }
            79 -> { graphs.clear(); saw("resources changed") }
            in 80..81 -> recreate("process death")
            in 82..84 -> { edit(); edit(); saw("edits conflated") }
            85 -> { edit(); runTasks(random.nextInt(1, 4)); recreate("process death mid-flight") }
            else -> saw("nothing")
        }
    }

    /** An edit the settings screens make, written to the keyboard's settings. */
    private fun edit() {
        val (list, name) = inputs.edit(inputs.list(side.store.lists.value))
        val raw = inputs.raw(list)
        act(name) { side.store.put(raw) }
        if (random.nextInt(3) == 0) {
            val id = inputs.id(list)
            act("edit stored an active id") { side.store.putId(id) }
        }
    }

    /** Runs every task the keyboard queued, or now and then only the first few, as a busy device may. */
    private fun drain() {
        if (random.nextInt(8) == 0) {
            val tasks = random.nextInt(1, 4)
            if (runTasks(tasks) != 0) saw("compared mid-flight")
        } else {
            do { val ran = runTasks(Int.MAX_VALUE) } while (ran != 0)
        }
    }

    /** Runs up to [tasks] of the keyboard's tasks: how many ran. */
    private fun runTasks(tasks: Int): Int {
        val ran = side.dispatcher.run(tasks)
        tape.record("ran $ran")
        return ran
    }

    private fun act(what: String, action: () -> Unit) {
        action()
        saw(what)
    }

    /** The process ended and started again from the stored settings. */
    private fun recreate(why: String) {
        side.end()
        start(side.store.lists.value, side.store.activeId())
        saw(why)
    }

    /** What failed; then the settings are rewritten whole and the process restarts. */
    private fun failed() {
        saw("failed")
        tape.record(listOf("failed") + side.failures)
        side.end()
        start(inputs.raw(listOf(inputs.subtype(1))).takeIf { it.startsWith("[") } ?: "[]", -1)
    }

    /**
     * The settings and their new writes, the active subtype and the list; null unless the manager's
     * active subtype has left the session's.
     */
    private fun record(): String? {
        val store = side.store
        val list = side.subtypes.list
        val manager = side.subtypes.manager
        tape.record(listOf("store", store.lists.value, "${store.activeId()}", "${store.writes.size}") + store.writes.drop(counted))
        tape.record(listOf("subtypes", describe(side.subtypes.active)) + list.map(::describe))
        if (manager.active.subtype != manager.activeSubtype) return "the manager's active subtype is not the session's"
        count(list)
        currency(list)
        return null
    }

    /** The currency set the keyboard finds for the active subtype and one in the list. */
    private fun currency(list: List<Subtype>) {
        for (subtype in listOfNotNull(side.subtypes.active, list.randomOrNull(random))) {
            val set = side.subtypes.currencySet(subtype)
            saw(if (set === CurrencySet.Fallback) "fallback currency set" else "loaded currency set")
            tape.record(listOf("currency set", describe(subtype), setName(set)))
        }
    }

    private fun count(list: List<Subtype>) {
        saw("list of ${minOf(list.size, 5)}")
        if (list.map { it.id }.toSet().size < list.size) saw("duplicate ids")
        for (write in side.store.writes.drop(counted)) saw("stored ${write.substringBefore(' ')}")
        counted = side.store.writes.size
        val tags = list.flatMap { it.locales() }.map { it.languageTag() }
        if (tags.any { it in RTL }) saw("right-to-left subtype")
    }

    /** Which set [set] is: the fallback, or the one loaded under a name. */
    private fun setName(set: CurrencySet) =
        if (set === CurrencySet.Fallback) "fallback" else "${sets?.entries?.firstOrNull { it.value === set }?.key}"

    private fun mode() = if (random.nextInt(3) != 0) KeyboardMode.CHARACTERS else MODES.random(random)

    private companion object {
        val RTL = setOf("ar", "ar-EG", "fa-IR", "he-IL", "iw")
        val MODES = listOf(KeyboardMode.SYMBOLS, KeyboardMode.SYMBOLS2, KeyboardMode.NUMERIC,
            KeyboardMode.NUMERIC_ADVANCED, KeyboardMode.PHONE, KeyboardMode.PHONE2)
    }
}

/** All of [subtype], for a golden tape: its fields, its locales' tags and its hash. */
internal fun describe(subtype: Subtype) = "$subtype ${subtype.primaryLocale.languageTag()} " +
    "${subtype.secondaryLocales.map { it.languageTag() }} ${subtype.hashCode()}"
