package org.florisboard.lib.snygg

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jtn0123.audiowhisper.golden.GoldenTape
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail
import org.florisboard.lib.snygg.value.*

/**
 * Seeded histories of stylesheet edits through Rust's editor plans (SnyggStylesheetEditor): after
 * every step the rules, their compact and pretty JSON, and the reloaded sheet are held to what
 * main's Kotlin editor gave (golden digests, docs/phase6-kotlin-references.md).
 */
class SnyggEditorMatchTest {
    private val pretty = SnyggJsonConfiguration.of(prettyPrint = true)
    private fun check(tape: GoldenTape, editor: SnyggStylesheetEditor) {
        val sheet = editor.build()
        tape.see("rules", sheet.rules.toList())
        for (config in listOf(SnyggJsonConfiguration.DEFAULT, pretty)) {
            val json = sheet.toJson(config)
            answer(tape, json) { it }
            json.onSuccess {
                answer(tape, SnyggStylesheet.fromJson(it, config)) { reloaded -> reloaded.rules.map { (r, p) -> r.snapshot() to p } }
            }
        }
    }
    @Test fun `seeded editor operation histories compare every snapshot serialization and validation`() {
        val tape = GoldenTape("snygg-editor")
        val random = Random(250511)
        val pool = listOf<SnyggRule>(SnyggAnnotationRule.Defines, SnyggAnnotationRule.Font("Test")) +
            (0..7).flatMap { i -> SnyggSelector.entries.map { SnyggElementRule("e$i", selector = it) } }
        val values = listOf<SnyggValue>(SnyggInheritValue, SnyggUndefinedValue, SnyggDefinedVarValue("--a"),
            SnyggDpSizeValue(4.dp), SnyggSpSizeValue(17.sp), SnyggStaticColorValue.defaultValue(), SnyggUriValue("flex:/a"))
        val starts = SnyggStylesheetMatchTest().sheets().map { SnyggStylesheet.fromJson(it.second).getOrThrow() }
        repeat(120) { run ->
            val sheet = starts[run % starts.size]
            val b = sheet.edit()
            repeat(60) { step ->
                val keys = b.rules.keys.toList()
                tape.see("keys", keys)
                val old = if (random.nextBoolean() && keys.isNotEmpty()) keys.random(random) else pool.random(random)
                val new = pool.random(random)
                when (random.nextInt(9)) {
                    0, 1 -> { val add = random.nextBoolean(); tape.see("update", b.updateRule(old, new, add)) }
                    2 -> tape.see("remove", b.rules.remove(old)?.build())
                    3 -> {
                        // Copy must be independent when a later property edit changes only one rule.
                        val source = b.rules[old]?.build()
                        if (source != null && new !in b.rules) b.rules[new] = source.edit()
                    }
                    4, 5, 6 -> {
                        val rb = b.rules[old]
                        if (rb is SnyggSinglePropertySetEditor) {
                            val name = listOf("foreground", "font-size", "--a", "unknown").random(random)
                            if (random.nextBoolean()) rb.properties[name] = values.random(random)
                            else tape.see("removed", rb.properties.remove(name))
                        } else if (rb is SnyggMultiplePropertySetsEditor) {
                            if (random.nextBoolean() || rb.sets.isEmpty()) rb.sets.add(SnyggSinglePropertySetEditor(mapOf("src" to values.random(random))))
                            else rb.sets.removeAt(random.nextInt(rb.sets.size))
                        }
                    }
                    7 -> {
                        // Reinsert in reverse order: default ordering must still be canonical.
                        val br = b.rules.toList().reversed()
                        b.rules.clear(); br.forEach { b.rules[it.first] = it.second }
                    }
                    else -> {
                        val rb = b.rules[old]
                        if (rb is SnyggSinglePropertySetEditor && rb.properties.isNotEmpty()) {
                            val bi = rb.properties.entries.iterator()
                            tape.see("first", bi.next().value); bi.remove()
                        }
                    }
                }
                try { check(tape, b) } catch (e: AssertionError) { fail("run $run step $step", e) }
            }
        }
        tape.finish()
        println("Snygg editor: 7,200 edit steps, each recorded as ordered models, compact/pretty JSON, reloads and exact validation errors")
    }
    @Test fun `display ordering matches the original comparator for named and unknown elements`() {
        val names = listOf("root", "window", "key", "key-hint", "smartbar")
        val rules = (names + listOf("aaa", "zzz")).flatMap { name -> SnyggSelector.entries.map { SnyggElementRule(name, selector = it) } } +
            listOf(SnyggAnnotationRule.Defines, SnyggAnnotationRule.Font("A"), SnyggAnnotationRule.Font("B"))
        fun reference(a: SnyggRule, b: SnyggRule): Int {
            if (a !is SnyggElementRule || b !is SnyggElementRule || a.elementName == b.elementName) return a.compareTo(b)
            val ai = names.indexOf(a.elementName); val bi = names.indexOf(b.elementName)
            return if (ai < 0 && bi < 0) a.elementName.compareTo(b.elementName) else if (bi < 0) -1 else if (ai < 0) 1 else ai.compareTo(bi)
        }
        for (a in rules) for (b in rules) assertEquals(reference(a, b), SnyggStylesheetEditor.compareRules(a, b, names))
    }
}
