package com.jtn0123.audiowhisper.render

import com.jtn0123.audiowhisper.dictation.Dictation
import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.reader.ReadAloud
import com.jtn0123.audiowhisper.rust.InputProtocol
import com.jtn0123.audiowhisper.rust.KeyGraph
import com.jtn0123.audiowhisper.rust.RenderProtocol.*
import dev.patrickgold.florisboard.ime.core.Subtype
import dev.patrickgold.florisboard.ime.keyboard.KeyboardMode
import dev.patrickgold.florisboard.ime.smartbar.IncognitoDisplayMode
import dev.patrickgold.florisboard.ime.smartbar.SmartbarLayout
import dev.patrickgold.florisboard.ime.smartbar.quickaction.QuickAction
import dev.patrickgold.florisboard.ime.smartbar.quickaction.keyData
import dev.patrickgold.florisboard.ime.text.key.KeyCode
import dev.patrickgold.florisboard.ime.text.key.KeyType
import dev.patrickgold.florisboard.ime.text.keyboard.TextKeyData
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Seeded smartbars, each shown by the Rust plan through [SmartbarShown]: every action's code,
 * flags, icon token and label, and what the arrow toggles, checked against the golden tape of what
 * main's choices showed before they were deleted (docs/phase6-kotlin-references.md). What a key
 * action's key says (enabled, icon, label) comes from a computed Rust key graph, which the
 * overflow and editor panels ask about every action's key too ([ActionKeys]). Two labels were
 * fixed on purpose when the tape was written, each counted: an empty text shows "?" where main
 * showed "null", and a text starting with a surrogate pair shows the whole character where main
 * showed half of it. See docs/phase3-typing-fan-out.md and docs/phase3-key-graph.md.
 */
class SmartbarActionsMatchTest {
    /** What rendererSmartbar reads. [preview] folds the shared actions in the layout. */
    private data class SmartbarFacts(
        val layout: SmartbarLayout, val flip: Boolean, val shared: Boolean, val extended: Boolean,
        val incognitoMode: IncognitoDisplayMode, val incognito: Boolean, val dictation: Dictation.Status,
        val level: Float, val warming: Boolean, val reading: ReadAloud.Status, val preview: Boolean,
    ) {
        /** The config smartbarConfig packs for these facts, with three dynamic actions. */
        fun config(): FloatArray {
            fun bit(value: Boolean) = if (value) 1f else 0f
            return floatArrayOf(1f, layout.ordinal.toFloat(), bit(flip), bit(shared), bit(extended), 0f, 1f, 1f, 3f, 0f,
                2.75f, 132f, 0f, bit(preview), 1f, bit(dictation != Dictation.Status.IDLE), bit(reading == ReadAloud.Status.READING))
        }
    }

    private val seen = mutableMapOf<String, Int>()
    private val inputs = TraceInputs(Random(SEED + 1))
    /** A bundled preset's letters, which every computation of the facts completes on. */
    private val build = KeyGraphAssets.fixtures.presets.first().let { preset ->
        TraceBuild(
            KeyboardMode.CHARACTERS, false, false, preset.locale, preset.layouts, preset.popups, true, null, null, null,
        )
    }
    private val keyboard =
        RustKeyboard(KeyGraph.build(*keyGraphBuild(build.mode, build.numberRow, build.numberHints, build.files())),
            Subtype.DEFAULT)
    private fun saw(what: String) { seen[what] = (seen[what] ?: 0) + 1 }

    @Test fun theRustPlanShowsMainsSmartbar() {
        val random = Random(SEED)
        GoldenTape.check("smartbar-actions") { tape -> repeat(CASES) { check(random, tape) } }
        println("Smartbar actions: $CASES seeded smartbars identical but for the two label fixes; $seen")
        for (icon in TOGGLES.values + "stop" + "key") assertTrue((seen["icon $icon"] ?: 0) > 0, "never showed $icon")
        for (flag in FLAG_NAMES.values) assertTrue((seen["flag $flag"] ?: 0) > 0, "never set $flag")
        for (what in listOf("empty text", "surrogate pair", "blank text", "key label", "expanded", "toggles extended",
            "preview of shared actions", "panel disabled", "panel icon", "panel unlabeled")) {
            assertTrue((seen[what] ?: 0) > 0, "never saw $what")
        }
    }

    private fun check(random: Random, tape: GoldenTape) {
        val facts = facts(random)
        val actions = List(5 + random.nextInt(7)) { action(random) }
        val keyFacts = inputs.facts(build)
        keyboard.compute(keyFacts.row(), traceAnswer(build.locale))
        val shown = with(facts) {
            val bar = smartbarBar(incognitoMode, incognito, dictation, level, warming)
            SmartbarShown(config(), bar, actions, keyboard.graph)
        }
        val recorded = mutableListOf("bar ${shown.expanded} ${shown.togglesExtended}", shown.codes.joinToString(","))
        for (i in actions.indices) {
            val token = shown.drawn(i)
            saw("icon ${icon(facts, actions[i], token.toInt())}")
            val label = shown.label(i)
            sawLabel(actions[i], label)
            recorded += "$token $label"
        }
        tape.record(recorded)
        count(facts, shown, actions.size)
        panel(actions.filterNotNull(), tape)
    }

    /** The overflow and editor panels ask the graph about every action's key. */
    private fun panel(actions: List<QuickAction>, tape: GoldenTape) {
        val keys = ActionKeys(keyboard.graph, actions.map { it.keyData() })
        for (i in actions.indices) {
            tape.record(listOf("panel", "${keys.enabled(i)} ${keys.icon(i)}", "${keys.label(i)}"))
            saw("panel action")
            if (!keys.enabled(i)) saw("panel disabled")
            if (keys.icon(i) != 0) saw("panel icon")
            if (keys.label(i) == null) saw("panel unlabeled")
        }
    }

    /**
     * The icon [action] showed, by name: the toggle's own icon, the stop icon of the read-aloud key
     * while it reads, a key's icon, or none.
     */
    private fun icon(facts: SmartbarFacts, action: QuickAction?, token: Int): String = when {
        action == null -> TOGGLES.getValue(token)
        action.keyData().code == KeyCode.READ_ALOUD && facts.reading == ReadAloud.Status.READING -> "stop"
        token == 0 -> "none"
        else -> "key"
    }

    /** Counts what kind of label [action] showed, [label]: a key's, or a text's, the two fixes among them. */
    private fun sawLabel(action: QuickAction?, label: String) {
        if (action is QuickAction.InsertKey && label.isNotEmpty()) saw("key label")
        val text = (action as? QuickAction.InsertText)?.data ?: return
        when {
            text.isEmpty() -> saw("empty text")
            text.length > 1 && text[0].isHighSurrogate() && text[1].isLowSurrogate() -> saw("surrogate pair")
            label == "?" && text[0] != '?' -> saw("blank text")
        }
    }

    private fun count(facts: SmartbarFacts, shown: SmartbarShown, actions: Int) {
        if (shown.expanded) saw("expanded")
        if (shown.togglesExtended) saw("toggles extended")
        for (i in 0 until actions) {
            val flags = shown.codes[i * BAR_ACTION_STRIDE + BAR_FLAGS_OFFSET]
            for ((flag, name) in FLAG_NAMES) if (flags and flag != 0) saw("flag $name")
        }
        if (facts.level.isNaN()) saw("level NaN")
        if (facts.preview && facts.shared) saw("preview of shared actions")
    }

    private fun facts(random: Random) = SmartbarFacts(
        SmartbarLayout.entries.random(random), random.nextBoolean(), random.nextBoolean(), random.nextBoolean(),
        IncognitoDisplayMode.entries.random(random), random.nextBoolean(), Dictation.Status.entries.random(random),
        if (random.nextBoolean()) LEVELS.random(random) else random.nextFloat() * 1.4f - 0.2f,
        random.nextBoolean(), ReadAloud.Status.entries.random(random), random.nextInt(4) == 0,
    )

    private fun action(random: Random): QuickAction? = when (random.nextInt(5)) {
        0 -> null
        1 -> QuickAction.InsertText(TEXTS.random(random))
        else -> {
            val type = if (random.nextInt(3) == 0) KeyType.entries.random(random) else KeyType.CHARACTER
            val code = CODES.random(random)
            val label = if (random.nextBoolean()) "" else KEY_LABELS.random(random)
            QuickAction.InsertKey(TextKeyData(type, code, label))
        }
    }

    private companion object {
        const val SEED = 20261122L
        const val CASES = 20_000
        val CODES = listOf(KeyCode.VOICE_INPUT, KeyCode.READ_ALOUD, KeyCode.TOGGLE_ACTIONS_OVERFLOW, KeyCode.UNDO,
            KeyCode.REDO, KeyCode.SETTINGS, KeyCode.CLIPBOARD_COPY, KeyCode.ARROW_LEFT, KeyCode.TOGGLE_INCOGNITO_MODE,
            KeyCode.UNSPECIFIED, 'a'.code, 'é'.code, KeyCode.LANGUAGE_SWITCH, KeyCode.VIEW_SYMBOLS,
            KeyCode.CLIPBOARD_PASTE, KeyCode.CLIPBOARD_CUT, KeyCode.CLIPBOARD_SELECT_ALL,
            KeyCode.CLIPBOARD_CLEAR_PRIMARY_CLIP, KeyCode.TOGGLE_AUTOCORRECT, KeyCode.IME_UI_MODE_CLIPBOARD,
            KeyCode.PHONE_PAUSE, KeyCode.SPACE, KeyCode.SHIFT, KeyCode.ENTER, KeyCode.DELETE)
        val TEXTS = listOf("", "a", "ab", "?", "null", " ", " x", "\t", " ", "\u0085", "\u001c", " ", "é",
            "😀", "😀x", "\uD83D", "\uD83Dx", "\uDE00")
        val KEY_LABELS = listOf("a", "Ab", "?", "😀", "\u0301")
        val LEVELS = listOf(Float.NaN, -0.5f, -0f, 0f, 1e-5f, 0.25f, 0.5f, 0.999f, 1f, 1.5f,
            Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        /** The arrow's own icons, by the token Rust draws each by, and their names here. */
        val TOGGLES = mapOf(KeyCode.ARROW_LEFT to "arrow left", KeyCode.ARROW_RIGHT to "arrow right",
            InputProtocol.ICON_UNFOLD_LESS to "unfold less", InputProtocol.ICON_UNFOLD_MORE to "unfold more",
            KeyCode.TOGGLE_INCOGNITO_MODE to "incognito")
        val FLAG_NAMES = mapOf(BAR_ENABLED to "enabled", BAR_DICTATING to "dictating", BAR_READING to "reading",
            BAR_WARMING to "warming", BAR_FINISHING to "finishing", (BAR_LEVEL_MASK shl BAR_LEVEL_SHIFT) to "level")
    }
}
