package com.duelarena.core

import kotlinx.serialization.Serializable

/**
 * Authoritative pure Kotlin rules for Grid Duel (7x7 board, 5+ in a row wins).
 * Mirrors `backend/src/rules.ts` identically and is verified against `shared-tests/grid-duel-cases.json`.
 */
@Serializable
data class GridDuelState(
    val boardSize: Int = GridDuelEngine.BOARD_SIZE,
    val connectLength: Int = GridDuelEngine.CONNECT_LENGTH,
    val cells: List<Int> = List(GridDuelEngine.BOARD_SIZE * GridDuelEngine.BOARD_SIZE) { 0 },
    val firstPlayer: PlayerMark = PlayerMark.P1,
    val currentPlayer: PlayerMark? = PlayerMark.P1,
    val status: GameStatus = GameStatus.IN_PROGRESS,
    val winner: PlayerMark? = null,
    val endReason: EndReason? = null,
    val winningLine: List<CellCoord> = emptyList(),
    val lastMove: CellCoord? = null,
    val moveCount: Int = 0,
    val version: Int = 0,
    val missedTurnsP1: Int = 0,
    val missedTurnsP2: Int = 0,
) {
    fun cellAt(row: Int, col: Int): PlayerMark? {
        if (row !in 0 until boardSize || col !in 0 until boardSize) return null
        return PlayerMark.fromCode(cells[row * boardSize + col])
    }

    fun isTerminal(): Boolean = status != GameStatus.IN_PROGRESS

    fun missedTurnsFor(player: PlayerMark): Int =
        if (player == PlayerMark.P1) missedTurnsP1 else missedTurnsP2

    fun nextStarterForRematch(): PlayerMark = firstPlayer.other()
}

object GridDuelEngine : TurnBasedGameRules<GridDuelState, CellCoord> {
    override val gameId: String = "grid-duel"
    override val displayName: String = "Grid Duel"

    const val BOARD_SIZE = 7
    const val CONNECT_LENGTH = 5
    const val MAX_CONSECUTIVE_MISSED_TURNS = 2
    const val TURN_DURATION_MS = 20_000L
    const val DISCONNECT_GRACE_MS = 30_000L

    private val DIRECTIONS = arrayOf(
        intArrayOf(0, 1),   // Horizontal
        intArrayOf(1, 0),   // Vertical
        intArrayOf(1, 1),   // Diagonal down-right
        intArrayOf(1, -1),  // Diagonal down-left
    )

    override fun createInitialState(firstPlayer: PlayerMark): GridDuelState {
        return GridDuelState(
            boardSize = BOARD_SIZE,
            connectLength = CONNECT_LENGTH,
            cells = List(BOARD_SIZE * BOARD_SIZE) { 0 },
            firstPlayer = firstPlayer,
            currentPlayer = firstPlayer,
            status = GameStatus.IN_PROGRESS,
            winner = null,
            endReason = null,
            winningLine = emptyList(),
            lastMove = null,
            moveCount = 0,
            version = 0,
            missedTurnsP1 = 0,
            missedTurnsP2 = 0,
        )
    }

    fun createFromBoardRows(
        rows: List<String>,
        firstPlayer: PlayerMark,
        lastMove: CellCoord? = null,
    ): GridDuelState {
        require(rows.size == BOARD_SIZE && rows.all { it.length == BOARD_SIZE }) {
            "Board must be ${BOARD_SIZE}x${BOARD_SIZE}"
        }
        val flat = MutableList(BOARD_SIZE * BOARD_SIZE) { 0 }
        var count = 0
        for (r in 0 until BOARD_SIZE) {
            for (c in 0 until BOARD_SIZE) {
                val ch = rows[r][c]
                val code = when (ch) {
                    '1' -> 1
                    '2' -> 2
                    '0', '.' -> 0
                    else -> throw IllegalArgumentException("Invalid cell char '$ch'")
                }
                flat[r * BOARD_SIZE + c] = code
                if (code != 0) count++
            }
        }
        val p1Count = flat.count { it == 1 }
        val p2Count = flat.count { it == 2 }
        val nextPlayer = if (p1Count == p2Count) firstPlayer else firstPlayer.other()

        // Always check for a win BEFORE checking for a draw.
        val winCheck = lastMove?.let { findWinningLineAt(flat, BOARD_SIZE, CONNECT_LENGTH, it.row, it.col) }
            ?: findAnyWinningLine(flat, BOARD_SIZE, CONNECT_LENGTH)

        return if (winCheck != null) {
            GridDuelState(
                cells = flat,
                firstPlayer = firstPlayer,
                currentPlayer = null,
                status = GameStatus.WIN,
                winner = winCheck.first,
                endReason = EndReason.FIVE_IN_A_ROW,
                winningLine = winCheck.second,
                lastMove = lastMove,
                moveCount = count,
                version = count,
            )
        } else if (count >= BOARD_SIZE * BOARD_SIZE) {
            GridDuelState(
                cells = flat,
                firstPlayer = firstPlayer,
                currentPlayer = null,
                status = GameStatus.DRAW,
                winner = null,
                endReason = EndReason.BOARD_FULL,
                winningLine = emptyList(),
                lastMove = lastMove,
                moveCount = count,
                version = count,
            )
        } else {
            GridDuelState(
                cells = flat,
                firstPlayer = firstPlayer,
                currentPlayer = nextPlayer,
                status = GameStatus.IN_PROGRESS,
                lastMove = lastMove,
                moveCount = count,
                version = count,
            )
        }
    }

    override fun validateMove(state: GridDuelState, player: PlayerMark, move: CellCoord): MoveError? {
        if (state.isTerminal()) return MoveError.GAME_OVER
        if (state.currentPlayer != player) return MoveError.WRONG_TURN
        if (move.row !in 0 until state.boardSize || move.col !in 0 until state.boardSize) {
            return MoveError.OUT_OF_BOUNDS
        }
        if (state.cells[move.row * state.boardSize + move.col] != 0) {
            return MoveError.CELL_OCCUPIED
        }
        return null
    }

    override fun applyMove(state: GridDuelState, player: PlayerMark, move: CellCoord): MoveResult<GridDuelState> {
        val error = validateMove(state, player, move)
        if (error != null) return MoveResult.Rejected(error)

        val nextCells = state.cells.toMutableList()
        nextCells[move.row * state.boardSize + move.col] = player.code
        val nextMoveCount = state.moveCount + 1
        val nextMissedP1 = if (player == PlayerMark.P1) 0 else state.missedTurnsP1
        val nextMissedP2 = if (player == PlayerMark.P2) 0 else state.missedTurnsP2

        // Rule: Check for a win BEFORE checking for a draw (full-board final move win must win!).
        val winLine = findWinningLineAt(nextCells, state.boardSize, state.connectLength, move.row, move.col)
        if (winLine != null) {
            return MoveResult.Success(
                state.copy(
                    cells = nextCells,
                    currentPlayer = null,
                    status = GameStatus.WIN,
                    winner = player,
                    endReason = EndReason.FIVE_IN_A_ROW,
                    winningLine = winLine.second,
                    lastMove = move,
                    moveCount = nextMoveCount,
                    version = state.version + 1,
                    missedTurnsP1 = nextMissedP1,
                    missedTurnsP2 = nextMissedP2,
                )
            )
        }

        if (nextMoveCount >= state.boardSize * state.boardSize) {
            return MoveResult.Success(
                state.copy(
                    cells = nextCells,
                    currentPlayer = null,
                    status = GameStatus.DRAW,
                    winner = null,
                    endReason = EndReason.BOARD_FULL,
                    winningLine = emptyList(),
                    lastMove = move,
                    moveCount = nextMoveCount,
                    version = state.version + 1,
                    missedTurnsP1 = nextMissedP1,
                    missedTurnsP2 = nextMissedP2,
                )
            )
        }

        return MoveResult.Success(
            state.copy(
                cells = nextCells,
                currentPlayer = player.other(),
                status = GameStatus.IN_PROGRESS,
                winner = null,
                endReason = null,
                winningLine = emptyList(),
                lastMove = move,
                moveCount = nextMoveCount,
                version = state.version + 1,
                missedTurnsP1 = nextMissedP1,
                missedTurnsP2 = nextMissedP2,
            )
        )
    }

    fun applyTimeout(state: GridDuelState): GridDuelState {
        if (state.isTerminal() || state.currentPlayer == null) return state
        val timedOutPlayer = state.currentPlayer
        val nextMissedP1 = if (timedOutPlayer == PlayerMark.P1) state.missedTurnsP1 + 1 else state.missedTurnsP1
        val nextMissedP2 = if (timedOutPlayer == PlayerMark.P2) state.missedTurnsP2 + 1 else state.missedTurnsP2
        val playerMissed = if (timedOutPlayer == PlayerMark.P1) nextMissedP1 else nextMissedP2

        return if (playerMissed >= MAX_CONSECUTIVE_MISSED_TURNS) {
            state.copy(
                currentPlayer = null,
                status = GameStatus.FORFEIT,
                winner = timedOutPlayer.other(),
                endReason = EndReason.TIMEOUT_FORFEIT,
                version = state.version + 1,
                missedTurnsP1 = nextMissedP1,
                missedTurnsP2 = nextMissedP2,
            )
        } else {
            state.copy(
                currentPlayer = timedOutPlayer.other(),
                version = state.version + 1,
                missedTurnsP1 = nextMissedP1,
                missedTurnsP2 = nextMissedP2,
            )
        }
    }

    fun resign(state: GridDuelState, player: PlayerMark): GridDuelState {
        if (state.isTerminal()) return state
        return state.copy(
            currentPlayer = null,
            status = GameStatus.FORFEIT,
            winner = player.other(),
            endReason = EndReason.RESIGN,
            version = state.version + 1,
        )
    }

    fun forfeitDisconnect(state: GridDuelState, disconnectedPlayer: PlayerMark): GridDuelState {
        if (state.isTerminal()) return state
        return state.copy(
            currentPlayer = null,
            status = GameStatus.FORFEIT,
            winner = disconnectedPlayer.other(),
            endReason = EndReason.DISCONNECT_FORFEIT,
            version = state.version + 1,
        )
    }

    fun voidOutage(state: GridDuelState): GridDuelState {
        if (state.isTerminal()) return state
        return state.copy(
            currentPlayer = null,
            status = GameStatus.VOID_OUTAGE,
            winner = null,
            endReason = EndReason.SERVICE_OUTAGE,
            version = state.version + 1,
        )
    }

    fun createRematchState(previous: GridDuelState): GridDuelState {
        return createInitialState(previous.nextStarterForRematch())
    }

    override fun legalMoves(state: GridDuelState): List<CellCoord> {
        if (state.isTerminal()) return emptyList()
        val moves = ArrayList<CellCoord>(state.boardSize * state.boardSize - state.moveCount)
        for (r in 0 until state.boardSize) {
            for (c in 0 until state.boardSize) {
                if (state.cells[r * state.boardSize + c] == 0) {
                    moves.add(CellCoord(r, c))
                }
            }
        }
        return moves
    }

    internal fun findWinningLineAt(
        cells: List<Int>,
        size: Int,
        connect: Int,
        row: Int,
        col: Int,
    ): Pair<PlayerMark, List<CellCoord>>? {
        if (row !in 0 until size || col !in 0 until size) return null
        val code = cells[row * size + col]
        val mark = PlayerMark.fromCode(code) ?: return null

        for (dir in DIRECTIONS) {
            val dr = dir[0]
            val dc = dir[1]
            val line = ArrayList<CellCoord>(connect + 2)

            // Step backwards to start of run
            var r = row
            var c = col
            while (r - dr in 0 until size && c - dc in 0 until size && cells[(r - dr) * size + (c - dc)] == code) {
                r -= dr
                c -= dc
            }
            // Collect full contiguous run (5 or more marks, ordered deterministically)
            while (r in 0 until size && c in 0 until size && cells[r * size + c] == code) {
                line.add(CellCoord(r, c))
                r += dr
                c += dc
            }
            if (line.size >= connect) {
                return mark to line
            }
        }
        return null
    }

    internal fun findAnyWinningLine(
        cells: List<Int>,
        size: Int,
        connect: Int,
    ): Pair<PlayerMark, List<CellCoord>>? {
        for (r in 0 until size) {
            for (c in 0 until size) {
                val res = findWinningLineAt(cells, size, connect, r, c)
                if (res != null) return res
            }
        }
        return null
    }

    internal fun isWinningAtPrimitive(
        board: IntArray,
        size: Int,
        connect: Int,
        row: Int,
        col: Int,
        code: Int,
    ): Boolean {
        for (dir in DIRECTIONS) {
            val dr = dir[0]
            val dc = dir[1]
            var count = 1
            var r = row + dr
            var c = col + dc
            while (r in 0 until size && c in 0 until size && board[r * size + c] == code) {
                count++
                r += dr
                c += dc
            }
            r = row - dr
            c = col - dc
            while (r in 0 until size && c in 0 until size && board[r * size + c] == code) {
                count++
                r -= dr
                c -= dc
            }
            if (count >= connect) return true
        }
        return false
    }
}
