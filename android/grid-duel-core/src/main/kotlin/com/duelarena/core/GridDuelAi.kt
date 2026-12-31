package com.duelarena.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Pure Kotlin on-device AI for Grid Duel.
 * Runs off the UI thread, supports cooperative cancellation, and always returns a legal move.
 */
data class AiHint(val coord: CellCoord, val reason: String)

class GridDuelAi(private val random: Random = Random.Default) {

    private companion object {
        const val WIN_SCORE = 1_000_000
        const val OPEN_4_SCORE = 120_000
        const val CLOSED_4_SCORE = 18_000
        const val OPEN_3_SCORE = 8_500
        const val CLOSED_3_SCORE = 1_100
        const val OPEN_2_SCORE = 260
        const val CLOSED_2_SCORE = 45

        const val TT_EXACT = 0
        const val TT_LOWER = 1
        const val TT_UPPER = 2

        val DIRS = arrayOf(
            intArrayOf(0, 1),
            intArrayOf(1, 0),
            intArrayOf(1, 1),
            intArrayOf(1, -1),
        )

        // Deterministic Zobrist table for fast transposition table lookups
        val ZOBRIST: Array<LongArray> = run {
            val rng = Random(0x5A17_D0E1_A2E4L)
            Array(3) { LongArray(GridDuelEngine.BOARD_SIZE * GridDuelEngine.BOARD_SIZE) { rng.nextLong() } }
        }
    }

    private class TTEntry(var depth: Int, var score: Int, var flag: Int, var bestIdx: Int)

    private class SearchAborted : Exception()

    /**
     * Computes a legal move for [state.currentPlayer].
     * Returns null if cancelled or if the game is already terminal.
     */
    fun chooseMove(
        state: GridDuelState,
        difficulty: AiDifficulty,
        timeBudgetMs: Long = difficulty.timeBudgetMs,
        isCancelled: () -> Boolean = { false },
    ): CellCoord? {
        val player = state.currentPlayer ?: return null
        if (state.isTerminal()) return null
        val legal = GridDuelEngine.legalMoves(state)
        if (legal.isEmpty()) return null
        if (isCancelled()) return null
        if (legal.size == 1) return legal.first()

        val size = state.boardSize
        val connect = state.connectLength
        val board = state.cells.toIntArray()
        val me = player.code
        val opp = player.other().code

        return when (difficulty) {
            AiDifficulty.EASY -> legal[random.nextInt(legal.size)]

            AiDifficulty.MEDIUM -> {
                chooseMedium(board, size, connect, me, opp, legal, isCancelled)
            }

            AiDifficulty.HARD -> {
                chooseSearch(
                    board = board,
                    size = size,
                    connect = connect,
                    me = me,
                    opp = opp,
                    maxDepth = 3,
                    iterativeDeepening = false,
                    deadlineNanos = System.nanoTime() + timeBudgetMs * 1_000_000L,
                    isCancelled = isCancelled,
                    fallback = legal,
                )
            }

            AiDifficulty.EXPERT -> {
                chooseSearch(
                    board = board,
                    size = size,
                    connect = connect,
                    me = me,
                    opp = opp,
                    maxDepth = 7,
                    iterativeDeepening = true,
                    deadlineNanos = System.nanoTime() + timeBudgetMs * 1_000_000L,
                    isCancelled = isCancelled,
                    fallback = legal,
                )
            }
        }
    }

    fun suggestHint(
        state: GridDuelState,
        timeBudgetMs: Long = 350L,
        isCancelled: () -> Boolean = { false },
    ): AiHint? {
        val player = state.currentPlayer ?: return null
        val legal = GridDuelEngine.legalMoves(state)
        if (legal.isEmpty() || state.isTerminal()) return null
        val board = state.cells.toIntArray()
        val me = player.code
        val opp = player.other().code

        findImmediateWin(board, state.boardSize, state.connectLength, me)?.let {
            return AiHint(it, "Completes five in a row to win immediately.")
        }
        findImmediateWin(board, state.boardSize, state.connectLength, opp)?.let {
            return AiHint(it, "Blocks your opponent's winning line.")
        }
        val move = chooseMove(state, AiDifficulty.HARD, timeBudgetMs, isCancelled) ?: return null
        val centerDist = abs(move.row - state.boardSize / 2) + abs(move.col - state.boardSize / 2)
        val reason = if (centerDist <= 2) {
            "Builds central control across multiple winning diagonals."
        } else {
            "Extends your strongest line while limiting threats."
        }
        return AiHint(move, reason)
    }

    private fun chooseMedium(
        board: IntArray,
        size: Int,
        connect: Int,
        me: Int,
        opp: Int,
        legal: List<CellCoord>,
        isCancelled: () -> Boolean,
    ): CellCoord? {
        if (isCancelled()) return null
        // 1. Immediate win
        findImmediateWin(board, size, connect, me)?.let { return it }
        // 2. Immediate block
        findImmediateWin(board, size, connect, opp)?.let { return it }
        // 3. Strategic one-ply evaluation + threat blocking
        var bestCoord = legal.first()
        var bestScore = Int.MIN_VALUE
        for (coord in legal) {
            if (isCancelled()) return null
            val idx = coord.row * size + coord.col
            board[idx] = me
            val attack = scoreLocalPosition(board, size, connect, coord.row, coord.col, me)
            board[idx] = opp
            val defense = scoreLocalPosition(board, size, connect, coord.row, coord.col, opp)
            board[idx] = 0
            val center = centerBonus(coord.row, coord.col, size)
            val total = attack + (defense * 11 / 10) + center + random.nextInt(15)
            if (total > bestScore) {
                bestScore = total
                bestCoord = coord
            }
        }
        return bestCoord
    }

    private fun chooseSearch(
        board: IntArray,
        size: Int,
        connect: Int,
        me: Int,
        opp: Int,
        maxDepth: Int,
        iterativeDeepening: Boolean,
        deadlineNanos: Long,
        isCancelled: () -> Boolean,
        fallback: List<CellCoord>,
    ): CellCoord? {
        if (isCancelled()) return null
        // Immediate win / block short-circuits save time and stay razor-sharp
        findImmediateWin(board, size, connect, me)?.let { return it }
        findImmediateWin(board, size, connect, opp)?.let { return it }

        // If board is completely empty, take center immediately
        if (board.all { it == 0 }) {
            return CellCoord(size / 2, size / 2)
        }

        val candidates = generateCandidates(board, size, connect, me, opp, limit = 16)
        if (candidates.isEmpty()) return fallback.first()
        if (candidates.size == 1) return indexToCoord(candidates[0], size)

        var hash = computeHash(board)
        val tt = HashMap<Long, TTEntry>(16_384)
        var bestIdx = candidates[0]
        val startDepth = if (iterativeDeepening) 1 else maxDepth

        for (depth in startDepth..maxDepth) {
            if (isCancelled()) return null
            if (System.nanoTime() >= deadlineNanos) break

            var depthBestIdx = bestIdx
            var depthBestScore = Int.MIN_VALUE
            var alpha = -WIN_SCORE * 2
            val beta = WIN_SCORE * 2
            var aborted = false

            // Order previous iteration's best move first
            val ordered = if (bestIdx in candidates) {
                listOf(bestIdx) + candidates.filter { it != bestIdx }
            } else {
                candidates
            }

            try {
                for (idx in ordered) {
                    if (isCancelled() || System.nanoTime() >= deadlineNanos) throw SearchAborted()
                    val r = idx / size
                    val c = idx % size
                    board[idx] = me
                    val nextHash = hash xor ZOBRIST[me][idx]
                    val score = if (GridDuelEngine.isWinningAtPrimitive(board, size, connect, r, c, me)) {
                        WIN_SCORE + depth
                    } else {
                        -negamax(
                            board = board,
                            size = size,
                            connect = connect,
                            hash = nextHash,
                            depth = depth - 1,
                            alphaInit = -beta,
                            betaInit = -alpha,
                            player = opp,
                            opponent = me,
                            tt = tt,
                            deadlineNanos = deadlineNanos,
                            isCancelled = isCancelled,
                        )
                    }
                    board[idx] = 0

                    if (score > depthBestScore) {
                        depthBestScore = score
                        depthBestIdx = idx
                    }
                    if (score > alpha) {
                        alpha = score
                    }
                    if (depthBestScore >= WIN_SCORE) break
                }
            } catch (_: SearchAborted) {
                aborted = true
            }

            if (!aborted) {
                bestIdx = depthBestIdx
                if (depthBestScore >= WIN_SCORE) break
            } else {
                if (isCancelled()) return null
                break
            }
        }

        if (isCancelled()) return null
        val chosen = indexToCoord(bestIdx, size)
        return if (board[bestIdx] == 0) chosen else fallback.first()
    }

    private fun negamax(
        board: IntArray,
        size: Int,
        connect: Int,
        hash: Long,
        depth: Int,
        alphaInit: Int,
        betaInit: Int,
        player: Int,
        opponent: Int,
        tt: HashMap<Long, TTEntry>,
        deadlineNanos: Long,
        isCancelled: () -> Boolean,
    ): Int {
        if (isCancelled() || System.nanoTime() >= deadlineNanos) throw SearchAborted()

        val alphaOrig = alphaInit
        var alpha = alphaInit
        var beta = betaInit

        val ttEntry = tt[hash]
        if (ttEntry != null && ttEntry.depth >= depth) {
            when (ttEntry.flag) {
                TT_EXACT -> return ttEntry.score
                TT_LOWER -> alpha = max(alpha, ttEntry.score)
                TT_UPPER -> beta = min(beta, ttEntry.score)
            }
            if (alpha >= beta) return ttEntry.score
        }

        if (depth <= 0) {
            return evaluateBoard(board, size, connect, player, opponent)
        }

        val candidates = generateCandidates(board, size, connect, player, opponent, limit = 12)
        if (candidates.isEmpty()) return 0

        val ordered = if (ttEntry != null && ttEntry.bestIdx in candidates) {
            listOf(ttEntry.bestIdx) + candidates.filter { it != ttEntry.bestIdx }
        } else {
            candidates
        }

        var bestScore = Int.MIN_VALUE
        var bestMoveIdx = ordered[0]

        for (idx in ordered) {
            val r = idx / size
            val c = idx % size
            board[idx] = player
            val score = if (GridDuelEngine.isWinningAtPrimitive(board, size, connect, r, c, player)) {
                WIN_SCORE + depth
            } else {
                val nextHash = hash xor ZOBRIST[player][idx]
                -negamax(
                    board = board,
                    size = size,
                    connect = connect,
                    hash = nextHash,
                    depth = depth - 1,
                    alphaInit = -beta,
                    betaInit = -alpha,
                    player = opponent,
                    opponent = player,
                    tt = tt,
                    deadlineNanos = deadlineNanos,
                    isCancelled = isCancelled,
                )
            }
            board[idx] = 0

            if (score > bestScore) {
                bestScore = score
                bestMoveIdx = idx
            }
            if (score > alpha) {
                alpha = score
            }
            if (alpha >= beta) {
                break
            }
        }

        val flag = when {
            bestScore <= alphaOrig -> TT_UPPER
            bestScore >= betaInit -> TT_LOWER
            else -> TT_EXACT
        }
        if (tt.size < 65_536) {
            tt[hash] = TTEntry(depth, bestScore, flag, bestMoveIdx)
        }
        return bestScore
    }

    private fun generateCandidates(
        board: IntArray,
        size: Int,
        connect: Int,
        me: Int,
        opp: Int,
        limit: Int,
    ): List<Int> {
        val scored = ArrayList<Pair<Int, Int>>(size * size)
        var hasAnyStone = false
        for (i in board.indices) {
            if (board[i] != 0) {
                hasAnyStone = true
                break
            }
        }
        for (r in 0 until size) {
            for (c in 0 until size) {
                val idx = r * size + c
                if (board[idx] != 0) continue
                if (hasAnyStone && !hasNeighborWithin(board, size, r, c, radius = 2)) continue

                board[idx] = me
                val atk = if (GridDuelEngine.isWinningAtPrimitive(board, size, connect, r, c, me)) {
                    WIN_SCORE
                } else {
                    scoreLocalPosition(board, size, connect, r, c, me)
                }
                board[idx] = opp
                val def = if (GridDuelEngine.isWinningAtPrimitive(board, size, connect, r, c, opp)) {
                    WIN_SCORE - 1
                } else {
                    scoreLocalPosition(board, size, connect, r, c, opp)
                }
                board[idx] = 0
                val priority = max(atk, def) + (atk + def) / 4 + centerBonus(r, c, size)
                scored.add(idx to priority)
            }
        }
        scored.sortByDescending { it.second }
        return scored.take(limit).map { it.first }
    }

    private fun findImmediateWin(board: IntArray, size: Int, connect: Int, code: Int): CellCoord? {
        for (r in 0 until size) {
            for (c in 0 until size) {
                val idx = r * size + c
                if (board[idx] != 0) continue
                board[idx] = code
                val wins = GridDuelEngine.isWinningAtPrimitive(board, size, connect, r, c, code)
                board[idx] = 0
                if (wins) return CellCoord(r, c)
            }
        }
        return null
    }

    private fun evaluateBoard(
        board: IntArray,
        size: Int,
        connect: Int,
        me: Int,
        opp: Int,
    ): Int {
        var score = 0
        // Evaluate all 5-cell sliding windows across the 7x7 grid + center bias
        for (r in 0 until size) {
            for (c in 0 until size) {
                val cell = board[r * size + c]
                if (cell == me) score += centerBonus(r, c, size)
                else if (cell == opp) score -= centerBonus(r, c, size)

                for (dir in DIRS) {
                    val dr = dir[0]
                    val dc = dir[1]
                    val endR = r + dr * (connect - 1)
                    val endC = c + dc * (connect - 1)
                    if (endR !in 0 until size || endC !in 0 until size) continue

                    var myCount = 0
                    var oppCount = 0
                    for (k in 0 until connect) {
                        val v = board[(r + dr * k) * size + (c + dc * k)]
                        if (v == me) myCount++
                        else if (v == opp) oppCount++
                    }
                    if (myCount > 0 && oppCount > 0) continue // blocked window
                    if (myCount > 0) {
                        score += windowScore(myCount, isOpenEnds(board, size, r - dr, c - dc, endR + dr, endC + dc))
                    } else if (oppCount > 0) {
                        // Slightly heavier defensive penalty so AI prioritizes blocking dangerous lines
                        score -= (windowScore(oppCount, isOpenEnds(board, size, r - dr, c - dc, endR + dr, endC + dc)) * 11) / 10
                    }
                }
            }
        }
        return score
    }

    private fun isOpenEnds(board: IntArray, size: Int, r1: Int, c1: Int, r2: Int, c2: Int): Int {
        var open = 0
        if (r1 in 0 until size && c1 in 0 until size && board[r1 * size + c1] == 0) open++
        if (r2 in 0 until size && c2 in 0 until size && board[r2 * size + c2] == 0) open++
        return open
    }

    private fun windowScore(count: Int, openEnds: Int): Int = when (count) {
        5 -> WIN_SCORE
        4 -> if (openEnds == 2) OPEN_4_SCORE else CLOSED_4_SCORE
        3 -> if (openEnds == 2) OPEN_3_SCORE else CLOSED_3_SCORE
        2 -> if (openEnds == 2) OPEN_2_SCORE else CLOSED_2_SCORE
        1 -> 12 + openEnds * 4
        else -> 0
    }

    private fun scoreLocalPosition(
        board: IntArray,
        size: Int,
        connect: Int,
        row: Int,
        col: Int,
        code: Int,
    ): Int {
        var total = 0
        for (dir in DIRS) {
            val dr = dir[0]
            val dc = dir[1]
            var count = 1
            var openEnds = 0

            var r = row + dr
            var c = col + dc
            while (r in 0 until size && c in 0 until size && board[r * size + c] == code) {
                count++
                r += dr
                c += dc
            }
            if (r in 0 until size && c in 0 until size && board[r * size + c] == 0) openEnds++

            r = row - dr
            c = col - dc
            while (r in 0 until size && c in 0 until size && board[r * size + c] == code) {
                count++
                r -= dr
                c -= dc
            }
            if (r in 0 until size && c in 0 until size && board[r * size + c] == 0) openEnds++

            total += when {
                count >= connect -> WIN_SCORE
                count == 4 && openEnds == 2 -> OPEN_4_SCORE
                count == 4 && openEnds == 1 -> CLOSED_4_SCORE
                count == 3 && openEnds == 2 -> OPEN_3_SCORE
                count == 3 && openEnds == 1 -> CLOSED_3_SCORE
                count == 2 && openEnds == 2 -> OPEN_2_SCORE
                count == 2 && openEnds == 1 -> CLOSED_2_SCORE
                else -> 10
            }
        }
        return total
    }

    private fun hasNeighborWithin(board: IntArray, size: Int, row: Int, col: Int, radius: Int): Boolean {
        val rMin = max(0, row - radius)
        val rMax = min(size - 1, row + radius)
        val cMin = max(0, col - radius)
        val cMax = min(size - 1, col + radius)
        for (r in rMin..rMax) {
            for (c in cMin..cMax) {
                if (board[r * size + c] != 0) return true
            }
        }
        return false
    }

    private fun centerBonus(row: Int, col: Int, size: Int): Int {
        val center = size / 2
        val dist = abs(row - center) + abs(col - center)
        return max(0, 12 - dist * 2)
    }

    private fun computeHash(board: IntArray): Long {
        var h = 0L
        for (i in board.indices) {
            val v = board[i]
            if (v != 0) h = h xor ZOBRIST[v][i]
        }
        return h
    }

    private fun indexToCoord(idx: Int, size: Int): CellCoord = CellCoord(idx / size, idx % size)
}
