package com.duelarena.app.ember

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duelarena.core.EmberCarWearRecord
import com.duelarena.core.EmberCustomTrackConfig
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberGhostRecording
import com.duelarena.core.EmberRivalRecord
import com.duelarena.core.EmberTotdAttemptRecord
import com.duelarena.core.EmberTuningConfig
import com.duelarena.core.EmberUpgradeLevels
import com.duelarena.core.EmberWorldCatalog
import com.duelarena.core.LiveryDto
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
    val cameraMode: String = "CLOSE", // CLOSE, FAR, HOOD, BUMPER
    val sound: Boolean = true,
    val musicEnabled: Boolean = true,
    val commentatorEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val response: Int = 1, // 0 = Soft, 1 = Standard, 2 = Quick
    val mirroredControls: Boolean = false,
    val controlPreset: String = "CLASSIC", // CLASSIC, MIRRORED, THUMB_AUTO, TILT_PRO
    val tiltEnabled: Boolean = false,
    val steerSensitivity: Float = 1.0f,
    val fps30Cap: Boolean = false,
    val raceCarCount: Int = 4,
    val selectedCarId: String = "gt_ember",
    val unlockedCarIds: Set<String> = EmberWorldCatalog.starterUnlockedCars,
    val paintIndex: Int = 0,
    val decalId: String = "none",
    val wheelId: String = "stock",
    val bodyKitId: String = "stock",
    val outfitId: String = "ember",
    val numberPlate: String = "DL-01-GT",
    val tuning: EmberTuningConfig = EmberTuningConfig(),
    val weather: String = "CLEAR",
    val timeOfDay: String = "SUNSET",
    val simWearEnabled: Boolean = false,
    val colorBlindMode: String = "OFF",
    val xp: Int = 0,
    val credits: Int = 800,
    val completedEventIds: Set<String> = emptySet(),
    val completedChallengeIds: Set<String> = emptySet(),
    val clubName: String = "",
    val customTracks: List<EmberCustomTrackConfig> = listOf(EmberCustomTrackConfig()),
    val selectedCustomTrackId: String = "",
    val reversedTrack: Boolean = false,
    val mirroredTrack: Boolean = false,
    val hiredMechanicIds: Set<String> = emptySet(),
    val activeSponsorId: String = "",
    val upgrades: EmberUpgradeLevels = EmberUpgradeLevels(),
    val carWear: Map<String, EmberCarWearRecord> = emptyMap(),
    val rivals: Map<String, EmberRivalRecord> = emptyMap(),
    val totdRecord: EmberTotdAttemptRecord = EmberTotdAttemptRecord(""),
    val publishedLiveries: List<LiveryDto> = emptyList(),
    val variantBestTimesMs: Map<String, Long> = emptyMap(),
    val bestTimesMs: List<Long> = List(EmberEngine.tracks.size) { 0L },
)

class EmberStorage(private val context: Context) {
    private object Keys {
        val AUTO = booleanPreferencesKey("ember_auto")
        val ASSIST = booleanPreferencesKey("ember_assist")
        val FAR_CAM = booleanPreferencesKey("ember_far_cam")
        val CAMERA_MODE = stringPreferencesKey("ember_camera_mode")
        val SOUND = booleanPreferencesKey("ember_sound")
        val MUSIC = booleanPreferencesKey("ember_music")
        val COMMENTATOR = booleanPreferencesKey("ember_commentator")
        val REDUCED = booleanPreferencesKey("ember_reduced")
        val RESPONSE = intPreferencesKey("ember_response")
        val MIRRORED = booleanPreferencesKey("ember_mirrored")
        val CONTROL_PRESET = stringPreferencesKey("ember_control_preset")
        val TILT = booleanPreferencesKey("ember_tilt")
        val SENSITIVITY = floatPreferencesKey("ember_sensitivity")
        val FPS30 = booleanPreferencesKey("ember_fps30")
        val CAR_COUNT = intPreferencesKey("ember_car_count")
        val CAR_ID = stringPreferencesKey("ember_car_id")
        val UNLOCKED_CARS = stringSetPreferencesKey("ember_unlocked_cars")
        val PAINT_IDX = intPreferencesKey("ember_paint_idx")
        val DECAL_ID = stringPreferencesKey("ember_decal_id")
        val WHEEL_ID = stringPreferencesKey("ember_wheel_id")
        val BODY_KIT_ID = stringPreferencesKey("ember_body_kit_id")
        val OUTFIT_ID = stringPreferencesKey("ember_outfit_id")
        val PLATE = stringPreferencesKey("ember_number_plate")
        val TUNE_GEAR = intPreferencesKey("ember_tune_gear")
        val TUNE_SUSP = intPreferencesKey("ember_tune_susp")
        val TUNE_NITRO = intPreferencesKey("ember_tune_nitro")
        val WEATHER = stringPreferencesKey("ember_weather")
        val TIME_OF_DAY = stringPreferencesKey("ember_time_of_day")
        val SIM_WEAR = booleanPreferencesKey("ember_sim_wear")
        val COLOR_BLIND = stringPreferencesKey("ember_color_blind")
        val XP = intPreferencesKey("ember_xp")
        val CREDITS = intPreferencesKey("ember_credits")
        val COMPLETED_EVENTS = stringSetPreferencesKey("ember_completed_events")
        val COMPLETED_CHALLENGES = stringSetPreferencesKey("ember_completed_challenges")
        val CLUB_NAME = stringPreferencesKey("ember_club_name")
        val CUSTOM_TRACKS_JSON = stringPreferencesKey("ember_custom_tracks_json")
        val SELECTED_CUSTOM_TRACK = stringPreferencesKey("ember_selected_custom_track")
        val REV_TRACK = booleanPreferencesKey("ember_rev_track")
        val MIR_TRACK = booleanPreferencesKey("ember_mir_track")
        val HIRED_MECHS = stringSetPreferencesKey("ember_hired_mechs")
        val ACTIVE_SPONSOR = stringPreferencesKey("ember_active_sponsor")
        val UPGRADES_JSON = stringPreferencesKey("ember_upgrades_json")
        val CAR_WEAR_JSON = stringPreferencesKey("ember_car_wear_json")
        val RIVALS_JSON = stringPreferencesKey("ember_rivals_json")
        val TOTD_JSON = stringPreferencesKey("ember_totd_json")
        val PUBLISHED_LIVERIES_JSON = stringPreferencesKey("ember_published_liveries_json")
        val VARIANT_BESTS_JSON = stringPreferencesKey("ember_variant_bests_json")
        val PHYSICS_VER = intPreferencesKey("ember_physics_ver")
        val BEST_0 = longPreferencesKey("ember_best_0")
        val BEST_1 = longPreferencesKey("ember_best_1")
        val BEST_2 = longPreferencesKey("ember_best_2")
        val BEST_3 = longPreferencesKey("ember_best_3")
        val BEST_4 = longPreferencesKey("ember_best_4")
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ghostDir = File(context.filesDir, "ember_ghosts")

    val settingsFlow: Flow<EmberSettings> = context.emberDataStore.data.map { p ->
        val storedVersion = p[Keys.PHYSICS_VER] ?: EmberEngine.PHYSICS_VERSION
        val sameVersion = storedVersion == EmberEngine.PHYSICS_VERSION
        val unlocked = (p[Keys.UNLOCKED_CARS] ?: emptySet()) + EmberWorldCatalog.starterUnlockedCars
        val customList = p[Keys.CUSTOM_TRACKS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<EmberCustomTrackConfig>>(raw) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: listOf(EmberCustomTrackConfig())
        val upgrades = p[Keys.UPGRADES_JSON]?.let { raw ->
            runCatching { json.decodeFromString<EmberUpgradeLevels>(raw).clamped() }.getOrNull()
        } ?: EmberUpgradeLevels()
        val carWear = p[Keys.CAR_WEAR_JSON]?.let { raw ->
            runCatching { json.decodeFromString<Map<String, EmberCarWearRecord>>(raw) }.getOrNull()
        } ?: emptyMap()
        val rivals = p[Keys.RIVALS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<Map<String, EmberRivalRecord>>(raw) }.getOrNull()
        } ?: emptyMap()
        val totdRecord = p[Keys.TOTD_JSON]?.let { raw ->
            runCatching { json.decodeFromString<EmberTotdAttemptRecord>(raw) }.getOrNull()
        } ?: EmberTotdAttemptRecord("")
        val publishedLiveries = p[Keys.PUBLISHED_LIVERIES_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<LiveryDto>>(raw) }.getOrNull()
        } ?: emptyList()
        val variantBests = p[Keys.VARIANT_BESTS_JSON]?.let { raw ->
            runCatching { json.decodeFromString<Map<String, Long>>(raw) }.getOrNull()
        } ?: emptyMap()

        EmberSettings(
            autoThrottle = p[Keys.AUTO] ?: true,
            assist = p[Keys.ASSIST] ?: true,
            farCamera = p[Keys.FAR_CAM] ?: false,
            cameraMode = p[Keys.CAMERA_MODE] ?: if (p[Keys.FAR_CAM] == true) "FAR" else "CLOSE",
            sound = p[Keys.SOUND] ?: true,
            musicEnabled = p[Keys.MUSIC] ?: true,
            commentatorEnabled = p[Keys.COMMENTATOR] ?: true,
            reducedMotion = p[Keys.REDUCED] ?: false,
            response = (p[Keys.RESPONSE] ?: 1).coerceIn(0, 2),
            mirroredControls = p[Keys.MIRRORED] ?: false,
            controlPreset = p[Keys.CONTROL_PRESET] ?: "CLASSIC",
            tiltEnabled = p[Keys.TILT] ?: false,
            steerSensitivity = (p[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.6f, 1.6f),
            fps30Cap = p[Keys.FPS30] ?: false,
            raceCarCount = (p[Keys.CAR_COUNT] ?: 4).coerceIn(2, 6),
            selectedCarId = EmberEngine.carSpecById(p[Keys.CAR_ID]).id,
            unlockedCarIds = unlocked,
            paintIndex = (p[Keys.PAINT_IDX] ?: 0).coerceIn(0, EmberWorldCatalog.paintSwatches.lastIndex),
            decalId = p[Keys.DECAL_ID] ?: "none",
            wheelId = p[Keys.WHEEL_ID] ?: "stock",
            bodyKitId = p[Keys.BODY_KIT_ID] ?: "stock",
            outfitId = p[Keys.OUTFIT_ID] ?: "ember",
            numberPlate = (p[Keys.PLATE] ?: "DL-01-GT").take(10),
            tuning = EmberTuningConfig(
                gearRatio = (p[Keys.TUNE_GEAR] ?: 0).coerceIn(-2, 2),
                suspension = (p[Keys.TUNE_SUSP] ?: 0).coerceIn(-2, 2),
                nitroMix = (p[Keys.TUNE_NITRO] ?: 0).coerceIn(-2, 2),
            ),
            weather = p[Keys.WEATHER] ?: "CLEAR",
            timeOfDay = p[Keys.TIME_OF_DAY] ?: "SUNSET",
            simWearEnabled = p[Keys.SIM_WEAR] ?: false,
            colorBlindMode = p[Keys.COLOR_BLIND] ?: "OFF",
            xp = (p[Keys.XP] ?: 0).coerceAtLeast(0),
            credits = (p[Keys.CREDITS] ?: 800).coerceAtLeast(0),
            completedEventIds = p[Keys.COMPLETED_EVENTS] ?: emptySet(),
            completedChallengeIds = p[Keys.COMPLETED_CHALLENGES] ?: emptySet(),
            clubName = p[Keys.CLUB_NAME] ?: "",
            customTracks = customList,
            selectedCustomTrackId = p[Keys.SELECTED_CUSTOM_TRACK] ?: "",
            reversedTrack = p[Keys.REV_TRACK] ?: false,
            mirroredTrack = p[Keys.MIR_TRACK] ?: false,
            hiredMechanicIds = p[Keys.HIRED_MECHS] ?: emptySet(),
            activeSponsorId = p[Keys.ACTIVE_SPONSOR] ?: "",
            upgrades = upgrades,
            carWear = carWear,
            rivals = rivals,
            totdRecord = totdRecord,
            publishedLiveries = publishedLiveries,
            variantBestTimesMs = if (sameVersion) variantBests else emptyMap(),
            bestTimesMs = if (sameVersion) {
                listOf(
                    p[Keys.BEST_0] ?: 0L,
                    p[Keys.BEST_1] ?: 0L,
                    p[Keys.BEST_2] ?: 0L,
                    p[Keys.BEST_3] ?: 0L,
                    p[Keys.BEST_4] ?: 0L,
                )
            } else {
                List(EmberEngine.tracks.size) { 0L }
            },
        )
    }

    suspend fun updateSettings(transform: (EmberSettings) -> EmberSettings) {
        context.emberDataStore.edit { p ->
            val unlocked = (p[Keys.UNLOCKED_CARS] ?: emptySet()) + EmberWorldCatalog.starterUnlockedCars
            val customList = p[Keys.CUSTOM_TRACKS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<List<EmberCustomTrackConfig>>(raw) }.getOrNull()
            }?.takeIf { it.isNotEmpty() } ?: listOf(EmberCustomTrackConfig())
            val upgrades = p[Keys.UPGRADES_JSON]?.let { raw ->
                runCatching { json.decodeFromString<EmberUpgradeLevels>(raw).clamped() }.getOrNull()
            } ?: EmberUpgradeLevels()
            val carWear = p[Keys.CAR_WEAR_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, EmberCarWearRecord>>(raw) }.getOrNull()
            } ?: emptyMap()
            val rivals = p[Keys.RIVALS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, EmberRivalRecord>>(raw) }.getOrNull()
            } ?: emptyMap()
            val totdRecord = p[Keys.TOTD_JSON]?.let { raw ->
                runCatching { json.decodeFromString<EmberTotdAttemptRecord>(raw) }.getOrNull()
            } ?: EmberTotdAttemptRecord("")
            val publishedLiveries = p[Keys.PUBLISHED_LIVERIES_JSON]?.let { raw ->
                runCatching { json.decodeFromString<List<LiveryDto>>(raw) }.getOrNull()
            } ?: emptyList()
            val variantBests = p[Keys.VARIANT_BESTS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, Long>>(raw) }.getOrNull()
            } ?: emptyMap()

            val current = EmberSettings(
                autoThrottle = p[Keys.AUTO] ?: true,
                assist = p[Keys.ASSIST] ?: true,
                farCamera = p[Keys.FAR_CAM] ?: false,
                cameraMode = p[Keys.CAMERA_MODE] ?: "CLOSE",
                sound = p[Keys.SOUND] ?: true,
                musicEnabled = p[Keys.MUSIC] ?: true,
                commentatorEnabled = p[Keys.COMMENTATOR] ?: true,
                reducedMotion = p[Keys.REDUCED] ?: false,
                response = (p[Keys.RESPONSE] ?: 1).coerceIn(0, 2),
                mirroredControls = p[Keys.MIRRORED] ?: false,
                controlPreset = p[Keys.CONTROL_PRESET] ?: "CLASSIC",
                tiltEnabled = p[Keys.TILT] ?: false,
                steerSensitivity = (p[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.6f, 1.6f),
                fps30Cap = p[Keys.FPS30] ?: false,
                raceCarCount = (p[Keys.CAR_COUNT] ?: 4).coerceIn(2, 6),
                selectedCarId = EmberEngine.carSpecById(p[Keys.CAR_ID]).id,
                unlockedCarIds = unlocked,
                paintIndex = (p[Keys.PAINT_IDX] ?: 0).coerceIn(0, EmberWorldCatalog.paintSwatches.lastIndex),
                decalId = p[Keys.DECAL_ID] ?: "none",
                wheelId = p[Keys.WHEEL_ID] ?: "stock",
                bodyKitId = p[Keys.BODY_KIT_ID] ?: "stock",
                outfitId = p[Keys.OUTFIT_ID] ?: "ember",
                numberPlate = (p[Keys.PLATE] ?: "DL-01-GT").take(10),
                tuning = EmberTuningConfig(
                    gearRatio = (p[Keys.TUNE_GEAR] ?: 0).coerceIn(-2, 2),
                    suspension = (p[Keys.TUNE_SUSP] ?: 0).coerceIn(-2, 2),
                    nitroMix = (p[Keys.TUNE_NITRO] ?: 0).coerceIn(-2, 2),
                ),
                weather = p[Keys.WEATHER] ?: "CLEAR",
                timeOfDay = p[Keys.TIME_OF_DAY] ?: "SUNSET",
                simWearEnabled = p[Keys.SIM_WEAR] ?: false,
                colorBlindMode = p[Keys.COLOR_BLIND] ?: "OFF",
                xp = (p[Keys.XP] ?: 0).coerceAtLeast(0),
                credits = (p[Keys.CREDITS] ?: 800).coerceAtLeast(0),
                completedEventIds = p[Keys.COMPLETED_EVENTS] ?: emptySet(),
                completedChallengeIds = p[Keys.COMPLETED_CHALLENGES] ?: emptySet(),
                clubName = p[Keys.CLUB_NAME] ?: "",
                customTracks = customList,
                selectedCustomTrackId = p[Keys.SELECTED_CUSTOM_TRACK] ?: "",
                reversedTrack = p[Keys.REV_TRACK] ?: false,
                mirroredTrack = p[Keys.MIR_TRACK] ?: false,
                hiredMechanicIds = p[Keys.HIRED_MECHS] ?: emptySet(),
                activeSponsorId = p[Keys.ACTIVE_SPONSOR] ?: "",
                upgrades = upgrades,
                carWear = carWear,
                rivals = rivals,
                totdRecord = totdRecord,
                publishedLiveries = publishedLiveries,
                variantBestTimesMs = variantBests,
            )
            val next = transform(current)
            p[Keys.AUTO] = next.autoThrottle
            p[Keys.ASSIST] = next.assist
            p[Keys.FAR_CAM] = next.cameraMode == "FAR" || next.farCamera
            p[Keys.CAMERA_MODE] = next.cameraMode
            p[Keys.SOUND] = next.sound
            p[Keys.MUSIC] = next.musicEnabled
            p[Keys.COMMENTATOR] = next.commentatorEnabled
            p[Keys.REDUCED] = next.reducedMotion
            p[Keys.RESPONSE] = next.response.coerceIn(0, 2)
            p[Keys.MIRRORED] = next.mirroredControls
            p[Keys.CONTROL_PRESET] = next.controlPreset
            p[Keys.TILT] = next.tiltEnabled
            p[Keys.SENSITIVITY] = next.steerSensitivity.coerceIn(0.6f, 1.6f)
            p[Keys.FPS30] = next.fps30Cap
            p[Keys.CAR_COUNT] = next.raceCarCount.coerceIn(2, 6)
            p[Keys.CAR_ID] = EmberEngine.carSpecById(next.selectedCarId).id
            p[Keys.UNLOCKED_CARS] = next.unlockedCarIds + EmberWorldCatalog.starterUnlockedCars
            p[Keys.PAINT_IDX] = next.paintIndex.coerceIn(0, EmberWorldCatalog.paintSwatches.lastIndex)
            p[Keys.DECAL_ID] = next.decalId
            p[Keys.WHEEL_ID] = next.wheelId
            p[Keys.BODY_KIT_ID] = next.bodyKitId
            p[Keys.OUTFIT_ID] = next.outfitId
            p[Keys.PLATE] = next.numberPlate.uppercase().replace("[^A-Z0-9-]".toRegex(), "").take(10).ifEmpty { "DL-01-GT" }
            val ct = next.tuning.clamped()
            p[Keys.TUNE_GEAR] = ct.gearRatio
            p[Keys.TUNE_SUSP] = ct.suspension
            p[Keys.TUNE_NITRO] = ct.nitroMix
            p[Keys.WEATHER] = next.weather
            p[Keys.TIME_OF_DAY] = next.timeOfDay
            p[Keys.SIM_WEAR] = next.simWearEnabled
            p[Keys.COLOR_BLIND] = next.colorBlindMode
            p[Keys.XP] = next.xp.coerceAtLeast(0)
            p[Keys.CREDITS] = next.credits.coerceAtLeast(0)
            p[Keys.COMPLETED_EVENTS] = next.completedEventIds
            p[Keys.COMPLETED_CHALLENGES] = next.completedChallengeIds
            p[Keys.CLUB_NAME] = next.clubName.trim().take(24)
            p[Keys.CUSTOM_TRACKS_JSON] = json.encodeToString(next.customTracks.take(6))
            p[Keys.SELECTED_CUSTOM_TRACK] = next.selectedCustomTrackId
            p[Keys.REV_TRACK] = next.reversedTrack
            p[Keys.MIR_TRACK] = next.mirroredTrack
            p[Keys.HIRED_MECHS] = next.hiredMechanicIds
            p[Keys.ACTIVE_SPONSOR] = next.activeSponsorId
            p[Keys.UPGRADES_JSON] = json.encodeToString(next.upgrades.clamped())
            p[Keys.CAR_WEAR_JSON] = json.encodeToString(next.carWear)
            p[Keys.RIVALS_JSON] = json.encodeToString(next.rivals)
            p[Keys.TOTD_JSON] = json.encodeToString(next.totdRecord)
            p[Keys.PUBLISHED_LIVERIES_JSON] = json.encodeToString(next.publishedLiveries.take(16))
            p[Keys.VARIANT_BESTS_JSON] = json.encodeToString(next.variantBestTimesMs)
        }
    }

    suspend fun recordBestTimeAndGhost(track: Int, finishMillis: Long, ghost: EmberGhostRecording?) {
        if (track !in 0 until EmberEngine.tracks.size || finishMillis <= 0L) return
        context.emberDataStore.edit { p ->
            val ver = p[Keys.PHYSICS_VER] ?: EmberEngine.PHYSICS_VERSION
            if (ver != EmberEngine.PHYSICS_VERSION) {
                p[Keys.BEST_0] = 0L
                p[Keys.BEST_1] = 0L
                p[Keys.BEST_2] = 0L
                p[Keys.BEST_3] = 0L
                p[Keys.BEST_4] = 0L
                p[Keys.PHYSICS_VER] = EmberEngine.PHYSICS_VERSION
            } else {
                p[Keys.PHYSICS_VER] = EmberEngine.PHYSICS_VERSION
            }
            val key = when (track) {
                0 -> Keys.BEST_0
                1 -> Keys.BEST_1
                2 -> Keys.BEST_2
                3 -> Keys.BEST_3
                else -> Keys.BEST_4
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

    suspend fun saveLastReplay(recording: EmberGhostRecording) {
        withContext(Dispatchers.IO) {
            runCatching {
                ghostDir.mkdirs()
                File(ghostDir, "last_replay.json").writeText(json.encodeToString(recording))
            }
        }
    }

    suspend fun loadLastReplay(): EmberGhostRecording? = withContext(Dispatchers.IO) {
        val f = File(ghostDir, "last_replay.json")
        if (!f.exists()) return@withContext null
        runCatching { json.decodeFromString<EmberGhostRecording>(f.readText()) }.getOrNull()
    }

    suspend fun loadPersonalGhost(track: Int): EmberGhostRecording? = withContext(Dispatchers.IO) {
        if (track !in 0 until EmberEngine.tracks.size) return@withContext null
        val file = File(ghostDir, "track_${track}_v${EmberEngine.PHYSICS_VERSION}.json")
        if (!file.exists()) return@withContext null
        runCatching {
            val decoded = json.decodeFromString<EmberGhostRecording>(file.readText())
            if (decoded.physicsVersion == EmberEngine.PHYSICS_VERSION && decoded.track == track) decoded else null
        }.getOrNull()
    }
}
