package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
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
    const val PHYSICS_VERSION: Int = 3
    const val DT: Double = 1.0 / 120.0
    const val BREAKWATER_TRACK_ID: Int = 5
    const val FOUNDRY_TRACK_ID: Int = 6
    const val STUNT_TRACK_ID: Int = 7

    val STANDARD_CONFIG = EmberRaceConfig()
    val STUNT_CONFIG = EmberRaceConfig(
        cruiseTopSpeedKmh = 216.0,
        boostTopSpeedKmh = 268.0,
        startingNitro = 1.0,
        boostFullDrainSec = 3.2,
        rampLipHeightM = 1.48,
        rampSlopeMult = 0.145,
        rampUpVelCapMs = 14.8,
        rampGravityMs2 = 8.4,
        airSteerFactor = 0.45,
        rampCleanChargeGain = 0.22,
        rampRoughSpeedKeep = 0.96,
    )
    val BREAKWATER_CONFIG = EmberRaceConfig(
        rollingStartSpeedKmh = 115.0,
        cruiseTopSpeedKmh = 205.0,
        boostTopSpeedKmh = 274.0,
        startingNitro = 0.43,
        boostFullDrainSec = 3.6,
        driftTapWindowMs = 245,
        driftMinSpeedKmh = 65.0,
        driftAssistSec = 0.90,
        exitSlipMinSec = 0.44,
        exitSlipMaxSec = 2.50,
        exitAlignSec = 0.17,
        exitBoostGain = 0.28,
        exitBoostCallout = "EXIT BOOST",
        rampLipHeightM = 1.22,
        rampSlopeMult = 0.125,
        rampUpVelCapMs = 8.3,
        rampGravityMs2 = 17.4,
        airSteerFactor = 0.22,
        rampCleanChargeGain = 0.18,
        rampRoughSpeedKeep = 0.84,
    )

    fun configForTrack(trackId: Int): EmberRaceConfig = when (trackId) {
        BREAKWATER_TRACK_ID -> BREAKWATER_CONFIG
        STUNT_TRACK_ID -> STUNT_CONFIG
        else -> STANDARD_CONFIG
    }

    val tracks: List<EmberTrack> = listOf(
        EmberTrack(0, "Lake Asahi", 2240, "Shaded tunnel · hairpin · open bridge", 0.43, 0.18, 89.0, 46.0, 4.2, hasTunnels = true),
        EmberTrack(1, "Cedar Crest", 2880, "Cedars · dappled light · viaduct", 0.48, 0.23, 68.0, 37.0, 6.8),
        EmberTrack(2, "Summit Run", 3640, "Blue-hour switchbacks · chevrons", 0.56, 0.27, 63.0, 33.0, 9.2),
        EmberTrack(
            id = 3,
            name = "Monsoon Ghats",
            len = 3920,
            desc = "Hairpins · wet slicks · tunnels",
            a = 0.62,
            b = 0.34,
            l = 52.0,
            k = 27.0,
            rise = 11.4,
            extraTurnAmp = 0.14,
            extraTurnPeriod = 17.5,
            hasTunnels = true,
            wetBias = 1.0,
        ),
        EmberTrack(
            id = 4,
            name = "Khardung Ridge",
            len = 4480,
            desc = "High pass · zig-zags · turbo strips",
            a = 0.66,
            b = 0.38,
            l = 47.0,
            k = 23.0,
            rise = 13.8,
            extraTurnAmp = 0.17,
            extraTurnPeriod = 15.0,
            hasTunnels = false,
            wetBias = 0.5,
        ),
        EmberTrack(
            id = BREAKWATER_TRACK_ID,
            name = "Breakwater Sprint",
            len = 1120,
            desc = "115 km/h start · sunset lake · 2 ramps",
            a = 0.0,
            b = 0.0,
            l = 80.0,
            k = 40.0,
            rise = 2.6,
            hasTunnels = false,
            wetBias = 0.0,
        ),
        EmberTrack(
            id = FOUNDRY_TRACK_ID,
            name = "Foundry Quay",
            len = 3400,
            desc = "Harbour cranes · wide curves · warehouse lights",
            a = 0.44,
            b = 0.19,
            l = 76.0,
            k = 39.0,
            rise = 2.8,
            hasTunnels = false,
            wetBias = 0.25,
        ),
        EmberTrack(
            id = STUNT_TRACK_ID,
            name = "Skyline Stunt Bowl",
            len = 1680,
            desc = "Big jumps, low gravity & wide boost pads",
            a = 0.16,
            b = 0.08,
            l = 96.0,
            k = 48.0,
            rise = 4.6,
            hasTunnels = false,
            wetBias = 0.0,
        ),
    )

    val carCatalog: List<EmberCarSpec> = listOf(
        EmberCarSpec(
            id = "gt_ember",
            name = "Ember GT-R",
            subtitle = "House Spec · Balanced Coupe",
            badge = "DEFAULT",
            carClass = EmberCarClass.COUPE,
            shape = EmberBodyShape.TRACK_COUPE,
            skinColors = intArrayOf(0xFFF33E1E.toInt(), 0xFFFF7650.toInt(), 0xFFA7150B.toInt(), 0xFF690F15.toInt(), 0xFFFFAB67.toInt()),
            speedStat = 84, accelStat = 84, gripStat = 84, nitroStat = 84,
            topSpeedMult = 1.00, accelMult = 1.00, gripMult = 1.00, nitroMult = 1.00, offroadShield = 0.00,
            perk = "Balanced mountain GT baseline",
        ),
        EmberCarSpec(
            id = "ferrari_corsa",
            name = "Rosso F80 Corsa",
            subtitle = "Ferrari-Class · Twin-Turbo V8",
            badge = "SCUDERIA",
            carClass = EmberCarClass.SUPERCAR,
            shape = EmberBodyShape.LOW_SUPERCAR,
            skinColors = intArrayOf(0xFFE01B14.toInt(), 0xFFFF5942.toInt(), 0xFF960E09.toInt(), 0xFF5A0806.toInt(), 0xFFFFC15E.toInt()),
            speedStat = 96, accelStat = 94, gripStat = 90, nitroStat = 91,
            topSpeedMult = 1.055, accelMult = 1.06, gripMult = 1.05, nitroMult = 1.06, offroadShield = 0.10,
            perk = "Explosive corner-exit punch & high top speed",
        ),
        EmberCarSpec(
            id = "lambo_toro",
            name = "Toro SVJ V12",
            subtitle = "Lamborghini-Class · AWD Wedge",
            badge = "RAGING V12",
            carClass = EmberCarClass.HYPERCAR,
            shape = EmberBodyShape.HYPER_WEDGE,
            skinColors = intArrayOf(0xFF8CD618.toInt(), 0xFFBDF54A.toInt(), 0xFF52880C.toInt(), 0xFF2B4D06.toInt(), 0xFFFAF0D8.toInt()),
            speedStat = 98, accelStat = 95, gripStat = 87, nitroStat = 94,
            topSpeedMult = 1.065, accelMult = 1.065, gripMult = 1.02, nitroMult = 1.10, offroadShield = 0.15,
            perk = "Razor wedge aero with blistering V12 boost",
        ),
        EmberCarSpec(
            id = "porsche_gt3",
            name = "911 GT3 Weissach",
            subtitle = "Porsche-Class · Flat-6 Track RS",
            badge = "FLAT-6 RS",
            carClass = EmberCarClass.SUPERCAR,
            shape = EmberBodyShape.TRACK_COUPE,
            skinColors = intArrayOf(0xFFECE9DE.toInt(), 0xFFFFFFFF.toInt(), 0xFFAEAA9D.toInt(), 0xFF6B6961.toInt(), 0xFFED421F.toInt()),
            speedStat = 91, accelStat = 92, gripStat = 99, nitroStat = 88,
            topSpeedMult = 1.03, accelMult = 1.045, gripMult = 1.14, nitroMult = 1.03, offroadShield = 0.22,
            perk = "Unmatched hairpin grip — carves tight ghats",
        ),
        EmberCarSpec(
            id = "thar_roxx",
            name = "Thar Roxx 4x4",
            subtitle = "All-Terrain Icon · Tall 4WD Rig",
            badge = "DESI 4x4",
            carClass = EmberCarClass.SUV_4X4,
            shape = EmberBodyShape.BOXY_4X4_SUV,
            skinColors = intArrayOf(0xFFB8241C.toInt(), 0xFFE34636.toInt(), 0xFF7B1410.toInt(), 0xFF222830.toInt(), 0xFFFFD06F.toInt()),
            speedStat = 79, accelStat = 89, gripStat = 95, nitroStat = 86,
            topSpeedMult = 0.96, accelMult = 1.03, gripMult = 1.08, nitroMult = 1.02, offroadShield = 0.86,
            perk = "86% wet slick & gravel resistance — unstoppable off-line",
        ),
        EmberCarSpec(
            id = "scorpio_n",
            name = "Scorpio-N V8",
            subtitle = "Highway Boss · Heavy 4x4 SUV",
            badge = "4XPLOR",
            carClass = EmberCarClass.SUV_4X4,
            shape = EmberBodyShape.BOXY_4X4_SUV,
            skinColors = intArrayOf(0xFF1F4D3F.toInt(), 0xFF397C68.toInt(), 0xFF123027.toInt(), 0xFF0A1D17.toInt(), 0xFFE8DCC4.toInt()),
            speedStat = 82, accelStat = 85, gripStat = 91, nitroStat = 87,
            topSpeedMult = 0.975, accelMult = 1.01, gripMult = 1.05, nitroMult = 1.04, offroadShield = 0.78,
            perk = "Shrugs off potholes, kerbs & monsoon puddles",
        ),
        EmberCarSpec(
            id = "mclaren_apex",
            name = "Apex 765LT Papaya",
            subtitle = "McLaren-Class · Active Carbon Wing",
            badge = "LT AERO",
            carClass = EmberCarClass.SUPERCAR,
            shape = EmberBodyShape.LOW_SUPERCAR,
            skinColors = intArrayOf(0xFFFF6816.toInt(), 0xFFFF984D.toInt(), 0xFFB53D05.toInt(), 0xFF6B2204.toInt(), 0xFFFAF0D8.toInt()),
            speedStat = 95, accelStat = 97, gripStat = 93, nitroStat = 90,
            topSpeedMult = 1.05, accelMult = 1.075, gripMult = 1.08, nitroMult = 1.05, offroadShield = 0.12,
            perk = "Fastest 0–200 acceleration out of chicanes",
        ),
        EmberCarSpec(
            id = "bugatti_w16",
            name = "Chiron W16 Mistral",
            subtitle = "Hyper GT · Quad-Turbo 300+ Club",
            badge = "W16 HYPER",
            carClass = EmberCarClass.HYPERCAR,
            shape = EmberBodyShape.HYPER_WEDGE,
            skinColors = intArrayOf(0xFF164EA4.toInt(), 0xFF3E83E3.toInt(), 0xFF0B2E66.toInt(), 0xFF091A3B.toInt(), 0xFF9CE8FF.toInt()),
            speedStat = 100, accelStat = 96, gripStat = 84, nitroStat = 98,
            topSpeedMult = 1.08, accelMult = 1.07, gripMult = 0.99, nitroMult = 1.14, offroadShield = 0.10,
            perk = "Highest straight-line velocity + sustained nitro",
        ),
        EmberCarSpec(
            id = "skyline_r34",
            name = "Skyline R34 GT-R",
            subtitle = "JDM Legend · ATTESA AWD",
            badge = "NISMO R34",
            carClass = EmberCarClass.COUPE,
            shape = EmberBodyShape.MUSCLE_GT,
            skinColors = intArrayOf(0xFF175AC6.toInt(), 0xFF478BFF.toInt(), 0xFF0D3882.toInt(), 0xFF082252.toInt(), 0xFFFFF1D4.toInt()),
            speedStat = 89, accelStat = 93, gripStat = 94, nitroStat = 92,
            topSpeedMult = 1.02, accelMult = 1.05, gripMult = 1.10, nitroMult = 1.07, offroadShield = 0.30,
            perk = "Laser-sharp mid-corner correction",
        ),
        EmberCarSpec(
            id = "supra_mk5",
            name = "Supra RZ Carbon",
            subtitle = "Drift Coupe · High-Boost Inline-6",
            badge = "RZ TURBO",
            carClass = EmberCarClass.COUPE,
            shape = EmberBodyShape.TRACK_COUPE,
            skinColors = intArrayOf(0xFFEAA02B.toInt(), 0xFFFFCD63.toInt(), 0xFFA4521B.toInt(), 0xFF782807.toInt(), 0xFFFFF1A6.toInt()),
            speedStat = 88, accelStat = 90, gripStat = 88, nitroStat = 96,
            topSpeedMult = 1.015, accelMult = 1.03, gripMult = 1.03, nitroMult = 1.12, offroadShield = 0.18,
            perk = "Rapid nitro recharge on clean drifts",
        ),
        EmberCarSpec(
            id = "mustang_gt",
            name = "Shelby GT500 Track",
            subtitle = "Muscle V8 · Supercharged Torque",
            badge = "V8 MUSCLE",
            carClass = EmberCarClass.MUSCLE,
            shape = EmberBodyShape.MUSCLE_GT,
            skinColors = intArrayOf(0xFF283D6B.toInt(), 0xFF4E6CA8.toInt(), 0xFF182647.toInt(), 0xFF0E162B.toInt(), 0xFFFFFFFF.toInt()),
            speedStat = 92, accelStat = 87, gripStat = 82, nitroStat = 97,
            topSpeedMult = 1.04, accelMult = 1.015, gripMult = 0.96, nitroMult = 1.15, offroadShield = 0.25,
            perk = "Longest nitrous surge & heavy draft resistance",
        ),
        EmberCarSpec(
            id = "aston_amr",
            name = "Vantage AMR Spec",
            subtitle = "British GT · Twin-Turbo V8",
            badge = "AMR PRO",
            carClass = EmberCarClass.COUPE,
            shape = EmberBodyShape.TRACK_COUPE,
            skinColors = intArrayOf(0xFF117078.toInt(), 0xFF57B0AB.toInt(), 0xFF175059.toInt(), 0xFF11303B.toInt(), 0xFFC5F467.toInt()),
            speedStat = 91, accelStat = 88, gripStat = 91, nitroStat = 89,
            topSpeedMult = 1.03, accelMult = 1.02, gripMult = 1.07, nitroMult = 1.04, offroadShield = 0.20,
            perk = "Silky high-speed poise over crests & bridges",
        ),
        EmberCarSpec(
            id = "fortuner_gr",
            name = "Fortuner GR-Sport",
            subtitle = "Full-Size 4x4 · Ladakh Spec",
            badge = "GR 4x4",
            carClass = EmberCarClass.SUV_4X4,
            shape = EmberBodyShape.BOXY_4X4_SUV,
            skinColors = intArrayOf(0xFFF2EBDC.toInt(), 0xFFFFFFFF.toInt(), 0xFFB0A899.toInt(), 0xFF232830.toInt(), 0xFFED421F.toInt()),
            speedStat = 83, accelStat = 85, gripStat = 93, nitroStat = 85,
            topSpeedMult = 0.985, accelMult = 1.015, gripMult = 1.07, nitroMult = 1.01, offroadShield = 0.80,
            perk = "Stable high clearance on rough shoulder shortcuts",
        ),
        EmberCarSpec(
            id = "defender_v8",
            name = "Defender 110 V8",
            subtitle = "Expedition 4x4 · Alpine Armored",
            badge = "OFFROAD V8",
            carClass = EmberCarClass.SUV_4X4,
            shape = EmberBodyShape.BOXY_4X4_SUV,
            skinColors = intArrayOf(0xFF3A4958.toInt(), 0xFF687B8E.toInt(), 0xFF212B36.toInt(), 0xFF141B23.toInt(), 0xFFFFBA4B.toInt()),
            speedStat = 81, accelStat = 84, gripStat = 97, nitroStat = 86,
            topSpeedMult = 0.97, accelMult = 1.01, gripMult = 1.11, nitroMult = 1.02, offroadShield = 0.88,
            perk = "88% mud/slick damping — cuts inner kerbs safely",
        ),
    )

    fun carSpecById(id: String?): EmberCarSpec =
        carCatalog.firstOrNull { it.id == id } ?: carCatalog.first()

    fun clamp(x: Double, lo: Double, hi: Double): Double = max(lo, min(hi, x))
    fun sat(x: Double): Double = clamp(x, 0.0, 1.0)
    fun mix(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    fun defaultLapsForMode(mode: EmberMode): Int = when (mode) {
        EmberMode.DRAG, EmberMode.OPEN_ROAM, EmberMode.RALLY, EmberMode.LONG_DRIVE, EmberMode.ENDURANCE, EmberMode.STUNT_TRIAL, EmberMode.TRAFFIC_RUSH, EmberMode.TIME_BOMB, EmberMode.TANDEM_DRIFT -> 1
        EmberMode.TIME, EmberMode.DUEL, EmberMode.COOP_RELAY, EmberMode.BOSS_RACE, EmberMode.COP_VS_RACER, EmberMode.DEMOLITION -> 2
        else -> 3
    }

    fun localS(t: EmberTrack, s: Double): Double {
        if (t.classicV2 || t.len <= 0 || s < 0.0) return s
        val lap = floor(s / t.len)
        return s - lap * t.len
    }

    fun sectorAt(t: EmberTrack, s: Double): EmberSectorInfo {
        if (t.classicV2) return EmberSectorInfo()
        val u = localS(t, s)
        return when (t.id) {
            0 -> {
                // Lake Asahi: tunnel (620..830m) -> lakeside hairpin (860..1180m) -> open bridge (1200..1620m)
                val tunnel = u in 620.0..830.0
                val hairpin = u in 860.0..1180.0
                val bridge = u in 1200.0..1620.0
                val lakeDir = when {
                    u < 620.0 -> 1
                    u < 1200.0 -> -1
                    else -> 1
                }
                EmberSectorInfo(inTunnel = tunnel, isBridge = bridge, isTimberViaduct = false, isHairpin = hairpin, lakeDir = lakeDir, dappledForest = false)
            }
            1 -> {
                // Cedar Crest: timber viaduct (1520..1860m) + dense dappled cedars
                val bridge = u in 1520.0..1860.0
                val sun = ((u / 130.0).toInt() and 1) == 0
                EmberSectorInfo(inTunnel = false, isBridge = bridge, isTimberViaduct = bridge, isHairpin = false, lakeDir = 0, dappledForest = sun)
            }
            2 -> {
                // Summit Run: blue-hour downhill switchbacks (1760..3120m) + valley mist canyon
                val bridge = u > 140.0 && ((u.toInt() / 460) % 5 == 2)
                val hairpin = u in 1760.0..3120.0
                val dropDir = if ((u.toInt() / 220) % 2 == 0) 1 else -1
                EmberSectorInfo(inTunnel = false, isBridge = bridge, isTimberViaduct = false, isHairpin = hairpin, lakeDir = dropDir, dappledForest = false)
            }
            BREAKWATER_TRACK_ID -> {
                // Breakwater Sprint:
                // 0-300m autumn trees + sweeping left + retaining wall;
                // 300-526m sunset lake bridge & left ramp (380-402m);
                // 526-916m R->L linked bends; 916-1120m right ramp (950-972m) & timing gantry
                val hairpin = u in 120.0..300.0 || u in 526.0..718.0 || u in 752.0..916.0
                val bridge = u in 300.0..526.0
                val lakeDir = if (u >= 250.0) 1 else 0
                EmberSectorInfo(
                    inTunnel = false,
                    isBridge = bridge,
                    isTimberViaduct = false,
                    isHairpin = hairpin,
                    lakeDir = lakeDir,
                    dappledForest = u < 300.0,
                )
            }
            FOUNDRY_TRACK_ID -> {
                val bridge = u in 1620.0..2020.0
                val hairpin = u in 980.0..1280.0
                EmberSectorInfo(
                    inTunnel = false,
                    isBridge = bridge,
                    isTimberViaduct = false,
                    isHairpin = hairpin,
                    lakeDir = 1,
                    dappledForest = false,
                )
            }
            STUNT_TRACK_ID -> {
                EmberSectorInfo(
                    inTunnel = false,
                    isBridge = u in 780.0..960.0,
                    isTimberViaduct = false,
                    isHairpin = false,
                    lakeDir = 0,
                    dappledForest = false,
                )
            }
            else -> {
                val tunnel = t.hasTunnels && u in 280.0..(t.len - 160.0) && ((u.toInt() / 140) % 7 == 3)
                val bridge = !tunnel && t.a > 0.0 && u > 120.0 && ((u.toInt() / 180) % 5 == 2)
                val side = if ((u.toInt() / 160) % 2 != 0) 1 else -1
                EmberSectorInfo(inTunnel = tunnel, isBridge = bridge, isTimberViaduct = false, isHairpin = false, lakeDir = side, dappledForest = false)
            }
        }
    }

    private fun bellBendHeading(u: Double, start: Double, end: Double): Double {
        if (u <= start) return 0.0
        if (u >= end) return 1.0
        val tNorm = (u - start) / (end - start)
        return tNorm - sin(2.0 * PI * tNorm) / (2.0 * PI)
    }

    private fun rawHeadingNoWindow(t: EmberTrack, s: Double): Double {
        if (t.id == BREAKWATER_TRACK_ID) {
            return -0.96 * bellBendHeading(s, 115.0, 305.0) +
                0.92 * bellBendHeading(s, 526.0, 718.0) -
                0.88 * bellBendHeading(s, 752.0, 916.0)
        }
        val extra = if (t.extraTurnAmp > 0.0) t.extraTurnAmp * sin((s + 40.0) / t.extraTurnPeriod) else 0.0
        var h = t.a * sin((s - 15.0) / t.l) + t.b * sin((s + 25.0) / t.k) + 0.085 * sin(s / 25.0) + extra
        if (!t.classicV2) {
            // Lake Asahi sculpted lakeside hairpin immediately exiting the tunnel (860..1160m) + smooth return onto bridge
            if (t.id == 0) {
                val leftEntry = 0.5 * (1.0 + kotlin.math.tanh((s - 935.0) / 52.0))
                val returnSmooth = 0.5 * (1.0 + kotlin.math.tanh((s - 1780.0) / 140.0))
                h -= 0.78 * (leftEntry - returnSmooth)
            } else if (t.id == 2 && s in 1700.0..3200.0) {
                // Summit Run pronounced alpine switchbacks
                val env = sat((s - 1700.0) / 160.0) * sat((3200.0 - s) / 180.0)
                h += 0.34 * env * sin((s - 1700.0) / 48.0)
            }
        }
        return h
    }

    fun heading(t: EmberTrack, s: Double): Double {
        val mirrorSign = if (t.mirrored) -1.0 else 1.0
        if (t.classicV2) {
            val q = sat((s - 12.0) / 135.0) * sat((t.len - s + 30.0) / 145.0)
            if (!t.reversed) return mirrorSign * q * rawHeadingNoWindow(t, s)
            val u = clamp(t.len - s, 0.0, t.len.toDouble())
            return mirrorSign * q * rawHeadingNoWindow(t, u)
        }
        val rem = if (t.len > 0 && s >= 0.0) s - floor(s / t.len) * t.len else s
        val q = if (t.id == BREAKWATER_TRACK_ID) 1.0 else sat((rem - 12.0) / 110.0) * sat((t.len - rem - 12.0) / 110.0)
        val sampleS = if (!t.reversed) rem else clamp(t.len - rem, 0.0, t.len.toDouble())
        return mirrorSign * q * rawHeadingNoWindow(t, sampleS)
    }

    fun bend(t: EmberTrack, s: Double): Double = (heading(t, s + 1.0) - heading(t, s - 1.0)) * 0.5

    fun height(t: EmberTrack, s: Double): Double {
        if (t.classicV2) {
            val sampleS = if (t.reversed) t.len - s else s
            return t.rise * (sin((sampleS + 109.0) / 142.0) + 0.41 * sin((sampleS - 85.0) / 80.0) + 0.12 * cos((sampleS + 18.0) / 42.0))
        }
        val rem = if (t.len > 0 && s >= 0.0) s - floor(s / t.len) * t.len else s
        val qH = sat((rem - 8.0) / 85.0) * sat((t.len - rem - 8.0) / 85.0)
        val sampleS = if (t.reversed) t.len - rem else rem
        return qH * t.rise * (sin((sampleS + 109.0) / 142.0) + 0.41 * sin((sampleS - 85.0) / 80.0) + 0.12 * cos((sampleS + 18.0) / 42.0))
    }

    fun transformTrack(base: EmberTrack, reversed: Boolean, mirrored: Boolean): EmberTrack {
        if (!reversed && !mirrored) return base
        val suffix = buildString {
            if (reversed) append(" · REV")
            if (mirrored) append(" · MIR")
        }
        return base.copy(
            reversed = reversed,
            mirrored = mirrored,
            desc = base.desc + suffix,
        )
    }

    fun trackOfDayForDate(dateKey: String): EmberTrackOfDaySpec {
        // Deterministic FNV-1a style seed so every device computes the exact same daily layout offline & online
        var h = 2166136261L
        for (ch in dateKey) {
            h = (h xor ch.code.toLong()) * 16777619L
            h = h and 0x7FFFFFFFL
        }
        val titles = arrayOf(
            "Zoji La Daily Challenge",
            "Spiti Switchback Trial",
            "Nandi Sunrise Sprint",
            "Rohtang Monsoon Run",
            "Munnar Mist Circuit",
            "Shillong Pine Chase",
        )
        val title = titles[(h % titles.size).toInt()]
        val len = 2400 + (((h shr 3) % 9).toInt() * 200)
        val curve = 60 + (((h shr 6) % 6).toInt() * 10)
        val elev = 45 + (((h shr 9) % 7).toInt() * 12)
        val haz = 1 + ((h shr 12) % 3).toInt()
        val rev = ((h shr 14) and 1L) == 1L
        val mir = ((h shr 15) and 1L) == 1L
        val weather = when (((h shr 16) % 4).toInt()) {
            1 -> EmberWeather.RAIN
            2 -> EmberWeather.FOG
            3 -> EmberWeather.DYNAMIC
            else -> EmberWeather.CLEAR
        }
        val tod = when (((h shr 18) % 3).toInt()) {
            1 -> EmberTimeOfDay.DUSK
            2 -> EmberTimeOfDay.NIGHT
            else -> EmberTimeOfDay.SUNSET
        }
        return EmberTrackOfDaySpec(
            dateKey = dateKey,
            title = title,
            config = EmberCustomTrackConfig(
                id = "totd_$dateKey",
                name = title,
                lengthMeters = len,
                curvinessPct = curve,
                elevationPct = elev,
                hazardDensity = haz,
                hasTunnels = ((h shr 20) and 1L) == 1L,
                hasJumps = true,
                hasShortcuts = true,
                hasCollectibles = true,
                weather = weather.name,
                timeOfDay = tod.name,
            ),
            weather = weather,
            timeOfDay = tod,
            reversed = rev,
            mirrored = mir,
            maxAttempts = 3,
        )
    }

    fun makeTrackFromCustom(cfg: EmberCustomTrackConfig): EmberTrack {
        val len = cfg.lengthMeters.coerceIn(1400, 6000)
        val curveScale = cfg.curvinessPct.coerceIn(25, 130) / 100.0
        val elevScale = cfg.elevationPct.coerceIn(10, 140) / 100.0
        return EmberTrack(
            id = 99,
            name = cfg.name.trim().ifEmpty { "Custom Ghat" }.take(24),
            len = len,
            desc = "Custom · ${len / 1000.0} km",
            a = 0.48 * curveScale,
            b = 0.24 * curveScale,
            l = 58.0,
            k = 30.0,
            rise = 8.4 * elevScale,
            extraTurnAmp = if (cfg.curvinessPct > 85) 0.13 else 0.0,
            extraTurnPeriod = 18.0,
            hasTunnels = cfg.hasTunnels,
            wetBias = cfg.hazardDensity * 0.35,
        )
    }

    fun featuresForTrack(
        t: EmberTrack,
        density: Int = 2,
        includeJumps: Boolean = true,
        includeShortcuts: Boolean = true,
        includeCollectibles: Boolean = true,
        isOffroad: Boolean = false,
        isDrag: Boolean = false,
        isRelay: Boolean = false,
        customPins: List<EmberCustomFeaturePin> = emptyList(),
    ): List<EmberRoadFeature> {
        val flip = if (t.mirrored) -1.0 else 1.0
        if (customPins.isNotEmpty()) {
            return customPins.mapNotNull { pin ->
                val kind = EmberFeatureKind.entries.firstOrNull { it.name == pin.kindName } ?: return@mapNotNull null
                val hw = when (kind) {
                    EmberFeatureKind.CHICANE_BARRIER -> 1.05
                    EmberFeatureKind.JUMP_RAMP -> 1.55
                    EmberFeatureKind.PIT_LANE -> 1.4
                    else -> 1.45
                }
                val len = when (kind) {
                    EmberFeatureKind.CHICANE_BARRIER -> 4.2
                    EmberFeatureKind.PIT_LANE -> 42.0
                    EmberFeatureKind.JUMP_RAMP -> 18.0
                    EmberFeatureKind.WET_SLICK, EmberFeatureKind.GRAVEL_SLIDE -> 20.0
                    else -> 12.0
                }
                EmberRoadFeature(
                    s = pin.sMeters.toDouble().coerceIn(80.0, max(120.0, t.len - 80.0)),
                    x = clamp(pin.laneX.toDouble() * flip, -4.2, 4.2),
                    halfW = hw,
                    length = len,
                    kind = kind,
                )
            }
        }
        if (t.id == BREAKWATER_TRACK_ID) {
            return listOf(
                EmberRoadFeature(s = 380.0, x = -2.25 * flip, halfW = 1.65, length = 22.0, kind = EmberFeatureKind.JUMP_RAMP),
                EmberRoadFeature(s = 950.0, x = 2.25 * flip, halfW = 1.65, length = 22.0, kind = EmberFeatureKind.JUMP_RAMP),
            )
        }
        if (t.id == STUNT_TRACK_ID) {
            return listOf(
                EmberRoadFeature(s = 190.0, x = 0.0, halfW = 1.6, length = 18.0, kind = EmberFeatureKind.BOOST_PAD),
                EmberRoadFeature(s = 260.0, x = 0.0, halfW = 2.2, length = 24.0, kind = EmberFeatureKind.JUMP_RAMP),
                EmberRoadFeature(s = 560.0, x = -1.6 * flip, halfW = 1.6, length = 18.0, kind = EmberFeatureKind.BOOST_PAD),
                EmberRoadFeature(s = 640.0, x = -1.6 * flip, halfW = 2.1, length = 24.0, kind = EmberFeatureKind.JUMP_RAMP),
                EmberRoadFeature(s = 980.0, x = 1.6 * flip, halfW = 1.6, length = 18.0, kind = EmberFeatureKind.BOOST_PAD),
                EmberRoadFeature(s = 1060.0, x = 1.6 * flip, halfW = 2.1, length = 24.0, kind = EmberFeatureKind.JUMP_RAMP),
                EmberRoadFeature(s = 1360.0, x = 0.0, halfW = 1.7, length = 20.0, kind = EmberFeatureKind.BOOST_PAD),
                EmberRoadFeature(s = 1430.0, x = 0.0, halfW = 2.4, length = 26.0, kind = EmberFeatureKind.JUMP_RAMP),
            )
        }
        val out = mutableListOf<EmberRoadFeature>()
        if (isDrag) {
            var ds = 260.0
            while (ds < t.len - 180.0) {
                out += EmberRoadFeature(ds, flip * if ((ds.toInt() / 260) % 2 == 0) -1.6 else 1.6, 1.35, 16.0, EmberFeatureKind.BOOST_PAD)
                ds += 280.0
            }
            return out
        }

        if (isRelay) {
            out += EmberRoadFeature(t.len * 0.50, flip * 2.8, 2.2, 54.0, EmberFeatureKind.PIT_LANE)
        }

        var s = 240.0
        var idx = 0
        while (s < t.len - 200.0) {
            val k = abs(bend(t, s))
            val side = flip * (if (idx % 2 == 0) -2.75 else 2.75)

            // Pit Stop Service Lane every ~1250m on the shoulder
            if (idx > 0 && idx % 6 == 0 && s > 600.0 && s < t.len - 400.0 && (!isRelay || abs(s - t.len * 0.50) > 220.0)) {
                out += EmberRoadFeature(s, flip * 3.65, 1.25, 42.0, EmberFeatureKind.PIT_LANE)
                s += 150.0
                idx++
                continue
            }

            // Collectibles (golden coins / stars along risky lanes)
            if (includeCollectibles && idx % 2 == 1) {
                out += EmberRoadFeature(s - 35.0, -side * 0.9, 1.15, 5.5, EmberFeatureKind.COLLECTIBLE)
            }

            // Shortcuts on sharper curves
            if (includeShortcuts && k > 0.006 && idx % 3 == 1) {
                val insideSign = if (bend(t, s) >= 0.0) 1.0 else -1.0
                out += EmberRoadFeature(s - 15.0, insideSign * 3.9, 1.4, 34.0, EmberFeatureKind.SHORTCUT_ENTRY)
            }

            // Jumps on straight / gentle hill crests
            if (includeJumps && k < 0.0055 && idx % 3 == 2) {
                out += EmberRoadFeature(s, flip * if (idx % 2 == 0) -1.5 else 1.5, 1.45, 9.5, EmberFeatureKind.JUMP_RAMP)
                s += if (density >= 2) 165.0 else 230.0
                idx++
                continue
            }

            when {
                k < 0.0055 -> {
                    out += EmberRoadFeature(
                        s = s,
                        x = flip * if ((idx / 2) % 2 == 0) -1.6 else 1.6,
                        halfW = 1.35,
                        length = 12.0,
                        kind = EmberFeatureKind.BOOST_PAD,
                    )
                    s += if (t.id >= 3 || density >= 3) 185.0 else 255.0
                }
                (isOffroad || t.wetBias > 0.0) && k < 0.0115 -> {
                    out += EmberRoadFeature(
                        s = s,
                        x = side * 0.85,
                        halfW = 2.0,
                        length = 18.0,
                        kind = if (isOffroad || (t.id >= 4 && idx % 2 == 0)) EmberFeatureKind.GRAVEL_SLIDE else EmberFeatureKind.WET_SLICK,
                    )
                    s += 155.0
                }
                t.id >= 1 && density >= 1 -> {
                    out += EmberRoadFeature(
                        s = s,
                        x = side,
                        halfW = 1.05,
                        length = 4.2,
                        kind = EmberFeatureKind.CHICANE_BARRIER,
                    )
                    s += if (t.id >= 3 || density >= 3) 135.0 else 210.0
                }
                else -> s += 190.0
            }
            idx++
        }
        return out
    }

    fun makeRoad(t: EmberTrack, laps: Int = 1): List<RoadNode> {
        val totalLen = t.len * laps.coerceAtLeast(1)
        var x = 0.0
        var z = 0.0
        val data = ArrayList<RoadNode>(totalLen + 632)
        for (s in -80..totalLen + 550) {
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

    fun spawn(
        index: Int,
        carSpec: EmberCarSpec = carCatalog[0],
        isPolice: Boolean = false,
        rivalDriver: EmberRivalDriver? = null,
        rivalHeat: Int = 0,
    ): EmberCar = EmberCar(
        index = index,
        s = index * 9.5,
        totalRoadS = index * 9.5,
        x = if (index % 2 == 0) -1.56 else 1.56,
        spec = carSpec,
        isPolice = isPolice,
        rivalId = rivalDriver?.id,
        rivalName = rivalDriver?.name,
        rivalHeat = rivalHeat,
    )

    fun newRun(
        track: Int = 0,
        mode: EmberMode = EmberMode.RACE,
        level: Int = 1,
        roadCache: List<RoadNode>? = null,
        carCount: Int = 4,
        playerCarId: String = "gt_ember",
        hazardsEnabled: Boolean = false,
        useVariedAi: Boolean = false,
        skillEffectsEnabled: Boolean = false,
        simWearEnabled: Boolean = false,
        weather: EmberWeather = EmberWeather.CLEAR,
        timeOfDay: EmberTimeOfDay = EmberTimeOfDay.SUNSET,
        tuning: EmberTuningConfig = EmberTuningConfig(),
        bodyKit: EmberBodyKit = EmberBodyKit.STOCK,
        customTrack: EmberTrack? = null,
        reversed: Boolean = false,
        mirrored: Boolean = false,
        upgrades: EmberUpgradeLevels = EmberUpgradeLevels(),
        mechanicIds: Set<String> = emptySet(),
        rivalHeats: Map<String, Int> = emptyMap(),
        laps: Int = 0,
        classicHandling: Boolean = false,
        manualShift: Boolean = false,
        rallySetup: EmberRallySetup = EmberRallySetup(),
        rallyDamage: EmberRallyDamageState = EmberRallyDamageState(),
        trafficDensity: EmberTrafficDensity = EmberTrafficDensity.OFF,
        patrolAggression: EmberPatrolAggression = EmberPatrolAggression.STANDARD,
        enduranceSeed: Int = 2027,
        customPins: List<EmberCustomFeaturePin> = emptyList(),
        playerAbilityId: String = EmberDriverAbility.NITRO_SURGE.id,
    ): EmberRun {
        val rawBase = if (mode == EmberMode.STUNT_TRIAL) {
            tracks[STUNT_TRACK_ID]
        } else {
            customTrack ?: tracks.getOrNull(track) ?: error("Invalid Ember track index: $track")
        }
        val continuousMode = mode == EmberMode.OPEN_ROAM || mode == EmberMode.LONG_DRIVE || mode == EmberMode.ENDURANCE || mode == EmberMode.TRAFFIC_RUSH
        val resolvedLaps = if (classicHandling || mode == EmberMode.DRAG || mode == EmberMode.RALLY || mode == EmberMode.STUNT_TRIAL || mode == EmberMode.TIME_BOMB || continuousMode || rawBase.id == BREAKWATER_TRACK_ID) {
            1
        } else if (laps > 0) {
            laps.coerceIn(1, 5)
        } else {
            defaultLapsForMode(mode)
        }
        val cfg = configForTrack(rawBase.id)
        val transformedBase = transformTrack(rawBase, reversed = reversed || rawBase.reversed, mirrored = mirrored || rawBase.mirrored)
            .copy(classicV2 = classicHandling)
        val t = if (mode == EmberMode.DRAG) {
            transformedBase.copy(len = 1050, a = 0.0, b = 0.0, rise = 0.0, extraTurnAmp = 0.0, hasTunnels = false, desc = "1 km Flat Drag Strip")
        } else {
            transformedBase
        }
        val totalDistance = t.len * resolvedLaps
        val clampedLevel = level.coerceIn(0, 2)
        val count = when {
            mode == EmberMode.BOSS_RACE || mode == EmberMode.TANDEM_DRIFT -> 2
            mode == EmberMode.COP_VS_RACER || mode == EmberMode.DEMOLITION -> carCount.coerceIn(4, 6)
            mode == EmberMode.SPLIT_SCREEN -> carCount.coerceIn(2, 6)
            mode == EmberMode.TIME || mode == EmberMode.DUEL || mode == EmberMode.COOP_RELAY || mode == EmberMode.RALLY || mode == EmberMode.ENDURANCE || mode == EmberMode.STUNT_TRIAL || mode == EmberMode.TRAFFIC_RUSH || mode == EmberMode.TIME_BOMB -> 1
            mode == EmberMode.OPEN_ROAM || mode == EmberMode.LONG_DRIVE || mode == EmberMode.SPECTATE_SABOTAGE -> carCount.coerceIn(4, 6)
            else -> carCount.coerceIn(2, 6)
        }
        val playerSpec = if (mode == EmberMode.COP_VS_RACER) carSpecById("defender_v8") else carSpecById(playerCarId)
        val aiPool = carCatalog.filter { it.id != playerSpec.id }
        val cars = MutableList(count) { i ->
            val roamPatrolUnit = (mode == EmberMode.OPEN_ROAM || mode == EmberMode.LONG_DRIVE) &&
                patrolAggression != EmberPatrolAggression.OFF && i == count - 1
            val policeCar = (mode == EmberMode.POLICE_CHASE && i > 0) || (mode == EmberMode.COP_VS_RACER && i == 0) || roamPatrolUnit
            val isBossCar = mode == EmberMode.BOSS_RACE && i == 1
            val rivalDriver = if (isBossCar) {
                EmberRivalDriver("rv_boss", "Apex Boss", "bugatti_w16")
            } else if (i > 0 && !policeCar && mode != EmberMode.SPLIT_SCREEN) {
                EmberWorldCatalog.aiRivals[(i - 1) % EmberWorldCatalog.aiRivals.size]
            } else {
                null
            }
            val heat = if (isBossCar) 88 else rivalDriver?.let { rivalHeats[it.id] ?: 0 } ?: 0
            val spec = when {
                i == 0 -> playerSpec
                isBossCar -> carSpecById("bugatti_w16")
                policeCar -> carSpecById("defender_v8")
                !useVariedAi -> carCatalog[0]
                !classicHandling -> {
                    val rankedPool = aiPool.sortedByDescending { it.topSpeedMult * 1.15 + it.accelMult + it.gripMult }
                    val minMult = when (clampedLevel) {
                        0 -> 0.88
                        1 -> playerSpec.topSpeedMult - 0.025
                        else -> playerSpec.topSpeedMult - 0.005
                    }
                    val competitivePool = rankedPool.filter { it.topSpeedMult >= minMult }.ifEmpty { rankedPool }
                    competitivePool[((i - 1) * 2 + track) % competitivePool.size]
                }
                else -> aiPool[((i - 1) * 3 + track) % aiPool.size]
            }
            val tactic = if (i > 0) EmberRivalTactic.entries[(i - 1) % EmberRivalTactic.entries.size] else EmberRivalTactic.SMOOTH_APEX
            spawn(i, spec, isPolice = policeCar, rivalDriver = rivalDriver, rivalHeat = heat).also { car ->
                car.rivalTactic = tactic
                car.isBoss = isBossCar
                car.abilityId = if (i == 0) playerAbilityId else EmberDriverAbility.entries[i % EmberDriverAbility.entries.size].id
                if (mode == EmberMode.RALLY) {
                    car.nitro = 0.0
                    car.health = (rallyDamage.bodyPct / 100.0).coerceIn(0.35, 1.0)
                    car.tyreHealth = (rallyDamage.tyresPct / 100.0).coerceIn(0.45, 1.0)
                } else if (rawBase.id == BREAKWATER_TRACK_ID && !classicHandling) {
                    car.v = cfg.rollingStartSpeedKmh / 3.6
                    car.nitro = cfg.startingNitro
                    car.gear = 3
                    car.rpmNorm = 0.56f
                }
                if (policeCar && mode != EmberMode.COP_VS_RACER) {
                    if (roamPatrolUnit) {
                        car.s = 260.0
                        car.totalRoadS = 260.0
                        car.x = 2.6
                    } else {
                        // Interceptors spawn behind & slightly offset to hunt player down!
                        car.s = max(0.0, 22.0 - i * 11.0)
                        car.totalRoadS = car.s
                        car.x = if (i % 2 == 0) -2.2 else 2.2
                    }
                }
            }
        }
        if (mode == EmberMode.POLICE_CHASE) {
            cars[0].s = 48.0
            cars[0].totalRoadS = 48.0
            cars[0].x = 0.0
        } else if (mode == EmberMode.COP_VS_RACER) {
            cars[0].s = 0.0; cars[0].totalRoadS = 0.0; cars[0].x = 0.0
            for (i in 1 until cars.size) {
                cars[i].s = 24.0 + i * 16.0
                cars[i].totalRoadS = cars[i].s
                cars[i].x = if (i % 2 == 0) -2.0 else 2.0
            }
        } else if (mode == EmberMode.TANDEM_DRIFT && cars.size >= 2) {
            cars[0].s = 0.0; cars[0].totalRoadS = 0.0; cars[0].x = -1.2
            cars[1].s = 16.0; cars[1].totalRoadS = 16.0; cars[1].x = 1.0
        } else if (mode == EmberMode.SPLIT_SCREEN || mode == EmberMode.DRAG) {
            cars.forEachIndexed { idx, c ->
                c.s = (idx / 2) * 8.5
                c.totalRoadS = c.s
                c.x = if (idx % 2 == 0) -1.65 else 1.65
            }
        } else if (rawBase.id == BREAKWATER_TRACK_ID && !classicHandling) {
            val offsets = doubleArrayOf(0.0, 14.0, 27.0, 41.0, 54.0, 67.0)
            cars.forEachIndexed { idx, c ->
                c.s = offsets.getOrElse(idx) { idx * 13.0 }
                c.totalRoadS = c.s
                c.x = if (cars.size == 1) 0.0 else if (idx % 2 == 0) -1.55 else 1.55
            }
        } else if (cars.size == 1) {
            cars[0].x = 0.0
        }
        val requiredNodes = totalDistance + 632
        val road = if (roadCache != null && roadCache.size >= requiredNodes && !classicHandling && !t.reversed && !t.mirrored && customTrack == null && mode != EmberMode.DRAG && mode != EmberMode.STUNT_TRIAL) {
            roadCache
        } else {
            makeRoad(t, resolvedLaps)
        }
        val baseFeatures = if (hazardsEnabled || t.id >= 3 || mode == EmberMode.COOP_RELAY || mode == EmberMode.SPECTATE_SABOTAGE || mode == EmberMode.STUNT_TRIAL || customPins.isNotEmpty()) {
            featuresForTrack(
                t = t,
                isOffroad = mode == EmberMode.OFFROAD,
                isDrag = mode == EmberMode.DRAG,
                isRelay = mode == EmberMode.COOP_RELAY,
                customPins = customPins,
            )
        } else {
            emptyList()
        }
        val tiledFeatures = if (resolvedLaps <= 1 || baseFeatures.isEmpty()) {
            baseFeatures
        } else {
            val all = ArrayList<EmberRoadFeature>(baseFeatures.size * resolvedLaps)
            for (lapIdx in 0 until resolvedLaps) {
                val shift = lapIdx * t.len.toDouble()
                for (f in baseFeatures) {
                    if (f.kind == EmberFeatureKind.PIT_LANE && mode == EmberMode.COOP_RELAY && lapIdx > 0) continue
                    all += f.copy(s = f.s + shift)
                }
            }
            all
        }
        val startNode = road[80]
        val endLapNode = road.getOrElse(80 + t.len) { road.last() }
        val resolvedTrafficDensity = if (mode == EmberMode.TRAFFIC_RUSH) EmberTrafficDensity.HIGH else trafficDensity
        val mountainRocks = if (!classicHandling && rawBase.id in listOf(1, 2, 3, 4)) {
            MutableList(4) { ri ->
                val rs = 420.0 + ri * ((t.len - 620.0).coerceAtLeast(300.0) / 4.0)
                EmberFallingRock(
                    id = ri + 1,
                    s = rs,
                    x = if (ri % 2 == 0) -2.4 else 2.4,
                    y = 9.0,
                    fallVy = 0.0,
                    active = false,
                )
            }
        } else mutableListOf()
        return EmberRun(
            track = if (mode == EmberMode.STUNT_TRIAL) STUNT_TRACK_ID else track,
            t = t,
            road = road,
            mode = mode,
            level = clampedLevel,
            cars = cars,
            features = tiledFeatures,
            skillEffectsEnabled = skillEffectsEnabled,
            weather = weather,
            timeOfDay = timeOfDay,
            simWearEnabled = simWearEnabled,
            tuning = tuning.clamped(),
            bodyKit = bodyKit,
            reversed = t.reversed,
            mirrored = t.mirrored,
            upgrades = upgrades.clamped(),
            mechanicIds = mechanicIds,
            place = cars.size,
            laps = resolvedLaps,
            totalDistance = totalDistance,
            classicHandling = classicHandling,
            manualShift = manualShift,
            rallySetup = rallySetup,
            rallyDamage = rallyDamage,
            config = cfg,
            lapSpanX = endLapNode.x - startNode.x,
            lapSpanZ = endLapNode.z - startNode.z,
            relayHandoverS = totalDistance * 0.50,
            trafficDensity = resolvedTrafficDensity,
            patrolAggression = patrolAggression,
            trafficCars = if (resolvedTrafficDensity != EmberTrafficDensity.OFF && mode != EmberMode.DRAG && mode != EmberMode.RALLY && mode != EmberMode.STUNT_TRIAL && rawBase.id != BREAKWATER_TRACK_ID && rawBase.id != STUNT_TRACK_ID) {
                EmberM3Systems.deterministicTrafficForSeed(enduranceSeed + t.id * 31, resolvedTrafficDensity, t.len)
            } else mutableListOf(),
            pursuitState = EmberPursuitState(
                phase = if (mode == EmberMode.POLICE_CHASE) EmberPursuitPhase.INTERCEPT else EmberPursuitPhase.PATROL,
                heatLevel = if (mode == EmberMode.POLICE_CHASE) 1 else 0,
            ),
            enduranceState = if (mode == EmberMode.ENDURANCE) EmberEnduranceState(seed = enduranceSeed) else null,
            fallingRocks = mountainRocks,
            timeBombSec = 22.0,
            trafficRushTimerSec = 90.0,
            copTargetCount = if (mode == EmberMode.COP_VS_RACER) max(1, cars.size - 1) else 0,
        )
    }

    fun triggerSabotage(r: EmberRun, kind: EmberSabotageKind, callerName: String? = null) {
        val activeCars = r.cars.filter { !it.eliminated && it.finish == 0.0 }
        val lead = activeCars.maxByOrNull { it.s } ?: r.cars[0]
        val who = callerName?.let { "${it.uppercase()} " } ?: ""
        when (kind) {
            EmberSabotageKind.RAIN_STORM -> {
                r.activeRainSabotageSec = 8.0
                r.lastSabotageLabel = "${who}TRIGGERED MONSOON RAIN!"
            }
            EmberSabotageKind.CROSSWIND_GUST -> {
                r.activeWindSabotageSec = 5.0
                r.windDir = if ((r.tick + r.sabotageVersion) % 2 == 0) 1.0 else -1.0
                r.lastSabotageLabel = "${who}UNLEASHED CROSSWIND!"
            }
            EmberSabotageKind.OIL_SLICK -> {
                val placeS = clamp(lead.s + 68.0, 200.0, max(220.0, r.t.len - 65.0))
                r.dynamicFeatures += EmberRoadFeature(placeS, clamp(lead.x * 0.78, -3.4, 3.4), 2.15, 18.0, EmberFeatureKind.WET_SLICK)
                r.sabotageVersion++
                r.lastSabotageLabel = "${who}DROPPED OIL SLICK!"
            }
            EmberSabotageKind.DROP_BARRIER -> {
                val placeS = clamp(lead.s + 84.0, 200.0, max(220.0, r.t.len - 65.0))
                r.dynamicFeatures += EmberRoadFeature(placeS, clamp(lead.x * 0.85, -3.2, 3.2), 1.05, 4.2, EmberFeatureKind.CHICANE_BARRIER)
                r.sabotageVersion++
                r.lastSabotageLabel = "${who}DROPPED CHICANE BARRIER!"
            }
        }
        r.calloutText = r.lastSabotageLabel
        r.calloutTick = r.tick
    }

    fun captureSnapshot(r: EmberRun): EmberRunSnapshot = EmberRunSnapshot(
        tick = r.tick,
        time = r.time,
        place = r.place,
        elimTimerSec = r.elimTimerSec,
        bustedSec = r.bustedSec,
        cars = r.cars.map {
            EmberCarSnapshotState(
                s = it.s, x = it.x, v = it.v, lat = it.lat, steer = it.steer,
                yaw = it.yaw, roll = it.roll, nitro = it.nitro, boost = it.boost,
                cool = it.cool, health = it.health, tyreHealth = it.tyreHealth,
                fuel = it.fuel, jumpY = it.jumpY, jumpVz = it.jumpVz,
                driftScore = it.driftScore, finish = it.finish, eliminated = it.eliminated,
            )
        },
    )

    fun restoreSnapshot(r: EmberRun, snap: EmberRunSnapshot) {
        r.tick = snap.tick
        r.time = snap.time
        r.place = snap.place
        r.elimTimerSec = snap.elimTimerSec
        r.bustedSec = snap.bustedSec
        r.done = false
        for (i in r.cars.indices) {
            val sc = snap.cars.getOrNull(i) ?: continue
            val c = r.cars[i]
            c.s = sc.s; c.x = sc.x; c.v = sc.v; c.lat = sc.lat; c.steer = sc.steer
            c.yaw = sc.yaw; c.roll = sc.roll; c.nitro = sc.nitro; c.boost = sc.boost
            c.cool = sc.cool; c.health = sc.health; c.tyreHealth = sc.tyreHealth
            c.fuel = sc.fuel; c.jumpY = sc.jumpY; c.jumpVz = sc.jumpVz
            c.driftScore = sc.driftScore; c.finish = sc.finish; c.eliminated = sc.eliminated
        }
    }

    fun drive(r: EmberRun, p: EmberCar, inputs: EmberInput) {
        if (p.eliminated) {
            p.v = max(0.0, p.v - 18.0 * DT)
            p.s += p.v * DT
            return
        }
        val old = p.s
        val cur = bend(r.t, p.s)
        val v = p.v
        val isUser = (p.index == 0 && r.mode != EmberMode.SPECTATE_SABOTAGE) || (r.mode == EmberMode.SPLIT_SCREEN && p.index == 1)
        val spec = p.spec
        val steer = clamp(inputs.turn, -1.0, 1.0)
        val braking = inputs.brake
        val rate = when (inputs.response) {
            2 -> 17.0
            0 -> 8.0
            else -> 10.0
        }
        val accel = if (braking) 0.0 else sat(inputs.gas)
        val outOfFuel = r.simWearEnabled && p.fuel <= 0.01
        val boostAllowed = r.mode != EmberMode.RALLY
        val v3Check = !r.classicHandling
        val nitro = boostAllowed && inputs.boost && !braking && !inputs.handbrake && !outOfFuel && p.nitro > 0.001 && v > 9.0 && p.cool <= 0.0 && (!v3Check || !p.engineOverheated)
        val wasBoosting = p.boost

        p.steer += (steer - p.steer) * (1.0 - exp(-(if (steer == 0.0) 13.0 else rate) * DT))
        p.brake = braking
        p.boost = nitro
        p.surge += ((if (nitro) 1.0 else 0.0) - p.surge) * 7.0 * DT

        if (v3Check) {
            if (nitro) {
                // Perfect Nitro Timing: triggering boost right after an upshift or clean jump landing!
                if (!wasBoosting && p.lastShiftOrLandTick >= 0 && (r.tick - p.lastShiftOrLandTick) <= 42) {
                    p.lastShiftOrLandTick = -999
                    p.nitro = min(1.0, p.nitro + 0.10)
                    p.v = min(74.0, p.v + 3.2)
                    p.exitBoostFlareSec = max(p.exitBoostFlareSec, 0.55)
                    addCombo(r, p, 120, isUser, "PERFECT NITRO! +120")
                }
                p.engineTemp = min(1.0, p.engineTemp + 0.24 * DT)
                if (p.engineTemp >= 1.0 && !p.engineOverheated) {
                    p.engineOverheated = true
                    if (isUser) {
                        r.calloutText = "ENGINE OVERHEATED!"
                        r.calloutTick = r.tick
                    }
                }
            } else {
                val coolRate = if (p.engineOverheated) 0.26 else 0.22
                p.engineTemp = max(0.0, p.engineTemp - coolRate * DT)
                if (p.engineOverheated && p.engineTemp <= 0.40) p.engineOverheated = false
            }
            if (p.comboTimerSec > 0.0) {
                p.comboTimerSec = max(0.0, p.comboTimerSec - DT)
                if (p.comboTimerSec <= 0.0) p.comboMult = 1
            }
        }

        val hasTurboMech = "mech_turbo" in r.mechanicIds
        val hasAeroMech = "mech_aero" in r.mechanicIds
        val hasPitMech = "mech_pit" in r.mechanicIds
        val hasRestorerMech = "mech_restorer" in r.mechanicIds
        val v3 = !r.classicHandling
        val isBreakwater = r.t.id == BREAKWATER_TRACK_ID
        val cfg = r.config
        val sec = sectorAt(r.t, p.s)
        p.inTunnel = sec.inTunnel
        p.onBridge = sec.isBridge
        if (v3) {
            p.exitBoostFlareSec = max(0.0, p.exitBoostFlareSec - DT)
            p.carBumpCooldown = max(0.0, p.carBumpCooldown - DT)
            p.landingCompSec = max(0.0, p.landingCompSec - DT)
        }
        val steerSign = sign(steer).toInt()
        if (v3) {
            if (steerSign == 0 || steerSign != p.lastSteerSign) p.steerHoldSec = 0.0 else p.steerHoldSec += DT
            p.lastSteerSign = steerSign
        }
        val tapFactor = if (!v3 || inputs.isAnalogSteer) 1.0 else (0.56 + 0.44 * sat(p.steerHoldSec / 0.14))
        val speedScale = if (!v3) 1.0 else (1.0 / (1.0 + max(0.0, (v - 25.0) / 36.0) * 0.36))
        val effectiveSteerInput = steer * tapFactor * speedScale

        val tuneNitro = if (isUser) 1.0 + r.tuning.nitroMix * 0.045 + r.upgrades.nitro * 0.04 + (if (hasTurboMech) 0.03 else 0.0) else 1.0
        if (nitro) {
            val drainRate = if (isBreakwater) DT / cfg.boostFullDrainSec else DT / (3.6 * spec.nitroMult * tuneNitro)
            p.nitro = max(0.0, p.nitro - drainRate)
            if (p.nitro <= 0.002) p.cool = if (isBreakwater) 0.8 else 1.3
            if (isUser) r.boostTime += DT
        } else if (v > 11.0 && p.cool <= 0.0 && abs(p.x) < 4.65) {
            val regenTuning = if (isUser) 1.0 - r.tuning.nitroMix * 0.03 else 1.0
            p.nitro = min(1.0, p.nitro + DT * 0.060 * spec.nitroMult * regenTuning * (1.0 - 0.24 * abs(p.steer)))
        }

        if (v3) {
            if (p.prevGas > 0.5 && accel < 0.1 && v > 22.0) p.throttleLiftTick = r.tick
            p.prevGas = accel
            val autoGear = when {
                v < 15.0 -> 1
                v < 27.0 -> 2
                v < 39.0 -> 3
                v < 52.0 -> 4
                else -> 5
            }
            if (r.manualShift && isUser) {
                var g = p.gear.coerceIn(1, 6)
                if (inputs.shiftUp && g < 6) {
                    g++
                    p.gearShiftTick = r.tick
                    p.lastShiftOrLandTick = r.tick
                } else if (inputs.shiftDown && g > 1) {
                    g--
                    p.gearShiftTick = r.tick
                }
                p.gear = g
                val mLow = when (g) { 1 -> 0.0; 2 -> 12.0; 3 -> 22.0; 4 -> 32.0; 5 -> 43.0; else -> 54.0 }
                val mSpan = when (g) { 1 -> 17.5; 2 -> 16.5; 3 -> 16.5; 4 -> 17.0; 5 -> 17.5; else -> 20.0 }
                p.rpmNorm = clamp(0.22 + ((v - mLow) / mSpan) * 0.74, 0.18, 1.00).toFloat()
            } else {
                if (autoGear > p.gear && v > 12.0 && accel > 0.2) {
                    p.gearShiftTick = r.tick
                    p.lastShiftOrLandTick = r.tick
                }
                p.gear = autoGear
                val gearLow = when (autoGear) { 1 -> 0.0; 2 -> 13.5; 3 -> 25.0; 4 -> 37.0; else -> 50.0 }
                val gearSpan = when (autoGear) { 1 -> 16.0; 2 -> 14.5; 3 -> 14.5; 4 -> 15.5; else -> 21.0 }
                p.rpmNorm = clamp(0.24 + ((v - gearLow) / gearSpan) * 0.72, 0.20, 0.99).toFloat()
            }
        }

        p.cool = max(0.0, p.cool - DT)
        p.impact = max(0.0, p.impact - DT)
        p.impactSeverity = max(0.0, p.impactSeverity - DT * 2.2)
        p.effect = max(0.0, p.effect - DT)

        // Track surface / hazard / shortcut / pit / collectible detection along s & x
        var onBoostPad = false
        var onShortcut = false
        var inPitLane = false
        var onRampDeck = false
        var currentRampHeight = 0.0
        var surfaceSlip = 0.0
        var extraDrag = 0.0
        val featureLists = if (r.dynamicFeatures.isEmpty()) listOf(r.features) else listOf(r.features, r.dynamicFeatures)
        for (list in featureLists) for (f in list) {
            val ds = p.s - f.s
            if (ds < -1.0 || ds > f.length) continue
            if (abs(p.x - f.x) > f.halfW + 0.95) continue
            when (f.kind) {
                EmberFeatureKind.BOOST_PAD -> {
                    onBoostPad = true
                    p.nitro = min(1.0, p.nitro + 0.28 * DT * 4.0)
                }
                EmberFeatureKind.WET_SLICK -> if (p.jumpY <= 0.15) {
                    surfaceSlip = max(surfaceSlip, 0.36 * (1.0 - spec.offroadShield))
                    extraDrag = max(extraDrag, 1.4 * (1.0 - spec.offroadShield))
                }
                EmberFeatureKind.GRAVEL_SLIDE -> if (p.jumpY <= 0.15) {
                    surfaceSlip = max(surfaceSlip, 0.28 * (1.0 - spec.offroadShield))
                    extraDrag = max(extraDrag, 2.5 * (1.0 - spec.offroadShield))
                }
                EmberFeatureKind.CHICANE_BARRIER -> if (p.jumpY <= 0.45 && p.impact <= 0.0 && f.s !in r.brokenBarrierKeys) {
                    val hasShield = v3 && p.abilityActiveSec > 0.0 && p.abilityActiveKind == EmberDriverAbility.SHIELD_PULSE.id
                    if (hasShield || (v3 && p.v > 24.0)) {
                        // Destructible barrier: high-speed smash or Shield Pulse shatters barrier into flying debris!
                        r.brokenBarrierKeys.add(f.s)
                        if (!hasShield) p.v *= (0.88 + 0.06 * spec.offroadShield)
                        p.impact = if (hasShield) 0.08 else 0.22
                        p.impactSeverity = if (hasShield) 0.35 else 0.50
                        p.lastHitLocalX = clamp(p.x - f.x, -0.9, 0.9)
                        p.lastHitLocalS = 2.25
                        p.lastHitTick = r.tick
                        p.lastHitIsCar = false
                        p.effect = 0.42
                        addCombo(r, p, 100, isUser, if (hasShield) "SHIELD SMASH +100" else "BARRIER SMASH +100")
                    } else {
                        val away = if (p.x >= f.x) 1.0 else -1.0
                        p.v *= (0.76 + 0.14 * spec.offroadShield)
                        p.lat = away * max(3.4, abs(p.lat) * 0.5 + 2.5)
                        p.x = clamp(f.x + away * (f.halfW + 1.02), -5.2, 5.2)
                        p.impact = 0.45
                        p.impactSeverity = 0.85
                        p.lastHitLocalX = 0.0
                        p.lastHitLocalS = 2.25
                        p.lastHitTick = r.tick
                        p.lastHitIsCar = false
                        p.effect = 0.32
                        if (v3) r.slowMoSec = max(r.slowMoSec, 0.45)
                        if (isUser) p.wallScrapes += 4
                        if (r.simWearEnabled || r.mode == EmberMode.BATTLE || r.mode == EmberMode.POLICE_CHASE) {
                            val wearResist = (if (hasRestorerMech) 0.65 else 1.0) * (1.0 - r.upgrades.armor * 0.12)
                            p.health = max(0.25, p.health - 0.12 * wearResist * (1.0 - spec.offroadShield * 0.5))
                        }
                    }
                }
                EmberFeatureKind.JUMP_RAMP -> if (abs(p.x - f.x) <= f.halfW + 0.25 && ds >= 0.0) {
                    if (isBreakwater || f.length >= 16.0) {
                        // Ride smoothly up the 1.22m ramp deck and launch cleanly at the lip
                        currentRampHeight = max(currentRampHeight, cfg.rampLipHeightM * clamp(ds / f.length, 0.0, 1.0))
                        if (p.jumpVz <= 0.05) {
                            if (v > 14.0 && ds >= f.length - 3.2) {
                                p.jumpVz = clamp(v * cfg.rampSlopeMult, 4.0, cfg.rampUpVelCapMs)
                                p.jumpY = max(p.jumpY, cfg.rampLipHeightM)
                                if (isUser) {
                                    r.calloutText = "AIR LAUNCH!"
                                    r.calloutTick = r.tick
                                }
                            } else {
                                onRampDeck = true
                                p.jumpY = max(p.jumpY, currentRampHeight)
                            }
                        }
                    } else if (p.jumpY <= 0.05 && v > 16.0 && ds < 3.5) {
                        p.jumpVz = clamp(v * 0.20, 4.5, cfg.rampUpVelCapMs)
                        p.jumpY = 0.08
                        if (isUser) {
                            r.calloutText = "BIG AIR JUMP!"
                            r.calloutTick = r.tick
                        }
                    }
                }
                EmberFeatureKind.SHORTCUT_ENTRY -> {
                    onShortcut = true
                }
                EmberFeatureKind.PIT_LANE -> {
                    inPitLane = true
                    val pitSpeedMult = if (hasPitMech) 1.65 else 1.0
                    if (p.tyreHealth < 0.99 || p.health < 0.99 || p.tyrePunctured) p.pitStopsCompleted++
                    p.health = min(1.0, p.health + DT * 0.75 * pitSpeedMult)
                    p.tyreHealth = min(1.0, p.tyreHealth + DT * 0.85 * pitSpeedMult)
                    p.fuel = min(1.0, p.fuel + DT * 0.90 * pitSpeedMult)
                    p.tyrePunctured = false
                    p.engineTemp = max(0.0, p.engineTemp - DT * 0.85)
                    p.engineOverheated = false
                }
                EmberFeatureKind.COLLECTIBLE -> {
                    val fid = f.s.toInt()
                    if (isUser && r.collectedKeys.add(fid)) {
                        p.collectibles++
                        p.nitro = min(1.0, p.nitro + 0.12)
                        r.calloutText = "STAR COLLECTED +25 CREDITS"
                        r.calloutTick = r.tick
                    }
                }
            }
        }

        // Weighty jump ballistic integration & touchdown compression / stability reward
        if (!onRampDeck && (p.jumpY > 0.0 || p.jumpVz != 0.0)) {
            val wasInAir = p.jumpY > 0.15 || p.jumpVz != 0.0
            p.jumpY += p.jumpVz * DT
            p.jumpVz -= cfg.rampGravityMs2 * DT
            if (p.jumpY <= 0.0) {
                p.jumpY = 0.0
                p.jumpVz = 0.0
                p.effect = 0.25
                if (wasInAir) {
                    p.landingCompSec = 0.34
                    p.landingTick = r.tick
                    val stableLanding = abs(p.x) <= 4.35 && abs(p.yaw) <= 0.25 && p.impact <= 0.0
                    p.landingWasClean = stableLanding
                    if (stableLanding) {
                        p.nitro = min(1.0, p.nitro + cfg.rampCleanChargeGain)
                        if (v3) p.lastShiftOrLandTick = r.tick
                        if (isUser) {
                            val pct = kotlin.math.round(cfg.rampCleanChargeGain * 100.0).toInt()
                            addCombo(r, p, 140, true, "CLEAN LANDING +$pct%")
                        }
                    } else {
                        p.v *= cfg.rampRoughSpeedKeep
                        if (isUser) {
                            r.calloutText = "ROUGH LANDING!"
                            r.calloutTick = r.tick
                        }
                    }
                }
            }
        }
        p.activeFeature = when {
            inPitLane -> EmberFeatureKind.PIT_LANE
            onBoostPad -> EmberFeatureKind.BOOST_PAD
            onShortcut -> EmberFeatureKind.SHORTCUT_ENTRY
            surfaceSlip > 0.01 -> EmberFeatureKind.WET_SLICK
            else -> null
        }
        if (inPitLane && isUser && r.tick % 90 == 0) {
            r.calloutText = "PIT CREW SERVICING..."
            r.calloutTick = r.tick
        }

        // Common 4-wheel road surface sample & load-transfer + combined tyre friction circle (identical across Low..High FX)
        val fourWheelSample = if (v3) {
            val wFL = surfaceSampleAt(r.t, p.s + 1.42, p.x - 0.92, r.weather, r.activeRainSabotageSec, p.activeFeature, onShortcut)
            val wFR = surfaceSampleAt(r.t, p.s + 1.42, p.x + 0.92, r.weather, r.activeRainSabotageSec, p.activeFeature, onShortcut)
            val wRL = surfaceSampleAt(r.t, p.s - 1.39, p.x - 0.92, r.weather, r.activeRainSabotageSec, p.activeFeature, onShortcut)
            val wRR = surfaceSampleAt(r.t, p.s - 1.39, p.x + 0.92, r.weather, r.activeRainSabotageSec, p.activeFeature, onShortcut)
            p.wheelWetL = max(wFL.wetness, wRL.wetness)
            p.wheelWetR = max(wFR.wetness, wRR.wetness)
            p.wheelWaterDepth = (wFL.waterDepth + wFR.waterDepth + wRL.waterDepth + wRR.waterDepth) * 0.25
            val centerSample = surfaceSampleAt(r.t, p.s, p.x, r.weather, r.activeRainSabotageSec, p.activeFeature, onShortcut)
            p.surfaceMat = centerSample.material
            val longShift = ((accel - (if (braking) 1.5 else 0.0)) * 0.14).coerceIn(-0.26, 0.26)
            val frontLoad = 0.5 - longShift
            val rearLoad = 0.5 + longShift
            val avgSurfGrip = (wFL.gripMult + wFR.gripMult) * 0.5 * frontLoad + (wRL.gripMult + wRR.gripMult) * 0.5 * rearLoad
            val hydroSlip = p.wheelWaterDepth * sat((v - 16.0) / 48.0) * 0.36
            val hydroDrag = p.wheelWaterDepth * 1.65 * sat(v / 22.0)
            surfaceSlip = max(surfaceSlip, (1.0 - avgSurfGrip * (1.0 - hydroSlip)) * (1.0 - spec.offroadShield * 0.65))
            extraDrag += hydroDrag * (1.0 - spec.offroadShield * 0.5)
            centerSample
        } else {
            p.wheelWetL = 0.0
            p.wheelWetR = 0.0
            p.wheelWaterDepth = 0.0
            null
        }
        val sabotageRain = if (r.activeRainSabotageSec > 0.0) 0.24 else 0.0
        val shieldOn = v3 && p.abilityActiveSec > 0.0 && p.abilityActiveKind == EmberDriverAbility.SHIELD_PULSE.id
        val gripLockOn = v3 && p.abilityActiveSec > 0.0 && p.abilityActiveKind == EmberDriverAbility.GRIP_LOCK.id
        val turboDraftOn = v3 && p.abilityActiveSec > 0.0 && p.abilityActiveKind == EmberDriverAbility.TURBO_DRAFT.id
        if (v3 && p.empSlowSec > 0.0) p.empSlowSec = max(0.0, p.empSlowSec - DT)
        if (v3 && r.mode == EmberMode.DRAG && isUser && !r.dragPerfectLaunchAwarded && r.time in 0.12..0.85 && accel > 0.8 && inputs.boost) {
            r.dragPerfectLaunchAwarded = true
            p.nitro = min(1.0, p.nitro + 0.15)
            p.v = min(74.0, p.v + 2.8)
            addCombo(r, p, 180, true, "PERFECT LAUNCH! +15%")
        }
        val surfaceSlipEff = if (gripLockOn) 0.0 else surfaceSlip
        val weatherWet = (if (gripLockOn) 0.0 else max(
            sabotageRain,
            when (r.weather) {
                EmberWeather.DYNAMIC -> if (((p.s / 550.0).toInt() % 2) == 1) 0.24 else 0.04
                else -> r.weather.wetFactor
            },
        )) * (1.0 - spec.offroadShield * 0.85) * (if (v3 && fourWheelSample != null && fourWheelSample.wetness < 0.45) 0.72 else 1.0)
        if (r.simWearEnabled && !inPitLane) {
            p.fuel = max(0.0, p.fuel - DT * (0.0045 + 0.004 * accel + (if (nitro) 0.006 else 0.0)))
            val tyreMult = if (hasPitMech) 0.55 else 1.0
            p.tyreHealth = max(0.45, p.tyreHealth - DT * tyreMult * (0.002 + 0.018 * p.slide))
        }

        // Drafting / Slipstream detection behind another car (enabled during live gameplay)
        var drafting = false
        if (r.skillEffectsEnabled) {
            for (q in r.cars) {
                if (q !== p && !q.eliminated && q.s - p.s in 4.8..28.0 && abs(q.x - p.x) < 1.38 && p.v > 18.0) {
                    drafting = true
                    if (!nitro) p.nitro = min(1.0, p.nitro + DT * 0.045)
                    break
                }
                // Near-miss skill-charged nitro!
                if (isUser && q !== p && !q.eliminated && q.s in (old - 1.5)..(p.s + 1.5) &&
                    abs(p.x - q.x) in 2.02..2.85 && p.v > q.v + 4.0 && p.v > 24.0
                ) {
                    val nmKey = (q.index * 100000) + (p.s / 80.0).toInt()
                    if (r.nearMissKeys.add(nmKey)) {
                        p.nearMisses++
                        p.nitro = min(1.0, p.nitro + 0.14)
                        addCombo(r, p, 150, true, "NEAR MISS +14% NITRO!")
                    }
                }
            }
        }
        p.isDrafting = drafting

        val lateralDemand = cur * v * v
        val airborne = !onRampDeck && (p.jumpY > 0.05 || p.jumpVz > 0.05)
        val rawOff = sat((abs(p.x) - 4.55) / 0.65)
        val off = if (onShortcut || airborne) 0.0 else rawOff * (1.0 - spec.offroadShield * 0.72)
        val kitGrip = if (isUser) r.bodyKit.gripBonus + r.upgrades.grip * 0.025 + (if (hasAeroMech) 0.04 else 0.0) else 0.0
        val tuneGrip = if (isUser) r.tuning.suspension * 0.035 else 0.0
        val driftModeSlip = if (r.mode == EmberMode.DRIFT || r.mode == EmberMode.TANDEM_DRIFT) 0.86 else 1.0

        // Upgrade handling: Brake-tap-to-drift (<= 245ms release or tap) + 0.9s assisted slide + countersteer recovery
        if (v3) {
            val heldBefore = p.brakeHoldSec
            p.brakeHoldSec = if (braking) heldBefore + DT else 0.0
            val turnMag = abs(steer)
            val minSpeedMs = cfg.driftMinSpeedKmh / 3.6 - 0.12
            if (isBreakwater) {
                val maxTapSec = cfg.driftTapWindowMs / 1000.0
                val releasedWithinWindow = !braking && ((p.prevBraking && heldBefore in DT..(maxTapSec + 1e-6)) || inputs.brakeReleasedTap)
                val inMarkedBend = abs(cur) >= 0.0022 || abs(bend(r.t, p.s + 22.0)) >= 0.0028 || abs(bend(r.t, p.s + 45.0)) >= 0.0038
                if (!airborne && v >= minSpeedMs && turnMag >= 0.25 && inMarkedBend && releasedWithinWindow && !p.driftActive) {
                    p.driftActive = true
                    p.driftDir = sign(steer)
                    p.driftGripFactor = 0.78
                    p.driftAssistSec = cfg.driftAssistSec
                }
            } else {
                val tapEdge = braking && (!p.prevBraking || p.brakeHoldSec <= 0.34)
                val analogTrigger = inputs.isAnalogSteer && braking && turnMag >= 0.42
                val minTurnTrigger = if (inputs.isAnalogSteer) 0.40 else 0.25
                if (!airborne && v > 18.06 && turnMag >= minTurnTrigger && (tapEdge || analogTrigger) && !p.driftActive) {
                    p.driftActive = true
                    p.driftDir = sign(steer)
                    p.driftGripFactor = 0.80
                }
            }
            p.prevBraking = braking
            if (p.driftActive) {
                p.driftAssistSec = max(0.0, p.driftAssistSec - DT)
                val countersteering = steer * p.driftDir < -0.10
                val countersteerFinish = steer * p.driftDir < -0.25 && abs(p.bodySlipRad) < 0.18
                val expiredAssist = isBreakwater && p.driftAssistSec <= 0.0 && abs(steer) < 0.18 && abs(cur) < 0.0055
                val straighteningOut = (abs(steer) < 0.12 && !braking && abs(cur) < 0.0085) || countersteerFinish || expiredAssist
                if (v < 13.5 || airborne || p.impact > 0.30 || straighteningOut) {
                    p.driftActive = false
                    p.driftAssistSec = 0.0
                } else {
                    val targetGrip = if (countersteering) 0.97 else if (isBreakwater) 0.80 else 0.82
                    p.driftGripFactor += (targetGrip - p.driftGripFactor) * min(1.0, DT * 5.5)
                }
            } else {
                p.driftAssistSec = 0.0
                p.driftGripFactor += (1.0 - p.driftGripFactor) * min(1.0, DT * 7.5)
            }
        }

        val handbrakeActive = v3 && inputs.handbrake && !airborne && v > 9.5
        val rallyCompound = if (r.mode == EmberMode.RALLY && isUser) {
            EmberTyreCompound.entries.firstOrNull { it.id == r.rallySetup.tyreCompound } ?: EmberTyreCompound.WET_INTER
        } else null
        val compoundGrip = if (rallyCompound != null && fourWheelSample != null) {
            when (fourWheelSample.material) {
                EmberSurfaceMaterial.DRY_ASPHALT -> rallyCompound.tarmacGrip
                EmberSurfaceMaterial.WET_ASPHALT, EmberSurfaceMaterial.PUDDLE -> rallyCompound.wetGrip
                EmberSurfaceMaterial.GRAVEL, EmberSurfaceMaterial.MUD, EmberSurfaceMaterial.GRASS, EmberSurfaceMaterial.SNOW, EmberSurfaceMaterial.SHOULDER -> rallyCompound.looseGrip
            }
        } else 1.0
        val rallyDiffGrip = if (r.mode == EmberMode.RALLY && isUser) {
            1.0 + (r.rallySetup.suspStiff * -0.015) + (r.rallySetup.diffLock * 0.025) + ((r.rallyDamage.suspensionPct - 100) / 100.0) * 0.14
        } else 1.0
        val frictionCircle = if (v3 && braking && abs(steer) > 0.15) {
            sqrt(max(0.56, 1.0 - 0.26 * sat(abs(steer))))
        } else 1.0
        val handbrakeGrip = if (handbrakeActive) 0.56 else 1.0
        val gripBase = (if (braking || handbrakeActive) 17.2 else 14.8) * p.tyreHealth * (if (v3) p.driftGripFactor else 1.0) * frictionCircle * handbrakeGrip
        val grip = gripBase * (spec.gripMult + kitGrip + tuneGrip) * compoundGrip * rallyDiffGrip * driftModeSlip * (1.0 - surfaceSlipEff) * (1.0 - weatherWet)
        val airFactor = if (airborne) cfg.airSteerFactor else 1.0
        val help = inputs.assist * (if (airborne) airFactor else 1.0) * (if (r.mode == EmberMode.RALLY) 0.45 else 1.0)
        val assist = clamp(lateralDemand * help, -grip, grip)
        val activeSteer = if (v3) clamp(effectiveSteerInput + (p.steer - steer) * 0.18, -1.0, 1.0) else p.steer
        val steeringScale = (0.30 + 0.70 * sat(v / 17.0)) * (if (braking) 1.12 else 1.0) * (if (handbrakeActive) 1.32 else 1.0) * airFactor
        val lateralForce = clamp(assist + activeSteer * 26.0 * steeringScale * (0.95 + 0.05 * spec.gripMult), -grip * 1.8, grip * 1.8)
        val skid = if (airborne) 0.0 else if (handbrakeActive) max(0.68, sat((abs(lateralForce) - grip) / grip)) else sat((abs(lateralForce) - grip) / grip)
        val driftVisualSkid = if (v3 && p.driftActive) max(skid, 0.55) else skid
        p.slide = driftVisualSkid * (0.3 + 0.7 * sat(v / 44.0))

        // Drifting score & skill-charged nitro
        if (r.skillEffectsEnabled && !airborne && p.slide > 0.24 && v > 19.0) {
            val ptsPerTick = p.slide * (v / 16.0) * 1.8 * DT * 60.0
            p.driftScore += ptsPerTick
            p.nitro = min(1.0, p.nitro + p.slide * 0.055 * DT)
            if (isUser && p.driftScore.toInt() / 450 > (p.driftScore - ptsPerTick).toInt() / 450) {
                r.calloutText = "DRIFT CHAIN ${p.driftScore.toInt()} PTS"
                r.calloutTick = r.tick
            }
        }

        val windForce = if (r.activeWindSabotageSec > 0.0 && !airborne) r.windDir * 5.8 else 0.0
        val puncturePull = if (v3 && p.tyrePunctured && !airborne) 1.85 else 0.0
        val restoring = if (isUser) -p.x * 0.42 else 0.0
        val latDamp = if (airborne) 3.4 else if (braking) 2.05 else if (v3 && p.driftActive) 2.28 else 2.68
        p.lat += (lateralForce - lateralDemand + restoring + windForce + puncturePull - p.lat * latDamp) * DT
        val latBound = min(13.0, v * 0.60)
        p.lat = clamp(p.lat, -latBound, latBound)
        p.x += p.lat * DT

        val kitSpeed = if (isUser) r.bodyKit.speedBonus + r.upgrades.engine * 0.015 + (if (hasAeroMech) 0.025 else 0.0) else 0.0
        val tuneSpeed = if (isUser) r.tuning.gearRatio * 0.025 else 0.0
        val tuneAccel = if (isUser) -r.tuning.gearRatio * 0.025 + r.upgrades.engine * 0.015 + (if (hasTurboMech) 0.025 else 0.0) else 0.0
        val punctureSpeedMult = if (v3 && p.tyrePunctured) 0.78 else 1.0
        val damageMult = (if (r.simWearEnabled || r.mode == EmberMode.BATTLE) (0.78 + 0.22 * p.health) else 1.0) * punctureSpeedMult
        val empMult = if (v3 && p.empSlowSec > 0.0) 0.72 else 1.0
        val draftBonus = if (drafting || turboDraftOn) 1.09 else 1.0
        val fuelCapMult = if (outOfFuel) 0.55 else 1.0
        val topNormal = (if (isBreakwater) {
            (cfg.cruiseTopSpeedKmh / 3.6) * clamp(0.97 + (spec.topSpeedMult - 1.0) * 0.45, 0.96, 1.04) * (1.0 + kitSpeed * 0.5 + tuneSpeed * 0.5) * damageMult * draftBonus * fuelCapMult
        } else {
            58.0 * (spec.topSpeedMult + kitSpeed + tuneSpeed) * damageMult * draftBonus * fuelCapMult
        }) * empMult
        val topBoost = (if (isBreakwater) {
            (cfg.boostTopSpeedKmh / 3.6) * clamp(0.98 + (spec.topSpeedMult - 1.0) * 0.35, 0.97, 1.03) * (1.0 + kitSpeed * 0.4 + tuneSpeed * 0.4) * (if (onBoostPad) 1.04 else 1.0) * draftBonus
        } else {
            71.0 * (spec.topSpeedMult + kitSpeed + tuneSpeed) * (if (onBoostPad) 1.05 else 1.0) * draftBonus
        }) * empMult
        val draftDrag = if (drafting) 0.72 else 1.0
        val drag = (0.00273 / (spec.topSpeedMult * spec.topSpeedMult)) * v * v * draftDrag
        val boostThrust = (if (isBreakwater) 21.8 else 17.0) * (spec.accelMult + tuneAccel) * (0.92 + 0.08 * spec.nitroMult)
        val normalThrust = (if (isBreakwater) 11.4 else 9.5) * (spec.accelMult + tuneAccel)
        val manualRevCut = if (r.manualShift && isUser && p.rpmNorm >= 0.995f) 0.15 else 1.0
        val rallyEngineHealth = if (r.mode == EmberMode.RALLY && isUser) (0.72 + 0.28 * (r.rallyDamage.enginePct / 100.0)) else 1.0
        val brakeBiasFactor = if (r.mode == EmberMode.RALLY && isUser) (1.0 + r.rallySetup.brakeBias * 0.04) else 1.0
        val engine = if (airborne) 0.0 else (if (nitro || onBoostPad) boostThrust else normalThrust) * max(accel, if (nitro || onBoostPad) 1.0 else 0.0) * manualRevCut * rallyEngineHealth * (if (outOfFuel) 0.5 else 1.0)
        val pitCap = if (inPitLane) min(topNormal, 32.0) else topBoost
        val driftDrag = when {
            handbrakeActive -> 3.8 + p.slide * 2.4
            v3 && p.driftActive && p.driftAssistSec > 0.0 -> p.slide * 0.45
            v3 && p.driftActive && abs(cur) < 0.007 -> p.slide * 4.4
            else -> p.slide * 3.4
        }
        val engineBrakeDrag = if (r.manualShift && isUser && accel < 0.1 && p.rpmNorm > 0.85f) 3.2 else 0.0
        val resistance = 0.62 + drag + extraDrag + engineBrakeDrag + off * (1.9 + v * 0.115) +
            (if (braking) 19.0 * brakeBiasFactor * (1.0 - weatherWet * 0.55) * (1.0 - p.wheelWaterDepth * 0.35) else 0.0) + driftDrag + (if (accel == 0.0 && !nitro && !onBoostPad) 1.5 else 0.0)
        p.v = clamp(p.v + (engine - resistance) * DT, 0.0, min(pitCap, if (nitro || onBoostPad) topBoost else max(topNormal, p.v)))
        if (p.v > topNormal && !nitro && !onBoostPad) p.v = max(topNormal, p.v - 6.0 * DT)

        if (abs(p.x) > 5.35) {
            val side = sign(p.x)
            if (p.impact <= 0.0 && abs(p.lat) > 0.9) {
                p.v *= 0.84
                p.impact = 0.38
                p.impactSeverity = clamp(abs(p.lat) / 6.5, 0.28, 0.82)
                p.lastHitLocalX = side * 1.05
                p.lastHitLocalS = 0.0
                p.lastHitTick = r.tick
                p.lastHitIsCar = false
                p.effect = 0.28
                p.cornerDisqualified = true
                if (isUser) p.wallScrapes += 2
                if (r.simWearEnabled || r.mode == EmberMode.BATTLE) {
                    val wearResist = (if (hasRestorerMech) 0.65 else 1.0) * (1.0 - r.upgrades.armor * 0.12)
                    p.health = max(0.25, p.health - 0.05 * wearResist)
                }
            }
            p.lat = -side * max(0.6, abs(p.lat) * 0.33)
            p.x = 5.348 * side
            p.v = max(0.0, p.v - 7.5 * DT)
        }

        if (!v3) {
            p.yaw += (atan2(p.lat, max(9.0, v)) + 0.042 * p.steer * sat(v / 10.0) - p.yaw) * min(1.0, DT * 10.0)
        } else {
            val velAngle = atan2(p.lat, max(6.0, p.v))
            val targetSlipRad = when {
                handbrakeActive && abs(steer) > 0.12 -> sign(steer) * clamp(0.32 + abs(steer) * 0.16, 0.20, 0.46)
                p.driftActive -> {
                    val counterReduce = if (steer * p.driftDir < -0.1) (1.0 - abs(steer) * 0.65) else 1.0
                    p.driftDir * clamp((0.20 + abs(steer) * 0.20 + abs(cur) * 8.0) * counterReduce, 0.10, 0.45)
                }
                skid > 0.35 && abs(steer) > 0.25 -> sign(steer) * clamp(skid * 0.24, 0.0, 0.28)
                else -> 0.0
            }
            val slipRate = if (airborne) 1.4 else if (p.driftActive) 7.5 else 11.0
            p.bodySlipRad += (targetSlipRad - p.bodySlipRad) * min(1.0, DT * slipRate)
            p.yaw = velAngle + p.bodySlipRad

            // Exit Boost corner tracking: 0.45-2.5s @ 8-28 deg, then < 5 deg for 0.2s on road without strikes/spin
            val absSlipDeg = abs(p.bodySlipRad) * (180.0 / PI)
            val onRoadValid = abs(p.x) <= 4.75 && !airborne && p.v > 15.0
            if (!onRoadValid || absSlipDeg > 34.0 || p.impact > 0.30 || p.carBumpCooldown > 0.0) {
                p.cornerDisqualified = true
                p.cornerSlipSec = 0.0
                p.straighteningSec = 0.0
                p.cornerPeakBend = 0.0
            } else {
                if (absSlipDeg in 8.0..28.0) {
                    if (!p.cornerDisqualified) {
                        p.cornerSlipSec += DT
                        p.straighteningSec = 0.0
                        p.slipGapGraceSec = 0.25
                        p.cornerPeakBend = max(p.cornerPeakBend, abs(cur))
                    }
                } else if (absSlipDeg < 5.0) {
                    if (!p.cornerDisqualified && p.cornerSlipSec > cfg.exitSlipMinSec && p.cornerSlipSec <= cfg.exitSlipMaxSec) {
                        p.straighteningSec += DT
                        if (p.straighteningSec >= cfg.exitAlignSec) {
                            val minCornerBend = if (isBreakwater) 0.0022 else 0.0045
                            if (p.cornerPeakBend >= minCornerBend && (p.s - p.lastExitBoostS) >= 115.0) {
                                p.nitro = min(1.0, p.nitro + cfg.exitBoostGain)
                                p.exitBoostFlareSec = 0.65
                                p.exitBoostEventTick = r.tick
                                p.cleanCornerExits++
                                p.lastExitBoostS = p.s
                                if (isUser) {
                                    r.calloutText = cfg.exitBoostCallout
                                    r.calloutTick = r.tick
                                }
                            }
                            p.cornerSlipSec = 0.0
                            p.straighteningSec = 0.0
                            p.cornerPeakBend = 0.0
                        }
                    } else {
                        p.straighteningSec += DT
                        if (p.straighteningSec >= 0.25) {
                            p.cornerSlipSec = 0.0
                            p.cornerPeakBend = 0.0
                            p.cornerDisqualified = false
                        }
                    }
                } else {
                    // 5..8 deg unwind transition band
                    p.slipGapGraceSec = max(0.0, p.slipGapGraceSec - DT)
                    if (p.slipGapGraceSec <= 0.0 && absSlipDeg < 8.0) {
                        p.cornerSlipSec = 0.0
                        p.cornerPeakBend = 0.0
                    }
                    if (p.cornerSlipSec > 2.50) {
                        p.cornerDisqualified = true
                        p.cornerSlipSec = 0.0
                    }
                }
            }
        }
        p.roll += (clamp(-lateralForce * 0.0017, -0.06, 0.06) - p.roll) * DT * 8.0
        if (isUser && p.impact <= 0.05 && p.carBumpCooldown <= 0.0 && abs(p.x) <= 4.75) {
            val cleanKmh = kotlin.math.round(p.v * 3.6).toInt()
            if (cleanKmh > p.maxCleanSpeedKmh) p.maxCleanSpeedKmh = cleanKmh
        }
        val shortcutGain = if (onShortcut) 1.12 else 1.0
        val dsStep = sqrt(max(0.0, p.v * p.v - p.lat * p.lat)) * DT * shortcutGain / (1.0 - p.x * cur)
        p.s += dsStep
        p.totalRoadS += dsStep

        if (v3 && sec.isBridge && !airborne && v > 12.0 && floor(old / 28.0) < floor(p.s / 28.0)) {
            p.bridgeJointTick = r.tick
        }
        val finishDist = r.totalDistance.toDouble()
        if (v3 && isUser) {
            val f25 = finishDist * 0.25
            val f50 = finishDist * 0.50
            val f75 = finishDist * 0.75
            if (p.s >= f25 && p.checkpointTimesMs.size == 0) p.checkpointTimesMs += kotlin.math.round(r.time * 1000.0).toLong()
            if (p.s >= f50 && p.checkpointTimesMs.size == 1) p.checkpointTimesMs += kotlin.math.round(r.time * 1000.0).toLong()
            if (p.s >= f75 && p.checkpointTimesMs.size == 2) p.checkpointTimesMs += kotlin.math.round(r.time * 1000.0).toLong()

            val s1 = finishDist / 3.0
            val s2 = finishDist * (2.0 / 3.0)
            if (p.s >= s1 && p.sectorSplitsMs.size == 0) p.sectorSplitsMs += kotlin.math.round(r.time * 1000.0).toLong()
            if (p.s >= s2 && p.sectorSplitsMs.size == 1) p.sectorSplitsMs += kotlin.math.round(r.time * 1000.0).toLong()
        }

        // Open Roam, Long Drive, Endurance & Traffic Rush endlessly wrap cleanly without terminating!
        val isContinuousLoop = r.mode == EmberMode.OPEN_ROAM || r.mode == EmberMode.LONG_DRIVE || r.mode == EmberMode.ENDURANCE || r.mode == EmberMode.TRAFFIC_RUSH
        if (isContinuousLoop && p.s >= r.t.len - 20.0) {
            p.s -= (r.t.len - 20.0)
        } else if (!isContinuousLoop && p.finish == 0.0 && p.s >= finishDist) {
            val denom = p.s - old
            val frac = if (denom == 0.0) 1.0 else (finishDist - old) / denom
            p.finish = r.time + DT * clamp(frac, 0.0, 1.0)
            if (v3 && isUser && p.checkpointTimesMs.size < 4) {
                p.checkpointTimesMs += kotlin.math.round(p.finish * 1000.0).toLong()
            }
            if (v3 && isUser && p.sectorSplitsMs.size < 3) {
                p.sectorSplitsMs += kotlin.math.round(p.finish * 1000.0).toLong()
            }
        }
    }

    private val cpuLookDistances = intArrayOf(0, 15, 32, 52, 76)
    private val cpuTops = doubleArrayOf(44.0, 52.0, 56.0)

    private val v3CpuTops = doubleArrayOf(51.5, 60.5, 66.0)

    fun cpu(r: EmberRun, p: EmberCar): EmberInput {
        val i = p.index
        var look = 0.0
        for (a in cpuLookDistances) {
            look = max(look, abs(bend(r.t, p.s + a)))
        }
        val tactic = p.rivalTactic
        val player = r.cars[0]
        val baseTop = if (r.classicHandling) {
            if (i <= 3) cpuTops[r.level] + (i - 2) * 1.45 else cpuTops[r.level] + 2.6 + (i - 4) * 0.7
        } else {
            val packSpread = if (i <= 3) (i - 2) * 1.25 else 1.7 + (i - 4) * 0.6
            val matchPlayerBoost = max(0.0, (player.spec.topSpeedMult - 1.0) * (32.0 + r.level * 12.0))
            v3CpuTops[r.level] + packSpread + matchPlayerBoost
        }
        val rivalBonusTop = if (!p.isPolice && p.rivalHeat >= 25) (p.rivalHeat / 100.0) * 3.8 else 0.0
        val tacticPaceMod = if (r.classicHandling) 0.0 else when (tactic) {
            EmberRivalTactic.LATE_BRAKER -> 1.45
            EmberRivalTactic.SMOOTH_APEX -> 0.85
            EmberRivalTactic.STRAIGHTLINE_SAVER -> 1.15
        }
        val policePassive = p.isPolice && r.mode != EmberMode.POLICE_CHASE && r.pursuitState.phase == EmberPursuitPhase.PATROL
        val policeBoost = if (policePassive) -14.0 else if (r.mode == EmberMode.POLICE_CHASE) (r.patrolAggression.speedBonusMs.coerceAtLeast(3.5) + (r.pursuitState.heatLevel - 1) * 1.15) else r.patrolAggression.speedBonusMs
        val bossBonus = if (p.isBoss) 3.4 else 0.0
        val top = (if (p.isPolice) baseTop + policeBoost else baseTop) + rivalBonusTop + tacticPaceMod + bossBonus

        // Occasional deterministic human-like mistake on Rookie; tight pro discipline on Sport/Pro
        val errorWave = sin(p.s * 0.031 + i * 2.1) * cos(r.time * 0.43 + i)
        val mistakeDrift = if (!r.classicHandling && !p.isPolice && abs(bend(r.t, p.s + 18.0)) > 0.0085) {
            val errorMag = when (r.level) {
                0 -> 0.90
                1 -> 0.24
                else -> 0.0
            }
            if (errorWave > 0.86) errorWave * errorMag else 0.0
        } else 0.0

        val lookScale = if (r.classicHandling) 16.0 + 6.8 * r.level else when (tactic) {
            EmberRivalTactic.LATE_BRAKER -> 21.8 + 8.6 * r.level
            EmberRivalTactic.SMOOTH_APEX -> 20.8 + 8.8 * r.level
            EmberRivalTactic.STRAIGHTLINE_SAVER -> 20.2 + 8.4 * r.level
        }
        val target = if (r.classicHandling) {
            min(top, sqrt(lookScale / (look + 0.00001))) + 0.55 * sin(p.s * 0.017 + i)
        } else {
            min(top, sqrt(lookScale / (look + 0.00001))) + 0.18 * sin(p.s * 0.017 + i) - abs(mistakeDrift) * 0.9
        }
        val apexPull = if (!r.classicHandling && tactic == EmberRivalTactic.SMOOTH_APEX) 136.0 else 105.0
        var lane = if (p.isPolice && !policePassive && !player.eliminated && player.finish == 0.0 && abs(player.s - p.s) < 60.0) {
            // Police interception & boxing-in tactics: flank left/right or block front lane at heat >= 2
            val boxAheadOffset = if (r.pursuitState.heatLevel >= 2 && i == 1) 0.0 else if (i % 2 == 0) -2.15 else 2.15
            clamp(player.x + boxAheadOffset, -4.5, 4.5)
        } else if (!p.isPolice && p.rivalHeat >= 50 && abs(player.s - p.s) < 22.0 && player.finish == 0.0 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
            // Heated rival / Nemesis defends inside apex and challenges player aggressively!
            clamp(player.x + (if (i % 2 == 0) -1.25 else 1.25), -4.2, 4.2)
        } else if (!r.classicHandling && !p.isPolice && r.level >= 1 && player.s in (p.s - 20.0)..(p.s - 1.5) && abs(player.x - p.x) < 2.9 && player.finish == 0.0 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
            // Sport/Pro rivals cleanly hold the defensive racing line when player closes for a pass
            clamp(player.x * 0.72 + clamp(apexPull * bend(r.t, p.s + 24.0), -1.35, 1.35), -4.15, 4.15)
        } else {
            val apexClamp = if (r.classicHandling) 1.05 else 1.30
            val rawLane = (if (i % 2 == 0) -1.6 else 1.6) + 0.80 * sin(p.s * 0.012 + i * 0.93) +
                clamp(apexPull * bend(r.t, p.s + 24.0), -apexClamp, apexClamp) + mistakeDrift
            if (r.classicHandling) rawLane else clamp(rawLane, -4.25, 4.25)
        }
        var slow = false
        for (q in r.cars) {
            if (!p.isPolice && q !== p && q.s > p.s && q.s - p.s < 23.0 && abs(q.x - lane) < 2.35) {
                lane = clamp(q.x + (if (q.x >= 0.0) -2.75 else 2.75), -4.15, 4.15)
                if (q.s - p.s < 7.0 && abs(q.x - p.x) < 1.8 && p.v > q.v) slow = true
            }
        }
        for (tc in r.trafficCars) {
            val ds = tc.s - p.s
            if (ds in -1.0..28.0 && abs(tc.x - lane) < 2.2) {
                lane = clamp(if (tc.x >= 0.0) -2.8 else 2.8, -4.15, 4.15)
                if (ds in 0.0..8.0 && abs(tc.x - p.x) < 1.9 && !tc.oncoming && p.v > tc.v) slow = true
            }
        }
        r.pursuitState.roadblock?.let { rb ->
            if ((rb.s - p.s) in 0.0..38.0) lane = rb.gapLaneX
        }
        // AI steers around chicane barriers and seeks nearby boost pads cleanly
        val cpuFeatureLists = if (r.dynamicFeatures.isEmpty()) listOf(r.features) else listOf(r.features, r.dynamicFeatures)
        for (list in cpuFeatureLists) for (f in list) {
            val ds = f.s - p.s
            if (ds in -1.0..28.0) {
                if (f.kind == EmberFeatureKind.CHICANE_BARRIER && abs(f.x - lane) < f.halfW + 1.45) {
                    lane = clamp(if (f.x <= 0.0) f.x + 2.9 else f.x - 2.9, -4.15, 4.15)
                } else if (f.kind == EmberFeatureKind.BOOST_PAD && abs(f.x - lane) < 2.6 && ds > 4.0) {
                    lane = f.x
                } else if (f.kind == EmberFeatureKind.JUMP_RAMP && r.t.id == BREAKWATER_TRACK_ID && ds > 2.0) {
                    // Rival 1 stays on the fast clear flat bridge lane to create an authentic passing fork at 380-402m;
                    // Rival 2 takes the ramp lane.
                    lane = if (i == 1) (-f.x).coerceIn(-3.6, 3.6) else f.x
                }
            }
        }
        val err = lane - p.x
        val turn = clamp((err * 5.0 - p.lat * 1.55 + bend(r.t, p.s) * p.v * p.v * 0.17) / 26.0, -1.0, 1.0)
        val wantCatchup = p.isPolice && p.s < player.s + 3.0
        val gas = if (slow) {
            0.0
        } else if (r.classicHandling) {
            sat((target - p.v) * 0.9 + (if (wantCatchup) 1.0 else 0.7)) * (1.0 - 0.025 * max(0, 3 - i))
        } else {
            sat((target - p.v) * 1.15 + (if (wantCatchup) 1.0 else 0.92))
        }
        val brakeMargin = if (r.classicHandling) 2.5 else when {
            tactic == EmberRivalTactic.LATE_BRAKER -> 4.6
            r.level >= 2 -> 4.4
            else -> 3.6
        }
        val brake = !wantCatchup && (slow || p.v > target + brakeMargin)
        val minTimeBoost = if (r.t.id == BREAKWATER_TRACK_ID) 0.9 else 4.0
        val saverStraightBoost = !r.classicHandling && tactic == EmberRivalTactic.STRAIGHTLINE_SAVER && look < 0.0052 && p.nitro > 0.24 && p.v > 41.0 && r.time > minTimeBoost
        val sportBoost = !r.classicHandling && r.level == 1 && r.time > minTimeBoost && p.nitro > 0.24 &&
            ((look < 0.0055 && p.v > 43.0) || (player.s > p.s + 4.0 && look < 0.0068 && p.nitro > 0.18))
        val proBoost = !r.classicHandling && r.level >= 2 && r.time > min(minTimeBoost, 2.5) && p.nitro > 0.14 && look < 0.0072 && p.v > 38.0
        val boost = (r.level == 2 && i == r.cars.lastIndex && look < 0.005 && p.v > 46.0 && r.time > 8.0) ||
            saverStraightBoost ||
            sportBoost ||
            proBoost ||
            (p.isPolice && p.s < player.s - 8.0 && p.nitro > 0.25 && look < 0.009) ||
            (p.rivalHeat >= 60 && p.s < player.s + 4.0 && p.nitro > 0.4 && look < 0.006 && r.time > 6.0)
        return EmberInput(turn = turn, gas = gas, brake = brake, boost = boost, assist = 0.83)
    }

    fun step(r: EmberRun, userInput: EmberInput, user2Input: EmberInput? = null) {
        if (r.done) return
        if (r.activeRainSabotageSec > 0.0) r.activeRainSabotageSec = max(0.0, r.activeRainSabotageSec - DT)
        if (r.activeWindSabotageSec > 0.0) r.activeWindSabotageSec = max(0.0, r.activeWindSabotageSec - DT)

        val duelTarget = if (r.roamDuel.active) r.cars.getOrNull(r.roamDuel.targetCarIndex) else null
        val prevPlayerTotalS = r.cars[0].totalRoadS
        val prevTargetTotalS = duelTarget?.totalRoadS ?: 0.0

        val controls = r.cars.mapIndexed { i, car ->
            when {
                i == 0 && r.mode != EmberMode.SPECTATE_SABOTAGE -> userInput
                r.mode == EmberMode.SPLIT_SCREEN && i == 1 && user2Input != null -> user2Input
                else -> cpu(r, car)
            }
        }
        for (i in r.cars.indices) {
            val p = r.cars[i]
            if (p.finish > 0.0) {
                p.s = min(r.totalDistance + 160.0, p.s + p.v * DT)
                continue
            }
            drive(r, p, controls[i])
        }
        val isLoopingMode = r.mode == EmberMode.OPEN_ROAM || r.mode == EmberMode.LONG_DRIVE || r.mode == EmberMode.ENDURANCE || r.mode == EmberMode.TRAFFIC_RUSH
        val wrapLen = max(100.0, (r.t.len - 20.0))
        if (r.slowMoSec > 0.0) r.slowMoSec = max(0.0, r.slowMoSec - DT)
        val carLen = if (r.classicHandling) 4.24 else 4.62
        val carWid = if (r.classicHandling) 2.02 else 2.12
        val jumpClearance = if (r.classicHandling) 0.50 else 1.25
        val passCount = if (r.classicHandling) 1 else 2

        for (passIdx in 0 until passCount) {
            for (ai in r.cars.indices) {
                val a = r.cars[ai]
                if (a.finish > 0.0 || a.eliminated) continue
                for (bi in (ai + 1) until r.cars.size) {
                    val b = r.cars[bi]
                    if (b.finish > 0.0 || b.eliminated) continue
                    if (r.classicHandling) {
                        if (a.jumpY > jumpClearance || b.jumpY > jumpClearance) continue
                    } else if (abs(a.jumpY - b.jumpY) > jumpClearance) {
                        continue
                    }
                    var ds = b.s - a.s
                    if (isLoopingMode) {
                        if (ds > wrapLen * 0.5) ds -= wrapLen
                        if (ds < -wrapLen * 0.5) ds += wrapLen
                    }
                    val dx = b.x - a.x
                    if (abs(ds) >= carLen || abs(dx) >= carWid) continue
                    val f = if (dx == 0.0) 1.0 else sign(dx)
                    val penLong = carLen - abs(ds)
                    val penLat = carWid - abs(dx)
                    val useLong = if (r.classicHandling) penLong < penLat else (penLong <= penLat || (abs(dx) < 0.65 && abs(ds) > 1.8))
                    if (useLong) {
                        val lead = if (ds >= 0.0) b else a
                        val trail = if (lead === a) b else a
                        val rel = max(0.0, trail.v - lead.v)
                        if (r.classicHandling) {
                            trail.v = max(0.0, trail.v - rel * 0.72)
                            lead.v += 0.28 * rel
                            trail.s = lead.s - 4.245
                        } else {
                            // Real solid momentum exchange + slight deflection & chassis jolt so rear-ends feel weighty
                            val hitLoss = max(rel * 0.78, if (passIdx == 0) 2.2 else 0.0)
                            trail.v = max(0.0, trail.v - hitLoss)
                            lead.v = min(71.0, lead.v + rel * 0.34)
                            val prevTrailS = trail.s
                            val targetTrailS = lead.s - (carLen + 0.025)
                            if (isLoopingMode || lead.s >= carLen + 0.025) {
                                trail.s = if (isLoopingMode) targetTrailS else max(0.0, targetTrailS)
                            } else {
                                trail.s = 0.0
                                lead.s = carLen + 0.025
                            }
                            trail.totalRoadS += (trail.s - prevTrailS)
                            val kickSide = if (dx == 0.0) (if ((r.tick and 1) == 0) -1.0 else 1.0) else -sign(dx)
                            val sev = clamp(rel / 20.0 + 0.22, 0.25, 1.0)
                            if (passIdx == 0 && (r.tick - trail.lastHitTick >= 18 || rel > 4.5)) {
                                trail.lat = clamp(trail.lat + kickSide * (1.2 + 2.2 * sev), -7.5, 7.5)
                                lead.lat = clamp(lead.lat - kickSide * (0.8 + 1.4 * sev), -7.5, 7.5)
                                trail.yaw = clamp(trail.yaw + kickSide * (0.04 + 0.09 * sev), -0.45, 0.45)
                                lead.yaw = clamp(lead.yaw - kickSide * (0.03 + 0.06 * sev), -0.45, 0.45)
                                trail.roll = clamp(trail.roll - kickSide * (0.08 + 0.14 * sev), -0.35, 0.35)
                                lead.roll = clamp(lead.roll + kickSide * (0.06 + 0.10 * sev), -0.35, 0.35)
                                trail.impact = max(trail.impact, 0.36 + 0.28 * sev)
                                lead.impact = max(lead.impact, 0.28 + 0.24 * sev)
                                trail.impactSeverity = max(trail.impactSeverity, sev)
                                lead.impactSeverity = max(lead.impactSeverity, sev * 0.85)
                                trail.effect = max(trail.effect, 0.32 + 0.32 * sev)
                                lead.effect = max(lead.effect, 0.24 + 0.26 * sev)
                                val hitLat = clamp(dx * 0.48, -0.95, 0.95)
                                trail.lastHitLocalX = hitLat; trail.lastHitLocalS = 2.25; trail.lastHitTick = r.tick; trail.lastHitIsCar = true
                                lead.lastHitLocalX = -hitLat; lead.lastHitLocalS = -2.25; lead.lastHitTick = r.tick; lead.lastHitIsCar = true
                            }
                        }
                        a.cornerDisqualified = true; b.cornerDisqualified = true
                        a.carBumpCooldown = 0.45; b.carBumpCooldown = 0.45
                        if (rel > 2.0) {
                            a.effect = max(a.effect, 0.2)
                            b.effect = max(b.effect, 0.2)
                            if (passIdx == 0 && (a.index == 0 || b.index == 0)) {
                                val rival = if (a.index == 0) b else a
                                r.cars[0].wallScrapes += 2
                                r.cars[0].rivalBumps++
                                rival.bumpedByPlayerCount++
                                if (rival.rivalName != null && rival.bumpedByPlayerCount == 1 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                                    r.calloutText = "${rival.rivalName!!.uppercase()} REMEMBERS THAT BUMP!"
                                    r.calloutTick = r.tick
                                }
                            }
                            if (passIdx == 0 && (r.mode == EmberMode.BATTLE || r.mode == EmberMode.DEMOLITION || r.mode == EmberMode.COP_VS_RACER) && (a.index == 0 || b.index == 0)) {
                                val rival = if (a.index == 0) b else a
                                val dmg = when (r.mode) {
                                    EmberMode.DEMOLITION -> 0.42
                                    EmberMode.COP_VS_RACER -> 0.50
                                    else -> 0.35
                                }
                                if (r.mode == EmberMode.DEMOLITION) r.demolitionScore += 180
                                rival.health = max(0.0, rival.health - dmg)
                                if (rival.health <= 0.0 && !rival.eliminated) {
                                    rival.eliminated = true
                                    r.cars[0].takedowns++
                                    if (r.mode == EmberMode.COP_VS_RACER) {
                                        r.copBustedCount++
                                        r.calloutText = "RACER BUSTED (${r.copBustedCount}/${r.copTargetCount})!"
                                    } else if (r.mode == EmberMode.DEMOLITION) {
                                        r.demolitionScore += 500
                                        r.calloutText = "WRECK TAKEDOWN +500!"
                                    } else {
                                        r.calloutText = "TAKEDOWN KNOCKOUT!"
                                    }
                                    r.calloutTick = r.tick
                                }
                            }
                        }
                    } else {
                        val halfPush = ((if (r.classicHandling) 2.025 else (carWid + 0.015)) - abs(dx)) / 2.0
                        if (r.classicHandling) {
                            a.x = clamp(a.x - f * halfPush, -5.35, 5.35)
                            b.x = clamp(b.x + f * halfPush, -5.35, 5.35)
                        } else {
                            // Redistribute guardrail-clamped overflow onto the other car so pinned cars NEVER overlap!
                            val targetA = a.x - f * halfPush
                            val targetB = b.x + f * halfPush
                            var newA = clamp(targetA, -5.35, 5.35)
                            var newB = clamp(targetB, -5.35, 5.35)
                            val remA = targetA - newA
                            val remB = targetB - newB
                            if (abs(remA) > 1e-5) newB = clamp(newB - remA, -5.35, 5.35)
                            if (abs(remB) > 1e-5) newA = clamp(newA - remB, -5.35, 5.35)
                            a.x = newA
                            b.x = newB
                        }
                        a.cornerDisqualified = true; b.cornerDisqualified = true
                        a.carBumpCooldown = 0.45; b.carBumpCooldown = 0.45
                        val latClosing = (a.lat - b.lat) * f
                        if (latClosing > 0.0 || (!r.classicHandling && passIdx == 0 && abs(a.x - b.x) < carWid - 0.01)) {
                            val avg = (a.lat + b.lat) / 2.0
                            val bounce = if (r.classicHandling) 1.25 else max(1.8, abs(latClosing) * 0.65 + 1.5)
                            a.lat = clamp(avg - f * bounce, -7.5, 7.5)
                            b.lat = clamp(avg + f * bounce, -7.5, 7.5)
                            a.effect = max(a.effect, 0.15)
                            b.effect = max(b.effect, 0.15)
                            if (!r.classicHandling && passIdx == 0) {
                                val sev = clamp(abs(latClosing) / 6.0 + 0.25, 0.25, 0.92)
                                val dragMult = 1.0 - 0.055 * sev
                                a.v = max(0.0, a.v * dragMult)
                                b.v = max(0.0, b.v * dragMult)
                                if (r.tick - a.lastHitTick >= 18 || latClosing > 2.2) {
                                    a.yaw = clamp(a.yaw - f * (0.04 + 0.07 * sev), -0.45, 0.45)
                                    b.yaw = clamp(b.yaw + f * (0.04 + 0.07 * sev), -0.45, 0.45)
                                    a.roll = clamp(a.roll + f * (0.09 + 0.13 * sev), -0.35, 0.35)
                                    b.roll = clamp(b.roll - f * (0.09 + 0.13 * sev), -0.35, 0.35)
                                    a.impact = max(a.impact, 0.30 + 0.24 * sev)
                                    b.impact = max(b.impact, 0.30 + 0.24 * sev)
                                    a.impactSeverity = max(a.impactSeverity, sev)
                                    b.impactSeverity = max(b.impactSeverity, sev)
                                    val contactS = clamp(ds * 0.45, -1.8, 1.8)
                                    a.lastHitLocalX = f * 1.04; a.lastHitLocalS = contactS; a.lastHitTick = r.tick; a.lastHitIsCar = true
                                    b.lastHitLocalX = -f * 1.04; b.lastHitLocalS = -contactS; b.lastHitTick = r.tick; b.lastHitIsCar = true
                                }
                            }
                            if (passIdx == 0 && (a.index == 0 || b.index == 0)) {
                                val rival = if (a.index == 0) b else a
                                r.cars[0].wallScrapes += 1
                                r.cars[0].rivalBumps++
                                rival.bumpedByPlayerCount++
                                if (rival.rivalName != null && rival.bumpedByPlayerCount == 1 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                                    r.calloutText = "${rival.rivalName!!.uppercase()} REMEMBERS THAT BUMP!"
                                    r.calloutTick = r.tick
                                }
                            }
                            if (passIdx == 0 && (r.mode == EmberMode.BATTLE || r.mode == EmberMode.DEMOLITION || r.mode == EmberMode.COP_VS_RACER) && (a.index == 0 || b.index == 0)) {
                                val rival = if (a.index == 0) b else a
                                val dmg = when (r.mode) {
                                    EmberMode.DEMOLITION -> 0.34
                                    EmberMode.COP_VS_RACER -> 0.40
                                    else -> 0.28
                                }
                                if (r.mode == EmberMode.DEMOLITION) r.demolitionScore += 120
                                rival.health = max(0.0, rival.health - dmg)
                                if (rival.health <= 0.0 && !rival.eliminated) {
                                    rival.eliminated = true
                                    r.cars[0].takedowns++
                                    if (r.mode == EmberMode.COP_VS_RACER) {
                                        r.copBustedCount++
                                        r.calloutText = "RACER BUSTED (${r.copBustedCount}/${r.copTargetCount})!"
                                    } else if (r.mode == EmberMode.DEMOLITION) {
                                        r.demolitionScore += 450
                                        r.calloutText = "SIDE-SLAM WRECK +450!"
                                    } else {
                                        r.calloutText = "SIDE-SLAM TAKEDOWN!"
                                    }
                                    r.calloutTick = r.tick
                                }
                            }
                        }
                    }
                }
            }
        }

        // Elimination Mode: last-place active driver knocked out every 15 seconds
        if (r.mode == EmberMode.ELIMINATION) {
            r.elimTimerSec += DT
            if (r.elimTimerSec >= 15.0) {
                r.elimTimerSec = 0.0
                val alive = r.cars.filter { !it.eliminated && it.finish == 0.0 }
                if (alive.size > 1) {
                    val last = alive.minBy { it.s }
                    last.eliminated = true
                    if (last.index == 0) {
                        r.eliminated = true
                        r.done = true
                        r.calloutText = "ELIMINATED!"
                        r.calloutTick = r.tick
                    } else {
                        r.calloutText = "${last.spec.name.uppercase()} ELIMINATED!"
                        r.calloutTick = r.tick
                    }
                }
            }
        }

        // Pursuit State Machine + Traffic Vehicles (lane changes + class sizes) + Spike Strips + Falling Rocks + Time Bomb / Traffic Rush
        val you = r.cars[0]
        var hitTrafficOrCop = false
        if (!r.classicHandling && r.trafficCars.isNotEmpty()) {
            EmberM3Systems.stepTrafficLaneChanges(r.trafficCars, r.t.len, DT)
        }
        for (tc in r.trafficCars) {
            tc.bumpCooldownSec = max(0.0, tc.bumpCooldownSec - DT)
            if (!tc.isAccident) {
                tc.s += if (tc.oncoming) -tc.v * DT else tc.v * DT
                if (tc.s >= r.t.len - 20.0) tc.s -= (r.t.len - 20.0)
                if (tc.s < 20.0) tc.s += (r.t.len - 20.0)
            }
            if (you.finish == 0.0 && you.jumpY < tc.kind.heightM * 0.92) {
                val tcLen = tc.kind.lengthM
                val tcWid = tc.kind.widthM
                var tDs = tc.s - you.s
                if (isLoopingMode) {
                    if (tDs > wrapLen * 0.5) tDs -= wrapLen
                    if (tDs < -wrapLen * 0.5) tDs += wrapLen
                }
                val tDx = tc.x - you.x
                // Near-miss combo against civilian traffic!
                if (!r.classicHandling && abs(tDs) < 2.2 && abs(tDx) in (tcWid + 0.05)..(tcWid + 1.15) && you.v > 24.0) {
                    val tnmKey = 9000000 + tc.id * 1000 + (you.totalRoadS / 60.0).toInt()
                    if (r.nearMissKeys.add(tnmKey)) {
                        you.nearMisses++
                        you.nitro = min(1.0, you.nitro + 0.12)
                        addCombo(r, you, if (tc.oncoming) 200 else 130, true, if (tc.oncoming) "ONCOMING NEAR MISS!" else "TRAFFIC NEAR MISS!")
                    }
                }
                if (abs(tDs) < tcLen && abs(tDx) < tcWid) {
                    val pushSide = if (tDx == 0.0) (if (you.x >= 0.0) -1.0 else 1.0) else -sign(tDx)
                    if (tcLen - abs(tDs) < tcWid - abs(tDx)) {
                        val prevS = you.s
                        you.s = max(0.0, if (tDs >= 0.0) tc.s - (tcLen + 0.04) else tc.s + (tcLen + 0.04))
                        you.totalRoadS += (you.s - prevS)
                        you.lastHitLocalS = if (tDs >= 0.0) 2.25 else -2.25
                        you.lastHitLocalX = clamp(tDx * 0.45, -0.95, 0.95)
                    } else {
                        you.x = clamp(tc.x + pushSide * (tcWid + 0.03), -5.35, 5.35)
                        you.lastHitLocalX = -pushSide * 1.04
                        you.lastHitLocalS = clamp(tDs * 0.4, -1.8, 1.8)
                    }
                    if (tc.bumpCooldownSec <= 0.0) {
                        tc.bumpCooldownSec = 0.65
                        val sev = if (tc.oncoming || tc.kind == EmberTrafficKind.BUS || tc.kind == EmberTrafficKind.TRUCK) 1.0 else clamp(you.v / 55.0 + 0.35, 0.45, 0.95)
                        you.v = max(6.0, you.v * (if (tc.oncoming) 0.38 else 0.56))
                        you.lat = clamp(you.lat + pushSide * (2.6 + 2.8 * sev), -7.5, 7.5)
                        you.yaw = clamp(you.yaw + pushSide * (0.08 + 0.12 * sev), -0.45, 0.45)
                        you.roll = clamp(you.roll - pushSide * (0.14 + 0.16 * sev), -0.35, 0.35)
                        you.impact = max(you.impact, 0.55)
                        you.impactSeverity = max(you.impactSeverity, sev)
                        you.lastHitTick = r.tick
                        you.lastHitIsCar = true
                        you.effect = 0.52
                        you.wallScrapes += 2
                        you.cornerDisqualified = true
                        if (!r.classicHandling && sev >= 0.72) {
                            r.slowMoSec = max(r.slowMoSec, 0.55)
                            you.comboMult = 1
                            you.comboTimerSec = 0.0
                        }
                        if (r.simWearEnabled || r.mode == EmberMode.BATTLE || r.mode == EmberMode.POLICE_CHASE) {
                            you.health = max(0.20, you.health - 0.12 * sev)
                        }
                        r.enduranceHitInSector = true
                        hitTrafficOrCop = true
                        r.calloutText = if (tc.isAccident) "ACCIDENT WRECK HIT!" else "${tc.kind.label.uppercase()} IMPACT!"
                        r.calloutTick = r.tick
                    }
                }
            }
        }

        // Mountain Falling Rocks (active when player approaches)
        if (!r.classicHandling && r.fallingRocks.isNotEmpty() && you.finish == 0.0) {
            for (rk in r.fallingRocks) {
                val distAhead = rk.s - you.s
                if (!rk.active && distAhead in 18.0..125.0) {
                    rk.active = true
                    rk.y = 8.5
                    rk.fallVy = -1.5
                }
                if (rk.active) {
                    if (rk.y > 0.0) {
                        rk.fallVy -= 19.0 * DT
                        rk.y = max(0.0, rk.y + rk.fallVy * DT)
                    }
                    if (abs(rk.s - you.s) < 2.2 && abs(rk.x - you.x) < 1.85 && rk.y < 1.65 && you.jumpY < 1.35 && you.impact <= 0.0) {
                        val rockShield = you.abilityActiveSec > 0.0 && you.abilityActiveKind == EmberDriverAbility.SHIELD_PULSE.id
                        if (rockShield) {
                            rk.active = false
                            addCombo(r, you, 110, true, "SHIELD DEFLECTED ROCK!")
                        } else {
                            you.v = max(8.0, you.v * 0.62)
                            you.impact = 0.48
                            you.impactSeverity = 0.85
                            you.lastHitLocalX = clamp(rk.x - you.x, -0.9, 0.9)
                            you.lastHitLocalS = 2.2
                            you.lastHitTick = r.tick
                            you.lastHitIsCar = false
                            r.slowMoSec = max(r.slowMoSec, 0.45)
                            you.comboMult = 1
                            r.calloutText = "FALLING ROCK HIT!"
                            r.calloutTick = r.tick
                            if (r.simWearEnabled || r.mode == EmberMode.POLICE_CHASE || r.mode == EmberMode.BATTLE) {
                                you.health = max(0.22, you.health - 0.14)
                            }
                        }
                    }
                    if (you.s > rk.s + 24.0) rk.active = false
                }
            }
        }

        // Police Spike Strip puncture check (Shield Pulse ignores spikes!)
        val activeSpike = r.pursuitState.spikeStrip
        val hasPlayerShield = you.abilityActiveSec > 0.0 && you.abilityActiveKind == EmberDriverAbility.SHIELD_PULSE.id
        if (activeSpike != null && !activeSpike.triggered && !r.classicHandling && !hasPlayerShield && you.jumpY < 0.25 && abs(you.s - activeSpike.s) < 1.4 && abs(you.x - activeSpike.laneX) < activeSpike.halfW) {
            activeSpike.triggered = true
            you.tyrePunctured = true
            you.tyreHealth = max(0.45, you.tyreHealth - 0.35)
            you.v *= 0.84
            you.impact = max(you.impact, 0.35)
            you.impactSeverity = 0.65
            r.calloutText = "SPIKE STRIP! FLAT TYRE — USE PIT LANE"
            r.calloutTick = r.tick
        }

        // Time Bomb mode (refills +12s every 450m gate; 0s detonates)
        if (r.mode == EmberMode.TIME_BOMB && !r.done) {
            r.timeBombSec = max(0.0, r.timeBombSec - DT)
            val gateIdx = (you.totalRoadS / 450.0).toInt()
            if (gateIdx > 0 && gateIdx * 450 > (you.totalRoadS - max(0.0, you.v * DT)).toInt()) {
                r.timeBombSec = min(35.0, r.timeBombSec + 12.0)
                r.calloutText = "CHECKPOINT +12s!"
                r.calloutTick = r.tick
            }
            if (r.timeBombSec <= 0.0) {
                r.busted = true
                r.done = true
                r.calloutText = "TIME BOMB DETONATED!"
                r.calloutTick = r.tick
            }
        }

        // Traffic Rush mode (90s high-density score rush)
        if (r.mode == EmberMode.TRAFFIC_RUSH && !r.done) {
            r.trafficRushTimerSec = max(0.0, r.trafficRushTimerSec - DT)
            if (r.trafficRushTimerSec <= 0.0) {
                r.done = true
                r.calloutText = "TRAFFIC RUSH COMPLETE · ${you.comboPoints} PTS"
                r.calloutTick = r.tick
            }
        }

        val activeRb = r.pursuitState.roadblock
        if (activeRb != null && you.jumpY < 1.1 && abs(you.s - activeRb.s) < 3.0) {
            val hitBarrier = abs(you.x - activeRb.leftUnitX) < 1.72 || abs(you.x - activeRb.rightUnitX) < 1.72
            if (hitBarrier) {
                val prevS = you.s
                you.s = min(you.s, activeRb.s - 3.05)
                you.totalRoadS += (you.s - prevS)
                you.v = max(6.0, you.v * 0.46)
                you.impact = max(you.impact, 0.60)
                you.impactSeverity = 0.95
                you.lastHitLocalX = 0.0
                you.lastHitLocalS = 2.25
                you.lastHitTick = r.tick
                you.lastHitIsCar = false
                you.effect = 0.48
                you.wallScrapes += 2
                r.pursuitState.heatLevel = min(5, r.pursuitState.heatLevel + 1)
                if (!r.classicHandling) r.slowMoSec = max(r.slowMoSec, 0.50)
                r.calloutText = "ROADBLOCK IMPACT!"
                r.calloutTick = r.tick
            }
        }

        val copDists = r.cars.filter { it.isPolice }.map { cop ->
            val rawD = abs(cop.s - you.s)
            if (r.mode == EmberMode.OPEN_ROAM || r.mode == EmberMode.LONG_DRIVE || r.mode == EmberMode.ENDURANCE) {
                min(rawD, max(0.0, (r.t.len - 20.0) - rawD))
            } else rawD
        }
        val pursuitEligible = r.mode == EmberMode.POLICE_CHASE ||
            ((r.mode == EmberMode.OPEN_ROAM || r.mode == EmberMode.LONG_DRIVE) && r.patrolAggression != EmberPatrolAggression.OFF)
        if (pursuitEligible && you.finish == 0.0) {
            val prevPhase = r.pursuitState.phase
            EmberM3Systems.stepPursuit(
                state = r.pursuitState,
                aggression = r.patrolAggression,
                playerSpeedMs = you.v,
                playerS = you.s,
                policeDistancesM = copDists,
                playerBumpedCop = you.carBumpCooldown > 0.35 && copDists.any { it < 6.0 },
                seedTick = r.tick,
                dt = DT,
                alwaysChaseMode = r.mode == EmberMode.POLICE_CHASE,
            )
            r.bustedSec = r.pursuitState.pinSec
            if (r.pursuitState.phase != prevPhase) {
                when (r.pursuitState.phase) {
                    EmberPursuitPhase.DETECTION -> { r.calloutText = "PATROL RADAR LOCK!"; r.calloutTick = r.tick }
                    EmberPursuitPhase.INTERCEPT -> if (prevPhase != EmberPursuitPhase.ROADBLOCK) { r.calloutText = "HEAT ${r.pursuitState.heatLevel} · INTERCEPTORS IN PURSUIT!"; r.calloutTick = r.tick }
                    EmberPursuitPhase.ROADBLOCK -> {
                        val gapDir = if ((r.pursuitState.roadblock?.gapLaneX ?: 0.0) < 0.0) "LEFT GAP" else "RIGHT GAP"
                        r.calloutText = "ROADBLOCK AHEAD · TAKE $gapDir!"; r.calloutTick = r.tick
                    }
                    EmberPursuitPhase.COOLDOWN -> { r.calloutText = "OUT OF SIGHT · HOLD 8s TO EVADE"; r.calloutTick = r.tick }
                    EmberPursuitPhase.EVADED -> {
                        r.calloutText = "PURSUIT EVADED! +180 CR"; r.calloutTick = r.tick
                        if (r.mode == EmberMode.POLICE_CHASE) r.done = true
                    }
                    EmberPursuitPhase.BUSTED -> {
                        r.busted = true; r.done = true; r.calloutText = "BUSTED BY INTERCEPTORS!"; r.calloutTick = r.tick
                    }
                    else -> Unit
                }
            }
        } else {
            r.bustedSec = max(0.0, r.bustedSec - DT * 0.6)
        }

        if (r.roamDuel.active && duelTarget != null) {
            val prevFinished = r.roamDuel.finishedWon
            val suspendedByBranch = (r.mode == EmberMode.LONG_DRIVE && r.longDriveActiveFork != null && abs(you.x) > 3.6 && (you.s - (r.longDriveActiveFork?.triggerS ?: 980.0)) in 15.0..120.0)
            EmberM3Systems.stepRoamDuel(
                duel = r.roamDuel,
                playerSDelta = you.totalRoadS - prevPlayerTotalS,
                playerX = you.x,
                targetSDelta = duelTarget.totalRoadS - prevTargetTotalS,
                suspendedForJunction = suspendedByBranch,
                dt = DT,
            )
            if (prevFinished == null && r.roamDuel.finishedWon != null && r.roamDuel.resultNote != null) {
                r.calloutText = r.roamDuel.resultNote
                r.calloutTick = r.tick
            }
        }

        val endState = r.enduranceState
        if (r.mode == EmberMode.ENDURANCE && endState != null && !endState.expired) {
            val prevGates = endState.gatesCleared
            EmberM3Systems.stepEndurance(
                state = endState,
                playerS = you.totalRoadS,
                playerWasHitInSector = hitTrafficOrCop || r.enduranceHitInSector || you.impact > 0.12,
                dt = DT,
            )
            if (endState.gatesCleared > prevGates) {
                r.enduranceHitInSector = false
                r.calloutText = "SECTOR GATE +${"%.1f".format(endState.lastAddedSec)}s!"
                r.calloutTick = r.tick
                if (endState.gatesCleared % 2 == 0 && r.trafficDensity != EmberTrafficDensity.OFF && r.trafficCars.size < 12) {
                    val wave = EmberM3Systems.deterministicTrafficForSeed(
                        endState.seed + endState.gatesCleared * 17,
                        r.trafficDensity,
                        r.t.len,
                        gatesCleared = endState.gatesCleared,
                    )
                    if (wave.size > r.trafficCars.size) {
                        r.trafficCars += wave.last()
                    }
                }
            }
            if (endState.expired) {
                r.done = true
                r.calloutText = "ENDURANCE CLOCK EXPIRED!"
                r.calloutTick = r.tick
            }
        }

        if (r.mode == EmberMode.LONG_DRIVE) {
            r.longDriveTotalDistM = kotlin.math.round(you.totalRoadS).toInt()
            val offer = EmberM3Systems.forkOfferForTrack(r.t.id, r.longDriveForkIndex)
            r.longDriveActiveFork = if (you.s in (offer.triggerS - 220.0)..(offer.triggerS + 45.0)) offer else null
        }

        // Driver-Specific Special Abilities (Beach Buggy Racing 2 style; replaces machine guns!)
        val abilitiesEnabled = !r.classicHandling && r.mode != EmberMode.TIME && r.mode != EmberMode.DUEL && r.mode != EmberMode.SPECTATE_SABOTAGE
        if (abilitiesEnabled) {
            for (car in r.cars) {
                car.abilityCooldownSec = max(0.0, car.abilityCooldownSec - DT)
                car.abilityActiveSec = max(0.0, car.abilityActiveSec - DT)
                if (car.abilityActiveSec <= 0.0) car.abilityActiveKind = ""
                if (car.eliminated || car.finish > 0.0) continue
                val isHuman = car.index == 0
                val trigger = isHuman && userInput.ability && car.abilityCooldownSec <= 0.0
                if (trigger) {
                    val ab = EmberDriverAbility.fromId(car.abilityId)
                    car.abilityCooldownSec = ab.cooldownSec
                    car.abilityActiveSec = ab.durationSec
                    car.abilityActiveKind = ab.id
                    car.abilityTriggerTick = r.tick
                    when (ab) {
                        EmberDriverAbility.NITRO_SURGE -> {
                            car.nitro = min(1.0, car.nitro + 0.40)
                            car.v = min(74.0, car.v + 5.5)
                            car.cool = 0.0
                            car.exitBoostFlareSec = 0.70
                            r.calloutText = "NITRO SURGE!"
                        }
                        EmberDriverAbility.SHIELD_PULSE -> {
                            r.calloutText = "SHIELD PULSE ACTIVE!"
                        }
                        EmberDriverAbility.EMP_SHOCK -> {
                            var hitCount = 0
                            for (other in r.cars) {
                                if (other === car || other.eliminated) continue
                                if (abs(other.s - car.s) <= 45.0) {
                                    other.empSlowSec = 3.5
                                    other.v = max(12.0, other.v * 0.74)
                                    other.impact = max(other.impact, 0.20)
                                    hitCount++
                                }
                            }
                            if (hitCount > 0) addCombo(r, car, 90 * hitCount, false, null)
                            r.calloutText = if (hitCount > 0) "EMP HIT $hitCount CAR${if (hitCount > 1) "S" else ""}!" else "EMP SHOCKWAVE!"
                        }
                        EmberDriverAbility.REPAIR_NANOS -> {
                            car.health = min(1.0, car.health + 0.35)
                            car.tyreHealth = min(1.0, car.tyreHealth + 0.40)
                            car.tyrePunctured = false
                            car.engineTemp = max(0.0, car.engineTemp - 0.65)
                            car.engineOverheated = false
                            r.calloutText = "NANO REPAIR COMPLETE!"
                        }
                        EmberDriverAbility.GRIP_LOCK -> {
                            r.calloutText = "GRIP LOCK ENGAGED!"
                        }
                        EmberDriverAbility.TURBO_DRAFT -> {
                            car.nitro = min(1.0, car.nitro + 0.16)
                            r.calloutText = "TURBO DRAFT ENGAGED!"
                        }
                    }
                    r.calloutTick = r.tick
                }
            }
        }

        // Tandem Drift scoring: staying 6..26m behind the lead drift car while sliding multiplies score!
        if (r.mode == EmberMode.TANDEM_DRIFT && r.cars.size >= 2) {
            val lead = r.cars[1]
            val gap = lead.s - you.s
            val inZone = gap in 6.0..26.0 && abs(lead.x - you.x) < 4.5
            r.tandemProximity = if (inZone) (1.0 - abs(gap - 14.0) / 14.0).coerceIn(0.2, 1.0) else 0.0
            if (inZone && you.slide > 0.20 && you.v > 14.0) {
                val tandemMult = 1.5 + r.tandemProximity * 1.5
                r.tandemScore += (you.slide * (you.v / 15.0) * tandemMult * DT * 60.0).toInt().coerceAtLeast(1)
            }
        } else {
            r.tandemProximity = 0.0
        }

        r.tick++
        r.time = r.tick * DT
        // Co-op Relay Pit Lane Handover at mid-track bay
        if (r.mode == EmberMode.COOP_RELAY && !r.relayHandoverDone && !r.relayHandoverPending && you.s >= r.relayHandoverS) {
            r.relayHandoverPending = true
            r.relayHandoverDone = true
            r.relayLeg = 2
            you.tyreHealth = 1.0
            you.fuel = 1.0
            you.health = min(1.0, you.health + 0.45)
            you.nitro = 1.0
            you.v = min(you.v, if ("mech_pit" in r.mechanicIds) 28.0 else 14.0)
            you.pitStopsCompleted++
            r.calloutText = "PIT HANDOVER · TEAMMATE B STEP IN!"
            r.calloutTick = r.tick
        }
        var rank = 1
        for (idx in 1 until r.cars.size) {
            val other = r.cars[idx]
            if (other.eliminated || other.isPolice) continue
            val ahead = if (you.finish > 0.0) (other.finish > 0.0 && other.finish < you.finish) else (other.s > you.s)
            if (ahead) rank++
        }
        r.place = rank
        if (r.mode == EmberMode.COP_VS_RACER && r.copTargetCount > 0 && r.copBustedCount >= r.copTargetCount) {
            r.done = true
            r.calloutText = "ALL RACERS BUSTED! VICTORY!"
            r.calloutTick = r.tick
        } else if (r.mode == EmberMode.SPECTATE_SABOTAGE) {
            if (r.cars.all { it.finish > 0.0 || it.eliminated }) r.done = true
        } else if (r.mode != EmberMode.OPEN_ROAM && r.mode != EmberMode.LONG_DRIVE && r.mode != EmberMode.ENDURANCE && r.mode != EmberMode.TRAFFIC_RUSH && you.finish > 0.0) {
            r.done = true
        }
    }

    private fun addCombo(r: EmberRun, car: EmberCar, basePts: Int, showCallout: Boolean, label: String?) {
        car.comboPoints += basePts * car.comboMult
        car.comboTimerSec = 4.2
        car.comboMult = min(5, car.comboMult + 1)
        if (showCallout && label != null) {
            r.calloutText = if (car.comboMult > 1) "$label · x${car.comboMult}" else label
            r.calloutTick = r.tick
        }
    }

    /**
     * Resolves solid contact between the local player car and an authoritative remote online/LAN peer
     * without mutating the remote peer's position. Keeps multiplayer cars from ghosting through each other.
     */
    fun resolveRemotePeerCollision(
        r: EmberRun,
        player: EmberCar,
        peerS: Double,
        peerX: Double,
        peerV: Double,
        peerJumpY: Double,
    ): Boolean {
        if (player.finish > 0.0 || player.eliminated || r.mode == EmberMode.SPECTATE_SABOTAGE) return false
        if (abs(player.jumpY - peerJumpY) > 1.25) return false
        val carLen = 4.62
        val carWid = 2.12
        val ds = peerS - player.s
        val dx = peerX - player.x
        if (abs(ds) >= carLen || abs(dx) >= carWid) return false
        val penLong = carLen - abs(ds)
        val penLat = carWid - abs(dx)
        if (penLong <= penLat || (abs(dx) < 0.65 && abs(ds) > 1.8)) {
            val prevS = player.s
            if (ds >= 0.0) {
                val rel = max(0.0, player.v - peerV)
                player.s = max(0.0, peerS - (carLen + 0.025))
                player.v = max(0.0, player.v - max(rel * 0.78, 2.0))
                player.lastHitLocalS = 2.25
                if (r.tick - player.lastHitTick >= 18 || rel > 4.0) {
                    val sev = clamp(rel / 20.0 + 0.25, 0.28, 1.0)
                    val kick = if (dx >= 0.0) -1.0 else 1.0
                    player.lat = clamp(player.lat + kick * (1.2 + 2.0 * sev), -7.5, 7.5)
                    player.yaw = clamp(player.yaw + kick * (0.05 + 0.09 * sev), -0.45, 0.45)
                    player.roll = clamp(player.roll - kick * (0.09 + 0.14 * sev), -0.35, 0.35)
                    player.impact = max(player.impact, 0.38 + 0.28 * sev)
                    player.impactSeverity = max(player.impactSeverity, sev)
                    player.effect = max(player.effect, 0.35 + 0.30 * sev)
                    player.lastHitLocalX = clamp(dx * 0.48, -0.95, 0.95)
                    player.lastHitTick = r.tick
                    player.lastHitIsCar = true
                    player.rivalBumps++
                }
            } else {
                val rel = max(0.0, peerV - player.v)
                player.s = peerS + (carLen + 0.025)
                player.v = min(71.0, player.v + rel * 0.34)
                player.lastHitLocalS = -2.25
                if (r.tick - player.lastHitTick >= 18 || rel > 4.0) {
                    val sev = clamp(rel / 20.0 + 0.22, 0.25, 0.90)
                    player.impact = max(player.impact, 0.32 + 0.24 * sev)
                    player.impactSeverity = max(player.impactSeverity, sev)
                    player.effect = max(player.effect, 0.28 + 0.24 * sev)
                    player.lastHitLocalX = clamp(dx * 0.48, -0.95, 0.95)
                    player.lastHitTick = r.tick
                    player.lastHitIsCar = true
                    player.rivalBumps++
                }
            }
            player.totalRoadS += (player.s - prevS)
        } else {
            val pushAway = if (dx == 0.0) (if (player.x >= 0.0) -1.0 else 1.0) else -sign(dx)
            player.x = clamp(peerX + pushAway * (carWid + 0.025), -5.35, 5.35)
            player.lat = clamp(pushAway * max(2.2, abs(player.lat) * 0.65 + 1.8), -7.5, 7.5)
            if (r.tick - player.lastHitTick >= 18) {
                val sev = clamp(abs(player.lat) / 6.0 + 0.28, 0.28, 0.90)
                player.v = max(0.0, player.v * (1.0 - 0.06 * sev))
                player.yaw = clamp(player.yaw + pushAway * (0.05 + 0.08 * sev), -0.45, 0.45)
                player.roll = clamp(player.roll - pushAway * (0.10 + 0.14 * sev), -0.35, 0.35)
                player.impact = max(player.impact, 0.34 + 0.26 * sev)
                player.impactSeverity = max(player.impactSeverity, sev)
                player.effect = max(player.effect, 0.30 + 0.26 * sev)
                player.lastHitLocalX = -pushAway * 1.04
                player.lastHitLocalS = clamp(ds * 0.45, -1.8, 1.8)
                player.lastHitTick = r.tick
                player.lastHitIsCar = true
                player.rivalBumps++
            }
        }
        player.cornerDisqualified = true
        player.carBumpCooldown = 0.45
        return true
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

    /**
     * Common deterministic road surface & standing water sampler shared across 4-wheel grip,
     * wheel spray particles, audio rain splash, and wet reflection rendering so grip boundaries
     * stay 100% identical across Low / Medium / High graphics presets.
     */
    fun surfaceSampleAt(
        t: EmberTrack,
        s: Double,
        x: Double,
        weather: EmberWeather,
        activeRainSabotageSec: Double = 0.0,
        activeFeature: EmberFeatureKind? = null,
        onShortcut: Boolean = false,
    ): EmberSurfaceSample {
        val ax = abs(x)
        val u = localS(t, s)
        if (onShortcut || activeFeature == EmberFeatureKind.GRAVEL_SLIDE) {
            return EmberSurfaceSample(EmberSurfaceMaterial.GRAVEL, wetness = 0.15, waterDepth = 0.0, gripMult = 0.74, dragAdd = 2.4)
        }
        // Mud sections on Cedar Crest forest dips + outer snow edge on Summit Run
        if (t.id == 1 && (u in 680.0..760.0 || u in 1150.0..1240.0 || u in 2050.0..2130.0) && ax > 2.45) {
            return EmberSurfaceSample(EmberSurfaceMaterial.MUD, wetness = 0.65, waterDepth = 0.12, gripMult = 0.64, dragAdd = 3.2)
        }
        if (t.id == 2 && u > 1850.0 && (weather == EmberWeather.FOG || weather == EmberWeather.RAIN || ax > 3.65)) {
            return EmberSurfaceSample(EmberSurfaceMaterial.SNOW, wetness = 0.45, waterDepth = 0.0, gripMult = 0.68, dragAdd = 2.1)
        }
        if (ax > 5.30) {
            return EmberSurfaceSample(EmberSurfaceMaterial.GRASS, wetness = 0.25, waterDepth = 0.0, gripMult = 0.66, dragAdd = 2.8)
        }
        if (ax > 4.55) {
            return EmberSurfaceSample(EmberSurfaceMaterial.SHOULDER, wetness = 0.20, waterDepth = 0.0, gripMult = 0.72, dragAdd = 1.8)
        }
        if (weather == EmberWeather.SNOW) {
            return EmberSurfaceSample(EmberSurfaceMaterial.SNOW, wetness = 0.55, waterDepth = 0.0, gripMult = 0.66, dragAdd = 1.8)
        }
        val stormActive = activeRainSabotageSec > 0.0 ||
            weather == EmberWeather.RAIN ||
            weather == EmberWeather.STORM ||
            (weather == EmberWeather.DYNAMIC && ((u / 550.0).toInt() and 1) == 1)
        val fogMoist = if (weather == EmberWeather.FOG) 0.22 else 0.0
        if (!stormActive && activeFeature != EmberFeatureKind.WET_SLICK) {
            return EmberSurfaceSample(EmberSurfaceMaterial.DRY_ASPHALT, wetness = fogMoist, waterDepth = 0.0, gripMult = 1.0, dragAdd = 0.0)
        }
        // In wet conditions, road crown (|x| < 1.15m) sheds water & stays duller while outer tracks collect puddles
        val onCrown = ax < 1.15
        val trackWet = if (weather == EmberWeather.STORM) 0.96 else if (onCrown) 0.36 else 0.84
        val puddleWave = sin(u * 0.115 + (if (x >= 0.0) 1.4 else -0.7)) * cos(u * 0.043)
        val inPuddle = activeFeature == EmberFeatureKind.WET_SLICK || weather == EmberWeather.STORM && puddleWave > 0.22 || (!onCrown && ax in 1.30..4.35 && puddleWave > 0.48)
        val depth = when {
            activeFeature == EmberFeatureKind.WET_SLICK -> 0.45
            inPuddle -> clamp((puddleWave - 0.22) * 1.15, 0.18, 0.62)
            else -> 0.0
        }
        val mat = if (depth > 0.05) EmberSurfaceMaterial.PUDDLE else EmberSurfaceMaterial.WET_ASPHALT
        val baseGrip = if (weather == EmberWeather.STORM) 0.78 else if (mat == EmberSurfaceMaterial.PUDDLE) 0.88 else if (onCrown) 0.96 else 0.92
        return EmberSurfaceSample(
            material = mat,
            wetness = trackWet,
            waterDepth = depth,
            gripMult = baseGrip,
            dragAdd = depth * 1.1,
        )
    }

    /**
     * Deterministic local streetlamp & roadside workshop lights for night/tunnel visibility tests
     * and dynamic shader sampling.
     */
    fun localLightsForTrack(t: EmberTrack): List<EmberLocalLight> {
        val flip = if (t.mirrored) -1.0 else 1.0
        if (t.id == FOUNDRY_TRACK_ID) {
            val out = mutableListOf<EmberLocalLight>()
            var ls = 90.0
            var idx = 0
            while (ls < t.len - 60.0) {
                val side = (if (idx % 2 == 0) -6.0 else 6.0) * flip
                val isWarehouseCool = (idx % 3) == 1
                out += if (isWarehouseCool) {
                    EmberLocalLight(ls, side, 4.8, 30.0, 0.78f, 0.92f, 1.0f, EmberLightKind.WORKSHOP_COOL)
                } else {
                    EmberLocalLight(ls, side, 5.8, 27.0, 1.00f, 0.68f, 0.24f, EmberLightKind.STREET_AMBER)
                }
                ls += 110.0
                idx++
            }
            out += EmberLocalLight(t.len.toDouble(), 0.0, 6.2, 32.0, 0.85f, 0.96f, 0.90f, EmberLightKind.GANTRY_BEACON)
            return out
        }
        if (t.id == BREAKWATER_TRACK_ID) {
            return listOf(
                // 0..78m unlit dark autumn tree approach, then 3 sequential amber streetlights:
                EmberLocalLight(85.0, -5.9 * flip, 5.8, 25.0, 1.00f, 0.66f, 0.24f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(135.0, 5.9 * flip, 5.8, 25.0, 1.00f, 0.66f, 0.24f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(185.0, -5.9 * flip, 5.8, 25.0, 1.00f, 0.66f, 0.24f, EmberLightKind.STREET_AMBER),
                // Cool white trackside workshop bay right before the 300m bridge opening:
                EmberLocalLight(246.0, 7.2 * flip, 3.2, 29.0, 0.80f, 0.92f, 1.00f, EmberLightKind.WORKSHOP_COOL),
                // Bridge overhead amber lights & finish gantry cool beacon:
                EmberLocalLight(340.0, 5.9 * flip, 5.8, 26.0, 1.00f, 0.68f, 0.26f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(410.0, -5.9 * flip, 5.8, 26.0, 1.00f, 0.68f, 0.26f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(480.0, 5.9 * flip, 5.8, 26.0, 1.00f, 0.68f, 0.26f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(620.0, -5.9 * flip, 5.8, 26.0, 1.00f, 0.68f, 0.26f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(820.0, 5.9 * flip, 5.8, 26.0, 1.00f, 0.68f, 0.26f, EmberLightKind.STREET_AMBER),
                EmberLocalLight(1120.0, 0.0, 6.0, 30.0, 0.82f, 0.96f, 0.88f, EmberLightKind.GANTRY_BEACON),
            )
        }
        val out = mutableListOf<EmberLocalLight>()
        var ls = 120.0
        var idx = 0
        while (ls < t.len - 60.0) {
            val side = (if (idx % 2 == 0) -5.9 else 5.9) * flip
            out += EmberLocalLight(ls, side, 5.8, 26.0, 1.00f, 0.68f, 0.26f, EmberLightKind.STREET_AMBER)
            ls += 150.0
            idx++
        }
        return out
    }

    /**
     * Evaluates smooth additive local light RGB at track-space coordinates (s, x, y).
     * Used on Low tier + car zone probes (bonnet s+1.6, roof s, wing s-1.9) and spray tinting.
     */
    fun sampleLocalLightRgb(
        lights: List<EmberLocalLight>,
        s: Double,
        x: Double,
        y: Double = 0.8,
        visibility: Double = 1.0,
    ): FloatArray {
        var rr = 0f
        var gg = 0f
        var bb = 0f
        val vis = visibility.coerceIn(0.0, 1.0).toFloat()
        for (l in lights) {
            val ds = s - l.s
            if (abs(ds) >= l.radius) continue
            val dx = x - l.x
            val dy = y - l.y
            val dist = sqrt(ds * ds + dx * dx + dy * dy)
            if (dist >= l.radius) continue
            val u = (1.0 - dist / l.radius).coerceIn(0.0, 1.0)
            val smooth = (u * u * (3.0 - 2.0 * u)).toFloat() * vis
            rr += l.r * smooth
            gg += l.g * smooth
            bb += l.b * smooth
        }
        return floatArrayOf(min(1.5f, rr), min(1.5f, gg), min(1.5f, bb))
    }
}

enum class EmberLightKind {
    STREET_AMBER,
    WORKSHOP_COOL,
    GANTRY_BEACON,
}

data class EmberLocalLight(
    val s: Double,
    val x: Double,
    val y: Double,
    val radius: Double,
    val r: Float,
    val g: Float,
    val b: Float,
    val kind: EmberLightKind,
)

enum class EmberSurfaceMaterial {
    DRY_ASPHALT,
    WET_ASPHALT,
    PUDDLE,
    GRAVEL,
    MUD,
    GRASS,
    SNOW,
    SHOULDER,
}

data class EmberSurfaceSample(
    val material: EmberSurfaceMaterial,
    val wetness: Double,
    val waterDepth: Double,
    val gripMult: Double,
    val dragAdd: Double,
)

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
    val extraTurnAmp: Double = 0.0,
    val extraTurnPeriod: Double = 1.0,
    val hasTunnels: Boolean = false,
    val wetBias: Double = 0.0,
    val reversed: Boolean = false,
    val mirrored: Boolean = false,
    val classicV2: Boolean = false,
)

data class EmberSectorInfo(
    val inTunnel: Boolean = false,
    val isBridge: Boolean = false,
    val isTimberViaduct: Boolean = false,
    val isHairpin: Boolean = false,
    val lakeDir: Int = 0,
    val dappledForest: Boolean = false,
)

enum class EmberBodyShape {
    TRACK_COUPE,
    LOW_SUPERCAR,
    HYPER_WEDGE,
    MUSCLE_GT,
    BOXY_4X4_SUV,
}

enum class EmberCarClass(val label: String) {
    ALL("ALL"),
    SUPERCAR("SUPERCAR"),
    HYPERCAR("HYPER"),
    COUPE("COUPE"),
    MUSCLE("MUSCLE"),
    SUV_4X4("4x4 SUV"),
}

data class EmberCarSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val badge: String,
    val carClass: EmberCarClass,
    val shape: EmberBodyShape,
    val skinColors: IntArray,
    val speedStat: Int,
    val accelStat: Int,
    val gripStat: Int,
    val nitroStat: Int,
    val topSpeedMult: Double,
    val accelMult: Double,
    val gripMult: Double,
    val nitroMult: Double,
    val offroadShield: Double,
    val perk: String,
)

enum class EmberFeatureKind {
    BOOST_PAD,
    WET_SLICK,
    GRAVEL_SLIDE,
    CHICANE_BARRIER,
    JUMP_RAMP,
    PIT_LANE,
    COLLECTIBLE,
    SHORTCUT_ENTRY,
}

data class EmberRoadFeature(
    val s: Double,
    val x: Double,
    val halfW: Double,
    val length: Double,
    val kind: EmberFeatureKind,
)

data class EmberFallingRock(
    val id: Int,
    val s: Double,
    val x: Double,
    var y: Double = 8.5,
    var fallVy: Double = 0.0,
    var active: Boolean = false,
)

enum class EmberMode(val wireName: String, val label: String, val description: String) {
    RACE("race", "QUICK RACE", "Battle 2–6 AI drivers across mountain courses."),
    CAREER("career", "CAREER", "Progress through curated championship events & rewards."),
    TIME("time", "TIME TRIAL", "Set your fastest solo lap & chase your Ghost."),
    RALLY("rally", "RALLY STAGE", "Timed rally stages with surface grip changes, co-driver notes & service park."),
    COOP_RELAY("relay", "CO-OP RELAY", "Share 1 car with a teammate — swap seats in Pit Lane."),
    DUEL("duel", "2P TURNS", "Pass & Play turn-based time attack on one phone."),
    SPLIT_SCREEN("split", "SPLIT SCREEN", "Two players race side-by-side simultaneously on 1 device."),
    ELIMINATION("elim", "ELIMINATION", "Last place knocked out every 15 seconds until 1 remains."),
    DRIFT("drift", "DRIFT", "Extra slip angle — build high-speed drift chains."),
    DRAG("drag", "DRAG 1KM", "Flat-out 1,000m quarter-mile launch & nitro timing battle."),
    OFFROAD("offroad", "OFF-ROAD", "Gravel slides, ramps & boulders — 4x4 Thar/SUV paradise."),
    POLICE_CHASE("police", "POLICE CHASE", "Outrun 5-star interceptors, spike strips & chopper pursuit."),
    COP_VS_RACER("cop_vs_racer", "COP VS RACER", "Drive the Police Interceptor — ram & bust fleeing street racers!"),
    BATTLE("battle", "BATTLE", "Ram rivals off-line to score Takedown Knockouts."),
    DEMOLITION("demolition", "DEMOLITION", "Full-contact wreckfest — massive ram shockwaves & smash scores."),
    TANDEM_DRIFT("tandem_drift", "TANDEM DRIFT", "Shadow the lead drift car within 6–26m for x3.0 tandem combos."),
    TRAFFIC_RUSH("traffic_rush", "TRAFFIC RUSH", "90s dense highway blitz — trucks, buses & near-miss combos."),
    TIME_BOMB("time_bomb", "TIME BOMB", "Hit 450m checkpoints for +12s before the bomb detonates."),
    BOSS_RACE("boss_race", "BOSS RACING", "1v1 duel against the Apex Boss W16 hypercar."),
    OPEN_ROAM("roam", "FREE ROAM", "Endless looping highway with impromptu street duels & stars."),
    LONG_DRIVE("long_drive", "LONG DRIVE", "Connected region cruise with road forks & scenic viewpoints."),
    ENDURANCE("endurance", "ENDURANCE", "60s seeded clock · hit sector gates before time runs out."),
    STUNT_TRIAL("stunt", "STUNT TRIAL", "Just for fun — huge jumps and a separate best time."),
    SPECTATE_SABOTAGE("spectate", "SPECTATE", "Watch AI drivers race & vote to trigger rain or obstacles."),
}

data class RoadNode(
    val x: Double,
    val z: Double,
    val y: Double,
    val a: Double,
    val k: Double,
)

data class EmberRaceConfig(
    val rollingStartSpeedKmh: Double = 0.0,
    val cruiseTopSpeedKmh: Double = 208.8,
    val boostTopSpeedKmh: Double = 255.6,
    val startingNitro: Double = 1.0,
    val boostFullDrainSec: Double = 3.6,
    val driftTapWindowMs: Int = 245,
    val driftMinSpeedKmh: Double = 65.0,
    val driftAssistSec: Double = 0.90,
    val exitSlipMinSec: Double = 0.45,
    val exitSlipMaxSec: Double = 2.50,
    val exitAlignSec: Double = 0.20,
    val exitBoostGain: Double = 0.20,
    val exitBoostCallout: String = "EXIT BOOST +20%",
    val rampLipHeightM: Double = 1.15,
    val rampSlopeMult: Double = 0.125,
    val rampUpVelCapMs: Double = 11.2,
    val rampGravityMs2: Double = 18.5,
    val airSteerFactor: Double = 0.35,
    val rampCleanChargeGain: Double = 0.14,
    val rampRoughSpeedKeep: Double = 0.92,
)

data class EmberInput(
    val turn: Double = 0.0,
    val gas: Double = 0.0,
    val brake: Boolean = false,
    val boost: Boolean = false,
    val assist: Double = 0.5,
    val response: Int = 1,
    val isAnalogSteer: Boolean = false,
    val brakeReleasedTap: Boolean = false,
    val handbrake: Boolean = false,
    val shiftUp: Boolean = false,
    val shiftDown: Boolean = false,
    val ability: Boolean = false,
)

data class EmberCar(
    val index: Int,
    var s: Double,
    var totalRoadS: Double = s,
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
    var impactSeverity: Double = 0.0,
    var lastHitLocalX: Double = 0.0,
    var lastHitLocalS: Double = 0.0,
    var lastHitTick: Int = -999,
    var lastHitIsCar: Boolean = false,
    var cool: Double = 0.0,
    var slide: Double = 0.0,
    var effect: Double = 0.0,
    var spec: EmberCarSpec = EmberEngine.carCatalog[0],
    var activeFeature: EmberFeatureKind? = null,
    var isPolice: Boolean = false,
    var eliminated: Boolean = false,
    var health: Double = 1.0,
    var tyreHealth: Double = 1.0,
    var fuel: Double = 1.0,
    var jumpY: Double = 0.0,
    var jumpVz: Double = 0.0,
    var isDrafting: Boolean = false,
    var driftScore: Double = 0.0,
    var nearMisses: Int = 0,
    var takedowns: Int = 0,
    var collectibles: Int = 0,
    var rivalId: String? = null,
    var rivalName: String? = null,
    var rivalHeat: Int = 0,
    var bumpedByPlayerCount: Int = 0,
    var wallScrapes: Int = 0,
    var rivalBumps: Int = 0,
    var maxCleanSpeedKmh: Int = 0,
    var pitStopsCompleted: Int = 0,
    var rivalTactic: EmberRivalTactic = EmberRivalTactic.SMOOTH_APEX,
    // Handling v3 & Exit Boost state
    var steerHoldSec: Double = 0.0,
    var lastSteerSign: Int = 0,
    var prevBraking: Boolean = false,
    var brakeHoldSec: Double = 0.0,
    var driftActive: Boolean = false,
    var driftDir: Double = 0.0,
    var driftGripFactor: Double = 1.0,
    var driftAssistSec: Double = 0.0,
    var bodySlipRad: Double = 0.0,
    var cornerSlipSec: Double = 0.0,
    var straighteningSec: Double = 0.0,
    var slipGapGraceSec: Double = 0.0,
    var cornerPeakBend: Double = 0.0,
    var cornerDisqualified: Boolean = false,
    var carBumpCooldown: Double = 0.0,
    var lastExitBoostS: Double = -500.0,
    var exitBoostFlareSec: Double = 0.0,
    var exitBoostEventTick: Int = -999,
    var cleanCornerExits: Int = 0,
    // Jump / suspension & telemetry state
    var landingCompSec: Double = 0.0,
    var landingTick: Int = -999,
    var landingWasClean: Boolean = false,
    var wheelWetL: Double = 0.0,
    var wheelWetR: Double = 0.0,
    var wheelWaterDepth: Double = 0.0,
    var surfaceMat: EmberSurfaceMaterial = EmberSurfaceMaterial.DRY_ASPHALT,
    var inTunnel: Boolean = false,
    var onBridge: Boolean = false,
    var gear: Int = 1,
    var rpmNorm: Float = 0.25f,
    var prevGas: Double = 0.0,
    var throttleLiftTick: Int = -999,
    var gearShiftTick: Int = -999,
    var bridgeJointTick: Int = -999,
    var abilityId: String = EmberDriverAbility.NITRO_SURGE.id,
    var abilityCooldownSec: Double = 0.0,
    var abilityActiveSec: Double = 0.0,
    var abilityActiveKind: String = "",
    var abilityTriggerTick: Int = -999,
    var empSlowSec: Double = 0.0,
    var engineTemp: Double = 0.0,
    var engineOverheated: Boolean = false,
    var tyrePunctured: Boolean = false,
    var comboMult: Int = 1,
    var comboPoints: Int = 0,
    var comboTimerSec: Double = 0.0,
    var lastShiftOrLandTick: Int = -999,
    var isBoss: Boolean = false,
    val checkpointTimesMs: MutableList<Long> = mutableListOf(),
    val sectorSplitsMs: MutableList<Long> = mutableListOf(),
)

data class EmberRun(
    val track: Int,
    val t: EmberTrack,
    val road: List<RoadNode>,
    val mode: EmberMode,
    val level: Int,
    val cars: MutableList<EmberCar>,
    val features: List<EmberRoadFeature> = emptyList(),
    val skillEffectsEnabled: Boolean = false,
    val weather: EmberWeather = EmberWeather.CLEAR,
    val timeOfDay: EmberTimeOfDay = EmberTimeOfDay.SUNSET,
    val simWearEnabled: Boolean = false,
    val tuning: EmberTuningConfig = EmberTuningConfig(),
    val bodyKit: EmberBodyKit = EmberBodyKit.STOCK,
    val reversed: Boolean = false,
    val mirrored: Boolean = false,
    val upgrades: EmberUpgradeLevels = EmberUpgradeLevels(),
    val mechanicIds: Set<String> = emptySet(),
    val dynamicFeatures: MutableList<EmberRoadFeature> = mutableListOf(),
    val collectedKeys: MutableSet<Int> = HashSet(),
    val nearMissKeys: MutableSet<Int> = HashSet(),
    val laps: Int = 1,
    val totalDistance: Int = t.len,
    val classicHandling: Boolean = false,
    val manualShift: Boolean = false,
    val rallySetup: EmberRallySetup = EmberRallySetup(),
    val rallyDamage: EmberRallyDamageState = EmberRallyDamageState(),
    val config: EmberRaceConfig = EmberEngine.STANDARD_CONFIG,
    val trafficDensity: EmberTrafficDensity = EmberTrafficDensity.OFF,
    val patrolAggression: EmberPatrolAggression = EmberPatrolAggression.STANDARD,
    val trafficCars: MutableList<EmberTrafficVehicle> = mutableListOf(),
    val pursuitState: EmberPursuitState = EmberPursuitState(),
    val enduranceState: EmberEnduranceState? = null,
    val roamDuel: EmberRoamDuelState = EmberRoamDuelState(),
    val brokenBarrierKeys: MutableSet<Double> = HashSet(),
    val fallingRocks: MutableList<EmberFallingRock> = mutableListOf(),
    var timeBombSec: Double = 22.0,
    var trafficRushTimerSec: Double = 90.0,
    var slowMoSec: Double = 0.0,
    var tandemScore: Int = 0,
    var tandemProximity: Double = 0.0,
    var copBustedCount: Int = 0,
    var copTargetCount: Int = 0,
    var demolitionScore: Int = 0,
    var dragPerfectLaunchAwarded: Boolean = false,
    var longDriveTotalDistM: Int = 0,
    var longDriveForkIndex: Int = 0,
    var longDriveActiveFork: EmberForkOffer? = null,
    var enduranceHitInSector: Boolean = false,
    val lapSpanX: Double = 0.0,
    val lapSpanZ: Double = 0.0,
    var time: Double = 0.0,
    var tick: Int = 0,
    var done: Boolean = false,
    var eliminated: Boolean = false,
    var busted: Boolean = false,
    var bustedSec: Double = 0.0,
    var elimTimerSec: Double = 0.0,
    var place: Int = cars.size,
    var margin: Double = 0.0,
    var boostTime: Double = 0.0,
    var relayLeg: Int = 1,
    var relayHandoverPending: Boolean = false,
    var relayHandoverDone: Boolean = false,
    val relayHandoverS: Double = totalDistance * 0.50,
    var activeRainSabotageSec: Double = 0.0,
    var activeWindSabotageSec: Double = 0.0,
    var windDir: Double = 1.0,
    var sabotageVersion: Int = 0,
    var lastSabotageLabel: String? = null,
    var calloutText: String? = null,
    var calloutTick: Int = -999,
)

@Serializable
data class EmberPoseSample(
    val timeMs: Int,
    val s: Float,
    val x: Float,
    val v: Float = 0f,
    val yawRad: Float,
    val rollRad: Float,
    val jumpY: Float = 0f,
    val boost: Boolean = false,
    val brake: Boolean = false,
)

/**
 * Compact RLE-encoded personal ghost replay stored per course and physics version,
 * plus 10 Hz sampled position/orientation track for smooth O(1) interpolated Time Trial ghosts.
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
    val laps: Int = 1,
    val reversed: Boolean = false,
    val mirrored: Boolean = false,
    val classicHandling: Boolean = false,
    val samples: List<EmberPoseSample> = emptyList(),
    val checkpointTimesMs: List<Long> = emptyList(),
) {
    fun isCompatibleWith(
        reqTrack: Int,
        reqLaps: Int,
        reqReversed: Boolean,
        reqMirrored: Boolean,
        reqClassic: Boolean,
    ): Boolean = physicsVersion == EmberEngine.PHYSICS_VERSION &&
        track == reqTrack &&
        laps == reqLaps &&
        reversed == reqReversed &&
        mirrored == reqMirrored &&
        classicHandling == reqClassic
}

class EmberGhostBuilder(
    private val track: Int,
    private val laps: Int = 1,
    private val reversed: Boolean = false,
    private val mirrored: Boolean = false,
    private val classicHandling: Boolean = false,
) {
    private val spans = mutableListOf<EmberGhostSpan>()
    private val samples = mutableListOf<EmberPoseSample>()
    private var lastTurnMilli = 0
    private var lastGas = false
    private var lastBrake = false
    private var lastBoost = false
    private var lastAssistMilli = 500
    private var lastResponse = 1
    private var count = 0
    private var sampleTick = 0

    fun recordTick(input: EmberInput, car: EmberCar? = null) {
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
        if (car != null && (sampleTick == 0 || sampleTick % 12 == 0)) {
            samples += EmberPoseSample(
                timeMs = kotlin.math.round(sampleTick * EmberEngine.DT * 1000.0).toInt(),
                s = car.s.toFloat(),
                x = car.x.toFloat(),
                v = car.v.toFloat(),
                yawRad = car.yaw.toFloat(),
                rollRad = car.roll.toFloat(),
                jumpY = car.jumpY.toFloat(),
                boost = car.boost,
                brake = car.brake,
            )
        }
        sampleTick++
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

    fun build(finishMillis: Long, checkpointTimesMs: List<Long> = emptyList()): EmberGhostRecording {
        flush()
        return EmberGhostRecording(
            physicsVersion = EmberEngine.PHYSICS_VERSION,
            track = track,
            finishMillis = finishMillis,
            spans = spans.toList(),
            laps = laps,
            reversed = reversed,
            mirrored = mirrored,
            classicHandling = classicHandling,
            samples = samples.toList(),
            checkpointTimesMs = checkpointTimesMs.toList(),
        )
    }
}

class EmberGhostPlayer(
    val recording: EmberGhostRecording,
) {
    private val spans = recording.spans
    private val samples = recording.samples
    private val run: EmberRun = EmberEngine.newRun(
        track = recording.track,
        mode = EmberMode.TIME,
        level = 1,
        reversed = recording.reversed,
        mirrored = recording.mirrored,
        laps = recording.laps,
        classicHandling = recording.classicHandling,
    )
    private var spanIndex = 0
    private var spanTick = 0
    private var sampleCursor = 0
    private val interpolatedCar = run.cars[0].copy()

    val car: EmberCar get() = if (samples.size >= 2) interpolatedCar else run.cars[0]
    val finished: Boolean get() = if (samples.size >= 2) (lastTimeMs >= recording.finishMillis) else run.done
    private var lastTimeMs = 0L

    fun stepToTick(targetTick: Int) {
        if (samples.size >= 2) {
            val targetMs = kotlin.math.round(targetTick * EmberEngine.DT * 1000.0).toLong()
            lastTimeMs = targetMs
            while (sampleCursor + 1 < samples.size && samples[sampleCursor + 1].timeMs <= targetMs) {
                sampleCursor++
            }
            val a = samples[sampleCursor]
            val b = samples.getOrNull(sampleCursor + 1)
            if (b != null && b.timeMs > a.timeMs) {
                val t = ((targetMs - a.timeMs).toDouble() / (b.timeMs - a.timeMs).toDouble()).coerceIn(0.0, 1.0)
                interpolatedCar.s = EmberEngine.mix(a.s.toDouble(), b.s.toDouble(), t)
                interpolatedCar.x = EmberEngine.mix(a.x.toDouble(), b.x.toDouble(), t)
                interpolatedCar.v = EmberEngine.mix(a.v.toDouble(), b.v.toDouble(), t)
                interpolatedCar.yaw = EmberEngine.mix(a.yawRad.toDouble(), b.yawRad.toDouble(), t)
                interpolatedCar.roll = EmberEngine.mix(a.rollRad.toDouble(), b.rollRad.toDouble(), t)
                interpolatedCar.jumpY = EmberEngine.mix(a.jumpY.toDouble(), b.jumpY.toDouble(), t)
                interpolatedCar.boost = if (t < 0.5) a.boost else b.boost
                interpolatedCar.brake = if (t < 0.5) a.brake else b.brake
            } else {
                interpolatedCar.s = a.s.toDouble()
                interpolatedCar.x = a.x.toDouble()
                interpolatedCar.v = a.v.toDouble()
                interpolatedCar.yaw = a.yawRad.toDouble()
                interpolatedCar.roll = a.rollRad.toDouble()
                interpolatedCar.jumpY = a.jumpY.toDouble()
                interpolatedCar.boost = a.boost
                interpolatedCar.brake = a.brake
            }
            return
        }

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
