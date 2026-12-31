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
    const val PHYSICS_VERSION: Int = 2
    const val DT: Double = 1.0 / 120.0

    val tracks: List<EmberTrack> = listOf(
        EmberTrack(0, "Lake Asahi", 2240, "Rolling bends · boost exits", 0.43, 0.18, 89.0, 46.0, 4.2),
        EmberTrack(1, "Cedar Crest", 2880, "Forest chicanes · cones", 0.48, 0.23, 68.0, 37.0, 6.8),
        EmberTrack(2, "Summit Run", 3640, "Fast switchbacks · crests", 0.56, 0.27, 63.0, 33.0, 8.2),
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

    private fun rawHeadingNoWindow(t: EmberTrack, s: Double): Double {
        val extra = if (t.extraTurnAmp > 0.0) t.extraTurnAmp * sin((s + 40.0) / t.extraTurnPeriod) else 0.0
        return t.a * sin((s - 15.0) / t.l) + t.b * sin((s + 25.0) / t.k) + 0.085 * sin(s / 25.0) + extra
    }

    fun heading(t: EmberTrack, s: Double): Double {
        val q = sat((s - 12.0) / 135.0) * sat((t.len - s + 30.0) / 145.0)
        val mirrorSign = if (t.mirrored) -1.0 else 1.0
        if (!t.reversed) {
            return mirrorSign * q * rawHeadingNoWindow(t, s)
        }
        val u = clamp(t.len - s, 0.0, t.len.toDouble())
        return mirrorSign * q * rawHeadingNoWindow(t, u)
    }

    fun bend(t: EmberTrack, s: Double): Double = (heading(t, s + 1.0) - heading(t, s - 1.0)) * 0.5

    fun height(t: EmberTrack, s: Double): Double {
        val sampleS = if (t.reversed) t.len - s else s
        return t.rise * (sin((sampleS + 109.0) / 142.0) + 0.41 * sin((sampleS - 85.0) / 80.0) + 0.12 * cos((sampleS + 18.0) / 42.0))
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
    ): List<EmberRoadFeature> {
        val flip = if (t.mirrored) -1.0 else 1.0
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

    fun spawn(
        index: Int,
        carSpec: EmberCarSpec = carCatalog[0],
        isPolice: Boolean = false,
        rivalDriver: EmberRivalDriver? = null,
        rivalHeat: Int = 0,
    ): EmberCar = EmberCar(
        index = index,
        s = index * 9.5,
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
    ): EmberRun {
        val rawBase = customTrack ?: tracks.getOrNull(track) ?: error("Invalid Ember track index: $track")
        val transformedBase = transformTrack(rawBase, reversed = reversed || rawBase.reversed, mirrored = mirrored || rawBase.mirrored)
        val t = if (mode == EmberMode.DRAG) {
            transformedBase.copy(len = 1050, a = 0.0, b = 0.0, rise = 0.0, extraTurnAmp = 0.0, hasTunnels = false, desc = "1 km Flat Drag Strip")
        } else {
            transformedBase
        }
        val clampedLevel = level.coerceIn(0, 2)
        val count = when {
            mode == EmberMode.SPLIT_SCREEN -> carCount.coerceIn(2, 6)
            mode == EmberMode.TIME || mode == EmberMode.DUEL || mode == EmberMode.COOP_RELAY -> 1
            mode == EmberMode.OPEN_ROAM || mode == EmberMode.SPECTATE_SABOTAGE -> carCount.coerceIn(4, 6)
            else -> carCount.coerceIn(2, 6)
        }
        val playerSpec = carSpecById(playerCarId)
        val aiPool = carCatalog.filter { it.id != playerSpec.id }
        val cars = MutableList(count) { i ->
            val policeCar = (mode == EmberMode.POLICE_CHASE && i > 0)
            val rivalDriver = if (i > 0 && !policeCar && mode != EmberMode.SPLIT_SCREEN) {
                EmberWorldCatalog.aiRivals[(i - 1) % EmberWorldCatalog.aiRivals.size]
            } else {
                null
            }
            val heat = rivalDriver?.let { rivalHeats[it.id] ?: 0 } ?: 0
            val spec = when {
                i == 0 -> playerSpec
                policeCar -> carSpecById("defender_v8")
                !useVariedAi -> carCatalog[0]
                else -> aiPool[((i - 1) * 3 + track) % aiPool.size]
            }
            spawn(i, spec, isPolice = policeCar, rivalDriver = rivalDriver, rivalHeat = heat).also { car ->
                if (policeCar) {
                    // Interceptors spawn behind & slightly offset to hunt player down!
                    car.s = max(0.0, 22.0 - i * 11.0)
                    car.x = if (i % 2 == 0) -2.2 else 2.2
                }
            }
        }
        if (mode == EmberMode.POLICE_CHASE) {
            cars[0].s = 48.0
            cars[0].x = 0.0
        } else if (mode == EmberMode.SPLIT_SCREEN || mode == EmberMode.DRAG) {
            cars.forEachIndexed { idx, c ->
                c.s = (idx / 2) * 8.5
                c.x = if (idx % 2 == 0) -1.65 else 1.65
            }
        } else if (cars.size == 1) {
            cars[0].x = 0.0
        }
        val needsFreshRoad = customTrack != null || mode == EmberMode.DRAG || t.reversed || t.mirrored || roadCache == null
        val road = if (needsFreshRoad) makeRoad(t) else roadCache!!
        val features = if (hazardsEnabled || t.id >= 3 || mode == EmberMode.COOP_RELAY || mode == EmberMode.SPECTATE_SABOTAGE) {
            featuresForTrack(
                t = t,
                isOffroad = mode == EmberMode.OFFROAD,
                isDrag = mode == EmberMode.DRAG,
                isRelay = mode == EmberMode.COOP_RELAY,
            )
        } else {
            emptyList()
        }
        return EmberRun(
            track = track,
            t = t,
            road = road,
            mode = mode,
            level = clampedLevel,
            cars = cars,
            features = features,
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
        val nitro = inputs.boost && !braking && !outOfFuel && p.nitro > 0.001 && v > 9.0 && p.cool <= 0.0

        p.steer += (steer - p.steer) * (1.0 - exp(-(if (steer == 0.0) 13.0 else rate) * DT))
        p.brake = braking
        p.boost = nitro
        p.surge += ((if (nitro) 1.0 else 0.0) - p.surge) * 7.0 * DT

        val hasTurboMech = "mech_turbo" in r.mechanicIds
        val hasAeroMech = "mech_aero" in r.mechanicIds
        val hasPitMech = "mech_pit" in r.mechanicIds
        val hasRestorerMech = "mech_restorer" in r.mechanicIds
        val tuneNitro = if (isUser) 1.0 + r.tuning.nitroMix * 0.045 + r.upgrades.nitro * 0.04 + (if (hasTurboMech) 0.03 else 0.0) else 1.0
        if (nitro) {
            val drainRate = DT / (3.6 * spec.nitroMult * tuneNitro)
            p.nitro = max(0.0, p.nitro - drainRate)
            if (p.nitro <= 0.002) p.cool = 1.3
            if (isUser) r.boostTime += DT
        } else if (v > 11.0 && p.cool <= 0.0 && abs(p.x) < 4.65) {
            val regenTuning = if (isUser) 1.0 - r.tuning.nitroMix * 0.03 else 1.0
            p.nitro = min(1.0, p.nitro + DT * 0.060 * spec.nitroMult * regenTuning * (1.0 - 0.24 * abs(p.steer)))
        }

        p.cool = max(0.0, p.cool - DT)
        p.impact = max(0.0, p.impact - DT)
        p.effect = max(0.0, p.effect - DT)

        // Vertical jump / airtime physics
        val wasAirborne = p.jumpY > 0.05
        if (wasAirborne || p.jumpVz > 0.0) {
            p.jumpY += p.jumpVz * DT
            p.jumpVz -= 18.5 * DT
            if (p.jumpY <= 0.0) {
                p.jumpY = 0.0
                p.jumpVz = 0.0
                p.effect = 0.25
                if (isUser) {
                    p.nitro = min(1.0, p.nitro + 0.14)
                    r.calloutText = "AIRTIME LANDING +14% NITRO"
                    r.calloutTick = r.tick
                }
            }
        }
        val airborne = p.jumpY > 0.05

        // Track surface / hazard / shortcut / pit / collectible detection along s & x
        var onBoostPad = false
        var onShortcut = false
        var inPitLane = false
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
                EmberFeatureKind.WET_SLICK -> if (!airborne) {
                    surfaceSlip = max(surfaceSlip, 0.36 * (1.0 - spec.offroadShield))
                    extraDrag = max(extraDrag, 1.4 * (1.0 - spec.offroadShield))
                }
                EmberFeatureKind.GRAVEL_SLIDE -> if (!airborne) {
                    surfaceSlip = max(surfaceSlip, 0.28 * (1.0 - spec.offroadShield))
                    extraDrag = max(extraDrag, 2.5 * (1.0 - spec.offroadShield))
                }
                EmberFeatureKind.CHICANE_BARRIER -> if (!airborne && p.impact <= 0.0) {
                    val away = if (p.x >= f.x) 1.0 else -1.0
                    p.v *= (0.76 + 0.14 * spec.offroadShield)
                    p.lat = away * max(3.4, abs(p.lat) * 0.5 + 2.5)
                    p.x = clamp(f.x + away * (f.halfW + 1.02), -5.2, 5.2)
                    p.impact = 0.45
                    p.effect = 0.32
                    if (isUser) p.wallScrapes += 4
                    if (r.simWearEnabled || r.mode == EmberMode.BATTLE || r.mode == EmberMode.POLICE_CHASE) {
                        val wearResist = (if (hasRestorerMech) 0.65 else 1.0) * (1.0 - r.upgrades.armor * 0.12)
                        p.health = max(0.25, p.health - 0.12 * wearResist * (1.0 - spec.offroadShield * 0.5))
                    }
                }
                EmberFeatureKind.JUMP_RAMP -> if (!airborne && v > 16.0 && ds < 3.5) {
                    p.jumpVz = clamp(v * 0.20, 4.5, 11.2)
                    p.jumpY = 0.08
                    if (isUser) {
                        r.calloutText = "BIG AIR JUMP!"
                        r.calloutTick = r.tick
                    }
                }
                EmberFeatureKind.SHORTCUT_ENTRY -> {
                    onShortcut = true
                }
                EmberFeatureKind.PIT_LANE -> {
                    inPitLane = true
                    val pitSpeedMult = if (hasPitMech) 1.65 else 1.0
                    if (p.tyreHealth < 0.99 || p.health < 0.99) p.pitStopsCompleted++
                    p.health = min(1.0, p.health + DT * 0.75 * pitSpeedMult)
                    p.tyreHealth = min(1.0, p.tyreHealth + DT * 0.85 * pitSpeedMult)
                    p.fuel = min(1.0, p.fuel + DT * 0.90 * pitSpeedMult)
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

        // Dynamic weather + active Spectator rain sabotage + Sim tyre wear & fuel consumption
        val sabotageRain = if (r.activeRainSabotageSec > 0.0) 0.24 else 0.0
        val weatherWet = max(
            sabotageRain,
            when (r.weather) {
                EmberWeather.DYNAMIC -> if (((p.s / 550.0).toInt() % 2) == 1) 0.24 else 0.04
                else -> r.weather.wetFactor
            },
        ) * (1.0 - spec.offroadShield * 0.85)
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
                        r.calloutText = "NEAR MISS +14% NITRO!"
                        r.calloutTick = r.tick
                    }
                }
            }
        }
        p.isDrafting = drafting

        val lateralDemand = cur * v * v
        val rawOff = sat((abs(p.x) - 4.55) / 0.65)
        val off = if (onShortcut || airborne) 0.0 else rawOff * (1.0 - spec.offroadShield * 0.72)
        val kitGrip = if (isUser) r.bodyKit.gripBonus + r.upgrades.grip * 0.025 + (if (hasAeroMech) 0.04 else 0.0) else 0.0
        val tuneGrip = if (isUser) r.tuning.suspension * 0.035 else 0.0
        val driftModeSlip = if (r.mode == EmberMode.DRIFT) 0.86 else 1.0
        val gripBase = (if (braking) 17.2 else 14.8) * p.tyreHealth
        val grip = gripBase * (spec.gripMult + kitGrip + tuneGrip) * driftModeSlip * (1.0 - surfaceSlip) * (1.0 - weatherWet)
        val help = inputs.assist
        val assist = clamp(lateralDemand * help, -grip, grip)
        val steeringScale = (0.30 + 0.70 * sat(v / 17.0)) * (if (braking) 1.12 else 1.0)
        val lateralForce = clamp(assist + p.steer * 26.0 * steeringScale * (0.95 + 0.05 * spec.gripMult), -grip * 1.8, grip * 1.8)
        val skid = if (airborne) 0.0 else sat((abs(lateralForce) - grip) / grip)
        p.slide = skid * (0.3 + 0.7 * sat(v / 44.0))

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
        val restoring = if (isUser) -p.x * 0.42 else 0.0
        p.lat += (lateralForce - lateralDemand + restoring + windForce - p.lat * (if (braking) 2.05 else 2.68)) * DT
        val latBound = min(13.0, v * 0.60)
        p.lat = clamp(p.lat, -latBound, latBound)
        p.x += p.lat * DT

        val kitSpeed = if (isUser) r.bodyKit.speedBonus + r.upgrades.engine * 0.015 + (if (hasAeroMech) 0.025 else 0.0) else 0.0
        val tuneSpeed = if (isUser) r.tuning.gearRatio * 0.025 else 0.0
        val tuneAccel = if (isUser) -r.tuning.gearRatio * 0.025 + r.upgrades.engine * 0.015 + (if (hasTurboMech) 0.025 else 0.0) else 0.0
        val damageMult = if (r.simWearEnabled || r.mode == EmberMode.BATTLE) (0.78 + 0.22 * p.health) else 1.0
        val draftBonus = if (drafting) 1.06 else 1.0
        val fuelCapMult = if (outOfFuel) 0.55 else 1.0
        val topNormal = 58.0 * (spec.topSpeedMult + kitSpeed + tuneSpeed) * damageMult * draftBonus * fuelCapMult
        val topBoost = 71.0 * (spec.topSpeedMult + kitSpeed + tuneSpeed) * (if (onBoostPad) 1.05 else 1.0) * draftBonus
        val draftDrag = if (drafting) 0.72 else 1.0
        val drag = (0.00273 / (spec.topSpeedMult * spec.topSpeedMult)) * v * v * draftDrag
        val boostThrust = 17.0 * (spec.accelMult + tuneAccel) * (0.92 + 0.08 * spec.nitroMult)
        val normalThrust = 9.5 * (spec.accelMult + tuneAccel)
        val engine = (if (nitro || onBoostPad) boostThrust else normalThrust) * max(accel, if (nitro || onBoostPad) 1.0 else 0.0) * (if (outOfFuel) 0.5 else 1.0)
        val pitCap = if (inPitLane) min(topNormal, 32.0) else topBoost
        val resistance = 0.62 + drag + extraDrag + off * (1.9 + v * 0.115) +
            (if (braking) 19.0 else 0.0) + p.slide * 3.4 + (if (accel == 0.0 && !nitro && !onBoostPad) 1.5 else 0.0)
        p.v = clamp(v + (engine - resistance) * DT, 0.0, min(pitCap, if (nitro || onBoostPad) topBoost else max(topNormal, v)))
        if (p.v > topNormal && !nitro && !onBoostPad) p.v = max(topNormal, p.v - 6.0 * DT)

        if (abs(p.x) > 5.35) {
            val side = sign(p.x)
            if (p.impact <= 0.0 && abs(p.lat) > 0.9) {
                p.v *= 0.84
                p.impact = 0.38
                p.effect = 0.28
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

        p.yaw += (atan2(p.lat, max(9.0, v)) + 0.042 * p.steer * sat(v / 10.0) - p.yaw) * min(1.0, DT * 10.0)
        p.roll += (clamp(-lateralForce * 0.0017, -0.06, 0.06) - p.roll) * DT * 8.0
        val shortcutGain = if (onShortcut) 1.12 else 1.0
        p.s += sqrt(max(0.0, p.v * p.v - p.lat * p.lat)) * DT * shortcutGain / (1.0 - p.x * cur)

        // Open Roam endlessly loops track cleanly without ending race!
        if (r.mode == EmberMode.OPEN_ROAM && p.s >= r.t.len - 20.0) {
            p.s -= (r.t.len - 20.0)
        } else if (p.finish == 0.0 && p.s >= r.t.len) {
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
        val baseTop = if (i <= 3) {
            cpuTops[r.level] + (i - 2) * 1.45
        } else {
            cpuTops[r.level] + 2.6 + (i - 4) * 0.7
        }
        val rivalBonusTop = if (!p.isPolice && p.rivalHeat >= 25) (p.rivalHeat / 100.0) * 3.8 else 0.0
        val top = (if (p.isPolice) baseTop + 7.5 else baseTop) + rivalBonusTop
        val target = min(top, sqrt((16.0 + 6.8 * r.level) / (look + 0.00001))) + 0.55 * sin(p.s * 0.017 + i)
        val player = r.cars[0]
        var lane = if (p.isPolice && !player.eliminated && player.finish == 0.0 && abs(player.s - p.s) < 60.0) {
            // Police interceptors match player lateral lane to intercept & box!
            clamp(player.x + (if (i % 2 == 0) -0.9 else 0.9), -4.5, 4.5)
        } else if (!p.isPolice && p.rivalHeat >= 50 && abs(player.s - p.s) < 22.0 && player.finish == 0.0 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
            // Heated rival / Nemesis defends inside apex and challenges player aggressively!
            clamp(player.x + (if (i % 2 == 0) -1.25 else 1.25), -4.2, 4.2)
        } else {
            (if (i % 2 == 0) -1.6 else 1.6) + 0.80 * sin(p.s * 0.012 + i * 0.93) +
                clamp(105.0 * bend(r.t, p.s + 24.0), -1.05, 1.05)
        }
        var slow = false
        for (q in r.cars) {
            if (!p.isPolice && q !== p && q.s > p.s && q.s - p.s < 23.0 && abs(q.x - lane) < 2.35) {
                lane = clamp(q.x + (if (q.x >= 0.0) -2.75 else 2.75), -4.15, 4.15)
                if (q.s - p.s < 7.0 && abs(q.x - p.x) < 1.8 && p.v > q.v) slow = true
            }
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
                }
            }
        }
        val err = lane - p.x
        val turn = clamp((err * 5.0 - p.lat * 1.55 + bend(r.t, p.s) * p.v * p.v * 0.17) / 26.0, -1.0, 1.0)
        val wantCatchup = p.isPolice && p.s < player.s + 3.0
        val gas = if (slow) 0.0 else sat((target - p.v) * 0.9 + (if (wantCatchup) 1.0 else 0.7)) * (1.0 - 0.025 * max(0, 3 - i))
        val brake = !wantCatchup && (slow || p.v > target + 2.5)
        val boost = (r.level == 2 && i == r.cars.lastIndex && look < 0.005 && p.v > 46.0 && r.time > 8.0) ||
            (p.isPolice && p.s < player.s - 8.0 && p.nitro > 0.25 && look < 0.009) ||
            (p.rivalHeat >= 60 && p.s < player.s + 4.0 && p.nitro > 0.4 && look < 0.006 && r.time > 6.0)
        return EmberInput(turn = turn, gas = gas, brake = brake, boost = boost, assist = 0.83)
    }

    fun step(r: EmberRun, userInput: EmberInput, user2Input: EmberInput? = null) {
        if (r.done) return
        if (r.activeRainSabotageSec > 0.0) r.activeRainSabotageSec = max(0.0, r.activeRainSabotageSec - DT)
        if (r.activeWindSabotageSec > 0.0) r.activeWindSabotageSec = max(0.0, r.activeWindSabotageSec - DT)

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
                p.s = min(r.t.len + 160.0, p.s + p.v * DT)
                continue
            }
            drive(r, p, controls[i])
        }
        for (ai in r.cars.indices) {
            val a = r.cars[ai]
            if (a.finish > 0.0 || a.eliminated || a.jumpY > 0.5) continue
            for (bi in (ai + 1) until r.cars.size) {
                val b = r.cars[bi]
                if (b.finish > 0.0 || b.eliminated || b.jumpY > 0.5) continue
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
                        if (a.index == 0 || b.index == 0) {
                            val rival = if (a.index == 0) b else a
                            r.cars[0].wallScrapes += 2
                            rival.bumpedByPlayerCount++
                            if (rival.rivalName != null && rival.bumpedByPlayerCount == 1 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                                r.calloutText = "${rival.rivalName!!.uppercase()} REMEMBERS THAT BUMP!"
                                r.calloutTick = r.tick
                            }
                        }
                        if (r.mode == EmberMode.BATTLE && trail.index == 0) {
                            lead.health = max(0.0, lead.health - 0.35)
                            if (lead.health <= 0.0 && !lead.eliminated) {
                                lead.eliminated = true
                                a.takedowns++
                                r.calloutText = "TAKEDOWN KNOCKOUT!"
                                r.calloutTick = r.tick
                            }
                        }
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
                        if (a.index == 0 || b.index == 0) {
                            val rival = if (a.index == 0) b else a
                            r.cars[0].wallScrapes += 1
                            rival.bumpedByPlayerCount++
                            if (rival.rivalName != null && rival.bumpedByPlayerCount == 1 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                                r.calloutText = "${rival.rivalName!!.uppercase()} REMEMBERS THAT BUMP!"
                                r.calloutTick = r.tick
                            }
                        }
                        if (r.mode == EmberMode.BATTLE && (a.index == 0 || b.index == 0)) {
                            val rival = if (a.index == 0) b else a
                            rival.health = max(0.0, rival.health - 0.28)
                            if (rival.health <= 0.0 && !rival.eliminated) {
                                rival.eliminated = true
                                r.cars[0].takedowns++
                                r.calloutText = "SIDE-SLAM TAKEDOWN!"
                                r.calloutTick = r.tick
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

        // Police Chase Mode: busted if police stay within 7m while player < 18 km/h for 2.5s
        val you = r.cars[0]
        if (r.mode == EmberMode.POLICE_CHASE && you.finish == 0.0) {
            val copClose = r.cars.any { it.isPolice && abs(it.s - you.s) < 7.5 && abs(it.x - you.x) < 3.4 }
            if (copClose && you.v < 9.5) {
                r.bustedSec += DT
                if (r.bustedSec >= 2.5) {
                    r.busted = true
                    r.done = true
                    r.calloutText = "BUSTED BY INTERCEPTORS!"
                    r.calloutTick = r.tick
                }
            } else {
                r.bustedSec = max(0.0, r.bustedSec - DT * 0.6)
            }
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
        if (r.mode == EmberMode.SPECTATE_SABOTAGE) {
            if (r.cars.all { it.finish > 0.0 || it.eliminated }) r.done = true
        } else if (r.mode != EmberMode.OPEN_ROAM && you.finish > 0.0) {
            r.done = true
        }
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
    val extraTurnAmp: Double = 0.0,
    val extraTurnPeriod: Double = 1.0,
    val hasTunnels: Boolean = false,
    val wetBias: Double = 0.0,
    val reversed: Boolean = false,
    val mirrored: Boolean = false,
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

enum class EmberMode(val wireName: String, val label: String, val description: String) {
    RACE("race", "QUICK RACE", "Battle 2–6 AI drivers across mountain courses."),
    CAREER("career", "CAREER", "Progress through curated championship events & rewards."),
    TIME("time", "TIME TRIAL", "Set your fastest solo lap & chase your Ghost."),
    COOP_RELAY("relay", "CO-OP RELAY", "Share 1 car with a teammate — swap seats in Pit Lane."),
    DUEL("duel", "2P TURNS", "Pass & Play turn-based time attack on one phone."),
    SPLIT_SCREEN("split", "SPLIT SCREEN", "Two players race side-by-side simultaneously on 1 device."),
    ELIMINATION("elim", "ELIMINATION", "Last place knocked out every 15 seconds until 1 remains."),
    DRIFT("drift", "DRIFT", "Extra slip angle — build high-speed drift chains."),
    DRAG("drag", "DRAG 1KM", "Flat-out 1,000m quarter-mile launch & nitro timing battle."),
    OFFROAD("offroad", "OFF-ROAD", "Gravel slides, ramps & boulders — 4x4 Thar/SUV paradise."),
    POLICE_CHASE("police", "POLICE CHASE", "Outrun relentless interceptors to the safe finish line."),
    BATTLE("battle", "BATTLE", "Ram rivals off-line to score Takedown Knockouts."),
    OPEN_ROAM("roam", "FREE ROAM", "Endless looping highway with jumps, shortcuts & stars."),
    SPECTATE_SABOTAGE("spectate", "SPECTATE", "Watch AI drivers race & vote to trigger rain or obstacles."),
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
    var pitStopsCompleted: Int = 0,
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
    val relayHandoverS: Double = t.len * 0.50,
    var activeRainSabotageSec: Double = 0.0,
    var activeWindSabotageSec: Double = 0.0,
    var windDir: Double = 1.0,
    var sabotageVersion: Int = 0,
    var lastSabotageLabel: String? = null,
    var calloutText: String? = null,
    var calloutTick: Int = -999,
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
