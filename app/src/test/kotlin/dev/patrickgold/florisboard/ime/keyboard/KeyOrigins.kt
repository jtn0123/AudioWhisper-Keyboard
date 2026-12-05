package dev.patrickgold.florisboard.ime.keyboard

import dev.patrickgold.florisboard.ime.text.keyboard.TextKeyData
import java.util.IdentityHashMap

/**
 * Describes keys as `assertEquals` compares them, for a golden tape: a [TextKeyData] or
 * [VariationSelector] (the data classes) by its content, and any other key or popup set by where it
 * first appears among [arrangements], since identity is all their equality sees. Labels go on the
 * tape only as part of its digest.
 */
internal class KeyOrigins(vararg arrangements: List<List<AbstractKeyData?>>?) {
    private val origins = IdentityHashMap<Any, String>()

    init {
        for ((a, rows) in arrangements.withIndex()) rows?.forEachIndexed { r, row ->
            row.forEachIndexed { k, key -> seed(key, "$a.$r.$k") }
        }
    }

    private fun seed(key: AbstractKeyData?, path: String) {
        if (key == null) return
        origins.putIfAbsent(key, path)
        (key as? KeyData)?.popup?.let { origins.putIfAbsent(it, "popup $path") }
        if (key is VariationSelector) {
            variations(key).forEachIndexed { i, child -> seed(child, "$path.$i") }
        }
    }

    /** Each row's keys, described. */
    fun describe(arrangement: LayoutArrangement): List<String> =
        arrangement.map { row -> row.joinToString(" | ") { describe(it) } }

    /** Each hint pair, number then symbol, described. */
    fun hints(pairs: List<Pair<KeyData?, KeyData?>>): List<String> =
        pairs.map { (number, symbol) -> "${describe(number)} / ${describe(symbol)}" }

    fun describe(key: AbstractKeyData?): String = when (key) {
        null -> "null"
        is TextKeyData -> "$key popup ${key.popup?.let { origins[it] ?: "new" } ?: "none"}"
        is VariationSelector -> "variation (${variations(key).joinToString(", ") { describe(it) }})"
        else -> "${key.javaClass.simpleName} at ${origins[key] ?: "new"}"
    }

    private fun variations(key: VariationSelector) = listOf(key.default, key.email, key.uri, key.normal, key.password)
}
