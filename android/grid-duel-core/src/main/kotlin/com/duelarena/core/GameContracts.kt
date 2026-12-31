package com.duelarena.core

import kotlinx.serialization.Serializable

@Serializable
enum class PlayerMark(val code: Int, val symbolLabel: String, val shapeLabel: String) {
    P1(1, "O", "Vermilion ring"),
    P2(2, "X", "Ink cross");

    fun other(): PlayerMark = if (this == P1) P2 else P1

    companion object {
        fun fromCode(code: Int): PlayerMark? = when (code) {
            1 -> P1
            2 -> P2
            else -> null
        }
    }
}

@Serializable
enum class GameStatus {
    IN_PROGRESS,
    WIN,
    DRAW,
    FORFEIT,
    VOID_OUTAGE
}

@Serializable
enum class MoveError {
    OUT_OF_BOUNDS,
    CELL_OCCUPIED,
    WRONG_TURN,
    GAME_OVER,
    DUPLICATE_ACTION,
    VERSION_MISMATCH,
    UNAUTHORIZED
}

@Serializable
enum class AiDifficulty(val label: String, val timeBudgetMs: Long) {
    EASY("Easy", 150L),
    MEDIUM("Medium", 250L),
    HARD("Hard", 800L),
    EXPERT("Expert", 1400L)
}

@Serializable
enum class EndReason {
    FIVE_IN_A_ROW,
    BOARD_FULL,
    RESIGN,
    TIMEOUT_FORFEIT,
    DISCONNECT_FORFEIT,
    SERVICE_OUTAGE
}

@Serializable
data class CellCoord(val row: Int, val col: Int)

/**
 * Reusable pure game contract so additional board games can plug into DuelArena
 * without modifying the app shell, networking, or persistence layers.
 */
interface TurnBasedGameRules<TState, TMove> {
    val gameId: String
    val displayName: String
    fun createInitialState(firstPlayer: PlayerMark = PlayerMark.P1): TState
    fun validateMove(state: TState, player: PlayerMark, move: TMove): MoveError?
    fun applyMove(state: TState, player: PlayerMark, move: TMove): MoveResult<TState>
    fun legalMoves(state: TState): List<TMove>
}

sealed class MoveResult<out TState> {
    data class Success<TState>(val state: TState) : MoveResult<TState>()
    data class Rejected(val error: MoveError) : MoveResult<Nothing>()
}
