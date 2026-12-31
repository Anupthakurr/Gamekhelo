package com.duelarena.app

import com.duelarena.app.ember.EmberControlState
import com.duelarena.app.ember.EmberSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmberControlStateTest {
    @Test
    fun deadzoneZeroesValuesInsideThresholdAndScalesOutside() {
        assertEquals(0f, EmberControlState.applyDeadzone(0.119f, 0.12f), 1e-6f)
        assertEquals(0f, EmberControlState.applyDeadzone(-0.12f, 0.12f), 1e-6f)
        assertTrue(EmberControlState.applyDeadzone(0.56f, 0.12f) in 0.49f..0.51f)
        assertEquals(-1f, EmberControlState.applyDeadzone(-1f, 0.12f), 1e-6f)
    }

    @Test
    fun multitouchPedalsOperateIndependentlyAndClearCleanlyOnHandoff() {
        val state = EmberControlState()
        val settings = EmberSettings(autoThrottle = true, assist = true)

        state.setTouchButton("left", pointerId = 1, down = true)
        state.setTouchButton("boost", pointerId = 2, down = true)

        var input = state.snapshot(settings)
        assertEquals(-1.0, input.turn, 1e-6)
        assertTrue(input.boost)
        assertFalse(input.brake)
        assertTrue(state.uiLeftHeld)
        assertTrue(state.uiBoostHeld)

        // Release boost finger 2 while keeping steer left finger 1 down
        state.setTouchButton("boost", pointerId = 2, down = false)
        input = state.snapshot(settings)
        assertEquals(-1.0, input.turn, 1e-6)
        assertFalse(input.boost)

        // Handoff clearAll wipes every held control
        state.clearAll()
        input = state.snapshot(settings)
        assertEquals(0.0, input.turn, 1e-6)
        assertFalse(input.boost)
        assertFalse(state.uiLeftHeld)
    }

    @Test
    fun calibratedTiltSteersAroundRecentreAndManualThrottleRequiresGas() {
        val state = EmberControlState()
        val tiltSettings = EmberSettings(autoThrottle = false, tiltEnabled = true, steerSensitivity = 1.0f)

        state.updateTiltSample(0.25f)
        state.recentreTilt()
        var input = state.snapshot(tiltSettings)
        assertEquals(0.0, input.turn, 1e-6)
        assertEquals(0.0, input.gas, 1e-6)

        // Tilting past neutral moves car right, holding GAS accelerates
        state.updateTiltSample(0.45f)
        state.setTouchButton("gas", pointerId = 7, down = true)
        input = state.snapshot(tiltSettings)
        assertTrue(input.turn > 0.25)
        assertEquals(1.0, input.gas, 1e-6)
    }
}
