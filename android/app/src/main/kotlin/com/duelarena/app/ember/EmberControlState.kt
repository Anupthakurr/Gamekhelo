package com.duelarena.app.ember

import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberInput
import kotlin.math.abs
import kotlin.math.sign

/**
 * Thread-safe multi-source driving input state for P1 (touch, tilt, keyboard, gamepad)
 * AND simultaneous P2 (Split-Screen multi-touch zones + keyboard).
 */
class EmberControlState {
    private val lock = Any()

    // Player 1 touch pointer sets
    private val leftPointers = HashSet<Int>()
    private val rightPointers = HashSet<Int>()
    private val brakePointers = HashSet<Int>()
    private val boostPointers = HashSet<Int>()
    private val gasPointers = HashSet<Int>()

    // Player 2 touch pointer sets (Split-Screen)
    private val p2LeftPointers = HashSet<Int>()
    private val p2RightPointers = HashSet<Int>()
    private val p2BrakePointers = HashSet<Int>()
    private val p2BoostPointers = HashSet<Int>()

    // Keyboard state P1 + P2
    private var keyLeft = false
    private var keyRight = false
    private var keyBrake = false
    private var keyBoost = false
    private var keyGas = false
    private var p2KeyLeft = false
    private var p2KeyRight = false
    private var p2KeyBrake = false
    private var p2KeyBoost = false

    // Gamepad state (normalized axes with explicit 0.12 deadzone)
    private var padSteer = 0f
    private var padGas = 0f
    private var padBrake = false
    private var padBoost = false

    // Calibrated gravity/tilt state
    private var tiltRollRad = 0f
    private var tiltZeroRad = 0f

    // Normalized visual UI feedback flags for pedal highlight states
    @Volatile var uiLeftHeld: Boolean = false; private set
    @Volatile var uiRightHeld: Boolean = false; private set
    @Volatile var uiBrakeHeld: Boolean = false; private set
    @Volatile var uiBoostHeld: Boolean = false; private set
    @Volatile var uiGasHeld: Boolean = false; private set
    @Volatile var uiP2LeftHeld: Boolean = false; private set
    @Volatile var uiP2RightHeld: Boolean = false; private set
    @Volatile var uiP2BrakeHeld: Boolean = false; private set
    @Volatile var uiP2BoostHeld: Boolean = false; private set

    fun setTouchButton(button: String, pointerId: Int, down: Boolean) {
        synchronized(lock) {
            val set = when (button) {
                "left" -> leftPointers
                "right" -> rightPointers
                "brake" -> brakePointers
                "boost" -> boostPointers
                "gas" -> gasPointers
                "p2_left" -> p2LeftPointers
                "p2_right" -> p2RightPointers
                "p2_brake" -> p2BrakePointers
                "p2_boost" -> p2BoostPointers
                else -> return
            }
            if (down) set.add(pointerId) else set.remove(pointerId)
            syncFlagsLocked()
        }
    }

    fun setKeyState(
        left: Boolean? = null,
        right: Boolean? = null,
        gas: Boolean? = null,
        brake: Boolean? = null,
        boost: Boolean? = null,
        p2Left: Boolean? = null,
        p2Right: Boolean? = null,
        p2Brake: Boolean? = null,
        p2Boost: Boolean? = null,
    ) {
        synchronized(lock) {
            if (left != null) keyLeft = left
            if (right != null) keyRight = right
            if (gas != null) keyGas = gas
            if (brake != null) keyBrake = brake
            if (boost != null) keyBoost = boost
            if (p2Left != null) p2KeyLeft = p2Left
            if (p2Right != null) p2KeyRight = p2Right
            if (p2Brake != null) p2KeyBrake = p2Brake
            if (p2Boost != null) p2KeyBoost = p2Boost
            syncFlagsLocked()
        }
    }

    fun setGamepadState(steerAxis: Float, gasTrigger: Float, brakePressed: Boolean, boostPressed: Boolean) {
        synchronized(lock) {
            padSteer = applyDeadzone(steerAxis, 0.12f)
            padGas = applyDeadzone(gasTrigger, 0.12f).coerceIn(0f, 1f)
            padBrake = brakePressed
            padBoost = boostPressed
            syncFlagsLocked()
        }
    }

    fun updateTiltSample(rollRad: Float) {
        synchronized(lock) {
            tiltRollRad = rollRad
        }
    }

    fun recentreTilt() {
        synchronized(lock) {
            tiltZeroRad = tiltRollRad
        }
    }

    fun clearAll() {
        synchronized(lock) {
            leftPointers.clear()
            rightPointers.clear()
            brakePointers.clear()
            boostPointers.clear()
            gasPointers.clear()
            p2LeftPointers.clear()
            p2RightPointers.clear()
            p2BrakePointers.clear()
            p2BoostPointers.clear()
            keyLeft = false; keyRight = false; keyGas = false; keyBrake = false; keyBoost = false
            p2KeyLeft = false; p2KeyRight = false; p2KeyBrake = false; p2KeyBoost = false
            padSteer = 0f; padGas = 0f; padBrake = false; padBoost = false
            syncFlagsLocked()
        }
    }

    private fun syncFlagsLocked() {
        uiLeftHeld = leftPointers.isNotEmpty() || keyLeft || padSteer < -0.12f
        uiRightHeld = rightPointers.isNotEmpty() || keyRight || padSteer > 0.12f
        uiBrakeHeld = brakePointers.isNotEmpty() || keyBrake || padBrake
        uiBoostHeld = boostPointers.isNotEmpty() || keyBoost || padBoost
        uiGasHeld = gasPointers.isNotEmpty() || keyGas || padGas > 0.12f
        uiP2LeftHeld = p2LeftPointers.isNotEmpty() || p2KeyLeft
        uiP2RightHeld = p2RightPointers.isNotEmpty() || p2KeyRight
        uiP2BrakeHeld = p2BrakePointers.isNotEmpty() || p2KeyBrake
        uiP2BoostHeld = p2BoostPointers.isNotEmpty() || p2KeyBoost
    }

    fun snapshot(settings: EmberSettings): EmberInput {
        return synchronized(lock) {
            val digitalTurn = when {
                (leftPointers.isNotEmpty() || keyLeft) && !(rightPointers.isNotEmpty() || keyRight) -> -1.0
                (rightPointers.isNotEmpty() || keyRight) && !(leftPointers.isNotEmpty() || keyLeft) -> 1.0
                else -> 0.0
            }
            val tiltTurn = if (settings.tiltEnabled) {
                val delta = tiltRollRad - tiltZeroRad
                if (abs(delta) < 0.06f) {
                    0.0
                } else {
                    val trimmed = (abs(delta) - 0.06f) * sign(delta)
                    EmberEngine.clamp((trimmed / 0.42) * settings.steerSensitivity, -1.0, 1.0)
                }
            } else {
                0.0
            }
            val padTurn = EmberEngine.clamp(padSteer.toDouble() * settings.steerSensitivity, -1.0, 1.0)

            val turn = when {
                digitalTurn != 0.0 -> EmberEngine.clamp(digitalTurn * settings.steerSensitivity, -1.0, 1.0)
                abs(padTurn) > 0.0 -> padTurn
                else -> tiltTurn
            }

            val brake = brakePointers.isNotEmpty() || keyBrake || padBrake
            val boost = boostPointers.isNotEmpty() || keyBoost || padBoost
            val gas = when {
                settings.autoThrottle -> 1.0
                gasPointers.isNotEmpty() || keyGas -> 1.0
                padGas > 0f -> padGas.toDouble()
                else -> 0.0
            }

            EmberInput(
                turn = turn,
                gas = gas,
                brake = brake,
                boost = boost,
                assist = if (settings.assist) 0.5 else 0.0,
                response = settings.response,
            )
        }
    }

    fun snapshotPlayer2(settings: EmberSettings): EmberInput {
        return synchronized(lock) {
            val turn = when {
                (p2LeftPointers.isNotEmpty() || p2KeyLeft) && !(p2RightPointers.isNotEmpty() || p2KeyRight) -> -1.0
                (p2RightPointers.isNotEmpty() || p2KeyRight) && !(p2LeftPointers.isNotEmpty() || p2KeyLeft) -> 1.0
                else -> 0.0
            } * settings.steerSensitivity
            val brake = p2BrakePointers.isNotEmpty() || p2KeyBrake
            val boost = p2BoostPointers.isNotEmpty() || p2KeyBoost
            EmberInput(
                turn = EmberEngine.clamp(turn, -1.0, 1.0),
                gas = if (brake) 0.0 else 1.0,
                brake = brake,
                boost = boost,
                assist = if (settings.assist) 0.5 else 0.0,
                response = settings.response,
            )
        }
    }

    companion object {
        fun applyDeadzone(value: Float, deadzone: Float): Float {
            val mag = abs(value)
            if (mag <= deadzone) return 0f
            return sign(value) * ((mag - deadzone) / (1f - deadzone)).coerceIn(0f, 1f)
        }
    }
}
