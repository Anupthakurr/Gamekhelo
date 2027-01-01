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
        assertTrue(input.isAnalogSteer)
    }

    @Test
    fun brakeOverridesBoostSynchronouslyAndAnalogModeSeparatesFromDigital() {
        val state = EmberControlState()
        val settings = EmberSettings(autoThrottle = true, assist = true)
        var callbackCount = 0
        state.onTouchStateChanged = { callbackCount++ }

        state.setTouchButton("boost", pointerId = 10, down = true)
        assertEquals(1, callbackCount)
        assertTrue(state.snapshot(settings).boost)

        // Pressing brake while holding boost overrides boost immediately
        state.setTouchButton("brake", pointerId = 11, down = true)
        assertEquals(2, callbackCount)
        val bothInput = state.snapshot(settings)
        assertTrue(bothInput.brake)
        assertFalse(bothInput.boost)
        assertFalse(bothInput.isAnalogSteer)

        // Player 2 independent brake override boost check
        state.setTouchButton("p2_boost", pointerId = 20, down = true)
        state.setTouchButton("p2_brake", pointerId = 21, down = true)
        val p2Input = state.snapshotPlayer2(settings)
        assertTrue(p2Input.brake)
        assertFalse(p2Input.boost)

        // Analog gamepad steer flips isAnalogSteer true when digital steer buttons aren't pressed
        state.clearAll()
        state.setGamepadState(steerAxis = 0.65f, gasTrigger = 0.9f, brakePressed = false, boostPressed = true)
        val padInput = state.snapshot(settings)
        assertTrue(padInput.isAnalogSteer)
        assertTrue(padInput.boost)
        assertTrue(padInput.turn > 0.5)

        // clearAll resets gamepad & touch state cleanly (simulates focus loss / rotation)
        state.clearAll()
        val cleared = state.snapshot(settings)
        assertEquals(0.0, cleared.turn, 1e-6)
        assertFalse(cleared.brake)
        assertFalse(cleared.boost)
        assertFalse(state.uiBrakeHeld)
        assertFalse(state.uiBoostHeld)
        assertFalse(state.uiP2BrakeHeld)
    }

    @Test
    fun brakeTapWithin245MsSignalsReleaseTapWhileLongBrakeDoesNotAndSubFrameTapsBuffer() {
        var nowNs = 1_000_000_000L
        val state = EmberControlState()
        state.setNanoClockForTest { nowNs }
        val settings = EmberSettings(autoThrottle = true, assist = true)

        // Short 120 ms brake release qualifies as tap-to-drift (<= 245 ms)
        state.setTouchButton("brake", pointerId = 30, down = true)
        nowNs += 120_000_000L
        state.setTouchButton("brake", pointerId = 30, down = false)
        val afterTap = state.snapshot(settings)
        assertTrue("120ms brake tap must emit brakeReleasedTap", afterTap.brakeReleasedTap)
        assertFalse("One-shot brakeReleasedTap must clear after consumption", state.snapshot(settings).brakeReleasedTap)

        // Long 320 ms hold does NOT emit brakeReleasedTap
        state.setTouchButton("brake", pointerId = 31, down = true)
        nowNs += 320_000_000L
        state.setTouchButton("brake", pointerId = 31, down = false)
        assertFalse("320ms brake hold must not emit brakeReleasedTap", state.snapshot(settings).brakeReleasedTap)

        // Sub-frame tap-down + release on left steer still registers on the next snapshot
        state.setTouchButton("left", pointerId = 32, down = true)
        nowNs += 16_000_000L
        state.setTouchButton("left", pointerId = 32, down = false)
        val bufferedSteer = state.snapshot(settings)
        assertEquals(-1.0, bufferedSteer.turn, 1e-6)
        assertEquals(0.0, state.snapshot(settings).turn, 1e-6)
    }

    @Test
    fun analogStickHandbrakeLookBackAndManualShiftEdgesOperateIndependently() {
        val state = EmberControlState()
        val settings = EmberSettings(autoThrottle = true, assist = true, steerSensitivity = 1.0f)

        state.setAnalogStick(pointerId = 50, active = true, xNorm = 0.72f)
        state.setTouchButton("handbrake", pointerId = 51, down = true)
        state.setTouchButton("look_back", pointerId = 52, down = true)
        state.triggerShift(up = true)

        val snap = state.snapshot(settings)
        assertTrue("Analog stick steer propagates smoothly above deadzone", snap.turn > 0.6 && snap.isAnalogSteer)
        assertTrue("Handbrake flag propagates cleanly", snap.handbrake && state.uiHandbrakeHeld)
        assertTrue("Look-back flag sets UI/camera state", state.uiLookBackHeld)
        assertTrue("Manual shift up edge emits once", snap.shiftUp && !state.snapshot(settings).shiftUp)

        // Release stick pointer & handbrake without disturbing clean reset
        state.setAnalogStick(pointerId = 50, active = false, xNorm = 0f)
        state.setTouchButton("handbrake", pointerId = 51, down = false)
        state.setTouchButton("look_back", pointerId = 52, down = false)
        val released = state.snapshot(settings)
        assertEquals(0.0, released.turn, 1e-6)
        assertFalse(released.handbrake)
        assertFalse(state.uiLookBackHeld)
    }
}
