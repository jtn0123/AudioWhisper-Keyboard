package com.jtn0123.audiowhisper.settingsui

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import com.jtn0123.audiowhisper.rust.SettingsRules
import dev.patrickgold.florisboard.app.FlorisPreferenceModelImpl
import dev.patrickgold.florisboard.app.sliderKeys
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import kotlinx.serialization.json.*
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.*

/**
 * The five group 1 screens Rust draws, driven by Rust's own nodes (the rows, their roles, what each dialog holds),
 * against [ReferenceGroupOneScreens]; every answer is recorded on a golden tape.
 */
class SettingsGroupOneMatchTest {
    private val ref = ReferenceGroupOneScreens
    private fun <T : Any> raw(p: PreferenceData<T>) = p.serializer.serialize(p.default).orEmpty()
    private fun defaults() = FlorisPreferenceModelImpl().declaredPreferenceEntries.values.associate { it.key to raw(it) }
    /** A slider's minimum, maximum and step, as the catalogue states them. */
    private fun bounds(key: String) =
        listOf(SettingsRules.minimum(key), SettingsRules.maximum(key), SettingsRules.step(key)).map { it.toFloat() }
    private fun state(n: KeyboardRenderer, op: SettingsUiOp = SettingsUiOp.SAVE, vararg input: String) = Json.parseToJsonElement(n.settings(op, arrayOf(*input))[0]).jsonObject
    private fun nodes(s: JsonObject) = s.getValue("nodes").jsonArray.map { it.jsonObject }
    private fun effects(s: JsonObject) = s.getValue("effects").jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.content } }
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

    @Test fun referenceKeysAreDeclaredPreferencesAndBoundsAreFrozen() {
        val declared = defaults().keys
        for (screen in ref.screens) for (row in screen.rows) {
            if (row.kind in listOf("heading", "fixed", "confirm")) continue
            for (key in listOf(row.key, row.switch, row.second).filter { it.isNotEmpty() }) assertTrue(key in declared, key)
            if (row.kind == "slider") assertTrue(row.key in sliderKeys, row.key)
        }
    }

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
        assertEquals(ref.screens.map { it.route to it.inputs }, screens)
        val tape = GoldenTape.ofReference("settings-group-one-rows")
        for ((screen, entry) in ref.screens.zip(screens)) for (vibrator in listOf(false to false, true to false, true to true)) {
            val (route, inputs) = entry
            for (combo in combinations(inputs)) {
                val p = defaults() + combo
                val facts = ReferenceGroupOneScreens.Facts(p, vibrator.first, vibrator.second)
                KeyboardRenderer(emptyArray()).use { n ->
                    prepare(n, p, vibrator.first, vibrator.second)
                    val s = state(n, SettingsUiOp.NAVIGATE, route)
                    assertEquals(route, s.text("route"))
                    val rows = rows(s)
                    val label = "$route $combo $vibrator"
                    val visible = screen.rows.indices.filter { screen.rows[it].visible(facts) }.map { 1000 + it }
                    assertEquals(visible, rows.map { it.int("id") }, label)
                    tape.answer("rows", visible)
                    for (node in rows) {
                        val i = node.int("id") - 1000
                        val row = screen.rows[i]
                        // The fixed row is a Preference without onClick. Its condition only fades it:
                        // Material's ListItem node carries no disabled state, so Compose reports it enabled.
                        assertEquals(row.enabled(facts) || row.kind == "fixed", node.bool("enabled"), "enabled row $i $label")
                        tape.answer("enabled", row.enabled(facts) || row.kind == "fixed")
                        val role = when (row.kind) { "toggle" -> "toggle"; "heading" -> "heading"; "fixed" -> "text"; else -> "button" }
                        assertEquals(role, node.text("role"), "role row $i $label")
                        tape.answer("role", role)
                        // A disabled row, and the fixed row (text, with no onClick), offer nothing.
                        if (!row.enabled(facts) || !node.bool("enabled") || role == "text")
                            assertTrue(node.getValue("actions").jsonArray.isEmpty(), "inert row $i offers an action")
                        if (role == "toggle") {
                            assertEquals(p.getValue(row.key).toBoolean(), node.bool("checked"))
                            tape.answer("checked", p.getValue(row.key).toBoolean())
                        } else assertEquals(JsonNull, node.getValue("checked"), "row $i has toggle semantics")
                    }
                    val switches = nodes(s).filter { it.int("id") in 2000 until 3000 }.map { it.int("id") - 2000 }
                    val linked = screen.rows.indices.filter { screen.rows[it].switch.isNotEmpty() && screen.rows[it].visible(facts) }
                    assertEquals(linked, switches)
                    tape.answer("switches", linked)
                }
            }
        }
        tape.finish()
    }

    /** One random dialog transaction on row [i], read off Rust's dialog: a list, a slider or a confirmation. */
    private fun dialog(n: KeyboardRenderer, i: Int, row: ReferenceGroupOneScreens.Row, p: MutableMap<String, String>,
                       defaults: Map<String, String>, random: Random, tape: GoldenTape) {
        var reply = state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())
        assertTrue(reply.bool("popup"))
        val opened = nodes(reply)
        val radios = opened.count { it.text("role") == "radio" }
        val sliders = opened.filter { it.text("role") == "slider" }.sortedBy { it.int("id") }
        val kind = if (radios > 0) "choice" else if (sliders.isNotEmpty()) "slider" else "confirm"
        assertEquals(row.kind, kind)
        tape.answer("kind", row.kind)
        val expected = mutableListOf<List<String>>()
        if (kind == "confirm") {
            assertTrue(opened.none { it.int("id") == 5 }, "the reset confirmation has no neutral button")
            val confirm = random.nextBoolean()
            reply = state(n, SettingsUiOp.ACTIVATE, if (confirm) "7" else "6")
            if (confirm) expected += listOf("deleteEmojiHistory", row.confirm)
            assertFalse(reply.bool("popup"))
            assertEquals(expected, effects(reply), "confirm row $i")
            tape.answer("effects", expected)
            return
        }
        val reset = random.nextInt(5) == 0
        val cancel = random.nextInt(4) == 0
        val keys = listOf(row.key, if (row.kind == "choice") row.switch else row.second).filter { it.isNotEmpty() }
        var choice = ""
        val switch = opened.firstOrNull { it.int("id") == 8 }
        assertEquals(row.switch.isNotEmpty(), switch != null)
        var switchValue = switch?.bool("checked") ?: true
        assertEquals(row.switch.isEmpty() || p.getValue(row.switch).toBoolean(), switchValue)
        tape.answer("switch", if (row.switch.isEmpty()) null else p.getValue(row.switch).toBoolean())
        val sliderValues = mutableMapOf<String, String>()
        if (kind == "choice") {
            assertEquals(row.choices.size, radios)
            tape.answer("choices", row.choices.size)
            if (!switchValue) { state(n, SettingsUiOp.ACTIVATE, "8"); switchValue = true }
            val at = random.nextInt(radios)
            reply = state(n, SettingsUiOp.ACTIVATE, (3000 + at).toString()); choice = row.choices[at]
            assertEquals(radios, nodes(reply).count { it.text("role") == "radio" })
            if (switch != null && random.nextInt(3) == 0) { state(n, SettingsUiOp.ACTIVATE, "8"); switchValue = !switchValue }
        } else {
            assertEquals(keys.size, sliders.size)
            for ((slot, key) in keys.withIndex()) {
                val (min, max, step) = bounds(key)
                val range = sliders[slot].getValue("range").jsonArray.map { it.jsonPrimitive.float }.take(2)
                assertEquals(listOf(min, max), range)
                tape.answer("range", listOf(min, max))
                val input = min - 10f + random.nextFloat() * (max - min + 20f)
                val value = (min + ((input.coerceIn(min, max) - min) / step).roundToInt() * step).coerceIn(min, max).toInt().toString()
                val moved = effects(state(n, SettingsUiOp.SLIDER, (4000 + slot).toString(), input.toString()))
                sliderValues[key] = value
                // onValueChangeFinished: JetPref previews with the other haptic setting's stored value.
                val preview = if (!row.preview) emptyList() else listOf(listOf("vibrate",
                    if (key == "input_feedback__haptic_vibration_duration") value else p.getValue("input_feedback__haptic_vibration_duration"),
                    if (key == "input_feedback__haptic_vibration_strength") value else p.getValue("input_feedback__haptic_vibration_strength")))
                assertEquals(preview, moved, "slider preview row $i")
                tape.answer("moved", preview)
            }
        }
        if (reset) {
            reply = state(n, SettingsUiOp.ACTIVATE, "5")
            for (key in keys) { p[key] = defaults.getValue(key); expected += listOf("reset", key) }
        } else {
            if (!cancel) for (key in keys) {
                val value = if (row.kind == "choice") { if (key == row.key) choice else switchValue.toString() } else sliderValues.getValue(key)
                p[key] = value; expected += listOf("write", key, value)
            }
            reply = state(n, SettingsUiOp.ACTIVATE, if (cancel) "6" else "7")
        }
        assertFalse(reply.bool("popup"))
        assertEquals(expected, effects(reply), "transaction row $i")
        tape.answer("effects", expected)
    }

    @Test fun togglesListsSlidersConfirmationsAndPreviewsMatchOriginalTransactions() {
        val random = Random(20261114)
        val tape = GoldenTape.ofReference("settings-group-one-transactions")
        for ((screen, route) in ref.screens.zip(screens.map { it.first })) KeyboardRenderer(emptyArray()).use { n ->
            val defaults = defaults()
            val p = defaults.toMutableMap()
            prepare(n, p)
            var s = state(n, SettingsUiOp.NAVIGATE, route)
            val touched = mutableSetOf<Int>()
            repeat(400) {
                val facts = ReferenceGroupOneScreens.Facts(p, vibrator = true, amplitude = true)
                // Every row Rust offers a click on: a toggle, or a row that opens a dialog.
                val offered = rows(s).filter { it.bool("enabled") && it.text("role") in listOf("toggle", "button") }.map { it.int("id") - 1000 }
                assertEquals(screen.rows.indices.filter {
                    screen.rows[it].visible(facts) && screen.rows[it].enabled(facts) && screen.rows[it].kind !in listOf("heading", "fixed")
                }, offered)
                tape.answer("offered", offered)
                val i = offered.random(random)
                val row = screen.rows[i]
                touched += i
                if (rows(s).first { it.int("id") == 1000 + i }.text("role") == "toggle") {
                    assertEquals("toggle", row.kind)
                    p[row.key] = (!p.getValue(row.key).toBoolean()).toString()
                    val written = listOf(listOf("write", row.key, p.getValue(row.key)))
                    assertEquals(written, effects(state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())))
                    tape.answer("toggle", written)
                } else dialog(n, i, row, p, defaults, random, tape)
                s = state(n)
            }
            val actionable = screen.rows.indices.filter { screen.rows[it].kind !in listOf("heading", "fixed") }
            assertEquals(actionable.toSet(), touched, "$route rows never exercised")
            tape.answer("touched", actionable)
        }
        tape.finish()
    }

    @Test fun pluralRequestsCoverEveryPluralSliderRangeAndTheTimeDial() {
        KeyboardRenderer(emptyArray()).use { n ->
            val requests = n.settings(SettingsUiOp.PLURALS)[2].split("\n").toSet()
            val expected = ref.plurals.map { (key, plural) ->
                val (min, max) = bounds(key).map { it.toInt() }
                "$plural|$min|$max"
            }.toSet() + ReferenceOtherThemeScreens.dialPlurals
            assertEquals(expected, requests)
            GoldenTape.ofReference("settings-plurals").apply { answer("plurals", expected.sorted()); finish() }
        }
    }

    @Test fun nativeRoutesAreEveryDrawnScreenAndAnUnknownRouteOpensTheNotFoundPage() {
        KeyboardRenderer(emptyArray()).use { n ->
            val native = listOf("settings/home", "settings/keyboard") + ref.screens.map { it.route } +
                ReferenceGroupTwoScreens.screens.map { it.route } + "settings/about/third-party-licenses" + "settings/about/project-license" +
                ReferenceOtherThemeScreens.screens.map { it.route } + "settings/other/backup" + "settings/other/restore" +
                languageRoutes + wordRoutes + themeRoutes + "setup" + themeEditorRoutes + extensionRoutes + "settings/not-found"
            assertEquals(native, n.settings(SettingsUiOp.ROUTES)[2].split("\n"))
            GoldenTape.ofReference("settings-routes").apply { answer("routes", native); finish() }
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
            assertEquals(ref.inputFeedback.rows.indexOfFirst { it.key == "input_feedback__audio_volume" }, slider)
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
