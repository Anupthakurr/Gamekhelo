package com.duelarena.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

@Serializable
private data class SharedTestFile(
    val boardSize: Int,
    val connectLength: Int,
    val cases: List<SharedCase>,
)

@Serializable
private data class SharedMove(
    val player: String,
    val row: Int,
    val col: Int,
    val expectError: String? = null,
)

@Serializable
private data class SharedCase(
    val name: String,
    val firstPlayer: String,
    val moves: List<SharedMove> = emptyList(),
    val board: List<String>? = null,
    val lastMove: SharedMove? = null,
    val expectedStatus: String,
    val expectedWinner: String? = null,
    val expectedWinningLine: List<List<Int>> = emptyList(),
    val expectedNextPlayer: String? = null,
)

class GridDuelCoreTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadSharedCases(): SharedTestFile {
        val candidates = listOf(
            File("../../shared-tests/grid-duel-cases.json"),
            File("../shared-tests/grid-duel-cases.json"),
            File("shared-tests/grid-duel-cases.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate shared-tests/grid-duel-cases.json from ${File(".").absolutePath}")
        return json.decodeFromString(file.readText())
    }

    @Test
    fun runsAllSharedJsonRuleVectors() {
        val suite = loadSharedCases()
        assertEquals(GridDuelEngine.BOARD_SIZE, suite.boardSize)
        assertEquals(GridDuelEngine.CONNECT_LENGTH, suite.connectLength)

        for (case in suite.cases) {
            val first = PlayerMark.valueOf(case.firstPlayer)
            var state = if (case.board != null) {
                val lm = case.lastMove?.let { CellCoord(it.row, it.col) }
                GridDuelEngine.createFromBoardRows(case.board, first, lm)
            } else {
                GridDuelEngine.createInitialState(first)
            }

            for (m in case.moves) {
                val player = PlayerMark.valueOf(m.player)
                val res = GridDuelEngine.applyMove(state, player, CellCoord(m.row, m.col))
                if (m.expectError != null) {
                    assertTrue("Case ${case.name} expected error ${m.expectError}", res is MoveResult.Rejected)
                    assertEquals("Case ${case.name} error mismatch", m.expectError, (res as MoveResult.Rejected).error.name)
                } else {
                    assertTrue("Case ${case.name} move ($m) should succeed", res is MoveResult.Success)
                    state = (res as MoveResult.Success).state
                }
            }

            assertEquals("Case ${case.name} status", case.expectedStatus, state.status.name)
            assertEquals("Case ${case.name} winner", case.expectedWinner, state.winner?.name)
            assertEquals("Case ${case.name} nextPlayer", case.expectedNextPlayer, state.currentPlayer?.name)
            val actualLine = state.winningLine.map { listOf(it.row, it.col) }
            assertEquals("Case ${case.name} winningLine", case.expectedWinningLine, actualLine)
        }
    }

    @Test
    fun rematchAlternatesStarterAndResetsBoard() {
        val initial = GridDuelEngine.createInitialState(PlayerMark.P1)
        val afterMove = (GridDuelEngine.applyMove(initial, PlayerMark.P1, CellCoord(3, 3)) as MoveResult.Success).state
        val rematch1 = GridDuelEngine.createRematchState(afterMove)
        assertEquals(PlayerMark.P2, rematch1.firstPlayer)
        assertEquals(PlayerMark.P2, rematch1.currentPlayer)
        assertEquals(0, rematch1.moveCount)
        assertEquals(GameStatus.IN_PROGRESS, rematch1.status)
        val rematch2 = GridDuelEngine.createRematchState(rematch1)
        assertEquals(PlayerMark.P1, rematch2.firstPlayer)
    }

    @Test
    fun twoConsecutiveMissedTurnsForfeit() {
        var state = GridDuelEngine.createInitialState(PlayerMark.P1)
        state = GridDuelEngine.applyTimeout(state) // P1 miss #1 -> P2 turn
        assertEquals(1, state.missedTurnsP1)
        assertEquals(PlayerMark.P2, state.currentPlayer)
        assertEquals(GameStatus.IN_PROGRESS, state.status)

        state = (GridDuelEngine.applyMove(state, PlayerMark.P2, CellCoord(3, 3)) as MoveResult.Success).state
        assertEquals(0, state.missedTurnsP2)
        state = GridDuelEngine.applyTimeout(state) // P1 miss #2 -> forfeit!
        assertEquals(GameStatus.FORFEIT, state.status)
        assertEquals(PlayerMark.P2, state.winner)
        assertEquals(EndReason.TIMEOUT_FORFEIT, state.endReason)
    }

    @Test
    fun validMoveResetsMissedTurnStreak() {
        var state = GridDuelEngine.createInitialState(PlayerMark.P1)
        state = GridDuelEngine.applyTimeout(state) // P1 miss #1
        state = (GridDuelEngine.applyMove(state, PlayerMark.P2, CellCoord(0, 0)) as MoveResult.Success).state
        state = (GridDuelEngine.applyMove(state, PlayerMark.P1, CellCoord(3, 3)) as MoveResult.Success).state // resets P1!
        assertEquals(0, state.missedTurnsP1)
        state = (GridDuelEngine.applyMove(state, PlayerMark.P2, CellCoord(0, 1)) as MoveResult.Success).state
        state = GridDuelEngine.applyTimeout(state) // P1 miss #1 again, NOT forfeit
        assertEquals(GameStatus.IN_PROGRESS, state.status)
        assertEquals(1, state.missedTurnsP1)
    }

    @Test
    fun aiEasyMediumHardExpertAlwaysPlayLegalMoves() {
        val ai = GridDuelAi(Random(42))
        val state = GridDuelEngine.createInitialState(PlayerMark.P1)
        val after = (GridDuelEngine.applyMove(state, PlayerMark.P1, CellCoord(3, 3)) as MoveResult.Success).state
        for (diff in AiDifficulty.entries) {
            val move = ai.chooseMove(after, diff, timeBudgetMs = 250L)
            assertNotNull("Difficulty $diff returned null", move)
            assertNull("Difficulty $diff produced illegal move", GridDuelEngine.validateMove(after, PlayerMark.P2, move!!))
        }
    }

    @Test
    fun aiMediumHardExpertTakeImmediateWinAndBlockThreat() {
        val ai = GridDuelAi(Random(7))

        // Immediate win for P2 on row 2 col 4
        var winState = GridDuelEngine.createInitialState(PlayerMark.P2)
        listOf(
            PlayerMark.P2 to CellCoord(2, 0), PlayerMark.P1 to CellCoord(0, 0),
            PlayerMark.P2 to CellCoord(2, 1), PlayerMark.P1 to CellCoord(0, 1),
            PlayerMark.P2 to CellCoord(2, 2), PlayerMark.P1 to CellCoord(0, 2),
            PlayerMark.P2 to CellCoord(2, 3), PlayerMark.P1 to CellCoord(0, 3),
        ).forEach { (p, c) ->
            winState = (GridDuelEngine.applyMove(winState, p, c) as MoveResult.Success).state
        }

        for (diff in listOf(AiDifficulty.MEDIUM, AiDifficulty.HARD, AiDifficulty.EXPERT)) {
            assertEquals("Win-in-1 failed for $diff", CellCoord(2, 4), ai.chooseMove(winState, diff, 300L))
        }

        // Immediate block for P2 against P1's 4-in-a-row at row 4 cols 1..4 (open col 0 and col 5)
        var blockState = GridDuelEngine.createInitialState(PlayerMark.P1)
        listOf(
            PlayerMark.P1 to CellCoord(4, 1), PlayerMark.P2 to CellCoord(0, 0),
            PlayerMark.P1 to CellCoord(4, 2), PlayerMark.P2 to CellCoord(0, 1),
            PlayerMark.P1 to CellCoord(4, 3), PlayerMark.P2 to CellCoord(0, 2),
            PlayerMark.P1 to CellCoord(4, 4),
        ).forEach { (p, c) ->
            blockState = (GridDuelEngine.applyMove(blockState, p, c) as MoveResult.Success).state
        }

        for (diff in listOf(AiDifficulty.MEDIUM, AiDifficulty.HARD, AiDifficulty.EXPERT)) {
            val chosen = ai.chooseMove(blockState, diff, 300L)
            assertTrue(
                "Block-in-1 failed for $diff (got $chosen)",
                chosen == CellCoord(4, 0) || chosen == CellCoord(4, 5),
            )
        }
    }

    @Test
    fun aiHonorsCancellation() = runTest {
        val ai = GridDuelAi(Random(1))
        val state = GridDuelEngine.createInitialState(PlayerMark.P1)
        val after = (GridDuelEngine.applyMove(state, PlayerMark.P1, CellCoord(3, 3)) as MoveResult.Success).state
        val cancelled = AtomicBoolean(true)
        assertNull(ai.chooseMove(after, AiDifficulty.EXPERT, 1000L) { cancelled.get() })
    }

    @Test
    fun eloCalculatorUpdatesRatingsCorrectly() {
        val equalWin = EloCalculator.compute(1000, 1000, 1.0)
        assertEquals(16, equalWin.deltaA)
        assertEquals(-16, equalWin.deltaB)
        val equalDraw = EloCalculator.compute(1000, 1000, 0.5)
        assertEquals(0, equalDraw.deltaA)
        assertEquals(0, equalDraw.deltaB)
        assertEquals(RankTier.BRONZE, RankTier.fromRating(1000))
        assertEquals(RankTier.SILVER, RankTier.fromRating(1150))
        assertEquals(RankTier.LEGEND, RankTier.fromRating(2400))
    }
}
