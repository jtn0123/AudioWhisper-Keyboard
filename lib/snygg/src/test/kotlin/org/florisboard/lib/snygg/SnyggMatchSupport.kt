package org.florisboard.lib.snygg

import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.test.assertEquals

/** No production parser/formatter/comparator is used to construct the reference's rule model. */
internal fun ReferenceSnyggRule.production(): SnyggRule = when (this) {
    ReferenceSnyggAnnotationRule.Defines -> SnyggAnnotationRule.Defines
    is ReferenceSnyggAnnotationRule.Font -> SnyggAnnotationRule.Font(fontName)
    is ReferenceSnyggElementRule -> SnyggElementRule(elementName, SnyggAttributes(attributes.toMap()), SnyggSelector.entries[selector.ordinal])
}

internal fun ReferenceSnyggRule.snapshot(): List<Any> = when (this) {
    ReferenceSnyggAnnotationRule.Defines -> listOf("defines")
    is ReferenceSnyggAnnotationRule.Font -> listOf("font", fontName)
    is ReferenceSnyggElementRule -> listOf("element", elementName, attributes.toMap(), selector.ordinal)
}

internal fun SnyggRule.snapshot(): List<Any> = when (this) {
    SnyggAnnotationRule.Defines -> listOf("defines")
    is SnyggAnnotationRule.Font -> listOf("font", fontName)
    is SnyggElementRule -> listOf("element", elementName, attributes.toMap(), selector.ordinal)
}

/** An object's identity hash (`Class@1f2e3d`), which differs from run to run. */
private val IDENTITY = Regex("((?:org\\.florisboard|androidx\\.compose)\\.[A-Za-z0-9_$.]*)@[0-9a-f]+")

/**
 * [value] as a tape records it, the same every run and for every value equal to it: maps by sorted
 * key (map equality ignores order), lists in order, property sets by their properties, strings by
 * length and text, numbers with their type, anything else by its text without identity hashes.
 */
internal fun canon(value: Any?): String = when (value) {
    null -> "null"
    is String -> "${value.length}'$value"
    is Number, is Boolean, is Char -> "${value::class.simpleName} $value"
    is Map<*, *> -> value.entries.map { canon(it.key) to canon(it.value) }.sortedBy { it.first }
        .joinToString(", ", "{", "}") { "${it.first}=${it.second}" }
    is Iterable<*> -> value.joinToString(", ", "[", "]") { canon(it) }
    is Array<*> -> value.joinToString(", ", "array[", "]") { canon(it) }
    is Pair<*, *> -> "(${canon(value.first)}, ${canon(value.second)})"
    is SnyggSinglePropertySet -> "single" + canon(value.properties)
    is SnyggMultiplePropertySets -> "multiple" + canon(value.sets)
    else -> value.toString().replace(IDENTITY, "$1")
}

/** Records what [what] answered, [value], as [canon] shows it. */
internal fun GoldenTape.see(what: String, value: Any?) = record(listOf(what, canon(value)))

/**
 * What [result] answered, as a tape records it: the failure's class and message, named as
 * production names them, or [show] of the value.
 */
internal fun <A> outcome(result: Result<A>, show: (A) -> Any?): List<String> = result.fold(
    onSuccess = { listOf("success", canon(show(it))) },
    onFailure = {
        listOf("failure", it.javaClass.name.replace(".ReferenceSnygg", ".Snygg")) +
            listOfNotNull(it.message?.replace("org.florisboard.lib.snygg.reference.ReferenceSnygg", "org.florisboard.lib.snygg.value.Snygg"))
    },
)

internal fun <A, B> sameResult(tape: GoldenTape, label: String, a: Result<A>, b: Result<B>, expected: (A) -> Any?, actual: (B) -> Any?) {
    assertEquals(a.isSuccess, b.isSuccess, label)
    if (a.isFailure) {
        assertEquals(a.exceptionOrNull()!!.javaClass.name.replace(".ReferenceSnygg", ".Snygg"), b.exceptionOrNull()!!.javaClass.name, label)
        assertEquals(a.exceptionOrNull()!!.message?.replace("org.florisboard.lib.snygg.reference.ReferenceSnygg", "org.florisboard.lib.snygg.value.Snygg"), b.exceptionOrNull()!!.message, label)
    } else {
        assertEquals(expected(a.getOrThrow()), actual(b.getOrThrow()), label)
    }
    tape.record(outcome(a, expected))
}

internal fun checkRule(tape: GoldenTape, input: String) {
    val a = runCatching { ReferenceSnyggRule.fromOrNull(input) }
    val b = runCatching { SnyggRule.fromOrNull(input) }
    sameResult(tape, input, a, b, { it?.snapshot() }, { it?.snapshot() })
    sameResult(tape, input, a, b, { it?.toString() }, { it?.toString() })
    if (a.isSuccess && b.isSuccess && a.getOrThrow() != null) {
        val serialized = a.getOrThrow().toString()
        sameResult(tape, "round trip $input", runCatching { ReferenceSnyggRule.fromOrNull(serialized) },
            runCatching { SnyggRule.fromOrNull(serialized) }, { it?.snapshot() }, { it?.snapshot() })
    }
}

internal fun checkSheet(tape: GoldenTape, input: String, config: SnyggJsonConfiguration) {
    val a = ReferenceSnyggStylesheet.fromJson(input, config)
    val b = SnyggStylesheet.fromJson(input, config)
    sameResult(tape, input, a, b, { listOf(it.schema, it.rules.map { (r, v) -> r.snapshot() to v }) },
        { listOf(it.schema, it.rules.map { (r, v) -> r.snapshot() to v }) })
    if (a.isSuccess && b.isSuccess) {
        val ref = a.getOrThrow()
        val prod = b.getOrThrow()
        assertEquals(ref.rules.keys.sorted().map { it.snapshot() }, prod.rules.keys.sorted().map { it.snapshot() })
        tape.see("sorted", ref.rules.keys.sorted().map { it.snapshot() })
        val sa = ref.toJson(config)
        val sb = prod.toJson(config)
        sameResult(tape, "serialized $input", sa, sb, { it }, { it })
        if (sa.isSuccess && sb.isSuccess) {
            sameResult(tape, "round trip $input", ReferenceSnyggStylesheet.fromJson(sa.getOrThrow(), config),
                SnyggStylesheet.fromJson(sb.getOrThrow(), config), { it.toJson(config).getOrThrow() }, { it.toJson(config).getOrThrow() })
        }
    }
}
