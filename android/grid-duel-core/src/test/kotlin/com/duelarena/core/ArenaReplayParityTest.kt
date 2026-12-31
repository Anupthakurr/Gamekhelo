package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@Serializable
private data class ReplayMove(
    val actor: Int,
    val action: ArenaAction,
    val die: Int? = null,
)

@Serializable
private data class ReplayTerminal(
    val result: Int,
    val reason: String,
    val board: List<Int>,
)

@Serializable
private data class ReplayMatch(
    val game: String,
    val schema: Int,
    val moves: List<ReplayMove>,
    val terminal: ReplayTerminal,
)

class ArenaReplayParityTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadReplays(): List<ReplayMatch> {
        val candidates = listOf(
            File("../../shared-tests/replays.json"),
            File("../shared-tests/replays.json"),
            File("shared-tests/replays.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate shared-tests/replays.json from ${File(".").absolutePath}")
        return json.decodeFromString(file.readText())
    }

    @Test
    fun runsAllSixKitDeterministicReplaysWithExactTerminalBoards() {
        val matches = loadReplays()
        assertEquals(6, matches.size)

        var totalMoves = 0
        for (match in matches) {
            assertEquals("Schema version", 1, match.schema)
            var state = ArenaRules.create(match.game)
            for ((idx, mv) in match.moves.withIndex()) {
                assertEquals("Actor mismatch in ${match.game} move $idx", mv.actor, state.turn)
                state = ArenaRules.apply(state, mv.action, mv.die)
                totalMoves++
            }
            assertEquals("Result mismatch in ${match.game}", match.terminal.result, state.result)
            assertEquals("Reason mismatch in ${match.game}", match.terminal.reason, state.reason)
            assertEquals("Final board mismatch in ${match.game}", match.terminal.board, state.b)
        }
        assertEquals(567, totalMoves)
    }

    @Test
    fun verifiesTargetedRulesForAllSixGames() {
        // 1. Ludo: third consecutive six forfeits & changes turn; exact finish required; safe cell blocks capture
        var ludo = ArenaRules.create("ludo")
        ludo = ArenaRules.apply(ludo, ArenaAction(roll = true), die = 6) // six #1
        ludo = ArenaRules.apply(ludo, ArenaAction(token = 0, to = 0))
        ludo = ArenaRules.apply(ludo, ArenaAction(roll = true), die = 6) // six #2
        ludo = ArenaRules.apply(ludo, ArenaAction(token = 0, to = 6))
        ludo = ArenaRules.apply(ludo, ArenaAction(roll = true), die = 6) // six #3 -> skip & turn 1
        assertEquals(1, ludo.turn)
        assertEquals("Third six", ludo.last?.skip)
        assertEquals(6, ludo.b[0]) // prior legal moves remain intact!

        // Ludo: safe cell 8 protects stacked opponent token
        val ludoSafe = ArenaRules.create("ludo").copy(b = listOf(2, -1, -1, -1, 34, -1, -1, -1), turn = 0, die = 6)
        // seat 1 progress 34 -> track (34+26)%52 = 8 (safe!). seat 0 progress 2+6 = 8 (safe!)
        val afterSafeLand = ArenaRules.apply(ludoSafe, ArenaAction(token = 0, to = 8))
        assertEquals(34, afterSafeLand.b[4]) // NOT captured!

        // Ludo: exact finish required (progress 55 cannot move by die 2)
        val ludoEnd = ArenaRules.create("ludo").copy(b = listOf(55, -1, -1, -1, -1, -1, -1, -1), turn = 0, die = 2)
        assertTrue(ArenaRules.actions(ludoEnd).isEmpty())

        // 2. Snakes: overshoot stays put & changes turn; ladder climbs; snake slides
        var snakes = ArenaRules.create("snakes").copy(b = listOf(98, 10), turn = 0)
        snakes = ArenaRules.apply(snakes, ArenaAction(roll = true), die = 4) // 102 > 100
        assertEquals(98, snakes.b[0])
        assertEquals(1, snakes.turn)
        assertEquals(22, ArenaRules.apply(ArenaRules.create("snakes"), ArenaAction(roll = true), die = 3).b[0])
        assertEquals(2, ArenaRules.apply(ArenaRules.create("snakes").copy(b = listOf(15, 0)), ArenaAction(roll = true), die = 4).b[0])

        // 3. Boxes: closing two boxes in one move awards 2 points and keeps turn
        val b = MutableList(40) { 0 }
        b[0] = 1; b[4] = 1; b[20] = 1; b[1] = 2; b[5] = 2; b[22] = 2
        var boxes = ArenaRules.create("boxes").copy(b = b, turn = 0)
        boxes = ArenaRules.apply(boxes, ArenaAction(to = 21))
        assertEquals(2, boxes.score?.get(0))
        assertEquals(2, boxes.last?.got)
        assertEquals(0, boxes.turn)

        // 4. Checkers: forced capture takes priority & crowning ends turn immediately
        val cb = MutableList(64) { 0 }
        cb[18] = 1; cb[9] = -1; cb[1] = -1
        val chk = ArenaRules.create("checkers").copy(b = cb, turn = 0, chain = -1)
        assertTrue(ArenaRules.actions(chk).all { it.capture != null })
        val afterCrown = ArenaRules.apply(chk, ArenaAction(from = 18, to = 0, capture = 9))
        assertEquals(2, afterCrown.b[0])
        assertEquals(1, afterCrown.turn)

        // 5. Chess: cannot castle through check; en passant; underpromotion
        val cs = MutableList(64) { 0 }
        cs[60] = 6; cs[63] = 4; cs[4] = -6; cs[5] = -4
        val castleCheck = ArenaRules.create("chess").copy(b = cs, rights = 1, turn = 0)
        assertTrue(ArenaRules.actions(castleCheck).none { it.rook != null })

        val epBoard = MutableList(64) { 0 }
        epBoard[60] = 6; epBoard[4] = -6; epBoard[27] = 1; epBoard[12] = -1
        var epState = ArenaRules.create("chess").copy(b = epBoard, turn = 1, rights = 0)
        epState = ArenaRules.apply(epState, ArenaAction(from = 12, to = 28))
        val epCapture = ArenaRules.actions(epState).firstOrNull { it.ep != null }
        assertNotNull(epCapture)
        assertEquals(0, ArenaRules.apply(epState, epCapture!!).b[28])

        val prBoard = MutableList(64) { 0 }
        prBoard[60] = 6; prBoard[4] = -6; prBoard[8] = 1
        val prState = ArenaRules.create("chess").copy(b = prBoard, turn = 0, rights = 0)
        assertEquals(2, ArenaRules.apply(prState, ArenaAction(from = 8, to = 0, promote = 2)).b[0])
    }

    @Test
    fun botProducesLegalActionInEveryGame() {
        for (g in ArenaGameId.entries) {
            val st = ArenaRules.create(g.id)
            val act = ArenaRules.bot(st, AiDifficulty.MEDIUM)
            assertNotNull("Bot returned null for ${g.id}", act)
            assertNotNull("Bot returned illegal action for ${g.id}", ArenaRules.findCanonicalAction(st, act!!))
        }
    }
}
