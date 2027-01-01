package com.duelarena.app

import android.view.KeyEvent
import com.duelarena.app.iron.IronControlState
import com.duelarena.app.iron.IronSelectionHelper
import com.duelarena.core.IronAttackKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IronUiControlTest {

    @Test
    fun simultaneousMultiTouchInTwoPlayerModeStaysStrictlyIsolatedPerPointer() {
        val controls = IronControlState()

        // P1 holds move right + jab; P2 simultaneously holds guard + heavy
        controls.onPointerDown(pointerId = 1, controlId = "0right")
        controls.onPointerDown(pointerId = 2, controlId = "0jab")
        controls.onPointerDown(pointerId = 10, controlId = "1guard")
        controls.onPointerDown(pointerId = 11, controlId = "1heavy")

        val (p1First, p2First) = controls.pollTickInputs(isVersus = true)
        assertEquals(1.0, p1First.move, 1e-6)
        assertFalse(p1First.guard)
        assertEquals(IronAttackKind.JAB, p1First.attack)

        assertEquals(0.0, p2First!!.move, 1e-6)
        assertTrue(p2First.guard)
        assertEquals(IronAttackKind.HEAVY, p2First.attack)

        // Attack triggers are single-edge per press, while held movement/guard stay active
        // Releasing P1's pointer 1 must NOT release P2's held guard or pointer 10!
        controls.onPointerUpOrCancel(pointerId = 1)
        val (p1Second, p2Second) = controls.pollTickInputs(isVersus = true)
        assertEquals(0.0, p1Second.move, 1e-6)
        assertNull(p1Second.attack)
        assertTrue(p2Second!!.guard)
        assertNull(p2Second.attack)

        // Sliding P2's finger off a control pauses that finger cleanly until lift/re-entry
        controls.onPointerMove(pointerId = 10, controlId = null)
        val (_, p2AfterSlide) = controls.pollTickInputs(isVersus = true)
        assertFalse(p2AfterSlide!!.guard)

        // Background / focus loss clearAll resets every active hold
        controls.onPointerDown(pointerId = 3, controlId = "0guard")
        controls.clearAll()
        val (p1Cleared, p2Cleared) = controls.pollTickInputs(isVersus = true)
        assertFalse(p1Cleared.guard)
        assertFalse(p2Cleared!!.guard)
    }

    @Test
    fun keyboardBindingsIsolateVersusAndAliasP2InSoloModes() {
        val controls = IronControlState()

        // Solo CPU mode: arrow keys + J/K/L alias onto P1 seat cleanly
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, isRepeat = false, isVersus = false))
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_K, isRepeat = false, isVersus = false))
        val (soloP1, soloP2) = controls.pollTickInputs(isVersus = false)
        assertEquals(1.0, soloP1.move, 1e-6)
        assertEquals(IronAttackKind.HEAVY, soloP1.attack)
        assertNull(soloP2)

        controls.clearAll()

        // 2-Player mode: P1 WASD/FGH and P2 Arrows/JKL act independently
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_A, isRepeat = false, isVersus = true))
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_S, isRepeat = false, isVersus = true))
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_F, isRepeat = false, isVersus = true))
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, isRepeat = false, isVersus = true))
        assertTrue(controls.onKeyDown(KeyEvent.KEYCODE_L, isRepeat = false, isVersus = true))

        val (v1, v2) = controls.pollTickInputs(isVersus = true)
        assertEquals(-1.0, v1.move, 1e-6)
        assertTrue(v1.guard)
        assertEquals(IronAttackKind.JAB, v1.attack)

        assertEquals(-1.0, v2!!.move, 1e-6)
        assertFalse(v2.guard)
        assertEquals(IronAttackKind.BURST, v2.attack)

        controls.onKeyUp(KeyEvent.KEYCODE_A)
        val (v1After, v2After) = controls.pollTickInputs(isVersus = true)
        assertEquals(0.0, v1After.move, 1e-6)
        assertEquals(-1.0, v2After!!.move, 1e-6)
    }

    @Test
    fun fighterSelectionCyclesAndSwapsWhenSteppingIntoOccupiedSlot() {
        // Pair starts at Rivet (0) vs Anvil (1): P1 cycling forward onto Anvil swaps them to (1, 0)
        val (left1, right1) = IronSelectionHelper.cycleFighter(currentSeat = 0, otherSeat = 1, delta = 1)
        assertEquals(1, left1)
        assertEquals(0, right1)

        // From (1, 0), P1 cycling forward moves to Kestrel (2), leaving P2 at Rivet (0)
        val (left2, right2) = IronSelectionHelper.cycleFighter(currentSeat = left1, otherSeat = right1, delta = 1)
        assertEquals(2, left2)
        assertEquals(0, right2)

        // Wrapping backward from 0 skips occupied slot cleanly via swap -> (2, 0)
        val (left3, right3) = IronSelectionHelper.cycleFighter(currentSeat = 0, otherSeat = 2, delta = -1)
        assertEquals(2, left3)
        assertEquals(0, right3)
    }
}
