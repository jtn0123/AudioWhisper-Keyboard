package org.florisboard.lib.snygg

import com.jtn0123.audiowhisper.golden.GoldenTape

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
/**
 * What [result] answered, as a tape records it: the failure's class and message, or [show] of the
 * value.
 */
internal fun <A> outcome(result: Result<A>, show: (A) -> Any?): List<String> = result.fold(
    onSuccess = { listOf("success", canon(show(it))) },
    onFailure = { listOf("failure", it.javaClass.name) + listOfNotNull(it.message) },
)

/**
 * Records what [result] answered on [tape], whose golden file holds the answer main's Kotlin gave
 * to the same question (docs/phase6-kotlin-references.md).
 */
internal fun <A> answer(tape: GoldenTape, result: Result<A>, show: (A) -> Any?) = tape.record(outcome(result, show))

internal fun checkRule(tape: GoldenTape, input: String) {
    val result = runCatching { SnyggRule.fromOrNull(input) }
    answer(tape, result) { it?.snapshot() }
    answer(tape, result) { it?.toString() }
    val rule = result.getOrNull() ?: return
    answer(tape, runCatching { SnyggRule.fromOrNull(rule.toString()) }) { it?.snapshot() }
}

internal fun checkSheet(tape: GoldenTape, input: String, config: SnyggJsonConfiguration) {
    val result = SnyggStylesheet.fromJson(input, config)
    answer(tape, result) { listOf(it.schema, it.rules.map { (r, v) -> r.snapshot() to v }) }
    val sheet = result.getOrNull() ?: return
    tape.see("sorted", sheet.rules.keys.sorted().map { it.snapshot() })
    val json = sheet.toJson(config)
    answer(tape, json) { it }
    json.onSuccess { answer(tape, SnyggStylesheet.fromJson(it, config)) { reloaded -> reloaded.toJson(config).getOrThrow() } }
}
