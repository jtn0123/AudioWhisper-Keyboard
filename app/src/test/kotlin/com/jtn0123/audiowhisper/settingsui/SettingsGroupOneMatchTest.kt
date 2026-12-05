package com.jtn0123.audiowhisper.settingsui

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import dev.patrickgold.florisboard.app.FlorisPreferenceModelImpl
import dev.patrickgold.florisboard.app.sliderKeys
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import java.io.File
import kotlinx.serialization.json.*
import kotlin.random.Random
import kotlin.test.*

/**
 * The routes Rust draws, in its order. The render crate's settings_ui_screens.rs checks
 * `catalogue::native_routes()` against the same file.
 */
internal val nativeRoutes: List<String> =
    File("../lib/rust/crates/render/tests/fixtures/native-routes.txt").readLines().filterNot { it.startsWith("#") }

/**
 * The five group 1 screens Rust draws, driven by Rust's own nodes (the rows, their roles, what each dialog holds).
 * Every answer is checked against a golden tape of what the frozen Compose screens answered
 * (docs/phase6-kotlin-references.md).
 */
class SettingsGroupOneMatchTest {
    private fun <T : Any> raw(p: PreferenceData<T>) = p.serializer.serialize(p.default).orEmpty()
    private fun defaults() = FlorisPreferenceModelImpl().declaredPreferenceEntries.values.associate { it.key to raw(it) }
    private fun state(n: KeyboardRenderer, op: SettingsUiOp = SettingsUiOp.SAVE, vararg input: String) = Json.parseToJsonElement(n.settings(op, arrayOf(*input))[0]).jsonObject
    private fun nodes(s: JsonObject) = s.getValue("nodes").jsonArray.map { it.jsonObject }
    private val declared by lazy { defaults().keys }
    /** Rust's effects; every preference it writes or resets is one the app declares, as the frozen screens' rows were. */
    private fun effects(s: JsonObject) = s.getValue("effects").jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.content } }
        .onEach { if (it[0] == "write" || it[0] == "reset") assertTrue(it[1] in declared, "Rust ${it[0]}s ${it[1]}, which no preference declares") }
    private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
    private fun JsonObject.bool(key: String) = getValue(key).jsonPrimitive.boolean
    /** RustSettingsView.configure's packet: tall enough that every row is on screen. */
    private fun prepare(n: KeyboardRenderer, p: Map<String, String>, vibrator: Boolean = true, amplitude: Boolean = true) {
        n.settings(SettingsUiOp.PREFERENCES, p.flatMap { listOf(it.key, it.value) }.toTypedArray())
        val colors = listOf("4294967295", "4278190080", "4283782485", "4281558681", "4291611852", "4293848814")
        n.settings(SettingsUiOp.CONFIG, (listOf("1080", "8192", "1", "1") + colors + listOf("true", "true") + colors +
            (0..32).map { it.toFloat().toString() } + listOf("0", "4294967295", "$vibrator", "$amplitude")).toTypedArray())
    }
    private fun combinations(inputs: Map<String, List<String>>): List<Map<String, String>> =
        inputs.entries.fold(listOf(emptyMap())) { acc, (key, values) -> acc.flatMap { m -> values.map { m + (key to it) } } }

    /** The screens' routes, and the stored values worth enumerating on each: those their conditions read. */
    private val bool = listOf("false", "true")
    private val screens: List<Pair<String, Map<String, List<String>>>> = listOf(
        "settings/keyboard/input-feedback" to mapOf("input_feedback__audio_enabled" to bool, "input_feedback__haptic_enabled" to bool,
            "input_feedback__haptic_vibration_mode" to listOf("USE_VIBRATOR_DIRECTLY", "USE_HAPTIC_FEEDBACK_INTERFACE")),
        "settings/smartbar" to mapOf("smartbar__enabled" to bool, "smartbar__layout" to listOf("SUGGESTIONS_ONLY", "ACTIONS_ONLY",
            "SUGGESTIONS_ACTIONS_SHARED", "SUGGESTIONS_ACTIONS_EXTENDED")),
        "settings/gestures" to mapOf("glide__enabled" to bool, "glide__show_trail" to bool, "glide__show_preview" to bool),
        "settings/clipboard" to listOf("use_internal_clipboard", "suggestion_enabled", "history_enabled", "history_auto_clean_old_enabled",
            "history_auto_clean_sensitive_enabled", "history_size_limit_enabled").associate { "clipboard__$it" to bool },
        "settings/media" to mapOf("emoji__history_enabled" to bool, "emoji__suggestion_enabled" to bool),
    )
    private fun rows(s: JsonObject) = nodes(s).filter { it.int("id") in 1000 until 2000 }
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test fun everyRowVisibilityEnableStateAndRoleMatchesFrozenCompose() {
        val tape = GoldenTape("settings-group-one-rows")
        for ((route, inputs) in screens) for (vibrator in listOf(false to false, true to false, true to true)) {
            for (combo in combinations(inputs)) {
                val p = defaults() + combo
                KeyboardRenderer(emptyArray()).use { n ->
                    prepare(n, p, vibrator.first, vibrator.second)
                    val s = state(n, SettingsUiOp.NAVIGATE, route)
                    assertEquals(route, s.text("route"))
                    val rows = rows(s)
                    tape.answer("rows", rows.map { it.int("id") })
                    for (node in rows) {
                        val i = node.int("id") - 1000
                        // The fixed row is a Preference without onClick. Its condition only fades it:
                        // Material's ListItem node carries no disabled state, so Compose reported it enabled.
                        tape.answer("enabled", node.bool("enabled"))
                        val role = node.text("role")
                        tape.answer("role", role)
                        // A disabled row, and the fixed row (text, with no onClick), offer nothing.
                        if (!node.bool("enabled") || role == "text")
                            assertTrue(node.getValue("actions").jsonArray.isEmpty(), "inert row $i offers an action")
                        if (role == "toggle") tape.answer("checked", node.bool("checked"))
                        else assertEquals(JsonNull, node.getValue("checked"), "row $i has toggle semantics")
                    }
                    tape.answer("switches", nodes(s).filter { it.int("id") in 2000 until 3000 }.map { it.int("id") - 2000 })
                }
            }
        }
        tape.finish()
    }

    /** One random dialog transaction on row [i], read off Rust's dialog: a list, a slider or a confirmation. */
    private fun dialog(n: KeyboardRenderer, i: Int, random: Random, tape: GoldenTape) {
        var reply = state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())
        assertTrue(reply.bool("popup"))
        val opened = nodes(reply)
        val radios = opened.count { it.text("role") == "radio" }
        val sliders = opened.filter { it.text("role") == "slider" }.sortedBy { it.int("id") }
        val kind = if (radios > 0) "choice" else if (sliders.isNotEmpty()) "slider" else "confirm"
        tape.answer("kind", kind)
        if (kind == "confirm") {
            assertTrue(opened.none { it.int("id") == 5 }, "the reset confirmation has no neutral button")
            val confirm = random.nextBoolean()
            reply = state(n, SettingsUiOp.ACTIVATE, if (confirm) "7" else "6")
            assertFalse(reply.bool("popup"))
            tape.answer("effects", effects(reply))
            return
        }
        val reset = random.nextInt(5) == 0
        val cancel = random.nextInt(4) == 0
        val switch = opened.firstOrNull { it.int("id") == 8 }
        tape.answer("switch", switch?.bool("checked"))
        if (kind == "choice") {
            tape.answer("choices", radios)
            if (switch?.bool("checked") == false) state(n, SettingsUiOp.ACTIVATE, "8")
            val at = random.nextInt(radios)
            reply = state(n, SettingsUiOp.ACTIVATE, (3000 + at).toString())
            assertEquals(radios, nodes(reply).count { it.text("role") == "radio" })
            if (switch != null && random.nextInt(3) == 0) state(n, SettingsUiOp.ACTIVATE, "8")
        } else {
            for ((slot, slider) in sliders.withIndex()) {
                val (min, max) = slider.getValue("range").jsonArray.map { it.jsonPrimitive.float }.take(2)
                tape.answer("range", listOf(min, max))
                val input = min - 10f + random.nextFloat() * (max - min + 20f)
                // onValueChangeFinished: JetPref previewed with the other haptic setting's stored value.
                tape.answer("moved", effects(state(n, SettingsUiOp.SLIDER, (4000 + slot).toString(), input.toString())))
            }
        }
        reply = state(n, SettingsUiOp.ACTIVATE, if (reset) "5" else if (cancel) "6" else "7")
        assertFalse(reply.bool("popup"))
        val effects = effects(reply)
        // A slider sets only settings whose bounds SettingsDefaultsMatchTest checks.
        if (kind == "slider") for (e in effects) if (e[0] == "write") assertTrue(e[1] in sliderKeys, "a slider writes ${e[1]}")
        tape.answer("effects", effects)
    }

    @Test fun togglesListsSlidersConfirmationsAndPreviewsMatchOriginalTransactions() {
        val random = Random(20261114)
        val tape = GoldenTape("settings-group-one-transactions")
        for ((route, _) in screens) KeyboardRenderer(emptyArray()).use { n ->
            prepare(n, defaults())
            var s = state(n, SettingsUiOp.NAVIGATE, route)
            val touched = mutableSetOf<Int>()
            repeat(400) {
                // Every row Rust offers a click on: a toggle, or a row that opens a dialog.
                val offered = rows(s).filter { it.bool("enabled") && it.text("role") in listOf("toggle", "button") }.map { it.int("id") - 1000 }
                tape.answer("offered", offered)
                val i = offered.random(random)
                touched += i
                if (rows(s).first { it.int("id") == 1000 + i }.text("role") == "toggle") {
                    tape.answer("toggle", effects(state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())))
                } else dialog(n, i, random, tape)
                s = state(n)
            }
            // Every row that does something; the tape holds the rows the frozen screens had.
            tape.answer("touched", touched.sorted())
        }
        tape.finish()
    }

    @Test fun pluralRequestsCoverEveryPluralSliderRangeAndTheTimeDial() {
        KeyboardRenderer(emptyArray()).use { n ->
            val requests = n.settings(SettingsUiOp.PLURALS)[2].split("\n")
            assertEquals(requests.size, requests.toSet().size, "a plural is requested twice")
            GoldenTape.check("settings-plurals") { it.answer("plurals", requests.sorted()) }
        }
    }

    @Test fun nativeRoutesAreEveryDrawnScreenAndAnUnknownRouteOpensTheNotFoundPage() {
        KeyboardRenderer(emptyArray()).use { n ->
            // Every screen Rust draws, then its not-found page; the tape holds the routes the frozen app had.
            val native = nativeRoutes
            assertEquals("settings/not-found", native.last())
            GoldenTape.check("settings-routes") { it.answer("routes", native) }
            prepare(n, defaults())
            // A route Rust does not draw opens Rust's own not-found page, with no effect: there is no Compose to go to.
            val unknown = state(n, SettingsUiOp.NAVIGATE, "settings/not-a-screen")
            assertEquals("settings/not-found", unknown.getValue("route").jsonPrimitive.content)
            assertEquals(emptyList(), effects(unknown))
            assertEquals("settings/home", state(n, SettingsUiOp.BACK, "3", "0").getValue("route").jsonPrimitive.content)
            // Editing an extension, Compose's until compose-removal step 10, is drawn natively.
            val edit = state(n, SettingsUiOp.NAVIGATE, "ext/edit/my.themes")
            assertEquals("ext/edit/my.themes", edit.getValue("route").jsonPrimitive.content)
        }
    }

    @Test fun deepStacksScrollsAndDialogDraftsSurviveRecreation() {
        KeyboardRenderer(emptyArray()).use { n ->
            val p = defaults()
            val small = arrayOf("480", "640", "1", "1", "4294967295", "4278190080", "4283782485", "4281558681", "4291611852", "4293848814", "true", "true")
            prepare(n, p)
            n.settings(SettingsUiOp.CONFIG, small)
            state(n, SettingsUiOp.NAVIGATE, "settings/keyboard"); state(n, SettingsUiOp.SCROLL, "0.5")
            state(n, SettingsUiOp.NAVIGATE, "settings/keyboard/input-feedback"); state(n, SettingsUiOp.SCROLL, "0.05")
            // The audio volume slider, Input feedback's third row: the write below names it.
            val slider = 2
            state(n, SettingsUiOp.ACTIVATE, (1000 + slider).toString()); state(n, SettingsUiOp.SLIDER, "4000", "77")
            val saved = n.settings(SettingsUiOp.SAVE).drop(3).toTypedArray()
            assertEquals("settings/home|settings/keyboard|settings/keyboard/input-feedback", saved[1])
            assertEquals(3, saved[2].split("|").size)
            assertTrue(saved[2].split("|").drop(1).all { it.toFloat() > 0f }, "each entry keeps its own scroll")
            KeyboardRenderer(emptyArray()).use { recreated ->
                // The same window: a scroll is kept only where the content still reaches it.
                prepare(recreated, p); recreated.settings(SettingsUiOp.CONFIG, small)
                state(recreated, SettingsUiOp.RESTORE, *saved)
                assertContentEquals(saved, recreated.settings(SettingsUiOp.SAVE).drop(3).toTypedArray())
                assertEquals(listOf(listOf("write", "input_feedback__audio_volume", "77")), effects(state(recreated, SettingsUiOp.ACTIVATE, "7")))
                state(recreated, SettingsUiOp.BACK, "3", "0")
                assertEquals("settings/keyboard", state(recreated).getValue("route").jsonPrimitive.content)
            }
            // A stack Rust cannot draw, or scrolls that do not match it, restores to home.
            for (bad in listOf(saved.copyOf().apply { this[1] = "settings/home|ext/edit/my.themes" },
                saved.copyOf().apply { this[2] = "0" })) KeyboardRenderer(emptyArray()).use { r ->
                prepare(r, p); state(r, SettingsUiOp.RESTORE, *bad)
                assertEquals("settings/home", state(r).getValue("route").jsonPrimitive.content)
            }
        }
    }
}
