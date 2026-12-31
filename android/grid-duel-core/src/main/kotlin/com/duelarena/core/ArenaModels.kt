package com.duelarena.core

import kotlinx.serialization.Serializable

/**
 * Canonical six-game IDs and metadata shared across Android, replays, and Cloudflare DO backend.
 */
@Serializable
enum class ArenaGameId(
    val id: String,
    val title: String,
    val rulesVersion: Int,
    val rankedEligible: Boolean,
    val onlineTurnSeconds: Int,
    val hasDifficulty: Boolean,
    val isDiceGame: Boolean,
    val shortGoal: String,
    val rulesSummary: String,
) {
    GRID(
        id = "grid",
        title = "Grid Duel",
        rulesVersion = 1,
        rankedEligible = true,
        onlineTurnSeconds = 20,
        hasDifficulty = true,
        isDiceGame = false,
        shortGoal = "Five in a row wins",
        rulesSummary = "Two sides alternate placing rings and crosses on a 7×7 grid. Connect five or more horizontally, vertically, or diagonally to win. Full board without a line is a draw.",
    ),
    CHESS(
        id = "chess",
        title = "Chess",
        rulesVersion = 1,
        rankedEligible = true,
        onlineTurnSeconds = 60,
        hasDifficulty = true,
        isDiceGame = false,
        shortGoal = "Checkmate the king",
        rulesSummary = "Fox controls the light pieces and moves first. Supports castling, en passant, promotion, check, checkmate, stalemate, threefold repetition, 50-move rule, and insufficient material draws.",
    ),
    LUDO(
        id = "ludo",
        title = "Ludo",
        rulesVersion = 1,
        rankedEligible = false,
        onlineTurnSeconds = 20,
        hasDifficulty = false,
        isDiceGame = true,
        shortGoal = "Race all four home",
        rulesSummary = "Two opposite seats with four tokens (A–D). Roll a 6 to enter from yard. Exact finish required. Safe stars protect stacks; captures and sixes grant an extra roll (3rd consecutive 6 forfeits that roll).",
    ),
    CHECKERS(
        id = "checkers",
        title = "Checkers",
        rulesVersion = 1,
        rankedEligible = true,
        onlineTurnSeconds = 20,
        hasDifficulty = true,
        isDiceGame = false,
        shortGoal = "Capture or block all",
        rulesSummary = "Twelve pieces each on dark squares of an 8×8 board. Captures are mandatory. Chain jumps continue with the same checker until no jump remains, except crowning ends the turn immediately.",
    ),
    BOXES(
        id = "boxes",
        title = "Dots & Boxes",
        rulesVersion = 1,
        rankedEligible = true,
        onlineTurnSeconds = 20,
        hasDifficulty = true,
        isDiceGame = false,
        shortGoal = "Claim the most boxes",
        rulesSummary = "5×5 dots form 16 squares and 40 edges. Closing one or two boxes grants another turn. Highest score wins; 8–8 is a draw.",
    ),
    SNAKES(
        id = "snakes",
        title = "Snakes & Ladders",
        rulesVersion = 1,
        rankedEligible = false,
        onlineTurnSeconds = 20,
        hasDifficulty = false,
        isDiceGame = true,
        shortGoal = "Reach square 100",
        rulesSummary = "Start at 0 off a 10×10 serpentine board. Climb ladders and slide down snakes. Overshooting 100 stays put and ends your turn. Both sides use the same fair die.",
    );

    companion object {
        fun fromId(id: String): ArenaGameId? = entries.firstOrNull { it.id == id }
    }
}

@Serializable
data class ArenaAction(
    val to: Int? = null,
    val from: Int? = null,
    val promote: Int? = null,
    val capture: Int? = null,
    val ep: Int? = null,
    val rook: Int? = null,
    val token: Int? = null,
    val roll: Boolean? = null,
)

@Serializable
data class ArenaLastAction(
    val to: Int? = null,
    val from: Int? = null,
    val promote: Int? = null,
    val capture: Int? = null,
    val ep: Int? = null,
    val rook: Int? = null,
    val token: Int? = null,
    val roll: Boolean? = null,
    val die: Int? = null,
    val got: Int? = null,
    val landed: Int? = null,
    val skip: String? = null,
    val caught: List<Int>? = null,
)

/**
 * Unified serializable game state matching `gameplay/rules.js` & `replays.json` exactly.
 * Result: null = in progress, 0 = seat 0 (Fox), 1 = seat 1 (Raven), 2 = draw.
 */
@Serializable
data class ArenaState(
    val id: String,
    val v: Int = 1,
    val ply: Int = 0,
    val turn: Int = 0,
    val result: Int? = null,
    val reason: String = "",
    val b: List<Int> = emptyList(),
    val line: List<Int>? = null,
    val claim: List<Int>? = null,
    val score: List<Int>? = null,
    val die: Int = 0,
    val sixes: Int = 0,
    val chain: Int = -1,
    val rights: Int = 0,
    val ep: Int = -1,
    val quiet: Int = 0,
    val hist: List<String> = emptyList(),
    val last: ArenaLastAction? = null,
) {
    fun isTerminal(): Boolean = result != null
}

/**
 * Registry contract for adding future board games cleanly without altering host UI/server code.
 */
interface ArenaGameEngine {
    val meta: ArenaGameId
    fun create(): ArenaState
    fun actions(state: ArenaState): List<ArenaAction>
    fun apply(state: ArenaState, requested: ArenaAction, die: Int? = null): ArenaState
    fun bot(state: ArenaState, random: kotlin.random.Random = kotlin.random.Random.Default): ArenaAction?
}
