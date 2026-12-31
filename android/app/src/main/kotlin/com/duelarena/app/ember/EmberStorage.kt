package com.duelarena.app.ember

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberGhostRecording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private val Context.emberDataStore by preferencesDataStore(name = "ember_pass_prefs")

data class EmberSettings(
    val autoThrottle: Boolean = true,
    val assist: Boolean = true,
    val farCamera: Boolean = false,
    val sound: Boolean = true,
    val reducedMotion: Boolean = false,
    val response: Int = 1, // 0 = Soft, 1 = Standard, 2 = Quick
    val mirroredControls: Boolean = false,
    val tiltEnabled: Boolean = false,
    val steerSensitivity: Float = 1.0f,
    val fps30Cap: Boolean = false,
    val raceCarCount: Int = 4,
    val bestTimesMs: List<Long> = listOf(0L, 0L, 0L),
)

class EmberStorage(private val context: Context) {
    private object Keys {
        val AUTO = booleanPreferencesKey("ember_auto")
        val ASSIST = booleanPreferencesKey("ember_assist")
        val FAR_CAM = booleanPreferencesKey("ember_far_cam")
        val SOUND = booleanPreferencesKey("ember_sound")
        val REDUCED = booleanPreferencesKey("ember_reduced")
        val RESPONSE = intPreferencesKey("ember_response")
        val MIRRORED = booleanPreferencesKey("ember_mirrored")
        val TILT = booleanPreferencesKey("ember_tilt")
        val SENSITIVITY = floatPreferencesKey("ember_sensitivity")
        val FPS30 = booleanPreferencesKey("ember_fps30")
        val CAR_COUNT = intPreferencesKey("ember_car_count")
        val PHYSICS_VER = intPreferencesKey("ember_physics_ver")
        val BEST_0 = longPreferencesKey("ember_best_0")
        val BEST_1 = longPreferencesKey("ember_best_1")
        val BEST_2 = longPreferencesKey("ember_best_2")
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val ghostDir = File(context.filesDir, "ember_ghosts")

    val settingsFlow: Flow<EmberSettings> = context.emberDataStore.data.map { p ->
        val storedVersion = p[Keys.PHYSICS_VER] ?: EmberEngine.PHYSICS_VERSION
        val sameVersion = storedVersion == EmberEngine.PHYSICS_VERSION
        EmberSettings(
            autoThrottle = p[Keys.AUTO] ?: true,
            assist = p[Keys.ASSIST] ?: true,
            farCamera = p[Keys.FAR_CAM] ?: false,
            sound = p[Keys.SOUND] ?: true,
            reducedMotion = p[Keys.REDUCED] ?: false,
            response = (p[Keys.RESPONSE] ?: 1).coerceIn(0, 2),
            mirroredControls = p[Keys.MIRRORED] ?: false,
            tiltEnabled = p[Keys.TILT] ?: false,
            steerSensitivity = (p[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.6f, 1.6f),
            fps30Cap = p[Keys.FPS30] ?: false,
            raceCarCount = (p[Keys.CAR_COUNT] ?: 4).coerceIn(2, 6),
            bestTimesMs = if (sameVersion) {
                listOf(
                    p[Keys.BEST_0] ?: 0L,
                    p[Keys.BEST_1] ?: 0L,
                    p[Keys.BEST_2] ?: 0L,
                )
            } else {
                listOf(0L, 0L, 0L)
            },
        )
    }

    suspend fun updateSettings(transform: (EmberSettings) -> EmberSettings) {
        context.emberDataStore.edit { p ->
            val current = EmberSettings(
                autoThrottle = p[Keys.AUTO] ?: true,
                assist = p[Keys.ASSIST] ?: true,
                farCamera = p[Keys.FAR_CAM] ?: false,
                sound = p[Keys.SOUND] ?: true,
                reducedMotion = p[Keys.REDUCED] ?: false,
                response = (p[Keys.RESPONSE] ?: 1).coerceIn(0, 2),
                mirroredControls = p[Keys.MIRRORED] ?: false,
                tiltEnabled = p[Keys.TILT] ?: false,
                steerSensitivity = (p[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.6f, 1.6f),
                fps30Cap = p[Keys.FPS30] ?: false,
                raceCarCount = (p[Keys.CAR_COUNT] ?: 4).coerceIn(2, 6),
            )
            val next = transform(current)
            p[Keys.AUTO] = next.autoThrottle
            p[Keys.ASSIST] = next.assist
            p[Keys.FAR_CAM] = next.farCamera
            p[Keys.SOUND] = next.sound
            p[Keys.REDUCED] = next.reducedMotion
            p[Keys.RESPONSE] = next.response.coerceIn(0, 2)
            p[Keys.MIRRORED] = next.mirroredControls
            p[Keys.TILT] = next.tiltEnabled
            p[Keys.SENSITIVITY] = next.steerSensitivity.coerceIn(0.6f, 1.6f)
            p[Keys.FPS30] = next.fps30Cap
            p[Keys.CAR_COUNT] = next.raceCarCount.coerceIn(2, 6)
        }
    }

    suspend fun recordBestTimeAndGhost(track: Int, finishMillis: Long, ghost: EmberGhostRecording?) {
        if (track !in 0..2 || finishMillis <= 0L) return
        context.emberDataStore.edit { p ->
            val ver = p[Keys.PHYSICS_VER] ?: EmberEngine.PHYSICS_VERSION
            if (ver != EmberEngine.PHYSICS_VERSION) {
                p[Keys.BEST_0] = 0L
                p[Keys.BEST_1] = 0L
                p[Keys.BEST_2] = 0L
                p[Keys.PHYSICS_VER] = EmberEngine.PHYSICS_VERSION
            } else {
                p[Keys.PHYSICS_VER] = EmberEngine.PHYSICS_VERSION
            }
            val key = when (track) {
                0 -> Keys.BEST_0
                1 -> Keys.BEST_1
                else -> Keys.BEST_2
            }
            val existing = p[key] ?: 0L
            if (existing == 0L || finishMillis < existing) {
                p[key] = finishMillis
            }
        }
        if (ghost != null && ghost.physicsVersion == EmberEngine.PHYSICS_VERSION && ghost.track == track) {
            withContext(Dispatchers.IO) {
                runCatching {
                    ghostDir.mkdirs()
                    val file = File(ghostDir, "track_${track}_v${EmberEngine.PHYSICS_VERSION}.json")
                    file.writeText(json.encodeToString(ghost))
                }
            }
        }
    }

    suspend fun loadPersonalGhost(track: Int): EmberGhostRecording? = withContext(Dispatchers.IO) {
        if (track !in 0..2) return@withContext null
        val file = File(ghostDir, "track_${track}_v${EmberEngine.PHYSICS_VERSION}.json")
        if (!file.exists()) return@withContext null
        runCatching {
            val decoded = json.decodeFromString<EmberGhostRecording>(file.readText())
            if (decoded.physicsVersion == EmberEngine.PHYSICS_VERSION && decoded.track == track) decoded else null
        }.getOrNull()
    }
}
