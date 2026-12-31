package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin deterministic mountain arcade racing physics engine for Ember Pass.
 * Matches `ember/engine.js` step-for-step with fixed 1/120s simulation ticks.
 */
object EmberEngine {
    const val PHYSICS_VERSION: Int = 1
    const val DT: Double = 1.0 / 120.0

    val tracks: List<EmberTrack> = listOf(
        EmberTrack(0, "Lake Asahi", 2240, "Rolling bends", 0.43, 0.18, 89.0, 46.0, 4.2),
        EmberTrack(1, "Cedar Crest", 2880, "Forest chicanes", 0.48, 0.23, 68.0, 37.0, 6.8),
        EmberTrack(2, "Summit Run", 3640, "Fast switchbacks", 0.56, 0.27, 63.0, 33.0, 8.2),
    )

    fun clamp(x: Double, lo: Double, hi: Double): Double = max(lo, min(hi, x))
    fun sat(x: Double): Double = clamp(x, 0.0, 1.0)
    fun mix(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    fun heading(t: EmberTrack, s: Double): Double {
        val q = sat((s - 12.0) / 135.0) * sat((t.len - s + 30.0) / 145.0)
        return q * (t.a * sin((s - 15.0) / t.l) + t.b * sin((s + 25.0) / t.k) + 0.085 * sin(s / 25.0))
    }

    fun bend(t: EmberTrack, s: Double): Double = (heading(t, s + 1.0) - heading(t, s - 1.0)) * 0.5

    fun height(t: EmberTrack, s: Double): Double =
        t.rise * (sin((s + 109.0) / 142.0) + 0.41 * sin((s - 85.0) / 80.0) + 0.12 * cos((s + 18.0) / 42.0))

    fun makeRoad(t: EmberTrack): List<RoadNode> {
        var x = 0.0
        var z = 0.0
        val data = ArrayList<RoadNode>(t.len + 632)
        for (s in -80..t.len + 550) {
            val a = heading(t, s.toDouble())
            data.add(RoadNode(x = x, z = z, y = height(t, s.toDouble()), a = a, k = bend(t, s.toDouble())))
            x += sin(a)
            z += cos(a)
        }
        return data
    }

    fun at(road: List<RoadNode>, s: Double): RoadNode {
        val f = floor(s)
        val rawIdx = f.toInt() + 80
        val i = rawIdx.coerceIn(0, road.size - 2)
        val u = road[i]
        val v = road[i + 1]
        val q = clamp(s - f, 0.0, 1.0)
        return RoadNode(
            x = mix(u.x, v.x, q),
            y = mix(u.y, v.y, q),
            z = mix(u.z, v.z, q),
            a = mix(u.a, v.a, q),
            k = mix(u.k, v.k, q),
        )
    }

    fun spawn(index: Int): EmberCar = EmberCar(
        index = index,
        s = index * 9.5,
        x = if (index % 2 == 0) -1.56 else 1.56,
    )

    fun newRun(
        track: Int = 0,
        mode: EmberMode = EmberMode.RACE,
        level: Int = 1,
        roadCache: List<RoadNode>? = null,
        carCount: Int = 4,
    ): EmberRun {
        val t = tracks.getOrNull(track) ?: error("Invalid Ember track index: $track")
        val clampedLevel = level.coerceIn(0, 2)
        val count = if (mode == EmberMode.RACE) carCount.coerceIn(2, 6) else 1
        val cars = MutableList(count) { spawn(it) }
        if (cars.size == 1) cars[0].x = 0.0
        val road = roadCache ?: makeRoad(t)
        return EmberRun(
            track = track,
            t = t,
            road = road,
            mode = mode,
            level = clampedLevel,
            cars = cars,
            place = cars.size,
        )
    }

    fun drive(r: EmberRun, p: EmberCar, inputs: EmberInput) {
        val old = p.s
        val cur = bend(r.t, p.s)
        val v = p.v
        val isUser = p.index == 0
        val steer = clamp(inputs.turn, -1.0, 1.0)
        val braking = inputs.brake
        val rate = when (inputs.response) {
            2 -> 17.0
            0 -> 8.0
            else -> 10.0
        }
        val accel = if (braking) 0.0 else sat(inputs.gas)
        val nitro = inputs.boost && !braking && p.nitro > 0.001 && v > 9.0 && p.cool <= 0.0

        p.steer += (steer - p.steer) * (1.0 - exp(-(if (steer == 0.0) 13.0 else rate) * DT))
        p.brake = braking
        p.boost = nitro
        p.surge += ((if (nitro) 1.0 else 0.0) - p.surge) * 7.0 * DT

        if (nitro) {
            p.nitro = max(0.0, p.nitro - DT / 3.6)
            if (p.nitro <= 0.002) p.cool = 1.3
            if (isUser) r.boostTime += DT
        } else if (v > 11.0 && p.cool <= 0.0 && abs(p.x) < 4.65) {
            p.nitro = min(1.0, p.nitro + DT * 0.060 * (1.0 - 0.24 * abs(p.steer)))
        }

        p.cool = max(0.0, p.cool - DT)
        p.impact = max(0.0, p.impact - DT)
        p.effect = max(0.0, p.effect - DT)

        val lateralDemand = cur * v * v
        val off = sat((abs(p.x) - 4.55) / 0.65)
        val grip = if (braking) 17.2 else 14.8
        val help = inputs.assist
        val assist = clamp(lateralDemand * help, -grip, grip)
        val steeringScale = (0.30 + 0.70 * sat(v / 17.0)) * (if (braking) 1.12 else 1.0)
        val lateralForce = clamp(assist + p.steer * 26.0 * steeringScale, -grip * 1.8, grip * 1.8)
        val skid = sat((abs(lateralForce) - grip) / grip)
        p.slide = skid * (0.3 + 0.7 * sat(v / 44.0))
        val restoring = if (isUser) -p.x * 0.42 else 0.0
        p.lat += (lateralForce - lateralDemand + restoring - p.lat * (if (braking) 2.05 else 2.68)) * DT
        val latBound = min(13.0, v * 0.60)
        p.lat = clamp(p.lat, -latBound, latBound)
        p.x += p.lat * DT

        val drag = 0.00273 * v * v
        val engine = (if (nitro) 17.0 else 9.5) * max(accel, if (nitro) 1.0 else 0.0)
        val resistance = 0.62 + drag + off * (1.9 + v * 0.115) +
            (if (braking) 19.0 else 0.0) + p.slide * 3.4 + (if (accel == 0.0 && !nitro) 1.5 else 0.0)
        p.v = clamp(v + (engine - resistance) * DT, 0.0, if (nitro) 71.0 else max(58.0, v))
        if (p.v > 58.0 && !nitro) p.v = max(58.0, p.v - 6.0 * DT)

        if (abs(p.x) > 5.35) {
            val side = sign(p.x)
            if (p.impact <= 0.0 && abs(p.lat) > 0.9) {
                p.v *= 0.84
                p.impact = 0.38
                p.effect = 0.28
            }
            p.lat = -side * max(0.6, abs(p.lat) * 0.33)
            p.x = 5.348 * side
            p.v = max(0.0, p.v - 7.5 * DT)
        }

        p.yaw += (atan2(p.lat, max(9.0, v)) + 0.042 * p.steer * sat(v / 10.0) - p.yaw) * min(1.0, DT * 10.0)
        p.roll += (clamp(-lateralForce * 0.0017, -0.06, 0.06) - p.roll) * DT * 8.0
        p.s += sqrt(max(0.0, p.v * p.v - p.lat * p.lat)) * DT / (1.0 - p.x * cur)

        if (p.finish == 0.0 && p.s >= r.t.len) {
            val denom = p.s - old
            val frac = if (denom == 0.0) 1.0 else (r.t.len - old) / denom
            p.finish = r.time + DT * clamp(frac, 0.0, 1.0)
        }
    }

    private val cpuLookDistances = intArrayOf(0, 15, 32, 52, 76)
    private val cpuTops = doubleArrayOf(44.0, 52.0, 56.0)

    fun cpu(r: EmberRun, p: EmberCar): EmberInput {
        val i = p.index
        var look = 0.0
        for (a in cpuLookDistances) {
            look = max(look, abs(bend(r.t, p.s + a)))
        }
        val top = if (i <= 3) {
            cpuTops[r.level] + (i - 2) * 1.45
        } else {
            cpuTops[r.level] + 2.6 + (i - 4) * 0.7
        }
        val target = min(top, sqrt((16.0 + 6.8 * r.level) / (look + 0.00001))) + 0.55 * sin(p.s * 0.017 + i)
        var lane = (if (i % 2 == 0) -1.6 else 1.6) + 0.80 * sin(p.s * 0.012 + i * 0.93) +
            clamp(105.0 * bend(r.t, p.s + 24.0), -1.05, 1.05)
        var slow = false
        for (q in r.cars) {
            if (q !== p && q.s > p.s && q.s - p.s < 23.0 && abs(q.x - lane) < 2.35) {
                lane = clamp(q.x + (if (q.x >= 0.0) -2.75 else 2.75), -4.15, 4.15)
                if (q.s - p.s < 7.0 && abs(q.x - p.x) < 1.8 && p.v > q.v) slow = true
            }
        }
        val err = lane - p.x
        val turn = clamp((err * 5.0 - p.lat * 1.55 + bend(r.t, p.s) * p.v * p.v * 0.17) / 26.0, -1.0, 1.0)
        val gas = if (slow) 0.0 else sat((target - p.v) * 0.9 + 0.7) * (1.0 - 0.025 * max(0, 3 - i))
        val brake = slow || p.v > target + 2.5
        val boost = r.level == 2 && i == r.cars.lastIndex && look < 0.005 && p.v > 46.0 && r.time > 8.0
        return EmberInput(turn = turn, gas = gas, brake = brake, boost = boost, assist = 0.83)
    }

    fun step(r: EmberRun, userInput: EmberInput) {
        if (r.done) return
        val controls = r.cars.mapIndexed { i, car -> if (i == 0) userInput else cpu(r, car) }
        for (i in r.cars.indices) {
            val p = r.cars[i]
            if (p.finish > 0.0) {
                p.s = min(r.t.len + 160.0, p.s + p.v * DT)
                continue
            }
            drive(r, p, controls[i])
        }
        for (ai in r.cars.indices) {
            val a = r.cars[ai]
            if (a.finish > 0.0) continue
            for (bi in (ai + 1) until r.cars.size) {
                val b = r.cars[bi]
                if (b.finish > 0.0) continue
                val ds = b.s - a.s
                val dx = b.x - a.x
                if (abs(ds) >= 4.24 || abs(dx) >= 2.02) continue
                val f = if (dx == 0.0) 1.0 else sign(dx)
                if (4.24 - abs(ds) < 2.02 - abs(dx)) {
                    val lead = if (ds >= 0.0) b else a
                    val trail = if (lead === a) b else a
                    val rel = max(0.0, trail.v - lead.v)
                    trail.v = max(0.0, trail.v - rel * 0.72)
                    lead.v += 0.28 * rel
                    trail.s = lead.s - 4.245
                    if (rel > 2.0) {
                        a.effect = 0.2
                        b.effect = 0.2
                    }
                } else {
                    val diff = (2.025 - abs(dx)) / 2.0
                    a.x = clamp(a.x - f * diff, -5.35, 5.35)
                    b.x = clamp(b.x + f * diff, -5.35, 5.35)
                    if ((a.lat - b.lat) * f > 0.0) {
                        val avg = (a.lat + b.lat) / 2.0
                        a.lat = avg - f * 1.25
                        b.lat = avg + f * 1.25
                        a.effect = 0.15
                        b.effect = 0.15
                    }
                }
            }
        }
        r.tick++
        r.time = r.tick * DT
        val you = r.cars[0]
        var rank = 1
        for (idx in 1 until r.cars.size) {
            val other = r.cars[idx]
            val ahead = if (you.finish > 0.0) (other.finish > 0.0 && other.finish < you.finish) else (other.s > you.s)
            if (ahead) rank++
        }
        r.place = rank
        if (you.finish > 0.0) r.done = true
    }

    /** Formats seconds into `M:SS.mmm` using integer milliseconds to eliminate rounding ambiguity. */
    fun formatLapMillis(millis: Long): String {
        val safe = max(0L, millis)
        val minutes = safe / 60_000L
        val seconds = (safe / 1000L) % 60L
        val ms = safe % 1000L
        return "$minutes:${seconds.toString().padStart(2, '0')}.${ms.toString().padStart(3, '0')}"
    }

    fun formatLapSeconds(seconds: Double): String = formatLapMillis(kotlin.math.round(seconds * 1000.0).toLong())
}

data class EmberTrack(
    val id: Int,
    val name: String,
    val len: Int,
    val desc: String,
    val a: Double,
    val b: Double,
    val l: Double,
    val k: Double,
    val rise: Double,
)

enum class EmberMode(val wireName: String, val label: String, val description: String) {
    RACE("race", "RACE", "Beat three computer drivers."),
    TIME("time", "TIME TRIAL", "Set your fastest solo time."),
    DUEL("duel", "2 PLAYERS", "Take turns on one device. Fastest time wins."),
}

data class RoadNode(
    val x: Double,
    val z: Double,
    val y: Double,
    val a: Double,
    val k: Double,
)

data class EmberInput(
    val turn: Double = 0.0,
    val gas: Double = 0.0,
    val brake: Boolean = false,
    val boost: Boolean = false,
    val assist: Double = 0.5,
    val response: Int = 1,
)

data class EmberCar(
    val index: Int,
    var s: Double,
    var x: Double,
    var v: Double = 0.0,
    var lat: Double = 0.0,
    var steer: Double = 0.0,
    var yaw: Double = 0.0,
    var roll: Double = 0.0,
    var nitro: Double = 1.0,
    var boost: Boolean = false,
    var surge: Double = 0.0,
    var brake: Boolean = false,
    var heat: Double = 0.0,
    var finish: Double = 0.0,
    var impact: Double = 0.0,
    var cool: Double = 0.0,
    var slide: Double = 0.0,
    var effect: Double = 0.0,
)

data class EmberRun(
    val track: Int,
    val t: EmberTrack,
    val road: List<RoadNode>,
    val mode: EmberMode,
    val level: Int,
    val cars: MutableList<EmberCar>,
    var time: Double = 0.0,
    var tick: Int = 0,
    var done: Boolean = false,
    var place: Int = cars.size,
    var margin: Double = 0.0,
    var boostTime: Double = 0.0,
)

/**
 * Compact RLE-encoded personal ghost replay stored per course and physics version.
 * Re-simulated locally using the exact deterministic `EmberEngine.drive` loop.
 */
@Serializable
data class EmberGhostSpan(
    val ticks: Int,
    val turnMilli: Int,
    val gas: Boolean,
    val brake: Boolean,
    val boost: Boolean,
    val assistMilli: Int = 500,
    val response: Int = 1,
)

@Serializable
data class EmberGhostRecording(
    val physicsVersion: Int = EmberEngine.PHYSICS_VERSION,
    val track: Int,
    val finishMillis: Long,
    val spans: List<EmberGhostSpan>,
)

class EmberGhostBuilder(
    private val track: Int,
) {
    private val spans = mutableListOf<EmberGhostSpan>()
    private var lastTurnMilli = 0
    private var lastGas = false
    private var lastBrake = false
    private var lastBoost = false
    private var lastAssistMilli = 500
    private var lastResponse = 1
    private var count = 0

    fun recordTick(input: EmberInput) {
        val turnMilli = kotlin.math.round(EmberEngine.clamp(input.turn, -1.0, 1.0) * 1000.0).toInt()
        val gas = input.gas > 0.5
        val assistMilli = kotlin.math.round(EmberEngine.clamp(input.assist, 0.0, 1.0) * 1000.0).toInt()
        if (count > 0 &&
            turnMilli == lastTurnMilli &&
            gas == lastGas &&
            input.brake == lastBrake &&
            input.boost == lastBoost &&
            assistMilli == lastAssistMilli &&
            input.response == lastResponse
        ) {
            count++
        } else {
            flush()
            lastTurnMilli = turnMilli
            lastGas = gas
            lastBrake = input.brake
            lastBoost = input.boost
            lastAssistMilli = assistMilli
            lastResponse = input.response
            count = 1
        }
    }

    private fun flush() {
        if (count > 0) {
            spans += EmberGhostSpan(
                ticks = count,
                turnMilli = lastTurnMilli,
                gas = lastGas,
                brake = lastBrake,
                boost = lastBoost,
                assistMilli = lastAssistMilli,
                response = lastResponse,
            )
            count = 0
        }
    }

    fun build(finishMillis: Long): EmberGhostRecording {
        flush()
        return EmberGhostRecording(
            physicsVersion = EmberEngine.PHYSICS_VERSION,
            track = track,
            finishMillis = finishMillis,
            spans = spans.toList(),
        )
    }
}

class EmberGhostPlayer(
    recording: EmberGhostRecording,
) {
    private val spans = recording.spans
    private val run: EmberRun = EmberEngine.newRun(recording.track, EmberMode.TIME, 1)
    private var spanIndex = 0
    private var spanTick = 0

    val car: EmberCar get() = run.cars[0]
    val finished: Boolean get() = run.done

    fun stepToTick(targetTick: Int) {
        while (run.tick < targetTick && !run.done) {
            val span = spans.getOrNull(spanIndex)
            val input = if (span != null) {
                EmberInput(
                    turn = span.turnMilli / 1000.0,
                    gas = if (span.gas) 1.0 else 0.0,
                    brake = span.brake,
                    boost = span.boost,
                    assist = span.assistMilli / 1000.0,
                    response = span.response,
                )
            } else {
                EmberInput(gas = 1.0)
            }
            EmberEngine.step(run, input)
            if (span != null) {
                spanTick++
                if (spanTick >= span.ticks) {
                    spanIndex++
                    spanTick = 0
                }
            }
        }
    }
}
