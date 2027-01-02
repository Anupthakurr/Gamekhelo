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
import com.duelarena.core.EmberLocalTrack
import com.duelarena.core.EmberMusicPlaylist
import com.duelarena.core.EmberPaceLead
import com.duelarena.core.EmberPatrolAggression
import com.duelarena.core.EmberPresetRules
import com.duelarena.core.EmberQualityTier
import com.duelarena.core.EmberRallyDamageState
import com.duelarena.core.EmberRallySetup
import com.duelarena.core.EmberRepeatMode
import com.duelarena.core.EmberRivalRecord
import com.duelarena.core.EmberTouchLayoutConfig
import com.duelarena.core.EmberTotdAttemptRecord
import com.duelarena.core.EmberTrafficDensity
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
    val musicVolume: Float = 0.72f,
    val engineVolume: Float = 0.85f,
    val tyreVolume: Float = 0.80f,
    val collisionVolume: Float = 0.85f,
    val environmentVolume: Float = 0.75f,
    val useCustomMusic: Boolean = false,
    val musicShuffle: Boolean = false,
    val musicRepeatMode: String = EmberRepeatMode.ALL.name,
    val localMusicTracks: List<EmberLocalTrack> = emptyList(),
    val currentMusicTrackIndex: Int = 0,
    val commentatorEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val response: Int = 1, // 0 = Soft, 1 = Standard, 2 = Quick
    val mirroredControls: Boolean = false,
    val controlPreset: String = "CLASSIC", // CLASSIC, MIRRORED, THUMB_AUTO, TILT_PRO
    val tiltEnabled: Boolean = false,
    val steerSensitivity: Float = 1.0f,
    val fps30Cap: Boolean = false,
    val qualityTier: String = EmberQualityTier.MEDIUM.name,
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
    val classicHandling: Boolean = false,
    val selectedLaps: Int = 0, // 0 = mode default (3 Laps Race, 2 Laps Trial/Relay)
    val unlockedAchievementLiveries: Set<String> = emptySet(),
    val hiredMechanicIds: Set<String> = emptySet(),
    val activeSponsorId: String = "",
    val upgrades: EmberUpgradeLevels = EmberUpgradeLevels(),
    val carWear: Map<String, EmberCarWearRecord> = emptyMap(),
    val rivals: Map<String, EmberRivalRecord> = emptyMap(),
    val totdRecord: EmberTotdAttemptRecord = EmberTotdAttemptRecord(""),
    val publishedLiveries: List<LiveryDto> = emptyList(),
    val variantBestTimesMs: Map<String, Long> = emptyMap(),
    val legacyBestTimesMs: List<Long> = List(EmberEngine.tracks.size) { 0L },
    val bestTimesMs: List<Long> = List(EmberEngine.tracks.size) { 0L },
    val breakwaterBestTimeMs: Long = 0L,
    val breakwaterDryBestTimeMs: Long = 0L,
    val breakwaterWetBestTimeMs: Long = 0L,
    val breakwaterNightBestTimeMs: Long = 0L,
    // M2 Camera, Rally, Touch Layout, Accessibility, Playlists & Achievements
    val mirrorEnabled: Boolean = true,
    val cameraFovBiasDeg: Float = 0f,
    val cameraHeightBiasM: Float = 0f,
    val cameraDistBiasM: Float = 0f,
    val lookAroundEnabled: Boolean = true,
    val lookAroundAutoRecenter: Boolean = true,
    val manualShift: Boolean = false,
    val paceNotesSpoken: Boolean = true,
    val paceNoteLead: String = EmberPaceLead.NORMAL.name,
    val rallySetup: EmberRallySetup = EmberRallySetup(),
    val rallyDamage: EmberRallyDamageState = EmberRallyDamageState(),
    val touchLayout: EmberTouchLayoutConfig = EmberTouchLayoutConfig(),
    val gamepadDeadzone: Float = 0.12f,
    val vibrationStrength: Float = 0.85f,
    val subtitlesEnabled: Boolean = true,
    val highContrastHud: Boolean = false,
    val reducedFlashes: Boolean = false,
    val showAssistNotes: Boolean = true,
    val musicBetweenRacesOnly: Boolean = false,
    val musicPlaylists: List<EmberMusicPlaylist> = emptyList(),
    val garagePlaylistId: String = "",
    val racePlaylistId: String = "",
    val resultsPlaylistId: String = "",
    val achievementIds: Set<String> = emptySet(),
    val achievementProgress: Map<String, Int> = emptyMap(),
    // M3 Connected World, Endurance, Pursuits, Night Cup & Per-Preset Difficulty Rules
    val trafficDensity: String = EmberTrafficDensity.MEDIUM.name,
    val patrolAggression: String = EmberPatrolAggression.STANDARD.name,
    val perPresetRules: Map<String, EmberPresetRules> = emptyMap(),
    val enduranceSeed: Int = 2027,
    val bestEnduranceDistM: Int = 0,
    val bestEnduranceCleanSectors: Int = 0,
    val bestLongDriveDistM: Int = 0,
    val discoveredViewpoints: Set<String> = emptySet(),
    val nightCupStage: Int = 0,
    val nightCupPoints: Int = 0,
    val nightCupWins: Int = 0,
    // M4 Isolated Stunt Trial PB
    val stuntBestTimeMs: Long = 0L,
    // 20-Feature Expansion: Special Abilities & Classic Car Restoration
    val selectedAbilityId: String = "nitro_surge",
    val barnFindStages: Map<String, Int> = emptyMap(),
)

class EmberStorage(private val context: Context) {
    private object Keys {
        val AUTO = booleanPreferencesKey("ember_auto")
        val ASSIST = booleanPreferencesKey("ember_assist")
        val FAR_CAM = booleanPreferencesKey("ember_far_cam")
        val CAMERA_MODE = stringPreferencesKey("ember_camera_mode")
        val SOUND = booleanPreferencesKey("ember_sound")
        val MUSIC = booleanPreferencesKey("ember_music")
        val MUSIC_VOL = floatPreferencesKey("ember_music_vol")
        val ENGINE_VOL = floatPreferencesKey("ember_engine_vol")
        val TYRE_VOL = floatPreferencesKey("ember_tyre_vol")
        val COLLISION_VOL = floatPreferencesKey("ember_collision_vol")
        val ENV_VOL = floatPreferencesKey("ember_env_vol")
        val USE_CUSTOM_MUSIC = booleanPreferencesKey("ember_use_custom_music")
        val MUSIC_SHUFFLE = booleanPreferencesKey("ember_music_shuffle")
        val MUSIC_REPEAT = stringPreferencesKey("ember_music_repeat")
        val LOCAL_MUSIC_JSON = stringPreferencesKey("ember_local_music_json")
        val MUSIC_TRACK_INDEX = intPreferencesKey("ember_music_track_index")
        val COMMENTATOR = booleanPreferencesKey("ember_commentator")
        val REDUCED = booleanPreferencesKey("ember_reduced")
        val RESPONSE = intPreferencesKey("ember_response")
        val MIRRORED = booleanPreferencesKey("ember_mirrored")
        val CONTROL_PRESET = stringPreferencesKey("ember_control_preset")
        val TILT = booleanPreferencesKey("ember_tilt")
        val SENSITIVITY = floatPreferencesKey("ember_sensitivity")
        val FPS30 = booleanPreferencesKey("ember_fps30")
        val QUALITY_TIER = stringPreferencesKey("ember_quality_tier")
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
        val CLASSIC_HANDLING = booleanPreferencesKey("ember_classic_handling")
        val SELECTED_LAPS = intPreferencesKey("ember_selected_laps")
        val UNLOCKED_ACH_LIVERIES = stringSetPreferencesKey("ember_unlocked_ach_liveries")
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
        val V3_BEST_0 = longPreferencesKey("ember_v3_best_0")
        val V3_BEST_1 = longPreferencesKey("ember_v3_best_1")
        val V3_BEST_2 = longPreferencesKey("ember_v3_best_2")
        val V3_BEST_3 = longPreferencesKey("ember_v3_best_3")
        val V3_BEST_4 = longPreferencesKey("ember_v3_best_4")
        val V3_BEST_6 = longPreferencesKey("ember_v3_best_6")
        val BREAKWATER_BEST_MS = longPreferencesKey("ember_breakwater_best_ms")
        val BREAKWATER_DRY_BEST_MS = longPreferencesKey("ember_breakwater_dry_best_ms")
        val BREAKWATER_WET_BEST_MS = longPreferencesKey("ember_breakwater_wet_best_ms")
        val BREAKWATER_NIGHT_BEST_MS = longPreferencesKey("ember_breakwater_night_best_ms")
        val M2_EXT_JSON = stringPreferencesKey("ember_m2_ext_json")
    }

    @kotlinx.serialization.Serializable
    private data class EmberM2SettingsExt(
        val mirrorEnabled: Boolean = true,
        val cameraFovBiasDeg: Float = 0f,
        val cameraHeightBiasM: Float = 0f,
        val cameraDistBiasM: Float = 0f,
        val lookAroundEnabled: Boolean = true,
        val lookAroundAutoRecenter: Boolean = true,
        val manualShift: Boolean = false,
        val paceNotesSpoken: Boolean = true,
        val paceNoteLead: String = EmberPaceLead.NORMAL.name,
        val rallySetup: EmberRallySetup = EmberRallySetup(),
        val rallyDamage: EmberRallyDamageState = EmberRallyDamageState(),
        val touchLayout: EmberTouchLayoutConfig = EmberTouchLayoutConfig(),
        val gamepadDeadzone: Float = 0.12f,
        val vibrationStrength: Float = 0.85f,
        val subtitlesEnabled: Boolean = true,
        val highContrastHud: Boolean = false,
        val reducedFlashes: Boolean = false,
        val showAssistNotes: Boolean = true,
        val musicBetweenRacesOnly: Boolean = false,
        val musicPlaylists: List<EmberMusicPlaylist> = emptyList(),
        val garagePlaylistId: String = "",
        val racePlaylistId: String = "",
        val resultsPlaylistId: String = "",
        val achievementIds: Set<String> = emptySet(),
        val achievementProgress: Map<String, Int> = emptyMap(),
        val trafficDensity: String = EmberTrafficDensity.MEDIUM.name,
        val patrolAggression: String = EmberPatrolAggression.STANDARD.name,
        val perPresetRules: Map<String, EmberPresetRules> = emptyMap(),
        val enduranceSeed: Int = 2027,
        val bestEnduranceDistM: Int = 0,
        val bestEnduranceCleanSectors: Int = 0,
        val bestLongDriveDistM: Int = 0,
        val discoveredViewpoints: Set<String> = emptySet(),
        val nightCupStage: Int = 0,
        val nightCupPoints: Int = 0,
        val nightCupWins: Int = 0,
        val stuntBestTimeMs: Long = 0L,
        val selectedAbilityId: String = "nitro_surge",
        val barnFindStages: Map<String, Int> = emptyMap(),
    )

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
        val localTracks = p[Keys.LOCAL_MUSIC_JSON]?.let { raw ->
            runCatching { json.decodeFromString<List<EmberLocalTrack>>(raw) }.getOrNull()
        } ?: emptyList()
        val m2Ext = p[Keys.M2_EXT_JSON]?.let { raw ->
            runCatching { json.decodeFromString<EmberM2SettingsExt>(raw) }.getOrNull()
        } ?: EmberM2SettingsExt()

        EmberSettings(
            autoThrottle = p[Keys.AUTO] ?: true,
            assist = p[Keys.ASSIST] ?: true,
            farCamera = p[Keys.FAR_CAM] ?: false,
            cameraMode = p[Keys.CAMERA_MODE] ?: if (p[Keys.FAR_CAM] == true) "FAR" else "CLOSE",
            sound = p[Keys.SOUND] ?: true,
            musicEnabled = p[Keys.MUSIC] ?: true,
            musicVolume = (p[Keys.MUSIC_VOL] ?: 0.72f).coerceIn(0f, 1f),
            engineVolume = (p[Keys.ENGINE_VOL] ?: 0.85f).coerceIn(0f, 1f),
            tyreVolume = (p[Keys.TYRE_VOL] ?: 0.80f).coerceIn(0f, 1f),
            collisionVolume = (p[Keys.COLLISION_VOL] ?: 0.85f).coerceIn(0f, 1f),
            environmentVolume = (p[Keys.ENV_VOL] ?: 0.75f).coerceIn(0f, 1f),
            useCustomMusic = p[Keys.USE_CUSTOM_MUSIC] ?: false,
            musicShuffle = p[Keys.MUSIC_SHUFFLE] ?: false,
            musicRepeatMode = EmberRepeatMode.fromName(p[Keys.MUSIC_REPEAT]).name,
            localMusicTracks = localTracks,
            currentMusicTrackIndex = (p[Keys.MUSIC_TRACK_INDEX] ?: 0).coerceAtLeast(0),
            commentatorEnabled = p[Keys.COMMENTATOR] ?: true,
            reducedMotion = p[Keys.REDUCED] ?: false,
            response = (p[Keys.RESPONSE] ?: 1).coerceIn(0, 2),
            mirroredControls = p[Keys.MIRRORED] ?: false,
            controlPreset = p[Keys.CONTROL_PRESET] ?: "CLASSIC",
            tiltEnabled = p[Keys.TILT] ?: false,
            steerSensitivity = (p[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.6f, 1.6f),
            fps30Cap = p[Keys.FPS30] ?: false,
            qualityTier = EmberQualityTier.entries.firstOrNull { it.name == p[Keys.QUALITY_TIER] }?.name
                ?: if (p[Keys.FPS30] == true) EmberQualityTier.LOW.name else EmberQualityTier.MEDIUM.name,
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
            classicHandling = p[Keys.CLASSIC_HANDLING] ?: false,
            selectedLaps = (p[Keys.SELECTED_LAPS] ?: 0).coerceIn(0, 5),
            unlockedAchievementLiveries = p[Keys.UNLOCKED_ACH_LIVERIES] ?: emptySet(),
            hiredMechanicIds = p[Keys.HIRED_MECHS] ?: emptySet(),
            activeSponsorId = p[Keys.ACTIVE_SPONSOR] ?: "",
            upgrades = upgrades,
            carWear = carWear,
            rivals = rivals,
            totdRecord = totdRecord,
            publishedLiveries = publishedLiveries,
            variantBestTimesMs = if (sameVersion) variantBests else emptyMap(),
            legacyBestTimesMs = listOf(
                p[Keys.BEST_0] ?: 0L,
                p[Keys.BEST_1] ?: 0L,
                p[Keys.BEST_2] ?: 0L,
                p[Keys.BEST_3] ?: 0L,
                p[Keys.BEST_4] ?: 0L,
                0L,
                0L,
                0L,
            ),
            bestTimesMs = listOf(
                p[Keys.V3_BEST_0] ?: 0L,
                p[Keys.V3_BEST_1] ?: 0L,
                p[Keys.V3_BEST_2] ?: 0L,
                p[Keys.V3_BEST_3] ?: 0L,
                p[Keys.V3_BEST_4] ?: 0L,
                p[Keys.BREAKWATER_BEST_MS] ?: 0L,
                p[Keys.V3_BEST_6] ?: 0L,
                0L,
            ),
            breakwaterBestTimeMs = p[Keys.BREAKWATER_BEST_MS] ?: 0L,
            breakwaterDryBestTimeMs = p[Keys.BREAKWATER_DRY_BEST_MS] ?: (p[Keys.BREAKWATER_BEST_MS] ?: 0L),
            breakwaterWetBestTimeMs = p[Keys.BREAKWATER_WET_BEST_MS] ?: 0L,
            breakwaterNightBestTimeMs = p[Keys.BREAKWATER_NIGHT_BEST_MS] ?: 0L,
            mirrorEnabled = m2Ext.mirrorEnabled,
            cameraFovBiasDeg = m2Ext.cameraFovBiasDeg.coerceIn(-8f, 10f),
            cameraHeightBiasM = m2Ext.cameraHeightBiasM.coerceIn(-0.35f, 0.55f),
            cameraDistBiasM = m2Ext.cameraDistBiasM.coerceIn(-1.2f, 2.0f),
            lookAroundEnabled = m2Ext.lookAroundEnabled,
            lookAroundAutoRecenter = m2Ext.lookAroundAutoRecenter,
            manualShift = m2Ext.manualShift,
            paceNotesSpoken = m2Ext.paceNotesSpoken,
            paceNoteLead = m2Ext.paceNoteLead,
            rallySetup = m2Ext.rallySetup,
            rallyDamage = m2Ext.rallyDamage,
            touchLayout = m2Ext.touchLayout,
            gamepadDeadzone = m2Ext.gamepadDeadzone.coerceIn(0.04f, 0.30f),
            vibrationStrength = m2Ext.vibrationStrength.coerceIn(0f, 1f),
            subtitlesEnabled = m2Ext.subtitlesEnabled,
            highContrastHud = m2Ext.highContrastHud,
            reducedFlashes = m2Ext.reducedFlashes,
            showAssistNotes = m2Ext.showAssistNotes,
            musicBetweenRacesOnly = m2Ext.musicBetweenRacesOnly,
            musicPlaylists = m2Ext.musicPlaylists,
            garagePlaylistId = m2Ext.garagePlaylistId,
            racePlaylistId = m2Ext.racePlaylistId,
            resultsPlaylistId = m2Ext.resultsPlaylistId,
            achievementIds = m2Ext.achievementIds,
            achievementProgress = m2Ext.achievementProgress,
            trafficDensity = m2Ext.trafficDensity,
            patrolAggression = m2Ext.patrolAggression,
            perPresetRules = m2Ext.perPresetRules,
            enduranceSeed = m2Ext.enduranceSeed,
            bestEnduranceDistM = m2Ext.bestEnduranceDistM,
            bestEnduranceCleanSectors = m2Ext.bestEnduranceCleanSectors,
            bestLongDriveDistM = m2Ext.bestLongDriveDistM,
            discoveredViewpoints = m2Ext.discoveredViewpoints,
            nightCupStage = m2Ext.nightCupStage.coerceIn(0, 2),
            nightCupPoints = m2Ext.nightCupPoints,
            nightCupWins = m2Ext.nightCupWins,
            stuntBestTimeMs = m2Ext.stuntBestTimeMs,
            selectedAbilityId = m2Ext.selectedAbilityId,
            barnFindStages = m2Ext.barnFindStages,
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
            val localTracks = p[Keys.LOCAL_MUSIC_JSON]?.let { raw ->
                runCatching { json.decodeFromString<List<EmberLocalTrack>>(raw) }.getOrNull()
            } ?: emptyList()
            val m2Ext = p[Keys.M2_EXT_JSON]?.let { raw ->
                runCatching { json.decodeFromString<EmberM2SettingsExt>(raw) }.getOrNull()
            } ?: EmberM2SettingsExt()

            val current = EmberSettings(
                autoThrottle = p[Keys.AUTO] ?: true,
                assist = p[Keys.ASSIST] ?: true,
                farCamera = p[Keys.FAR_CAM] ?: false,
                cameraMode = p[Keys.CAMERA_MODE] ?: "CLOSE",
                sound = p[Keys.SOUND] ?: true,
                musicEnabled = p[Keys.MUSIC] ?: true,
                musicVolume = (p[Keys.MUSIC_VOL] ?: 0.72f).coerceIn(0f, 1f),
                engineVolume = (p[Keys.ENGINE_VOL] ?: 0.85f).coerceIn(0f, 1f),
                tyreVolume = (p[Keys.TYRE_VOL] ?: 0.80f).coerceIn(0f, 1f),
                collisionVolume = (p[Keys.COLLISION_VOL] ?: 0.85f).coerceIn(0f, 1f),
                environmentVolume = (p[Keys.ENV_VOL] ?: 0.75f).coerceIn(0f, 1f),
                useCustomMusic = p[Keys.USE_CUSTOM_MUSIC] ?: false,
                musicShuffle = p[Keys.MUSIC_SHUFFLE] ?: false,
                musicRepeatMode = EmberRepeatMode.fromName(p[Keys.MUSIC_REPEAT]).name,
                localMusicTracks = localTracks,
                currentMusicTrackIndex = (p[Keys.MUSIC_TRACK_INDEX] ?: 0).coerceAtLeast(0),
                commentatorEnabled = p[Keys.COMMENTATOR] ?: true,
                reducedMotion = p[Keys.REDUCED] ?: false,
                response = (p[Keys.RESPONSE] ?: 1).coerceIn(0, 2),
                mirroredControls = p[Keys.MIRRORED] ?: false,
                controlPreset = p[Keys.CONTROL_PRESET] ?: "CLASSIC",
                tiltEnabled = p[Keys.TILT] ?: false,
                steerSensitivity = (p[Keys.SENSITIVITY] ?: 1.0f).coerceIn(0.6f, 1.6f),
                fps30Cap = p[Keys.FPS30] ?: false,
                qualityTier = EmberQualityTier.entries.firstOrNull { it.name == p[Keys.QUALITY_TIER] }?.name
                    ?: if (p[Keys.FPS30] == true) EmberQualityTier.LOW.name else EmberQualityTier.MEDIUM.name,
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
                classicHandling = p[Keys.CLASSIC_HANDLING] ?: false,
                selectedLaps = (p[Keys.SELECTED_LAPS] ?: 0).coerceIn(0, 5),
                unlockedAchievementLiveries = p[Keys.UNLOCKED_ACH_LIVERIES] ?: emptySet(),
                hiredMechanicIds = p[Keys.HIRED_MECHS] ?: emptySet(),
                activeSponsorId = p[Keys.ACTIVE_SPONSOR] ?: "",
                upgrades = upgrades,
                carWear = carWear,
                rivals = rivals,
                totdRecord = totdRecord,
                publishedLiveries = publishedLiveries,
                variantBestTimesMs = variantBests,
                mirrorEnabled = m2Ext.mirrorEnabled,
                cameraFovBiasDeg = m2Ext.cameraFovBiasDeg,
                cameraHeightBiasM = m2Ext.cameraHeightBiasM,
                cameraDistBiasM = m2Ext.cameraDistBiasM,
                lookAroundEnabled = m2Ext.lookAroundEnabled,
                lookAroundAutoRecenter = m2Ext.lookAroundAutoRecenter,
                manualShift = m2Ext.manualShift,
                paceNotesSpoken = m2Ext.paceNotesSpoken,
                paceNoteLead = m2Ext.paceNoteLead,
                rallySetup = m2Ext.rallySetup,
                rallyDamage = m2Ext.rallyDamage,
                touchLayout = m2Ext.touchLayout,
                gamepadDeadzone = m2Ext.gamepadDeadzone,
                vibrationStrength = m2Ext.vibrationStrength,
                subtitlesEnabled = m2Ext.subtitlesEnabled,
                highContrastHud = m2Ext.highContrastHud,
                reducedFlashes = m2Ext.reducedFlashes,
                showAssistNotes = m2Ext.showAssistNotes,
                musicBetweenRacesOnly = m2Ext.musicBetweenRacesOnly,
                musicPlaylists = m2Ext.musicPlaylists,
                garagePlaylistId = m2Ext.garagePlaylistId,
                racePlaylistId = m2Ext.racePlaylistId,
                resultsPlaylistId = m2Ext.resultsPlaylistId,
                achievementIds = m2Ext.achievementIds,
                achievementProgress = m2Ext.achievementProgress,
                trafficDensity = m2Ext.trafficDensity,
                patrolAggression = m2Ext.patrolAggression,
                perPresetRules = m2Ext.perPresetRules,
                enduranceSeed = m2Ext.enduranceSeed,
                bestEnduranceDistM = m2Ext.bestEnduranceDistM,
                bestEnduranceCleanSectors = m2Ext.bestEnduranceCleanSectors,
                bestLongDriveDistM = m2Ext.bestLongDriveDistM,
                discoveredViewpoints = m2Ext.discoveredViewpoints,
                nightCupStage = m2Ext.nightCupStage.coerceIn(0, 2),
                nightCupPoints = m2Ext.nightCupPoints,
                nightCupWins = m2Ext.nightCupWins,
                stuntBestTimeMs = m2Ext.stuntBestTimeMs,
            )
            val next = transform(current)
            p[Keys.AUTO] = next.autoThrottle
            p[Keys.ASSIST] = next.assist
            p[Keys.FAR_CAM] = next.cameraMode == "FAR" || next.farCamera
            p[Keys.CAMERA_MODE] = next.cameraMode
            p[Keys.SOUND] = next.sound
            p[Keys.MUSIC] = next.musicEnabled
            p[Keys.MUSIC_VOL] = next.musicVolume.coerceIn(0f, 1f)
            p[Keys.ENGINE_VOL] = next.engineVolume.coerceIn(0f, 1f)
            p[Keys.TYRE_VOL] = next.tyreVolume.coerceIn(0f, 1f)
            p[Keys.COLLISION_VOL] = next.collisionVolume.coerceIn(0f, 1f)
            p[Keys.ENV_VOL] = next.environmentVolume.coerceIn(0f, 1f)
            p[Keys.USE_CUSTOM_MUSIC] = next.useCustomMusic
            p[Keys.MUSIC_SHUFFLE] = next.musicShuffle
            p[Keys.MUSIC_REPEAT] = EmberRepeatMode.fromName(next.musicRepeatMode).name
            p[Keys.LOCAL_MUSIC_JSON] = json.encodeToString(next.localMusicTracks.take(48))
            p[Keys.MUSIC_TRACK_INDEX] = next.currentMusicTrackIndex.coerceAtLeast(0)
            p[Keys.COMMENTATOR] = next.commentatorEnabled
            p[Keys.REDUCED] = next.reducedMotion
            p[Keys.RESPONSE] = next.response.coerceIn(0, 2)
            p[Keys.MIRRORED] = next.mirroredControls
            p[Keys.CONTROL_PRESET] = next.controlPreset
            p[Keys.TILT] = next.tiltEnabled
            p[Keys.SENSITIVITY] = next.steerSensitivity.coerceIn(0.6f, 1.6f)
            p[Keys.FPS30] = next.fps30Cap
            p[Keys.QUALITY_TIER] = EmberQualityTier.entries.firstOrNull { it.name == next.qualityTier }?.name ?: EmberQualityTier.MEDIUM.name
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
            p[Keys.CLASSIC_HANDLING] = next.classicHandling
            p[Keys.SELECTED_LAPS] = next.selectedLaps.coerceIn(0, 5)
            p[Keys.UNLOCKED_ACH_LIVERIES] = next.unlockedAchievementLiveries
            p[Keys.HIRED_MECHS] = next.hiredMechanicIds
            p[Keys.ACTIVE_SPONSOR] = next.activeSponsorId
            p[Keys.UPGRADES_JSON] = json.encodeToString(next.upgrades.clamped())
            p[Keys.CAR_WEAR_JSON] = json.encodeToString(next.carWear)
            p[Keys.RIVALS_JSON] = json.encodeToString(next.rivals)
            p[Keys.TOTD_JSON] = json.encodeToString(next.totdRecord)
            p[Keys.PUBLISHED_LIVERIES_JSON] = json.encodeToString(next.publishedLiveries.take(16))
            p[Keys.VARIANT_BESTS_JSON] = json.encodeToString(next.variantBestTimesMs)
            p[Keys.M2_EXT_JSON] = json.encodeToString(
                EmberM2SettingsExt(
                    mirrorEnabled = next.mirrorEnabled,
                    cameraFovBiasDeg = next.cameraFovBiasDeg.coerceIn(-8f, 10f),
                    cameraHeightBiasM = next.cameraHeightBiasM.coerceIn(-0.35f, 0.55f),
                    cameraDistBiasM = next.cameraDistBiasM.coerceIn(-1.2f, 2.0f),
                    lookAroundEnabled = next.lookAroundEnabled,
                    lookAroundAutoRecenter = next.lookAroundAutoRecenter,
                    manualShift = next.manualShift,
                    paceNotesSpoken = next.paceNotesSpoken,
                    paceNoteLead = next.paceNoteLead,
                    rallySetup = next.rallySetup,
                    rallyDamage = next.rallyDamage,
                    touchLayout = next.touchLayout,
                    gamepadDeadzone = next.gamepadDeadzone.coerceIn(0.04f, 0.30f),
                    vibrationStrength = next.vibrationStrength.coerceIn(0f, 1f),
                    subtitlesEnabled = next.subtitlesEnabled,
                    highContrastHud = next.highContrastHud,
                    reducedFlashes = next.reducedFlashes,
                    showAssistNotes = next.showAssistNotes,
                    musicBetweenRacesOnly = next.musicBetweenRacesOnly,
                    musicPlaylists = next.musicPlaylists.take(10),
                    garagePlaylistId = next.garagePlaylistId,
                    racePlaylistId = next.racePlaylistId,
                    resultsPlaylistId = next.resultsPlaylistId,
                    achievementIds = next.achievementIds,
                    achievementProgress = next.achievementProgress,
                    trafficDensity = next.trafficDensity,
                    patrolAggression = next.patrolAggression,
                    perPresetRules = next.perPresetRules,
                    enduranceSeed = next.enduranceSeed.coerceIn(100, 999999),
                    bestEnduranceDistM = next.bestEnduranceDistM,
                    bestEnduranceCleanSectors = next.bestEnduranceCleanSectors,
                    bestLongDriveDistM = next.bestLongDriveDistM,
                    discoveredViewpoints = next.discoveredViewpoints,
                    nightCupStage = next.nightCupStage.coerceIn(0, 2),
                    nightCupPoints = next.nightCupPoints,
                    nightCupWins = next.nightCupWins,
                    stuntBestTimeMs = next.stuntBestTimeMs,
                    selectedAbilityId = next.selectedAbilityId,
                    barnFindStages = next.barnFindStages,
                ),
            )
        }
    }

    suspend fun recordBestTimeAndGhost(
        track: Int,
        finishMillis: Long,
        ghost: EmberGhostRecording?,
        laps: Int = 2,
        classicHandling: Boolean = false,
        wetCondition: Boolean = false,
        nightCondition: Boolean = false,
    ) {
        if (track !in 0 until EmberEngine.tracks.size || finishMillis <= 0L || track == EmberEngine.STUNT_TRACK_ID) return
        context.emberDataStore.edit { p ->
            // Retain v2 PBs in BEST_0..4 separately, v3 tracks 0..4 in V3_BEST_0..4,
            // and separate dry vs wet vs night-rain records for Breakwater Sprint
            p[Keys.PHYSICS_VER] = EmberEngine.PHYSICS_VERSION
            if (track == EmberEngine.BREAKWATER_TRACK_ID && !classicHandling) {
                val existingAll = p[Keys.BREAKWATER_BEST_MS] ?: 0L
                if (existingAll == 0L || finishMillis < existingAll) {
                    p[Keys.BREAKWATER_BEST_MS] = finishMillis
                }
                val condKey = when {
                    nightCondition -> Keys.BREAKWATER_NIGHT_BEST_MS
                    wetCondition -> Keys.BREAKWATER_WET_BEST_MS
                    else -> Keys.BREAKWATER_DRY_BEST_MS
                }
                val existingCond = p[condKey] ?: 0L
                if (existingCond == 0L || finishMillis < existingCond) {
                    p[condKey] = finishMillis
                }
            } else if (!classicHandling && laps == 2) {
                val key = when (track) {
                    0 -> Keys.V3_BEST_0
                    1 -> Keys.V3_BEST_1
                    2 -> Keys.V3_BEST_2
                    3 -> Keys.V3_BEST_3
                    4 -> Keys.V3_BEST_4
                    else -> Keys.V3_BEST_6
                }
                val existing = p[key] ?: 0L
                if (existing == 0L || finishMillis < existing) {
                    p[key] = finishMillis
                }
            } else if (classicHandling && track in 0..4) {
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
        }
        if (ghost != null && ghost.isCompatibleWith(track, laps, ghost.reversed, ghost.mirrored, classicHandling)) {
            withContext(Dispatchers.IO) {
                runCatching {
                    ghostDir.mkdirs()
                    val file = ghostFile(track, laps, ghost.reversed, ghost.mirrored, classicHandling)
                    file.writeText(json.encodeToString(ghost))
                }
            }
        }
    }

    private fun ghostFile(track: Int, laps: Int, reversed: Boolean, mirrored: Boolean, classicHandling: Boolean): File {
        val tag = "${track}_v${EmberEngine.PHYSICS_VERSION}_${laps}L_${if (reversed) "R" else "F"}${if (mirrored) "M" else "S"}${if (classicHandling) "_cls" else ""}"
        return File(ghostDir, "track_$tag.json")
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

    suspend fun loadPersonalGhost(
        track: Int,
        laps: Int = 2,
        reversed: Boolean = false,
        mirrored: Boolean = false,
        classicHandling: Boolean = false,
    ): EmberGhostRecording? = withContext(Dispatchers.IO) {
        if (track !in 0 until EmberEngine.tracks.size || track == EmberEngine.STUNT_TRACK_ID) return@withContext null
        val file = ghostFile(track, laps, reversed, mirrored, classicHandling)
        if (!file.exists()) return@withContext null
        runCatching {
            val decoded = json.decodeFromString<EmberGhostRecording>(file.readText())
            if (decoded.isCompatibleWith(track, laps, reversed, mirrored, classicHandling)) decoded else null
        }.getOrNull()
    }
}
