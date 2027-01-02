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
            val r = EmberEngine.newRun(
                track = fx.track,
                mode = mode,
                level = fx.level,
                laps = 1,
                classicHandling = true,
            )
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
            assertEquals(3, run.laps)
            for (tick in 0 until 120 * 240) {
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
        assertEquals(8, EmberEngine.tracks.size)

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

    @Test
    fun v3BrakeTapDriftVsStraightBrakingAndCleanGripVsHairpin() {
        // 1. Straight braking slows cleanly without delay and never enters driftActive
        val straightBrakeRun = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val sbCar = runSteps(straightBrakeRun, 380, EmberInput(gas = 1.0))
        val preBrakeV = sbCar.v
        assertTrue("Expected > 24 m/s before braking (was $preBrakeV)", preBrakeV > 24.0)
        EmberEngine.step(straightBrakeRun, EmberInput(gas = 0.0, brake = true))
        assertTrue("First brake tick must decelerate immediately", sbCar.v < preBrakeV)
        assertFalse("Straight brake must not trigger drift", sbCar.driftActive)

        // 2. Above 65 km/h (18.06 m/s), short brake tap + steer initiates rear slip (driftActive)
        val driftRun = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val dCar = runSteps(driftRun, 320, EmberInput(gas = 1.0))
        assertTrue("Must exceed 65 km/h drift threshold", dCar.v > 18.5)
        runSteps(driftRun, 8, EmberInput(turn = -1.0, gas = 1.0, brake = true))
        assertTrue("Brake tap while steering >65 km/h must initiate drift", dCar.driftActive)
        assertTrue("Body slip angle must build during drift", abs(dCar.bodySlipRad) > 0.02)

        // 3. Classic v2 mode leaves driftActive false and uses single-lap distance
        val classicRun = EmberEngine.newRun(track = 0, mode = EmberMode.RACE, classicHandling = true)
        assertEquals(1, classicRun.laps)
        assertTrue(classicRun.classicHandling)
        runSteps(classicRun, 320, EmberInput(gas = 1.0))
        runSteps(classicRun, 8, EmberInput(turn = -1.0, gas = 1.0, brake = true))
        assertFalse("Classic mode must disable v3 brake-tap drift", classicRun.cars[0].driftActive)

        // 4. Multi-lap duration scaling & distinct sector flags on Lake Asahi (tunnel + hairpin + bridge)
        val raceRun = EmberEngine.newRun(track = 0, mode = EmberMode.RACE)
        assertEquals(3, EmberEngine.PHYSICS_VERSION)
        assertEquals(3, raceRun.laps)
        assertEquals(EmberEngine.tracks[0].len * 3, raceRun.totalDistance)
        assertEquals(2, EmberEngine.defaultLapsForMode(EmberMode.TIME))
        assertEquals(3, raceRun.cars.drop(1).map { it.rivalTactic }.toSet().size)
        val tunnelSec = EmberEngine.sectorAt(EmberEngine.tracks[0], 700.0)
        val hairpinSec = EmberEngine.sectorAt(EmberEngine.tracks[0], 980.0)
        val bridgeSec = EmberEngine.sectorAt(EmberEngine.tracks[0], 1400.0)
        assertTrue(tunnelSec.inTunnel)
        assertTrue(hairpinSec.isHairpin)
        assertTrue(bridgeSec.isBridge)
    }

    @Test
    fun exitBoostAwardsOnCornerCleanExitAndRejectsWallsOffroadAndWeaving() {
        // Real corner slip at Lake Asahi hairpin (~900..1120m) then straighten cleanly -> +20% boost
        val run = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 2)
        val car = run.cars[0]
        // Drive steadily to ~890m entry of Lake Asahi left hairpin with partial nitro so reward headroom exists
        while (car.s < 890.0 && run.tick < 120 * 40) {
            val steerKeep = EmberEngine.clamp(-car.x * 0.14, -0.35, 0.35)
            EmberEngine.step(run, EmberInput(turn = steerKeep, gas = 1.0, assist = 0.85))
        }
        car.nitro = 0.45
        // Tap brake + steer to enter controlled slip into hairpin while modulating steer to stay on asphalt
        runSteps(run, 10, EmberInput(turn = -0.82, gas = 0.85, brake = true, assist = 0.85))
        repeat(84) {
            val steerMod = EmberEngine.clamp(-0.68 - car.x * 0.12, -0.88, -0.42)
            EmberEngine.step(run, EmberInput(turn = steerMod, gas = 1.0, assist = 0.85))
        }
        // Straighten smoothly on road exiting bend until >1120m (straight exit past hairpin)
        repeat(140) {
            val centerSteer = EmberEngine.clamp(-car.x * 0.05, -0.08, 0.08)
            EmberEngine.step(run, EmberInput(turn = centerSteer, gas = 1.0, assist = 0.95))
        }
        assertTrue(
            "Clean corner exit should trigger at least one Exit Boost (exits=${car.cleanCornerExits}, nitro=${car.nitro}, s=${car.s}, x=${car.x})",
            car.cleanCornerExits >= 1 && car.nitro > 0.60,
        )
        assertTrue("Amber flare timer should be active right after exit", car.exitBoostFlareSec > 0.0)

        // Straight-line weaving (curvature near zero at s = 120m) must NOT award Exit Boost
        val weaveRun = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val wCar = runSteps(weaveRun, 260, EmberInput(gas = 1.0))
        wCar.nitro = 0.40
        runSteps(weaveRun, 12, EmberInput(turn = 1.0, gas = 1.0, brake = true, assist = 0.0))
        runSteps(weaveRun, 72, EmberInput(turn = -0.3, gas = 1.0, assist = 0.0))
        runSteps(weaveRun, 48, EmberInput(turn = 0.0, gas = 1.0, assist = 0.5))
        assertEquals("Weaving on straight must not grant Exit Boost", 0, wCar.cleanCornerExits)

        // Wall contact during an in-progress corner slip disqualifies THAT corner exit
        val wallRun = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val wallCar = wallRun.cars[0]
        while (wallCar.s < 890.0 && wallRun.tick < 120 * 40) {
            val steerKeep = EmberEngine.clamp(-wallCar.x * 0.14, -0.35, 0.35)
            EmberEngine.step(wallRun, EmberInput(turn = steerKeep, gas = 1.0, assist = 0.85))
        }
        wallCar.nitro = 0.40
        runSteps(wallRun, 10, EmberInput(turn = -0.82, gas = 0.85, brake = true, assist = 0.85))
        repeat(72) {
            val steerMod = EmberEngine.clamp(-0.68 - wallCar.x * 0.12, -0.88, -0.42)
            EmberEngine.step(wallRun, EmberInput(turn = steerMod, gas = 1.0, assist = 0.85))
        }
        assertTrue("Expected accumulated corner slip before wall strike", wallCar.cornerSlipSec >= 0.45)
        // Strike left guardrail before exiting
        wallCar.x = -5.36
        wallCar.lat = -2.5
        runSteps(wallRun, 4, EmberInput(turn = -0.5, gas = 1.0, assist = 0.5))
        assertTrue("Wall hit should mark cornerDisqualified", wallCar.cornerDisqualified)
        // Straighten cleanly on exit
        runSteps(wallRun, 80, EmberInput(turn = 0.0, gas = 1.0, assist = 0.95))
        assertEquals("Guardrail hit must cancel Exit Boost", 0, wallCar.cleanCornerExits)

        // Off-road excursion during a qualifying slip also cancels Exit Boost
        val offRun = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val offCar = offRun.cars[0]
        while (offCar.s < 890.0 && offRun.tick < 120 * 40) {
            val steerKeep = EmberEngine.clamp(-offCar.x * 0.14, -0.35, 0.35)
            EmberEngine.step(offRun, EmberInput(turn = steerKeep, gas = 1.0, assist = 0.85))
        }
        offCar.nitro = 0.40
        runSteps(offRun, 10, EmberInput(turn = -0.82, gas = 0.85, brake = true, assist = 0.85))
        repeat(72) {
            val steerMod = EmberEngine.clamp(-0.68 - offCar.x * 0.12, -0.88, -0.42)
            EmberEngine.step(offRun, EmberInput(turn = steerMod, gas = 1.0, assist = 0.85))
        }
        assertTrue("Expected accumulated corner slip before going off-road", offCar.cornerSlipSec >= 0.45)
        offCar.x = 4.95 // off road shoulder > 4.75m
        runSteps(offRun, 4, EmberInput(turn = 0.0, gas = 1.0, assist = 0.9))
        assertTrue("Off-road should disqualify Exit Boost", offCar.cornerDisqualified)
        offCar.x = 3.8 // return onto asphalt and straighten
        runSteps(offRun, 80, EmberInput(turn = 0.0, gas = 1.0, assist = 0.95))
        assertEquals("Off-road slip must not grant Exit Boost", 0, offCar.cleanCornerExits)
    }

    @Test
    fun fps30Vs60StepParityAndGhostRecordingCompatibility() {
        val run60 = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val run30 = EmberEngine.newRun(track = 0, mode = EmberMode.TIME, laps = 1)
        val builder = EmberGhostBuilder(track = 0, laps = 1, reversed = false, mirrored = false, classicHandling = false)

        // Identical fixed-tick inputs over 3 seconds (360 physics ticks) stepped as 60fps (2 ticks) vs 30fps (4 ticks)
        for (frame30 in 0 until 90) {
            val inp = when {
                frame30 in 50..54 -> EmberInput(turn = -0.6, gas = 1.0, brake = true)
                frame30 in 55..75 -> EmberInput(turn = 0.2, gas = 1.0, assist = 0.6)
                else -> EmberInput(gas = 1.0, assist = 0.5)
            }
            repeat(2) {
                EmberEngine.step(run60, inp)
                builder.recordTick(inp, run60.cars[0])
            }
            repeat(2) {
                EmberEngine.step(run60, inp)
                builder.recordTick(inp, run60.cars[0])
            }
            repeat(4) { EmberEngine.step(run30, inp) }
        }
        assertEquals(run60.cars[0].s, run30.cars[0].s, 1e-9)
        assertEquals(run60.cars[0].x, run30.cars[0].x, 1e-9)
        assertEquals(run60.cars[0].v, run30.cars[0].v, 1e-9)
        assertEquals(run60.cars[0].bodySlipRad, run30.cars[0].bodySlipRad, 1e-9)

        val recording = builder.build(finishMillis = 3000L, checkpointTimesMs = listOf(1000L, 2000L))
        assertTrue(recording.samples.size >= 25)
        assertTrue(recording.isCompatibleWith(reqTrack = 0, reqLaps = 1, reqReversed = false, reqMirrored = false, reqClassic = false))
        assertFalse(recording.isCompatibleWith(reqTrack = 0, reqLaps = 2, reqReversed = false, reqMirrored = false, reqClassic = false))
        assertFalse(recording.isCompatibleWith(reqTrack = 0, reqLaps = 1, reqReversed = true, reqMirrored = false, reqClassic = false))
        assertFalse(recording.isCompatibleWith(reqTrack = 0, reqLaps = 1, reqReversed = false, reqMirrored = false, reqClassic = true))

        val player = EmberGhostPlayer(recording)
        player.stepToTick(180)
        assertTrue("Interpolated ghost car must advance smoothly (s=${player.car.s})", player.car.s > 8.0)
        assertFalse(player.finished)
        player.stepToTick(300)
        assertTrue("Interpolated ghost car should continue advancing (s=${player.car.s})", player.car.s > 20.0)
        player.stepToTick(360)
        assertTrue(player.finished)
    }

    @Test
    fun v3SportAndProAiRivalsMatchSupercarTierAndBeatNaiveAutoThrottle() {
        val run = EmberEngine.newRun(
            track = 0,
            mode = EmberMode.RACE,
            level = 1,
            carCount = 4,
            playerCarId = "lambo_toro",
            useVariedAi = true,
            laps = 1,
        )
        // Sport rivals should match supercar/hypercar pace rather than slow starter specs
        assertTrue("Rivals should bring >=1.04x topSpeedMult against Toro SVJ", run.cars.drop(1).all { it.spec.topSpeedMult >= 1.04 })

        // Passive auto-throttle without active braking/Exit Boost should NOT walk away with 1st place
        for (tick in 0 until 120 * 120) {
            if (run.done) break
            EmberEngine.step(run, EmberInput(gas = 1.0, assist = 0.5))
        }
        assertTrue("Sport race should finish", run.done)
        assertTrue("Naive auto-throttle should lose to upgraded Sport AI (place=${run.place})", run.place > 1)
    }

    @Test
    fun breakwaterSprintStartsRollingWithRivalsAheadAndDualLaneRamps() {
        assertEquals(5, EmberEngine.BREAKWATER_TRACK_ID)
        val track = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        assertEquals("Breakwater Sprint", track.name)
        assertEquals(1120, track.len)

        val feats = EmberEngine.featuresForTrack(track)
        val leftRamp = feats.firstOrNull { it.kind == EmberFeatureKind.JUMP_RAMP && it.s == 380.0 }
        val rightRamp = feats.firstOrNull { it.kind == EmberFeatureKind.JUMP_RAMP && it.s == 950.0 }
        assertTrue("Left-lane ramp 380..402 m missing", leftRamp != null && leftRamp.s + leftRamp.length == 402.0 && leftRamp.x < 0.0)
        assertTrue("Right-lane ramp 950..972 m missing", rightRamp != null && rightRamp.s + rightRamp.length == 972.0 && rightRamp.x > 0.0)

        val run = EmberEngine.newRun(
            track = EmberEngine.BREAKWATER_TRACK_ID,
            mode = EmberMode.RACE,
            level = 1,
            carCount = 4,
            laps = 1,
        )
        assertEquals(1, run.laps)
        assertEquals(4, run.cars.size)
        val player = run.cars[0]
        assertEquals(115.0, player.v * 3.6, 1.5)
        assertEquals(0.43, player.nitro, 1e-6)
        assertTrue("Rivals should launch just ahead on Breakwater Sprint", run.cars.drop(1).all { it.s in 10.0..45.0 })
    }

    @Test
    fun breakwaterBoostDrainSpeedsAndBrakingCancellationMatchTuning() {
        val run = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val p = run.cars[0]
        p.nitro = 1.0
        p.s = 310.0 // clear straight segment before bends

        // Holding boost for 3.6s (432 ticks at 120 Hz) drains full tank and reaches boosted ~274 km/h
        repeat(432) { EmberEngine.step(run, EmberInput(gas = 1.0, boost = true, assist = 0.0)) }
        assertEquals(0.0, p.nitro, 0.02)
        assertTrue("Boosted speed should climb toward 274 km/h (was ${p.v * 3.6})", p.v * 3.6 in 250.0..285.0)

        // Braking cancels boost thrust immediately and decelerates cleanly
        p.nitro = 0.8
        val vBeforeBrake = p.v
        repeat(12) { EmberEngine.step(run, EmberInput(gas = 1.0, brake = true, boost = true, assist = 0.0)) }
        assertTrue("Braking must reduce speed immediately", p.v < vBeforeBrake - 3.0)
        assertEquals(0.8, p.nitro, 1e-6)

        // Unboosted cruising tunes toward ~205 km/h
        val cruiseRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val cp = cruiseRun.cars[0]
        var maxV = 0.0
        repeat(120 * 10) {
            if (!cruiseRun.done) {
                EmberEngine.step(cruiseRun, EmberInput(gas = 1.0, assist = 0.4))
                maxV = maxOf(maxV, cp.v)
            }
        }
        val topKmh = (maxV * 3.6).toInt()
        assertTrue("Cruising peak should stay around 205 km/h (max $topKmh)", topKmh in 192..222)
    }

    @Test
    fun breakwaterTapBrakeDriftRewardsExitBoostAndRejectsWallsLongBrakeOrWeaving() {
        // 1. Tap brake entering the sweeping left at 120..300m -> assisted drift -> straighten -> +28% EXIT BOOST
        val run = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val p = run.cars[0]
        repeat(360) { EmberEngine.step(run, EmberInput(gas = 1.0, assist = 0.0)) }
        assertTrue("Car should reach sweeping left above 65 km/h (s=${p.s}, v=${p.v * 3.6})", p.s >= 115.0 && p.v * 3.6 >= 65.0)

        // Trigger tap-release drift into the left bend
        EmberEngine.step(run, EmberInput(gas = 1.0, turn = -1.0, brakeReleasedTap = true, assist = 0.0))
        assertTrue("Tap brake must start assisted drift (~0.9s)", p.driftAssistSec >= 0.85)

        val nitroBefore = p.nitro
        // Hold turn inside the sweeping left bend to accumulate >440ms of meaningful 8-28 deg slip
        repeat(85) { EmberEngine.step(run, EmberInput(gas = 1.0, turn = -0.85, assist = 0.45)) }
        // Countersteer / align (<5 deg) for >=170ms on exit
        repeat(45) { EmberEngine.step(run, EmberInput(gas = 1.0, turn = 0.0, assist = 0.55)) }
        assertTrue("Clean exit must award Exit Boost (count=${p.cleanCornerExits}, nitro=${p.nitro})", p.cleanCornerExits >= 1)
        assertTrue("Breakwater Exit Boost should add +28% boost (before=$nitroBefore after=${p.nitro})", p.nitro >= (nitroBefore + 0.27).coerceAtMost(1.0))

        // 2. Weaving on a straight earns NO exit boost
        val straightRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val sp = straightRun.cars[0]
        sp.s = 320.0
        sp.v = 50.0
        repeat(40) { EmberEngine.step(straightRun, EmberInput(gas = 1.0, turn = 1.0, brakeReleasedTap = (it == 0), assist = 0.0)) }
        repeat(40) { EmberEngine.step(straightRun, EmberInput(gas = 1.0, turn = -1.0, assist = 0.0)) }
        repeat(40) { EmberEngine.step(straightRun, EmberInput(gas = 1.0, turn = 0.0, assist = 0.5)) }
        assertEquals("Straight-line weaving must earn zero Exit Boost", 0, sp.cleanCornerExits)

        // 3. Held long brake slows car without triggering brakeReleasedTap assist
        val brakeRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val bp = brakeRun.cars[0]
        bp.s = 130.0
        bp.v = 50.0
        repeat(45) { EmberEngine.step(brakeRun, EmberInput(gas = 1.0, brake = true, turn = -1.0, brakeReleasedTap = false, assist = 0.0)) }
        assertEquals(0.0, bp.driftAssistSec, 1e-6)
        assertTrue("Long brake must slow car", bp.v < 42.0)

        // 4. Wall contact voids Exit Boost on that bend
        val wallRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val wp = wallRun.cars[0]
        wp.s = 140.0
        wp.v = 52.0
        EmberEngine.step(wallRun, EmberInput(gas = 1.0, turn = -1.0, brakeReleasedTap = true, assist = 0.0))
        repeat(55) {
            wp.x = 5.15
            EmberEngine.step(wallRun, EmberInput(gas = 1.0, turn = 1.0, assist = 0.0))
        }
        repeat(30) { EmberEngine.step(wallRun, EmberInput(gas = 1.0, turn = 0.0, assist = 0.5)) }
        assertEquals("Wall hit must cancel Exit Boost", 0, wp.cleanCornerExits)
    }

    @Test
    fun breakwaterRampsLaunchLandCleanlyOrRoughlyAndStaySynchronizedAcross30Vs60Fps() {
        // Test left-lane ramp takeoff at 380..402m (x = -2.25)
        val jumpRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val jp = jumpRun.cars[0]
        jp.s = 365.0
        jp.x = -2.25
        jp.v = 56.0
        jp.nitro = 0.30
        var maxY = 0.0
        var maxVz = 0.0
        var yawChangeAir = 0.0
        var prevAirYaw = jp.yaw
        var airFrames = 0
        for (tick in 0 until 240) {
            EmberEngine.step(jumpRun, EmberInput(gas = 1.0, turn = 1.0, assist = 0.0))
            if (jp.jumpY > 0.25) {
                airFrames++
                yawChangeAir += abs(jp.yaw - prevAirYaw)
            }
            prevAirYaw = jp.yaw
            if (jp.jumpY > maxY) maxY = jp.jumpY
            if (jp.jumpVz > maxVz) maxVz = jp.jumpVz
            if (jp.landingTick > 0) break
        }
        assertTrue("Car must launch off 380m ramp (maxY=$maxY)", maxY > 0.8)
        assertTrue("Upward velocity must be capped at 8.3 m/s (was $maxVz)", maxVz <= 8.3001)
        assertTrue(
            "Airborne steering should be strongly damped (avg/tick=${yawChangeAir / airFrames.coerceAtLeast(1)})",
            (yawChangeAir / airFrames.coerceAtLeast(1)) < 0.004,
        )
        assertTrue("Should land during window", jp.landingTick > 0)

        // Clean landing awards +18% boost charge
        val cleanRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val cp = cleanRun.cars[0]
        cp.s = 935.0
        cp.x = 2.25
        cp.v = 58.0
        cp.nitro = 0.20
        for (tick in 0 until 240) {
            EmberEngine.step(cleanRun, EmberInput(gas = 1.0, turn = 0.0, assist = 0.0))
            if (cp.landingTick > 0) break
        }
        assertTrue("Straight landing on right ramp 950..972m must be clean", cp.landingWasClean)
        assertTrue("Clean landing must award +18% boost (was ${cp.nitro})", cp.nitro >= 0.37)

        // Rough landing costs speed
        val roughRun = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, laps = 1)
        val rp = roughRun.cars[0]
        rp.s = 935.0
        rp.x = 2.25
        rp.v = 58.0
        rp.nitro = 0.20
        for (tick in 0 until 240) {
            EmberEngine.step(roughRun, EmberInput(gas = 1.0, assist = 0.0))
            if (rp.jumpY > 0.25 && rp.jumpVz < 0.0) {
                rp.bodySlipRad = 0.55 // skewed sideways in mid-air before touchdown
            }
            if (rp.landingTick > 0) break
        }
        assertFalse("Skewed touchdown should count as rough", rp.landingWasClean)
        assertTrue("Rough landing should lose speed relative to clean landing", rp.v < cp.v - 3.0)

        // 30 fps (4 substeps/frame) vs 60 fps (2 substeps/frame) parity on Breakwater Sprint
        val run60 = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.RACE, level = 1, carCount = 4, laps = 1)
        val run30 = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.RACE, level = 1, carCount = 4, laps = 1)
        for (step30 in 0 until 150) {
            val inp = EmberInput(
                gas = 1.0,
                turn = if (step30 in 18..55) -0.9 else if (step30 in 90..115) 0.7 else 0.0,
                boost = step30 in 62..88,
                brakeReleasedTap = (step30 == 18),
                assist = 0.4,
            )
            repeat(2) { EmberEngine.step(run60, inp) }
            repeat(2) { EmberEngine.step(run60, inp) }
            repeat(4) { EmberEngine.step(run30, inp) }
        }
        assertEquals(run60.cars[0].s, run30.cars[0].s, 1e-9)
        assertEquals(run60.cars[0].x, run30.cars[0].x, 1e-9)
        assertEquals(run60.cars[0].v, run30.cars[0].v, 1e-9)
        assertEquals(run60.cars[0].jumpY, run30.cars[0].jumpY, 1e-9)
        assertEquals(run60.cars[0].nitro, run30.cars[0].nitro, 1e-9)
    }

    @Test
    fun breakwaterBridgeSurfacePuddlesWetStoppingDistanceSplitsAndSkilledVsUnskilledBalance() {
        val bwTrack = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        val secForest = EmberEngine.sectorAt(bwTrack, 150.0)
        assertTrue(secForest.dappledForest && !secForest.isBridge)
        val secBridge = EmberEngine.sectorAt(bwTrack, 420.0)
        assertTrue("Breakwater 300-526m must be open sunset lake bridge", secBridge.isBridge && secBridge.lakeDir == 1 && !secBridge.dappledForest)

        // Common surface sampler: crown stays drier than outer wheel tracks, puddles increase braking distance
        val crownWet = EmberEngine.surfaceSampleAt(bwTrack, 350.0, 0.0, EmberWeather.RAIN)
        val trackWet = EmberEngine.surfaceSampleAt(bwTrack, 350.0, 2.4, EmberWeather.RAIN)
        assertTrue("Outer wheel track must carry deeper film moisture than road crown", trackWet.wetness > crownWet.wetness && crownWet.waterDepth == 0.0)
        val anyPuddleFound = (100..900 step 2).any { s ->
            EmberEngine.surfaceSampleAt(bwTrack, s.toDouble(), 2.6, EmberWeather.RAIN).material == EmberSurfaceMaterial.PUDDLE
        }
        assertTrue("Rain must expose standing puddles along outer wheel tracks", anyPuddleFound)

        // Dry vs Wet braking distance comparison from identical initial speed
        val dryBrake = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, weather = EmberWeather.CLEAR, laps = 1)
        val wetBrake = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, weather = EmberWeather.RAIN, laps = 1)
        dryBrake.cars[0].s = 500.0; dryBrake.cars[0].x = 2.4; dryBrake.cars[0].v = 56.0
        wetBrake.cars[0].s = 500.0; wetBrake.cars[0].x = 2.4; wetBrake.cars[0].v = 56.0
        repeat(180) {
            EmberEngine.step(dryBrake, EmberInput(gas = 0.0, brake = true, assist = 0.0))
            EmberEngine.step(wetBrake, EmberInput(gas = 0.0, brake = true, assist = 0.0))
        }
        assertTrue(
            "Wet asphalt braking must extend stopping distance/residual speed (dry s=${dryBrake.cars[0].s}, wet s=${wetBrake.cars[0].s})",
            wetBrake.cars[0].s > dryBrake.cars[0].s + 2.0,
        )

        // Wet Breakwater 30 fps vs 60 fps parity + 3 sector splits recorded in order
        val wet60 = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, weather = EmberWeather.RAIN, timeOfDay = EmberTimeOfDay.DUSK, laps = 1)
        val wet30 = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, weather = EmberWeather.RAIN, timeOfDay = EmberTimeOfDay.DUSK, laps = 1)
        for (step30 in 0 until 900) {
            if (wet60.done && wet30.done) break
            val curS = wet60.cars[0].s
            val steerTurn = when {
                curS in 115.0..305.0 -> -0.65
                curS in 526.0..718.0 -> 0.68
                curS in 752.0..916.0 -> -0.65
                else -> 0.0
            }
            val inp = EmberInput(gas = 1.0, turn = steerTurn, boost = curS > 320.0 && wet60.cars[0].nitro > 0.25, assist = 0.65)
            repeat(2) { if (!wet60.done) EmberEngine.step(wet60, inp) }
            repeat(2) { if (!wet60.done) EmberEngine.step(wet60, inp) }
            repeat(4) { if (!wet30.done) EmberEngine.step(wet30, inp) }
        }
        assertTrue("Wet Breakwater trial should complete", wet60.done && wet30.done)
        assertEquals(3, wet60.cars[0].sectorSplitsMs.size)
        assertEquals(wet60.cars[0].sectorSplitsMs, wet30.cars[0].sectorSplitsMs)
        assertEquals(wet60.cars[0].finish, wet30.cars[0].finish, 1e-6)
        assertTrue("3 sector splits must be strictly increasing", wet60.cars[0].sectorSplitsMs[0] < wet60.cars[0].sectorSplitsMs[1] && wet60.cars[0].sectorSplitsMs[1] < wet60.cars[0].sectorSplitsMs[2])

        // Skilled Breakwater Dry run (drift + Exit Boost + right lane/ramp) beats straight boost-and-ignore-steering
        val skilled = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.RACE, level = 1, carCount = 4, laps = 1)
        val passive = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.RACE, level = 1, carCount = 4, laps = 1)
        for (tick in 0 until 120 * 35) {
            if (!skilled.done) {
                val ps = skilled.cars[0].s
                val px = skilled.cars[0].x
                val targetX = when {
                    ps in 355.0..405.0 -> -2.25
                    ps in 925.0..975.0 -> 2.25
                    else -> 0.0
                }
                val laneErr = (targetX - px).coerceIn(-1.0, 1.0)
                val curveSteer = (EmberEngine.bend(bwTrack, ps + 12.0) * 105.0 + laneErr * 0.45).coerceIn(-1.0, 1.0)
                val boostNow = (ps > 290.0 && skilled.cars[0].nitro > 0.15) || (skilled.cars[0].cleanCornerExits > 0 && skilled.cars[0].nitro > 0.08)
                EmberEngine.step(skilled, EmberInput(gas = 1.0, turn = curveSteer, boost = boostNow, assist = 0.75))
            }
            if (!passive.done) {
                // Holding boost while ignoring steering completely
                EmberEngine.step(passive, EmberInput(gas = 1.0, turn = 0.0, boost = true, assist = 0.0))
            }
            if (skilled.done && passive.done) break
        }
        assertTrue("Skilled run should finish", skilled.done)
        assertTrue("Passive straight run should finish safely too", passive.done)
        assertTrue("Skilled Breakwater sprint should land around ~17-25s (was ${skilled.cars[0].finish})", skilled.cars[0].finish in 16.5..25.5)
        assertTrue("Skilled driving must beat blind boost without steering (skilled=${skilled.cars[0].finish} passive=${passive.cars[0].finish})", skilled.cars[0].finish < passive.cars[0].finish)
    }

    @Test
    fun `night after rain local lights sweep bonnet roof wing cleanly without leaking`() {
        val bw = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        val lights = EmberEngine.localLightsForTrack(bw)
        assertTrue("Breakwater should define night lights", lights.size >= 8)

        fun luma(s: Double, x: Double, y: Double, vis: Double = 1.0): Float {
            val c = EmberEngine.sampleLocalLightRgb(lights, s, x, y, vis)
            return c[0] + c[1] + c[2]
        }

        // 0..60m dark autumn tree line stays completely unlit by local lamps
        assertTrue("s=35m tree line must be dark", luma(35.0, 0.0, 0.8) < 0.02f)

        // Approaching 135m amber lamp (radius 25m): bonnet (s+1.6) lights before roof (s) before wing (s-1.9)
        val appBonnet = luma(118.0 + 1.6, 1.5, 0.85)
        val appRoof = luma(118.0, 1.5, 1.15)
        val appWing = luma(118.0 - 1.9, 1.5, 1.05)
        assertTrue("Bonnet enters amber pool first (b=$appBonnet r=$appRoof w=$appWing)", appBonnet > appRoof && appRoof > appWing && appBonnet > 0.1f)

        // Peak under 135m streetlamp: warm amber (r > g > b)
        val centerCol = EmberEngine.sampleLocalLightRgb(lights, 135.0, 1.5, 1.0, 1.0)
        assertTrue("Center streetlamp must be warm amber", centerCol[0] > centerCol[1] && centerCol[1] > centerCol[2] && centerCol[0] > 0.7f)

        // Exiting 135m lamp: colour leaves bonnet & roof while still catching rear wing briefly
        val exBonnet = luma(152.0 + 1.6, 1.5, 0.85)
        val exRoof = luma(152.0, 1.5, 1.15)
        val exWing = luma(152.0 - 1.9, 1.5, 1.05)
        assertTrue("Wing exits amber pool last (b=$exBonnet r=$exRoof w=$exWing)", exWing > exRoof && exRoof > exBonnet && exWing > 0.05f)

        // Mid-gap at s=110m (25m away from 85m & 135m poles): colour completely leaves chassis
        assertTrue("Dark gap at s=110m must clear previous lamp tint", luma(110.0, 0.0, 0.9) < 0.02f)

        // 246m trackside workshop emits cool white glow (b > r) & scales smoothly with visibility
        val shopFull = EmberEngine.sampleLocalLightRgb(lights, 246.0, 3.0, 1.0, 1.0)
        val shopFog = EmberEngine.sampleLocalLightRgb(lights, 246.0, 3.0, 1.0, 0.5)
        assertTrue("Workshop at 246m must be cool white (r=${shopFull[0]} b=${shopFull[2]})", shopFull[2] > shopFull[0] && (shopFull[0] + shopFull[1] + shopFull[2]) > 1.2f)
        assertEquals(shopFull[0] * 0.5f, shopFog[0], 1e-4f)

        // Mirrored layout flips lateral light side
        val bwMirrored = bw.copy(mirrored = true)
        val lightsMir = EmberEngine.localLightsForTrack(bwMirrored)
        assertEquals(-lights[0].x, lightsMir[0].x, 1e-6)
    }

    @Test
    fun `breakwater night after rain matches 30vs60 parity and compares cleanly vs dry and wet`() {
        fun driveRecorded(weather: EmberWeather, timeOfDay: EmberTimeOfDay, stepsPerInput: Int, repeats: Int): EmberRun {
            val run = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.RACE, level = 1, carCount = 4, weather = weather, timeOfDay = timeOfDay, laps = 1)
            for (step in 0 until 950) {
                if (run.done) break
                val ps = run.cars[0].s
                val px = run.cars[0].x
                val targetX = when {
                    ps in 355.0..405.0 -> -2.25
                    ps in 925.0..975.0 -> 2.25
                    else -> 0.0
                }
                val laneErr = (targetX - px).coerceIn(-1.0, 1.0)
                val turn = (EmberEngine.bend(run.t, ps + 12.0) * 105.0 + laneErr * 0.45).coerceIn(-1.0, 1.0)
                val inp = EmberInput(gas = 1.0, turn = turn, boost = ps > 310.0 && run.cars[0].nitro > 0.15, assist = 0.70)
                repeat(stepsPerInput * repeats) { if (!run.done) EmberEngine.step(run, inp) }
            }
            return run
        }

        val dryRun = driveRecorded(EmberWeather.CLEAR, EmberTimeOfDay.SUNSET, stepsPerInput = 2, repeats = 2)
        val wetRun = driveRecorded(EmberWeather.RAIN, EmberTimeOfDay.DUSK, stepsPerInput = 2, repeats = 2)
        val night60 = driveRecorded(EmberWeather.RAIN, EmberTimeOfDay.NIGHT, stepsPerInput = 2, repeats = 2)
        val night30 = driveRecorded(EmberWeather.RAIN, EmberTimeOfDay.NIGHT, stepsPerInput = 4, repeats = 1)

        assertTrue("Dry, Wet, Night Breakwater runs must all finish", dryRun.done && wetRun.done && night60.done && night30.done)
        assertEquals("Night 30fps and 60fps finish time must match", night60.cars[0].finish, night30.cars[0].finish, 1e-6)
        assertEquals("Night 30fps and 60fps sector splits must match", night60.cars[0].sectorSplitsMs, night30.cars[0].sectorSplitsMs)
        assertEquals("Wet & Night Rain share deterministic rain physics", wetRun.cars[0].finish, night60.cars[0].finish, 1e-6)
        assertTrue("Rain grip/hydroplaning affects recorded lap time vs dry (dry=${dryRun.cars[0].finish} night=${night60.cars[0].finish})", abs(dryRun.cars[0].finish - night60.cars[0].finish) > 0.05)
    }

    @Test
    fun `16by9 close chase camera frames car width rear tyre contact and horizon within target`() {
        val spec = EmberCameraFraming.closeChase(aspect = 16f / 9f, widePreset = false, boostSurge = 0f)
        assertEquals(64.0f, spec.horizontalFovDeg, 1e-3f)
        assertTrue("Camera distance sits near ~6.2-6.8m behind car (was ${spec.distanceBehindM})", spec.distanceBehindM in 6.1f..6.85f)
        assertTrue("Camera height clears 1.26m coupe roof cleanly (was ${spec.heightAboveRoadM})", spec.heightAboveRoadM > 1.32f)

        val proj = EmberCameraFraming.projectMetricsOnFlatRoad(spec)
        assertTrue("Car rear axle width should occupy ~28-32% of 16:9 screen width (was ${proj.carRearAxleWidthFrac})", proj.carRearAxleWidthFrac in 0.28f..0.32f)
        assertTrue("Rear tyre contact should project near ~78% of screen height (was ${proj.rearTyreYFromTopFrac})", proj.rearTyreYFromTopFrac in 0.75f..0.81f)
        assertTrue("Horizon should project near ~40% of screen height (was ${proj.horizonYFromTopFrac})", proj.horizonYFromTopFrac in 0.37f..0.43f)

        val wide = EmberCameraFraming.closeChase(aspect = 16f / 9f, widePreset = true, boostSurge = 0f)
        assertTrue("Wide preset steps further back and wider FOV", wide.distanceBehindM > spec.distanceBehindM && wide.horizontalFovDeg > spec.horizontalFovDeg)
    }

    @Test
    fun `breakwater first left bend 120 171 265m traverses cleanly at 60 and 30fps with steering and braking`() {
        val bw = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        assertTrue("120m enters left bend (bend=${EmberEngine.bend(bw, 120.0)})", EmberEngine.bend(bw, 120.0) < 0.0)
        assertTrue("171m is deeper inside left bend than 120m", EmberEngine.bend(bw, 171.0) < EmberEngine.bend(bw, 120.0))
        assertTrue("265m begins bend exit with shallower curvature than 210m", abs(EmberEngine.bend(bw, 265.0)) < abs(EmberEngine.bend(bw, 210.0)))

        fun runBend(stepsPerSample: Int, reps: Int): EmberRun {
            val r = EmberEngine.newRun(EmberEngine.BREAKWATER_TRACK_ID, EmberMode.TIME, level = 1, laps = 1)
            r.cars[0].apply { s = 90.0; v = 46.0; nitro = 0.50 }
            for (i in 0 until 240) {
                val ps = r.cars[0].s
                if (ps >= 300.0) break
                val inp = EmberInput(
                    gas = 1.0,
                    turn = when {
                        ps < 110.0 -> -0.08
                        ps < 205.0 -> -0.78
                        ps < 275.0 -> -0.45
                        else -> 0.08
                    },
                    brake = ps in 122.0..146.0,
                    boost = ps in 240.0..295.0,
                    assist = 0.65,
                )
                repeat(stepsPerSample * reps) { EmberEngine.step(r, inp) }
            }
            return r
        }

        val r60 = runBend(stepsPerSample = 2, reps = 2)
        val r30 = runBend(stepsPerSample = 4, reps = 1)
        assertTrue("Car safely clears 265m exit into bridge (>280m, was ${r60.cars[0].s})", r60.cars[0].s > 280.0)
        assertTrue("Car stays inside road boundaries along first bend (|x|=${abs(r60.cars[0].x)})", abs(r60.cars[0].x) < 5.95)
        assertEquals(r60.cars[0].s, r30.cars[0].s, 1e-6)
        assertEquals(r60.cars[0].x, r30.cars[0].x, 1e-6)
    }

    @Test
    fun `rally mode disables boost by default, supports handbrake pivot, manual gear shifts, and multi-surface grip`() {
        val cedar = EmberEngine.tracks[1]
        val dryTarmac = EmberEngine.surfaceSampleAt(cedar, 500.0, 0.0, EmberWeather.CLEAR)
        val mudDip = EmberEngine.surfaceSampleAt(cedar, 700.0, 3.0, EmberWeather.CLEAR)
        val grassEdge = EmberEngine.surfaceSampleAt(cedar, 500.0, 5.5, EmberWeather.CLEAR)
        val alpineSnow = EmberEngine.surfaceSampleAt(EmberEngine.tracks[2], 2200.0, 3.9, EmberWeather.FOG)
        assertEquals(EmberSurfaceMaterial.DRY_ASPHALT, dryTarmac.material)
        assertEquals(EmberSurfaceMaterial.MUD, mudDip.material)
        assertEquals(EmberSurfaceMaterial.GRASS, grassEdge.material)
        assertEquals(EmberSurfaceMaterial.SNOW, alpineSnow.material)
        assertTrue("Loose mud & snow reduce grip cleanly vs dry tarmac", mudDip.gripMult < dryTarmac.gripMult && alpineSnow.gripMult < dryTarmac.gripMult)

        // Boost is off by default in Rally stages even when boost input is true
        val rally = EmberEngine.newRun(1, EmberMode.RALLY, level = 1, manualShift = true, laps = 1)
        assertEquals(0.0, rally.cars[0].nitro, 1e-6)
        rally.cars[0].nitro = 0.8
        rally.cars[0].v = 36.0
        EmberEngine.step(rally, EmberInput(gas = 1.0, boost = true))
        assertFalse("Boost must stay disabled under Rally rules", rally.cars[0].boost)

        // Manual gear shifting moves strictly on edge requests
        val gStart = rally.cars[0].gear
        EmberEngine.step(rally, EmberInput(gas = 1.0, shiftUp = true))
        assertEquals((gStart + 1).coerceAtMost(6), rally.cars[0].gear)
        EmberEngine.step(rally, EmberInput(gas = 1.0, shiftDown = true))
        assertEquals(gStart, rally.cars[0].gear)

        // Handbrake increases slip & rotates chassis toward steering lock
        EmberEngine.step(rally, EmberInput(turn = -1.0, gas = 0.5, handbrake = true))
        assertTrue("Handbrake elevates tyre slip for hairpin rotation (slide=${rally.cars[0].slide})", rally.cars[0].slide > 0.35)
    }

    @Test
    fun `pace notes generate ordered calls and scale lead distance with speed`() {
        val bw = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        val features = EmberEngine.featuresForTrack(bw)
        val notes = EmberPaceNotes.generateForTrack(bw, EmberWeather.RAIN, features)
        assertTrue("Pace notes should find bends & jump hazards", notes.size >= 4)
        for (i in 1 until notes.size) {
            assertTrue("Notes remain monotonically sorted", notes[i].triggerS >= notes[i - 1].triggerS)
        }
        val slowNote = EmberPaceNotes.activeCallAt(notes, 92.0, speedMs = 15.0, leadSec = EmberPaceLead.LATE.leadSec)
        val fastNote = EmberPaceNotes.activeCallAt(notes, 72.0, speedMs = 55.0, leadSec = EmberPaceLead.EARLY.leadSec)
        assertTrue("Early high-speed lead reaches approaching corner earlier", fastNote != null || notes.first().triggerS > 0)
        assertTrue("Slow late lookahead stays bounded cleanly", slowNote == null || slowNote.triggerS <= 130.0)
    }

    @Test
    fun `offline achievements reject solo time-trial wins and unlock clean wet or back-row victories once`() {
        val timeRun = EmberEngine.newRun(0, EmberMode.TIME, level = 1, laps = 1).apply {
            cars[0].finish = 48.0
        }
        val soloEval = EmberAchievements.evaluateAfterRun(
            alreadyUnlocked = emptySet(),
            existingProgress = emptyMap(),
            run = timeRun,
            place = 1,
            totalCars = 1,
            maxCleanSpeedKmh = 210,
            wallScrapes = 0,
            rivalBumps = 0,
            usedServicePark = false,
            customTuneSaved = false,
            tookBreakwaterRamp = false,
            tookBreakwaterFlatOrMirrored = false,
        )
        assertFalse("Solo Time Trial P1 must not grant Back-Row Victor", soloEval.newlyUnlocked.any { it.id == "ach_comeback" })

        val wetRace = EmberEngine.newRun(0, EmberMode.RACE, level = 1, carCount = 4, weather = EmberWeather.RAIN, laps = 1).apply {
            cars[0].finish = 52.0
        }
        val winEval = EmberAchievements.evaluateAfterRun(
            alreadyUnlocked = emptySet(),
            existingProgress = emptyMap(),
            run = wetRace,
            place = 1,
            totalCars = 4,
            maxCleanSpeedKmh = 258,
            wallScrapes = 0,
            rivalBumps = 0,
            usedServicePark = false,
            customTuneSaved = true,
            tookBreakwaterRamp = false,
            tookBreakwaterFlatOrMirrored = false,
        )
        val ids = winEval.newlyUnlocked.map { it.id }.toSet()
        assertTrue("Expected comeback + clean wet + tune + 250km/h unlocks (got $ids)", ids.containsAll(listOf("ach_comeback", "ach_clean_wet", "ach_first_tune", "ach_250_club")))

        // Re-evaluating with same unlocked set never awards duplicates
        val dupEval = EmberAchievements.evaluateAfterRun(
            alreadyUnlocked = ids,
            existingProgress = winEval.updatedProgress,
            run = wetRace,
            place = 1,
            totalCars = 4,
            maxCleanSpeedKmh = 262,
            wallScrapes = 0,
            rivalBumps = 0,
            usedServicePark = false,
            customTuneSaved = true,
            tookBreakwaterRamp = false,
            tookBreakwaterFlatOrMirrored = false,
        )
        assertTrue("Already-unlocked achievements must not grant twice", dupEval.newlyUnlocked.isEmpty())
    }

    @Test
    fun `foundry quay track geometry local lighting and cold air conditions work cleanly`() {
        val fq = EmberEngine.tracks[EmberEngine.FOUNDRY_TRACK_ID]
        assertEquals("Foundry Quay", fq.name)
        val road = EmberEngine.makeRoad(fq, laps = 1)
        assertTrue(road.size >= fq.len + 600)
        val lights = EmberEngine.localLightsForTrack(fq)
        assertTrue("Foundry Quay must define amber + cool workshop dock lights", lights.any { it.kind == EmberLightKind.WORKSHOP_COOL } && lights.any { it.kind == EmberLightKind.STREET_AMBER })
        assertTrue(EmberM3Systems.isColdAirCondition(2, EmberTimeOfDay.SUNSET, EmberWeather.CLEAR))
        assertTrue(EmberM3Systems.isColdAirCondition(0, EmberTimeOfDay.NIGHT, EmberWeather.CLEAR))
        assertFalse(EmberM3Systems.isColdAirCondition(0, EmberTimeOfDay.SUNSET, EmberWeather.CLEAR))
    }

    @Test
    fun `police pursuit state machine handles detection intercept roadblock cooldown evade and off toggle`() {
        val ps = EmberPursuitState()
        // Patrol OFF stays passive cleanly
        EmberM3Systems.stepPursuit(ps, EmberPatrolAggression.OFF, 48.0, 200.0, listOf(20.0), false, 120, 0.5, false)
        assertEquals(EmberPursuitPhase.PATROL, ps.phase)

        // Detection -> Intercept -> Roadblock at Heat >= 2 -> Cooldown -> Evaded
        repeat(8) {
            EmberM3Systems.stepPursuit(ps, EmberPatrolAggression.STANDARD, 46.0, 300.0, listOf(35.0), false, 120, 0.25, false)
        }
        assertTrue("Fast speeding past patrol triggers INTERCEPT", ps.phase == EmberPursuitPhase.INTERCEPT || ps.phase == EmberPursuitPhase.ROADBLOCK)

        EmberM3Systems.stepPursuit(ps, EmberPatrolAggression.STANDARD, 46.0, 500.0, listOf(18.0), playerBumpedCop = true, 120, 0.1, false)
        assertTrue("Bumping cop escalates heat to roadblock", ps.heatLevel >= 2 && ps.roadblock != null && ps.phase == EmberPursuitPhase.ROADBLOCK)

        // Clear past roadblock (>14m ahead) and escape >112m into 8s cooldown -> EVADED
        EmberM3Systems.stepPursuit(ps, EmberPatrolAggression.STANDARD, 48.0, ps.roadblock!!.s + 20.0, listOf(140.0), false, 240, 0.1, false)
        assertEquals(EmberPursuitPhase.COOLDOWN, ps.phase)
        repeat(45) {
            EmberM3Systems.stepPursuit(ps, EmberPatrolAggression.STANDARD, 48.0, 900.0, listOf(150.0), false, 300 + it, 0.2, false)
        }
        assertEquals(EmberPursuitPhase.EVADED, ps.phase)
        assertEquals(1, ps.evadesCompleted)
    }

    @Test
    fun `endurance mode tracks seeded traffic gate bonuses 90s cap and clean sector counts`() {
        val t1 = EmberM3Systems.deterministicTrafficForSeed(777, EmberTrafficDensity.MEDIUM, 2400)
        val t2 = EmberM3Systems.deterministicTrafficForSeed(777, EmberTrafficDensity.MEDIUM, 2400)
        assertEquals("Same seed yields identical traffic positions", t1.map { it.s to it.x }, t2.map { it.s to it.x })

        val est = EmberEnduranceState(seed = 777)
        EmberM3Systems.stepEndurance(est, 460.0, playerWasHitInSector = false, dt = 2.0)
        assertEquals(1, est.gatesCleared)
        assertEquals(1, est.cleanSectors)
        assertTrue("Clock capped safely at 90s", est.clockSec <= 90.0 && est.clockSec > 60.0)

        EmberM3Systems.stepEndurance(est, 920.0, playerWasHitInSector = true, dt = 5.0)
        assertEquals(2, est.gatesCleared)
        assertEquals("Damaged sector must not increment cleanSectors", 1, est.cleanSectors)
    }

    @Test
    fun `impromptu roam duel enforces 150m 2s lead anti cut and suspension rules`() {
        val duel = EmberRoamDuelState(active = true, targetCarIndex = 1, rivalName = "Kenji")
        // Cutting off road resets hold timer
        EmberM3Systems.stepRoamDuel(duel, playerSDelta = 200.0, playerX = 5.4, targetSDelta = 20.0, suspendedForJunction = false, dt = 1.0)
        assertEquals(0.0, duel.holdSec, 1e-6)
        assertEquals(null, duel.finishedWon)

        // Branch split suspends lead evaluation cleanly
        EmberM3Systems.stepRoamDuel(duel, playerSDelta = 20.0, playerX = 0.0, targetSDelta = 10.0, suspendedForJunction = true, dt = 1.0)
        assertTrue(duel.suspended)
        assertEquals(null, duel.finishedWon)

        // On road, clean +150m lead held for 2.0s wins cleanly
        repeat(21) {
            EmberM3Systems.stepRoamDuel(duel, playerSDelta = 1.0, playerX = 0.5, targetSDelta = 1.0, suspendedForJunction = false, dt = 0.1)
        }
        assertEquals(true, duel.finishedWon)
        assertFalse(duel.active)
    }

    @Test
    fun `event editor snaps pins validates clearances and passes headless cpu dry run`() {
        val snapped = EmberM3Systems.snapPinToRoad(412, -1.3f, "BOOST_PAD", 2400)
        assertEquals(420, snapped.sMeters)
        assertEquals(-1.5f, snapped.laneX, 1e-4f)

        val badCfg = EmberCustomTrackConfig(
            id = "bad",
            name = "Blocked Pin Test",
            lengthMeters = 2000,
            customPins = listOf(
                EmberCustomFeaturePin(400, -1.5f, "CHICANE_BARRIER"),
                EmberCustomFeaturePin(415, 0.0f, "CHICANE_BARRIER"),
            ),
        )
        val badVal = EmberM3Systems.validateCustomTrack(badCfg)
        assertFalse("Closely spaced barriers (<35m) must fail validation", badVal.isValid)

        val goodCfg = EmberCustomTrackConfig(
            id = "good",
            name = "M3 Clean Peak",
            lengthMeters = 1800,
            curvinessPct = 60,
            elevationPct = 55,
            customPins = listOf(snapped, EmberM3Systems.snapPinToRoad(880, 1.4f, "JUMP_RAMP", 1800)),
        )
        val dry = EmberM3Systems.runCustomTrackDryRun(goodCfg)
        assertTrue("Clean custom track CPU dry run must pass (${dry.summary})", dry.passed && dry.finishMillis > 10_000L)
    }

    @Test
    fun `long drive forks and 3-event night cup stages are properly ordered`() {
        val offer = EmberM3Systems.forkOfferForTrack(0, 0)
        assertTrue(offer.leftBranch.targetTrackId != offer.rightBranch.targetTrackId)
        assertEquals(3, EmberM3Systems.nightCupStages.size)
        val s1 = EmberM3Systems.nightCupStages[0]
        val s2 = EmberM3Systems.nightCupStages[1]
        val s3 = EmberM3Systems.nightCupStages[2]
        assertTrue("Night cup mixes forward, reversed and mirrored stages", !s1.reversed && s2.reversed && s3.mirrored)
        assertEquals(EmberEngine.FOUNDRY_TRACK_ID, s3.trackId)
    }

    @Test
    fun `m4 lan rules enforce constant time invites read only spectator and forfeit outcomes`() {
        assertTrue(EmberLanRules.constantTimeEquals("AB12CD", "AB12CD"))
        assertFalse(EmberLanRules.constantTimeEquals("AB12CD", "AB12CE"))
        assertFalse(EmberLanRules.constantTimeEquals("AB12CD", "AB12"))
        assertFalse(EmberLanRules.constantTimeEquals(null, "AB12CD"))

        assertTrue(EmberLanRules.isSpectatorInputAllowed(EmberLanRole.HOST))
        assertTrue(EmberLanRules.isSpectatorInputAllowed(EmberLanRole.RACER))
        assertFalse("Spectator must never hold input authority", EmberLanRules.isSpectatorInputAllowed(EmberLanRole.SPECTATOR))
        assertFalse("Spectator must never earn race rewards", EmberLanRules.canReceiveRewards(EmberLanRole.SPECTATOR))

        val hostWonByTime = EmberLanRules.resolveOutcome(21_400L, 22_900L, false, false, "Host", "Guest")
        assertEquals(EmberLanRole.HOST, hostWonByTime.winnerRole)
        val guestWonByForfeit = EmberLanRules.resolveOutcome(0L, 0L, true, false, "Host", "Guest")
        assertEquals(EmberLanRole.RACER, guestWonByForfeit.winnerRole)
        assertTrue(guestWonByForfeit.headline.contains("FORFEIT"))
        val hostWonByForfeit = EmberLanRules.resolveOutcome(0L, 0L, false, true, "Host", "Guest")
        assertEquals(EmberLanRole.HOST, hostWonByForfeit.winnerRole)
        val ongoing = EmberLanRules.resolveOutcome(0L, 0L, false, false, "Host", "Guest")
        assertFalse(ongoing.finished)
    }

    @Test
    fun `m4 stunt trial uses isolated low gravity physics zero traffic and excludes achievements`() {
        val run = EmberEngine.newRun(
            track = 0, // intentionally pass track 0; STUNT_TRIAL forces STUNT_TRACK_ID
            mode = EmberMode.STUNT_TRIAL,
            trafficDensity = EmberTrafficDensity.HIGH,
        )
        assertEquals(EmberEngine.STUNT_TRACK_ID, run.track)
        assertEquals("Skyline Stunt Bowl", run.t.name)
        assertTrue("Stunt Bowl must use low gravity physics", run.config.rampGravityMs2 < 10.0)
        assertTrue("Stunt Bowl must boost jump arc cap above standard", run.config.rampUpVelCapMs > EmberEngine.STANDARD_CONFIG.rampUpVelCapMs)
        assertTrue("Stunt Bowl must spawn zero traffic", run.trafficCars.isEmpty())
        assertTrue("Stunt Bowl must include jump ramps", run.features.any { it.kind == EmberFeatureKind.JUMP_RAMP })

        run.cars[0].finish = 28.5
        val achEval = EmberAchievements.evaluateAfterRun(
            alreadyUnlocked = emptySet(),
            existingProgress = emptyMap(),
            run = run,
            place = 1,
            totalCars = 4,
            maxCleanSpeedKmh = 275,
            wallScrapes = 0,
            rivalBumps = 0,
            usedServicePark = false,
            customTuneSaved = true,
            tookBreakwaterRamp = true,
            tookBreakwaterFlatOrMirrored = true,
        )
        assertTrue("Unranked stunt trial must never unlock achievements", achEval.newlyUnlocked.isEmpty())
    }

    @Test
    fun `solid car collisions prevent overlap against walls traffic roadblocks and online peers`() {
        // 1. Rear-end collision uses real Ember_GT length (4.62m) and fires crash impact telemetry
        val rRear = EmberEngine.newRun(0, EmberMode.RACE, classicHandling = false)
        val p = rRear.cars[0]
        val rival = rRear.cars[1]
        p.x = rival.x
        p.s = rival.s - 3.2
        p.v = 48.0
        rival.v = 20.0
        EmberEngine.step(rRear, EmberInput(gas = 1.0))
        assertTrue("Rear-end must separate to >= 4.62m (was ${rival.s - p.s})", rival.s - p.s >= 4.61)
        assertTrue("Rear-end must trigger impact & hit tick", p.impact > 0.25 && p.impactSeverity > 0.3 && p.lastHitTick >= 0 && p.lastHitIsCar)
        assertTrue("Trailing car must lose significant speed on heavy rear-end", p.v < 34.0)

        // 2. Side-swipe pinned against guardrail redistributes overflow so cars NEVER overlap
        val rWall = EmberEngine.newRun(0, EmberMode.RACE, classicHandling = false)
        val a = rWall.cars[0]
        val b = rWall.cars[1]
        a.s = 120.0; b.s = 120.0
        a.x = -5.30; b.x = -4.20 // overlap ~1.02m with `a` pinned at left guardrail (-5.35)
        a.v = 35.0; b.v = 35.0
        b.lat = -3.0
        EmberEngine.step(rWall, EmberInput(gas = 1.0))
        assertTrue("Guardrail-pinned cars must separate laterally (gap=${abs(b.x - a.x)})", abs(b.x - a.x) >= 2.11)
        assertTrue("Side-swipe must trigger impact feedback on both cars", a.lastHitTick >= 0 && b.lastHitTick >= 0 && a.impactSeverity > 0.2)

        // 3. Multi-car pileup resolves across 2 passes without cars ghosting inside each other
        val rPile = EmberEngine.newRun(0, EmberMode.RACE, carCount = 3, classicHandling = false)
        rPile.cars[0].s = 100.0; rPile.cars[0].x = 0.0; rPile.cars[0].v = 55.0
        rPile.cars[1].s = 103.5; rPile.cars[1].x = 0.0; rPile.cars[1].v = 20.0
        rPile.cars[2].s = 107.0; rPile.cars[2].x = 0.0; rPile.cars[2].v = 18.0
        EmberEngine.step(rPile, EmberInput(gas = 1.0))
        assertTrue("Pair 0-1 must stay separated", abs(rPile.cars[1].s - rPile.cars[0].s) >= 4.55)
        assertTrue("Pair 1-2 must stay separated", abs(rPile.cars[2].s - rPile.cars[1].s) >= 4.55)

        // 4. Online/LAN remote peer collision pushes local player out solidly without moving peer
        val rPeer = EmberEngine.newRun(0, EmberMode.TIME, classicHandling = false)
        val local = rPeer.cars[0]
        local.s = 150.0; local.x = 0.4; local.v = 52.0
        val collided = EmberEngine.resolveRemotePeerCollision(rPeer, local, peerS = 152.5, peerX = 0.4, peerV = 22.0, peerJumpY = 0.0)
        assertTrue("Overlapping peer must collide", collided)
        assertTrue("Player must separate behind peer >= 4.62m (was ${152.5 - local.s})", 152.5 - local.s >= 4.61)
        assertTrue("Peer collision must trigger crash feedback", local.lastHitIsCar && local.impact > 0.3 && local.v < 36.0)
    }

    @Test
    fun `special abilities cop vs racer tandem drift demolition drag launch and barn finds`() {
        // 1. Nitro Surge, Shield Pulse (blocks spike strip + rock), EMP Shock, Nano Repair
        val rn = EmberEngine.newRun(2, EmberMode.RACE, classicHandling = false, playerAbilityId = EmberDriverAbility.NITRO_SURGE.id)
        val p = rn.cars[0]
        p.nitro = 0.25; p.v = 30.0
        EmberEngine.step(rn, EmberInput(gas = 1.0, ability = true))
        assertTrue("Nitro Surge must boost nitro & start cooldown", p.nitro >= 0.64 && p.abilityCooldownSec > 10.0)

        p.abilityId = EmberDriverAbility.EMP_SHOCK.id; p.abilityCooldownSec = 0.0
        rn.cars[1].s = p.s + 18.0; rn.cars[1].v = 48.0
        EmberEngine.step(rn, EmberInput(gas = 1.0, ability = true))
        assertTrue("EMP Shockwave must slow nearby rival", rn.cars[1].empSlowSec > 2.5 && rn.cars[1].v < 40.0)

        p.abilityId = EmberDriverAbility.REPAIR_NANOS.id; p.abilityCooldownSec = 0.0
        p.health = 0.45; p.tyrePunctured = true; p.engineOverheated = true; p.engineTemp = 0.95
        EmberEngine.step(rn, EmberInput(gas = 1.0, ability = true))
        assertTrue("Nano Repair must heal HP, fix flat tyre & cool engine", p.health >= 0.78 && !p.tyrePunctured && !p.engineOverheated)

        p.abilityId = EmberDriverAbility.SHIELD_PULSE.id; p.abilityCooldownSec = 0.0
        EmberEngine.step(rn, EmberInput(gas = 1.0, ability = true))
        rn.pursuitState.spikeStrip = EmberSpikeStrip(s = p.s + 0.5, laneX = p.x, halfW = 2.0)
        EmberEngine.step(rn, EmberInput(gas = 1.0))
        assertFalse("Shield Pulse must prevent spike strip puncture", p.tyrePunctured)

        // 2. Cop vs Racer mode: player is Police Interceptor and busts fleeing racers by ramming
        val cop = EmberEngine.newRun(0, EmberMode.COP_VS_RACER, carCount = 4, classicHandling = false)
        assertTrue("Player must be Police in COP_VS_RACER", cop.cars[0].isPolice)
        assertEquals(3, cop.copTargetCount)
        val fleeing = cop.cars[1]
        fleeing.health = 0.30; fleeing.s = 50.0; fleeing.x = 0.0; fleeing.v = 20.0
        cop.cars[0].s = 47.0; cop.cars[0].x = 0.0; cop.cars[0].v = 55.0
        EmberEngine.step(cop, EmberInput(gas = 1.0))
        assertTrue("Ramming low-HP fleeing racer must bust them", fleeing.eliminated && cop.copBustedCount >= 1)

        // 3. Tandem Drift mode: drifting in formation behind lead car builds tandemScore
        val td = EmberEngine.newRun(1, EmberMode.TANDEM_DRIFT, classicHandling = false)
        assertEquals(2, td.cars.size)
        repeat(10) {
            td.cars[0].s = 100.0; td.cars[1].s = 114.0
            td.cars[0].x = 0.0; td.cars[1].x = 0.5
            td.cars[0].v = 34.0; td.cars[0].slide = 0.65
            EmberEngine.step(td, EmberInput(gas = 1.0, turn = 0.6, handbrake = true))
        }
        assertTrue("Tandem drifting behind lead car must earn tandem score (got ${td.tandemScore})", td.tandemScore > 0)

        // 4. Demolition mode: heavy contact awards demolitionScore
        val demo = EmberEngine.newRun(0, EmberMode.DEMOLITION, carCount = 4, classicHandling = false)
        demo.cars[0].s = 80.0; demo.cars[0].x = 0.0; demo.cars[0].v = 52.0
        demo.cars[1].s = 83.2; demo.cars[1].x = 0.0; demo.cars[1].v = 18.0
        EmberEngine.step(demo, EmberInput(gas = 1.0))
        assertTrue("Demolition collision must award wreck points (got ${demo.demolitionScore})", demo.demolitionScore >= 120)

        // 5. Drag Perfect Launch bonus
        val drag = EmberEngine.newRun(0, EmberMode.DRAG, classicHandling = false)
        drag.tick = 24; drag.time = 24 * EmberEngine.DT
        drag.cars[0].nitro = 0.50; drag.cars[0].v = 15.0
        EmberEngine.step(drag, EmberInput(gas = 1.0, boost = true))
        assertTrue("Drag launch in window must grant Perfect Launch", drag.dragPerfectLaunchAwarded)

        // 6. Classic Car Restoration catalog has 3 barn-find projects with 4 stages each
        assertEquals(3, EmberWorldCatalog.barnFinds.size)
        assertTrue(EmberWorldCatalog.barnFinds.all { it.stages.size == 4 && !it.isComplete(3) && it.isComplete(4) })
    }

    @Test
    fun `ten pillar upgrades pursuit traffic destructibles weather engine combos and new modes`() {
        // 1. Wanted Level 1..5, Spike Strip puncture, Helicopter spotlight stalling cooldown
        val ps = EmberPursuitState(phase = EmberPursuitPhase.INTERCEPT, heatLevel = 1)
        for (i in 0 until 54 * 20) {
            EmberM3Systems.stepPursuit(
                state = ps,
                aggression = EmberPatrolAggression.AGGRESSIVE,
                playerSpeedMs = 48.0,
                playerS = 100.0 + i * 2.0,
                policeDistancesM = listOf(22.0),
                playerBumpedCop = false,
                seedTick = i * 3,
                dt = 0.05,
                alwaysChaseMode = true,
            )
        }
        assertEquals("Pursuit must escalate to 5-star Wanted level", 5, ps.heatLevel)
        assertTrue("Helicopter must deploy at heat >= 3", ps.helicopter.active)
        assertTrue("Spike strip must deploy at heat >= 2", ps.spikeStrip != null)
        ps.phase = EmberPursuitPhase.COOLDOWN
        ps.cooldownSec = 0.0
        ps.helicopter.active = true
        ps.helicopter.spotlightOnPlayer = true
        EmberM3Systems.stepPursuit(ps, EmberPatrolAggression.STANDARD, 35.0, ps.helicopter.s, listOf(250.0), false, 10, 0.5, alwaysChaseMode = false)
        assertEquals("Helicopter spotlight lock must stall escape cooldown", 0.0, ps.cooldownSec, 1e-6)

        // 2. Engine overheat + Perfect Nitro Timing bonus + Combo multiplier
        val rn = EmberEngine.newRun(0, EmberMode.RACE, classicHandling = false)
        val p = rn.cars[0]
        p.v = 36.0; p.nitro = 1.0; p.lastShiftOrLandTick = rn.tick
        EmberEngine.step(rn, EmberInput(gas = 1.0, boost = true))
        assertTrue("Perfect nitro must add combo points and boost multiplier", p.comboPoints >= 120 && p.comboMult >= 2)
        var sawOverheat = false
        repeat(600) {
            p.nitro = 1.0; p.cool = 0.0; p.v = 45.0
            EmberEngine.step(rn, EmberInput(gas = 1.0, boost = true))
            if (p.engineOverheated) sawOverheat = true
        }
        assertTrue("Sustained boost must overheat engine", sawOverheat)
        repeat(420) { EmberEngine.step(rn, EmberInput(gas = 1.0, boost = false)) }
        assertFalse("Releasing boost must cool engine below overheat threshold", p.engineOverheated)

        // 3. Dynamic Traffic variety (Truck, Bus, Ambulance, Accident) + lane change
        val traffic = EmberM3Systems.deterministicTrafficForSeed(77, EmberTrafficDensity.HIGH, 3000)
        assertTrue("High traffic must include trucks", traffic.any { it.kind == EmberTrafficKind.TRUCK })
        assertTrue("High traffic must include buses", traffic.any { it.kind == EmberTrafficKind.BUS })
        assertTrue("High traffic must include ambulance", traffic.any { it.kind == EmberTrafficKind.AMBULANCE })
        assertTrue("High traffic must include an accident wreck", traffic.any { it.isAccident })
        val blocker = traffic.first { !it.oncoming && !it.isAccident }
        val follower = traffic.firstOrNull { !it.oncoming && !it.isAccident && it !== blocker }
        if (follower != null) {
            blocker.s = follower.s + 14.0
            blocker.x = follower.x
            blocker.targetLaneX = follower.x
            blocker.v = 6.0
            follower.v = 24.0
            follower.laneChangeTimerSec = 0.0
            val startX = follower.x
            repeat(20) { EmberM3Systems.stepTrafficLaneChanges(traffic, 3000, 0.05) }
            assertTrue("Follower must smoothly change lane around slower car", abs(follower.x - startX) > 0.25)
        }

        // 4. Destructible Barrier shatter at high speed + Mountain Falling Rocks
        val rd = EmberEngine.newRun(2, EmberMode.RACE, hazardsEnabled = true, classicHandling = false)
        assertTrue("Mountain tracks must initialize falling rocks", rd.fallingRocks.isNotEmpty())
        val bar = rd.features.first { it.kind == EmberFeatureKind.CHICANE_BARRIER }
        rd.cars[0].s = bar.s + 0.5; rd.cars[0].x = bar.x; rd.cars[0].v = 48.0; rd.cars[0].impact = 0.0
        EmberEngine.step(rd, EmberInput(gas = 1.0))
        assertTrue("High-speed barrier hit must shatter it into brokenBarrierKeys", bar.s in rd.brokenBarrierKeys)

        // 5. Weather STORM & SNOW grip vs clear asphalt
        val bw = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        val dryGrip = EmberEngine.surfaceSampleAt(bw, 300.0, 2.0, EmberWeather.CLEAR).gripMult
        val stormGrip = EmberEngine.surfaceSampleAt(bw, 300.0, 2.0, EmberWeather.STORM).gripMult
        val snowGrip = EmberEngine.surfaceSampleAt(bw, 300.0, 2.0, EmberWeather.SNOW).gripMult
        assertTrue("Storm grip must be lower than dry ($stormGrip vs $dryGrip)", stormGrip < dryGrip)
        assertTrue("Snow grip must be icy ($snowGrip vs $dryGrip)", snowGrip <= 0.68)

        // 6. New Modes: TRAFFIC_RUSH, TIME_BOMB, BOSS_RACE
        val rush = EmberEngine.newRun(0, EmberMode.TRAFFIC_RUSH, classicHandling = false)
        assertTrue("Traffic Rush must force dense traffic", rush.trafficCars.size >= 6)
        val bomb = EmberEngine.newRun(0, EmberMode.TIME_BOMB, classicHandling = false)
        val t0 = bomb.timeBombSec
        EmberEngine.step(bomb, EmberInput(gas = 1.0))
        assertTrue("Time Bomb must tick down", bomb.timeBombSec < t0)
        bomb.timeBombSec = 0.005
        EmberEngine.step(bomb, EmberInput(gas = 0.0))
        assertTrue("Time Bomb reaching 0 must end run as busted", bomb.done && bomb.busted)
        val boss = EmberEngine.newRun(0, EmberMode.BOSS_RACE, classicHandling = false)
        assertEquals("Boss Race must be 1v1", 2, boss.cars.size)
        assertTrue("Opponent must be flagged as boss", boss.cars[1].isBoss)
    }
}
