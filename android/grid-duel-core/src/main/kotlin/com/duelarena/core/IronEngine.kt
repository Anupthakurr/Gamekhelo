package com.duelarena.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

enum class IronMode(val wireName: String) {
    CPU("cpu"),
    VERSUS("versus"),
    PRACTICE("practice"),
}

enum class IronPhase(val wireName: String) {
    INTRO("intro"),
    FIGHT("fight"),
    ROUND("round"),
    DONE("done"),
}

enum class IronPose(val wireName: String) {
    IDLE("idle"),
    WALK("walk"),
    GUARD("guard"),
    JAB("jab"),
    HEAVY("heavy"),
    BURST("burst"),
    HIT("hit"),
    DOWN("down"),
    WIN("win"),
}

enum class IronAttackKind(val wireName: String) {
    JAB("jab"),
    HEAVY("heavy"),
    BURST("burst"),
}

enum class IronEventKind(val wireName: String) {
    WIND("wind"),
    HIT("hit"),
    GUARD("guard"),
    BREAK("break"),
    PARRY("parry"),
    BRACE("brace"),
    EMPTY("empty"),
    GO("go"),
    BELL("bell"),
}

data class IronMoveSpec(
    val windup: Int,
    val active: Int,
    val recovery: Int,
    val damage: Int,
    val reach: Int,
    val travel: Int,
)

data class IronRobotSpec(
    val id: Int,
    val name: String,
    val role: String,
    val serial: String,
    val special: String,
    val colorHex: Int,
    val hp: Int,
    val speed: Double,
    val jab: IronMoveSpec,
    val heavy: IronMoveSpec,
    val burst: IronMoveSpec,
) {
    fun moveFor(kind: IronAttackKind): IronMoveSpec = when (kind) {
        IronAttackKind.JAB -> jab
        IronAttackKind.HEAVY -> heavy
        IronAttackKind.BURST -> burst
    }
}

data class IronInput(
    val move: Double = 0.0,
    val guard: Boolean = false,
    val attack: IronAttackKind? = null,
)

data class IronEvent(
    val kind: IronEventKind,
    val attacker: Int,
    val target: Int,
    val x: Double,
    val y: Double,
    val dir: Int,
    val attackKind: IronAttackKind? = null,
    val actual: Int = 0,
    val big: Boolean = false,
    val hard: Boolean = false,
    val hit: Int = 0,
    val finalHit: Boolean = true,
    val chain: Int = 0,
)

data class IronContact(
    val attacker: IronFighterState,
    val defender: IronFighterState,
    val type: IronPose,
    val damage: Int,
    val hit: Int,
    val finalHit: Boolean,
    val blocked: Boolean,
    val parried: Boolean,
)

data class IronFighterState(
    val id: Int,
    val i: Int,
    val dir: Int,
    var x: Double,
    var v: Double = 0.0,
    var walk: Double = 0.0,
    var pace: Double = 0.0,
    var hp: Int,
    var trail: Double,
    var charge: Double,
    var pose: IronPose = IronPose.IDLE,
    var age: Int = 0,
    var block: Int = 0,
    var parry: Int = 0,
    var lock: Int = 0,
    var stun: Int = 0,
    var flash: Int = 0,
    var hurt: Int = 0,
    var strike: Int = -1,
    var attack: IronMoveSpec? = null,
    var chain: Int = 0,
    var window: Int = 0,
    var queued: IronAttackKind? = null,
    var buffer: Int = 0,
    var last: String = "",
    var guarded: Boolean = false,
    var aiThink: Int = 14 + i * 4,
    var aiGuard: Int = 0,
    var aiWalk: Int = 0,
    var aiTarget: Int = 0,
    var high: Int = 0,
    var damage: Int = 0,
)

data class IronMatchState(
    val ids: List<Int>,
    val mode: IronMode,
    val level: Int,
    var seed: Long,
    val enhancedAi: Boolean = false,
    var round: Int = 0,
    val score: IntArray = intArrayOf(0, 0),
    var tick: Int = 0,
    var elapsed: Int = 0,
    val events: MutableList<IronEvent> = mutableListOf(),
    var champ: Int = -1,
    var p: MutableList<IronFighterState> = mutableListOf(),
    var phase: IronPhase = IronPhase.INTRO,
    var delay: Int = 94,
    var winner: Int = -1,
    var reason: String = "",
    var left: Int = 45 * 60,
    var freeze: Int = 0,
    var reset: Int = 0,
    var clock: Int = 0,
)

/**
 * Pure Kotlin 60 Hz deterministic combat simulation for Iron Circuit (`iron`).
 * Mirrors `iron/engine.js` verbatim, decoupled from rendering, audio, clocks, and input devices.
 */
object IronEngine {
    const val TICK_HZ: Int = 60
    const val DT: Double = 1.0 / 60.0

    val roster: List<IronRobotSpec> = listOf(
        IronRobotSpec(
            id = 0,
            name = "Rivet",
            role = "Boxer",
            serial = "07",
            special = "Pile Driver",
            colorHex = 0xFFFF522B.toInt(),
            hp = 110,
            speed = 4.8,
            jab = IronMoveSpec(6, 4, 12, 7, 201, 16),
            heavy = IronMoveSpec(16, 5, 19, 16, 223, 39),
            burst = IronMoveSpec(14, 6, 24, 31, 236, 115),
        ),
        IronRobotSpec(
            id = 1,
            name = "Anvil",
            role = "Tank",
            serial = "12",
            special = "Fault Line",
            colorHex = 0xFFFFC343.toInt(),
            hp = 124,
            speed = 3.9,
            jab = IronMoveSpec(8, 4, 13, 8, 208, 14),
            heavy = IronMoveSpec(19, 6, 21, 20, 234, 35),
            burst = IronMoveSpec(19, 7, 25, 35, 248, 89),
        ),
        IronRobotSpec(
            id = 2,
            name = "Kestrel",
            role = "Striker",
            serial = "03",
            special = "Flywheel",
            colorHex = 0xFF59D7CA.toInt(),
            hp = 98,
            speed = 5.6,
            jab = IronMoveSpec(5, 4, 10, 6, 194, 20),
            heavy = IronMoveSpec(14, 5, 18, 13, 207, 40),
            burst = IronMoveSpec(12, 19, 22, 10, 212, 98),
        ),
    )

    fun clamp(n: Double, a: Double, b: Double): Double = min(b, max(a, n))
    fun clamp(n: Int, a: Int, b: Int): Int = min(b, max(a, n))

    private fun fighter(id: Int, i: Int, practice: Boolean = false): IronFighterState {
        val spec = roster[id]
        return IronFighterState(
            id = id,
            i = i,
            dir = if (i != 0) -1 else 1,
            x = (if (i != 0) 1.0 else -1.0) * (if (practice) 120.0 else 146.0),
            hp = spec.hp,
            trail = spec.hp.toDouble(),
            charge = if (practice) 100.0 else 30.0,
        )
    }

    fun create(
        ids: List<Int> = listOf(0, 1),
        mode: IronMode = IronMode.CPU,
        level: Int = 1,
        seed: Long = 71L,
        enhancedAi: Boolean = false,
    ): IronMatchState {
        require(ids.size == 2 && ids.all { it in roster.indices } && level in 0..2) {
            "Invalid Iron Circuit duel configuration: ids=$ids level=$level"
        }
        val state = IronMatchState(
            ids = ids.toList(),
            mode = mode,
            level = level,
            seed = seed and 0xFFFFFFFFL,
            enhancedAi = enhancedAi,
        )
        resetRound(state)
        return state
    }

    fun resetRound(r: IronMatchState) {
        r.round++
        r.p = r.ids.mapIndexed { i, id -> fighter(id, i, r.mode == IronMode.PRACTICE) }.toMutableList()
        r.phase = IronPhase.INTRO
        r.delay = if (r.mode == IronMode.PRACTICE) 36 else 94
        r.winner = -1
        r.reason = ""
        r.left = 45 * 60
        r.freeze = 0
        r.reset = 0
        r.clock = 0
        r.elapsed = 0
    }

    fun rand(r: IronMatchState): Double {
        r.seed = ((1664525 * r.seed.toInt()) + 1013904223).toLong() and 0xFFFFFFFFL
        return r.seed.toDouble() / 4294967296.0
    }

    private val thinkSteps = intArrayOf(16, 10, 6)
    private val reactAges = intArrayOf(10, 6, 3)
    private val defendChances = doubleArrayOf(0.19, 0.49, 0.73)
    private val attackChances = doubleArrayOf(0.56, 0.79, 0.93)
    private val heavyChances = doubleArrayOf(0.36, 0.47, 0.52)

    fun ai(r: IronMatchState, i: Int = 1, level: Int = r.level): IronInput {
        if (r.enhancedAi) return aiEnhanced(r, i, level)
        val p = r.p[i]
        val q = r.p[1 - i]
        val d = abs(q.x - p.x)
        val spec = roster[p.id]

        if (p.aiGuard > 0) {
            p.aiGuard--
            return IronInput(guard = true)
        }
        p.aiThink--
        if (p.aiThink > 0) {
            return IronInput(move = p.aiWalk.toDouble())
        }
        val thinkBase = thinkSteps[level]
        p.aiThink = thinkBase + floor(rand(r) * thinkBase).toInt()

        val atk = q.attack
        val reading = atk != null && q.age >= reactAges[level] && q.age < atk.windup + atk.active && d < atk.reach + 40.0
        if (reading && rand(r) < defendChances[level]) {
            p.aiGuard = max(8, atk!!.windup + atk.active - q.age + 3)
            p.aiWalk = 0
            return IronInput(guard = true)
        }

        p.aiWalk = when {
            d > 222.0 -> p.dir
            d < 156.0 && rand(r) < 0.25 -> -p.dir
            else -> 0
        }

        if (p.charge >= 100.0 && d < 315.0 && rand(r) < 0.72) {
            return IronInput(attack = IronAttackKind.BURST)
        }
        if (d < spec.heavy.reach + 26.0 && rand(r) < attackChances[level]) {
            val hard = q.pose == IronPose.GUARD || d > spec.jab.reach + 10.0 || rand(r) < heavyChances[level]
            return IronInput(attack = if (hard) IronAttackKind.HEAVY else IronAttackKind.JAB)
        }
        if (d <= 220.0 && rand(r) < 0.27) {
            p.aiGuard = 12
            p.aiWalk = 0
            return IronInput(guard = true)
        }
        return IronInput(move = p.aiWalk.toDouble())
    }

    private fun aiEnhanced(r: IronMatchState, i: Int, level: Int): IronInput {
        val p = r.p[i]
        val q = r.p[1 - i]
        val d = abs(q.x - p.x)
        val spec = roster[p.id]

        // 1. Continue timed guard / fresh-parry flash without leaking extra idle guard ticks
        if (p.aiGuard > 0) {
            p.aiGuard--
            if (q.attack == null && p.aiGuard > 1) p.aiGuard = 1
            return IronInput(guard = true)
        }

        // 2. Buffer guaranteed Special finisher ONLY when opponent is stunned cleanly for >=14 ticks (e.g., after Parry/Heavy)
        if (p.pose == IronPose.HEAVY && p.attack != null && p.age >= p.attack!!.windup && p.queued == null &&
            p.charge >= 100.0 && level >= 1 && q.stun >= 14 && d <= spec.burst.reach + 20.0
        ) {
            return IronInput(attack = IronAttackKind.BURST)
        }

        // 3. Reflexive defense & parry timing against visible windups (ignores stale aiThink pause)
        val reactAge = when (level) {
            0 -> 7
            1 -> 3
            else -> 1
        }
        val qAtk = q.attack
        if (p.attack == null && p.pose != IronPose.HIT && p.pose != IronPose.DOWN && qAtk != null &&
            q.age >= reactAge && q.age < qAtk.windup + qAtk.active && d <= qAtk.reach + qAtk.travel + 18.0
        ) {
            val ticksToHit = qAtk.windup - q.age
            val isBreakableHold = q.pose == IronPose.HEAVY || (q.id == 1 && q.pose == IronPose.BURST)
            if (ticksToHit > 5) {
                // Against slow Heavy/Fault Line windups: interrupt before Anvil's brace window or bait the last-second parry
                val safeToInterrupt = d <= spec.jab.reach + 6.0 && (q.id != 1 || q.age < 13)
                if (level >= 1 && safeToInterrupt && ticksToHit >= spec.jab.windup + 1 && rand(r) < if (level == 2) 0.65 else 0.42) {
                    return IronInput(attack = IronAttackKind.JAB)
                }
                return IronInput(move = 0.0)
            } else {
                val parryWindowOpen = p.lock == 0 && ticksToHit in 1..4
                val defendChance = when (level) {
                    0 -> 0.38
                    1 -> 0.78
                    else -> 0.94
                }
                if ((parryWindowOpen || !isBreakableHold) && rand(r) < defendChance) {
                    p.aiGuard = if (q.id == 2 && q.pose == IronPose.BURST) {
                        max(5, qAtk.windup + qAtk.active - q.age + 2)
                    } else {
                        min(5, max(2, ticksToHit + 2))
                    }
                    p.aiWalk = 0
                    return IronInput(guard = true)
                }
            }
        }

        // 4. Immediate frame-safe punish on stunned / genuine whiff-recovering / turtle-guarding opponents
        if (p.attack == null && p.pose != IronPose.HIT && p.pose != IronPose.DOWN) {
            val remRecovery = if (qAtk != null && q.age >= qAtk.windup + qAtk.active) {
                qAtk.windup + qAtk.active + qAtk.recovery - q.age
            } else 0
            val recoveringWhiff = qAtk != null && q.strike == -1 && remRecovery >= spec.jab.windup + 1
            val stunRemaining = max(q.stun, q.hurt)
            if (stunRemaining >= spec.jab.windup + 1 || recoveringWhiff) {
                if (p.charge >= 100.0 && d <= spec.burst.reach + spec.burst.travel * 0.55) {
                    return IronInput(attack = IronAttackKind.BURST)
                }
                val safeForHeavy = stunRemaining >= spec.heavy.windup + 2 || (recoveringWhiff && remRecovery >= spec.heavy.windup + 2)
                if (d <= spec.heavy.reach + 14.0 && safeForHeavy) {
                    return IronInput(attack = IronAttackKind.HEAVY)
                }
                if (d <= spec.jab.reach + 12.0) {
                    return IronInput(attack = IronAttackKind.JAB)
                }
            }
            if (level >= 1 && q.pose == IronPose.GUARD && q.age > 5 && d <= spec.heavy.reach + 20.0) {
                if (rand(r) < if (level == 2) 0.90 else 0.65) {
                    if (p.id == 1 && p.charge >= 100.0) return IronInput(attack = IronAttackKind.BURST)
                    return IronInput(attack = IronAttackKind.HEAVY)
                }
            }
        }

        // 5. Tactical think cadence (leaves neutral windows to bait & parry mashing, then pokes passive foes)
        p.aiThink--
        if (p.aiThink > 0) {
            return IronInput(move = p.aiWalk.toDouble())
        }
        val thinkBase = when (level) {
            0 -> 10
            1 -> 6
            else -> 4
        }
        p.aiThink = thinkBase + floor(rand(r) * thinkBase).toInt()

        val strikeRange = spec.jab.reach - 16.0
        p.aiWalk = when {
            d > strikeRange -> p.dir
            d < 158.0 && rand(r) < (if (level == 0) 0.25 else 0.14) -> -p.dir
            else -> 0
        }

        if (p.charge >= 100.0 && d <= spec.burst.reach + 42.0 &&
            rand(r) < (if (level == 0) 0.55 else if (level == 1) 0.85 else 0.95)
        ) {
            return IronInput(attack = IronAttackKind.BURST)
        }
        val aggroChance = when (level) {
            0 -> 0.50
            1 -> 0.56
            else -> 0.52
        }
        if (d <= spec.jab.reach + 4.0 && rand(r) < aggroChance) {
            val useHeavy = q.pose == IronPose.GUARD ||
                rand(r) < (if (level == 0) 0.28 else if (level == 1) 0.20 else 0.14)
            return IronInput(attack = if (useHeavy) IronAttackKind.HEAVY else IronAttackKind.JAB)
        }
        return IronInput(move = p.aiWalk.toDouble())
    }

    private fun enqueue(p: IronFighterState, input: IronInput) {
        val atk = input.attack
        if (atk != null) {
            p.queued = atk
            p.buffer = 11
        }
    }

    private fun emitEvent(
        r: IronMatchState,
        kind: IronEventKind,
        p: IronFighterState,
        q: IronFighterState,
        yOverride: Double? = null,
        attackKind: IronAttackKind? = null,
        actual: Int = 0,
        big: Boolean = false,
        hard: Boolean = false,
        hit: Int = 0,
        finalHit: Boolean = true,
        chain: Int = 0,
    ) {
        r.events.add(
            IronEvent(
                kind = kind,
                attacker = p.i,
                target = q.i,
                x = q.x - p.dir * 45.0,
                y = yOverride ?: if (kind == IronEventKind.BREAK) 173.0 else 205.0,
                dir = p.dir,
                attackKind = attackKind,
                actual = actual,
                big = big,
                hard = hard,
                hit = hit,
                finalHit = finalHit,
                chain = chain,
            ),
        )
    }

    private fun moveFighter(r: IronMatchState, p: IronFighterState, u: IronInput) {
        val spec = roster[p.id]
        p.age++
        p.flash = max(0, p.flash - 1)
        p.hurt = max(0, p.hurt - 1)
        p.parry = max(0, p.parry - 1)
        p.lock = max(0, p.lock - 1)
        if (p.window > 0 && --p.window == 0) p.chain = 0
        if (p.buffer > 0 && --p.buffer == 0) p.queued = null
        if (p.pose == IronPose.HIT && --p.stun <= 0) {
            p.pose = IronPose.IDLE
            p.age = 0
        }

        var stride = 0.0
        val currentAtk = p.attack
        if (currentAtk != null) {
            if (p.age >= currentAtk.windup + currentAtk.active + currentAtk.recovery) {
                p.attack = null
                p.pose = IronPose.IDLE
                p.age = 0
            }
        }

        if (p.attack == null && p.pose != IronPose.HIT && p.pose != IronPose.DOWN) {
            if (u.guard) {
                if (p.pose != IronPose.GUARD) {
                    p.age = 0
                    p.pose = IronPose.GUARD
                    if (p.lock == 0) {
                        p.parry = 6
                        p.lock = 32
                    }
                }
                p.queued = null
                p.buffer = 0
            } else {
                p.parry = 0
                if (p.pose == IronPose.GUARD) {
                    p.pose = IronPose.IDLE
                    p.age = 0
                }
                var atkName = p.queued
                if (atkName == IronAttackKind.BURST && p.charge < 100.0) {
                    p.queued = null
                    p.buffer = 0
                    emitEvent(r, IronEventKind.EMPTY, p, p)
                    atkName = null
                }
                if (atkName != null) {
                    p.queued = null
                    p.buffer = 0
                    p.attack = spec.moveFor(atkName)
                    p.pose = when (atkName) {
                        IronAttackKind.JAB -> IronPose.JAB
                        IronAttackKind.HEAVY -> IronPose.HEAVY
                        IronAttackKind.BURST -> IronPose.BURST
                    }
                    p.age = 0
                    p.strike = -1
                    if (atkName == IronAttackKind.BURST) p.charge = 0.0
                    emitEvent(r, IronEventKind.WIND, p, p, attackKind = atkName)
                } else {
                    stride = clamp(u.move, -1.0, 1.0) * spec.speed
                    if (stride * p.dir < 0.0) stride *= 0.86
                    p.pose = if (abs(stride) > 0.0) IronPose.WALK else IronPose.IDLE
                }
            }
        }

        val activeAtk = p.attack
        if (activeAtk != null) {
            val w = activeAtk.windup
            val start = floor(w * 0.4).toInt()
            val end = w + 1
            if (p.age >= start && p.age < end) {
                stride = p.dir * activeAtk.travel.toDouble() / (end - start)
            }
            if (p.id == 2 && p.pose == IronPose.BURST && p.age > w && p.age < w + 19) {
                stride += p.dir * 3.0
            }
        }

        p.walk += (sign(stride) * p.dir - p.walk) * 0.35
        p.pace += abs(stride) * 0.035
        p.x = clamp(p.x + stride + p.v, -371.0, 371.0)
        p.v *= 0.77
    }

    private fun separate(a: IronFighterState, b: IronFighterState) {
        val overlap = 161.0 - (b.x - a.x)
        if (overlap > 0.0) {
            a.x = clamp(a.x - overlap / 2.0, -371.0, 210.0)
            b.x = a.x + 161.0
        }
    }

    private fun contact(p: IronFighterState, q: IronFighterState): IronContact? {
        val atk = p.attack ?: return null
        if (p.age < atk.windup || p.age >= atk.windup + atk.active || abs(p.x - q.x) > atk.reach) return null
        val multi = p.id == 2 && p.pose == IronPose.BURST
        val part = if (multi) (p.age - atk.windup) / 7 else 0
        if (part == p.strike || (multi && (p.age - atk.windup) % 7 >= 4)) return null
        p.strike = part
        return IronContact(
            attacker = p,
            defender = q,
            type = p.pose,
            damage = atk.damage,
            hit = part,
            finalHit = !multi || part == 2,
            blocked = q.pose == IronPose.GUARD,
            parried = q.pose == IronPose.GUARD && q.parry > 0,
        )
    }

    private fun hurt(q: IronFighterState, frames: Int, force: Double) {
        q.pose = IronPose.HIT
        q.stun = frames
        q.age = 0
        q.attack = null
        q.flash = 6
        q.hurt = frames
        q.v = -q.dir * force
        q.buffer = 0
        q.queued = null
        q.parry = 0
    }

    private fun applyContact(r: IronMatchState, c: IronContact) {
        val p = c.attacker
        val q = c.defender
        val big = c.type == IronPose.BURST
        val hard = c.type == IronPose.HEAVY
        val atkKind = when (c.type) {
            IronPose.HEAVY -> IronAttackKind.HEAVY
            IronPose.BURST -> IronAttackKind.BURST
            else -> IronAttackKind.JAB
        }
        if (c.parried) {
            hurt(p, 23, 5.5)
            q.charge = min(100.0, q.charge + 26.0)
            p.chain = 0
            r.freeze = max(r.freeze, 6)
            emitEvent(r, IronEventKind.PARRY, p, q, attackKind = atkKind)
            return
        }
        val qAtk = q.attack
        if (q.id == 1 && qAtk != null && q.pose != IronPose.JAB && q.age >= 13 && q.age < qAtk.windup && !big && !hard) {
            val chip = floor(c.damage * 0.6).toInt()
            q.hp = max(0, q.hp - chip)
            q.flash = 4
            p.damage += chip
            emitEvent(r, IronEventKind.BRACE, p, q, attackKind = atkKind, actual = chip)
            r.freeze = max(r.freeze, 2)
            return
        }

        val smash = c.blocked && (hard || (big && p.id == 1))
        val actual = if (c.blocked) {
            when {
                smash -> ceil(c.damage * 0.48).toInt()
                big -> ceil(c.damage * 0.18).toInt()
                else -> 0
            }
        } else {
            c.damage
        }

        if (!c.blocked || smash) {
            val stunFrames = when {
                smash -> 24
                !c.finalHit -> 11
                big -> 25
                hard -> 18
                else -> 12
            }
            val pushForce = when {
                !c.finalHit -> 2.3
                big -> 19.0
                hard -> 10.0
                else -> 4.6
            }
            hurt(q, stunFrames, pushForce)
            p.chain = if (p.window > 0) p.chain + 1 else 1
            p.window = 48
            p.high = max(p.high, p.chain)
        } else {
            q.v = -q.dir * (if (big) 7.0 else 2.4)
            q.flash = 3
            p.chain = 0
        }

        q.hp = max(0, q.hp - actual)
        p.damage += actual
        val gainAttacker = when {
            big -> 0.0
            c.blocked && !smash -> 5.0
            hard -> 24.0
            else -> 17.0
        }
        p.charge = min(100.0, p.charge + gainAttacker)
        q.charge = min(100.0, q.charge + (if (c.blocked) 7.0 else ceil(actual * 0.88)))

        val holdFrames = when {
            c.blocked && !smash -> 2
            big && c.finalHit -> 9
            hard -> 6
            else -> 3
        }
        r.freeze = max(r.freeze, holdFrames)
        val kind = when {
            smash -> IronEventKind.BREAK
            c.blocked -> IronEventKind.GUARD
            else -> IronEventKind.HIT
        }
        val impactY = when {
            smash -> 173.0
            c.blocked -> 205.0
            hard -> 196.0
            big -> 185.0
            else -> 211.0
        }
        emitEvent(
            r = r,
            kind = kind,
            p = p,
            q = q,
            yOverride = impactY,
            attackKind = atkKind,
            actual = actual,
            big = big,
            hard = hard,
            hit = c.hit,
            finalHit = c.finalHit,
            chain = p.chain,
        )
    }

    private fun finishRound(r: IronMatchState, timed: Boolean = false) {
        val a = r.p[0]
        val b = r.p[1]
        val diff = a.hp * roster[b.id].hp - b.hp * roster[a.id].hp
        r.winner = if (diff == 0) -1 else if (diff > 0) 0 else 1
        if (r.winner >= 0) r.score[r.winner]++
        r.reason = when {
            diff == 0 -> "DRAW"
            timed -> "TIME"
            else -> "K.O."
        }
        for (fighter in r.p) {
            fighter.pose = when {
                fighter.hp <= 0 -> IronPose.DOWN
                fighter.i == r.winner -> IronPose.WIN
                else -> IronPose.IDLE
            }
            fighter.attack = null
            fighter.age = 0
            fighter.flash = 0
            fighter.walk = 0.0
            fighter.hurt = 0
        }
        r.freeze = 0
        r.phase = IronPhase.ROUND
        r.delay = 126
        r.events.add(IronEvent(IronEventKind.BELL, 0, 0, 0.0, 0.0, 1))
    }

    fun step(r: IronMatchState, left: IronInput = IronInput(), right: IronInput? = null) {
        r.events.clear()
        if (r.phase == IronPhase.DONE) return
        r.tick++
        r.elapsed++
        val a = r.p[0]
        val b = r.p[1]

        if (r.phase == IronPhase.INTRO) {
            if (--r.delay <= 0) {
                r.phase = IronPhase.FIGHT
                r.elapsed = 0
                r.events.add(IronEvent(IronEventKind.GO, 0, 0, 0.0, 0.0, 1))
            }
            return
        }
        if (r.phase == IronPhase.ROUND) {
            for (fighter in r.p) {
                fighter.age++
                fighter.trail += (fighter.hp - fighter.trail) * 0.13
            }
            if (--r.delay <= 0) {
                if (r.score[0] >= 2 || r.score[1] >= 2) {
                    r.champ = r.winner
                    r.phase = IronPhase.DONE
                } else {
                    resetRound(r)
                }
            }
            return
        }
        if (r.reset > 0) {
            if (--r.reset <= 0) {
                r.p = r.ids.mapIndexed { i, id -> fighter(id, i, true) }.toMutableList()
                r.elapsed = 0
            }
            return
        }

        enqueue(a, left)
        if (right != null) enqueue(b, right)
        if (r.freeze > 0) {
            r.freeze--
            return
        }

        val u = right ?: if (r.mode == IronMode.CPU) ai(r) else IronInput()
        if (right == null) enqueue(b, u)

        r.clock++
        for (fighter in r.p) {
            fighter.trail = max(fighter.hp.toDouble(), fighter.trail - 0.86)
        }
        moveFighter(r, a, left)
        moveFighter(r, b, u)
        separate(a, b)

        val first = contact(a, b)
        val second = contact(b, a)
        if (first != null) applyContact(r, first)
        if (second != null) applyContact(r, second)

        if (r.mode == IronMode.PRACTICE) {
            if (b.hp <= 0) {
                b.pose = IronPose.DOWN
                b.age = 0
                r.reset = 57
            }
            a.charge = min(100.0, a.charge + 0.58)
            if (b.hp == roster[b.id].hp && abs(a.x - b.x) > 420.0) b.x -= 1.6
            if (b.hp > 0 && b.pose == IronPose.IDLE && abs(b.x - a.x) > 220.0) b.x -= 1.3
            if (b.hp > 0 && a.window == 0 && b.pose == IronPose.IDLE && r.clock % 4 == 0) {
                b.hp = min(roster[b.id].hp, b.hp + 1)
            }
            return
        }

        r.left = max(0, r.left - 1)
        if (a.hp <= 0 || b.hp <= 0 || r.left <= 0) {
            finishRound(r, timed = a.hp > 0 && b.hp > 0)
        }
    }
}
