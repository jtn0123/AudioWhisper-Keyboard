package dev.patrickgold.florisboard.ime.editor

import com.jtn0123.audiowhisper.golden.GoldenTape
import com.jtn0123.audiowhisper.rust.*
import com.jtn0123.audiowhisper.rust.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The pairings' answers are checked against golden tapes of the frozen reference editor's (docs/phase6-kotlin-references.md). */
class EditorBoundaryTest {
    @Test fun `malformed and out of order requests throw without touching the editor`() {
        EditorSession().use { session ->
            val before=session.call(EditorOp.SNAPSHOT).toList()
            // An unknown operation can't be named from Kotlin; editor's Rust tests cover its refusal.
            for((op,args) in listOf(EditorOp.COMMIT to emptyArray(),EditorOp.WORD to arrayOf("0","1"),EditorOp.READ to arrayOf("","",""))) {
                assertFailsWith<IllegalArgumentException>{session.call(op,*args)}
                assertEquals(before==session.call(EditorOp.SNAPSHOT).toList(),true)
            }
        }
    }
    @Test fun `raw editors invalid updates and hardware modifier batches match`() {
        GoldenTape.check("editor-boundary-raw") { tape -> EditorPlanMatchTest.Pairing(tape).use { p ->
            p.start(raw=true,input=0)
            p.commit("😀");p.char("é");p.delete(false,false);p.delete(true,true)
            for(meta in listOf(0,0x3000,0x12,0x41,0x3053)) {
                p.tape.answer("keys",p.new.run(EditorOp.KEYS,"67",meta.toString(),"2"))
                p.compare("hardware key events")
            }
            p.reconcile()
        } }
    }
    @Test fun `a raw editor refuses to move the selection and leaves the field alone`() {
        // The reference's setSelection returns false for a raw input editor before touching the field.
        val ic=FakeInputConnection()
        ic.external("ab",2)
        NativeEditorDriver(ic).use { d ->
            d.raw=true;d.input=0
            d.run(EditorOp.START,"2","2",WireFlag.encode(true))
            assertFalse(d.run(EditorOp.SELECT,"0","1"))
            assertEquals(listOf<Any>("ab",2,2,-1,-1,0),ic.state())
        }
    }
    @Test fun `an update is late only while a later edit of the keyboard's own is still owed`() {
        // EditorOp.LATE: a report of one of the keyboard's edits that it has already followed with
        // another is news of the past, so the first of two unreported commits is late and the second is not.
        val ic=FakeInputConnection()
        NativeEditorDriver(ic).use { d ->
            d.run(EditorOp.START,"0","0",WireFlag.encode(true))
            d.run(EditorOp.COMMIT,"a");val first=ic.cursorUpdates().single()
            d.run(EditorOp.COMMIT,"b");val second=ic.cursorUpdates().single()
            assertTrue(d.session.isLate(first[0],first[1],first[2],first[3]))
            assertFalse(d.session.isLate(second[0],second[1],second[2],second[3]))
        }
    }
    @Test fun `a backspace after a glide takes the whole word only when the setting asks`() {
        // Upstream handleBackwardDelete deletes the word only with prefs.glide.immediateBackspaceDeletesWord
        // on; with it off the key takes one character, as it does after typing.
        for((immediate,left) in listOf(true to "",false to "wor")) AutoCorrectionUndoFlowTest.Editor(immediateWord=immediate).use {
            it.swipe("word")
            assertEquals("word",it.ic.text)
            it.backward()
            assertEquals(left,it.ic.text,"immediate=$immediate")
        }
    }
    @Test fun `fake EditText replaces composing and selection in UTF16`() {
        val ic=FakeInputConnection()
        ic.external("A😀B",3)
        ic.setComposingRegion(1,3);ic.setComposingText("e\u0301",1)
        assertEquals(listOf("Ae\u0301B",3,3,1,3,0),ic.state())
        ic.commitText("👩‍💻",1)
        assertEquals(listOf("A👩‍💻B",6,6,-1,-1,0),ic.state())
        ic.deleteSurroundingTextInCodePoints(3,0)
        assertEquals("AB",ic.text)
        ic.setSelection(0,2);ic.commitText("אב",1)
        assertEquals(listOf("אב",2,2,-1,-1,0),ic.state())
    }
    @Test fun `full and partial extracted reports invalidate stale same selection windows`() {
        GoldenTape.check("editor-boundary-extracted") { tape -> EditorPlanMatchTest.Pairing(tape).use { p ->
            p.start("old",3);p.commit("!")
            // The old package had no extracted-text callback: the reference's answer was a fresh read.
            p.newIc.external("new!",4)
            p.new.run(EditorOp.EXTRACTED,"4","4","0","-1","-1","new!","-1","-1")
            p.compare("full extracted")
            p.newIc.external("next!",5)
            p.new.run(EditorOp.EXTRACTED,"5","5","0","0","3","next","-1","-1")
            p.compare("partial extracted")
        } }
    }
    @Test fun `mass selection and arrow plans preserve modifier ordering`() {
        GoldenTape.check("editor-boundary-mass") { tape -> EditorPlanMatchTest.Pairing(tape).use { p ->
            p.start("alpha beta",4)
            p.new.session.call(EditorOp.MASS_BEGIN)
            assertEquals("1",p.new.session.call(EditorOp.MASS_STATE)[0])
            p.new.run(EditorOp.UPDATE,"1","5","0","4","1")
            p.compare("mass update")
            assertEquals("1",p.new.session.call(EditorOp.MASS_END)[0])
            val mappings=listOf(-21 to 21,-22 to 22,-23 to 19,-24 to 20,-25 to 19,-26 to 20,-27 to 21,-28 to 22)
            for((code,key) in mappings) for(shift in listOf(false,true)) {
                val meta=(if(code<=-25)0x12 else 0) or (if(shift)0x41 else 0)
                p.new.run(EditorOp.ARROW,code.toString(),"2",if(shift)"1" else "0")
                p.compare("arrow")
            }
        } }
    }
}
