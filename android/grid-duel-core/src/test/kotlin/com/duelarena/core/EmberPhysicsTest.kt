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
private data class EmberFixtureRun(
    val track: Int,
    val mode: String,
    val level: Int,
    val samples: List<List<Double>>,
    val finish: Double,
    val place: Int,
)

class EmberPhysicsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadFixtures(): List<EmberFixtureRun> {
        val candidates = listOf(
            File("../../shared-tests/ember-fixtures.json"),
            File("../shared-tests/ember-fixtures.json"),
            File("shared-tests/ember-fixtures.json"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate shared-tests/ember-fixtures.json from ${File(".").absolutePath}")
        return json.decodeFromString(file.readText())
    }

    private fun runSteps(r: EmberRun, n: Int, input: EmberInput = EmberInput(gas = 1.0)): EmberCar {
        repeat(n) { EmberEngine.step(r, input) }
        return r.cars[0]
    }

    @Test
    fun zeroGasStaysStationaryAndAccelerationAndBrakingOverrideBoostWork() {
        val r = EmberEngine.newRun(0, EmberMode.TIME)
        val p = runSteps(r, 360, EmberInput(gas = 0.0))
        assertEquals(0.0, p.v, 0.0)
        assertEquals(0.0, p.s, 0.0)

        runSteps(r, 360, EmberInput(gas = 1.0))
        assertTrue("Expected speed > 22 m/s, got ${p.v}", p.v > 22.0)

        val before = p.v
        runSteps(r, 60, EmberInput(gas = 1.0, brake = true, boost = true))
        assertTrue("Brake must reduce speed significantly", p.v < before - 7.0)
        assertFalse("Brake must override boost", p.boost)
    }

    @Test
    fun wallBoundsAndSteeringRecoveryAndCarCollisionWork() {
        for (sign in listOf(-1.0, 1.0)) {
            val r = EmberEngine.newRun(0, EmberMode.TIME)
            val p = runSteps(r, 210, EmberInput(gas = 1.0))
            val startX = p.x
            runSteps(r, 40, EmberInput(turn = sign, gas = 1.0))
            assertTrue("Expected lateral shift in steering direction", (p.x - startX) * sign > 0.1)
            runSteps(r, 150, EmberInput(turn = sign, gas = 1.0))
            assertTrue("Car lateral position must remain bounded", abs(p.x) <= 5.35)
            assertTrue("Guardrail contact or scrub expected near wall", p.impact > 0.0 || abs(p.x) > 5.0)
        }

        // Boost and recharge
        val r2 = EmberEngine.newRun(0, EmberMode.DUEL)
        val p2 = runSteps(r2, 240, EmberInput(gas = 1.0))
        val vBeforeBoost = p2.v
        runSteps(r2, 120, EmberInput(gas = 1.0, boost = true))
        assertTrue("Boost must raise speed", p2.v > vBeforeBoost + 10.0)
        assertTrue("Boost must consume nitro", p2.nitro < 0.75)
        val spent = p2.nitro
        runSteps(r2, 120, EmberInput(gas = 1.0))
        assertTrue("Clean driving must recharge nitro", p2.nitro > spent)

        // Car-to-car rear collision
        val r3 = EmberEngine.newRun(0, EmberMode.RACE)
        val p3 = r3.cars[0]
        p3.x = r3.cars[1].x
        p3.s = 5.3
        p3.v = 35.0
        EmberEngine.step(r3, EmberInput(gas = 1.0))
        assertTrue("Trailing car must slow on rear collision", p3.v < 30.0)
        assertTrue("Minimum longitudinal separation must be enforced", r3.cars[1].s - p3.s >= 4.24)
    }

    @Test
    fun runsAll15CrossPlatformFixturesWithExactSampleParity() {
        val fixtures = loadFixtures()
        assertEquals(15, fixtures.size)

        val turnSchedule = doubleArrayOf(0.0, -0.2, 0.0, 0.25, 0.0, 0.08, 0.0)
        val resultsByTrackAndMode = mutableMapOf<String, Double>()

        for (fx in fixtures) {
            val mode = when (fx.mode) {
                "race" -> EmberMode.RACE
                "time" -> EmberMode.TIME
                "duel" -> EmberMode.DUEL
                else -> error("Unknown mode ${fx.mode}")
            }
            val r = EmberEngine.newRun(fx.track, mode, fx.level)
            val p = r.cars[0]
            assertEquals(if (mode == EmberMode.RACE) 4 else 1, r.cars.size)

            val recordedSamples = mutableListOf<List<Double>>()
            for (tick in 0 until 120 * 220) {
                if (r.done) break
                val turn = turnSchedule[(tick / 113) % 7]
                EmberEngine.step(
                    r,
                    EmberInput(
                        gas = 1.0,
                        turn = turn,
                        brake = (tick % 1234) > 1201,
                        boost = (tick % 887) < 139,
                        assist = 0.5,
                    ),
                )
                if (r.tick % 1200 == 0) {
                    recordedSamples += listOf(
                        r.tick.toDouble(),
                        p.s,
                        p.x,
                        p.v,
                        p.nitro,
                        r.place.toDouble(),
                    )
                }
                for (car in r.cars) {
                    assertTrue(car.s.isFinite() && car.x.isFinite())
                    assertTrue(abs(car.x) <= 5.351)
                    assertTrue(car.v in 0.0..71.01)
                    assertTrue(car.nitro in 0.0..1.0)
                }
            }

            assertTrue("Run did not finish: ${fx.track} ${fx.mode} ${fx.level}", r.done)
            assertTrue(p.finish > 0.0 && p.finish <= r.time + 1e-9)
            assertTrue(r.place in 1..r.cars.size)

            // No further time change after completion
            val originalTime = r.time
            EmberEngine.step(r, EmberInput(turn = -1.0, gas = 1.0))
            assertEquals(originalTime, r.time, 0.0)

            assertEquals("Sample count mismatch for $fx", fx.samples.size, recordedSamples.size)
            for (i in fx.samples.indices) {
                val expSample = fx.samples[i]
                val actSample = recordedSamples[i]
                assertEquals(expSample[0], actSample[0], 0.0)
                assertEquals("s mismatch run=$fx sample=$i", expSample[1], actSample[1], 1e-4)
                assertEquals("x mismatch run=$fx sample=$i", expSample[2], actSample[2], 1e-4)
                assertEquals("v mismatch run=$fx sample=$i", expSample[3], actSample[3], 1e-4)
                assertEquals("nitro mismatch run=$fx sample=$i", expSample[4], actSample[4], 1e-5)
                assertEquals("place mismatch run=$fx sample=$i", expSample[5], actSample[5], 0.0)
            }
            assertEquals("finish mismatch for $fx", fx.finish, p.finish, 1e-4)
            assertEquals("place mismatch for $fx", fx.place, r.place)
            resultsByTrackAndMode["${fx.track}-${fx.mode}-${fx.level}"] = p.finish
        }

        // Verify Time Trial and Duel identical solo deterministic physics on every track
        for (track in 0..2) {
            assertEquals(
                resultsByTrackAndMode["$track-time-1"]!!,
                resultsByTrackAndMode["$track-duel-1"]!!,
                0.0,
            )
        }
    }

    @Test
    fun ghostRecordingReplaysNonCollidingDeterministically() {
        val builder = EmberGhostBuilder(track = 0)
        val run = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, level = 1)
        val inputs = List(300) { idx ->
            EmberInput(
                turn = if (idx in 60..140) 0.4 else 0.0,
                gas = 1.0,
                brake = idx in 220..245,
                boost = idx in 160..210,
                assist = 0.5,
                response = 1,
            )
        }
        for (inp in inputs) {
            builder.recordTick(inp)
            EmberEngine.step(run, inp)
        }
        val recording = builder.build(finishMillis = 2500L)
        val ghost = EmberGhostPlayer(recording)
        ghost.stepToTick(300)
        assertEquals(run.cars[0].s, ghost.car.s, 1e-3)
        assertEquals(run.cars[0].x, ghost.car.x, 1e-3)
        assertEquals(run.cars[0].v, ghost.car.v, 1e-2)
    }

    @Test
    fun timestampFormattingAndLowFpsAccumulatorFinishDetection() {
        assertEquals("0:05.808", EmberEngine.formatLapMillis(5808L))
        assertEquals("1:02.005", EmberEngine.formatLapMillis(62005L))
        // Simulate 30 fps accumulation (4 ticks per frame) reaching finish reliably
        val run = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, level = 1)
        var frames = 0
        while (!run.done && frames < 30 * 120) {
            repeat(4) { EmberEngine.step(run, EmberInput(gas = 1.0)) }
            frames++
        }
        assertTrue(run.done)
        assertTrue(run.cars[0].finish > 0.0)
    }

    @Test
    fun variableCarCountRunsSafelyFrom2To6Cars() {
        for (carCount in listOf(2, 3, 4, 5, 6)) {
            val run = EmberEngine.newRun(track = 0, mode = EmberMode.RACE, level = 1, carCount = carCount)
            assertEquals(carCount, run.cars.size)
            for (tick in 0 until 120 * 180) {
                if (run.done) break
                EmberEngine.step(run, EmberInput(gas = 1.0, assist = 0.5))
                for (car in run.cars) {
                    assertTrue(car.s.isFinite() && car.x.isFinite())
                    assertTrue(abs(car.x) <= 5.351)
                    assertTrue(car.v in 0.0..71.01)
                }
            }
            assertTrue("Run with $carCount cars did not finish", run.done)
            assertTrue(run.place in 1..carCount)
        }
    }

    @Test
    fun all14GarageCarsChallengingTracksAndHazardsBehaveSafely() {
        assertTrue("Expected at least 14 cars", EmberEngine.carCatalog.size >= 14)
        assertEquals(EmberEngine.carCatalog.size, EmberEngine.carCatalog.map { it.id }.toSet().size)
        assertTrue(EmberEngine.carCatalog.any { it.id == "thar_roxx" })
        assertTrue(EmberEngine.carCatalog.any { it.id == "ferrari_corsa" })
        assertTrue(EmberEngine.carCatalog.any { it.id == "lambo_toro" })
        assertTrue(EmberEngine.carCatalog.any { it.id == "porsche_gt3" })
        assertEquals(5, EmberEngine.tracks.size)

        // Check every car can start and drive cleanly without NaN or bounds violation
        for (spec in EmberEngine.carCatalog) {
            val r = EmberEngine.newRun(
                track = 3, // Monsoon Ghats with hairpins, slicks, chicanes & boost pads
                mode = EmberMode.RACE,
                level = 1,
                carCount = 4,
                playerCarId = spec.id,
                hazardsEnabled = true,
            )
            assertEquals(spec.id, r.cars[0].spec.id)
            assertTrue("Expected features on Monsoon Ghats", r.features.isNotEmpty())
            repeat(600) {
                EmberEngine.step(r, EmberInput(gas = 1.0, turn = 0.0, assist = 0.5))
                for (c in r.cars) {
                    assertTrue(c.s.isFinite() && c.x.isFinite() && c.v.isFinite())
                    assertTrue(abs(c.x) <= 5.351)
                }
            }
        }

        // Compare SUV off-road resilience vs low supercar directly over wet slick / gravel
        val thar = EmberEngine.carSpecById("thar_roxx")
        val ferrari = EmberEngine.carSpecById("ferrari_corsa")
        assertTrue("Thar Roxx 4x4 should have higher offroadShield", thar.offroadShield > ferrari.offroadShield + 0.5)
        assertTrue("Supercar should have higher top speed multiplier", ferrari.topSpeedMult > thar.topSpeedMult)
    }

    @Test
    fun allExtendedModesRewindJumpsPitStopsCustomTrackAndSplitScreenWork() {
        // 1. Snapshot / Rewind restores exact vehicle pose & timers
        val r = EmberEngine.newRun(0, EmberMode.RACE, 1, carCount = 3, playerCarId = "porsche_gt3", hazardsEnabled = true, useVariedAi = true, simWearEnabled = true)
        repeat(240) { EmberEngine.step(r, EmberInput(gas = 1.0)) }
        val snap = EmberEngine.captureSnapshot(r)
        val savedS = r.cars[0].s
        repeat(180) { EmberEngine.step(r, EmberInput(gas = 1.0, turn = 0.8)) }
        assertTrue(r.cars[0].s > savedS + 20.0)
        EmberEngine.restoreSnapshot(r, snap)
        assertEquals(savedS, r.cars[0].s, 1e-6)
        assertEquals(snap.tick, r.tick)

        // 2. Drag strip runs dead flat and reaches finish cleanly
        val drag = EmberEngine.newRun(0, EmberMode.DRAG, 1, carCount = 2, hazardsEnabled = true)
        assertEquals(0.0, drag.t.a, 0.0)
        repeat(120 * 40) {
            if (!drag.done) EmberEngine.step(drag, EmberInput(gas = 1.0, boost = it % 10 == 0))
        }
        assertTrue("Drag sprint must finish", drag.done)

        // 3. Elimination eliminates bottom car after 15s (1800 ticks)
        val elim = EmberEngine.newRun(0, EmberMode.ELIMINATION, 1, carCount = 4)
        repeat(1810) {
            if (!elim.done) EmberEngine.step(elim, EmberInput(gas = 1.0, boost = true))
        }
        assertTrue("One car must be eliminated after 15s", elim.cars.count { it.eliminated } >= 1)

        // 4. Split-screen accepts independent P2 input for car index 1 side-by-side
        val split = EmberEngine.newRun(0, EmberMode.SPLIT_SCREEN, 1, carCount = 2, skillEffectsEnabled = true)
        repeat(240) {
            EmberEngine.step(split, EmberInput(gas = 1.0), EmberInput(gas = 0.0))
        }
        assertTrue("Split-screen P1 should pull ahead when P2 has zero gas", split.cars[0].s > split.cars[1].s + 5.0)

        // 5. Custom track generator builds valid geometry & features
        val customTrack = EmberEngine.makeTrackFromCustom(
            EmberCustomTrackConfig(name = "Custom Peak", lengthMeters = 2400, curvinessPct = 95, elevationPct = 110, hasTunnels = true),
        )
        val customRun = EmberEngine.newRun(track = 0, mode = EmberMode.OFFROAD, customTrack = customTrack, hazardsEnabled = true)
        assertEquals("Custom Peak", customRun.t.name)
        assertTrue(customRun.features.any { it.kind == EmberFeatureKind.PIT_LANE || it.kind == EmberFeatureKind.JUMP_RAMP })
        repeat(240) { EmberEngine.step(customRun, EmberInput(gas = 1.0)) }
        assertTrue(customRun.cars[0].s > 15.0)

        // 6. Open Roam loops seamlessly without setting done = true
        val roam = EmberEngine.newRun(0, EmberMode.OPEN_ROAM, 1, hazardsEnabled = true)
        roam.cars[0].s = roam.t.len - 25.0
        repeat(240) { EmberEngine.step(roam, EmberInput(gas = 1.0)) }
        assertFalse("Open Roam should loop endlessly", roam.done)
        assertTrue("Open Roam s should wrap back near start", roam.cars[0].s < 500.0)
    }

    @Test
    fun trackOfDayRelayRivalrySabotageUpgradesAndReverseMirroredWork() {
        // 1. Track of the Day determinism for identical UTC dates
        val totdA = EmberEngine.trackOfDayForDate("2026-12-31")
        val totdB = EmberEngine.trackOfDayForDate("2026-12-31")
        val totdNext = EmberEngine.trackOfDayForDate("2027-01-01")
        assertEquals(totdA, totdB)
        assertEquals(3, totdA.maxAttempts)
        assertTrue(totdA.config.lengthMeters in 2000..4500)
        assertTrue("Different date should typically vary seed/config", totdA.dateKey != totdNext.dateKey)

        // 2. Co-op Relay triggers Pit Handover around mid-track and switches to Leg 2
        val relay = EmberEngine.newRun(track = 0, mode = EmberMode.COOP_RELAY, hazardsEnabled = true)
        assertEquals(1, relay.relayLeg)
        assertFalse(relay.relayHandoverPending)
        relay.cars[0].s = relay.relayHandoverS - 10.0
        relay.cars[0].v = 45.0
        repeat(80) { EmberEngine.step(relay, EmberInput(gas = 1.0)) }
        assertTrue("Co-op Relay should trigger pit handover at mid-track", relay.relayHandoverPending)
        assertEquals(2, relay.relayLeg)

        // 3. Reverse and Mirrored tracks flip heading and curvature cleanly
        val fwd = EmberEngine.tracks[0]
        val mir = EmberEngine.transformTrack(fwd, reversed = false, mirrored = true)
        val rev = EmberEngine.transformTrack(fwd, reversed = true, mirrored = false)
        assertEquals(-EmberEngine.heading(fwd, 500.0), EmberEngine.heading(mir, 500.0), 1e-9)
        assertTrue(EmberEngine.heading(rev, 500.0).isFinite())
        val mirRun = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, reversed = true, mirrored = true)
        assertTrue(mirRun.reversed && mirRun.mirrored)
        repeat(240) { EmberEngine.step(mirRun, EmberInput(gas = 1.0)) }
        assertTrue(mirRun.cars[0].s > 12.0)

        // 4. Spectator Sabotage triggers dynamic weather/wind/oil/barrier on track
        val spec = EmberEngine.newRun(track = 0, mode = EmberMode.SPECTATE_SABOTAGE, carCount = 4, hazardsEnabled = true)
        EmberEngine.triggerSabotage(spec, EmberSabotageKind.RAIN_STORM, "Spectator1")
        EmberEngine.triggerSabotage(spec, EmberSabotageKind.CROSSWIND_GUST, "Spectator1")
        EmberEngine.triggerSabotage(spec, EmberSabotageKind.OIL_SLICK, "Spectator2")
        EmberEngine.triggerSabotage(spec, EmberSabotageKind.DROP_BARRIER, "Spectator3")
        assertTrue(spec.activeRainSabotageSec > 7.0)
        assertTrue(spec.activeWindSabotageSec > 4.0)
        assertEquals(2, spec.dynamicFeatures.size)
        repeat(240) { EmberEngine.step(spec, EmberInput()) }
        assertTrue(spec.cars[0].s > 10.0)

        // 5. Upgrades, Mechanics, and AI Rivalry Heat populate & step cleanly
        val rivalRun = EmberEngine.newRun(
            track = 0,
            mode = EmberMode.RACE,
            carCount = 3,
            upgrades = EmberUpgradeLevels(engine = 3, nitro = 2, grip = 2, armor = 1),
            mechanicIds = setOf("mech_turbo", "mech_aero"),
            rivalHeats = mapOf(EmberWorldCatalog.aiRivals[0].id to 85),
            simWearEnabled = true,
        )
        assertEquals(85, rivalRun.cars[1].rivalHeat)
        repeat(260) { EmberEngine.step(rivalRun, EmberInput(gas = 1.0, boost = true)) }
        assertTrue(rivalRun.cars[0].s > 18.0)
    }
}
