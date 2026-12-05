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
 * click opens). Every answer is checked against a golden tape of what the frozen Compose screens answered
 * (docs/phase6-kotlin-references.md).
 */
class SettingsGroupTwoMatchTest {
    /** A real font: the card's hyperlink is as wide as its text, and no width is no node. */
    private val font = java.io.File("../fastlane/staging/fonts/Roboto-Light.ttf").absolutePath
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
    /** What the screens read: stored preferences, Settings.Secure, the package manager, the build. */
    private class Facts(
        val p: Map<String, String>,
        /** `LocalConfiguration.current.keyboard != KEYBOARD_NOKEYS`. */
        val keyboardAttached: Boolean,
        /** Settings.Secure `spell_checker_enabled` and `selected_spell_checker`; null when unset. */
        val spellEnabled: String?,
        val spellId: String?,
        /** `getApplicationLabel` of the spell checker's package; null when the lookup throws. */
        val spellLabel: String?,
        val packageName: String = "com.jtn0123.audiowhisper.keyboard",
        val versionName: String = "0.5.0-alpha01",
        val versionCode: Int = 101,
        /** ModelStatus's `speech` and `voice`, and `checked` once the SHA-256 check finished. */
        val speech: ModelState = ModelState.Ready,
        val voice: ModelState = ModelState.Ready,
        val checked: Boolean = true,
    )
    /** The (enabled, id, label) states the selector distinguishes, as Settings.Secure can hold them. */
    private val spellStates: List<Triple<String?, String?, String?>> = listOf(null, "0", "1").flatMap { enabled ->
        listOf(null, "com.jtn0123.audiowhisper.keyboard/dev.patrickgold.florisboard.FlorisSpellCheckerService",
            "com.google.android.inputmethod.latin/com.android.inputmethod.latin.spellcheck.AndroidSpellCheckerService",
            "no-slash", "trailing/").flatMap { id -> listOf(null, "Spell App").map { label -> Triple(enabled, id, label) } }
    }
    /** The model states Dictation tells apart. */
    private val modelStates = listOf(ModelState.Ready, ModelState.Missing(listOf("encoder.onnx")),
        ModelState.Damaged(listOf("encoder.onnx", "tokens.txt")))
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
    private fun facts(f: Facts) = SettingsFacts.factPairs(f.versionName, f.versionCode, f.packageName,
        f.keyboardAttached, f.spellEnabled, f.spellId) { f.spellLabel } + SettingsFacts.modelPairs(f.speech, f.voice, f.checked)
    /** RustSettingsView.configure's packets: strings, preferences, a window tall enough for every row, facts. */
    private fun prepare(n: KeyboardRenderer, f: Facts) {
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
    private fun cases(route: String, inputs: Map<String, List<String>>): List<Facts> {
        val spell = if (route == screens[0].first) spellStates else listOf(Triple("1", null, null))
        val keyboard = if (route == screens[2].first) listOf(false, true) else listOf(false)
        val models = if (route == screens[4].first) modelStates.flatMap { a -> modelStates.flatMap { b ->
            listOf(false, true).map { Triple(a, b, it) } } } else listOf(Triple(ModelState.Ready, ModelState.Ready, true))
        return combinations(inputs).flatMap { combo -> spell.flatMap { (e, id, label) -> keyboard.flatMap { k ->
            models.map { (speech, voice, checked) ->
                Facts(defaults() + combo, k, e, id, label, speech = speech, voice = voice, checked = checked)
            }
        } } }
    }
    @Test fun everyRowVisibilityEnableStateRoleAndTextMatchesFrozenCompose() {
        val tape = GoldenTape("settings-group-two-rows")
        for ((route, inputs) in screens) for (f in cases(route, inputs)) KeyboardRenderer(arrayOf(font)).use { n ->
            prepare(n, f)
            val s = state(n, SettingsUiOp.NAVIGATE, route)
            assertEquals(route, s.text("route"))
            val all = nodes(s)
            val rows = rows(s)
            tape.answer("rows", rows.map { it.int("id") })
            for (node in rows) {
                val i = node.int("id") - 1000
                tape.answer("enabled", node.bool("enabled"))
                val role = node.text("role")
                tape.answer("role", role)
                tape.answer("click", 1 in node.getValue("actions").jsonArray.map { it.jsonPrimitive.int })
                if (role == "toggle") tape.answer("checked", node.bool("checked"))
                // The spell checker selector's card: its text and secondary text.
                if (role == "card") tape.answer("card", listOf(node.text("label"), node.text("state")))
                if (i in summarised[route].orEmpty()) tape.answer("summary", node.text("state"))
            }
            // The card's hyperlink and the header's image are their own nodes.
            val second = all.filter { it.int("id") in 6000 until 7000 }.associateBy { it.int("id") - 6000 }
            tape.answer("second", second.keys.sorted())
            for (node in second.toSortedMap().values) {
                val role = node.text("role")
                tape.answer("shown", listOf(role, node.text(if (role == "link") "label" else "description")))
            }
            tape.answer("preview", all.any { it.int("id") == 2 } && all.any { it.int("id") == 3 })
        }
        tape.finish()
    }

    /** A list dialog Rust [opened]: pick an entry, then confirm, cancel or reset to the default. */
    private fun choice(n: KeyboardRenderer, opened: JsonObject, random: Random, tape: GoldenTape) {
        val radios = nodes(opened).count { it.text("role") == "radio" }
        tape.answer("choices", radios)
        val at = random.nextInt(radios)
        assertEquals(radios, nodes(state(n, SettingsUiOp.ACTIVATE, (3000 + at).toString())).count { it.text("role") == "radio" })
        val button = when (random.nextInt(4)) { 0 -> "6"; 1 -> "5"; else -> "7" }
        val reply = state(n, SettingsUiOp.ACTIVATE, button)
        assertFalse(reply.bool("popup"))
        tape.answer("effects", effects(reply))
    }
    /** A confirmation Rust [opened]: confirm or cancel it. */
    private fun confirm(n: KeyboardRenderer, opened: JsonObject, random: Random, tape: GoldenTape) {
        val dialog = nodes(opened).associateBy { it.int("id") }
        assertNull(dialog[5], "the confirmation has no neutral button")
        assertEquals(s("action__cancel"), dialog.getValue(6).text("label")); assertEquals(s("action__delete"), dialog.getValue(7).text("label"))
        val yes = random.nextBoolean()
        val reply = state(n, SettingsUiOp.ACTIVATE, if (yes) "7" else "6")
        assertFalse(reply.bool("popup"))
        tape.answer("effects", effects(reply))
    }
    /** The user dictionary whose words Rust asked for; it asks again only for another, as no report answers here. */
    private var wordsAskedFor: String? = null
    /** A route Rust [opened]: its plans, then back to [screen]. */
    private fun navigate(n: KeyboardRenderer, opened: JsonObject, screen: String, tape: GoldenTape) {
        val native = n.settings(SettingsUiOp.ROUTES)[2].split("\n")
        val route = opened.text("route")
        // Every row's route is drawn natively: no row reaches the not-found page.
        assertTrue(route in native, route)
        tape.answer("route", route)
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
        val tape = GoldenTape("settings-group-two-actions")
        for ((route, _) in screens) KeyboardRenderer(arrayOf(font)).use { n ->
            val p = defaults()
            var (e, id, label) = spellStates.random(random)
            var attached = random.nextBoolean()
            val f = { Facts(p, attached, e, id, label) }
            prepare(n, f())
            state(n, SettingsUiOp.NAVIGATE, route)
            val touched = mutableSetOf<Int>()
            var owner = -1
            repeat(400) {
                // The device can change underneath: the system spell checker, a keyboard plugged in.
                if (random.nextInt(8) == 0) {
                    // Half the time the Floris spell checker, which enables the language list.
                    (if (random.nextBoolean()) spellStates[spellStates.size - 7] else spellStates.random(random))
                        .let { e = it.first; id = it.second; label = it.third }
                    attached = random.nextBoolean()
                    n.settings(SettingsUiOp.FACTS, facts(f()))
                }
                // Every row Rust offers a click on, and every card whose hyperlink it draws.
                val s = state(n)
                val links = links(s)
                val offered = (rows(s).filter { it.bool("enabled") && 1 in it.getValue("actions").jsonArray.map { a -> a.jsonPrimitive.int } }
                    .map { it.int("id") - 1000 } + links).sorted()
                tape.answer("offered", offered)
                val i = offered.random(random)
                touched += i
                val role = rows(s).first { it.int("id") == 1000 + i }.text("role")
                when {
                    role == "toggle" -> tape.answer("toggle", effects(state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())))
                    role == "edit" -> {
                        // The first activation hands the editor over and restarts the IME's input.
                        val opened = effects(state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString()))
                        assertEquals((if (owner != i) listOf(listOf("restartInput")) else emptyList()) + listOf(listOf("editor")), opened)
                        owner = i
                        val typed = listOf("a", "Kubernetes", "\n", "post gress -> Postgres", "é").random(random)
                        tape.answer("edit", effects(state(n, SettingsUiOp.EDIT, "commit", typed, "1")))
                    }
                    i in links -> tape.answer("link", effects(state(n, SettingsUiOp.ACTIVATE, (6000 + i).toString())))
                    else -> {
                        val opened = state(n, SettingsUiOp.ACTIVATE, (1000 + i).toString())
                        when {
                            opened.bool("popup") && nodes(opened).any { it.text("role") == "radio" } -> {
                                tape.answer("kind", "choice"); choice(n, opened, random, tape)
                            }
                            opened.bool("popup") -> { tape.answer("kind", "confirm"); confirm(n, opened, random, tape) }
                            opened.text("route") != route -> navigate(n, opened, route, tape)
                            else -> tape.answer("click", effects(opened))
                        }
                    }
                }
                assertEquals(route, route(n))
            }
            // Every row that does something; the tape holds the rows the frozen screens had.
            tape.answer("touched", touched.sorted())
        }
        tape.finish()
    }

    @Test fun factPairsLeaveNullSettingsOutAndParseThePackageAsComponentNameDoes() {
        val tape = GoldenTape("settings-group-two-facts")
        for ((e, id, label) in spellStates) {
            val f = Facts(emptyMap(), true, e, id, label)
            val pairs = facts(f).toList().chunked(2).associate { it[0] to it[1] }
            assertEquals(e, pairs["spell_enabled"]); assertEquals(id, pairs["spell_id"])
            assertEquals(label, pairs["spell_label"])
            // The package ComponentName.unflattenFromString reads off the id, or "null".
            tape.answer("package", pairs["spell_package"])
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
            val group = native.dropLast(2 + 2 + languageRoutes.size + wordRoutes.size +
                themeRoutes.size + 1 + themeEditorRoutes.size + extensionRoutes.size + 1)
            val routes = group.takeLast(5 + 2)
            assertEquals(screens.map { it.first }, routes.take(5))
            GoldenTape.check("settings-group-two-routes") { it.answer("routes", routes) }
            val f = Facts(defaults(), false, "1", null, null)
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
