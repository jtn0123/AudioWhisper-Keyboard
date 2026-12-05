package com.jtn0123.audiowhisper.settingsui

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.KeyboardRenderer
import com.jtn0123.audiowhisper.rust.SettingsUiOp
import dev.patrickgold.florisboard.app.FlorisPreferenceModelImpl
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import kotlinx.serialization.json.*
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.*

/**
 * Home and Keyboard as Rust draws them, driven by Rust's own nodes: the rows, their roles, which open a dialog and
 * what each dialog holds. Every answer is held to [ReferenceSettingsScreens] and recorded on a golden tape.
 */
class SettingsUiMatchTest {
    private val ref = ReferenceSettingsScreens
    private fun <T : Any> raw(p: PreferenceData<T>) = p.serializer.serialize(p.default).orEmpty()
    private fun defaults() = FlorisPreferenceModelImpl().declaredPreferenceEntries.values.associate { it.key to raw(it) }
    private fun state(native: KeyboardRenderer, op: SettingsUiOp = SettingsUiOp.SAVE, vararg input: String) = Json.parseToJsonElement(native.settings(op, arrayOf(*input))[0]).jsonObject
    private fun nodes(s: JsonObject) = s.getValue("nodes").jsonArray.map { it.jsonObject }
    private fun effects(s: JsonObject) = s.getValue("effects").jsonArray.map { a -> a.jsonArray.map { it.jsonPrimitive.content } }
    private fun JsonObject.int(key: String) = getValue(key).jsonPrimitive.int
    private fun JsonObject.bool(key: String) = getValue(key).jsonPrimitive.boolean
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    /** The screen's rows, 1000 on. */
    private fun rows(s: JsonObject) = nodes(s).filter { it.int("id") in 1000 until 2000 }
    private fun prepare(n: KeyboardRenderer, values: Map<String,String>) {
        n.settings(SettingsUiOp.PREFERENCES, values.flatMap { listOf(it.key,it.value) }.toTypedArray())
        n.settings(SettingsUiOp.CONFIG, arrayOf("1080","8192","1","1","4294967295","4278190080","4283782485","4281558681","4291611852","4293848814","true","true"))
    }
    @Test fun allHomeRoutesMatchTheComposeSource() {
        KeyboardRenderer(emptyArray()).use { n ->
            prepare(n,defaults())
            // Groups 1 and 2 (Keyboard, Smartbar, Gestures, Clipboard, Media, Typing, About, Dictation
            // and the screens they push), Other and Theme, Back up and Restore, the language and user dictionary screens
            // and the extension screens are drawn natively: every home row's route is.
            val native=listOf("settings/home","settings/keyboard","settings/keyboard/input-feedback","settings/smartbar",
                "settings/gestures","settings/clipboard","settings/media","settings/typing","settings/dictionary",
                "settings/other/physical-keyboard","settings/about","settings/dictation",
                "settings/about/third-party-licenses","settings/about/project-license","settings/other","settings/theme",
                "settings/other/backup","settings/other/restore") + languageRoutes + wordRoutes + themeRoutes + "setup" + themeEditorRoutes +
                extensionRoutes
            val tape=GoldenTape.ofReference("settings-ui-home")
            run {
                val home=nodes(state(n)).map { it.int("id") }.filter { it in 100 until 200 }
                assertEquals(ref.home.indices.map { 100+it },home)
                tape.answer("rows",home.size)
                for (id in home) {
                    val route=state(n,SettingsUiOp.ACTIVATE,id.toString()).getValue("route").jsonPrimitive.content
                    assertTrue(route in native,route)
                    assertEquals(ref.home[id-100],route)
                    tape.answer("route",ref.home[id-100])
                    assertEquals("settings/home",state(n,SettingsUiOp.BACK,"3","0").getValue("route").jsonPrimitive.content)
                }
            }
            tape.finish()
            val keyboard=state(n,SettingsUiOp.ACTIVATE,"102")
            assertEquals("settings/keyboard",keyboard.getValue("route").jsonPrimitive.content)
            state(n,SettingsUiOp.BACK,"0","0"); state(n,SettingsUiOp.BACK,"1","0.8"); val cancelled=state(n,SettingsUiOp.BACK,"2","0")
            assertEquals("settings/keyboard",cancelled.getValue("route").jsonPrimitive.content)
            assertEquals("settings/home",state(n,SettingsUiOp.BACK,"3","0").getValue("route").jsonPrimitive.content)
            assertEquals(listOf(listOf("picker")),effects(state(n,SettingsUiOp.ACTIVATE,"3")))
        }
    }
    @Test fun everyKeyboardVisibilityEnableStateAndControlRoleMatchesFrozenCompose() {
        val tape=GoldenTape.ofReference("settings-ui-keyboard-rows")
        repeat(64) { mask ->
            val p=defaults().toMutableMap()
            listOf("number_row","utility_key_enabled","one_handed_mode_enabled","hinted_number_row_enabled","hinted_symbols_enabled","popup_enabled")
                .forEachIndexed { i,key -> p["keyboard__$key"]=(mask and (1 shl i)!=0).toString() }
            KeyboardRenderer(emptyArray()).use { n ->
                prepare(n,p); val s=state(n,SettingsUiOp.NAVIGATE,"settings/keyboard")
                val actual=rows(s)
                assertEquals(ref.rows.indices.filter { ref.visible(it,p) }.map { 1000+it },actual.map { it.int("id") })
                tape.answer("rows",ref.rows.indices.filter { ref.visible(it,p) }.map { 1000+it })
                for (node in actual) {
                    val i=node.int("id")-1000
                    assertEquals(ref.enabled(i,p),node.bool("enabled"), "enabled row $i mask $mask")
                    tape.answer("enabled",ref.enabled(i,p))
                    val role=when(ref.rows[i].kind){"toggle"->"toggle";"heading"->"heading";else->"button"}
                    assertEquals(role,node.text("role"))
                    tape.answer("role",role)
                    if (!node.bool("enabled")) assertTrue(node.getValue("actions").jsonArray.isEmpty(), "disabled row $i offers an action")
                    if(role=="toggle") {
                        assertEquals(p.getValue(ref.rows[i].key).toBoolean(),node.bool("checked"))
                        tape.answer("checked",p.getValue(ref.rows[i].key).toBoolean())
                    }
                }
            }
        }
        tape.finish()
    }
    @Test fun togglesListsSlidersConfirmCancelAndDefaultsMatchOriginalTransactions() {
        val random=Random(20261114)
        val tape=GoldenTape.ofReference("settings-ui-keyboard-transactions")
        KeyboardRenderer(emptyArray()).use { n ->
            val defaults=defaults();val p=defaults.toMutableMap();prepare(n,p);var screen=state(n,SettingsUiOp.NAVIGATE,"settings/keyboard")
            repeat(1000) {
                // Every row Rust offers a click on: a toggle, a list, a slider or a route.
                val offered=rows(screen).filter { it.bool("enabled")&&it.text("role")!="heading" }.map { it.int("id")-1000 }
                assertEquals(ref.rows.indices.filter { ref.visible(it,p)&&ref.enabled(it,p)&&ref.rows[it].kind!="heading" },offered)
                tape.answer("offered",offered)
                val i=offered.random(random)
                val row=ref.rows[i]
                var reply=state(n,SettingsUiOp.ACTIVATE,(1000+i).toString())
                if(reply.text("route")!="settings/keyboard") {
                    assertEquals("route",row.kind)
                    tape.answer("kind","route")
                    assertEquals("settings/keyboard",state(n,SettingsUiOp.BACK,"3","0").text("route"))
                } else if(!reply.bool("popup")) {
                    assertEquals("toggle",row.kind)
                    p[row.key]=(!p.getValue(row.key).toBoolean()).toString()
                    assertEquals(listOf(listOf("write",row.key,p.getValue(row.key))),effects(reply))
                    tape.answer("toggle",listOf(listOf("write",row.key,p.getValue(row.key))))
                } else {
                    val dialog=nodes(reply)
                    val radios=dialog.count { it.text("role")=="radio" }
                    val sliders=dialog.filter { it.text("role")=="slider" }.sortedBy { it.int("id") }
                    assertEquals(row.kind,if(radios>0)"choice" else "slider")
                    tape.answer("kind",row.kind)
                    val reset=random.nextInt(5)==0;val cancel=random.nextInt(4)==0
                    val expected=mutableListOf<List<String>>()
                    val keys=if(row.kind=="choice") listOf(row.key,row.switch).filter { it.isNotEmpty() } else listOf(row.key,row.second).filter { it.isNotEmpty() }
                    var choice=""
                    val sliderValues=mutableMapOf<String,String>()
                    val switch=dialog.firstOrNull { it.int("id")==8 }
                    assertEquals(row.switch.isNotEmpty(),switch!=null)
                    var switchValue=switch?.bool("checked") ?: true
                    assertEquals(if(row.switch.isEmpty())true else p.getValue(row.switch).toBoolean(),switchValue)
                    tape.answer("switch",if(row.switch.isEmpty())null else p.getValue(row.switch).toBoolean())
                    if(row.kind=="choice") {
                        assertEquals(ref.choices(i).size,radios)
                        tape.answer("choices",ref.choices(i).size)
                        if(!switchValue) {state(n,SettingsUiOp.ACTIVATE,"8");switchValue=true}
                        val at=random.nextInt(radios)
                        reply=state(n,SettingsUiOp.ACTIVATE,(3000+at).toString());choice=ref.choices(i)[at]
                        assertEquals(1,nodes(reply).count { it.text("role")=="radio" && it.bool("selected") })
                        if(switch!=null && random.nextInt(3)==0){reply=state(n,SettingsUiOp.ACTIVATE,"8");switchValue=!switchValue
                            assertTrue(nodes(reply).filter { it.text("role")=="radio" }.all { it.bool("enabled")==switchValue })}
                    } else {
                        assertEquals(keys.size,sliders.size)
                        val (min,max,step)=ref.bounds.getValue(i)
                        for((slot,key) in keys.withIndex()) {
                            val range=sliders[slot].getValue("range").jsonArray.map { it.jsonPrimitive.float }
                            assertEquals(listOf(min,max),range.take(2))
                            tape.answer("range",listOf(min,max))
                            val input=min-10f+random.nextFloat()*(max-min+20f)
                            val value=(min+((input.coerceIn(min,max)-min)/step).roundToInt()*step).coerceIn(min,max)
                            state(n,SettingsUiOp.SLIDER,(4000+slot).toString(),input.toString())
                            sliderValues[key]=if(i==15)value.toString() else value.toInt().toString()
                        }
                    }
                    if(reset) {
                        reply=state(n,SettingsUiOp.ACTIVATE,"5")
                        for(key in keys){p[key]=defaults.getValue(key);expected+=listOf("reset",key)}
                    } else {
                        if(!cancel) for(key in keys){
                            val value=if(row.kind=="choice") {if(key==row.key)choice else switchValue.toString()} else sliderValues.getValue(key)
                            p[key]=value;expected+=listOf("write",key,value)
                        }
                        reply=state(n,SettingsUiOp.ACTIVATE,if(cancel)"6"else"7")
                    }
                    assertFalse(reply.bool("popup"))
                    assertEquals(expected,effects(reply),"transaction row $i")
                    tape.answer("effects",expected)
                }
                screen=state(n)
            }
        }
        tape.finish()
    }
    @Test fun defaultImmediatelyResetsAndClosesLikeTheOriginalJetprefDialog() {
        KeyboardRenderer(emptyArray()).use { n ->
            val p=defaults().toMutableMap().apply { put("keyboard__space_bar_display_mode", "NOTHING") }
            prepare(n,p);state(n,SettingsUiOp.NAVIGATE,"settings/keyboard");state(n,SettingsUiOp.ACTIVATE,"1006")
            val result=state(n,SettingsUiOp.ACTIVATE,"5")
            assertEquals(listOf(listOf("reset","keyboard__space_bar_display_mode")),effects(result))
            assertFalse(result.getValue("popup").jsonPrimitive.boolean)
        }
    }
    @Test fun dpadAndTabTraversalRevealEveryEligibleControlAtLargeFontScale() {
        val p=defaults()
        // What Tab can reach, read off the screen in a window tall enough to hold every row: the app bar's three,
        // then each row Rust offers a click on, with its linked switch.
        val reachable=KeyboardRenderer(emptyArray()).use { probe ->
            prepare(probe,p)
            val s=state(probe,SettingsUiOp.NAVIGATE,"settings/keyboard")
            val ids=nodes(s).map { it.int("id") }.toSet()
            3+rows(s).filter { it.bool("enabled")&&it.text("role")!="heading" }.sumOf { 1+(if (it.int("id")+1000 in ids) 1 else 0) }
        }
        KeyboardRenderer(emptyArray()).use { n ->
            prepare(n,p)
            n.settings(SettingsUiOp.CONFIG,arrayOf("480","640","1","2","4294967295","4278190080","4283782485","4281558681","4291611852","4293848814","true","true"))
            state(n,SettingsUiOp.NAVIGATE,"settings/keyboard")
            val expected=buildList {
                add(1)
                for (i in ref.rows.indices) if(ref.visible(i,p)&&ref.enabled(i,p)&&ref.rows[i].kind!="heading") {
                    add(1000+i);if(ref.rows[i].switch.isNotEmpty())add(2000+i)
                }
                add(2);add(3)
            }
            assertEquals(expected.size,reachable)
            var scrolled=false
            val tape=GoldenTape.ofReference("settings-ui-keyboard-focus")
            run {
                repeat(reachable*2) { at ->
                    val result=state(n,SettingsUiOp.KEY,"0","61","0","false")
                    val id=result.getValue("focus").jsonPrimitive.int
                    assertEquals(expected[at%expected.size],id)
                    tape.answer("focus",expected[at%expected.size])
                    assertTrue(nodes(result).any { it.getValue("id").jsonPrimitive.int==id },"focus must be visible")
                    scrolled=scrolled||result.getValue("scroll").jsonPrimitive.float>0f
                }
            }
            tape.finish()
            assertTrue(scrolled)
        }
    }
    @Test fun repeatedDeepLinksKeepTheExistingDestinationAndBoundedBackStack() {
        KeyboardRenderer(emptyArray()).use { n ->
            prepare(n,defaults())
            repeat(100) {state(n,SettingsUiOp.NAVIGATE,"settings/home");state(n,SettingsUiOp.NAVIGATE,"settings/keyboard")}
            assertEquals("settings/home|settings/keyboard",n.settings(SettingsUiOp.SAVE)[4])
            assertEquals("settings/home",state(n,SettingsUiOp.BACK,"3","0").getValue("route").jsonPrimitive.content)
        }
    }
    @Test fun savedDraftsAndPredictiveCancellationDoNotCommitPreferences() {
        KeyboardRenderer(emptyArray()).use { n ->
            prepare(n,defaults());state(n,SettingsUiOp.NAVIGATE,"settings/keyboard");state(n,SettingsUiOp.ACTIVATE,"1008");state(n,SettingsUiOp.SLIDER,"4000","125")
            val before=n.settings(SettingsUiOp.SAVE).drop(3).toTypedArray()
            state(n,SettingsUiOp.BACK,"0","0");state(n,SettingsUiOp.BACK,"1","0.75");assertTrue(effects(state(n,SettingsUiOp.BACK,"2","0")).isEmpty())
            assertContentEquals(before,n.settings(SettingsUiOp.SAVE).drop(3).toTypedArray())
            KeyboardRenderer(emptyArray()).use { recreated ->
                prepare(recreated,defaults());state(recreated,SettingsUiOp.RESTORE,*before)
                assertContentEquals(before,recreated.settings(SettingsUiOp.SAVE).drop(3).toTypedArray())
                assertEquals("125",effects(state(recreated,SettingsUiOp.ACTIVATE,"7"))[0][2])
            }
            assertTrue(effects(state(n,SettingsUiOp.BACK,"3","0")).isEmpty())
        }
    }
}
