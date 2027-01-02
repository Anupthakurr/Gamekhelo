package com.duelarena.app.ember

import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberInput
import kotlin.math.abs
import kotlin.math.sign

/**
 * Thread-safe multi-source driving input state for P1 (touch buttons, virtual analogue stick,
 * handbrake, manual shifts, look-back, tilt, keyboard, gamepad) AND simultaneous P2 (Split-Screen).
 */
class EmberControlState {
    private val lock = Any()

    // Player 1 touch pointer sets
    private val leftPointers = HashSet<Int>()
    private val rightPointers = HashSet<Int>()
    private val brakePointers = HashSet<Int>()
    private val boostPointers = HashSet<Int>()
    private val gasPointers = HashSet<Int>()
    private val handbrakePointers = HashSet<Int>()
    private val lookBackPointers = HashSet<Int>()
    private val abilityPointers = HashSet<Int>()

    // Virtual analogue stick state (touch X in -1..+1)
    private var analogStickPointerId: Int? = null
    private var analogStickValue: Float = 0f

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
    private var keyHandbrake = false
    private var keyLookBack = false
    private var keyAbility = false
    private var p2KeyLeft = false
    private var p2KeyRight = false
    private var p2KeyBrake = false
    private var p2KeyBoost = false

    // Gamepad state (normalized axes with configurable deadzone)
    private var padSteer = 0f
    private var padGas = 0f
    private var padBrake = false
    private var padBoost = false
    private var padHandbrake = false
    private var padAbility = false

    // Buffered short-tap, release, and edge shift tracking
    private var nanoClock: () -> Long = { System.nanoTime() }
    private var brakeDownAtNs: Long = 0L
    private var p2BrakeDownAtNs: Long = 0L
    private var pendingBrakePress = false
    private var pendingBrakeReleasedTap = false
    private var pendingP2BrakePress = false
    private var pendingP2BrakeReleasedTap = false
    private var pendingLeftTap = false
    private var pendingRightTap = false
    private var pendingBoostTap = false
    private var pendingShiftUp = false
    private var pendingShiftDown = false

    // Calibrated gravity/tilt state
    private var tiltRollRad = 0f
    private var tiltZeroRad = 0f

    // Normalized visual UI feedback flags for pedal highlight states
    @Volatile var uiLeftHeld: Boolean = false; private set
    @Volatile var uiRightHeld: Boolean = false; private set
    @Volatile var uiBrakeHeld: Boolean = false; private set
    @Volatile var uiBoostHeld: Boolean = false; private set
    @Volatile var uiGasHeld: Boolean = false; private set
    @Volatile var uiHandbrakeHeld: Boolean = false; private set
    @Volatile var uiLookBackHeld: Boolean = false; private set
    @Volatile var uiAbilityHeld: Boolean = false; private set
    @Volatile var uiAnalogSteer: Float = 0f; private set
    @Volatile var uiP2LeftHeld: Boolean = false; private set
    @Volatile var uiP2RightHeld: Boolean = false; private set
    @Volatile var uiP2BrakeHeld: Boolean = false; private set
    @Volatile var uiP2BoostHeld: Boolean = false; private set
    @Volatile var onTouchStateChanged: (() -> Unit)? = null

    fun setTouchButton(button: String, pointerId: Int, down: Boolean) {
        var notify = false
        synchronized(lock) {
            val set = when (button) {
                "left" -> leftPointers
                "right" -> rightPointers
                "brake" -> brakePointers
                "boost" -> boostPointers
                "gas" -> gasPointers
                "handbrake" -> handbrakePointers
                "look_back" -> lookBackPointers
                "ability" -> abilityPointers
                "p2_left" -> p2LeftPointers
                "p2_right" -> p2RightPointers
                "p2_brake" -> p2BrakePointers
                "p2_boost" -> p2BoostPointers
                else -> return
            }
            val changed = if (down) set.add(pointerId) else set.remove(pointerId)
            if (changed) {
                val now = nanoClock()
                when (button) {
                    "left" -> if (down) pendingLeftTap = true
                    "right" -> if (down) pendingRightTap = true
                    "boost" -> if (down) pendingBoostTap = true
                    "brake" -> {
                        if (down && brakePointers.size == 1) {
                            brakeDownAtNs = now
                            pendingBrakePress = true
                        } else if (!down && brakePointers.isEmpty() && brakeDownAtNs > 0L) {
                            val heldMs = (now - brakeDownAtNs) / 1_000_000L
                            if (heldMs in 0L..245L) pendingBrakeReleasedTap = true
                            brakeDownAtNs = 0L
                        }
                    }
                    "p2_brake" -> {
                        if (down && p2BrakePointers.size == 1) {
                            p2BrakeDownAtNs = now
                            pendingP2BrakePress = true
                        } else if (!down && p2BrakePointers.isEmpty() && p2BrakeDownAtNs > 0L) {
                            val heldMs = (now - p2BrakeDownAtNs) / 1_000_000L
                            if (heldMs in 0L..245L) pendingP2BrakeReleasedTap = true
                            p2BrakeDownAtNs = 0L
                        }
                    }
                }
                syncFlagsLocked()
                notify = true
            }
        }
        if (notify) onTouchStateChanged?.invoke()
    }

    fun setAnalogStick(pointerId: Int, active: Boolean, xNorm: Float) {
        var notify = false
        synchronized(lock) {
            if (active) {
                if (analogStickPointerId == null || analogStickPointerId == pointerId) {
                    analogStickPointerId = pointerId
                    val clamped = xNorm.coerceIn(-1f, 1f)
                    val dead = applyDeadzone(clamped, 0.08f)
                    if (dead != analogStickValue) {
                        analogStickValue = dead
                        notify = true
                    }
                }
            } else if (analogStickPointerId == pointerId || pointerId < 0) {
                analogStickPointerId = null
                if (analogStickValue != 0f) notify = true
                analogStickValue = 0f
            }
            syncFlagsLocked()
        }
        if (notify) onTouchStateChanged?.invoke()
    }

    fun triggerShift(up: Boolean) {
        synchronized(lock) {
            if (up) pendingShiftUp = true else pendingShiftDown = true
        }
    }

    fun setKeyState(
        left: Boolean? = null,
        right: Boolean? = null,
        gas: Boolean? = null,
        brake: Boolean? = null,
        boost: Boolean? = null,
        handbrake: Boolean? = null,
        lookBack: Boolean? = null,
        ability: Boolean? = null,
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
            if (handbrake != null) keyHandbrake = handbrake
            if (lookBack != null) keyLookBack = lookBack
            if (ability != null) keyAbility = ability
            if (p2Left != null) p2KeyLeft = p2Left
            if (p2Right != null) p2KeyRight = p2Right
            if (p2Brake != null) p2KeyBrake = p2Brake
            if (p2Boost != null) p2KeyBoost = p2Boost
            syncFlagsLocked()
        }
    }

    fun setGamepadState(
        steerAxis: Float,
        gasTrigger: Float,
        brakePressed: Boolean,
        boostPressed: Boolean,
        handbrakePressed: Boolean = false,
        deadzone: Float = 0.12f,
    ) {
        synchronized(lock) {
            val dz = deadzone.coerceIn(0.04f, 0.30f)
            padSteer = applyDeadzone(steerAxis, dz)
            padGas = applyDeadzone(gasTrigger, dz).coerceIn(0f, 1f)
            padBrake = brakePressed
            padBoost = boostPressed
            padHandbrake = handbrakePressed
            syncFlagsLocked()
        }
    }

    fun setNanoClockForTest(clock: () -> Long) {
        synchronized(lock) { nanoClock = clock }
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
            handbrakePointers.clear()
            lookBackPointers.clear()
            abilityPointers.clear()
            analogStickPointerId = null
            analogStickValue = 0f
            p2LeftPointers.clear()
            p2RightPointers.clear()
            p2BrakePointers.clear()
            p2BoostPointers.clear()
            keyLeft = false; keyRight = false; keyGas = false; keyBrake = false; keyBoost = false
            keyHandbrake = false; keyLookBack = false; keyAbility = false
            p2KeyLeft = false; p2KeyRight = false; p2KeyBrake = false; p2KeyBoost = false
            padSteer = 0f; padGas = 0f; padBrake = false; padBoost = false; padHandbrake = false; padAbility = false
            brakeDownAtNs = 0L; p2BrakeDownAtNs = 0L
            pendingBrakePress = false; pendingBrakeReleasedTap = false
            pendingP2BrakePress = false; pendingP2BrakeReleasedTap = false
            pendingLeftTap = false; pendingRightTap = false; pendingBoostTap = false
            pendingShiftUp = false; pendingShiftDown = false
            syncFlagsLocked()
        }
    }

    private fun syncFlagsLocked() {
        uiLeftHeld = leftPointers.isNotEmpty() || keyLeft || padSteer < -0.12f || analogStickValue < -0.12f
        uiRightHeld = rightPointers.isNotEmpty() || keyRight || padSteer > 0.12f || analogStickValue > 0.12f
        uiBrakeHeld = brakePointers.isNotEmpty() || keyBrake || padBrake
        uiBoostHeld = boostPointers.isNotEmpty() || keyBoost || padBoost
        uiGasHeld = gasPointers.isNotEmpty() || keyGas || padGas > 0.12f
        uiHandbrakeHeld = handbrakePointers.isNotEmpty() || keyHandbrake || padHandbrake
        uiLookBackHeld = lookBackPointers.isNotEmpty() || keyLookBack
        uiAbilityHeld = abilityPointers.isNotEmpty() || keyAbility || padAbility
        uiAnalogSteer = analogStickValue
        uiP2LeftHeld = p2LeftPointers.isNotEmpty() || p2KeyLeft
        uiP2RightHeld = p2RightPointers.isNotEmpty() || p2KeyRight
        uiP2BrakeHeld = p2BrakePointers.isNotEmpty() || p2KeyBrake
        uiP2BoostHeld = p2BoostPointers.isNotEmpty() || p2KeyBoost
    }

    fun snapshot(settings: EmberSettings): EmberInput {
        return synchronized(lock) {
            val tapLeft = pendingLeftTap.also { pendingLeftTap = false }
            val tapRight = pendingRightTap.also { pendingRightTap = false }
            val tapBoost = pendingBoostTap.also { pendingBoostTap = false }
            val tapBrakeDown = pendingBrakePress.also { pendingBrakePress = false }
            val tapBrakeReleased = pendingBrakeReleasedTap.also { pendingBrakeReleasedTap = false }
            val shiftUpEdge = pendingShiftUp.also { pendingShiftUp = false }
            val shiftDownEdge = pendingShiftDown.also { pendingShiftDown = false }

            val dLeft = leftPointers.isNotEmpty() || keyLeft || tapLeft
            val dRight = rightPointers.isNotEmpty() || keyRight || tapRight
            val digitalTurn = when {
                dLeft && !dRight -> -1.0
                dRight && !dLeft -> 1.0
                else -> 0.0
            }
            val stickTurn = EmberEngine.clamp(analogStickValue.toDouble() * settings.steerSensitivity, -1.0, 1.0)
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
                abs(stickTurn) > 0.0 -> stickTurn
                abs(padTurn) > 0.0 -> padTurn
                else -> tiltTurn
            }

            val brakeNow = brakePointers.isNotEmpty() || keyBrake || padBrake
            val brake = brakeNow || (tapBrakeDown && !tapBrakeReleased)
            val handbrake = handbrakePointers.isNotEmpty() || keyHandbrake || padHandbrake
            val rawBoost = boostPointers.isNotEmpty() || keyBoost || padBoost || tapBoost
            val boost = rawBoost && !brake && !handbrake
            val gas = when {
                brake -> 0.0
                settings.autoThrottle -> 1.0
                gasPointers.isNotEmpty() || keyGas -> 1.0
                padGas > 0f -> padGas.toDouble()
                else -> 0.0
            }
            val analogSteer = digitalTurn == 0.0 && (abs(stickTurn) > 0.0 || abs(padTurn) > 0.0 || settings.tiltEnabled)

            EmberInput(
                turn = turn,
                gas = gas,
                brake = brake,
                boost = boost,
                assist = if (settings.assist) 0.5 else 0.0,
                response = settings.response,
                isAnalogSteer = analogSteer,
                brakeReleasedTap = tapBrakeReleased && !brakeNow,
                handbrake = handbrake,
                shiftUp = shiftUpEdge,
                shiftDown = shiftDownEdge,
                ability = abilityPointers.isNotEmpty() || keyAbility || padAbility,
            )
        }
    }

    fun snapshotPlayer2(settings: EmberSettings): EmberInput {
        return synchronized(lock) {
            val tapBrakeDown = pendingP2BrakePress.also { pendingP2BrakePress = false }
            val tapBrakeReleased = pendingP2BrakeReleasedTap.also { pendingP2BrakeReleasedTap = false }
            val turn = when {
                (p2LeftPointers.isNotEmpty() || p2KeyLeft) && !(p2RightPointers.isNotEmpty() || p2KeyRight) -> -1.0
                (p2RightPointers.isNotEmpty() || p2KeyRight) && !(p2LeftPointers.isNotEmpty() || p2KeyLeft) -> 1.0
                else -> 0.0
            } * settings.steerSensitivity
            val p2BrakeNow = p2BrakePointers.isNotEmpty() || p2KeyBrake
            val brake = p2BrakeNow || (tapBrakeDown && !tapBrakeReleased)
            val boost = (p2BoostPointers.isNotEmpty() || p2KeyBoost) && !brake
            EmberInput(
                turn = EmberEngine.clamp(turn, -1.0, 1.0),
                gas = if (brake) 0.0 else 1.0,
                brake = brake,
                boost = boost,
                assist = if (settings.assist) 0.5 else 0.0,
                response = settings.response,
                isAnalogSteer = false,
                brakeReleasedTap = tapBrakeReleased && !p2BrakeNow,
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
