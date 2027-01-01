package com.duelarena.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EmberMusicModelsTest {

    @Test
    fun directorResolvesAllRacingEventsAndCrossfadePowerIsConstant() {
        val idle = EmberMusicDirector.resolve(
            isRacingPhase = false, isCountingDown = false, isFinished = false,
            place = 1, speedMs = 0.0, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.0, progressFrac = 0.0,
        )
        assertEquals(EmberMusicState.IDLE, idle.state)

        val countdown = EmberMusicDirector.resolve(
            isRacingPhase = true, isCountingDown = true, isFinished = false,
            place = 4, speedMs = 31.9, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.0, progressFrac = 0.0,
        )
        assertEquals(EmberMusicState.COUNTDOWN, countdown.state)

        val slowAccel = EmberMusicDirector.resolve(
            isRacingPhase = true, isCountingDown = false, isFinished = false,
            place = 3, speedMs = 15.0, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.05, progressFrac = 0.15,
        )
        val fastAccel = EmberMusicDirector.resolve(
            isRacingPhase = true, isCountingDown = false, isFinished = false,
            place = 2, speedMs = 54.0, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.05, progressFrac = 0.40,
        )
        assertEquals(EmberMusicState.ACCELERATION, slowAccel.state)
        assertEquals(EmberMusicState.ACCELERATION, fastAccel.state)
        assertTrue("Faster acceleration increases tempo & drive", fastAccel.tempoBpm > slowAccel.tempoBpm && fastAccel.harmonicDrive > slowAccel.harmonicDrive)

        val drifting = EmberMusicDirector.resolve(
            isRacingPhase = true, isCountingDown = false, isFinished = false,
            place = 2, speedMs = 45.0, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.42, progressFrac = 0.50,
        )
        assertEquals(EmberMusicState.DRIFTING, drifting.state)

        val nitro = EmberMusicDirector.resolve(
            isRacingPhase = true, isCountingDown = false, isFinished = false,
            place = 1, speedMs = 74.0, referenceTopMs = 60.0, boostActive = true,
            driftIntensity = 0.35, progressFrac = 0.60,
        )
        assertEquals(EmberMusicState.NITRO, nitro.state)
        assertEquals(1.0f, nitro.intensityGain, 1e-4f)

        val finalStretch = EmberMusicDirector.resolve(
            isRacingPhase = true, isCountingDown = false, isFinished = false,
            place = 2, speedMs = 55.0, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.0, progressFrac = 0.82,
        )
        assertEquals(EmberMusicState.FINAL_STRETCH, finalStretch.state)
        assertTrue(finalStretch.isFinalStretch)
        assertTrue(finalStretch.tempoBpm >= 155f)

        val victory = EmberMusicDirector.resolve(
            isRacingPhase = false, isCountingDown = false, isFinished = true,
            place = 1, speedMs = 68.0, referenceTopMs = 60.0, boostActive = false,
            driftIntensity = 0.0, progressFrac = 1.0,
        )
        assertEquals(EmberMusicState.VICTORY, victory.state)

        val (gOut0, gIn0) = EmberMusicDirector.crossfadeGains(0f)
        assertEquals(1f, gOut0, 1e-5f)
        assertEquals(0f, gIn0, 1e-5f)
        val (gOutMid, gInMid) = EmberMusicDirector.crossfadeGains(0.5f)
        assertEquals(1f, gOutMid * gOutMid + gInMid * gInMid, 1e-5f)
        val (gOut1, gIn1) = EmberMusicDirector.crossfadeGains(1f)
        assertEquals(0f, gOut1, 1e-5f)
        assertEquals(1f, gIn1, 1e-5f)
    }

    @Test
    fun playlistQueueSupportsShuffleWithoutImmediateRepeatsRepeatModesAndPreviousHistory() {
        val t1 = EmberLocalTrack("content://tracks/1", "Track One")
        val t2 = EmberLocalTrack("content://tracks/2", "Track Two")
        val t3 = EmberLocalTrack("content://tracks/3", "Track Three")
        val t4 = EmberLocalTrack("content://tracks/4", "Track Four")

        val queue = EmberPlaylistQueue(Random(42))
        assertEquals(4, queue.addTracks(listOf(t1, t2, t3, t4, t1))) // deduplicates t1
        assertEquals(4, queue.tracks.size)
        assertEquals(t1, queue.currentTrack)

        // Sequential ALL wraps cleanly & Previous reverses order
        assertEquals(t2, queue.next())
        assertEquals(t3, queue.next())
        assertEquals(t4, queue.next())
        assertEquals(t1, queue.next(autoAdvance = true))
        assertEquals(t4, queue.previous())

        // REPEAT ONE repeats same track only on autoAdvance, manual next skips forward
        queue.setRepeatMode(EmberRepeatMode.ONE)
        assertEquals(t4, queue.next(autoAdvance = true))
        assertEquals(t1, queue.next(autoAdvance = false))

        // REPEAT OFF stops at end of queue on autoAdvance
        queue.selectIndex(3)
        queue.setRepeatMode(EmberRepeatMode.OFF)
        assertNull(queue.next(autoAdvance = true))
        assertTrue(queue.stoppedAtEnd)

        // Shuffle visits all remaining tracks without repeating before cycle wraps
        queue.setRepeatMode(EmberRepeatMode.ALL)
        queue.selectIndex(0)
        queue.setShuffle(true)
        val seenCycle = mutableListOf(queue.currentTrack!!)
        repeat(3) {
            val nxt = queue.next(autoAdvance = true)
            assertNotNull(nxt)
            seenCycle.add(nxt!!)
        }
        assertEquals(4, seenCycle.distinct().size)

        // Crossing into new shuffle cycle avoids immediate self-repeat
        val cycle2First = queue.next(autoAdvance = true)
        assertNotNull(cycle2First)
        assertTrue("Cycle boundary must not immediately repeat last track", cycle2First != seenCycle.last())

        // Previous steps cleanly back through shuffle history
        assertEquals(seenCycle.last(), queue.previous())

        // Remove & restore safely maintain valid cursor
        queue.removeTrack(t2.uri)
        assertEquals(3, queue.tracks.size)
        assertFalse(queue.isEmpty)
        queue.clear()
        assertTrue(queue.isEmpty)
        assertNull(queue.next())
    }

    @Test
    fun audioMixClampsIndependentStemsAndPersistsBounds() {
        val raw = EmberAudioMix(
            musicVolume = 1.4f,
            engineVolume = -0.2f,
            tyreVolume = 0.63f,
            collisionVolume = 2.0f,
            environmentVolume = 0.0f,
        )
        val c = raw.clamped()
        assertEquals(1f, c.musicVolume, 1e-6f)
        assertEquals(0f, c.engineVolume, 1e-6f)
        assertEquals(0.63f, c.tyreVolume, 1e-6f)
        assertEquals(1f, c.collisionVolume, 1e-6f)
        assertEquals(0f, c.environmentVolume, 1e-6f)
    }
}
