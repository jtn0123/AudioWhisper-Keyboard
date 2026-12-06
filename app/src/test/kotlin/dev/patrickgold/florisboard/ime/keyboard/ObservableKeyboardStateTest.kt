package dev.patrickgold.florisboard.ime.keyboard

import dev.patrickgold.florisboard.ime.input.InputShiftState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * E123: the keyboard's evaluators run on another thread than the batch edits that change its state, so they read
 * [ObservableKeyboardState.dispatched]. A field start that ends on the state it began from dispatches nothing, so a
 * reader that saw its middle (unshifted, before shift was re-evaluated) was never corrected.
 */
class ObservableKeyboardStateTest {
    @Test fun aReaderDuringABatchSeesTheStateDispatchedBeforeIt() {
        val state = ObservableKeyboardState.new()
        state.inputShiftState = InputShiftState.SHIFTED_AUTOMATIC
        state.batchEdit {
            it.inputShiftState = InputShiftState.UNSHIFTED
            assertEquals(InputShiftState.UNSHIFTED, it.inputShiftState)
            assertEquals(InputShiftState.SHIFTED_AUTOMATIC, it.dispatched().inputShiftState)
            it.inputShiftState = InputShiftState.SHIFTED_AUTOMATIC
        }
        assertEquals(InputShiftState.SHIFTED_AUTOMATIC, state.dispatched().inputShiftState)
    }

    @Test fun theStateABatchEndsOnIsDispatched() {
        val state = ObservableKeyboardState.new()
        state.batchEdit {
            it.inputShiftState = InputShiftState.SHIFTED_AUTOMATIC
            assertEquals(InputShiftState.UNSHIFTED, it.dispatched().inputShiftState)
        }
        assertEquals(InputShiftState.SHIFTED_AUTOMATIC, state.dispatched().inputShiftState)
    }

    @Test fun aReaderGetsACopyItMayChange() {
        val state = ObservableKeyboardState.new()
        state.dispatched().inputShiftState = InputShiftState.CAPS_LOCK
        assertEquals(InputShiftState.UNSHIFTED, state.dispatched().inputShiftState)
        assertEquals(InputShiftState.UNSHIFTED, state.flow.value.inputShiftState)
        assertEquals(InputShiftState.UNSHIFTED, state.inputShiftState)
    }
}
