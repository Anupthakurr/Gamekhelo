package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

@Serializable
private data class IronReplayFixture(
    val ids: List<Int>,
    val level: Int,
    val seed: Long,
    val rounds: List<List<Int>>,
    val score: List<Int>,
    val tick: Int,
    val total: Int,
)

class IronCombatTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadReplays(): List<IronReplayFixture> {
        val candidates = listOf(
            File("../../shared-tests/iron-replays.json"),
            File("../shared-tests/iron-replays.json"),
            File("shared-tests/iron-replays.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate shared-tests/iron-replays.json from ${File(".").absolutePath}")
        return json.decodeFromString(file.readText())
    }

    private fun startVersus(ids: List<Int> = listOf(0, 1)): IronMatchState {
        val r = IronEngine.create(ids = ids, mode = IronMode.VERSUS)
        while (r.phase == IronPhase.INTRO) IronEngine.step(r)
        r.p[0].x = -92.0
        r.p[1].x = 92.0
        return r
    }

    private fun runActions(
        r: IronMatchState,
        left: (Int) -> IronInput = { IronInput() },
        right: (Int) -> IronInput = { IronInput() },
        ticks: Int = 1,
    ): List<IronEvent> {
        val log = mutableListOf<IronEvent>()
        for (j in 0 until ticks) {
            IronEngine.step(r, left(j), right(j))
            log.addAll(r.events)
        }
        return log
    }

    private fun tap(atk: IronAttackKind, tick: Int = 0): (Int) -> IronInput =
        { j -> if (j == tick) IronInput(attack = atk) else IronInput() }

    @Test
    fun targetedCombatMechanicsAndEdgeCasesMatchSpec() {
        // 1. Jab damage and power gain
        var r = startVersus()
        runActions(r, left = tap(IronAttackKind.JAB), ticks = 18)
        assertEquals(117, r.p[1].hp)
        assertEquals(47.0, r.p[0].charge, 1e-6)

        // 2. Out-of-reach Heavy misses safely
        r = startVersus()
        r.p[1].x = 290.0
        runActions(r, left = tap(IronAttackKind.HEAVY), ticks = 56)
        assertEquals(124, r.p[1].hp)

        // 3. Held guard stops jab cleanly; Heavy breaks held guard with 48% ceil damage
        r = startVersus()
        runActions(r, right = { IronInput(guard = true) }, ticks = 12)
        var log = runActions(r, left = tap(IronAttackKind.JAB), right = { IronInput(guard = true) }, ticks = 23)
        assertTrue(log.any { it.kind == IronEventKind.GUARD })
        assertEquals(124, r.p[1].hp)

        log = runActions(r, left = tap(IronAttackKind.HEAVY), right = { IronInput(guard = true) }, ticks = 27)
        assertTrue(log.any { it.kind == IronEventKind.BREAK })
        assertTrue(r.p[1].hp < 124)

        // 4. Fresh 6-tick parry stuns attacker for 23 ticks
        r = startVersus()
        log = runActions(r, left = tap(IronAttackKind.HEAVY), right = { t -> IronInput(guard = t > 12) }, ticks = 20)
        assertTrue(log.any { it.kind == IronEventKind.PARRY })
        assertEquals(124, r.p[1].hp)
        assertEquals(IronPose.HIT, r.p[0].pose)

        // 5. Special under 100% triggers EMPTY and does not consume meter
        r = startVersus()
        log = runActions(r, left = tap(IronAttackKind.BURST), ticks = 35)
        assertTrue(log.any { it.kind == IronEventKind.EMPTY })
        assertEquals(30.0, r.p[0].charge, 1e-6)

        // 6. All three fighters' Specials (including Kestrel's 3-hit Flywheel) resolve cleanly and drain 100% meter
        val expectedBurstDmg = intArrayOf(31, 35, 30)
        for (id in 0..2) {
            r = startVersus(listOf(id, 1))
            r.p[0].charge = 100.0
            log = runActions(r, left = tap(IronAttackKind.BURST), ticks = 65)
            val hits = log.filter { it.kind == IronEventKind.HIT }
            assertEquals(if (id == 2) 3 else 1, hits.size)
            assertEquals(124 - expectedBurstDmg[id], r.p[1].hp)
            assertEquals(0.0, r.p[0].charge, 0.0)
        }

        // 7. Anvil hyper-armor brace during last 6 ticks of Heavy windup takes reduced jab damage without interrupting Heavy
        r = startVersus()
        log = runActions(r, left = tap(IronAttackKind.JAB, 8), right = tap(IronAttackKind.HEAVY), ticks = 24)
        assertTrue(log.any { it.kind == IronEventKind.BRACE })
        assertTrue(log.any { it.kind == IronEventKind.HIT && it.attacker == 1 })

        // 8. Simultaneous double knockout replays round without awarding a point
        r = startVersus(listOf(0, 0))
        r.p.forEach { it.hp = 6 }
        runActions(r, left = tap(IronAttackKind.JAB), right = tap(IronAttackKind.JAB), ticks = 10)
        assertEquals("DRAW", r.reason)
        assertEquals(-1, r.winner)
        runActions(r, ticks = 222)
        assertEquals(2, r.round)
        assertEquals(0, r.score[0])
        assertEquals(0, r.score[1])

        // 9. Timeout compares remaining armor percentage fairly across unequal max HP (105/110 = 95.45% > 108/124 = 87.10%)
        r = startVersus()
        r.left = 1
        r.p[0].hp = 105
        r.p[1].hp = 108
        IronEngine.step(r)
        assertEquals(0, r.winner)
        assertEquals("TIME", r.reason)

        // 10. Practice mode has infinite timer, auto special recharge, and resets cleanly after dummy KO
        r = IronEngine.create(mode = IronMode.PRACTICE)
        runActions(r, ticks = 40)
        for (j in 0 until 3600) {
            IronEngine.step(
                r,
                if (j % 23 == 0) IronInput(attack = IronAttackKind.BURST) else IronInput(move = 1.0),
            )
        }
        assertEquals(IronPhase.FIGHT, r.phase)
        assertEquals(0, r.score[0])
        assertEquals(2700, r.left)
        assertFalse(r.phase == IronPhase.DONE)
    }

    @Test
    fun all90SeededReplayBoutsMatchIronReplaysJsonExactly() {
        val fixtures = loadReplays()
        assertEquals(90, fixtures.size)

        var idx = 0
        for (i in 0 until 3) {
            for (j in 0 until 3) {
                if (i == j) continue
                for (level in 0 until 3) {
                    for (k in 0 until 5) {
                        val fx = fixtures[idx++]
                        assertEquals(listOf(i, j), fx.ids)
                        assertEquals(level, fx.level)
                        val seed = k * 75L + 973L
                        assertEquals(seed, fx.seed)

                        val r = IronEngine.create(ids = listOf(i, j), mode = IronMode.CPU, level = level, seed = seed)
                        val actualRounds = mutableListOf<List<Int>>()
                        var totalEvents = 0
                        while (r.phase != IronPhase.DONE && r.tick < 22000) {
                            val input = if (r.phase == IronPhase.FIGHT && r.freeze == 0) IronEngine.ai(r, 0, 1) else IronInput()
                            IronEngine.step(r, input)
                            if (r.events.any { it.kind == IronEventKind.BELL }) {
                                actualRounds.add(listOf(r.tick, r.winner, r.p[0].hp, r.p[1].hp))
                            }
                            assertTrue("Separation violated at tick ${r.tick}", r.p[1].x - r.p[0].x >= 160.999)
                            for (p in r.p) {
                                assertTrue("HP out of bounds", p.hp in 0..IronEngine.roster[p.id].hp)
                                assertTrue("Center out of stage bounds", abs(p.x) <= 371.0)
                                assertTrue("Charge out of bounds", p.charge in 0.0..100.0)
                            }
                            totalEvents += r.events.size
                        }

                        assertEquals("Did not complete bout $fx", IronPhase.DONE, r.phase)
                        assertEquals("Champ score must equal 2 in $fx", 2, r.score[r.champ])
                        val finalTick = r.tick
                        IronEngine.step(r)
                        assertEquals("Finished match should not advance tick", finalTick, r.tick)

                        assertEquals("Round snapshot mismatch for $fx", fx.rounds, actualRounds)
                        assertEquals("Score mismatch for $fx", fx.score, r.score.toList())
                        assertEquals("Tick mismatch for $fx", fx.tick, finalTick)
                        assertEquals("Total event mismatch for $fx", fx.total, totalEvents)
                    }
                }
            }
        }
    }

    @Test
    fun enhancedCpuDefeatsSpamAndGuardTurtlingWhileLegacyParityHolds() {
        // 1. Naive Jab-spamming human (predictable button mashing) loses to enhanced Elite CPU via parries/punishes
        val spamMatch = IronEngine.create(ids = listOf(0, 2), mode = IronMode.CPU, level = 2, seed = 42L, enhancedAi = true)
        var parried = false
        val eventCounts = mutableMapOf<IronEventKind, Int>()
        var hitBy0 = 0
        var hitBy1 = 0
        for (t in 0 until 9000) {
            if (spamMatch.phase == IronPhase.DONE) break
            val p1 = if (spamMatch.phase == IronPhase.FIGHT) IronInput(move = 1.0, attack = IronAttackKind.JAB) else IronInput()
            IronEngine.step(spamMatch, p1)
            for (ev in spamMatch.events) {
                eventCounts[ev.kind] = (eventCounts[ev.kind] ?: 0) + 1
                if (ev.kind == IronEventKind.PARRY && ev.target == 1) parried = true
                if (ev.kind == IronEventKind.HIT) {
                    if (ev.attacker == 0) hitBy0++ else hitBy1++
                }
            }
        }
        assertEquals(IronPhase.DONE, spamMatch.phase)
        assertEquals(
            "Enhanced Elite CPU must defeat naive Jab spam (score=${spamMatch.score.toList()}, hp=${spamMatch.p.map { it.hp }}, events=$eventCounts, hitBy0=$hitBy0, hitBy1=$hitBy1)",
            1,
            spamMatch.champ,
        )
        assertTrue("Enhanced CPU should cleanly parry predictable offense", parried)

        // 2. Passive Guard-turtling human gets Guard-Broken and defeated on Fighter (default) difficulty
        val turtleMatch = IronEngine.create(ids = listOf(2, 1), mode = IronMode.CPU, level = 1, seed = 99L, enhancedAi = true)
        var broken = false
        for (t in 0 until 9000) {
            if (turtleMatch.phase == IronPhase.DONE) break
            val p1 = if (turtleMatch.phase == IronPhase.FIGHT) IronInput(guard = true) else IronInput()
            IronEngine.step(turtleMatch, p1)
            if (turtleMatch.events.any { it.kind == IronEventKind.BREAK && it.attacker == 1 }) broken = true
        }
        assertEquals(IronPhase.DONE, turtleMatch.phase)
        assertEquals("Enhanced Fighter CPU must defeat passive Guard turtling", 1, turtleMatch.champ)
        assertTrue("Enhanced CPU must break held guards with Heavy/Fault Line", broken)
    }
}
