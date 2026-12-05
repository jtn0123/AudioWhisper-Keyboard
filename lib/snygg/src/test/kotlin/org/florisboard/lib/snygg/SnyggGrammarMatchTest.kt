package org.florisboard.lib.snygg

import com.jtn0123.audiowhisper.golden.GoldenTape
import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.test.assertEquals

/**
 * Snygg's rule grammar in Rust (SnyggGrammarAdapter): patterns, seeded rules, every UTF-16 unit,
 * order and attribute edits, each answer held to the one main's Kotlin gave (golden digests,
 * docs/phase6-kotlin-references.md).
 */
class SnyggGrammarMatchTest {
    @Test
    fun `schema generator grammar patterns stay identical`() {
        GoldenTape.check("snygg-grammar-patterns") { tape ->
            tape.see("defines", SnyggAnnotationRule.Defines.pattern.pattern)
            tape.see("font", SnyggAnnotationRule.Font.pattern.pattern)
            tape.see("attribute", SnyggAttributes.ATTRIBUTE_REGEX.pattern)
            tape.see("element", SnyggElementRule.pattern.pattern)
            tape.see("schema", SnyggStylesheet.SCHEMA_V2)
        }
        assertEquals(SnyggStylesheet.SCHEMA_V2, SnyggGrammarAdapter.metadata[4])
    }

    @Test
    fun `seeded rules selectors attributes constructors and exact comparison match`() {
        val tape = GoldenTape("snygg-grammar-rules")
        val random = Random(0x5A723)
        val names = listOf("key", "unknown-element", "0", "-", "A-Z", "bad_name", "", "é", "key\n")
        val values = listOf("0", "-0", "01", "+1", "-2", "2", "10", "1..4", "4..1", "2147483648", "2147483648..1",
            "-2147483649..0", "`unknown`", "`a,b[]\n`", "`\uD800`", "``", "`1`", "`٣`", "1.2", "-1..1")
        val selectors = listOf("", ":pressed", ":focus", ":hover", ":disabled", ":none", ":unknown", ":pressed:focus")
        val rules = mutableListOf("@defines", "@defines\n", "@font `A B-12`", "@font ``", "@font `a_b`", "@font `x`\n")
        repeat(12000) {
            val attrs = List(random.nextInt(5)) {
                "[${listOf("code", "unknown", "code", "a", "bad_key").random(random)}=${List(random.nextInt(1, 4)) { values.random(random) }.joinToString(",")}]"
            }.joinToString("")
            rules.add(names.random(random) + attrs + selectors.random(random))
        }
        // Full UTF-16 corpus proves backtick strings are lossless and the JVM font \s table matches.
        for (unit in Char.MIN_VALUE..Char.MAX_VALUE) {
            checkRule(tape, "@font `x${unit}y`")
            checkRule(tape, "key[attr=`${unit}`]")
        }
        rules.forEach { input ->
            checkRule(tape, input)
            answer(tape, runCatching { SnyggAttributes.from(input) }) { it.toMap() to it.toString() }
            answer(tape, runCatching { SnyggAnnotationRule.Defines.fromOrNull(input) }) { it?.toString() }
            answer(tape, runCatching { SnyggAnnotationRule.Font.fromOrNull(input) }) { it?.toString() }
            answer(tape, runCatching { SnyggElementRule.fromOrNull(input) }) { it?.snapshot() }
        }
        val valid = rules.mapNotNull { runCatching { SnyggRule.fromOrNull(it) }.getOrNull() }
        repeat(20000) {
            val a = valid.random(random)
            val b = valid.random(random)
            tape.see("compare", a.compareTo(b))
        }
        tape.see("sorted", valid.sorted().map { it.snapshot() })
        (selectors + listOf("xpressed", "xnone", ":", "\uD800focus")).forEach { s ->
            answer(tape, runCatching { SnyggSelector.from(s) }) { it.ordinal to it.toString() }
        }
        names.forEach { name ->
            answer(tape, runCatching { SnyggElementRule(name) }) { it.toString() }
        }
        tape.finish()
    }

    @Test
    fun `seeded attribute edits and arbitrary constructor maps match`() {
        val tape = GoldenTape("snygg-grammar-attributes")
        val random = Random(23723)
        val texts = listOf("", "1", "10", "2", "2147483647", "-2147483648", "+01", "٣", "\uD800", "a`,b", "x")
        repeat(4000) {
            val pairs = Array(random.nextInt(6)) { listOf("a", "b", "unknown", "", "\uDFFF").random(random) to
                List(random.nextInt(5)) { texts.random(random) as Any } }
            var b = SnyggAttributes.of(*pairs)
            repeat(10) {
                tape.see("map", b.toMap())
                tape.see("text", b.toString())
                val other = SnyggAttributes.of(*Array(3) { "a" to List(3) { texts.random(random) as Any } })
                tape.see("compare", b.compareTo(SnyggAttributes(other.toMap())))
                val edits = Array(random.nextInt(5)) { texts.random(random) to (texts.random(random) as Any) }
                b = when (random.nextInt(3)) {
                    0 -> b.including(*edits)
                    1 -> b.excluding(*edits)
                    else -> b.toggling(*edits)
                }
            }
            tape.see("map", b.toMap())
            tape.see("text", b.toString())
        }
        tape.finish()
    }
}
