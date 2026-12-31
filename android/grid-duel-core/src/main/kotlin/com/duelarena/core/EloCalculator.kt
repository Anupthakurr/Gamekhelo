package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.roundToInt

@Serializable
enum class RankTier(val label: String, val minRating: Int) {
    BRONZE("Bronze", 0),
    SILVER("Silver", 1150),
    GOLD("Gold", 1350),
    PLATINUM("Platinum", 1550),
    DIAMOND("Diamond", 1750),
    MASTER("Master", 1950),
    GRANDMASTER("Grandmaster", 2150),
    LEGEND("Legend", 2350);

    companion object {
        fun fromRating(rating: Int): RankTier =
            entries.lastOrNull { rating >= it.minRating } ?: BRONZE
    }
}

data class EloResult(
    val newRatingA: Int,
    val newRatingB: Int,
    val deltaA: Int,
    val deltaB: Int,
)

object EloCalculator {
    const val DEFAULT_RATING = 1000
    const val MIN_RATING = 100

    fun compute(ratingA: Int, ratingB: Int, scoreA: Double, kFactor: Int = 32): EloResult {
        val expectedA = 1.0 / (1.0 + 10.0.pow((ratingB - ratingA) / 400.0))
        val expectedB = 1.0 - expectedA
        val rawDeltaA = (kFactor * (scoreA - expectedA)).roundToInt()
        val rawDeltaB = (kFactor * ((1.0 - scoreA) - expectedB)).roundToInt()
        val newA = (ratingA + rawDeltaA).coerceAtLeast(MIN_RATING)
        val newB = (ratingB + rawDeltaB).coerceAtLeast(MIN_RATING)
        return EloResult(
            newRatingA = newA,
            newRatingB = newB,
            deltaA = newA - ratingA,
            deltaB = newB - ratingB,
        )
    }
}

@Serializable
object RewardPolicy {
    const val ONLINE_WIN_COINS = 30
    const val ONLINE_DRAW_COINS = 10
    const val TOURNAMENT_PARTICIPATION_COINS = 40
    const val TOURNAMENT_WIN_COINS = 120
}
