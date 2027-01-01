package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Serializable
enum class EmberTrafficDensity(val label: String, val maxActiveCars: Int, val spawnSpacingM: Double) {
    OFF("OFF", 0, 9999.0),
    LOW("LOW", 3, 210.0),
    MEDIUM("MEDIUM", 6, 135.0),
    HIGH("HIGH", 9, 92.0),
}

@Serializable
enum class EmberPatrolAggression(
    val label: String,
    val detectionRate: Double,
    val speedBonusMs: Double,
    val roadblockThreshold: Int,
) {
    OFF("OFF", 0.0, 0.0, 99),
    CALM("CALM", 0.35, 3.0, 3),
    STANDARD("STANDARD", 0.65, 6.2, 2),
    AGGRESSIVE("AGGRESSIVE", 1.05, 9.2, 1),
}

@Serializable
data class EmberPresetRules(
    val rivalSkill: Int = 1, // 0..2
    val trafficDensity: String = EmberTrafficDensity.MEDIUM.name,
    val patrolAggression: String = EmberPatrolAggression.STANDARD.name,
)

@Serializable
enum class EmberPursuitPhase(val label: String) {
    PATROL("PATROL"),
    DETECTION("SPOTTED"),
    INTERCEPT("PURSUIT"),
    ROADBLOCK("ROADBLOCK"),
    COOLDOWN("COOLDOWN"),
    EVADED("EVADED"),
    BUSTED("BUSTED"),
}

data class EmberRoadblock(
    val s: Double,
    val gapLaneX: Double, // passable corridor around gapLaneX (+/- 2.2m clear)
    val leftUnitX: Double,
    val rightUnitX: Double,
    val passed: Boolean = false,
)

data class EmberPursuitState(
    var phase: EmberPursuitPhase = EmberPursuitPhase.PATROL,
    var heatLevel: Int = 0, // 0..3
    var awareness: Double = 0.0, // 0..1 triggers DETECTION -> INTERCEPT
    var pinSec: Double = 0.0, // 0..2.5 triggers BUSTED
    var cooldownSec: Double = 0.0, // 0..8.0 clear -> EVADED
    var nearestUnitDistM: Double = 999.0,
    var roadblock: EmberRoadblock? = null,
    var evadesCompleted: Int = 0,
)

data class EmberTrafficVehicle(
    val id: Int,
    var s: Double,
    var x: Double,
    var v: Double,
    val oncoming: Boolean,
    val colorIndex: Int,
    val isSuv: Boolean,
    var bumpCooldownSec: Double = 0.0,
)

@Serializable
data class EmberForkBranch(
    val targetTrackId: Int,
    val label: String,
    val surfaceHint: String,
    val difficultyLabel: String,
    val weather: EmberWeather,
    val isLeft: Boolean,
)

data class EmberForkOffer(
    val forkIndex: Int,
    val triggerS: Double,
    val leftBranch: EmberForkBranch,
    val rightBranch: EmberForkBranch,
)

data class EmberViewpointSpec(
    val id: String,
    val trackId: Int,
    val s: Double,
    val sideX: Double,
    val title: String,
    val bonusCredits: Int,
)

data class EmberRoamDuelState(
    var active: Boolean = false,
    var targetCarIndex: Int = -1,
    var rivalName: String = "",
    var playerAccumS: Double = 0.0,
    var rivalAccumS: Double = 0.0,
    var leadMeters: Double = 0.0,
    var holdSec: Double = 0.0,
    var suspended: Boolean = false,
    var finishedWon: Boolean? = null,
    var resultNote: String? = null,
    var rewardsGrantedCount: Int = 0,
    val challengedCarIndices: MutableSet<Int> = hashSetOf(),
)

data class EmberEnduranceState(
    val seed: Int = 2027,
    var clockSec: Double = 60.0,
    val maxClockSec: Double = 90.0,
    var distanceMeters: Int = 0,
    var nextGateS: Double = 450.0,
    val gateIntervalM: Double = 450.0,
    var gatesCleared: Int = 0,
    var cleanSectors: Int = 0,
    var currentSectorClean: Boolean = true,
    var lastAddedSec: Double = 0.0,
    var expired: Boolean = false,
)

data class EmberNightCupStage(
    val stageIndex: Int, // 0..2
    val title: String,
    val trackId: Int,
    val reversed: Boolean,
    val mirrored: Boolean,
    val weather: EmberWeather,
    val timeOfDay: EmberTimeOfDay,
    val note: String,
)

@Serializable
data class EmberCustomFeaturePin(
    val sMeters: Int,
    val laneX: Float,
    val kindName: String,
)

data class EmberTrackValidationResult(
    val isValid: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val snappedPins: List<EmberCustomFeaturePin>,
)

data class EmberDryRunResult(
    val passed: Boolean,
    val finishMillis: Long,
    val avgSpeedKmh: Int,
    val topSpeedKmh: Int,
    val summary: String,
)

object EmberM3Systems {

    val connectedOrder: IntArray = intArrayOf(0, 1, 2, 6, 3, 4) // Lake Asahi -> Cedar Crest -> Summit Run -> Foundry Quay -> Monsoon Ghats -> Khardung Ridge

    val scenicViewpoints: List<EmberViewpointSpec> = listOf(
        EmberViewpointSpec("vp_asahi", 0, 560.0, 4.1, "Lake Asahi Overlook", 90),
        EmberViewpointSpec("vp_cedar", 1, 1480.0, 4.1, "Cedar Timber Viaduct Bay", 110),
        EmberViewpointSpec("vp_summit", 2, 2240.0, 4.1, "Summit Alpine Rest", 130),
        EmberViewpointSpec("vp_foundry", 6, 1760.0, 4.1, "Foundry Drydock Pier", 120),
        EmberViewpointSpec("vp_ghats", 3, 1820.0, 4.1, "Monsoon Cascade Pullout", 140),
    )

    val nightCupStages: List<EmberNightCupStage> = listOf(
        EmberNightCupStage(
            stageIndex = 0,
            title = "Night Cup 1 · Asahi Lights",
            trackId = 0,
            reversed = false,
            mirrored = false,
            weather = EmberWeather.CLEAR,
            timeOfDay = EmberTimeOfDay.NIGHT,
            note = "Forward · Coastal streetlamps & bridge run",
        ),
        EmberNightCupStage(
            stageIndex = 1,
            title = "Night Cup 2 · Cedar Fog Reverse",
            trackId = 1,
            reversed = true,
            mirrored = false,
            weather = EmberWeather.FOG,
            timeOfDay = EmberTimeOfDay.NIGHT,
            note = "Reversed · Thick mountain fog & muddy verges",
        ),
        EmberNightCupStage(
            stageIndex = 2,
            title = "Night Cup 3 · Foundry Mirror Storm",
            trackId = 6,
            reversed = false,
            mirrored = true,
            weather = EmberWeather.RAIN,
            timeOfDay = EmberTimeOfDay.NIGHT,
            note = "Mirrored · Rain-slicked harbour quay finale",
        ),
    )

    fun forkOfferForTrack(currentTrackId: Int, forkIndex: Int): EmberForkOffer {
        val pos = connectedOrder.indexOf(currentTrackId).takeIf { it >= 0 } ?: 0
        val fastNextId = connectedOrder[(pos + 1) % connectedOrder.size]
        val altNextId = connectedOrder[(pos + 2) % connectedOrder.size]
        fun describeBranch(tid: Int, isLeft: Boolean): EmberForkBranch = when (tid) {
            1 -> EmberForkBranch(1, "CEDAR CREST", "Wet Shortcut · Timber Bridge", "MED", EmberWeather.RAIN, isLeft)
            2 -> EmberForkBranch(2, "SUMMIT RUN", "High Elevation · Frost Shoulder", "HARD", EmberWeather.FOG, isLeft)
            6 -> EmberForkBranch(6, "FOUNDRY QUAY", "Wide Harbour Highway · Fast", "LOW", EmberWeather.CLEAR, isLeft)
            3 -> EmberForkBranch(3, "MONSOON GHATS", "Tight Hairpins · Rain", "HARD", EmberWeather.RAIN, isLeft)
            4 -> EmberForkBranch(4, "KHARDUNG RIDGE", "Gravel Pass · Jumps", "EXTREME", EmberWeather.DYNAMIC, isLeft)
            else -> EmberForkBranch(0, "LAKE ASAHI", "Lakeside Highway · Flowing", "LOW", EmberWeather.CLEAR, isLeft)
        }
        val leftId = if (forkIndex % 2 == 0) fastNextId else altNextId
        val rightId = if (forkIndex % 2 == 0) altNextId else fastNextId
        return EmberForkOffer(
            forkIndex = forkIndex,
            triggerS = 980.0,
            leftBranch = describeBranch(leftId, isLeft = true),
            rightBranch = describeBranch(rightId, isLeft = false),
        )
    }

    fun stepPursuit(
        state: EmberPursuitState,
        aggression: EmberPatrolAggression,
        playerSpeedMs: Double,
        playerS: Double,
        policeDistancesM: List<Double>,
        playerBumpedCop: Boolean,
        seedTick: Int,
        dt: Double,
        alwaysChaseMode: Boolean,
    ) {
        if (aggression == EmberPatrolAggression.OFF && !alwaysChaseMode) {
            state.phase = EmberPursuitPhase.PATROL
            state.heatLevel = 0
            state.awareness = 0.0
            state.pinSec = 0.0
            state.cooldownSec = 0.0
            state.roadblock = null
            return
        }
        val minCopDist = policeDistancesM.minOrNull() ?: 999.0
        state.nearestUnitDistM = minCopDist
        val anyCloseBox = minCopDist < 8.5
        val anyVisual = minCopDist < 105.0

        when (state.phase) {
            EmberPursuitPhase.PATROL -> {
                val offense = (playerSpeedMs > 34.0 && anyVisual) || playerBumpedCop || alwaysChaseMode
                if (offense) {
                    state.awareness = min(1.0, state.awareness + aggression.detectionRate.coerceAtLeast(0.5) * dt * 1.8)
                    if (alwaysChaseMode || state.awareness >= 0.45) {
                        state.phase = EmberPursuitPhase.DETECTION
                        state.heatLevel = max(1, state.heatLevel)
                    }
                } else {
                    state.awareness = max(0.0, state.awareness - dt * 0.4)
                }
            }

            EmberPursuitPhase.DETECTION -> {
                if (alwaysChaseMode || anyVisual || playerBumpedCop) {
                    state.awareness = min(1.0, state.awareness + aggression.detectionRate.coerceAtLeast(0.55) * dt * 1.4)
                    if (state.awareness >= 1.0 || alwaysChaseMode) {
                        state.phase = EmberPursuitPhase.INTERCEPT
                        state.heatLevel = max(1, state.heatLevel)
                        state.cooldownSec = 0.0
                    }
                } else {
                    state.awareness = max(0.0, state.awareness - dt * 0.65)
                    if (state.awareness <= 0.05) state.phase = EmberPursuitPhase.PATROL
                }
            }

            EmberPursuitPhase.INTERCEPT, EmberPursuitPhase.ROADBLOCK -> {
                if (playerBumpedCop) {
                    state.heatLevel = min(3, state.heatLevel + 1)
                } else if (minCopDist < 28.0 && state.heatLevel < 2 && playerSpeedMs > 42.0) {
                    state.heatLevel = 2
                }
                if (state.roadblock == null && state.heatLevel >= aggression.roadblockThreshold) {
                    val rbS = playerS + 175.0
                    val gapLeft = ((seedTick / 60) % 2) == 0
                    val gapX = if (gapLeft) -2.85 else 2.85
                    state.roadblock = EmberRoadblock(
                        s = rbS,
                        gapLaneX = gapX,
                        leftUnitX = if (gapLeft) 2.2 else -2.3,
                        rightUnitX = if (gapLeft) 0.1 else 0.2,
                    )
                    state.phase = EmberPursuitPhase.ROADBLOCK
                }
                val activeRb = state.roadblock
                if (activeRb != null && playerS > activeRb.s + 14.0) {
                    state.roadblock = null
                    state.phase = EmberPursuitPhase.INTERCEPT
                }
                if (anyCloseBox && playerSpeedMs < 9.8) {
                    state.pinSec += dt
                    if (state.pinSec >= 2.5) {
                        state.phase = EmberPursuitPhase.BUSTED
                    }
                } else {
                    state.pinSec = max(0.0, state.pinSec - dt * 0.6)
                    if (!anyVisual && !alwaysChaseMode && minCopDist > 112.0) {
                        state.phase = EmberPursuitPhase.COOLDOWN
                        state.cooldownSec = 0.0
                    }
                }
            }

            EmberPursuitPhase.COOLDOWN -> {
                if (minCopDist < 95.0) {
                    state.phase = EmberPursuitPhase.INTERCEPT
                    state.cooldownSec = 0.0
                } else {
                    state.cooldownSec += dt
                    if (state.cooldownSec >= 8.0) {
                        state.phase = EmberPursuitPhase.EVADED
                        state.evadesCompleted++
                        state.heatLevel = 0
                        state.roadblock = null
                    }
                }
            }

            EmberPursuitPhase.EVADED, EmberPursuitPhase.BUSTED -> Unit
        }
    }

    fun stepRoamDuel(
        duel: EmberRoamDuelState,
        playerSDelta: Double,
        playerX: Double,
        targetSDelta: Double,
        suspendedForJunction: Boolean,
        dt: Double,
    ) {
        if (!duel.active || duel.finishedWon != null) return
        duel.playerAccumS += max(0.0, playerSDelta)
        duel.rivalAccumS += max(0.0, targetSDelta)
        duel.suspended = suspendedForJunction
        if (suspendedForJunction) {
            duel.resultNote = "OFF ROUTE · RETURN TO MAIN ROAD"
            return
        }
        val gap = duel.playerAccumS - duel.rivalAccumS
        duel.leadMeters = gap
        val cuttingOffRoad = abs(playerX) > 5.05
        if (cuttingOffRoad) {
            duel.holdSec = 0.0
            duel.resultNote = "CUT DETECTED · LEAD HOLD RESET"
            return
        }
        when {
            gap >= 150.0 -> {
                duel.holdSec += dt
                duel.resultNote = "HOLD +150m LEAD (${String.format("%.1f", duel.holdSec)}/2.0s)"
                if (duel.holdSec >= 2.0) {
                    duel.finishedWon = true
                    duel.active = false
                    duel.resultNote = "DUEL WON AGAINST ${duel.rivalName.uppercase()}!"
                }
            }
            gap <= -150.0 -> {
                duel.holdSec += dt
                if (duel.holdSec >= 2.0) {
                    duel.finishedWon = false
                    duel.active = false
                    duel.resultNote = "${duel.rivalName.uppercase()} PULLED AWAY (+150m)"
                }
            }
            else -> {
                duel.holdSec = max(0.0, duel.holdSec - dt * 0.5)
                duel.resultNote = null
            }
        }
    }

    fun stepEndurance(
        state: EmberEnduranceState,
        playerS: Double,
        playerWasHitInSector: Boolean,
        dt: Double,
    ) {
        if (state.expired) return
        state.clockSec = max(0.0, state.clockSec - dt)
        state.distanceMeters = max(state.distanceMeters, playerS.roundToInt())
        if (playerWasHitInSector) state.currentSectorClean = false
        while (playerS >= state.nextGateS) {
            val baseAdd = max(11.0, 15.5 - state.gatesCleared * 0.35)
            val cleanBonus = if (state.currentSectorClean) 3.0 else 0.0
            val added = baseAdd + cleanBonus
            state.clockSec = min(state.maxClockSec, state.clockSec + added)
            state.lastAddedSec = added
            state.gatesCleared++
            if (state.currentSectorClean) state.cleanSectors++
            state.currentSectorClean = true
            state.nextGateS += state.gateIntervalM
        }
        if (state.clockSec <= 0.0) {
            state.clockSec = 0.0
            state.expired = true
        }
    }

    fun deterministicTrafficForSeed(
        seed: Int,
        density: EmberTrafficDensity,
        trackLen: Int,
        gatesCleared: Int = 0,
    ): MutableList<EmberTrafficVehicle> {
        val baseCount = density.maxActiveCars
        if (baseCount <= 0) return mutableListOf()
        val extra = if (gatesCleared > 0) min(3, gatesCleared / 2) else 0
        val count = (baseCount + extra).coerceIn(1, 12)
        val out = ArrayList<EmberTrafficVehicle>(count)
        var h = (seed.toLong() * 1103515245L + 12345L) and 0x7FFFFFFFL
        for (i in 0 until count) {
            h = (h * 1664525L + 1013904223L) and 0x7FFFFFFFL
            val oncoming = (i % 3) == 1
            val laneX = if (oncoming) -2.35 else if (i % 2 == 0) 2.25 else 0.45
            val offsetS = 140.0 + i * max(58.0, (trackLen - 220.0) / count) + ((h % 35).toDouble())
            val spd = if (oncoming) 16.0 + (h % 7) else 19.0 + (h % 9)
            out += EmberTrafficVehicle(
                id = i + 1,
                s = offsetS % max(300, trackLen - 40),
                x = laneX,
                v = spd,
                oncoming = oncoming,
                colorIndex = (h % 5).toInt(),
                isSuv = (i % 4) == 0,
            )
        }
        return out
    }

    fun snapPinToRoad(rawStationM: Int, rawLaneX: Float, kindName: String, trackLen: Int): EmberCustomFeaturePin {
        val safeMin = 140
        val safeMax = max(safeMin + 40, trackLen - 140)
        val snappedS = (((rawStationM + 10) / 20) * 20).coerceIn(safeMin, safeMax)
        val allowedLanes = floatArrayOf(-2.8f, -1.5f, 0f, 1.5f, 2.8f)
        val snappedX = allowedLanes.minBy { abs(it - rawLaneX) }
        return EmberCustomFeaturePin(sMeters = snappedS, laneX = snappedX, kindName = kindName)
    }

    fun validateCustomTrack(cfg: EmberCustomTrackConfig): EmberTrackValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (cfg.name.trim().length < 2) errors += "Circuit name must be at least 2 characters."
        if (cfg.lengthMeters !in 1400..6000) errors += "Length must be between 1,400 m and 6,000 m."
        if (cfg.curvinessPct > 110 && cfg.elevationPct > 115) {
            warnings += "Extreme curvature paired with high elevation crests — test with CPU Dry Run."
        }
        val snapped = cfg.customPins
            .map { snapPinToRoad(it.sMeters, it.laneX, it.kindName, cfg.lengthMeters.coerceIn(1400, 6000)) }
            .sortedBy { it.sMeters }

        for (i in 0 until snapped.lastIndex) {
            val a = snapped[i]
            val b = snapped[i + 1]
            if (b.sMeters - a.sMeters < 35) {
                if (abs(a.laneX - b.laneX) < 2.2f || a.kindName == "CHICANE_BARRIER" || b.kindName == "CHICANE_BARRIER") {
                    errors += "Pins at ${a.sMeters}m and ${b.sMeters}m are too close (<35m) cleanly — move one farther downroad."
                }
            }
        }
        return EmberTrackValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings,
            snappedPins = snapped,
        )
    }

    fun runCustomTrackDryRun(cfg: EmberCustomTrackConfig): EmberDryRunResult {
        val valRes = validateCustomTrack(cfg)
        if (!valRes.isValid) {
            return EmberDryRunResult(
                passed = false,
                finishMillis = 0L,
                avgSpeedKmh = 0,
                topSpeedKmh = 0,
                summary = valRes.errors.first(),
            )
        }
        val cleanCfg = cfg.copy(customPins = valRes.snappedPins)
        val t = EmberEngine.makeTrackFromCustom(cleanCfg)
        val w = EmberWeather.entries.firstOrNull { it.name == cleanCfg.weather } ?: EmberWeather.CLEAR
        val tod = EmberTimeOfDay.entries.firstOrNull { it.name == cleanCfg.timeOfDay } ?: EmberTimeOfDay.SUNSET
        val run = EmberEngine.newRun(
            track = 0,
            mode = EmberMode.TIME,
            level = 1,
            carCount = 1,
            customTrack = t,
            weather = w,
            timeOfDay = tod,
            laps = 1,
        )
        var topKmh = 0
        val maxTicks = 120 * 140 // 140s safety timeout
        while (!run.done && run.tick < maxTicks) {
            val cpuIn = EmberEngine.cpu(run, run.cars[0])
            EmberEngine.step(run, cpuIn)
            val kmh = (run.cars[0].v * 3.6).roundToInt()
            if (kmh > topKmh) topKmh = kmh
        }
        val car = run.cars[0]
        val finished = car.finish > 0.0
        val finishMs = (car.finish * 1000.0).roundToInt().toLong()
        val avgKmh = if (car.finish > 0.0) ((t.len / car.finish) * 3.6).roundToInt() else 0
        return EmberDryRunResult(
            passed = finished && avgKmh >= 65,
            finishMillis = finishMs,
            avgSpeedKmh = avgKmh,
            topSpeedKmh = topKmh,
            summary = if (finished) {
                "CPU Dry Run PASSED · ${EmberEngine.formatLapMillis(finishMs)} (Avg $avgKmh km/h, Max $topKmh km/h)"
            } else {
                "CPU Dry Run stalled before finish — reduce curvature or move blocking pins."
            },
        )
    }

    fun isColdAirCondition(trackId: Int, timeOfDay: EmberTimeOfDay, weather: EmberWeather): Boolean =
        trackId == 2 || trackId == 4 || timeOfDay == EmberTimeOfDay.NIGHT || weather == EmberWeather.FOG || sin(trackId * 0.7) < -99.0
}
