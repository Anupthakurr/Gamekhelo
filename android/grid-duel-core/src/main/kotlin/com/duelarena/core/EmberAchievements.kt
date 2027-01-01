package com.duelarena.core

import kotlinx.serialization.Serializable

@Serializable
data class EmberAchievementSpec(
    val id: String,
    val title: String,
    val description: String,
    val targetValue: Int,
    val unitLabel: String,
    val rewardXp: Int,
    val rewardCredits: Int,
)

data class EmberAchievementProgress(
    val spec: EmberAchievementSpec,
    val currentValue: Int,
    val unlocked: Boolean,
)

data class EmberAchievementEvalResult(
    val newlyUnlocked: List<EmberAchievementSpec>,
    val updatedProgress: Map<String, Int>,
)

/**
 * Offline achievement catalog & anti-cheat evaluator.
 * Rejects solo Time-Trial "wins" and impact-induced collision speed spikes.
 */
object EmberAchievements {
    val all: List<EmberAchievementSpec> = listOf(
        EmberAchievementSpec(
            id = "ach_comeback",
            title = "Back-Row Victor",
            description = "Win a race against 3+ rivals after starting P4 or lower.",
            targetValue = 1,
            unitLabel = "wins",
            rewardXp = 180,
            rewardCredits = 300,
        ),
        EmberAchievementSpec(
            id = "ach_clean_wet",
            title = "Rain Whisperer",
            description = "Complete a wet/storm event cleanly with 0 wall scrapes & 0 rival bumps.",
            targetValue = 1,
            unitLabel = "clean wet runs",
            rewardXp = 160,
            rewardCredits = 250,
        ),
        EmberAchievementSpec(
            id = "ach_first_tune",
            title = "Chassis Engineer",
            description = "Save your first custom tuning setup in the Garage.",
            targetValue = 1,
            unitLabel = "setups",
            rewardXp = 100,
            rewardCredits = 150,
        ),
        EmberAchievementSpec(
            id = "ach_both_lines",
            title = "Dual-Route Explorer",
            description = "Finish both the Breakwater left ramp route and a mirrored/flat route.",
            targetValue = 2,
            unitLabel = "branches",
            rewardXp = 200,
            rewardCredits = 320,
        ),
        EmberAchievementSpec(
            id = "ach_rally_stage",
            title = "Stage Co-Driver",
            description = "Finish a Rally Stage after running Service Park setup.",
            targetValue = 1,
            unitLabel = "stages",
            rewardXp = 175,
            rewardCredits = 280,
        ),
        EmberAchievementSpec(
            id = "ach_250_club",
            title = "Pure 250 km/h",
            description = "Reach 250 km/h on-road without collision bounce spikes.",
            targetValue = 250,
            unitLabel = "km/h",
            rewardXp = 150,
            rewardCredits = 240,
        ),
    )

    fun evaluateAfterRun(
        alreadyUnlocked: Set<String>,
        existingProgress: Map<String, Int>,
        run: EmberRun,
        place: Int,
        totalCars: Int,
        maxCleanSpeedKmh: Int,
        wallScrapes: Int,
        rivalBumps: Int,
        usedServicePark: Boolean,
        customTuneSaved: Boolean,
        tookBreakwaterRamp: Boolean,
        tookBreakwaterFlatOrMirrored: Boolean,
    ): EmberAchievementEvalResult {
        val prog = existingProgress.toMutableMap()
        if (run.mode == EmberMode.STUNT_TRIAL || run.track == EmberEngine.STUNT_TRACK_ID) {
            return EmberAchievementEvalResult(newlyUnlocked = emptyList(), updatedProgress = prog)
        }
        val unlocked = mutableListOf<EmberAchievementSpec>()
        val p = run.cars.firstOrNull()
        val finishedLegally = p != null && p.finish > 0.0 && !run.eliminated && !run.busted

        fun credit(id: String, value: Int) {
            val spec = all.firstOrNull { it.id == id } ?: return
            val prev = prog[id] ?: 0
            val next = maxOf(prev, value.coerceAtMost(spec.targetValue))
            prog[id] = next
            if (next >= spec.targetValue && id !in alreadyUnlocked) {
                unlocked += spec
            }
        }

        if (customTuneSaved) credit("ach_first_tune", 1)

        if (finishedLegally && run.mode != EmberMode.SPECTATE_SABOTAGE && run.mode != EmberMode.OPEN_ROAM && run.mode != EmberMode.LONG_DRIVE && run.mode != EmberMode.ENDURANCE) {
            val hasCompetitiveField = run.mode != EmberMode.TIME &&
                run.mode != EmberMode.DUEL &&
                run.mode != EmberMode.RALLY &&
                totalCars >= 4
            if (hasCompetitiveField && place == 1) {
                credit("ach_comeback", 1)
            }
            val isWetCondition = run.weather == EmberWeather.RAIN || run.weather == EmberWeather.DYNAMIC || run.activeRainSabotageSec > 0.0
            if (isWetCondition && wallScrapes == 0 && rivalBumps == 0) {
                credit("ach_clean_wet", 1)
            }
            if (run.mode == EmberMode.RALLY && usedServicePark) {
                credit("ach_rally_stage", 1)
            }
            if (run.track == EmberEngine.BREAKWATER_TRACK_ID) {
                val curBranches = (prog["ach_both_lines"] ?: 0)
                val maskNext = when {
                    tookBreakwaterRamp && tookBreakwaterFlatOrMirrored -> 2
                    tookBreakwaterRamp || tookBreakwaterFlatOrMirrored -> if (curBranches >= 1) 2 else 1
                    else -> curBranches
                }
                credit("ach_both_lines", maskNext)
            }
        }
        // Speed achievement strictly excludes collision bounce spikes & spectate demos
        if (run.mode != EmberMode.SPECTATE_SABOTAGE && maxCleanSpeedKmh > 0) {
            credit("ach_250_club", maxCleanSpeedKmh)
        }
        return EmberAchievementEvalResult(unlocked, prog)
    }

    fun buildList(unlocked: Set<String>, progress: Map<String, Int>): List<EmberAchievementProgress> =
        all.map { spec ->
            val cur = if (spec.id in unlocked) spec.targetValue else (progress[spec.id] ?: 0).coerceIn(0, spec.targetValue)
            EmberAchievementProgress(spec = spec, currentValue = cur, unlocked = spec.id in unlocked)
        }
}
