package com.jtn0123.audiowhisper.settingsui

import com.jtn0123.audiowhisper.dictation.ModelState
import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import com.jtn0123.audiowhisper.rust.SettingsUiTextEffect
import com.jtn0123.audiowhisper.rust.SettingsUiWordEffect
import dev.patrickgold.florisboard.app.FlorisPreferenceModelImpl
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import kotlinx.serialization.json.*
import java.io.File
import kotlin.random.Random
import kotlin.test.*

/**
 * The group 2 screens Rust draws, with the real strings, driven by Rust's own nodes (the rows, their roles, what a
 * click opens), against [ReferenceGroupTwoScreens]; every answer is recorded on a golden tape.
 */
class SettingsGroupTwoMatchTest {
    private val ref = ReferenceGroupTwoScreens
    /** A real font: the card's hyperlink is as wide as its text, and no width is no node. */
    private val font = java.io.File("../fastlane/staging/fonts/Roboto-Light.ttf").absolutePath
    /** Rows with no click of their own: a card's link is a separate node. */
    private val passive = listOf("heading", "info", "header", "card", "status", "note")
    /** Rows nothing on them acts on. */
    private val inert = passive - "card"
    private fun <T : Any> raw(p: PreferenceData<T>) = p.serializer.serialize(p.default).orEmpty()
    private fun defaults() = FlorisPreferenceModelImpl().declaredPreferenceEntries.values.associate { it.key to raw(it) }
    private fun state(n: KeyboardRenderer, op: SettingsUiOp = SettingsUiOp.SAVE, vararg input: String) = Json.parseToJsonElement(n.settings(op, arrayOf(*input))[0]).jsonObject
    private fun nodes(s: JsonObject) = s.getValue("nodes").jsonArray.map { it.jsonObject }
    private fun effects(s: JsonObject) = s.getValue("effects").jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.content } }
    private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
    private fun JsonObject.bool(key: String) = getValue(key).jsonPrimitive.boolean
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun route(n: KeyboardRenderer) = state(n).text("route")
    private fun rows(s: JsonObject) = nodes(s).filter { it.int("id") in 1000 until 2000 }
    /** The rows whose card hyperlink is its own node. */
    private fun links(s: JsonObject) = nodes(s).filter { it.int("id") in 6000 until 7000 && it.text("role") == "link" }.map { it.int("id") - 6000 }
    private val bool = listOf("false", "true")
    /** The screens' routes, and the stored values worth enumerating on each: those their conditions read. */
    private val screens: List<Pair<String, Map<String, List<String>>>> = listOf(
        "settings/typing" to mapOf("suggestion__enabled" to bool, "correction__auto_space_punctuation" to bool),
        "settings/dictionary" to mapOf("suggestion__enable_system_user_dictionary" to bool, "suggestion__enable_floris_user_dictionary" to bool),
        "settings/other/physical-keyboard" to emptyMap(),
        "settings/about" to emptyMap(),
        "settings/dictation" to emptyMap(),
    )
    /** The rows with a summary: About's version and project licence, Dictation's two model states. */
    private val summarised = mapOf("settings/about" to listOf(1, 5), "settings/dictation" to listOf(1, 2))

    /** The app's English strings, read from the resource files the APK is built from. */
    private val strings: Map<String, String> by lazy {
        val pattern = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        listOf("strings.xml", "strings_dont_translate.xml").flatMap { name ->
            pattern.findAll(File("src/main/res/values/$name").readText()).map { it.groupValues[1] to it.groupValues[2] }
        }.toMap()
    }
    private fun s(key: String) = strings[key] ?: key
    private fun facts(f: ReferenceGroupTwoScreens.Facts) = SettingsFacts.factPairs(f.versionName, f.versionCode, f.packageName,
        f.keyboardAttached, f.spellEnabled, f.spellId) { f.spellLabel } + SettingsFacts.modelPairs(f.speech, f.voice, f.checked)
    /** RustSettingsView.configure's packets: strings, preferences, a window tall enough for every row, facts. */
    private fun prepare(n: KeyboardRenderer, f: ReferenceGroupTwoScreens.Facts) {
        n.settings(SettingsUiOp.RESOURCES, n.settings(SettingsUiOp.STRING_KEYS)[2].split("\n").filter { it in strings }.flatMap { listOf(it, strings.getValue(it)) }.toTypedArray())
        n.settings(SettingsUiOp.PREFERENCES, f.p.flatMap { listOf(it.key, it.value) }.toTypedArray())
        val colors = listOf("4294967295", "4278190080", "4283782485", "4281558681", "4291611852", "4293848814")
        n.settings(SettingsUiOp.CONFIG, (listOf("1080", "8192", "1", "1") + colors + listOf("true", "true") + colors +
            (0..32).map { it.toFloat().toString() } + listOf("0", "4294967295", "true", "true")).toTypedArray())
        n.settings(SettingsUiOp.FACTS, facts(f))
    }
    private fun combinations(inputs: Map<String, List<String>>): List<Map<String, String>> =
        inputs.entries.fold(listOf(emptyMap())) { acc, (key, values) -> acc.flatMap { m -> values.map { m + (key to it) } } }
    /** Every fact combination a screen reads, with each of its preference combinations. */
    private fun cases(route: String, inputs: Map<String, List<String>>): List<ReferenceGroupTwoScreens.Facts> {
        val spell = if (route == screens[0].first) ref.spellStates else listOf(Triple("1", null, null))
        val keyboard = if (route == screens[2].first) listOf(false, true) else listOf(false)
        val models = if (route == screens[4].first) ref.modelStates.flatMap { a -> ref.modelStates.flatMap { b ->
            listOf(false, true).map { Triple(a, b, it) } } } else listOf(Triple(ModelState.Ready, ModelState.Ready, true))
        return combinations(inputs).flatMap { combo -> spell.flatMap { (e, id, label) -> keyboard.flatMap { k ->
            models.map { (speech, voice, checked) ->
                ReferenceGroupTwoScreens.Facts(defaults() + combo, k, e, id, label, speech = speech, voice = voice, checked = checked)
            }
        } } }
    }
    private fun role(kind: String) = when (kind) {
        "toggle" -> "toggle"; "heading" -> "heading"; "info", "header", "card", "status", "note" -> "text"; "spell" -> "card"
        "field" -> "edit"; else -> "button"
    }

    @Test fun everyRowVisibilityEnableStateRoleAndTextMatchesFrozenCompose() {
        assertEquals(ref.screens.map { it.route to it.inputs }, screens)
        assertEquals(listOf(ref.typing, ref.physicalKeyboard, ref.dictation), listOf(0, 2, 4).map { ref.screens[it] })
        val tape = GoldenTape.ofReference("settings-group-two-rows")
        for ((screen, entry) in ref.screens.zip(screens)) for (f in cases(entry.first, entry.second)) KeyboardRenderer(arrayOf(font)).use { n ->
            val (route, inputs) = entry
            prepare(n, f)
            val s = state(n, SettingsUiOp.NAVIGATE, route)
            val label = "$route ${f.p.filterKeys { it in inputs }} ${f.spellEnabled} ${f.spellId} ${f.spellLabel} ${f.keyboardAttached}"
            assertEquals(route, s.text("route"), label)
            val all = nodes(s)
            val rows = rows(s)
            val visible = screen.rows.indices.filter { screen.rows[it].visible(f) }.map { 1000 + it }
            assertEquals(visible, rows.map { it.int("id") }, label)
            tape.answer("rows", visible)
            assertEquals(summarised[route].orEmpty(), screen.rows.indices.filter { ref.summary(screen.rows[it].key, f, ::s) != null })
            for (node in rows) {
                val i = node.int("id") - 1000
                val row = screen.rows[i]
                assertEquals(row.enabled(f), node.bool("enabled"), "enabled row $i $label")
                tape.answer("enabled", row.enabled(f))
                assertEquals(role(row.kind), node.text("role"), "role row $i $label")
                tape.answer("role", role(row.kind))
                val clickable = row.kind !in passive
                assertEquals(clickable && row.enabled(f), 1 in node.getValue("actions").jsonArray.map { it.jsonPrimitive.int }, "click row $i $label")
                tape.answer("click", clickable && row.enabled(f))
                if (row.kind == "toggle") {
                    assertEquals(f.p.getValue(row.key).toBoolean(), node.bool("checked"))
                    tape.answer("checked", f.p.getValue(row.key).toBoolean())
                }
                if (row.kind == "spell") {
                    val (_, text, secondary) = ref.spellCard(f, ::s)
                    assertEquals(text, node.text("label"), label); assertEquals(secondary, node.text("state"), label)
                    tape.answer("card", listOf(text, secondary))
                }
                if (i in summarised[route].orEmpty()) {
                    val summary = ref.summary(row.key, f, ::s)
                    assertEquals(summary, node.text("state"), "summary row $i")
                    tape.answer("summary", summary)
                }
            }
            // The card's hyperlink and the header's image are their own nodes.
            val second = all.filter { it.int("id") in 6000 until 7000 }.associateBy { it.int("id") - 6000 }
            val expected = screen.rows.indices.filter { screen.rows[it].visible(f) && screen.rows[it].kind in listOf("card", "header") }
            assertEquals(expected, second.keys.sorted(), label)
            tape.answer("second", expected)
            for ((i, node) in second.toSortedMap()) {
                val shown = when (screen.rows[i].kind) {
                    "card" -> listOf("link", s("pref__correction__auto_space_punctuation__feedback_link"))
                    else -> listOf("image", s("about__app_icon__description"))
                }
                assertEquals(shown, listOf(node.text("role"), node.text(if (shown[0] == "link") "label" else "description")))
                tape.answer("shown", shown)
            }
            assertEquals(screen.preview, all.any { it.int("id") == 2 } && all.any { it.int("id") == 3 }, "preview field $label")
            tape.answer("preview", screen.preview)
        }
        tape.finish()
    }

    /** A list dialog Rust [opened]: pick an entry, then confirm, cancel or reset to the default. */
    private fun choice(n: KeyboardRenderer, opened: JsonObject, i: Int, row: ReferenceGroupTwoScreens.Row, p: MutableMap<String, String>,
                       random: Random, tape: GoldenTape) {
        val radios = nodes(opened).count { it.text("role") == "radio" }
        assertEquals(row.choices.size, radios)
        tape.answer("choices", row.choices.size)
        val at = random.nextInt(radios)
        assertEquals(radios, nodes(state(n, SettingsUiOp.ACTIVATE, (3000 + at).toString())).count { it.text("role") == "radio" })
        val (button, expected) = when (random.nextInt(4)) {
            0 -> "6" to emptyList()
            1 -> "5" to listOf(listOf("reset", row.key)).also { p[row.key] = defaults().getValue(row.key) }
            else -> "7" to listOf(listOf("write", row.key, row.choices[at])).also { p[row.key] = row.choices[at] }
        }
        val reply = state(n, SettingsUiOp.ACTIVATE, button)
        assertFalse(reply.bool("popup")); assertEquals(expected, effects(reply), "list row $i")
        tape.answer("effects", expected)
    }
    /** A confirmation Rust [opened]: confirm or cancel it. */
    private fun confirm(n: KeyboardRenderer, opened: JsonObject, i: Int, row: ReferenceGroupTwoScreens.Row, f: ReferenceGroupTwoScreens.Facts,
                        random: Random, tape: GoldenTape) {
        val dialog = nodes(opened).associateBy { it.int("id") }
        assertNull(dialog[5], "the confirmation has no neutral button")
        assertEquals(s("action__cancel"), dialog.getValue(6).text("label")); assertEquals(s("action__delete"), dialog.getValue(7).text("label"))
        val yes = random.nextBoolean()
        val reply = state(n, SettingsUiOp.ACTIVATE, if (yes) "7" else "6")
        assertFalse(reply.bool("popup"))
        val expected = if (yes) listOf(row.click(f, ::s)) else emptyList()
        assertEquals(expected, effects(reply), "confirm row $i")
        tape.answer("effects", expected)
    }
    /** The user dictionary whose words Rust asked for; it asks again only for another, as no report answers here. */
    private var wordsAskedFor: String? = null
    /** A route Rust [opened]: its plans, then back to [screen]. */
    private fun navigate(n: KeyboardRenderer, opened: JsonObject, row: ReferenceGroupTwoScreens.Row, screen: String, tape: GoldenTape) {
        val native = n.settings(SettingsUiOp.ROUTES)[2].split("\n")
        val route = opened.text("route")
        // Every row's route is drawn natively: no row reaches the not-found page.
        assertTrue(route in native, route)
        assertEquals(row.route, route)
        tape.answer("route", row.route)
        // The licences list asks Kotlin for the AboutLibraries resource as it opens, the project licence for its text
        // (each time while it has none, as no reply answers here), and a user dictionary for its words.
        val plans = when (route) {
            "settings/about/third-party-licenses" -> listOf(listOf("load", "libraries"))
            "settings/about/project-license" -> listOf(listOf(SettingsUiTextEffect.ASSET, "license/project_license.txt"))
            in wordRoutes -> route.substringAfterLast('/').let { d ->
                listOfNotNull(listOf(SettingsUiWordEffect.LOAD, d).takeIf { wordsAskedFor != d }).also { wordsAskedFor = d }
            }
            else -> emptyList()
        }
        assertEquals(plans, effects(opened))
        state(n, SettingsUiOp.BACK, "3", "0")
        assertEquals(screen, route(n))
    }

    @Test fun clicksConfirmationsLinksAndFactChangesMatchOriginalActions() {
        val random = Random(20261115)
        val tape = GoldenTape.ofReference("settings-group-two-actions")
        for ((screen, route) in ref.screens.zip(screens.map { it.first })) KeyboardRenderer(arrayOf(font)).use { n ->
            val p = defaults().toMutableMap()
            var (e, id, label) = ref.spellStates.random(random)
            var attached = random.nextBoolean()
            val f = { ReferenceGroupTwoScreens.Facts(p, attached, e, id, label) }
            prepare(n, f())
            state(n, SettingsUiOp.NAVIGATE, route)
            val touched = mutableSetOf<Int>()
            var owner = -1
            repeat(400) {
                // The device can change underneath: the system spell checker, a keyboard plugged in.
                if (random.nextInt(8) == 0) {
                    // Half the time the Floris spell checker, which enables the language list.
                    (if (random.nextBoolean()) ref.spellStates[ref.spellStates.size - 7] else ref.spellStates.random(random))
                        .let { e = it.first; id = it.second; label = it.third }
                    attached = random.nextBoolean()
                    n.settings(SettingsUiOp.FACTS, facts(f()))
                }
                // Every row Rust offers a click on, and every card whose hyperlink it draws.
                val s = state(n)
                val links = links(s)
                val offered = (rows(s).filter { it.bool("enabled") && 1 in it.getValue("actions").jsonArray.map { a -> a.jsonPrimitive.int } }
                    .map { it.int("id") - 1000 } + links).sorted()
                val expectedOffer = screen.rows.indices.filter { val r = screen.rows[it]; r.visible(f()) && r.enabled(f()) && r.kind !in inert }
                assertEquals(expectedOffer, offered)
                tape.answer("offered", expectedOffer)
                val i = offered.random(random)
                val row = screen.rows[i]
                touched += i
                val role = rows(s).first { it.int("id") == 1000 + i }.text("role")
                when {
                    role == "toggle" -> {
                        assertEquals("toggle", row.kind)
                        p[row.key] = (!p.getValue(row.key).toBoolean()).toString()
                        val written = listOf(listOf("write", row.key, p.getValue(row.key)))
                        assertEquals(written, effects(state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())))
                        tape.answer("toggle", written)
                    }
                    role == "edit" -> {
                        assertEquals("field", row.kind)
                        // The first activation hands the editor over and restarts the IME's input.
                        val opened = effects(state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString()))
                        assertEquals((if (owner != i) listOf(listOf("restartInput")) else emptyList()) + listOf(listOf("editor")), opened)
                        owner = i
                        val typed = listOf("a", "Kubernetes", "\n", "post gress -> Postgres", "é").random(random)
                        p[row.key] = p.getValue(row.key) + typed
                        val written = listOf(listOf("write", row.key, p.getValue(row.key)))
                        assertEquals(written, effects(state(n, SettingsUiOp.EDIT, "commit", typed, "1")))
                        tape.answer("edit", written)
                    }
                    i in links -> {
                        assertEquals("card", row.kind)
                        val clicked = listOf(row.click(f(), ::s))
                        assertEquals(clicked, effects(state(n, SettingsUiOp.ACTIVATE, (6000 + i).toString())), "link row $i")
                        tape.answer("link", clicked)
                    }
                    else -> {
                        val opened = state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())
                        when {
                            opened.bool("popup") && nodes(opened).any { it.text("role") == "radio" } -> {
                                assertEquals("choice", row.kind); tape.answer("kind", "choice"); choice(n, opened, i, row, p, random, tape)
                            }
                            opened.bool("popup") -> { assertEquals("confirm", row.kind); tape.answer("kind", "confirm"); confirm(n, opened, i, row, f(), random, tape) }
                            opened.text("route") != route -> { assertEquals("route", row.kind); navigate(n, opened, row, route, tape) }
                            else -> {
                                assertTrue(row.kind in listOf("effect", "spell"), "click row $i")
                                val clicked = listOf(row.click(f(), ::s))
                                assertEquals(clicked, effects(opened), "click row $i")
                                tape.answer("click", clicked)
                            }
                        }
                    }
                }
                assertEquals(route, route(n))
            }
            val actionable = screen.rows.indices.filter { screen.rows[it].kind !in inert && screen.rows[it].visible(
                ReferenceGroupTwoScreens.Facts(p + ("correction__auto_space_punctuation" to "true"), true, "1", null, null)) }
            assertEquals(actionable.toSet(), touched, "$route rows never exercised")
            tape.answer("touched", actionable)
        }
        tape.finish()
    }

    @Test fun factPairsLeaveNullSettingsOutAndParseThePackageAsComponentNameDoes() {
        val tape = GoldenTape.ofReference("settings-group-two-facts")
        for ((e, id, label) in ref.spellStates) {
            val f = ReferenceGroupTwoScreens.Facts(emptyMap(), true, e, id, label)
            val pairs = facts(f).toList().chunked(2).associate { it[0] to it[1] }
            assertEquals(e, pairs["spell_enabled"]); assertEquals(id, pairs["spell_id"])
            assertEquals(f.spellPackage, pairs["spell_package"]); assertEquals(label, pairs["spell_label"])
            tape.answer("package", f.spellPackage)
            assertEquals("true", pairs["physical_keyboard"]); assertEquals(f.packageName, pairs["package"])
        }
        tape.finish()
        assertEquals("a.b", SettingsFacts.spellPackage("a.b/.C")); assertEquals("null", SettingsFacts.spellPackage("/"))
    }

    @Test fun nativeRoutesAddGroupTwoAndKeepTheirScreensAcrossRecreation() {
        KeyboardRenderer(arrayOf(font)).use { n ->
            val native = n.settings(SettingsUiOp.ROUTES)[2].split("\n")
            // Other and Theme, then Back up and Restore, then the language, user dictionary and theme manager screens, setup,
            // the theme editor, the extension screens and the not-found page follow group two.
            assertEquals(listOf(2, 5), listOf(ReferenceOtherThemeScreens.screens.size, ref.screens.size))
            val group = native.dropLast(2 + 2 + languageRoutes.size + wordRoutes.size +
                themeRoutes.size + 1 + themeEditorRoutes.size + extensionRoutes.size + 1)
            val expected = ref.screens.map { it.route } + "settings/about/third-party-licenses" + "settings/about/project-license"
            assertEquals(expected, group.takeLast(5 + 2))
            GoldenTape.ofReference("settings-group-two-routes").apply { answer("routes", expected); finish() }
            val f = ReferenceGroupTwoScreens.Facts(defaults(), false, "1", null, null)
            prepare(n, f)
            state(n, SettingsUiOp.NAVIGATE, "settings/typing"); state(n, SettingsUiOp.NAVIGATE, "settings/dictionary")
            val saved = n.settings(SettingsUiOp.SAVE).drop(3).toTypedArray()
            assertEquals("settings/home|settings/typing|settings/dictionary", saved[1])
            KeyboardRenderer(arrayOf(font)).use { recreated ->
                prepare(recreated, f); state(recreated, SettingsUiOp.RESTORE, *saved)
                assertEquals("settings/dictionary", route(recreated))
            }
        }
    }
}
