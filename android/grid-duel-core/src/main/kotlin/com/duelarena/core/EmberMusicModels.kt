package com.duelarena.core

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Adaptive racing soundtrack intensity states driven directly by telemetry.
 */
enum class EmberMusicState(val label: String) {
    IDLE("IDLE"),
    COUNTDOWN("COUNTDOWN"),
    ACCELERATION("ACCELERATION"),
    DRIFTING("DRIFTING"),
    NITRO("NITRO"),
    FINAL_STRETCH("FINAL STRETCH"),
    VICTORY("VICTORY"),
}

/**
 * Loop/progression mode for the local soundtrack queue.
 */
enum class EmberRepeatMode(val label: String) {
    ALL("REPEAT ALL"),
    ONE("REPEAT ONE"),
    OFF("REPEAT OFF");

    fun next(): EmberRepeatMode = when (this) {
        ALL -> ONE
        ONE -> OFF
        OFF -> ALL
    }

    companion object {
        fun fromName(name: String?): EmberRepeatMode =
            entries.firstOrNull { it.name == name } ?: ALL
    }
}

@Serializable
data class EmberLocalTrack(
    val uri: String,
    val title: String,
)

/**
 * Independent stereo/channel volume mix (all normalized 0f..1f).
 */
data class EmberAudioMix(
    val musicVolume: Float = 0.72f,
    val engineVolume: Float = 0.85f,
    val tyreVolume: Float = 0.80f,
    val collisionVolume: Float = 0.85f,
    val environmentVolume: Float = 0.75f,
) {
    fun clamped(): EmberAudioMix = EmberAudioMix(
        musicVolume = musicVolume.coerceIn(0f, 1f),
        engineVolume = engineVolume.coerceIn(0f, 1f),
        tyreVolume = tyreVolume.coerceIn(0f, 1f),
        collisionVolume = collisionVolume.coerceIn(0f, 1f),
        environmentVolume = environmentVolume.coerceIn(0f, 1f),
    )
}

/**
 * Snapshot of target dynamic music parameters calculated off the physics loop.
 */
data class EmberMusicTelemetry(
    val state: EmberMusicState = EmberMusicState.IDLE,
    val tempoBpm: Float = 122f,
    val intensityGain: Float = 0.65f,
    val harmonicDrive: Float = 0.25f,
    val isFinalStretch: Boolean = false,
)

/**
 * Pure state-to-music director + constant-power crossfade curves.
 */
object EmberMusicDirector {
    fun resolve(
        isRacingPhase: Boolean,
        isCountingDown: Boolean,
        isFinished: Boolean,
        place: Int,
        speedMs: Double,
        referenceTopMs: Double,
        boostActive: Boolean,
        driftIntensity: Double,
        progressFrac: Double,
    ): EmberMusicTelemetry {
        val topMs = referenceTopMs.coerceAtLeast(35.0)
        val speedNorm = (speedMs / topMs).coerceIn(0.0, 1.35).toFloat()
        val finalStretch = isRacingPhase && !isCountingDown && !isFinished && progressFrac >= 0.75

        val state = when {
            isFinished -> if (place <= 1 || progressFrac >= 0.99) EmberMusicState.VICTORY else EmberMusicState.IDLE
            !isRacingPhase -> EmberMusicState.IDLE
            isCountingDown -> EmberMusicState.COUNTDOWN
            boostActive -> EmberMusicState.NITRO
            driftIntensity >= 0.28 -> EmberMusicState.DRIFTING
            finalStretch -> EmberMusicState.FINAL_STRETCH
            speedMs > 2.0 -> EmberMusicState.ACCELERATION
            else -> EmberMusicState.IDLE
        }

        val finalBoostBpm = if (finalStretch && state != EmberMusicState.VICTORY) 10f else 0f
        val tempoBpm = when (state) {
            EmberMusicState.IDLE -> 114f
            EmberMusicState.COUNTDOWN -> 124f
            EmberMusicState.ACCELERATION -> 128f + speedNorm.coerceIn(0f, 1f) * 16f + finalBoostBpm
            EmberMusicState.DRIFTING -> 144f + finalBoostBpm
            EmberMusicState.NITRO -> 154f + finalBoostBpm
            EmberMusicState.FINAL_STRETCH -> 158f
            EmberMusicState.VICTORY -> 132f
        }

        val intensityGain = when (state) {
            EmberMusicState.IDLE -> 0.54f
            EmberMusicState.COUNTDOWN -> 0.74f
            EmberMusicState.ACCELERATION -> 0.78f + speedNorm.coerceIn(0f, 1f) * 0.16f + (if (finalStretch) 0.05f else 0f)
            EmberMusicState.DRIFTING -> 0.92f
            EmberMusicState.NITRO -> 1.00f
            EmberMusicState.FINAL_STRETCH -> 0.98f
            EmberMusicState.VICTORY -> 0.96f
        }.coerceIn(0f, 1f)

        val harmonicDrive = when (state) {
            EmberMusicState.IDLE -> 0.18f
            EmberMusicState.COUNTDOWN -> 0.48f
            EmberMusicState.ACCELERATION -> (0.30f + speedNorm * 0.52f).coerceIn(0.25f, 0.92f)
            EmberMusicState.DRIFTING -> 0.85f
            EmberMusicState.NITRO -> 1.00f
            EmberMusicState.FINAL_STRETCH -> 0.94f
            EmberMusicState.VICTORY -> 0.72f
        }

        return EmberMusicTelemetry(
            state = state,
            tempoBpm = tempoBpm,
            intensityGain = intensityGain,
            harmonicDrive = harmonicDrive,
            isFinalStretch = finalStretch,
        )
    }

    /**
     * Equal-power cosine/sine crossfade gain pair (outgoing, incoming) for normalized progress t in 0..1.
     */
    fun crossfadeGains(t: Float): Pair<Float, Float> {
        val c = t.coerceIn(0f, 1f).toDouble()
        val angle = c * (PI * 0.5)
        return cos(angle).toFloat() to sin(angle).toFloat()
    }
}

/**
 * Deterministic playlist manager supporting Shuffle without immediate repeats,
 * Repeat (ALL/ONE/OFF), Next, Previous navigation stack, and safe edits.
 */
class EmberPlaylistQueue(
    private val rng: Random = Random.Default,
) {
    private val items = mutableListOf<EmberLocalTrack>()
    private val backStack = mutableListOf<Int>()
    private val shufflePlayed = mutableSetOf<Int>()

    var currentIndex: Int = -1
        private set
    var shuffle: Boolean = false
        private set
    var repeatMode: EmberRepeatMode = EmberRepeatMode.ALL
        private set
    var stoppedAtEnd: Boolean = false
        private set

    val tracks: List<EmberLocalTrack> get() = items.toList()
    val currentTrack: EmberLocalTrack? get() = items.getOrNull(currentIndex)
    val isEmpty: Boolean get() = items.isEmpty()

    fun restore(
        list: List<EmberLocalTrack>,
        selectedIndex: Int,
        shuffleEnabled: Boolean,
        repeat: EmberRepeatMode,
    ) {
        items.clear()
        list.distinctBy { it.uri }.forEach { items.add(it) }
        backStack.clear()
        shufflePlayed.clear()
        shuffle = shuffleEnabled
        repeatMode = repeat
        stoppedAtEnd = false
        currentIndex = if (items.isEmpty()) -1 else selectedIndex.coerceIn(0, items.lastIndex)
        if (currentIndex >= 0 && shuffle) shufflePlayed.add(currentIndex)
    }

    fun addTracks(incoming: List<EmberLocalTrack>): Int {
        val prevUri = currentTrack?.uri
        val existing = items.mapTo(HashSet()) { it.uri }
        var added = 0
        for (t in incoming) {
            if (t.uri.isNotBlank() && existing.add(t.uri)) {
                items.add(t)
                added++
            }
        }
        if (items.isNotEmpty()) {
            currentIndex = if (prevUri != null) {
                items.indexOfFirst { it.uri == prevUri }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            if (shuffle) shufflePlayed.add(currentIndex)
            stoppedAtEnd = false
        }
        return added
    }

    fun removeTrack(uri: String) {
        val curUri = currentTrack?.uri
        val removedIdx = items.indexOfFirst { it.uri == uri }
        if (removedIdx < 0) return
        items.removeAt(removedIdx)
        backStack.clear()
        shufflePlayed.clear()
        if (items.isEmpty()) {
            currentIndex = -1
            stoppedAtEnd = false
            return
        }
        currentIndex = if (curUri != null && curUri != uri) {
            items.indexOfFirst { it.uri == curUri }.coerceAtLeast(0)
        } else {
            removedIdx.coerceIn(0, items.lastIndex)
        }
        if (shuffle) shufflePlayed.add(currentIndex)
    }

    fun clear() {
        items.clear()
        backStack.clear()
        shufflePlayed.clear()
        currentIndex = -1
        stoppedAtEnd = false
    }

    fun selectIndex(index: Int): EmberLocalTrack? {
        if (items.isEmpty()) return null
        val target = index.coerceIn(0, items.lastIndex)
        if (currentIndex >= 0 && target != currentIndex) pushBack(currentIndex)
        currentIndex = target
        if (shuffle) shufflePlayed.add(currentIndex)
        stoppedAtEnd = false
        return currentTrack
    }

    fun setShuffle(enabled: Boolean) {
        shuffle = enabled
        shufflePlayed.clear()
        if (currentIndex in items.indices) shufflePlayed.add(currentIndex)
    }

    fun toggleShuffle(): Boolean {
        setShuffle(!shuffle)
        return shuffle
    }

    fun setRepeatMode(mode: EmberRepeatMode) {
        repeatMode = mode
        if (mode != EmberRepeatMode.OFF) stoppedAtEnd = false
    }

    fun cycleRepeatMode(): EmberRepeatMode {
        setRepeatMode(repeatMode.next())
        return repeatMode
    }

    fun next(autoAdvance: Boolean = false): EmberLocalTrack? {
        if (items.isEmpty()) return null
        stoppedAtEnd = false

        if (autoAdvance && repeatMode == EmberRepeatMode.ONE) {
            return currentTrack
        }

        if (items.size == 1) {
            if (autoAdvance && repeatMode == EmberRepeatMode.OFF) {
                stoppedAtEnd = true
                return null
            }
            return currentTrack
        }

        if (shuffle) {
            var remaining = items.indices.filter { it !in shufflePlayed }
            if (remaining.isEmpty()) {
                if (autoAdvance && repeatMode == EmberRepeatMode.OFF) {
                    stoppedAtEnd = true
                    return null
                }
                shufflePlayed.clear()
                remaining = items.indices.filter { it != currentIndex }
            }
            val chosen = remaining[rng.nextInt(remaining.size)]
            if (currentIndex >= 0) pushBack(currentIndex)
            currentIndex = chosen
            shufflePlayed.add(chosen)
            return currentTrack
        }

        val candidate = currentIndex + 1
        if (candidate >= items.size) {
            if (autoAdvance && repeatMode == EmberRepeatMode.OFF) {
                stoppedAtEnd = true
                return null
            }
            if (currentIndex >= 0) pushBack(currentIndex)
            currentIndex = 0
        } else {
            if (currentIndex >= 0) pushBack(currentIndex)
            currentIndex = candidate
        }
        return currentTrack
    }

    fun previous(): EmberLocalTrack? {
        if (items.isEmpty()) return null
        stoppedAtEnd = false
        if (backStack.isNotEmpty()) {
            val prev = backStack.removeAt(backStack.lastIndex).coerceIn(0, items.lastIndex)
            currentIndex = prev
            if (shuffle) shufflePlayed.add(prev)
            return currentTrack
        }
        currentIndex = if (currentIndex <= 0) items.lastIndex else currentIndex - 1
        if (shuffle) shufflePlayed.add(currentIndex)
        return currentTrack
    }

    private fun pushBack(idx: Int) {
        if (backStack.lastOrNull() == idx) return
        backStack.add(idx)
        if (backStack.size > 32) backStack.removeAt(0)
    }
}
