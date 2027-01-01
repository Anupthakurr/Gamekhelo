package com.duelarena.app.iron

import android.view.KeyEvent
import com.duelarena.core.IronAttackKind
import com.duelarena.core.IronInput

/**
 * Multi-touch pointer & physical keyboard controller for Iron Circuit (`iron`).
 * Guarantees strict per-pointer isolation: releasing or cancelling one pointer NEVER drops
 * another pointer or the opposing player's controls in simultaneous 2 Players mode.
 */
class IronControlState {
    private val lock = Any()
    private val touchPointers = LinkedHashMap<Int, String>() // pointerId -> e.g. "0left", "1heavy"
    private val keyHolds = LinkedHashMap<Int, String>()      // keyCode -> control id
    private val pendingAttacks = arrayOf<IronAttackKind?>(null, null)

    fun isFighterControlId(id: String?): Boolean {
        if (id == null || id.length < 4) return false
        val seat = id[0]
        if (seat != '0' && seat != '1') return false
        return when (id.substring(1)) {
            "left", "right", "guard", "jab", "heavy", "burst" -> true
            else -> false
        }
    }

    fun onPointerDown(pointerId: Int, controlId: String?) {
        synchronized(lock) {
            if (!isFighterControlId(controlId)) return
            val clean = controlId!!
            touchPointers[pointerId] = clean
            triggerStrikeLocked(clean)
        }
    }

    fun onPointerMove(pointerId: Int, controlId: String?) {
        synchronized(lock) {
            if (!touchPointers.containsKey(pointerId)) return
            val prev = touchPointers[pointerId]
            if (controlId == prev) return
            if (isFighterControlId(controlId) && (prev.isNullOrEmpty() || prev[0] == controlId!![0])) {
                touchPointers[pointerId] = controlId!!
                triggerStrikeLocked(controlId)
            } else {
                // Keep pointer bound to idle sentinel until release so another finger's state stays untouched
                touchPointers[pointerId] = ""
            }
        }
    }

    fun onPointerUpOrCancel(pointerId: Int) {
        synchronized(lock) {
            touchPointers.remove(pointerId)
        }
    }

    /**
     * Maps keyboard per spec (`iron/play.js`):
     * - P1: A/D move, S guard, F/G/H jab/heavy/special
     * - P2: Left/Right move, Down guard, J/K/L jab/heavy/special (routes to P1 in CPU/Practice)
     */
    fun onKeyDown(keyCode: Int, isRepeat: Boolean, isVersus: Boolean): Boolean {
        val raw = mapKey(keyCode) ?: return false
        if (isRepeat) return true
        val resolved = if (!isVersus && raw[0] == '1') "0${raw.substring(1)}" else raw
        synchronized(lock) {
            keyHolds[keyCode] = resolved
            triggerStrikeLocked(resolved)
        }
        return true
    }

    fun onKeyUp(keyCode: Int): Boolean {
        if (mapKey(keyCode) == null) return false
        synchronized(lock) {
            keyHolds.remove(keyCode)
        }
        return true
    }

    private fun triggerStrikeLocked(controlId: String) {
        if (controlId.length < 4) return
        val seat = controlId[0] - '0'
        if (seat !in 0..1) return
        val atk = when (controlId.substring(1)) {
            "jab" -> IronAttackKind.JAB
            "heavy" -> IronAttackKind.HEAVY
            "burst" -> IronAttackKind.BURST
            else -> null
        }
        if (atk != null) pendingAttacks[seat] = atk
    }

    fun clearAll() {
        synchronized(lock) {
            touchPointers.clear()
            keyHolds.clear()
            pendingAttacks[0] = null
            pendingAttacks[1] = null
        }
    }

    fun heldSet(): Set<String> = synchronized(lock) {
        val out = HashSet<String>(touchPointers.size + keyHolds.size)
        for (v in touchPointers.values) if (v.isNotEmpty()) out.add(v)
        for (v in keyHolds.values) if (v.isNotEmpty()) out.add(v)
        out
    }

    fun pollTickInputs(isVersus: Boolean): Pair<IronInput, IronInput?> = synchronized(lock) {
        val p1 = consumePlayerInputLocked(0)
        val p2 = if (isVersus) consumePlayerInputLocked(1) else null
        p1 to p2
    }

    private fun consumePlayerInputLocked(seat: Int): IronInput {
        val prefix = if (seat == 0) '0' else '1'
        var left = false
        var right = false
        var guard = false
        for (v in touchPointers.values) {
            if (v.length >= 4 && v[0] == prefix) {
                when (v.substring(1)) {
                    "left" -> left = true
                    "right" -> right = true
                    "guard" -> guard = true
                }
            }
        }
        for (v in keyHolds.values) {
            if (v.length >= 4 && v[0] == prefix) {
                when (v.substring(1)) {
                    "left" -> left = true
                    "right" -> right = true
                    "guard" -> guard = true
                }
            }
        }
        val atk = pendingAttacks[seat]
        pendingAttacks[seat] = null
        val move = (if (right) 1.0 else 0.0) - (if (left) 1.0 else 0.0)
        return IronInput(move = move, guard = guard, attack = atk)
    }

    private fun mapKey(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_A -> "0left"
        KeyEvent.KEYCODE_D -> "0right"
        KeyEvent.KEYCODE_S -> "0guard"
        KeyEvent.KEYCODE_F -> "0jab"
        KeyEvent.KEYCODE_G -> "0heavy"
        KeyEvent.KEYCODE_H -> "0burst"
        KeyEvent.KEYCODE_DPAD_LEFT -> "1left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "1right"
        KeyEvent.KEYCODE_DPAD_DOWN -> "1guard"
        KeyEvent.KEYCODE_J -> "1jab"
        KeyEvent.KEYCODE_K -> "1heavy"
        KeyEvent.KEYCODE_L -> "1burst"
        else -> null
    }
}
