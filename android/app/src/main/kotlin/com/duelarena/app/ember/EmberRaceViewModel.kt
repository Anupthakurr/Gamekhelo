package com.duelarena.app.ember

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duelarena.core.EmberAchievementSpec
import com.duelarena.core.EmberAchievements
import com.duelarena.core.EmberAudioMix
import com.duelarena.core.EmberBodyKit
import com.duelarena.core.EmberCameraMode
import com.duelarena.core.EmberCar
import com.duelarena.core.EmberCarWearRecord
import com.duelarena.core.EmberColorBlindMode
import com.duelarena.core.EmberCustomTrackConfig
import com.duelarena.core.EmberEnduranceState
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberFeatureKind
import com.duelarena.core.EmberForkOffer
import com.duelarena.core.EmberGhostBuilder
import com.duelarena.core.EmberGhostPlayer
import com.duelarena.core.EmberInput
import com.duelarena.core.EmberLanBeacon
import com.duelarena.core.EmberLanMatchMode
import com.duelarena.core.EmberLanOutcome
import com.duelarena.core.EmberLanRole
import com.duelarena.core.EmberLanRules
import com.duelarena.core.EmberLocalTrack
import com.duelarena.core.EmberM3Systems
import com.duelarena.core.EmberMode
import com.duelarena.core.EmberMusicContext
import com.duelarena.core.EmberMusicDirector
import com.duelarena.core.EmberMusicPlaylist
import com.duelarena.core.EmberMusicState
import com.duelarena.core.EmberMusicTelemetry
import com.duelarena.core.EmberPaceCall
import com.duelarena.core.EmberPaceLead
import com.duelarena.core.EmberPaceNotes
import com.duelarena.core.EmberPatrolAggression
import com.duelarena.core.EmberPlaylistQueue
import com.duelarena.core.EmberPresetRules
import com.duelarena.core.EmberPursuitPhase
import com.duelarena.core.EmberQualityTier
import com.duelarena.core.EmberRallyDamageState
import com.duelarena.core.EmberRallySetup
import com.duelarena.core.EmberRepeatMode
import com.duelarena.core.EmberReplayCamMode
import com.duelarena.core.EmberRivalRecord
import com.duelarena.core.EmberRun
import com.duelarena.core.EmberRunSnapshot
import com.duelarena.core.EmberSabotageKind
import com.duelarena.core.EmberTimeOfDay
import com.duelarena.core.EmberTotdAttemptRecord
import com.duelarena.core.EmberTrack
import com.duelarena.core.EmberTrackOfDaySpec
import com.duelarena.core.EmberTrafficDensity
import com.duelarena.core.EmberWeather
import com.duelarena.core.EmberWorldCatalog
import com.duelarena.core.LiveryDto
import com.duelarena.core.RoadNode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sign

enum class EmberScreenPhase {
    MENU,
    GARAGE,
    CAREER_HUB,
    TRACK_EDITOR,
    TOTD_HUB,
    LAN_HUB,
    RALLY_SERVICE,
    TOUCH_EDITOR,
    RACING,
    REPLAY,
    PHOTO_MODE,
    PAUSED,
    CONTROLS,
    HANDOFF,
    RESULT,
}

data class EmberCarProgressUi(
    val index: Int,
    val fraction: Float,
    val isPlayer: Boolean,
)

data class EmberTurnWarningUi(
    val turnRight: Boolean,
    val isNow: Boolean,
    val distanceMeters: Int,
    val urgent: Boolean,
    val driftPrompt: Boolean = false,
)

data class EmberHudUiState(
    val phase: EmberScreenPhase = EmberScreenPhase.MENU,
    val controlsReturnPhase: EmberScreenPhase = EmberScreenPhase.MENU,
    val trackIndex: Int = 0,
    val customTrackName: String? = null,
    val mode: EmberMode = EmberMode.RACE,
    val level: Int = 1,
    val duelPlayer: Int = 1,
    val player1FinishMillis: Long = 0L,
    val player2FinishMillis: Long = 0L,
    val currentFinishMillis: Long = 0L,
    val isNewBest: Boolean = false,
    val place: Int = 1,
    val totalCars: Int = 4,
    val speedKmh: Int = 0,
    val p2SpeedKmh: Int = 0,
    val p2Place: Int = 2,
    val nitro: Float = 1f,
    val p2Nitro: Float = 1f,
    val isBoosting: Boolean = false,
    val clockMillis: Long = 0L,
    val remainingMeters: Int = 2240,
    val progressMarkers: List<EmberCarProgressUi> = emptyList(),
    val ghostProgress: Float? = null,
    val countdownSec: Float = 0f,
    val turnWarning: EmberTurnWarningUi? = null,
    val settings: EmberSettings = EmberSettings(),
    val hapticsAllowed: Boolean = true,
    val perf: EmberPerfSnapshot = EmberPerfSnapshot(),
    val leftHeld: Boolean = false,
    val rightHeld: Boolean = false,
    val brakeHeld: Boolean = false,
    val boostHeld: Boolean = false,
    val gasHeld: Boolean = false,
    val abilityHeld: Boolean = false,
    val abilitiesEnabled: Boolean = false,
    val abilityId: String = "nitro_surge",
    val abilityShortName: String = "SURGE",
    val abilityReadyFrac: Float = 1f,
    val abilityCooldownSec: Int = 0,
    val abilityActiveSec: Float = 0f,
    val abilityAccentHex: Long = 0xFFFFB238,
    val tandemScore: Int = 0,
    val tandemProximity: Float = 0f,
    val copBustedCount: Int = 0,
    val copTargetCount: Int = 0,
    val demolitionScore: Int = 0,
    val p2LeftHeld: Boolean = false,
    val p2RightHeld: Boolean = false,
    val p2BrakeHeld: Boolean = false,
    val p2BoostHeld: Boolean = false,
    val topSpeedKmh: Int = 0,
    val boostTotalSec: Float = 0f,
    val isOnlineSprint: Boolean = false,
    val selectedCarId: String = "gt_ember",
    val activeFeatureAlert: String? = null,
    // Extended driving telemetry & presentation state
    val healthPct: Int = 100,
    val tyrePct: Int = 100,
    val fuelPct: Int = 100,
    val driftScore: Int = 0,
    val collectiblesPicked: Int = 0,
    val nearMisses: Int = 0,
    val takedowns: Int = 0,
    val isDrafting: Boolean = false,
    val isAirborne: Boolean = false,
    val rewindsLeft: Int = 4,
    val canRewind: Boolean = false,
    val elimCountdownSec: Int? = null,
    val bustedPct: Int = 0,
    val isEliminated: Boolean = false,
    val isBusted: Boolean = false,
    val activeCallout: String? = null,
    val photoOrbitDeg: Float = 0f,
    val photoZoom: Float = 1f,
    val lastEarnedXp: Int = 0,
    val lastEarnedCredits: Int = 0,
    val sponsorBonusCredits: Int = 0,
    val hasLastReplay: Boolean = false,
    val activeCareerEventId: String? = null,
    val reversedTrack: Boolean = false,
    val mirroredTrack: Boolean = false,
    val laps: Int = 3,
    val currentLap: Int = 1,
    val totalDistanceMeters: Int = 2240,
    val cleanCornerExits: Int = 0,
    val exitBoostFlare: Float = 0f,
    val crashFlash: Float = 0f,
    val splitDeltaText: String? = null,
    val splitDeltaAhead: Boolean = true,
    val pbDeltaMillis: Long? = null,
    val isFinishReplay: Boolean = false,
    val isGridLoading: Boolean = false,
    val isTotdRun: Boolean = false,
    val totdSpec: EmberTrackOfDaySpec = EmberEngine.trackOfDayForDate("2026-12-31"),
    val relayLeg: Int = 1,
    val isRelayHandover: Boolean = false,
    val spectateFocusCarIndex: Int = 0,
    val sabotageCooldownSec: Int = 0,
    val activeSabotageRain: Boolean = false,
    val rivalBeatNote: String? = null,
    val carScratchAfter: Int = 0,
    val routeMapPoints: List<Pair<Float, Float>> = emptyList(),
    val musicState: EmberMusicState = EmberMusicState.IDLE,
    val currentMusicTitle: String = "Adaptive Synth",
    val musicStatusNote: String? = null,
    val sectorSplitsMs: List<Long> = emptyList(),
    val hudHidden: Boolean = false,
    val isStudioInspect: Boolean = false,
    val autoOrbitInspect: Boolean = false,
    val effectsDisabled: Boolean = false,
    // M2 Replay, Photo Fly-Around, Rally Pace Notes, Controls & Achievements
    val lookBackHeld: Boolean = false,
    val handbrakeHeld: Boolean = false,
    val analogSteerVal: Float = 0f,
    val manualShiftActive: Boolean = false,
    val gear: Int = 1,
    val rpmNorm: Float = 0.25f,
    val lookYawOffsetDeg: Float = 0f,
    val activePaceCall: EmberPaceCall? = null,
    val subtitleText: String? = null,
    val replayCamMode: EmberReplayCamMode = EmberReplayCamMode.BROADCAST,
    val replayPaused: Boolean = false,
    val replaySpeed: Float = 1f,
    val replayProgressFrac: Float = 0f,
    val photoReturnPhase: EmberScreenPhase = EmberScreenPhase.PAUSED,
    val photoHeightOffsetM: Float = 0f,
    val photoTiltDeg: Float = 0f,
    val photoFovDeg: Float = 42f,
    val photoExposureEv: Float = 0f,
    val photoSaveNote: String? = null,
    val newAchievements: List<EmberAchievementSpec> = emptyList(),
    val customTuneWasSaved: Boolean = false,
    // M3 Pursuit State, Endurance, Long Drive Forks/Viewpoints, Roam Duels & Night Cup
    val pursuitPhase: EmberPursuitPhase = EmberPursuitPhase.PATROL,
    val pursuitHeat: Int = 0,
    val pursuitCooldownSec: Float = 0f,
    val roadblockAhead: Boolean = false,
    val enduranceClockSec: Float = 0f,
    val enduranceDistM: Int = 0,
    val enduranceCleanSectors: Int = 0,
    val enduranceGatesCleared: Int = 0,
    val longDriveDistM: Int = 0,
    val longDriveFork: EmberForkOffer? = null,
    val activeViewpointNote: String? = null,
    val roamDuelActive: Boolean = false,
    val roamDuelRivalName: String? = null,
    val roamDuelLeadM: Float = 0f,
    val roamDuelHoldSec: Float = 0f,
    val roamDuelSuspended: Boolean = false,
    val nearbyRoamDuelRival: String? = null,
    val nearbyRoamDuelCarIdx: Int = -1,
    val activeNightCupStage: Int? = null,
    // 10-Pillar Upgrade telemetry
    val engineTemp: Float = 0f,
    val engineOverheated: Boolean = false,
    val tyrePunctured: Boolean = false,
    val comboMult: Int = 1,
    val comboPoints: Int = 0,
    val timeBombSec: Float = 0f,
    val trafficRushSec: Float = 0f,
    val heliActive: Boolean = false,
    val heliSpotlightLock: Boolean = false,
    val spikeStripAhead: Boolean = false,
    val crackedWindshield: Boolean = false,
    val brokenHeadlight: Boolean = false,
    // M4 LAN Multiplayer, Private Roam Duels, Read-Only Spectators & Isolated Stunt Trial
    val lanStatus: EmberLanStatus = EmberLanStatus.Idle,
    val discoveredLanHosts: List<EmberLanBeacon> = emptyList(),
    val isLanSession: Boolean = false,
    val lanRole: EmberLanRole = EmberLanRole.HOST,
    val lanMatchMode: EmberLanMatchMode = EmberLanMatchMode.LAN_RACE,
    val lanOutcome: EmberLanOutcome? = null,
    val lanPeerName: String? = null,
    val lanIncomingDuelFrom: String? = null,
    val lanPrivateDuelAccepted: Boolean = false,
    val lanRematchRequestedByLocal: Boolean = false,
    val lanRematchRequestedByRemote: Boolean = false,
    val isStuntTrial: Boolean = false,
)

class EmberRaceViewModel(
    private val context: Context,
    private val storage: EmberStorage,
) : ViewModel() {

    val controlState = EmberControlState()
    val audioEngine = EmberAudioEngine(context)
    val localMusicPlayer = EmberLocalMusicPlayer(context)
    val lanManager = EmberLanSessionManager(viewModelScope)
    private var lastLanLaunchNonce = 0L
    private var lanPoseTickCounter = 0
    private var lanFinishSent = false
    // Live cloud multiplayer peer car sync (~6 Hz over existing Cloudflare WS, dead-reckoned at 60 fps)
    private var onlineMatchIdActive: String? = null
    private var onlineOpponentName: String? = null
    private var onlinePlayerIsP1: Boolean = true
    private var onlinePoseTickCounter = 0
    private var onSendOnlinePoseCallback: ((carId: String, s: Double, x: Double, v: Double, yaw: Double, roll: Double, steer: Double, jumpY: Double, brake: Boolean, boost: Boolean) -> Unit)? = null
    @Volatile private var onlineRemotePoseState: EmberLanRemoteCarState? = null
    @Volatile private var onlineRemotePoseRecvNs: Long = 0L
    private var onlineCountdownPoseAccumSec: Double = 0.0
    @Volatile private var lanLastHostPoseNs: Long = 0L
    @Volatile private var lanLastGuestPoseNs: Long = 0L
    private val playlistQueue = EmberPlaylistQueue()
    @Volatile private var localMusicAuditioning = false
    private var syncedLocalTracksRef: List<EmberLocalTrack>? = null
    private var syncedTrackIndex = -1
    private var syncedShuffle = false
    private var syncedRepeatName = ""
    private var prevAbsXForKerb = 0.0
    private var lastMusicUiState = EmberMusicState.IDLE

    private val _ui = MutableStateFlow(EmberHudUiState())
    val ui: StateFlow<EmberHudUiState> = _ui.asStateFlow()

    private val _nameTags = MutableStateFlow<List<EmberProjectedTag>>(emptyList())
    val nameTags: StateFlow<List<EmberProjectedTag>> = _nameTags.asStateFlow()

    private val stateLock = Any()

    private var latestSettings = EmberSettings()
    private var hapticsGlobalEnabled = true
    private lateinit var activeRun: EmberRun
    private var wheelAngles = FloatArray(6)
    private val prevRenderS = DoubleArray(16)
    private val prevRenderX = DoubleArray(16)
    private val prevRenderYaw = DoubleArray(16)
    private val prevRenderJumpY = DoubleArray(16)
    @Volatile private var hasPrevRenderPoses = false
    @Volatile private var lastInterpAlpha = 1.0
    private var onOnlineFinishCallback: ((finishMillis: Long, topSpeedKmh: Int) -> Unit)? = null
    private var activeCareerId: String? = null
    private var activeNightCupStageIdx: Int? = null
    private var lastRoamDuelWinRewardTick = -999
    private var viewpointHoldSec = 0.0
    private var viewpointToastUntilSec = -1.0
    private var activeViewpointMsg: String? = null
    private var ghostBuilder: EmberGhostBuilder? = null
    private var ghostPlayer: EmberGhostPlayer? = null
    private var replayPlayer: EmberGhostPlayer? = null
    private val rewindBuffer = ArrayDeque<EmberRunSnapshot>(10)
    private var rewindsRemaining = 4
    private var lastSnapshotTick = -60
    private var lastCalloutTickSeen = -1
    private var lastExitEventSeen = -1
    private var lastBridgeJointSeen = -1
    private var lastGearShiftSeen = -1
    private var lastLiftSeen = -1
    private var lastLandingTickSeen = -1
    private var prevCheckpointCount = 0
    private var splitDisplayUntilSec = -1.0

    // Rolling 5-second finish replay buffer + Full-Run Replay Timeline (10 Hz)
    private val finishReplayFrames = ArrayDeque<Pair<Double, List<EmberRenderCarPose>>>(90)
    private val fullReplayFrames = ArrayList<Pair<Double, List<EmberRenderCarPose>>>(600)
    private var replayCursorFrac = 0.0
    private var activeFullReplayTimeline = false
    private var finishReplayCursor = 0
    private var finishReplayStartNs = 0L
    private var activeFinishReplayMode = false
    private val roadCacheByKey = HashMap<String, List<RoadNode>>()

    private var activePaceCalls: List<EmberPaceCall> = emptyList()
    private var lastSpokenPaceId = -1
    private var subtitleUntilSec = -1.0
    private var usedServiceParkForRun = false
    private var customTuneSavedFlag = false
    private var tookBreakwaterRampFlag = false
    private var tookBreakwaterFlatFlag = false
    private var lastContextApplied: EmberMusicContext? = null

    private var lastFrameTickNs = 0L
    private var accumulatorSec = 0.0
    private var countdownRemainingSec = 0.0
    private var introSweepSec = 0.0
    private var windowHasFocus = true
    private var activityResumed = true
    private var prevBrakeSoundHaptic = false
    private var prevBoostState = false
    private var lastImpactRemaining = 0.0
    private var lastHitTickSeen = -999
    private var lastAbilityTriggerTickSeen = -999
    private var lastCountdownBeepSec = 0
    private var lastPassedRivalIds = HashSet<Int>()
    private var crashFlashLevel = 0f
    private var maxSpeedObservedKmh = 0
    private var lastHudPublishNs = 0L
    private var sabotageLastTriggerNs = 0L
    private var spectateCarIdx = 0
    private var activeTotdRun = false
    private var activeBendShowcase = false

    fun todayUtcDateKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    lateinit var glRenderer: EmberGlRenderer
        private set

    init {
        activeRun = buildMenuPreviewRun(0, EmberMode.RACE, 1, 4)
        _ui.update { it.copy(totdSpec = EmberEngine.trackOfDayForDate(todayUtcDateKey())) }
        glRenderer = EmberGlRenderer(context) { perf ->
            _ui.update { it.copy(perf = perf) }
        }
        glRenderer.onBeforeFrameDraw = ::stepFrameSync
        glRenderer.onNameTagsUpdated = { _nameTags.value = it }

        viewModelScope.launch {
            storage.settingsFlow.collect { s ->
                val needsMenuRebuild = latestSettings.raceCarCount != s.raceCarCount ||
                    latestSettings.selectedCarId != s.selectedCarId ||
                    latestSettings.paintIndex != s.paintIndex ||
                    latestSettings.decalId != s.decalId ||
                    latestSettings.wheelId != s.wheelId ||
                    latestSettings.bodyKitId != s.bodyKitId ||
                    latestSettings.weather != s.weather ||
                    latestSettings.timeOfDay != s.timeOfDay ||
                    latestSettings.selectedCustomTrackId != s.selectedCustomTrackId ||
                    latestSettings.reversedTrack != s.reversedTrack ||
                    latestSettings.mirroredTrack != s.mirroredTrack
                latestSettings = s
                if (syncedLocalTracksRef != s.localMusicTracks ||
                    syncedTrackIndex != s.currentMusicTrackIndex ||
                    syncedShuffle != s.musicShuffle ||
                    syncedRepeatName != s.musicRepeatMode
                ) {
                    syncedLocalTracksRef = s.localMusicTracks
                    syncedTrackIndex = s.currentMusicTrackIndex
                    syncedShuffle = s.musicShuffle
                    syncedRepeatName = s.musicRepeatMode
                    playlistQueue.restore(
                        list = s.localMusicTracks,
                        selectedIndex = s.currentMusicTrackIndex,
                        shuffleEnabled = s.musicShuffle,
                        repeat = EmberRepeatMode.fromName(s.musicRepeatMode),
                    )
                }
                val titleNow = resolvedCurrentMusicTitle(s)
                synchronized(stateLock) {
                    val phase = _ui.value.phase
                    if (needsMenuRebuild && (phase == EmberScreenPhase.MENU || phase == EmberScreenPhase.GARAGE || phase == EmberScreenPhase.TRACK_EDITOR || phase == EmberScreenPhase.TOTD_HUB || phase == EmberScreenPhase.LAN_HUB)) {
                        val cur = _ui.value
                        activeRun = buildMenuPreviewRun(cur.trackIndex, cur.mode, cur.level, s.raceCarCount, s.selectedCarId)
                        _ui.update {
                            it.copy(
                                settings = s,
                                selectedCarId = s.selectedCarId,
                                totalCars = activeRun.cars.size,
                                customTrackName = activeCustomTrackConfig()?.name,
                                laps = activeRun.laps,
                                totalDistanceMeters = activeRun.totalDistance,
                                remainingMeters = activeRun.t.len,
                                reversedTrack = s.reversedTrack,
                                mirroredTrack = s.mirroredTrack,
                                currentMusicTitle = titleNow,
                            )
                        }
                        pushRenderSnapshotLocked(isPortrait = true)
                    } else {
                        _ui.update {
                            it.copy(
                                settings = s,
                                selectedCarId = s.selectedCarId,
                                reversedTrack = s.reversedTrack,
                                mirroredTrack = s.mirroredTrack,
                                currentMusicTitle = titleNow,
                            )
                        }
                    }
                    syncAudioAndMusicLocked(activeRun, sfxActive = phase == EmberScreenPhase.RACING && countdownRemainingSec <= 0.0, boostActive = false)
                }
            }
        }
        localMusicPlayer.onRequestAutoAdvance = { handleLocalTrackAutoAdvance() }
        localMusicPlayer.onTrackLoadError = { badUri -> removeInvalidLocalTrack(badUri) }
        viewModelScope.launch {
            lanManager.discoveredHosts.collect { hosts ->
                _ui.update { it.copy(discoveredLanHosts = hosts) }
            }
        }
        viewModelScope.launch {
            lanManager.status.collect { lStatus ->
                handleLanStatusUpdate(lStatus)
            }
        }
        audioEngine.start()
        controlState.onTouchStateChanged = {
            _ui.update { cur ->
                cur.copy(
                    leftHeld = controlState.uiLeftHeld,
                    rightHeld = controlState.uiRightHeld,
                    brakeHeld = controlState.uiBrakeHeld,
                    boostHeld = controlState.uiBoostHeld,
                    gasHeld = controlState.uiGasHeld,
                    handbrakeHeld = controlState.uiHandbrakeHeld,
                    lookBackHeld = controlState.uiLookBackHeld,
                    analogSteerVal = controlState.uiAnalogSteer,
                    p2LeftHeld = controlState.uiP2LeftHeld,
                    p2RightHeld = controlState.uiP2RightHeld,
                    p2BrakeHeld = controlState.uiP2BrakeHeld,
                    p2BoostHeld = controlState.uiP2BoostHeld,
                )
            }
        }
        synchronized(stateLock) {
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    private fun activeCustomTrackConfig(): EmberCustomTrackConfig? {
        val selId = latestSettings.selectedCustomTrackId
        if (selId.isEmpty()) return null
        return latestSettings.customTracks.firstOrNull { it.id == selId }
    }

    private fun resolvedWeather(): EmberWeather =
        EmberWeather.entries.firstOrNull { it.name == latestSettings.weather } ?: EmberWeather.CLEAR

    private fun resolvedTimeOfDay(): EmberTimeOfDay =
        EmberTimeOfDay.entries.firstOrNull { it.name == latestSettings.timeOfDay } ?: EmberTimeOfDay.SUNSET

    private fun resolvedBodyKit(): EmberBodyKit =
        EmberBodyKit.entries.firstOrNull { it.id == latestSettings.bodyKitId } ?: EmberBodyKit.STOCK

    private fun resolvedCameraMode(): EmberCameraMode =
        EmberCameraMode.entries.firstOrNull { it.name == latestSettings.cameraMode }
            ?: if (latestSettings.farCamera) EmberCameraMode.FAR else EmberCameraMode.CLOSE

    private fun resolvedColorBlind(): EmberColorBlindMode =
        EmberColorBlindMode.entries.firstOrNull { it.name == latestSettings.colorBlindMode } ?: EmberColorBlindMode.OFF

    private fun resolvedQualityTier(): EmberQualityTier =
        EmberQualityTier.entries.firstOrNull { it.name == latestSettings.qualityTier }
            ?: if (latestSettings.fps30Cap) EmberQualityTier.LOW else EmberQualityTier.MEDIUM

    private fun resolvedTrafficDensity(): EmberTrafficDensity =
        EmberTrafficDensity.entries.firstOrNull { it.name == latestSettings.trafficDensity } ?: EmberTrafficDensity.MEDIUM

    private fun resolvedPatrolAggression(): EmberPatrolAggression =
        EmberPatrolAggression.entries.firstOrNull { it.name == latestSettings.patrolAggression } ?: EmberPatrolAggression.STANDARD

    fun syncGlobalSettings(hapticsEnabled: Boolean, globalReducedMotion: Boolean) {
        hapticsGlobalEnabled = hapticsEnabled
        val merged = latestSettings.copy(reducedMotion = latestSettings.reducedMotion || globalReducedMotion)
        latestSettings = merged
        _ui.update { it.copy(hapticsAllowed = hapticsEnabled, settings = merged) }
    }

    fun selectMode(mode: EmberMode) {
        synchronized(stateLock) {
            val st = _ui.value
            activeCareerId = null
            activeRun = buildMenuPreviewRun(st.trackIndex, mode, st.level, latestSettings.raceCarCount)
            wheelAngles.fill(0f)
            _ui.update {
                it.copy(
                    mode = mode,
                    duelPlayer = 1,
                    player1FinishMillis = 0L,
                    player2FinishMillis = 0L,
                    totalCars = activeRun.cars.size,
                    laps = activeRun.laps,
                    totalDistanceMeters = activeRun.totalDistance,
                    remainingMeters = activeRun.t.len,
                    activeCareerEventId = null,
                )
            }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun cycleTrack(delta: Int) {
        synchronized(stateLock) {
            updateSetting { it.copy(selectedCustomTrackId = "") }
            val nextTrack = ((_ui.value.trackIndex + delta) + EmberEngine.tracks.size) % EmberEngine.tracks.size
            activeRun = buildMenuPreviewRun(nextTrack, _ui.value.mode, _ui.value.level, latestSettings.raceCarCount)
            wheelAngles.fill(0f)
            _ui.update {
                it.copy(
                    trackIndex = nextTrack,
                    customTrackName = null,
                    laps = activeRun.laps,
                    totalDistanceMeters = activeRun.totalDistance,
                    remainingMeters = activeRun.t.len,
                    routeMapPoints = sampleNormalizedRoute(activeRun.road, activeRun.t.len),
                )
            }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun selectBreakwaterSprint() {
        val preset = when {
            resolvedTimeOfDay() == EmberTimeOfDay.NIGHT -> 2
            resolvedWeather() == EmberWeather.RAIN -> 1
            else -> 0
        }
        selectBreakwaterPreset(preset)
    }

    fun selectBreakwaterPreset(preset: Int) {
        val p = preset.coerceIn(0, 2)
        val targetMode = if (p == 1) EmberMode.TIME else EmberMode.RACE
        val targetWeather = if (p == 0) EmberWeather.CLEAR.name else EmberWeather.RAIN.name
        val targetTime = when (p) {
            2 -> EmberTimeOfDay.NIGHT.name
            1 -> EmberTimeOfDay.DUSK.name
            else -> EmberTimeOfDay.SUNSET.name
        }
        updateSetting {
            it.copy(
                selectedCustomTrackId = "",
                weather = targetWeather,
                timeOfDay = targetTime,
                reversedTrack = false,
                mirroredTrack = false,
            )
        }
        synchronized(stateLock) {
            val idx = EmberEngine.BREAKWATER_TRACK_ID
            activeRun = buildMenuPreviewRun(idx, targetMode, _ui.value.level, latestSettings.raceCarCount)
            wheelAngles.fill(0f)
            _ui.update {
                it.copy(
                    trackIndex = idx,
                    mode = targetMode,
                    customTrackName = null,
                    reversedTrack = false,
                    mirroredTrack = false,
                    laps = activeRun.laps,
                    totalDistanceMeters = activeRun.totalDistance,
                    remainingMeters = activeRun.totalDistance,
                    routeMapPoints = sampleNormalizedRoute(activeRun.road, activeRun.t.len),
                )
            }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun skipIntroSweep() {
        synchronized(stateLock) {
            if (introSweepSec > 0.0) {
                introSweepSec = 0.0
                if (countdownRemainingSec > 2.0) countdownRemainingSec = 2.0
            }
        }
    }

    fun selectLevel(level: Int) {
        val lvl = level.coerceIn(0, 2)
        updateSetting { cur ->
            val updatedMap = cur.perPresetRules.toMutableMap()
            val prevRule = updatedMap[cur.controlPreset] ?: EmberPresetRules(lvl, cur.trafficDensity, cur.patrolAggression)
            updatedMap[cur.controlPreset] = prevRule.copy(rivalSkill = lvl)
            cur.copy(perPresetRules = updatedMap)
        }
        synchronized(stateLock) {
            activeRun = buildMenuPreviewRun(_ui.value.trackIndex, _ui.value.mode, lvl, latestSettings.raceCarCount)
            _ui.update { it.copy(level = lvl) }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun cycleTrafficDensity() {
        val list = EmberTrafficDensity.entries
        val cur = resolvedTrafficDensity()
        val next = list[(list.indexOf(cur) + 1) % list.size]
        updateSetting { s ->
            val map = s.perPresetRules.toMutableMap()
            val curRule = map[s.controlPreset] ?: EmberPresetRules(_ui.value.level, next.name, s.patrolAggression)
            map[s.controlPreset] = curRule.copy(trafficDensity = next.name)
            s.copy(trafficDensity = next.name, perPresetRules = map)
        }
    }

    fun cyclePatrolAggression() {
        val list = EmberPatrolAggression.entries
        val cur = resolvedPatrolAggression()
        val next = list[(list.indexOf(cur) + 1) % list.size]
        updateSetting { s ->
            val map = s.perPresetRules.toMutableMap()
            val curRule = map[s.controlPreset] ?: EmberPresetRules(_ui.value.level, s.trafficDensity, next.name)
            map[s.controlPreset] = curRule.copy(patrolAggression = next.name)
            s.copy(patrolAggression = next.name, perPresetRules = map)
        }
    }

    fun randomizeEnduranceSeed() {
        val newSeed = ((SystemClock.elapsedRealtimeNanos() % 899999L) + 100000L).toInt()
        updateSetting { it.copy(enduranceSeed = newSeed) }
    }

    fun setEnduranceSeed(rawSeed: String) {
        val parsed = rawSeed.filter { it.isDigit() }.take(6).toIntOrNull()?.coerceIn(100, 999999) ?: return
        updateSetting { it.copy(enduranceSeed = parsed) }
    }

    fun triggerImpromptuDuel() {
        synchronized(stateLock) {
            val r = activeRun
            if (r.mode != EmberMode.OPEN_ROAM && r.mode != EmberMode.LONG_DRIVE) return
            if (r.roamDuel.active) return
            val player = r.cars.firstOrNull() ?: return
            val candidate = r.cars.drop(1).filter { !it.isPolice && !it.eliminated && it.index !in r.roamDuel.challengedCarIndices }
                .minByOrNull { abs(it.s - player.s) } ?: return
            val gap = abs(candidate.s - player.s)
            if (gap > 115.0) return
            r.roamDuel.apply {
                active = true
                targetCarIndex = candidate.index
                rivalName = candidate.rivalName ?: candidate.spec.name
                playerAccumS = 0.0
                rivalAccumS = 0.0
                leadMeters = 0.0
                holdSec = 0.0
                suspended = false
                finishedWon = null
                resultNote = "HOLD +150m LEAD FOR 2.0s!"
                challengedCarIndices += candidate.index
            }
            r.calloutText = "STREET DUEL VS ${r.roamDuel.rivalName.uppercase()}!"
            r.calloutTick = r.tick
            publishHudLocked(SystemClock.elapsedRealtimeNanos(), force = true)
        }
    }

    fun startNightCupStage(stageIdx: Int) {
        val stg = EmberM3Systems.nightCupStages.getOrNull(stageIdx.coerceIn(0, EmberM3Systems.nightCupStages.lastIndex)) ?: return
        activeCareerId = null
        activeTotdRun = false
        activeNightCupStageIdx = stg.stageIndex
        onOnlineFinishCallback = null
        updateSetting {
            it.copy(
                selectedCustomTrackId = "",
                weather = stg.weather.name,
                timeOfDay = stg.timeOfDay.name,
                reversedTrack = stg.reversed,
                mirroredTrack = stg.mirrored,
            )
        }
        _ui.update { it.copy(trackIndex = stg.trackId, mode = EmberMode.RACE, activeNightCupStage = stg.stageIndex) }
        startFreshRun(
            track = stg.trackId,
            mode = EmberMode.RACE,
            level = _ui.value.level,
            duelTurn = 1,
            p1Millis = 0L,
            carCount = latestSettings.raceCarCount,
            overrideReversed = stg.reversed,
            overrideMirrored = stg.mirrored,
            overrideWeather = stg.weather,
            overrideTimeOfDay = stg.timeOfDay,
            overrideLaps = 2,
        )
    }

    fun selectCarCount(carCount: Int) {
        val clamped = carCount.coerceIn(2, 6)
        updateSetting { it.copy(raceCarCount = clamped) }
        synchronized(stateLock) {
            if (_ui.value.phase == EmberScreenPhase.MENU) {
                activeRun = buildMenuPreviewRun(_ui.value.trackIndex, _ui.value.mode, _ui.value.level, clamped)
                wheelAngles.fill(0f)
                _ui.update { it.copy(totalCars = activeRun.cars.size) }
                pushRenderSnapshotLocked(isPortrait = true)
            }
        }
    }

    fun selectLaps(laps: Int) {
        val clamped = laps.coerceIn(0, 5)
        updateSetting { it.copy(selectedLaps = clamped) }
        synchronized(stateLock) {
            if (_ui.value.phase == EmberScreenPhase.MENU) {
                val st = _ui.value
                activeRun = buildMenuPreviewRun(st.trackIndex, st.mode, st.level, latestSettings.raceCarCount)
                wheelAngles.fill(0f)
                _ui.update {
                    it.copy(
                        laps = activeRun.laps,
                        totalDistanceMeters = activeRun.totalDistance,
                        remainingMeters = activeRun.totalDistance,
                    )
                }
                pushRenderSnapshotLocked(isPortrait = true)
            }
        }
    }

    fun openGarage() {
        applyPlaylistForContext(EmberMusicContext.GARAGE)
        _ui.update { it.copy(phase = EmberScreenPhase.GARAGE) }
    }
    fun closeGarage() { _ui.update { it.copy(phase = EmberScreenPhase.MENU) } }

    fun openTouchLayoutEditor() { _ui.update { it.copy(phase = EmberScreenPhase.TOUCH_EDITOR) } }
    fun closeTouchLayoutEditor() { _ui.update { it.copy(phase = EmberScreenPhase.CONTROLS) } }

    fun openRallyServicePark() { _ui.update { it.copy(phase = EmberScreenPhase.RALLY_SERVICE) } }
    fun closeRallyServicePark() { _ui.update { it.copy(phase = EmberScreenPhase.MENU) } }

    fun confirmRallyServiceStart() {
        usedServiceParkForRun = true
        val st = _ui.value
        startFreshRun(st.trackIndex, EmberMode.RALLY, st.level, duelTurn = 1, p1Millis = 0L, carCount = 1)
    }

    fun applyRallyRepair(part: String) {
        val dmg = latestSettings.rallyDamage
        if (dmg.serviceMinutesLeft < 5) return
        val costMin = 10.coerceAtMost(dmg.serviceMinutesLeft)
        val fixed = when (part) {
            "engine" -> dmg.copy(enginePct = (dmg.enginePct + 28).coerceAtMost(100), serviceMinutesLeft = dmg.serviceMinutesLeft - costMin)
            "gearbox" -> dmg.copy(gearboxPct = (dmg.gearboxPct + 30).coerceAtMost(100), serviceMinutesLeft = dmg.serviceMinutesLeft - costMin)
            "suspension" -> dmg.copy(suspensionPct = (dmg.suspensionPct + 32).coerceAtMost(100), serviceMinutesLeft = dmg.serviceMinutesLeft - costMin)
            "brakes" -> dmg.copy(brakesPct = (dmg.brakesPct + 35).coerceAtMost(100), serviceMinutesLeft = dmg.serviceMinutesLeft - costMin)
            "tyres" -> dmg.copy(tyresPct = 100, serviceMinutesLeft = dmg.serviceMinutesLeft - costMin)
            "body" -> dmg.copy(bodyPct = (dmg.bodyPct + 35).coerceAtMost(100), serviceMinutesLeft = dmg.serviceMinutesLeft - costMin)
            else -> return
        }
        updateSetting { it.copy(rallyDamage = fixed) }
    }

    fun resetRallyDamageForNewChampionship() {
        updateSetting { it.copy(rallyDamage = EmberRallyDamageState()) }
    }

    fun markCustomTuneSaved() {
        customTuneSavedFlag = true
        updateSetting { s ->
            if ("ach_first_tune" in s.achievementIds) s else {
                val spec = EmberAchievements.all.firstOrNull { it.id == "ach_first_tune" }
                s.copy(
                    achievementIds = s.achievementIds + "ach_first_tune",
                    achievementProgress = s.achievementProgress + ("ach_first_tune" to 1),
                    xp = s.xp + (spec?.rewardXp ?: 100),
                    credits = s.credits + (spec?.rewardCredits ?: 150),
                )
            }
        }
    }

    fun adjustLookYaw(deltaDeg: Float) {
        if (!latestSettings.lookAroundEnabled || _ui.value.phase != EmberScreenPhase.RACING) return
        _ui.update { it.copy(lookYawOffsetDeg = (it.lookYawOffsetDeg + deltaDeg).coerceIn(-85f, 85f)) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun releaseLookYaw() {
        if (!latestSettings.lookAroundAutoRecenter) return
        if (kotlin.math.abs(_ui.value.lookYawOffsetDeg) > 0.1f) {
            _ui.update { it.copy(lookYawOffsetDeg = 0f) }
            synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
        }
    }

    fun toggleReplayPause() {
        _ui.update { it.copy(replayPaused = !it.replayPaused) }
    }

    fun cycleReplaySpeed() {
        val speeds = floatArrayOf(0.25f, 0.5f, 1.0f, 2.0f)
        val cur = _ui.value.replaySpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - cur) < 0.05f }.coerceAtLeast(2)
        _ui.update { it.copy(replaySpeed = speeds[(idx + 1) % speeds.size]) }
    }

    fun seekReplay(frac: Float) {
        val clamped = frac.coerceIn(0f, 0.999f)
        synchronized(stateLock) {
            replayCursorFrac = clamped.toDouble()
            if (activeFullReplayTimeline && fullReplayFrames.isNotEmpty()) {
                val idx = (clamped * (fullReplayFrames.size - 1)).toInt().coerceIn(0, fullReplayFrames.lastIndex)
                val (tSec, poses) = fullReplayFrames[idx]
                submitReplayPosesLocked(tSec, poses)
            }
        }
        _ui.update { it.copy(replayProgressFrac = clamped) }
    }

    fun cycleReplayCam() {
        val modes = EmberReplayCamMode.entries
        val cur = _ui.value.replayCamMode
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        _ui.update { it.copy(replayCamMode = next) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun updatePhotoFlyCamera(
        orbitDeg: Float = _ui.value.photoOrbitDeg,
        zoom: Float = _ui.value.photoZoom,
        heightOffsetM: Float = _ui.value.photoHeightOffsetM,
        tiltDeg: Float = _ui.value.photoTiltDeg,
        fovDeg: Float = _ui.value.photoFovDeg,
        exposureEv: Float = _ui.value.photoExposureEv,
    ) {
        _ui.update {
            it.copy(
                photoOrbitDeg = orbitDeg.coerceIn(-180f, 180f),
                photoZoom = zoom.coerceIn(0.55f, 2.2f),
                photoHeightOffsetM = heightOffsetM.coerceIn(-0.6f, 4.0f),
                photoTiltDeg = tiltDeg.coerceIn(-20f, 20f),
                photoFovDeg = fovDeg.coerceIn(22f, 75f),
                photoExposureEv = exposureEv.coerceIn(-0.8f, 0.9f),
            )
        }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun saveCleanPhotoFromView(surfaceView: SurfaceView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || surfaceView.width <= 0 || surfaceView.height <= 0) {
            _ui.update { it.copy(photoSaveNote = "Photo capture requires active 3D surface") }
            return
        }
        val bmp = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(
            surfaceView,
            bmp,
            { result ->
                if (result == PixelCopy.SUCCESS) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val savedPath = persistBitmapToGalleryOrApp(bmp)
                        bmp.recycle()
                        _ui.update { it.copy(photoSaveNote = savedPath ?: "Failed writing PNG") }
                    }
                } else {
                    bmp.recycle()
                    _ui.update { it.copy(photoSaveNote = "Couldn't save photo") }
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    private fun persistBitmapToGalleryOrApp(bmp: Bitmap): String? = runCatching {
        val filename = "EmberPass_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/EmberPass")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                return@runCatching "Saved to Pictures/EmberPass/$filename"
            }
        }
        val dir = java.io.File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "EmberPass").apply { mkdirs() }
        val file = java.io.File(dir, filename)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        "Saved photo: ${file.name}"
    }.getOrNull()

    fun saveNamedPlaylist(name: String, assignCtx: EmberMusicContext?) {
        val clean = name.trim().ifEmpty { "My Mix" }.take(24)
        val uris = latestSettings.localMusicTracks.map { it.uri }
        if (uris.isEmpty()) return
        val newPl = EmberMusicPlaylist(id = "pl_${UUID.randomUUID().toString().take(8)}", name = clean, trackUris = uris)
        updateSetting { s ->
            val updated = (s.musicPlaylists.filter { it.name != clean } + newPl).take(10)
            when (assignCtx) {
                EmberMusicContext.GARAGE -> s.copy(musicPlaylists = updated, garagePlaylistId = newPl.id)
                EmberMusicContext.RACE -> s.copy(musicPlaylists = updated, racePlaylistId = newPl.id)
                EmberMusicContext.RESULTS -> s.copy(musicPlaylists = updated, resultsPlaylistId = newPl.id)
                null -> s.copy(musicPlaylists = updated)
            }
        }
        _ui.update { it.copy(musicStatusNote = "Saved playlist '$clean'") }
    }

    fun applyPlaylistForContext(ctx: EmberMusicContext) {
        val s = latestSettings
        val targetId = when (ctx) {
            EmberMusicContext.GARAGE -> s.garagePlaylistId
            EmberMusicContext.RACE -> s.racePlaylistId
            EmberMusicContext.RESULTS -> s.resultsPlaylistId
        }
        val prevCtx = lastContextApplied
        lastContextApplied = ctx
        if (targetId.isEmpty() || !s.useCustomMusic) return
        val pl = s.musicPlaylists.firstOrNull { it.id == targetId } ?: return
        val filtered = s.localMusicTracks.filter { it.uri in pl.trackUris }
        if (filtered.isEmpty()) return
        // Preserve song position cleanly if playlist matches unchanged across transitions
        val curUri = playlistQueue.currentTrack?.uri
        if (prevCtx != null && curUri != null && filtered.any { it.uri == curUri }) return
        synchronized(stateLock) {
            playlistQueue.restore(filtered, 0, s.musicShuffle, EmberRepeatMode.fromName(s.musicRepeatMode))
        }
        playlistQueue.currentTrack?.let { localMusicPlayer.playTrack(it.uri, crossfadeMs = 950L, forceRestart = false) }
    }

    fun openCareerHub() { _ui.update { it.copy(phase = EmberScreenPhase.CAREER_HUB) } }
    fun closeCareerHub() { _ui.update { it.copy(phase = EmberScreenPhase.MENU) } }

    fun openTrackEditor() { _ui.update { it.copy(phase = EmberScreenPhase.TRACK_EDITOR) } }
    fun closeTrackEditor() { _ui.update { it.copy(phase = EmberScreenPhase.MENU) } }

    fun openTotdHub() {
        _ui.update {
            it.copy(
                phase = EmberScreenPhase.TOTD_HUB,
                totdSpec = EmberEngine.trackOfDayForDate(todayUtcDateKey()),
            )
        }
    }

    fun closeTotdHub() { _ui.update { it.copy(phase = EmberScreenPhase.MENU) } }

    fun openLanHub() {
        lanManager.startDiscovery()
        _ui.update { it.copy(phase = EmberScreenPhase.LAN_HUB) }
    }

    fun closeLanHub() {
        lanManager.stopDiscovery()
        _ui.update { it.copy(phase = EmberScreenPhase.MENU) }
    }

    fun startLanHost(displayName: String, trackId: Int, matchMode: EmberLanMatchMode) {
        val safeTrack = trackId.coerceIn(0, EmberEngine.FOUNDRY_TRACK_ID)
        lanManager.startHosting(
            displayName = displayName,
            carId = latestSettings.selectedCarId,
            trackId = safeTrack,
            matchMode = matchMode,
        )
    }

    fun launchHostedLanMatch() {
        lanManager.launchHostedLanMatch()
    }

    fun joinLanHost(hostIp: String, port: Int, inviteCode: String, displayName: String, asSpectator: Boolean) {
        lanManager.joinSession(
            hostIp = hostIp,
            port = port,
            inviteCode = inviteCode,
            displayName = displayName,
            carId = latestSettings.selectedCarId,
            asSpectator = asSpectator,
        )
    }

    fun sendLanPrivateDuelInvite() {
        lanManager.sendPrivateDuelInvite()
    }

    fun respondLanPrivateDuelInvite(accepted: Boolean) {
        lanManager.respondPrivateDuelInvite(accepted)
    }

    fun requestLanRematch() {
        lanManager.requestRematch()
    }

    fun exitLanSession() {
        lanManager.closeSession(notify = true)
        lastLanLaunchNonce = 0L
        _ui.update {
            it.copy(
                phase = EmberScreenPhase.MENU,
                isLanSession = false,
                lanOutcome = null,
                lanIncomingDuelFrom = null,
                lanPrivateDuelAccepted = false,
                lanRematchRequestedByLocal = false,
                lanRematchRequestedByRemote = false,
            )
        }
    }

    private fun handleLanStatusUpdate(lStatus: EmberLanStatus) {
        when (lStatus) {
            is EmberLanStatus.ActiveMatch -> {
                val peer = if (lStatus.role == EmberLanRole.HOST) lStatus.remoteGuest else lStatus.remoteHost
                val outcome = EmberLanRules.resolveOutcome(
                    hostFinishMs = lStatus.remoteHost.finishMillis,
                    guestFinishMs = lStatus.remoteGuest.finishMillis,
                    hostForfeited = lStatus.remoteHost.forfeited,
                    guestForfeited = lStatus.remoteGuest.forfeited,
                    hostName = lStatus.remoteHost.name,
                    guestName = lStatus.remoteGuest.name,
                )
                val shouldLaunch = lStatus.launchNonce != 0L && lStatus.launchNonce != lastLanLaunchNonce
                if (shouldLaunch) {
                    lastLanLaunchNonce = lStatus.launchNonce
                    lanFinishSent = false
                    lanPoseTickCounter = 0
                    lanLastHostPoseNs = 0L
                    lanLastGuestPoseNs = 0L
                    val mode = if (lStatus.matchMode == EmberLanMatchMode.LAN_ROAM_DUEL) EmberMode.OPEN_ROAM else EmberMode.TIME
                    _ui.update {
                        it.copy(
                            lanStatus = lStatus,
                            isLanSession = true,
                            lanRole = lStatus.role,
                            lanMatchMode = lStatus.matchMode,
                            lanPeerName = peer.name,
                            lanOutcome = null,
                            lanIncomingDuelFrom = lStatus.incomingDuelOfferFrom,
                            lanPrivateDuelAccepted = lStatus.activePrivateDuelAccepted,
                            lanRematchRequestedByLocal = lStatus.rematchRequestedByLocal,
                            lanRematchRequestedByRemote = lStatus.rematchRequestedByRemote,
                            trackIndex = lStatus.trackId.coerceIn(0, EmberEngine.FOUNDRY_TRACK_ID),
                            mode = mode,
                        )
                    }
                    lanManager.stopDiscovery()
                    startFreshRun(
                        track = lStatus.trackId.coerceIn(0, EmberEngine.FOUNDRY_TRACK_ID),
                        mode = mode,
                        level = 1,
                        duelTurn = 1,
                        p1Millis = 0L,
                        carCount = if (mode == EmberMode.OPEN_ROAM) 2 else 1,
                        isOnline = false,
                        overrideLaps = 1,
                    )
                } else {
                    val nowNsLan = SystemClock.elapsedRealtimeNanos()
                    val prevSt = _ui.value.lanStatus as? EmberLanStatus.ActiveMatch
                    if (prevSt == null || prevSt.remoteHost.s != lStatus.remoteHost.s || prevSt.remoteHost.x != lStatus.remoteHost.x || prevSt.remoteHost.v != lStatus.remoteHost.v) {
                        lanLastHostPoseNs = nowNsLan
                    }
                    if (prevSt == null || prevSt.remoteGuest.s != lStatus.remoteGuest.s || prevSt.remoteGuest.x != lStatus.remoteGuest.x || prevSt.remoteGuest.v != lStatus.remoteGuest.v) {
                        lanLastGuestPoseNs = nowNsLan
                    }
                    val peerForfeited = lStatus.remoteHost.forfeited || lStatus.remoteGuest.forfeited
                    _ui.update { cur ->
                        val nextPhase = if ((outcome.finished && peerForfeited && cur.phase == EmberScreenPhase.RACING) ||
                            (lStatus.role == EmberLanRole.SPECTATOR && outcome.finished && cur.phase == EmberScreenPhase.RACING)
                        ) EmberScreenPhase.RESULT else cur.phase
                        cur.copy(
                            phase = nextPhase,
                            lanStatus = lStatus,
                            lanOutcome = if (outcome.finished) outcome else cur.lanOutcome,
                            lanIncomingDuelFrom = lStatus.incomingDuelOfferFrom,
                            lanPrivateDuelAccepted = lStatus.activePrivateDuelAccepted,
                            lanRematchRequestedByLocal = lStatus.rematchRequestedByLocal,
                            lanRematchRequestedByRemote = lStatus.rematchRequestedByRemote,
                            lanPeerName = peer.name,
                        )
                    }
                }
            }
            else -> {
                _ui.update { it.copy(lanStatus = lStatus) }
            }
        }
    }

    fun toggleReversedTrack() {
        updateSetting { it.copy(reversedTrack = !it.reversedTrack) }
    }

    fun toggleMirroredTrack() {
        updateSetting { it.copy(mirroredTrack = !it.mirroredTrack) }
    }

    fun startTotdAttempt(): Boolean {
        val spec = EmberEngine.trackOfDayForDate(todayUtcDateKey())
        val curRec = latestSettings.totdRecord
        val used = if (curRec.dateKey == spec.dateKey) curRec.attemptsUsed else 0
        if (used >= spec.maxAttempts) return false
        updateSetting { s ->
            val rec = if (s.totdRecord.dateKey == spec.dateKey) s.totdRecord else EmberTotdAttemptRecord(spec.dateKey)
            s.copy(
                weather = spec.weather.name,
                timeOfDay = spec.timeOfDay.name,
                totdRecord = rec.copy(dateKey = spec.dateKey, attemptsUsed = rec.attemptsUsed + 1),
            )
        }
        activeCareerId = null
        activeTotdRun = true
        onOnlineFinishCallback = null
        startFreshRun(
            track = 0,
            mode = EmberMode.TIME,
            level = 1,
            duelTurn = 1,
            p1Millis = 0L,
            carCount = 1,
            isOnline = false,
            overrideCustomCfg = spec.config,
            overrideReversed = spec.reversed,
            overrideMirrored = spec.mirrored,
            overrideWeather = spec.weather,
            overrideTimeOfDay = spec.timeOfDay,
            overrideLaps = 1,
        )
        return true
    }

    fun startSpectateMode() {
        activeCareerId = null
        activeTotdRun = false
        spectateCarIdx = 0
        onOnlineFinishCallback = null
        startFreshRun(
            track = _ui.value.trackIndex,
            mode = EmberMode.SPECTATE_SABOTAGE,
            level = _ui.value.level,
            duelTurn = 1,
            p1Millis = 0L,
            carCount = 5,
            isOnline = false,
        )
    }

    fun cycleSpectateCamera(delta: Int) {
        synchronized(stateLock) {
            val size = activeRun.cars.size.coerceAtLeast(1)
            spectateCarIdx = ((spectateCarIdx + delta) + size) % size
            _ui.update { it.copy(spectateFocusCarIndex = spectateCarIdx) }
            pushRenderSnapshotLocked(isPortrait = false)
        }
    }

    fun triggerLocalSabotage(kind: EmberSabotageKind): Boolean {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        if (nowNs - sabotageLastTriggerNs < 5_000_000_000L) return false
        sabotageLastTriggerNs = nowNs
        synchronized(stateLock) {
            EmberEngine.triggerSabotage(activeRun, kind, "SPECTATOR")
            audioEngine.speakCommentator("Sabotage triggered! ${kind.label}!")
            pushRenderSnapshotLocked(isPortrait = false)
            publishHudLocked(nowNs, force = true)
        }
        return true
    }

    fun applyRemoteSabotage(kindId: String, callerName: String) {
        val kind = EmberSabotageKind.entries.firstOrNull { it.id == kindId } ?: return
        synchronized(stateLock) {
            if (_ui.value.phase != EmberScreenPhase.RACING) return
            EmberEngine.triggerSabotage(activeRun, kind, callerName)
            audioEngine.speakCommentator("Friend spectator dropped ${kind.label}!")
            pushRenderSnapshotLocked(isPortrait = false)
            publishHudLocked(SystemClock.elapsedRealtimeNanos(), force = true)
        }
    }

    fun completeRelayHandover() {
        synchronized(stateLock) {
            activeRun.relayHandoverPending = false
            countdownRemainingSec = if (latestSettings.reducedMotion) 0.0 else 1.5
            lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
            accumulatorSec = 0.0
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RACING,
                    isRelayHandover = false,
                    relayLeg = activeRun.relayLeg,
                    countdownSec = countdownRemainingSec.toFloat(),
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
            publishHudLocked(SystemClock.elapsedRealtimeNanos(), force = true)
        }
    }

    fun hireMechanic(mechanicId: String): Boolean {
        val mech = EmberWorldCatalog.mechanics.firstOrNull { it.id == mechanicId } ?: return false
        if (mech.id in latestSettings.hiredMechanicIds) return true
        if (latestSettings.credits < mech.costCredits) return false
        updateSetting { s ->
            s.copy(
                credits = s.credits - mech.costCredits,
                hiredMechanicIds = s.hiredMechanicIds + mech.id,
            )
        }
        return true
    }

    fun signSponsor(sponsorId: String) {
        if (EmberWorldCatalog.sponsors.none { it.id == sponsorId }) return
        updateSetting { it.copy(activeSponsorId = sponsorId) }
    }

    fun buyUpgrade(part: String): Boolean {
        val cur = latestSettings.upgrades
        val level = when (part) {
            "engine" -> cur.engine
            "nitro" -> cur.nitro
            "grip" -> cur.grip
            "armor" -> cur.armor
            else -> return false
        }
        if (level >= 3) return false
        val cost = when (level) {
            0 -> 200
            1 -> 400
            else -> 700
        }
        if (latestSettings.credits < cost) return false
        updateSetting { s ->
            val u = s.upgrades
            val updated = when (part) {
                "engine" -> u.copy(engine = (u.engine + 1).coerceAtMost(3))
                "nitro" -> u.copy(nitro = (u.nitro + 1).coerceAtMost(3))
                "grip" -> u.copy(grip = (u.grip + 1).coerceAtMost(3))
                else -> u.copy(armor = (u.armor + 1).coerceAtMost(3))
            }
            s.copy(credits = s.credits - cost, upgrades = updated)
        }
        return true
    }

    fun restoreCarWear(carId: String): Boolean {
        val wear = latestSettings.carWear[carId] ?: return false
        if (wear.scratchPct <= 0) return false
        val hasRestorer = "mech_restorer" in latestSettings.hiredMechanicIds
        val cost = wear.restoreCost(hasRestorer)
        if (latestSettings.credits < cost) return false
        updateSetting { s ->
            val updated = s.carWear.toMutableMap()
            updated[carId] = wear.copy(scratchPct = 0)
            s.copy(credits = s.credits - cost, carWear = updated)
        }
        return true
    }

    fun publishLivery(title: String, creatorName: String): LiveryDto {
        val swatch = EmberWorldCatalog.paintSwatches.getOrNull(latestSettings.paintIndex)
        val carSpec = EmberEngine.carSpecById(latestSettings.selectedCarId)
        val colors = if (swatch != null && swatch.second.size >= 5) swatch.second else carSpec.skinColors
        val cleanTitle = title.trim().ifEmpty { "${carSpec.name} Spec" }.take(24)
        val dto = LiveryDto(
            id = "loc_${UUID.randomUUID().toString().take(8)}",
            creatorUserId = "local_player",
            creatorName = creatorName.trim().ifEmpty { "You" }.take(20),
            title = cleanTitle,
            carId = carSpec.id,
            paintIndex = latestSettings.paintIndex,
            primaryHex = colors[0],
            accentHex = colors.getOrElse(4) { 0xFFFFD06F.toInt() },
            decalId = latestSettings.decalId,
            wheelId = latestSettings.wheelId,
            bodyKitId = latestSettings.bodyKitId,
            plateTag = latestSettings.numberPlate,
            usesCount = 1,
        )
        updateSetting { s ->
            s.copy(
                credits = s.credits + 50, // Reward for sharing a design locally
                publishedLiveries = listOf(dto) + s.publishedLiveries.take(15),
            )
        }
        return dto
    }

    fun equipLivery(liv: LiveryDto, grantLocalCreatorBonus: Boolean = false) {
        updateSetting { s ->
            val targetCar = if (liv.carId in s.unlockedCarIds) liv.carId else s.selectedCarId
            val updatedPubs = s.publishedLiveries.map {
                if (it.id == liv.id) it.copy(usesCount = it.usesCount + 1) else it
            }
            s.copy(
                selectedCarId = targetCar,
                paintIndex = liv.paintIndex.coerceIn(0, EmberWorldCatalog.paintSwatches.lastIndex),
                decalId = liv.decalId,
                wheelId = liv.wheelId,
                bodyKitId = liv.bodyKitId,
                numberPlate = liv.plateTag.ifEmpty { s.numberPlate },
                publishedLiveries = updatedPubs,
                credits = s.credits + (if (grantLocalCreatorBonus) 25 else 0),
            )
        }
    }

    fun unlockOrSelectCar(carId: String): Boolean {
        val spec = EmberEngine.carSpecById(carId)
        val cost = EmberWorldCatalog.unlockCostForCar(spec)
        val alreadyUnlocked = spec.id in latestSettings.unlockedCarIds
        if (!alreadyUnlocked) {
            if (latestSettings.credits < cost) return false
            updateSetting { s ->
                s.copy(
                    credits = s.credits - cost,
                    unlockedCarIds = s.unlockedCarIds + spec.id,
                    selectedCarId = spec.id,
                )
            }
        } else {
            updateSetting { it.copy(selectedCarId = spec.id) }
        }
        synchronized(stateLock) {
            val st = _ui.value
            if (st.phase == EmberScreenPhase.MENU || st.phase == EmberScreenPhase.GARAGE) {
                activeRun = buildMenuPreviewRun(st.trackIndex, st.mode, st.level, latestSettings.raceCarCount, spec.id)
                wheelAngles.fill(0f)
                _ui.update { it.copy(selectedCarId = spec.id, totalCars = activeRun.cars.size) }
                pushRenderSnapshotLocked(isPortrait = true)
            }
        }
        return true
    }

    fun selectCar(carId: String) {
        val spec = EmberEngine.carSpecById(carId)
        updateSetting { it.copy(selectedCarId = spec.id, unlockedCarIds = it.unlockedCarIds + spec.id) }
        synchronized(stateLock) {
            val st = _ui.value
            if (st.phase == EmberScreenPhase.MENU || st.phase == EmberScreenPhase.GARAGE) {
                activeRun = buildMenuPreviewRun(st.trackIndex, st.mode, st.level, latestSettings.raceCarCount, spec.id)
                wheelAngles.fill(0f)
                _ui.update { it.copy(selectedCarId = spec.id, totalCars = activeRun.cars.size) }
                pushRenderSnapshotLocked(isPortrait = true)
            }
        }
    }

    fun purchaseOrSelectPart(cost: Int, update: (EmberSettings) -> EmberSettings): Boolean {
        if (cost > 0 && latestSettings.credits < cost) return false
        updateSetting { s -> update(s.copy(credits = max(0, s.credits - cost))) }
        return true
    }

    fun saveAndSelectCustomTrack(cfg: EmberCustomTrackConfig) {
        updateSetting { s ->
            val updated = (s.customTracks.filter { it.id != cfg.id } + cfg).take(6)
            s.copy(
                customTracks = updated,
                selectedCustomTrackId = cfg.id,
                weather = cfg.weather,
                timeOfDay = cfg.timeOfDay,
            )
        }
        _ui.update { it.copy(phase = EmberScreenPhase.MENU, customTrackName = cfg.name) }
    }

    fun startCareerEvent(eventId: String) {
        val ev = EmberWorldCatalog.careerEvents.firstOrNull { it.id == eventId } ?: return
        val mode = EmberMode.entries.firstOrNull { it.name == ev.modeName } ?: EmberMode.RACE
        activeCareerId = ev.id
        activeNightCupStageIdx = null
        onOnlineFinishCallback = null
        updateSetting {
            it.copy(
                selectedCustomTrackId = "",
                weather = ev.weather.name,
                timeOfDay = ev.timeOfDay.name,
            )
        }
        _ui.update { it.copy(trackIndex = ev.trackIndex, mode = mode, activeCareerEventId = ev.id) }
        startFreshRun(
            ev.trackIndex,
            mode,
            level = 1,
            duelTurn = 1,
            p1Millis = 0L,
            carCount = latestSettings.raceCarCount,
            overrideWeather = ev.weather,
            overrideTimeOfDay = ev.timeOfDay,
        )
    }

    fun cycleCameraMode() {
        val modes = EmberCameraMode.entries
        val cur = resolvedCameraMode()
        val next = modes[(modes.indexOf(cur) + 1) % modes.size]
        updateSetting { it.copy(cameraMode = next.name, farCamera = next == EmberCameraMode.FAR) }
    }

    fun cycleControlPreset() {
        val curIdx = com.duelarena.core.EmberControlPreset.entries.indexOfFirst { it.name == latestSettings.controlPreset }.coerceAtLeast(0)
        val next = com.duelarena.core.EmberControlPreset.entries[(curIdx + 1) % com.duelarena.core.EmberControlPreset.entries.size]
        val savedRuleForNext = latestSettings.perPresetRules[next.name]
        updateSetting { cur ->
            val rulesMap = cur.perPresetRules.toMutableMap()
            rulesMap[cur.controlPreset] = EmberPresetRules(_ui.value.level, cur.trafficDensity, cur.patrolAggression)
            val baseUpdated = when (next) {
                com.duelarena.core.EmberControlPreset.CLASSIC -> cur.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = true, tiltEnabled = false)
                com.duelarena.core.EmberControlPreset.MIRRORED -> cur.copy(controlPreset = next.name, mirroredControls = true, autoThrottle = true, tiltEnabled = false)
                com.duelarena.core.EmberControlPreset.THUMB_AUTO -> cur.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = true, tiltEnabled = false)
                com.duelarena.core.EmberControlPreset.TILT_PRO -> cur.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = false, tiltEnabled = true)
                com.duelarena.core.EmberControlPreset.ANALOGUE_STICK -> cur.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = true, tiltEnabled = false)
            }
            baseUpdated.copy(
                perPresetRules = rulesMap,
                trafficDensity = savedRuleForNext?.trafficDensity ?: cur.trafficDensity,
                patrolAggression = savedRuleForNext?.patrolAggression ?: cur.patrolAggression,
            )
        }
        if (savedRuleForNext != null) {
            _ui.update { it.copy(level = savedRuleForNext.rivalSkill.coerceIn(0, 2)) }
        }
    }

    fun triggerRewind() {
        synchronized(stateLock) {
            if (_ui.value.phase != EmberScreenPhase.RACING || rewindsRemaining <= 0 || rewindBuffer.isEmpty()) return
            val snap = rewindBuffer.removeLast()
            EmberEngine.restoreSnapshot(activeRun, snap)
            rewindsRemaining--
            accumulatorSec = 0.0
            lastImpactRemaining = 0.0
            controlState.clearAll()
            audioEngine.speakCommentator("Rewind! Back on the racing line.")
            pushRenderSnapshotLocked(isPortrait = false)
            publishHudLocked(SystemClock.elapsedRealtimeNanos(), force = true)
        }
    }

    fun openPhotoMode() {
        controlState.clearAll()
        val ret = if (_ui.value.phase == EmberScreenPhase.REPLAY) EmberScreenPhase.REPLAY else EmberScreenPhase.PAUSED
        _ui.update {
            it.copy(
                phase = EmberScreenPhase.PHOTO_MODE,
                photoReturnPhase = ret,
                photoOrbitDeg = 28f,
                photoZoom = 1.0f,
                photoHeightOffsetM = 0f,
                photoTiltDeg = 0f,
                photoFovDeg = 42f,
                photoExposureEv = 0f,
                photoSaveNote = null,
                hudHidden = false,
                isStudioInspect = false,
                autoOrbitInspect = false,
            )
        }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun updatePhotoCamera(orbitDeg: Float, zoom: Float) {
        _ui.update { it.copy(photoOrbitDeg = orbitDeg.coerceIn(-180f, 180f), photoZoom = zoom.coerceIn(0.6f, 1.8f)) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun toggleHudHidden() {
        _ui.update { it.copy(hudHidden = !it.hudHidden) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun toggleStudioInspect() {
        _ui.update { cur ->
            val enable = !cur.isStudioInspect
            cur.copy(
                isStudioInspect = enable,
                photoOrbitDeg = if (enable && kotlin.math.abs(cur.photoOrbitDeg) < 5f) 46f else cur.photoOrbitDeg,
                photoZoom = if (enable) 1.12f else 1.0f,
            )
        }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun toggleAutoOrbitInspect() {
        _ui.update { it.copy(autoOrbitInspect = !it.autoOrbitInspect) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun toggleEffectsDisabled() {
        _ui.update { it.copy(effectsDisabled = !it.effectsDisabled) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun jumpToBreakwaterBendPoint(targetS: Double) {
        updateSetting {
            it.copy(
                selectedCarId = "gt_ember",
                paintIndex = 0,
                decalId = "none",
                weather = EmberWeather.CLEAR.name,
                timeOfDay = EmberTimeOfDay.SUNSET.name,
                reversedTrack = false,
                mirroredTrack = false,
            )
        }
        synchronized(stateLock) {
            val targetIdx = EmberEngine.BREAKWATER_TRACK_ID
            val road = roadForTrack(targetIdx, 1, classicHandling = false)
            if (activeRun.track != targetIdx || activeRun.t.reversed || activeRun.t.mirrored || activeRun.cars.firstOrNull()?.spec?.id != "gt_ember") {
                activeRun = EmberEngine.newRun(
                    track = targetIdx,
                    mode = EmberMode.TIME,
                    level = 1,
                    roadCache = road,
                    carCount = 1,
                    playerCarId = "gt_ember",
                    weather = EmberWeather.CLEAR,
                    timeOfDay = EmberTimeOfDay.SUNSET,
                    laps = 1,
                )
            }
            val p = activeRun.cars.firstOrNull() ?: return
            p.s = targetS.coerceIn(10.0, activeRun.t.len - 20.0)
            p.x = if (targetS in 150.0..210.0) -1.6 else -0.4
            p.v = 48.0
            p.steer = if (targetS in 115.0..280.0) -0.52 else 0.0
            p.yaw = if (targetS in 150.0..210.0) -0.06 else 0.0
            p.roll = if (targetS in 140.0..220.0) 0.14 else 0.0
            p.brake = targetS in 118.0..130.0
            p.jumpY = 0.0
            activePaceCalls = emptyList()
            lastSpokenPaceId = -1
            subtitleUntilSec = -1.0
            _ui.update {
                it.copy(
                    trackIndex = targetIdx,
                    selectedCarId = "gt_ember",
                    customTrackName = null,
                    reversedTrack = false,
                    mirroredTrack = false,
                    isStudioInspect = false,
                    photoOrbitDeg = 0f,
                    photoZoom = 1.0f,
                    activePaceCall = null,
                    subtitleText = null,
                    remainingMeters = (activeRun.t.len - p.s).toInt().coerceAtLeast(0),
                    speedKmh = (p.v * 3.6).toInt(),
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
        }
    }

    fun startFirstBendShowcase(hideHudOnStart: Boolean = false) {
        updateSetting {
            it.copy(
                selectedCarId = "gt_ember",
                paintIndex = 0,
                decalId = "none",
                weather = EmberWeather.CLEAR.name,
                timeOfDay = EmberTimeOfDay.SUNSET.name,
                reversedTrack = false,
                mirroredTrack = false,
            )
        }
        synchronized(stateLock) {
            val targetIdx = EmberEngine.BREAKWATER_TRACK_ID
            val road = roadForTrack(targetIdx, 1, classicHandling = false)
            activeRun = EmberEngine.newRun(
                track = targetIdx,
                mode = EmberMode.TIME,
                level = 1,
                roadCache = road,
                carCount = 1,
                playerCarId = "gt_ember",
                weather = EmberWeather.CLEAR,
                timeOfDay = EmberTimeOfDay.SUNSET,
                laps = 1,
            )
            activeRun.cars.firstOrNull()?.let { p ->
                p.s = 82.0
                p.x = 1.4
                p.v = 46.0
                p.nitro = 0.50
            }
            activeBendShowcase = true
            activePaceCalls = emptyList()
            lastSpokenPaceId = -1
            subtitleUntilSec = -1.0
            countdownRemainingSec = 0.0
            introSweepSec = 0.0
            accumulatorSec = 0.0
            lastFrameTickNs = 0L
            controlState.clearAll()
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RACING,
                    trackIndex = targetIdx,
                    selectedCarId = "gt_ember",
                    mode = EmberMode.TIME,
                    customTrackName = null,
                    reversedTrack = false,
                    mirroredTrack = false,
                    hudHidden = hideHudOnStart,
                    isStudioInspect = false,
                    autoOrbitInspect = false,
                    activePaceCall = null,
                    subtitleText = null,
                    countdownSec = 0f,
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
        }
    }

    fun closePhotoMode() {
        val ret = _ui.value.photoReturnPhase
        _ui.update { it.copy(phase = ret, isStudioInspect = false, autoOrbitInspect = false, hudHidden = false, photoSaveNote = null) }
        synchronized(stateLock) {
            if (ret == EmberScreenPhase.REPLAY && activeFullReplayTimeline && fullReplayFrames.isNotEmpty()) {
                val idx = (replayCursorFrac * (fullReplayFrames.size - 1)).toInt().coerceIn(0, fullReplayFrames.lastIndex)
                submitReplayPosesLocked(fullReplayFrames[idx].first, fullReplayFrames[idx].second)
            } else {
                pushRenderSnapshotLocked(isPortrait = false)
            }
        }
    }

    fun skipFinishReplay() {
        synchronized(stateLock) {
            activeFinishReplayMode = false
            activeFullReplayTimeline = false
            replayPlayer = null
            _ui.update { it.copy(phase = EmberScreenPhase.RESULT, isFinishReplay = false) }
            pushRenderSnapshotLocked(isPortrait = false)
        }
    }

    fun startReplayPlayback() {
        synchronized(stateLock) {
            if (fullReplayFrames.size >= 4) {
                activeFinishReplayMode = false
                activeFullReplayTimeline = true
                replayCursorFrac = 0.0
                replayPlayer = null
                val (tSec, poses) = fullReplayFrames.first()
                _ui.update {
                    it.copy(
                        phase = EmberScreenPhase.REPLAY,
                        isFinishReplay = false,
                        replayPaused = false,
                        replaySpeed = 1f,
                        replayProgressFrac = 0f,
                        hudHidden = false,
                        countdownSec = 0f,
                    )
                }
                submitReplayPosesLocked(tSec, poses)
                return
            }
            if (finishReplayFrames.size >= 8) {
                activeFinishReplayMode = true
                activeFullReplayTimeline = false
                finishReplayCursor = 0
                finishReplayStartNs = SystemClock.elapsedRealtimeNanos()
                replayPlayer = null
                _ui.update { it.copy(phase = EmberScreenPhase.REPLAY, isFinishReplay = true, countdownSec = 0f) }
                pushRenderSnapshotLocked(isPortrait = false)
                return
            }
        }
        viewModelScope.launch {
            val rec = storage.loadLastReplay() ?: return@launch
            val road = roadForTrack(rec.track, rec.laps, rec.classicHandling)
            synchronized(stateLock) {
                activeFinishReplayMode = false
                activeRun = EmberEngine.newRun(
                    track = rec.track,
                    mode = EmberMode.TIME,
                    level = _ui.value.level,
                    roadCache = road,
                    carCount = 1,
                    playerCarId = latestSettings.selectedCarId,
                    hazardsEnabled = true,
                    weather = resolvedWeather(),
                    timeOfDay = resolvedTimeOfDay(),
                    laps = rec.laps,
                    classicHandling = rec.classicHandling,
                )
                replayPlayer = EmberGhostPlayer(rec)
                wheelAngles.fill(0f)
                accumulatorSec = 0.0
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                _ui.update { it.copy(phase = EmberScreenPhase.REPLAY, isFinishReplay = false, countdownSec = 0f) }
                pushRenderSnapshotLocked(isPortrait = false)
            }
        }
    }

    fun startOnlineSprint(
        track: Int,
        carCount: Int,
        level: Int,
        coopRelay: Boolean = false,
        matchId: String? = null,
        opponentName: String? = null,
        playerIsP1: Boolean = true,
        onSendPose: ((carId: String, s: Double, x: Double, v: Double, yaw: Double, roll: Double, steer: Double, jumpY: Double, brake: Boolean, boost: Boolean) -> Unit)? = null,
        onFinished: (Long, Int) -> Unit,
    ) {
        onOnlineFinishCallback = onFinished
        onlineMatchIdActive = matchId?.takeIf { it.isNotBlank() }
        onlineOpponentName = opponentName?.takeIf { it.isNotBlank() }
        onlinePlayerIsP1 = playerIsP1
        onlinePoseTickCounter = 18 // Emit quickly on launch so both cars appear right away
        onSendOnlinePoseCallback = onSendPose
        onlineRemotePoseState = null
        onlineRemotePoseRecvNs = 0L
        onlineCountdownPoseAccumSec = 1.0 // Emit immediately on the starting grid during countdown
        activeCareerId = null
        activeTotdRun = false
        startFreshRun(
            track = track,
            mode = if (coopRelay) EmberMode.COOP_RELAY else if (carCount > 1) EmberMode.RACE else EmberMode.TIME,
            level = level,
            duelTurn = 1,
            p1Millis = 0L,
            carCount = carCount.coerceIn(1, 6),
            isOnline = true,
        )
    }

    fun updateOnlinePeerInfo(playerIsP1: Boolean, opponentName: String?) {
        onlinePlayerIsP1 = playerIsP1
        if (!opponentName.isNullOrBlank()) {
            onlineOpponentName = opponentName
        }
    }

    fun onRemoteOnlinePose(
        displayName: String,
        carId: String,
        s: Double,
        x: Double,
        v: Double,
        yaw: Double,
        roll: Double,
        steer: Double,
        jumpY: Double,
        brake: Boolean,
        boost: Boolean,
    ) {
        val resolvedName = displayName.ifBlank { onlineOpponentName ?: "Friend" }
        onlineRemotePoseState = EmberLanRemoteCarState(
            name = resolvedName,
            carId = carId.ifBlank { "gt_ember" },
            s = s, x = x, v = v, yaw = yaw, roll = roll, steer = steer,
            jumpY = jumpY, brake = brake, boost = boost,
        )
        onlineRemotePoseRecvNs = SystemClock.elapsedRealtimeNanos()
    }

    fun startRaceFromMenu() {
        onOnlineFinishCallback = null
        onlineMatchIdActive = null
        onlineOpponentName = null
        onSendOnlinePoseCallback = null
        onlineRemotePoseState = null
        onlineRemotePoseRecvNs = 0L
        activeTotdRun = false
        activeCareerId = null
        activeNightCupStageIdx = null
        val st = _ui.value
        if (st.mode == EmberMode.SPECTATE_SABOTAGE) {
            startSpectateMode()
            return
        }
        if (st.mode == EmberMode.RALLY) {
            usedServiceParkForRun = false
            _ui.update { it.copy(phase = EmberScreenPhase.RALLY_SERVICE) }
            return
        }
        val nextMode = if (st.mode == EmberMode.CAREER) EmberMode.RACE else st.mode
        startFreshRun(st.trackIndex, nextMode, st.level, duelTurn = 1, p1Millis = 0L, carCount = latestSettings.raceCarCount)
    }

    fun startSecondDuelDriver() {
        onOnlineFinishCallback = null
        val st = _ui.value
        startFreshRun(st.trackIndex, EmberMode.DUEL, st.level, duelTurn = 2, p1Millis = st.player1FinishMillis, carCount = 1)
    }

    fun restartCurrentRun() {
        val ncIdx = activeNightCupStageIdx
        if (ncIdx != null) {
            startNightCupStage(ncIdx)
            return
        }
        val st = _ui.value
        if (st.isTotdRun) {
            startTotdAttempt()
            return
        }
        startFreshRun(
            track = st.trackIndex,
            mode = st.mode,
            level = st.level,
            duelTurn = st.duelPlayer,
            p1Millis = st.player1FinishMillis,
            carCount = latestSettings.raceCarCount,
            isOnline = st.isOnlineSprint,
            instantRetry = true,
        )
    }

    private fun sampleNormalizedRoute(road: List<RoadNode>, trackLen: Int): List<Pair<Float, Float>> {
        if (road.size <= 82 || trackLen <= 0) return emptyList()
        val pts = ArrayList<Pair<Double, Double>>(44)
        val step = (trackLen / 36).coerceAtLeast(20)
        var s = 0
        while (s <= trackLen) {
            val node = EmberEngine.at(road, s.toDouble())
            pts += node.x to node.z
            s += step
        }
        if (pts.size < 2) return emptyList()
        val minX = pts.minOf { it.first }
        val maxX = pts.maxOf { it.first }
        val minZ = pts.minOf { it.second }
        val maxZ = pts.maxOf { it.second }
        val span = max(10.0, max(maxX - minX, maxZ - minZ))
        val padX = (span - (maxX - minX)) * 0.5
        val padZ = (span - (maxZ - minZ)) * 0.5
        return pts.map { (x, z) ->
            ((x - minX + padX) / span).toFloat().coerceIn(0f, 1f) to
                ((z - minZ + padZ) / span).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun startFreshRun(
        track: Int,
        mode: EmberMode,
        level: Int,
        duelTurn: Int,
        p1Millis: Long,
        carCount: Int = latestSettings.raceCarCount,
        isOnline: Boolean = false,
        overrideCustomCfg: EmberCustomTrackConfig? = null,
        overrideReversed: Boolean? = null,
        overrideMirrored: Boolean? = null,
        overrideWeather: EmberWeather? = null,
        overrideTimeOfDay: EmberTimeOfDay? = null,
        overrideLaps: Int? = null,
        instantRetry: Boolean = false,
    ) {
        controlState.clearAll()
        val s = latestSettings
        val effWeather = overrideWeather ?: resolvedWeather()
        val effTimeOfDay = overrideTimeOfDay ?: resolvedTimeOfDay()
        val effectiveTrack = if (mode == EmberMode.STUNT_TRIAL) EmberEngine.STUNT_TRACK_ID else track
        val resolvedLaps = when {
            s.classicHandling || mode == EmberMode.DRAG || mode == EmberMode.OPEN_ROAM || mode == EmberMode.RALLY || mode == EmberMode.LONG_DRIVE || mode == EmberMode.ENDURANCE || mode == EmberMode.STUNT_TRIAL || effectiveTrack == EmberEngine.BREAKWATER_TRACK_ID -> 1
            overrideLaps != null -> overrideLaps.coerceIn(1, 5)
            s.selectedLaps > 0 -> s.selectedLaps.coerceIn(1, 5)
            else -> EmberEngine.defaultLapsForMode(mode)
        }
        val revFlag = overrideReversed ?: (if (isOnline) false else s.reversedTrack)
        val mirFlag = overrideMirrored ?: (if (isOnline) false else s.mirroredTrack)
        val customCfg = if (mode == EmberMode.STUNT_TRIAL) null else (overrideCustomCfg ?: if (isOnline) null else activeCustomTrackConfig())
        val customTrack = customCfg?.let { EmberEngine.makeTrackFromCustom(it).copy(classicV2 = s.classicHandling) }
        val baseTransformed = customTrack?.let { EmberEngine.transformTrack(it, revFlag, mirFlag) }

        val previewPts = sampleNormalizedRoute(activeRun.road, activeRun.t.len)
        _ui.update {
            it.copy(
                phase = EmberScreenPhase.RACING,
                isGridLoading = !instantRetry && !s.reducedMotion,
                routeMapPoints = previewPts,
            )
        }

        viewModelScope.launch {
            val road = when {
                baseTransformed != null -> EmberEngine.makeRoad(baseTransformed, resolvedLaps)
                mode == EmberMode.DRAG -> EmberEngine.makeRoad(
                    EmberEngine.tracks[effectiveTrack].copy(len = 1050, a = 0.0, b = 0.0, rise = 0.0, extraTurnAmp = 0.0, hasTunnels = false, classicV2 = s.classicHandling),
                    laps = 1,
                )
                revFlag || mirFlag -> EmberEngine.makeRoad(
                    EmberEngine.transformTrack(EmberEngine.tracks[effectiveTrack].copy(classicV2 = s.classicHandling), revFlag, mirFlag),
                    resolvedLaps,
                )
                else -> roadForTrack(effectiveTrack, resolvedLaps, s.classicHandling)
            }
            val loadedGhost = if (mode == EmberMode.TIME && !isOnline && customTrack == null) {
                storage.loadPersonalGhost(effectiveTrack, resolvedLaps, revFlag, mirFlag, s.classicHandling)
            } else null
            val routePts = sampleNormalizedRoute(road, (baseTransformed ?: EmberEngine.tracks[effectiveTrack]).len)
            synchronized(stateLock) {
                activeRun = EmberEngine.newRun(
                    track = effectiveTrack,
                    mode = mode,
                    level = level,
                    roadCache = road,
                    carCount = carCount,
                    playerCarId = s.selectedCarId,
                    hazardsEnabled = true,
                    useVariedAi = true,
                    skillEffectsEnabled = true,
                    simWearEnabled = s.simWearEnabled,
                    weather = effWeather,
                    timeOfDay = effTimeOfDay,
                    tuning = s.tuning,
                    bodyKit = resolvedBodyKit(),
                    customTrack = baseTransformed,
                    reversed = revFlag,
                    mirrored = mirFlag,
                    upgrades = if (isOnline) com.duelarena.core.EmberUpgradeLevels() else s.upgrades,
                    mechanicIds = if (isOnline) emptySet() else s.hiredMechanicIds,
                    rivalHeats = s.rivals.mapValues { it.value.heat },
                    laps = resolvedLaps,
                    classicHandling = s.classicHandling,
                    manualShift = s.manualShift,
                    rallySetup = s.rallySetup,
                    rallyDamage = s.rallyDamage,
                    trafficDensity = if (isOnline) EmberTrafficDensity.OFF else resolvedTrafficDensity(),
                    patrolAggression = if (isOnline) EmberPatrolAggression.OFF else resolvedPatrolAggression(),
                    enduranceSeed = s.enduranceSeed,
                    playerAbilityId = s.selectedAbilityId,
                    customPins = customCfg?.customPins ?: emptyList(),
                )
                // Side-by-side lane stagger on 1v1 Wi-Fi / Online starts so both real cars are clearly visible immediately
                val activeLanStart = lanManager.status.value as? EmberLanStatus.ActiveMatch
                if (activeLanStart != null && activeRun.cars.isNotEmpty() && activeLanStart.role != EmberLanRole.SPECTATOR) {
                    activeRun.cars[0].x = if (activeLanStart.role == EmberLanRole.HOST) -1.45 else 1.45
                } else if (isOnline && onlineMatchIdActive != null && activeRun.cars.isNotEmpty()) {
                    activeRun.cars[0].x = if (onlinePlayerIsP1) -1.45 else 1.45
                    // Keep AI pack ahead of the online 1v1 front row so neither player spawns inside an AI car
                    if (activeRun.cars.size > 1 && activeRun.cars[1].s < 8.0) {
                        for (i in 1 until activeRun.cars.size) {
                            activeRun.cars[i].s += 10.0 + ((i - 1) / 2) * 8.0
                            activeRun.cars[i].totalRoadS = activeRun.cars[i].s
                        }
                    }
                }
                wheelAngles.fill(0f)
                accumulatorSec = 0.0
                viewpointHoldSec = 0.0
                viewpointToastUntilSec = -1.0
                activeViewpointMsg = null
                rewindBuffer.clear()
                finishReplayFrames.clear()
                fullReplayFrames.clear()
                activeFullReplayTimeline = false
                activeFinishReplayMode = false
                activePaceCalls = if (mode == EmberMode.RALLY || mode == EmberMode.TIME) {
                    EmberPaceNotes.generateForTrack(activeRun.t, activeRun.weather, activeRun.features, activeRun.road)
                } else emptyList()
                lastSpokenPaceId = -1
                subtitleUntilSec = -1.0
                tookBreakwaterRampFlag = false
                tookBreakwaterFlatFlag = false
                rewindsRemaining = if (isOnline || mode == EmberMode.SPLIT_SCREEN || mode == EmberMode.DRAG || mode == EmberMode.SPECTATE_SABOTAGE) 0 else 4
                lastSnapshotTick = -60
                lastCalloutTickSeen = -1
                lastExitEventSeen = -1
                lastBridgeJointSeen = -1
                lastGearShiftSeen = -1
                lastLiftSeen = -1
                lastLandingTickSeen = -1
                lastHitTickSeen = -999
                lastAbilityTriggerTickSeen = -999
                lastCountdownBeepSec = 4
                lastPassedRivalIds.clear()
                hasPrevRenderPoses = false
                lastInterpAlpha = 1.0
                crashFlashLevel = 0f
                prevCheckpointCount = 0
                splitDisplayUntilSec = -1.0
                countdownRemainingSec = if (s.reducedMotion || mode == EmberMode.SPECTATE_SABOTAGE) 0.0 else 3.0
                introSweepSec = if (s.reducedMotion || instantRetry || mode == EmberMode.SPECTATE_SABOTAGE) 0.0 else 1.4
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                maxSpeedObservedKmh = 0
                prevBoostState = false
                prevBrakeSoundHaptic = false
                lastImpactRemaining = 0.0
                replayPlayer = null
                spectateCarIdx = 0
                ghostBuilder = if (!isOnline && customTrack == null && mode != EmberMode.STUNT_TRIAL) {
                    EmberGhostBuilder(effectiveTrack, resolvedLaps, revFlag, mirFlag, s.classicHandling)
                } else null
                ghostPlayer = loadedGhost?.let { EmberGhostPlayer(it) }
                _ui.update {
                    it.copy(
                        phase = EmberScreenPhase.RACING,
                        isGridLoading = false,
                        isFinishReplay = false,
                        routeMapPoints = routePts,
                        mode = mode,
                        trackIndex = activeRun.track,
                        customTrackName = customTrack?.name,
                        level = level,
                        duelPlayer = duelTurn,
                        player1FinishMillis = p1Millis,
                        player2FinishMillis = 0L,
                        isOnlineSprint = isOnline,
                        isStuntTrial = activeRun.mode == EmberMode.STUNT_TRIAL || activeRun.track == EmberEngine.STUNT_TRACK_ID,
                        isTotdRun = activeTotdRun,
                        isRelayHandover = false,
                        relayLeg = 1,
                        spectateFocusCarIndex = 0,
                        currentFinishMillis = 0L,
                        isNewBest = false,
                        pbDeltaMillis = null,
                        cleanCornerExits = 0,
                        exitBoostFlare = 0f,
                        splitDeltaText = null,
                        laps = activeRun.laps,
                        currentLap = 1,
                        totalDistanceMeters = activeRun.totalDistance,
                        countdownSec = countdownRemainingSec.toFloat(),
                        place = activeRun.cars.size,
                        totalCars = activeRun.cars.size,
                        speedKmh = 0,
                        nitro = 1f,
                        clockMillis = 0L,
                        remainingMeters = activeRun.totalDistance,
                        turnWarning = null,
                        topSpeedKmh = 0,
                        boostTotalSec = 0f,
                        rewindsLeft = rewindsRemaining,
                        canRewind = false,
                        healthPct = 100,
                        tyrePct = 100,
                        fuelPct = 100,
                        driftScore = 0,
                        collectiblesPicked = 0,
                        nearMisses = 0,
                        takedowns = 0,
                        isEliminated = false,
                        isBusted = false,
                        bustedPct = 0,
                        activeCallout = null,
                        lastEarnedXp = 0,
                        lastEarnedCredits = 0,
                        sponsorBonusCredits = 0,
                        rivalBeatNote = null,
                        newAchievements = emptyList(),
                        activePaceCall = null,
                        subtitleText = null,
                        lookYawOffsetDeg = 0f,
                    )
                }
                applyPlaylistForContext(EmberMusicContext.RACE)
                pushRenderSnapshotLocked(isPortrait = true)
            }
            audioEngine.speakCommentator("Engines ready! ${activeRun.t.name}, ${mode.label}!")
        }
    }

    fun openControls(fromPhase: EmberScreenPhase = _ui.value.phase) {
        controlState.clearAll()
        synchronized(stateLock) {
            syncAudioAndMusicLocked(activeRun, sfxActive = false, boostActive = false)
        }
        _ui.update {
            it.copy(
                phase = EmberScreenPhase.CONTROLS,
                controlsReturnPhase = if (fromPhase == EmberScreenPhase.RACING) EmberScreenPhase.PAUSED else fromPhase,
            )
        }
    }

    fun closeControls() {
        val target = _ui.value.controlsReturnPhase
        synchronized(stateLock) { lastFrameTickNs = SystemClock.elapsedRealtimeNanos() }
        _ui.update { it.copy(phase = target) }
    }

    fun pauseRun() {
        val st = _ui.value
        if (st.phase == EmberScreenPhase.RACING || st.phase == EmberScreenPhase.REPLAY) {
            controlState.clearAll()
            localMusicPlayer.pauseSmoothly()
            synchronized(stateLock) {
                audioEngine.updateTelemetry(
                    activeAndSoundOn = false, speedMs = 0.0, slide = 0.0, surge = 0.0, throttle = 0.0,
                    reducedMotionEnabled = latestSettings.reducedMotion, hapticsEnabled = hapticsGlobalEnabled,
                    musicEnabled = latestSettings.musicEnabled, commentatorEnabled = latestSettings.commentatorEnabled,
                    mix = currentAudioMix(latestSettings), musicAudibleOverride = false,
                )
            }
            _ui.update { it.copy(phase = EmberScreenPhase.PAUSED) }
        }
    }

    fun resumeRun() {
        if (_ui.value.phase == EmberScreenPhase.PAUSED) {
            controlState.clearAll()
            val targetPhase = if (replayPlayer != null) EmberScreenPhase.REPLAY else EmberScreenPhase.RACING
            _ui.update { it.copy(phase = targetPhase) }
            synchronized(stateLock) {
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                accumulatorSec = 0.0
                if (latestSettings.useCustomMusic && latestSettings.musicEnabled && latestSettings.sound) {
                    playlistQueue.currentTrack?.let { localMusicPlayer.playTrack(it.uri, crossfadeMs = 400L) }
                }
                syncAudioAndMusicLocked(activeRun, sfxActive = countdownRemainingSec <= 0.0, boostActive = false)
            }
        }
    }

    fun returnToMenu() {
        controlState.clearAll()
        onOnlineFinishCallback = null
        activeCareerId = null
        replayPlayer = null
        synchronized(stateLock) {
            val st = _ui.value
            activeRun = buildMenuPreviewRun(st.trackIndex, st.mode, st.level, latestSettings.raceCarCount)
            wheelAngles.fill(0f)
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.MENU,
                    duelPlayer = 1,
                    player1FinishMillis = 0L,
                    player2FinishMillis = 0L,
                    isOnlineSprint = false,
                    activeCareerEventId = null,
                    currentMusicTitle = resolvedCurrentMusicTitle(latestSettings),
                )
            }
            syncAudioAndMusicLocked(activeRun, sfxActive = false, boostActive = false)
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun onLifecycleState(resumed: Boolean, hasFocus: Boolean) {
        activityResumed = resumed
        windowHasFocus = hasFocus
        if (!resumed || !hasFocus) {
            controlState.clearAll()
            localMusicPlayer.pauseSmoothly()
            audioEngine.updateTelemetry(
                activeAndSoundOn = false, speedMs = 0.0, slide = 0.0, surge = 0.0, throttle = 0.0,
                reducedMotionEnabled = latestSettings.reducedMotion, hapticsEnabled = hapticsGlobalEnabled,
                musicEnabled = latestSettings.musicEnabled, commentatorEnabled = latestSettings.commentatorEnabled,
                mix = currentAudioMix(latestSettings), musicAudibleOverride = false,
            )
            if (_ui.value.phase == EmberScreenPhase.RACING) {
                _ui.update { it.copy(phase = EmberScreenPhase.PAUSED) }
            }
        } else {
            synchronized(stateLock) {
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                syncAudioAndMusicLocked(activeRun, sfxActive = false, boostActive = false)
            }
        }
    }

    fun onLocalAudioFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                    val title = EmberLocalMusicPlayer.resolveTrackDisplayName(context, uri)
                    EmberLocalTrack(uri = uri.toString(), title = title)
                }
            }
            if (resolved.isEmpty()) return@launch
            var trackToStart: EmberLocalTrack? = null
            synchronized(stateLock) {
                val added = playlistQueue.addTracks(resolved)
                if (added > 0 && playlistQueue.currentTrack == null) {
                    playlistQueue.selectIndex(0)
                }
                trackToStart = playlistQueue.currentTrack ?: resolved.firstOrNull()
            }
            localMusicAuditioning = true
            storage.updateSettings { s ->
                val merged = (s.localMusicTracks + resolved).distinctBy { it.uri }.take(48)
                val targetIdx = merged.indexOfFirst { it.uri == trackToStart?.uri }.coerceAtLeast(0)
                s.copy(
                    musicEnabled = true,
                    useCustomMusic = true,
                    localMusicTracks = merged,
                    currentMusicTrackIndex = targetIdx,
                )
            }
            _ui.update { it.copy(musicStatusNote = "Added ${resolved.size} local track(s)") }
            trackToStart?.let {
                localMusicPlayer.playTrack(it.uri, crossfadeMs = 950L, forceRestart = false)
            }
        }
    }

    fun toggleMusicSource(useLocal: Boolean) {
        if (useLocal && playlistQueue.isEmpty) {
            _ui.update { it.copy(musicStatusNote = "Pick local audio files first") }
            return
        }
        viewModelScope.launch {
            storage.updateSettings { it.copy(useCustomMusic = useLocal, musicEnabled = true) }
        }
        if (useLocal) {
            localMusicAuditioning = true
            playlistQueue.currentTrack?.let { localMusicPlayer.playTrack(it.uri, crossfadeMs = 1000L) }
        } else {
            localMusicAuditioning = false
            localMusicPlayer.pauseSmoothly()
        }
    }

    fun selectMusicTrack(index: Int) {
        val chosen = synchronized(stateLock) { playlistQueue.selectIndex(index) } ?: return
        localMusicAuditioning = true
        persistQueueCursorLocked(useCustom = true)
        localMusicPlayer.playTrack(chosen.uri, crossfadeMs = 1100L, forceRestart = true)
    }

    fun musicNextTrack() {
        val chosen = synchronized(stateLock) { playlistQueue.next(autoAdvance = false) }
        if (chosen == null) {
            _ui.update { it.copy(musicStatusNote = "Pick local songs first to skip tracks") }
            return
        }
        localMusicAuditioning = true
        persistQueueCursorLocked(useCustom = true)
        localMusicPlayer.playTrack(chosen.uri, crossfadeMs = 1100L, forceRestart = true)
    }

    fun musicPreviousTrack() {
        val chosen = synchronized(stateLock) { playlistQueue.previous() }
        if (chosen == null) {
            _ui.update { it.copy(musicStatusNote = "Pick local songs first") }
            return
        }
        localMusicAuditioning = true
        persistQueueCursorLocked(useCustom = true)
        localMusicPlayer.playTrack(chosen.uri, crossfadeMs = 1100L, forceRestart = true)
    }

    fun toggleMusicShuffle() {
        val shuf = synchronized(stateLock) { playlistQueue.toggleShuffle() }
        viewModelScope.launch { storage.updateSettings { it.copy(musicShuffle = shuf) } }
    }

    fun cycleMusicRepeatMode() {
        val rep = synchronized(stateLock) { playlistQueue.cycleRepeatMode() }
        viewModelScope.launch { storage.updateSettings { it.copy(musicRepeatMode = rep.name) } }
    }

    fun removeLocalTrack(uri: String) {
        val remaining: List<EmberLocalTrack>
        val newIdx: Int
        val nextTrack: EmberLocalTrack?
        synchronized(stateLock) {
            playlistQueue.removeTrack(uri)
            remaining = playlistQueue.tracks
            newIdx = playlistQueue.currentIndex.coerceAtLeast(0)
            nextTrack = playlistQueue.currentTrack
        }
        if (nextTrack == null) {
            localMusicAuditioning = false
            localMusicPlayer.stopAll()
        } else if (latestSettings.useCustomMusic && localMusicPlayer.isLocalDeckAudible) {
            localMusicPlayer.playTrack(nextTrack.uri, crossfadeMs = 700L)
        }
        viewModelScope.launch {
            storage.updateSettings {
                it.copy(
                    localMusicTracks = remaining,
                    currentMusicTrackIndex = newIdx,
                    useCustomMusic = it.useCustomMusic && remaining.isNotEmpty(),
                )
            }
        }
    }

    fun clearLocalTracks() {
        synchronized(stateLock) { playlistQueue.clear() }
        localMusicAuditioning = false
        localMusicPlayer.stopAll()
        viewModelScope.launch {
            storage.updateSettings {
                it.copy(
                    localMusicTracks = emptyList(),
                    currentMusicTrackIndex = 0,
                    useCustomMusic = false,
                )
            }
        }
    }

    private fun handleLocalTrackAutoAdvance() {
        val next = synchronized(stateLock) { playlistQueue.next(autoAdvance = true) }
        if (next == null) {
            localMusicPlayer.stopAll()
            return
        }
        val currentIdx = synchronized(stateLock) { playlistQueue.currentIndex.coerceAtLeast(0) }
        if (playlistQueue.repeatMode == EmberRepeatMode.ONE && next.uri == latestSettings.localMusicTracks.getOrNull(currentIdx)?.uri) {
            localMusicPlayer.seekToStartAndResume()
        } else {
            localMusicPlayer.playTrack(next.uri, crossfadeMs = 1200L, forceRestart = true)
        }
        persistQueueCursorLocked(useCustom = latestSettings.useCustomMusic)
    }

    private fun removeInvalidLocalTrack(uri: String) {
        _ui.update { it.copy(musicStatusNote = "Skipped unavailable audio file") }
        removeLocalTrack(uri)
    }

    private fun persistQueueCursorLocked(useCustom: Boolean) {
        val tracksCopy = playlistQueue.tracks
        val idx = playlistQueue.currentIndex.coerceAtLeast(0)
        viewModelScope.launch {
            storage.updateSettings {
                it.copy(
                    localMusicTracks = tracksCopy,
                    currentMusicTrackIndex = idx,
                    useCustomMusic = useCustom,
                    musicEnabled = true,
                )
            }
        }
        _ui.update { it.copy(currentMusicTitle = resolvedCurrentMusicTitle(latestSettings.copy(useCustomMusic = useCustom, localMusicTracks = tracksCopy, currentMusicTrackIndex = idx))) }
    }

    fun updateSetting(transform: (EmberSettings) -> EmberSettings) {
        latestSettings = transform(latestSettings)
        _ui.update { it.copy(settings = latestSettings, reversedTrack = latestSettings.reversedTrack, mirroredTrack = latestSettings.mirroredTrack) }
        viewModelScope.launch { storage.updateSettings(transform) }
    }

    fun recentreTilt() { controlState.recentreTilt() }

    private fun buildMenuPreviewRun(
        track: Int,
        mode: EmberMode,
        level: Int,
        carCount: Int,
        carId: String = latestSettings.selectedCarId,
    ): EmberRun {
        val customCfg = activeCustomTrackConfig()
        val revFlag = latestSettings.reversedTrack
        val mirFlag = latestSettings.mirroredTrack
        val customTrack = customCfg?.let { EmberEngine.transformTrack(EmberEngine.makeTrackFromCustom(it), revFlag, mirFlag) }
        val previewMode = when (mode) {
            EmberMode.TIME, EmberMode.DUEL -> mode
            EmberMode.COOP_RELAY, EmberMode.SPECTATE_SABOTAGE, EmberMode.DRAG, EmberMode.SPLIT_SCREEN, EmberMode.ELIMINATION, EmberMode.POLICE_CHASE, EmberMode.COP_VS_RACER, EmberMode.OFFROAD, EmberMode.DRIFT, EmberMode.TANDEM_DRIFT, EmberMode.BATTLE, EmberMode.DEMOLITION, EmberMode.OPEN_ROAM, EmberMode.LONG_DRIVE, EmberMode.ENDURANCE, EmberMode.RALLY, EmberMode.TRAFFIC_RUSH, EmberMode.TIME_BOMB, EmberMode.BOSS_RACE -> mode
            else -> EmberMode.RACE
        }
        val resolvedLaps = when {
            latestSettings.classicHandling || previewMode == EmberMode.DRAG || previewMode == EmberMode.OPEN_ROAM || previewMode == EmberMode.RALLY || previewMode == EmberMode.LONG_DRIVE || previewMode == EmberMode.ENDURANCE || previewMode == EmberMode.TRAFFIC_RUSH || previewMode == EmberMode.TIME_BOMB || track == EmberEngine.BREAKWATER_TRACK_ID -> 1
            latestSettings.selectedLaps > 0 -> latestSettings.selectedLaps.coerceIn(1, 5)
            else -> EmberEngine.defaultLapsForMode(previewMode)
        }
        val run = EmberEngine.newRun(
            track = track,
            mode = previewMode,
            level = level,
            roadCache = roadForTrack(track, resolvedLaps, latestSettings.classicHandling),
            carCount = carCount,
            playerCarId = carId,
            hazardsEnabled = true,
            useVariedAi = true,
            weather = resolvedWeather(),
            timeOfDay = resolvedTimeOfDay(),
            tuning = latestSettings.tuning,
            bodyKit = resolvedBodyKit(),
            customTrack = customTrack,
            reversed = revFlag,
            mirrored = mirFlag,
            upgrades = latestSettings.upgrades,
            mechanicIds = latestSettings.hiredMechanicIds,
            rivalHeats = latestSettings.rivals.mapValues { it.value.heat },
            laps = resolvedLaps,
            classicHandling = latestSettings.classicHandling,
        )
        val sOffsets = doubleArrayOf(110.0, 126.0, 146.0, 158.0, 174.0, 188.0)
        for (i in run.cars.indices) {
            run.cars[i].s = sOffsets.getOrElse(i) { 110.0 + i * 16.0 }
        }
        return run
    }

    private fun roadForTrack(track: Int, laps: Int = 1, classicHandling: Boolean = false): List<RoadNode> {
        val safe = track.coerceIn(0, EmberEngine.tracks.lastIndex)
        val key = "${safe}_${laps}_${if (classicHandling) 1 else 0}"
        return roadCacheByKey[key] ?: EmberEngine.makeRoad(
            EmberEngine.tracks[safe].copy(classicV2 = classicHandling),
            laps = laps,
        ).also { roadCacheByKey[key] = it }
    }

    private fun submitReplayPosesLocked(tSec: Double, poses: List<EmberRenderCarPose>) {
        val r = activeRun
        val st = _ui.value
        val firstPose = poses.firstOrNull()
        r.time = tSec
        if (firstPose != null) {
            r.cars.firstOrNull()?.apply {
                s = firstPose.s; x = firstPose.x; v = firstPose.v; yaw = firstPose.yaw; roll = firstPose.roll
                steer = firstPose.steer; brake = firstPose.brake; boost = firstPose.boost; surge = firstPose.surge
                slide = firstPose.slide; jumpY = firstPose.jumpY
            }
        }
        glRenderer.submitFrame(
            EmberRenderFrame(
                trackId = r.track,
                track = r.t,
                road = r.road,
                features = r.features,
                dynamicFeatures = r.dynamicFeatures.toList(),
                trackLen = r.t.len,
                laps = r.laps,
                totalDistance = r.totalDistance,
                lapSpanX = r.lapSpanX,
                lapSpanZ = r.lapSpanZ,
                timeSec = tSec,
                cars = poses,
                focusCarIndex = 0,
                ghostCar = null,
                isMenuPreview = false,
                isPortrait = false,
                isFinishReplay = false,
                isReplaySession = true,
                replayCamMode = st.replayCamMode,
                farCamera = latestSettings.farCamera,
                cameraMode = resolvedCameraMode(),
                mirrorEnabled = latestSettings.mirrorEnabled,
                cameraFovBiasDeg = latestSettings.cameraFovBiasDeg,
                cameraHeightBiasM = latestSettings.cameraHeightBiasM,
                cameraDistBiasM = latestSettings.cameraDistBiasM,
                weather = r.weather,
                sabotageRainActive = r.activeRainSabotageSec > 0.0,
                timeOfDay = r.timeOfDay,
                colorBlindMode = resolvedColorBlind(),
                isSplitScreen = false,
                isPhotoMode = st.phase == EmberScreenPhase.PHOTO_MODE,
                photoOrbitDeg = st.photoOrbitDeg,
                photoZoom = st.photoZoom,
                photoHeightOffsetM = st.photoHeightOffsetM,
                photoTiltDeg = st.photoTiltDeg,
                photoFovDeg = st.photoFovDeg,
                photoExposureEv = st.photoExposureEv,
                reducedMotion = latestSettings.reducedMotion,
                reducedFlashes = latestSettings.reducedFlashes,
                lowDetail = latestSettings.fps30Cap || resolvedQualityTier() == EmberQualityTier.LOW,
                qualityTier = resolvedQualityTier(),
                hazardsEnabled = r.features.isNotEmpty() || r.t.hasTunnels,
                reversed = r.reversed,
                mirrored = r.mirrored,
                classicHandling = r.classicHandling,
            ),
        )
    }

    private fun stepFrameSync(@Suppress("UNUSED_PARAMETER") dtRawSec: Double) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        val settings = latestSettings

        synchronized(stateLock) {
            val phase = _ui.value.phase
            val r = activeRun

            if (lastFrameTickNs == 0L) lastFrameTickNs = nowNs
            val rawElapsedSec = (nowNs - lastFrameTickNs) / 1_000_000_000.0
            lastFrameTickNs = nowNs

            if (phase == EmberScreenPhase.MENU || phase == EmberScreenPhase.GARAGE || phase == EmberScreenPhase.CAREER_HUB || phase == EmberScreenPhase.TRACK_EDITOR || phase == EmberScreenPhase.TOTD_HUB || phase == EmberScreenPhase.LAN_HUB) {
                if (!settings.reducedMotion && r.cars.isNotEmpty() && phase != EmberScreenPhase.PHOTO_MODE) {
                    for (car in r.cars) {
                        car.s = (car.s + min(rawElapsedSec, 0.05) * 8.0) % max(200.0, r.t.len - 200.0)
                        wheelAngles[car.index] += (8.0 * min(rawElapsedSec, 0.05) / 0.365).toFloat()
                    }
                    r.time += min(rawElapsedSec, 0.05)
                }
                syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false)
                pushRenderSnapshotLocked(isPortrait = false)
                return
            }

            if (phase == EmberScreenPhase.REPLAY) {
                val stRep = _ui.value
                if (activeFullReplayTimeline && fullReplayFrames.isNotEmpty()) {
                    if (!stRep.replayPaused) {
                        val totalDurSec = fullReplayFrames.last().first.coerceAtLeast(1.0)
                        replayCursorFrac = (replayCursorFrac + (min(rawElapsedSec, 0.05) * stRep.replaySpeed / totalDurSec)).coerceAtMost(1.0)
                    }
                    val idx = (replayCursorFrac * (fullReplayFrames.size - 1)).toInt().coerceIn(0, fullReplayFrames.lastIndex)
                    val (tSec, poses) = fullReplayFrames[idx]
                    submitReplayPosesLocked(tSec, poses)
                    _ui.update { it.copy(replayProgressFrac = replayCursorFrac.toFloat(), clockMillis = (tSec * 1000.0).toLong()) }
                    if (replayCursorFrac >= 0.999 && !stRep.replayPaused) {
                        _ui.update { it.copy(replayPaused = true) }
                    }
                    return
                }
                if (activeFinishReplayMode && finishReplayFrames.isNotEmpty()) {
                    val idx = ((nowNs - finishReplayStartNs) / 66_666_667L).toInt()
                    if (idx >= finishReplayFrames.size) {
                        skipFinishReplay()
                    } else {
                        val (tSec, snapPoses) = finishReplayFrames.elementAt(idx)
                        glRenderer.submitFrame(
                            EmberRenderFrame(
                                trackId = r.track,
                                track = r.t,
                                road = r.road,
                                features = r.features,
                                dynamicFeatures = r.dynamicFeatures.toList(),
                                trackLen = r.t.len,
                                laps = r.laps,
                                totalDistance = r.totalDistance,
                                lapSpanX = r.lapSpanX,
                                lapSpanZ = r.lapSpanZ,
                                timeSec = tSec,
                                cars = snapPoses,
                                focusCarIndex = 0,
                                ghostCar = null,
                                isMenuPreview = false,
                                isPortrait = false,
                                isFinishReplay = true,
                                farCamera = latestSettings.farCamera,
                                cameraMode = resolvedCameraMode(),
                                weather = r.weather,
                                sabotageRainActive = r.activeRainSabotageSec > 0.0,
                                timeOfDay = r.timeOfDay,
                                colorBlindMode = resolvedColorBlind(),
                                isSplitScreen = false,
                                isPhotoMode = false,
                                reducedMotion = latestSettings.reducedMotion,
                                lowDetail = latestSettings.fps30Cap,
                                hazardsEnabled = r.features.isNotEmpty() || r.t.hasTunnels,
                                reversed = r.reversed,
                                mirrored = r.mirrored,
                                classicHandling = r.classicHandling,
                            ),
                        )
                    }
                    return
                }
                val rp = replayPlayer
                if (rp != null && !rp.finished) {
                    accumulatorSec += min(max(0.0, rawElapsedSec), 0.05)
                    while (accumulatorSec >= EmberEngine.DT && !rp.finished) {
                        r.tick++
                        r.time = r.tick * EmberEngine.DT
                        rp.stepToTick(r.tick)
                        val pc = rp.car
                        r.cars[0].apply {
                            s = pc.s; x = pc.x; v = pc.v; yaw = pc.yaw; roll = pc.roll
                            steer = pc.steer; brake = pc.brake; boost = pc.boost; surge = pc.surge
                            slide = pc.slide; nitro = pc.nitro; jumpY = pc.jumpY
                        }
                        wheelAngles[0] += (pc.v * EmberEngine.DT / 0.365).toFloat()
                        accumulatorSec -= EmberEngine.DT
                    }
                    if (rp.finished) {
                        _ui.update { it.copy(phase = EmberScreenPhase.RESULT, isFinishReplay = false) }
                    } else {
                        pushRenderSnapshotLocked(isPortrait = false)
                        publishHudLocked(nowNs, force = false)
                    }
                }
                return
            }

            if (phase == EmberScreenPhase.PHOTO_MODE) {
                val stPhoto = _ui.value
                if (stPhoto.autoOrbitInspect) {
                    val rawOrbit = stPhoto.photoOrbitDeg + (min(rawElapsedSec, 0.05) * 24.0).toFloat()
                    val wrapped = if (rawOrbit > 180f) rawOrbit - 360f else rawOrbit
                    _ui.update { it.copy(photoOrbitDeg = wrapped) }
                    pushRenderSnapshotLocked(isPortrait = false)
                } else if (stPhoto.photoReturnPhase == EmberScreenPhase.REPLAY && activeFullReplayTimeline && fullReplayFrames.isNotEmpty()) {
                    val idx = (replayCursorFrac * (fullReplayFrames.size - 1)).toInt().coerceIn(0, fullReplayFrames.lastIndex)
                    submitReplayPosesLocked(fullReplayFrames[idx].first, fullReplayFrames[idx].second)
                }
                syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false)
                return
            }

            if (phase != EmberScreenPhase.RACING || _ui.value.isGridLoading) {
                syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false)
                return
            }

            if (rawElapsedSec > 0.60 || !activityResumed || !windowHasFocus) {
                pauseRun()
                return
            }

            val dtClamped = min(max(0.0, rawElapsedSec), 0.05)
            val uiSnapLan = _ui.value
            if (uiSnapLan.isLanSession && uiSnapLan.lanRole == EmberLanRole.SPECTATOR) {
                val lanActive = uiSnapLan.lanStatus as? EmberLanStatus.ActiveMatch
                if (lanActive != null && r.cars.isNotEmpty()) {
                    val h = lanActive.remoteHost
                    r.cars[0].apply {
                        s = h.s; x = h.x; v = h.v; yaw = h.yaw; roll = h.roll
                        steer = h.steer; jumpY = h.jumpY; brake = h.brake; boost = h.boost
                    }
                    wheelAngles[0] += (h.v * dtClamped / 0.365).toFloat()
                    r.time += dtClamped
                }
                countdownRemainingSec = 0.0
                introSweepSec = 0.0
                syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false)
                pushRenderSnapshotLocked(isPortrait = false)
                publishHudLocked(nowNs, force = false)
                return
            }
            val allowSlowMo = !r.classicHandling && !latestSettings.reducedMotion && onlineMatchIdActive == null && uiSnapLan.lanStatus !is EmberLanStatus.ActiveMatch
            val simScale = if (allowSlowMo && r.slowMoSec > 0.0) 0.38 else 1.0
            accumulatorSec += dtClamped * simScale
            val manualInput = controlState.snapshot(settings)
            if (activeBendShowcase && (manualInput.turn != 0.0 || manualInput.brake || manualInput.boost)) {
                activeBendShowcase = false
            }
            val input1 = if (activeBendShowcase) {
                val pCar = r.cars.firstOrNull()
                val ps = pCar?.s ?: 0.0
                if (ps >= 305.0 || pCar == null) {
                    activeBendShowcase = false
                    manualInput
                } else {
                    val brakeZone = ps in 122.0..144.0
                    val targetX = when {
                        ps < 115.0 -> 0.55
                        ps < 210.0 -> -1.10
                        else -> 0.15
                    }
                    val lookBend = EmberEngine.bend(r.t, ps + 14.0) * 72.0
                    val laneCorrection = (targetX - pCar.x) * 0.28 - pCar.yaw * 0.92
                    val turnTarget = EmberEngine.clamp(lookBend + laneCorrection, -0.75, 0.75)
                    EmberInput(gas = 1.0, turn = turnTarget, brake = brakeZone, boost = ps in 240.0..295.0, assist = 0.65)
                }
            } else {
                manualInput
            }
            val input2 = if (r.mode == EmberMode.SPLIT_SCREEN) controlState.snapshotPlayer2(settings) else null

            if (countdownRemainingSec > 0.0) {
                val prevWhole = kotlin.math.ceil(countdownRemainingSec).toInt()
                countdownRemainingSec = max(0.0, countdownRemainingSec - dtClamped)
                val nextWhole = kotlin.math.ceil(countdownRemainingSec).toInt()
                if (prevWhole in 1..3 && nextWhole < prevWhole && nextWhole > 0 && nextWhole != lastCountdownBeepSec) {
                    lastCountdownBeepSec = nextWhole
                    audioEngine.triggerCountdownBeep()
                } else if (countdownRemainingSec <= 0.0 && lastCountdownBeepSec != 0) {
                    lastCountdownBeepSec = 0
                    audioEngine.triggerGoCue()
                }
                introSweepSec = max(0.0, introSweepSec - dtClamped)
                val onlinePoseCdCb = onSendOnlinePoseCallback
                if (onlinePoseCdCb != null && onlineMatchIdActive != null && r.cars.isNotEmpty()) {
                    onlineCountdownPoseAccumSec += dtClamped
                    if (onlineCountdownPoseAccumSec >= 0.5) {
                        onlineCountdownPoseAccumSec = 0.0
                        val pCd = r.cars[0]
                        // Send v = 0.0 while stopped on countdown grid so dead-reckoning holds position until GO
                        onlinePoseCdCb(
                            pCd.spec.id,
                            pCd.s, pCd.x, 0.0,
                            pCd.yaw, pCd.roll, pCd.steer,
                            pCd.jumpY, false, false,
                        )
                    }
                }
                syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false)
                pushRenderSnapshotLocked(isPortrait = false)
                publishHudLocked(nowNs, force = true)
                return
            }
            introSweepSec = 0.0

            var justFinished = false
            while (accumulatorSec >= EmberEngine.DT && !r.done) {
                if (r.tick - lastSnapshotTick >= 60 && rewindsRemaining > 0) {
                    if (rewindBuffer.size >= 8) rewindBuffer.removeFirst()
                    rewindBuffer.addLast(EmberEngine.captureSnapshot(r))
                    lastSnapshotTick = r.tick
                }

                for (car in r.cars) {
                    if (car.index in prevRenderS.indices) {
                        prevRenderS[car.index] = car.s
                        prevRenderX[car.index] = car.x
                        prevRenderYaw[car.index] = car.yaw
                        prevRenderJumpY[car.index] = car.jumpY
                    }
                }
                hasPrevRenderPoses = true

                EmberEngine.step(r, input1, input2)
                val player = r.cars[0]
                // Solid collision against live online/LAN peer cars (prevents ghosting through friends)
                val nowPeerNs = SystemClock.elapsedRealtimeNanos()
                val lanActiveForCol = lanManager.status.value as? EmberLanStatus.ActiveMatch
                if (lanActiveForCol != null && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                    val peerSt = if (lanActiveForCol.role == EmberLanRole.HOST) lanActiveForCol.remoteGuest else lanActiveForCol.remoteHost
                    val recvNs = if (lanActiveForCol.role == EmberLanRole.HOST) lanLastGuestPoseNs else lanLastHostPoseNs
                    if (recvNs > 0L && (nowPeerNs - recvNs) < 2_500_000_000L) {
                        val dtPeer = ((nowPeerNs - recvNs) / 1_000_000_000.0).coerceIn(0.0, 0.45)
                        EmberEngine.resolveRemotePeerCollision(r, player, peerSt.s + peerSt.v * dtPeer, peerSt.x, peerSt.v, peerSt.jumpY)
                    }
                } else if (onlineMatchIdActive != null) {
                    val remoteCol = onlineRemotePoseState
                    val recvNs = onlineRemotePoseRecvNs
                    if (remoteCol != null && recvNs > 0L && (nowPeerNs - recvNs) < 2_500_000_000L) {
                        val dtPeer = ((nowPeerNs - recvNs) / 1_000_000_000.0).coerceIn(0.0, 0.45)
                        EmberEngine.resolveRemotePeerCollision(r, player, remoteCol.s + remoteCol.v * dtPeer, remoteCol.x, remoteCol.v, remoteCol.jumpY)
                    }
                }
                ghostBuilder?.recordTick(input1, player)
                ghostPlayer?.stepToTick(r.tick)
                for (car in r.cars) {
                    wheelAngles[car.index] += (car.v * EmberEngine.DT / 0.365).toFloat()
                }
                if (r.track == EmberEngine.BREAKWATER_TRACK_ID && r.cars.isNotEmpty()) {
                    val p0 = r.cars[0]
                    if (p0.s in 380.0..415.0 && p0.jumpY > 0.25) tookBreakwaterRampFlag = true
                    if (p0.s > 410.0 && !tookBreakwaterRampFlag) tookBreakwaterFlatFlag = true
                }
                if (r.tick % 8 == 0 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                    while (finishReplayFrames.isNotEmpty() && r.time - finishReplayFrames.first().first > 5.2) {
                        finishReplayFrames.removeFirst()
                    }
                    finishReplayFrames.addLast(r.time to buildRenderPosesLocked(r))
                }
                if (r.tick % 12 == 0 && fullReplayFrames.size < 2400 && r.mode != EmberMode.SPECTATE_SABOTAGE) {
                    fullReplayFrames += (r.time to buildRenderPosesLocked(r))
                }
                val lanActiveSnap = lanManager.status.value as? EmberLanStatus.ActiveMatch
                if (lanActiveSnap != null && EmberLanRules.isSpectatorInputAllowed(lanActiveSnap.role)) {
                    lanPoseTickCounter++
                    if (lanPoseTickCounter >= 6) {
                        lanPoseTickCounter = 0
                        lanManager.sendPose(
                            s = player.s, x = player.x, v = player.v,
                            yaw = player.yaw, roll = player.roll, steer = player.steer,
                            jumpY = player.jumpY, brake = player.brake, boost = player.boost,
                            tick = r.tick,
                        )
                    }
                }
                val onlinePoseCb = onSendOnlinePoseCallback
                if (onlinePoseCb != null && onlineMatchIdActive != null) {
                    onlinePoseTickCounter++
                    if (onlinePoseTickCounter >= 20) {
                        onlinePoseTickCounter = 0
                        onlinePoseCb(
                            player.spec.id,
                            player.s, player.x, player.v,
                            player.yaw, player.roll, player.steer,
                            player.jumpY, player.brake, player.boost,
                        )
                    }
                }
                if (r.mode == EmberMode.RALLY && activePaceCalls.isNotEmpty()) {
                    val leadSec = (EmberPaceLead.entries.firstOrNull { it.name == settings.paceNoteLead } ?: EmberPaceLead.NORMAL).leadSec
                    val p0 = r.cars[0]
                    val call = EmberPaceNotes.activeCallAt(activePaceCalls, p0.s, p0.v, leadSec)
                    if (call != null && call.id != lastSpokenPaceId) {
                        lastSpokenPaceId = call.id
                        if (settings.paceNotesSpoken && settings.commentatorEnabled) {
                            audioEngine.speakCommentator(call.spokenText)
                        }
                        if (settings.subtitlesEnabled) {
                            subtitleUntilSec = r.time + 2.4
                            _ui.update { it.copy(subtitleText = call.spokenText.uppercase(), activePaceCall = call) }
                        } else {
                            _ui.update { it.copy(activePaceCall = call) }
                        }
                    } else if (call == null && _ui.value.activePaceCall != null) {
                        _ui.update { it.copy(activePaceCall = null) }
                    }
                }
                if (subtitleUntilSec > 0.0 && r.time > subtitleUntilSec) {
                    subtitleUntilSec = -1.0
                    _ui.update { it.copy(subtitleText = null) }
                }

                val kmh = (player.v * 3.6).toInt()
                if (kmh > maxSpeedObservedKmh) maxSpeedObservedKmh = kmh

                if (player.abilityTriggerTick > lastAbilityTriggerTickSeen && player.abilityTriggerTick >= 0) {
                    lastAbilityTriggerTickSeen = player.abilityTriggerTick
                    audioEngine.triggerAbilityCue()
                }
                if (player.lastHitTick > lastHitTickSeen && player.lastHitTick >= 0) {
                    lastHitTickSeen = player.lastHitTick
                    val sev = player.impactSeverity.toFloat().coerceIn(0.30f, 1.0f)
                    audioEngine.triggerCollisionHaptic(severity = sev, isCarHit = player.lastHitIsCar)
                    crashFlashLevel = maxOf(crashFlashLevel, 0.45f + 0.55f * sev)
                } else if (player.impact > lastImpactRemaining + 0.1) {
                    audioEngine.triggerCollisionHaptic(severity = player.impactSeverity.toFloat().coerceIn(0.30f, 1.0f), isCarHit = player.lastHitIsCar)
                    crashFlashLevel = maxOf(crashFlashLevel, 0.5f)
                }
                lastImpactRemaining = player.impact
                crashFlashLevel = maxOf(0f, crashFlashLevel - (EmberEngine.DT * 3.8).toFloat())
                val absXNow = abs(player.x)
                if (absXNow > 4.45 && prevAbsXForKerb <= 4.45 && player.v > 14.0) audioEngine.triggerKerbHaptic()
                if ((player.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.GRAVEL || player.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.SHOULDER) && player.v > 16.0) {
                    audioEngine.triggerGravelScrapeCue()
                }
                for (other in r.cars) {
                    if (other.index == 0 || other.eliminated) continue
                    val closeGap = abs(other.s - player.s)
                    if (closeGap < 2.8 && abs(other.v - player.v) > 6.5 && lastPassedRivalIds.add(other.index)) {
                        audioEngine.triggerFlybyCue()
                    } else if (closeGap > 18.0) {
                        lastPassedRivalIds.remove(other.index)
                    }
                }
                prevAbsXForKerb = absXNow
                if (player.boost && !prevBoostState) audioEngine.triggerBoostHaptic()
                prevBoostState = player.boost
                if (player.brake && !prevBrakeSoundHaptic && player.v > 22.0) audioEngine.triggerBrakeScrubHaptic()
                prevBrakeSoundHaptic = player.brake

                if (player.exitBoostEventTick > lastExitEventSeen) {
                    lastExitEventSeen = player.exitBoostEventTick
                    audioEngine.triggerExitBoostAward()
                }
                if (player.bridgeJointTick > lastBridgeJointSeen) {
                    lastBridgeJointSeen = player.bridgeJointTick
                    audioEngine.triggerBridgeJoint()
                }
                if (player.gearShiftTick > lastGearShiftSeen) {
                    lastGearShiftSeen = player.gearShiftTick
                    audioEngine.triggerGearShift()
                }
                if (player.throttleLiftTick > lastLiftSeen) {
                    lastLiftSeen = player.throttleLiftTick
                    audioEngine.triggerThrottleLift()
                }
                if (player.landingTick > lastLandingTickSeen) {
                    lastLandingTickSeen = player.landingTick
                    audioEngine.triggerLandingThump(player.landingWasClean)
                }

                if (player.checkpointTimesMs.size > prevCheckpointCount) {
                    prevCheckpointCount = player.checkpointTimesMs.size
                    audioEngine.triggerCheckpointCue()
                    val ghostSplits = ghostPlayer?.recording?.checkpointTimesMs
                    val pSplit = player.checkpointTimesMs.getOrNull(prevCheckpointCount - 1)
                    val gSplit = ghostSplits?.getOrNull(prevCheckpointCount - 1)
                    if (pSplit != null && gSplit != null) {
                        val deltaSec = (pSplit - gSplit) / 1000.0
                        val ahead = deltaSec <= 0.0
                        val formatted = (if (ahead) "" else "+") + "%.2fs".format(deltaSec)
                        splitDisplayUntilSec = r.time + 3.5
                        _ui.update { it.copy(splitDeltaText = formatted, splitDeltaAhead = ahead) }
                    }
                }
                if (splitDisplayUntilSec > 0.0 && r.time > splitDisplayUntilSec) {
                    splitDisplayUntilSec = -1.0
                    _ui.update { it.copy(splitDeltaText = null) }
                }

                if (r.calloutTick > lastCalloutTickSeen && r.calloutText != null) {
                    lastCalloutTickSeen = r.calloutTick
                    audioEngine.speakCommentator(r.calloutText!!)
                }

                // Continuous Long Drive Fork Switch + Scenic Viewpoint Discovery + Street Duel Payout
                if (r.mode == EmberMode.LONG_DRIVE) {
                    val offer = r.longDriveActiveFork
                    if (offer != null && player.s >= offer.triggerS + 8.0) {
                        val chosen = if (player.x < 0.0) offer.leftBranch else offer.rightBranch
                        val carriedV = player.v
                        val carriedX = player.x
                        val carriedNitro = player.nitro
                        val carriedTotalS = player.totalRoadS
                        val nextRoad = EmberEngine.makeRoad(EmberEngine.tracks[chosen.targetTrackId], laps = 1)
                        val oldForkIdx = r.longDriveForkIndex
                        val oldPursuit = r.pursuitState
                        val nextRun = EmberEngine.newRun(
                            track = chosen.targetTrackId,
                            mode = EmberMode.LONG_DRIVE,
                            level = r.level,
                            roadCache = nextRoad,
                            carCount = r.cars.size,
                            playerCarId = player.spec.id,
                            hazardsEnabled = true,
                            useVariedAi = true,
                            skillEffectsEnabled = true,
                            simWearEnabled = r.simWearEnabled,
                            weather = chosen.weather,
                            timeOfDay = r.timeOfDay,
                            tuning = r.tuning,
                            bodyKit = r.bodyKit,
                            upgrades = r.upgrades,
                            mechanicIds = r.mechanicIds,
                            trafficDensity = r.trafficDensity,
                            patrolAggression = r.patrolAggression,
                            enduranceSeed = latestSettings.enduranceSeed + oldForkIdx,
                    playerAbilityId = latestSettings.selectedAbilityId,
                        )
                        nextRun.cars[0].apply {
                            s = 28.0
                            totalRoadS = carriedTotalS
                            x = carriedX
                            v = carriedV
                            nitro = carriedNitro
                        }
                        nextRun.time = r.time
                        nextRun.tick = r.tick
                        nextRun.longDriveForkIndex = oldForkIdx + 1
                        nextRun.longDriveTotalDistM = carriedTotalS.toInt()
                        nextRun.pursuitState.phase = oldPursuit.phase
                        nextRun.pursuitState.heatLevel = oldPursuit.heatLevel
                        nextRun.calloutText = "ENTERED ${chosen.label} · ${chosen.surfaceHint.uppercase()}"
                        nextRun.calloutTick = nextRun.tick
                        activeRun = nextRun
                        accumulatorSec = 0.0
                        break
                    }
                }
                if (r.mode == EmberMode.LONG_DRIVE || r.mode == EmberMode.OPEN_ROAM) {
                    val vp = EmberM3Systems.scenicViewpoints.firstOrNull { it.trackId == r.track && abs(player.s - it.s) <= 22.0 }
                    if (vp != null && player.x > 2.0 && player.v < 6.0 && vp.id !in latestSettings.discoveredViewpoints) {
                        viewpointHoldSec += EmberEngine.DT
                        if (viewpointHoldSec >= 0.6) {
                            viewpointHoldSec = 0.0
                            viewpointToastUntilSec = r.time + 3.5
                            activeViewpointMsg = "VIEWPOINT FOUND · ${vp.title.uppercase()} (+${vp.bonusCredits} CR)"
                            audioEngine.speakCommentator("Scenic viewpoint discovered at ${vp.title}!")
                            viewModelScope.launch {
                                storage.updateSettings { s ->
                                    if (vp.id in s.discoveredViewpoints) s else s.copy(
                                        discoveredViewpoints = s.discoveredViewpoints + vp.id,
                                        credits = s.credits + vp.bonusCredits,
                                    )
                                }
                            }
                        }
                    } else if (vp != null && vp.id !in latestSettings.discoveredViewpoints) {
                        viewpointToastUntilSec = r.time + 0.3
                        activeViewpointMsg = "VIEWPOINT PULLOUT AHEAD · SLOW RIGHT FOR +${vp.bonusCredits} CR"
                    } else if (viewpointToastUntilSec > 0.0 && r.time > viewpointToastUntilSec) {
                        viewpointToastUntilSec = -1.0
                        activeViewpointMsg = null
                    }
                    if (r.roamDuel.finishedWon == true && lastRoamDuelWinRewardTick != r.tick && r.roamDuel.rewardsGrantedCount == 0) {
                        r.roamDuel.rewardsGrantedCount = 1
                        lastRoamDuelWinRewardTick = r.tick
                        viewModelScope.launch {
                            storage.updateSettings { s -> s.copy(xp = s.xp + 90, credits = s.credits + 140) }
                        }
                    }
                }

                accumulatorSec -= EmberEngine.DT
                if (r.mode == EmberMode.COOP_RELAY && r.relayHandoverPending) {
                    controlState.clearAll()
                    syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false)
                    _ui.update {
                        it.copy(
                            phase = EmberScreenPhase.HANDOFF,
                            isRelayHandover = true,
                            relayLeg = 2,
                            clockMillis = (r.time * 1000.0).toLong(),
                            remainingMeters = max(0, (r.totalDistance - player.s).toInt()),
                            leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                        )
                    }
                    pushRenderSnapshotLocked(isPortrait = false)
                    return
                }
                if (r.done) {
                    justFinished = true
                    break
                }
            }

            val player = r.cars[0]
            syncAudioAndMusicLocked(
                r = r,
                sfxActive = !justFinished,
                boostActive = player.boost || player.surge > 0.35,
                throttle = input1.gas,
            )

            if (justFinished) {
                lastInterpAlpha = 1.0
                onRunFinishedLocked(r, player)
            } else {
                lastInterpAlpha = (accumulatorSec / EmberEngine.DT).coerceIn(0.0, 1.0)
                pushRenderSnapshotLocked(isPortrait = false)
                publishHudLocked(nowNs, force = false)
            }
        }
    }

    private fun onRunFinishedLocked(r: EmberRun, player: EmberCar) {
        controlState.clearAll()
        audioEngine.triggerFinishHaptic()
        syncAudioAndMusicLocked(r, sfxActive = false, boostActive = false, finishedOverride = true)
        val finishMillis = (player.finish * 1000.0).roundToLong()
        val st = _ui.value
        val onlineCb = onOnlineFinishCallback
        if (st.isOnlineSprint && onlineCb != null) {
            onOnlineFinishCallback = null
            viewModelScope.launch { onlineCb(finishMillis, maxSpeedObservedKmh) }
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    currentFinishMillis = finishMillis,
                    place = r.place,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
            return
        }

        // Isolated unranked Stunt Trial: NEVER writes ghosts, achievements, rivals, wear, XP or Credits!
        if (r.mode == EmberMode.STUNT_TRIAL || r.track == EmberEngine.STUNT_TRACK_ID) {
            val prevStuntPb = st.settings.stuntBestTimeMs
            val isNewStuntPb = finishMillis > 0L && (prevStuntPb == 0L || finishMillis < prevStuntPb)
            if (isNewStuntPb) {
                viewModelScope.launch { storage.updateSettings { it.copy(stuntBestTimeMs = finishMillis) } }
            }
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    isStuntTrial = true,
                    currentFinishMillis = finishMillis,
                    isNewBest = isNewStuntPb,
                    pbDeltaMillis = if (prevStuntPb > 0L) finishMillis - prevStuntPb else null,
                    sectorSplitsMs = player.sectorSplitsMs.toList(),
                    place = 1,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    lastEarnedXp = 0,
                    lastEarnedCredits = 0,
                    newAchievements = emptyList(),
                    hasLastReplay = fullReplayFrames.size >= 4 || finishReplayFrames.size >= 8,
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
            return
        }

        // LAN 1v1 Multiplayer Finish: broadcast finish, resolve outcome, never mutate offline achievements/ghosts
        if (st.isLanSession) {
            if (!lanFinishSent && EmberLanRules.canReceiveRewards(st.lanRole)) {
                lanFinishSent = true
                lanManager.sendFinish(finishMillis, maxSpeedObservedKmh)
            }
            val curLan = lanManager.status.value as? EmberLanStatus.ActiveMatch
            val outcome = curLan?.let {
                EmberLanRules.resolveOutcome(
                    hostFinishMs = if (it.role == EmberLanRole.HOST) finishMillis else it.remoteHost.finishMillis,
                    guestFinishMs = if (it.role == EmberLanRole.RACER) finishMillis else it.remoteGuest.finishMillis,
                    hostForfeited = it.remoteHost.forfeited,
                    guestForfeited = it.remoteGuest.forfeited,
                    hostName = it.remoteHost.name,
                    guestName = it.remoteGuest.name,
                )
            }
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    currentFinishMillis = finishMillis,
                    lanOutcome = outcome,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    lastEarnedXp = if (EmberLanRules.canReceiveRewards(st.lanRole)) 100 else 0,
                    lastEarnedCredits = if (EmberLanRules.canReceiveRewards(st.lanRole)) 120 else 0,
                    newAchievements = emptyList(),
                    hasLastReplay = false,
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
            return
        }

        // Compute XP & Virtual Credits reward + Rivalry Heat + Sponsor Bonus + Car Wear & History
        val won = !r.busted && !r.eliminated && (r.place == 1 || r.mode == EmberMode.TIME || r.mode == EmberMode.COOP_RELAY || r.mode == EmberMode.POLICE_CHASE || r.mode == EmberMode.DRIFT)
        val baseXp = when {
            r.busted || r.eliminated -> 50
            r.place == 1 -> 180
            r.place == 2 -> 130
            else -> 90
        }
        val evBonus = activeCareerId?.let { cid -> EmberWorldCatalog.careerEvents.firstOrNull { it.id == cid } }
        var defeatedHeatedRivalName: String? = null
        var rivalBonusCr = 0
        for (idx in 1 until r.cars.size) {
            val ai = r.cars[idx]
            if (ai.rivalId != null && !ai.isPolice && ai.rivalHeat >= 50) {
                val playerBeatAi = (ai.finish == 0.0 || player.finish <= ai.finish)
                if (playerBeatAi && !r.busted && !r.eliminated) {
                    defeatedHeatedRivalName = ai.rivalName
                    rivalBonusCr += 80
                }
            }
        }
        val sponsorSpec = EmberWorldCatalog.sponsors.firstOrNull { it.id == latestSettings.activeSponsorId }
        val isVarTrack = r.reversed || r.mirrored
        val sponsorMet = when (sponsorSpec?.id) {
            "sp_apex" -> !r.busted && !r.eliminated && (r.place <= 2 || isVarTrack)
            "sp_monsoon" -> !r.busted && !r.eliminated && (player.driftScore >= 500.0 || player.wallScrapes <= 2)
            "sp_khardung" -> won && (r.mode == EmberMode.OFFROAD || r.mode == EmberMode.DRAG || r.mode == EmberMode.ELIMINATION || r.mode == EmberMode.COOP_RELAY)
            "sp_blitz" -> defeatedHeatedRivalName != null || st.isNewBest
            else -> false
        }
        val sponsorPayout = if (sponsorMet) (sponsorSpec?.bonusCredits ?: 0) else 0
        val totalXp = baseXp + (player.driftScore / 40).toInt() + player.nearMisses * 15 + (evBonus?.xpReward ?: 0)
        val totalCredits = (if (won) 180 else 75) + player.collectibles * 25 + player.takedowns * 50 + rivalBonusCr + sponsorPayout + (if (won) (evBonus?.coinReward ?: 0) else 0)
        val replayRec = if (r.mode == EmberMode.SPECTATE_SABOTAGE) null else ghostBuilder?.build(finishMillis, player.checkpointTimesMs)

        // Car Wear calculation (scratches + mileage + trophy stickers)
        val damageWear = ((1.0 - player.health) * 35.0).toInt()
        val scratchDelta = ((player.wallScrapes * 2) + damageWear).coerceIn(0, 35)
        val prevWear = latestSettings.carWear[player.spec.id] ?: EmberCarWearRecord(carId = player.spec.id)
        val updatedScratch = (prevWear.scratchPct + scratchDelta).coerceIn(0, 100)

        val newlyUnlockedAchLiveries = mutableSetOf<String>()
        if (won && r.track == 0 && player.cleanCornerExits >= 1) newlyUnlockedAchLiveries += "ach_asahi_gold"
        if (!r.busted && !r.eliminated && r.place <= 3 && r.track == 1) newlyUnlockedAchLiveries += "ach_cedar_canopy"
        if (!r.busted && !r.eliminated && r.track == 2) newlyUnlockedAchLiveries += "ach_summit_alpine"

        val achEval = EmberAchievements.evaluateAfterRun(
            alreadyUnlocked = latestSettings.achievementIds,
            existingProgress = latestSettings.achievementProgress,
            run = r,
            place = r.place,
            totalCars = r.cars.size,
            maxCleanSpeedKmh = player.maxCleanSpeedKmh,
            wallScrapes = player.wallScrapes,
            rivalBumps = player.rivalBumps,
            usedServicePark = usedServiceParkForRun,
            customTuneSaved = customTuneSavedFlag,
            tookBreakwaterRamp = tookBreakwaterRampFlag,
            tookBreakwaterFlatOrMirrored = tookBreakwaterFlatFlag || r.mirrored,
        )
        val achXp = achEval.newlyUnlocked.sumOf { it.rewardXp }
        val achCr = achEval.newlyUnlocked.sumOf { it.rewardCredits }
        val rallyWearEnd = if (r.mode == EmberMode.RALLY) {
            val prevD = latestSettings.rallyDamage
            EmberRallyDamageState(
                enginePct = (prevD.enginePct - (player.wallScrapes * 2)).coerceIn(35, 100),
                gearboxPct = (prevD.gearboxPct - (player.rivalBumps * 3 + 3)).coerceIn(40, 100),
                suspensionPct = (prevD.suspensionPct - (player.wallScrapes * 3 + 4)).coerceIn(35, 100),
                brakesPct = (prevD.brakesPct - 5).coerceIn(40, 100),
                tyresPct = (player.tyreHealth * 100.0).toInt().coerceIn(35, 100),
                bodyPct = (player.health * 100.0).toInt().coerceIn(35, 100),
                serviceMinutesLeft = 45,
            )
        } else null

        applyPlaylistForContext(EmberMusicContext.RESULTS)

        viewModelScope.launch {
            if (replayRec != null) storage.saveLastReplay(replayRec)
            storage.updateSettings { cur ->
                val newChals = cur.completedChallengeIds.toMutableSet()
                if (player.driftScore >= 1000.0) newChals += "ch_drift"
                if (player.collectibles >= 5) newChals += "ch_coins"
                if (r.mode == EmberMode.POLICE_CHASE && !r.busted) newChals += "ch_chase"
                if (player.pitStopsCompleted > 0) newChals += "ch_pit"
                val newEvents = cur.completedEventIds.toMutableSet()
                if (won && activeCareerId != null) newEvents += activeCareerId!!

                val newWearMap = cur.carWear.toMutableMap()
                val baseW = cur.carWear[player.spec.id] ?: EmberCarWearRecord(carId = player.spec.id)
                newWearMap[player.spec.id] = baseW.copy(
                    odometerMeters = baseW.odometerMeters + player.s.toLong().coerceAtLeast(0L),
                    scratchPct = (baseW.scratchPct + scratchDelta).coerceIn(0, 100),
                    racesRun = baseW.racesRun + 1,
                    wins = baseW.wins + (if (won && r.place == 1) 1 else 0),
                    podiums = baseW.podiums + (if (!r.busted && !r.eliminated && r.place <= 3) 1 else 0),
                )

                val newRivals = cur.rivals.toMutableMap()
                if (r.mode != EmberMode.SPECTATE_SABOTAGE) {
                    for (idx in 1 until r.cars.size) {
                        val ai = r.cars[idx]
                        val rId = ai.rivalId ?: continue
                        if (ai.isPolice) continue
                        val prevRec = cur.rivals[rId] ?: EmberRivalRecord(rId, ai.rivalName ?: ai.spec.name, ai.spec.id)
                        val playerBeat = ai.finish == 0.0 || player.finish <= ai.finish
                        val heatDelta = ai.bumpedByPlayerCount * 15 + (if (playerBeat) 10 else -4)
                        newRivals[rId] = prevRec.copy(
                            bumpsByPlayer = prevRec.bumpsByPlayer + ai.bumpedByPlayerCount,
                            timesPlayerBeatRival = prevRec.timesPlayerBeatRival + (if (playerBeat) 1 else 0),
                            timesRivalBeatPlayer = prevRec.timesRivalBeatPlayer + (if (!playerBeat) 1 else 0),
                            heat = (prevRec.heat + heatDelta).coerceIn(0, 100),
                        )
                    }
                }

                val newTotd = if (st.isTotdRun && finishMillis > 0L) {
                    val today = todayUtcDateKey()
                    val prevT = if (cur.totdRecord.dateKey == today) cur.totdRecord else EmberTotdAttemptRecord(today)
                    val best = if (prevT.bestMillis == 0L || finishMillis < prevT.bestMillis) finishMillis else prevT.bestMillis
                    prevT.copy(bestMillis = best, recentTimesMs = (prevT.recentTimesMs + finishMillis).takeLast(3))
                } else {
                    cur.totdRecord
                }

                val varKey = "${r.track}_${r.laps}L_${if (r.reversed) "R" else "F"}${if (r.mirrored) "M" else "S"}${if (r.classicHandling) "_C" else ""}"
                val newVarBests = if (finishMillis > 0L && r.track in 0 until EmberEngine.tracks.size && !st.isTotdRun) {
                    val prevV = cur.variantBestTimesMs[varKey] ?: 0L
                    if (prevV == 0L || finishMillis < prevV) cur.variantBestTimesMs + (varKey to finishMillis) else cur.variantBestTimesMs
                } else {
                    cur.variantBestTimesMs
                }

                val endState = r.enduranceState
                val nextEndDist = if (endState != null) max(cur.bestEnduranceDistM, endState.distanceMeters) else cur.bestEnduranceDistM
                val nextEndClean = if (endState != null) max(cur.bestEnduranceCleanSectors, endState.cleanSectors) else cur.bestEnduranceCleanSectors
                val nextLongDist = if (r.mode == EmberMode.LONG_DRIVE) max(cur.bestLongDriveDistM, r.longDriveTotalDistM) else cur.bestLongDriveDistM

                var nextNightStage = cur.nightCupStage
                var nextNightPts = cur.nightCupPoints
                var nextNightWins = cur.nightCupWins
                if (activeNightCupStageIdx != null && r.mode == EmberMode.RACE) {
                    val stagePts = when (r.place) { 1 -> 25; 2 -> 18; 3 -> 15; 4 -> 12; else -> 8 }
                    nextNightPts = cur.nightCupPoints + stagePts
                    if (activeNightCupStageIdx!! >= 2) {
                        nextNightStage = 0
                        nextNightPts = 0
                        nextNightWins = cur.nightCupWins + 1
                    } else {
                        nextNightStage = (activeNightCupStageIdx!! + 1).coerceIn(0, 2)
                    }
                }

                cur.copy(
                    xp = cur.xp + totalXp + achXp,
                    credits = cur.credits + totalCredits + achCr + (if (r.pursuitState.phase == EmberPursuitPhase.EVADED) 180 else 0) + (if (activeNightCupStageIdx == 2 && !r.busted) 650 else 0),
                    completedEventIds = newEvents,
                    completedChallengeIds = newChals,
                    unlockedAchievementLiveries = cur.unlockedAchievementLiveries + newlyUnlockedAchLiveries,
                    carWear = newWearMap,
                    rivals = newRivals,
                    totdRecord = newTotd,
                    variantBestTimesMs = newVarBests,
                    achievementIds = cur.achievementIds + achEval.newlyUnlocked.map { it.id },
                    achievementProgress = achEval.updatedProgress,
                    rallyDamage = rallyWearEnd ?: cur.rallyDamage,
                    bestEnduranceDistM = nextEndDist,
                    bestEnduranceCleanSectors = nextEndClean,
                    bestLongDriveDistM = nextLongDist,
                    nightCupStage = nextNightStage,
                    nightCupPoints = nextNightPts,
                    nightCupWins = nextNightWins,
                )
            }
        }

        if (won) {
            audioEngine.speakCommentator("Checkered flag! Finished position ${r.place}!")
        } else if (r.busted) {
            audioEngine.speakCommentator("Busted by interceptors!")
        } else if (r.eliminated) {
            audioEngine.speakCommentator("Eliminated from the grid!")
        }

        val varKeyPrev = "${r.track}_${r.laps}L_${if (r.reversed) "R" else "F"}${if (r.mirrored) "M" else "S"}${if (r.classicHandling) "_C" else ""}"
        val prevBestVariant = st.settings.variantBestTimesMs[varKeyPrev]
            ?: if (r.track == EmberEngine.BREAKWATER_TRACK_ID && !r.reversed && !r.mirrored && !r.classicHandling) st.settings.breakwaterBestTimeMs
            else if (!r.reversed && !r.mirrored && r.laps == 2 && !r.classicHandling) st.settings.bestTimesMs.getOrElse(r.track) { 0L }
            else 0L
        val pbDelta = if (prevBestVariant > 0L) (finishMillis - prevBestVariant) else null

        if (r.mode == EmberMode.DUEL && st.duelPlayer == 1) {
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.HANDOFF,
                    player1FinishMillis = finishMillis,
                    currentFinishMillis = finishMillis,
                    cleanCornerExits = player.cleanCornerExits,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
        } else {
            val isNightCondition = r.timeOfDay == EmberTimeOfDay.NIGHT
            val isWetCondition = !isNightCondition && (r.weather == EmberWeather.RAIN || r.weather == EmberWeather.DYNAMIC || r.activeRainSabotageSec > 0.0)
            val isPb = if ((r.mode == EmberMode.TIME || r.track == EmberEngine.BREAKWATER_TRACK_ID) && !st.isTotdRun && !r.reversed && !r.mirrored && replayRec != null) {
                val prevBest = if (r.track == EmberEngine.BREAKWATER_TRACK_ID && !r.classicHandling) {
                    when {
                        isNightCondition -> st.settings.breakwaterNightBestTimeMs
                        isWetCondition -> st.settings.breakwaterWetBestTimeMs
                        else -> st.settings.breakwaterDryBestTimeMs
                    }
                } else if (r.laps == 2 && !r.classicHandling) {
                    st.settings.bestTimesMs.getOrElse(r.track) { 0L }
                } else {
                    prevBestVariant
                }
                val beat = prevBest == 0L || finishMillis < prevBest
                viewModelScope.launch {
                    storage.recordBestTimeAndGhost(
                        track = r.track,
                        finishMillis = finishMillis,
                        ghost = if (beat && r.mode == EmberMode.TIME) replayRec else null,
                        laps = r.laps,
                        classicHandling = r.classicHandling,
                        wetCondition = isWetCondition,
                        nightCondition = isNightCondition,
                    )
                }
                beat
            } else {
                st.isTotdRun && (st.settings.totdRecord.dateKey != st.totdSpec.dateKey || st.settings.totdRecord.bestMillis == 0L || finishMillis < st.settings.totdRecord.bestMillis)
            }

            // Lock result first; keep Breakwater Sprint finish 1-tap instant-retry while optional replay stays on card
            val autoFinishReplay = r.track != EmberEngine.BREAKWATER_TRACK_ID &&
                !st.settings.reducedMotion && finishReplayFrames.size >= 10 && r.mode != EmberMode.OPEN_ROAM && r.mode != EmberMode.SPECTATE_SABOTAGE && !r.busted && !r.eliminated
            if (autoFinishReplay) {
                activeFinishReplayMode = true
                finishReplayCursor = 0
                finishReplayStartNs = SystemClock.elapsedRealtimeNanos()
            } else {
                activeFinishReplayMode = false
            }

            _ui.update {
                it.copy(
                    phase = if (autoFinishReplay) EmberScreenPhase.REPLAY else EmberScreenPhase.RESULT,
                    isFinishReplay = autoFinishReplay,
                    player2FinishMillis = if (r.mode == EmberMode.DUEL) finishMillis else it.player2FinishMillis,
                    currentFinishMillis = finishMillis,
                    isNewBest = isPb,
                    sectorSplitsMs = player.sectorSplitsMs.toList(),
                    pbDeltaMillis = pbDelta,
                    cleanCornerExits = player.cleanCornerExits,
                    place = if (r.mode == EmberMode.TIME) 1 else r.place,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    isEliminated = r.eliminated,
                    isBusted = r.busted,
                    lastEarnedXp = totalXp + achXp,
                    lastEarnedCredits = totalCredits + achCr,
                    newAchievements = achEval.newlyUnlocked,
                    sponsorBonusCredits = sponsorPayout,
                    rivalBeatNote = defeatedHeatedRivalName?.let { n -> "Beat Rival $n (+$rivalBonusCr CR)" },
                    carScratchAfter = updatedScratch,
                    hasLastReplay = replayRec != null || finishReplayFrames.isNotEmpty(),
                    driftScore = player.driftScore.toInt(),
                    collectiblesPicked = player.collectibles,
                    takedowns = player.takedowns,
                    nearMisses = player.nearMisses,
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
        }
        pushRenderSnapshotLocked(isPortrait = false)
    }

    private fun buildRenderPosesLocked(r: EmberRun): List<EmberRenderCarPose> {
        val alpha = if (hasPrevRenderPoses) lastInterpAlpha else 1.0
        return r.cars.map { c ->
            val isP1 = c.index == 0
            val pScratch = if (isP1) (latestSettings.carWear[c.spec.id]?.scratchPct ?: 0) else 0
            val canInterp = hasPrevRenderPoses && c.index in prevRenderS.indices && abs(c.s - prevRenderS[c.index]) < 12.0
            val drawS = if (canInterp) prevRenderS[c.index] + (c.s - prevRenderS[c.index]) * alpha else c.s
            val drawX = if (canInterp) prevRenderX[c.index] + (c.x - prevRenderX[c.index]) * alpha else c.x
            val drawYaw = if (canInterp) prevRenderYaw[c.index] + (c.yaw - prevRenderYaw[c.index]) * alpha else c.yaw
            val drawJumpY = if (canInterp) prevRenderJumpY[c.index] + (c.jumpY - prevRenderJumpY[c.index]) * alpha else c.jumpY
            EmberRenderCarPose(
                index = c.index,
                specId = c.spec.id,
                s = drawS,
                x = drawX,
                jumpY = drawJumpY,
                jumpVz = c.jumpVz,
                landingComp = c.landingCompSec,
                v = c.v,
                yaw = drawYaw,
                roll = c.roll,
                steer = c.steer,
                brake = c.brake,
                boost = c.boost,
                surge = c.surge,
                slide = c.slide,
                effect = c.effect,
                impactSeverity = c.impactSeverity,
                lastHitLocalX = c.lastHitLocalX,
                lastHitLocalS = c.lastHitLocalS,
                lastHitTick = c.lastHitTick,
                exitBoostFlare = c.exitBoostFlareSec,
                inTunnel = c.inTunnel,
                abilityActiveKind = c.abilityActiveKind,
                abilityActiveSec = c.abilityActiveSec,
                empSlowSec = c.empSlowSec,
                wheelAngleRad = wheelAngles[c.index],
                isGhost = false,
                isPolice = c.isPolice,
                eliminated = c.eliminated,
                paintIndex = if (isP1) latestSettings.paintIndex else 0,
                decalId = if (isP1) latestSettings.decalId else "none",
                bodyKitId = if (isP1) latestSettings.bodyKitId else "stock",
                wheelId = if (isP1) latestSettings.wheelId else "stock",
                wheelWetL = c.wheelWetL,
                wheelWetR = c.wheelWetR,
                wheelWaterDepth = c.wheelWaterDepth,
                surfaceMat = c.surfaceMat,
                scratchPct = pScratch,
                rivalHeat = c.rivalHeat,
                displayName = if (isP1) "" else (c.rivalName ?: ""),
                isRemotePlayer = false,
                health = c.health,
                tyrePunctured = c.tyrePunctured,
                engineOverheated = c.engineOverheated,
                isBoss = c.isBoss,
            )
        }
    }

    private fun pushRenderSnapshotLocked(isPortrait: Boolean) {
        val r = activeRun
        val st = _ui.value
        val nowNsProj = SystemClock.elapsedRealtimeNanos()
        val lanPeers = buildList {
            fun extS(pose: EmberLanRemoteCarState, recvNs: Long): Double {
                if (recvNs <= 0L) return pose.s
                val dtSec = ((nowNsProj - recvNs) / 1_000_000_000.0).coerceIn(0.0, 0.45)
                return pose.s + pose.v * dtSec
            }
            val lActive = lanManager.status.value as? EmberLanStatus.ActiveMatch
            if (lActive != null) {
                if (lActive.role == EmberLanRole.HOST) {
                    val g = lActive.remoteGuest
                    val gs = extS(g, lanLastGuestPoseNs)
                    add(
                        EmberRenderCarPose(
                            index = 77, specId = g.carId, s = gs, x = g.x, jumpY = g.jumpY,
                            v = g.v, yaw = g.yaw, roll = g.roll, steer = g.steer, brake = g.brake,
                            boost = g.boost, surge = if (g.boost) 0.5 else 0.0, slide = 0.0,
                            wheelAngleRad = (r.time * g.v / 0.365).toFloat(), paintIndex = 4,
                            displayName = g.name.ifBlank { "Friend" }, isRemotePlayer = true,
                        ),
                    )
                } else {
                    if (lActive.role == EmberLanRole.RACER) {
                        val h = lActive.remoteHost
                        val hs = extS(h, lanLastHostPoseNs)
                        add(
                            EmberRenderCarPose(
                                index = 77, specId = h.carId, s = hs, x = h.x, jumpY = h.jumpY,
                                v = h.v, yaw = h.yaw, roll = h.roll, steer = h.steer, brake = h.brake,
                                boost = h.boost, surge = if (h.boost) 0.5 else 0.0, slide = 0.0,
                                wheelAngleRad = (r.time * h.v / 0.365).toFloat(), paintIndex = 1,
                                displayName = h.name.ifBlank { "Host" }, isRemotePlayer = true,
                            ),
                        )
                    } else {
                        val h = lActive.remoteHost
                        val hs = extS(h, lanLastHostPoseNs)
                        add(
                            EmberRenderCarPose(
                                index = 77, specId = h.carId, s = hs, x = h.x, jumpY = h.jumpY,
                                v = h.v, yaw = h.yaw, roll = h.roll, steer = h.steer, brake = h.brake,
                                boost = h.boost, surge = if (h.boost) 0.5 else 0.0, slide = 0.0,
                                wheelAngleRad = (r.time * h.v / 0.365).toFloat(), paintIndex = 1,
                                displayName = h.name.ifBlank { "Host" }, isRemotePlayer = true,
                            ),
                        )
                        val g = lActive.remoteGuest
                        val gs = extS(g, lanLastGuestPoseNs)
                        add(
                            EmberRenderCarPose(
                                index = 78, specId = g.carId, s = gs, x = g.x, jumpY = g.jumpY,
                                v = g.v, yaw = g.yaw, roll = g.roll, steer = g.steer, brake = g.brake,
                                boost = g.boost, surge = if (g.boost) 0.5 else 0.0, slide = 0.0,
                                wheelAngleRad = (r.time * g.v / 0.365).toFloat(), paintIndex = 4,
                                displayName = g.name.ifBlank { "Guest" }, isRemotePlayer = true,
                            ),
                        )
                    }
                }
            } else if (onlineMatchIdActive != null) {
                val remote = onlineRemotePoseState
                if (remote != null) {
                    val rs = extS(remote, onlineRemotePoseRecvNs)
                    add(
                        EmberRenderCarPose(
                            index = 77, specId = remote.carId, s = rs, x = remote.x, jumpY = remote.jumpY,
                            v = remote.v, yaw = remote.yaw, roll = remote.roll, steer = remote.steer, brake = remote.brake,
                            boost = remote.boost, surge = if (remote.boost) 0.5 else 0.0, slide = 0.0,
                            wheelAngleRad = (r.time * remote.v / 0.365).toFloat(), paintIndex = 4,
                            displayName = remote.name.ifBlank { onlineOpponentName ?: "Friend" }, isRemotePlayer = true,
                        ),
                    )
                } else {
                    // Show opponent's starting grid car immediately before their first pose packet arrives
                    add(
                        EmberRenderCarPose(
                            index = 77, specId = "gt_ember", s = 0.0, x = if (onlinePlayerIsP1) 1.45 else -1.45, jumpY = 0.0,
                            v = 0.0, yaw = 0.0, roll = 0.0, steer = 0.0, brake = false,
                            boost = false, surge = 0.0, slide = 0.0,
                            wheelAngleRad = 0f, paintIndex = 4,
                            displayName = onlineOpponentName ?: "Friend", isRemotePlayer = true,
                        ),
                    )
                }
            }
        }
        val poses = buildRenderPosesLocked(r) + lanPeers
        val ghostCar = ghostPlayer?.car?.let { gc ->
            EmberRenderCarPose(
                index = 1,
                specId = r.cars.firstOrNull()?.spec?.id ?: "gt_ember",
                s = gc.s,
                x = gc.x,
                jumpY = gc.jumpY,
                v = gc.v,
                yaw = gc.yaw,
                roll = gc.roll,
                steer = gc.steer,
                brake = false,
                boost = gc.boost,
                surge = gc.surge,
                slide = 0.0,
                wheelAngleRad = 0f,
                isGhost = true,
            )
        }
        val ph = st.phase
        val trafficPoses = r.trafficCars.map { tc ->
            val spec = if (tc.isSuv) EmberEngine.carSpecById("scorpio_n") else EmberEngine.carSpecById("skyline_r34")
            EmberRenderCarPose(
                index = 40 + tc.id,
                specId = spec.id,
                s = tc.s,
                x = tc.x,
                v = tc.v,
                yaw = if (tc.oncoming) Math.PI else 0.0,
                roll = 0.0,
                steer = 0.0,
                brake = false,
                boost = false,
                surge = 0.0,
                slide = 0.0,
                wheelAngleRad = (r.time * tc.v / 0.365).toFloat(),
                paintIndex = (tc.colorIndex + 3) % EmberWorldCatalog.paintSwatches.size,
                trafficKind = tc.kind,
                isAccident = tc.isAccident,
            )
        }
        val effectiveTod = if (!r.classicHandling && (r.mode == EmberMode.LONG_DRIVE || r.mode == EmberMode.OPEN_ROAM || r.weather == EmberWeather.DYNAMIC)) {
            when (((r.time / 65.0).toInt()) % 3) {
                0 -> r.timeOfDay
                1 -> EmberTimeOfDay.DUSK
                else -> EmberTimeOfDay.NIGHT
            }
        } else r.timeOfDay
        glRenderer.submitFrame(
            EmberRenderFrame(
                trackId = r.track,
                track = r.t,
                road = r.road,
                features = r.features,
                dynamicFeatures = r.dynamicFeatures.toList(),
                trackLen = r.t.len,
                laps = r.laps,
                totalDistance = r.totalDistance,
                lapSpanX = r.lapSpanX,
                lapSpanZ = r.lapSpanZ,
                timeSec = r.time,
                cars = poses,
                focusCarIndex = if (r.mode == EmberMode.SPECTATE_SABOTAGE) spectateCarIdx.coerceIn(0, poses.lastIndex.coerceAtLeast(0)) else 0,
                ghostCar = ghostCar,
                isMenuPreview = ph == EmberScreenPhase.MENU || ph == EmberScreenPhase.GARAGE || ph == EmberScreenPhase.CAREER_HUB || ph == EmberScreenPhase.TRACK_EDITOR || ph == EmberScreenPhase.TOTD_HUB || ph == EmberScreenPhase.LAN_HUB,
                isPortrait = isPortrait,
                isFinishReplay = activeFinishReplayMode && ph == EmberScreenPhase.REPLAY,
                farCamera = latestSettings.farCamera,
                cameraMode = resolvedCameraMode(),
                lookBack = controlState.uiLookBackHeld,
                lookYawOffsetDeg = st.lookYawOffsetDeg,
                mirrorEnabled = latestSettings.mirrorEnabled,
                cameraFovBiasDeg = latestSettings.cameraFovBiasDeg,
                cameraHeightBiasM = latestSettings.cameraHeightBiasM,
                cameraDistBiasM = latestSettings.cameraDistBiasM,
                weather = r.weather,
                sabotageRainActive = r.activeRainSabotageSec > 0.0,
                timeOfDay = effectiveTod,
                colorBlindMode = resolvedColorBlind(),
                isSplitScreen = r.mode == EmberMode.SPLIT_SCREEN,
                isPhotoMode = ph == EmberScreenPhase.PHOTO_MODE,
                photoOrbitDeg = st.photoOrbitDeg,
                photoZoom = st.photoZoom,
                photoHeightOffsetM = st.photoHeightOffsetM,
                photoTiltDeg = st.photoTiltDeg,
                photoFovDeg = st.photoFovDeg,
                photoExposureEv = st.photoExposureEv,
                isStudioInspect = st.isStudioInspect,
                effectsDisabled = st.effectsDisabled,
                reducedMotion = latestSettings.reducedMotion,
                reducedFlashes = latestSettings.reducedFlashes,
                lowDetail = latestSettings.fps30Cap || resolvedQualityTier() == EmberQualityTier.LOW,
                qualityTier = resolvedQualityTier(),
                introSweepFrac = (introSweepSec / 1.4).toFloat().coerceIn(0f, 1f),
                hazardsEnabled = r.features.isNotEmpty() || r.t.hasTunnels,
                reversed = r.reversed,
                mirrored = r.mirrored,
                classicHandling = r.classicHandling,
                trafficCars = trafficPoses,
                roadblock = r.pursuitState.roadblock,
                spikeStrip = r.pursuitState.spikeStrip,
                helicopter = r.pursuitState.helicopter,
                fallingRocks = r.fallingRocks.toList(),
                brokenBarrierKeys = r.brokenBarrierKeys.toSet(),
                forkOffer = r.longDriveActiveFork,
            ),
        )
    }

    private fun publishHudLocked(nowNs: Long, force: Boolean) {
        val r = activeRun
        val st = _ui.value
        val heldChanged = st.leftHeld != controlState.uiLeftHeld ||
            st.rightHeld != controlState.uiRightHeld ||
            st.brakeHeld != controlState.uiBrakeHeld ||
            st.boostHeld != controlState.uiBoostHeld ||
            st.gasHeld != controlState.uiGasHeld ||
            st.abilityHeld != controlState.uiAbilityHeld ||
            st.p2LeftHeld != controlState.uiP2LeftHeld ||
            st.p2RightHeld != controlState.uiP2RightHeld

        if (!force && !heldChanged && (nowNs - lastHudPublishNs) < 58_000_000L) return
        lastHudPublishNs = nowNs

        val player = r.cars[0]
        val p2 = r.cars.getOrNull(1)
        val warning = computeTurnWarning(r, player)
        val totalDist = max(1, r.totalDistance)
        val markers = r.cars.reversed().map { c ->
            EmberCarProgressUi(index = c.index, fraction = EmberEngine.sat(c.s / totalDist).toFloat(), isPlayer = c.index == 0)
        }
        val ghostFrac = ghostPlayer?.car?.let { EmberEngine.sat(it.s / totalDist).toFloat() }
        val curLap = if (r.laps <= 1 || r.t.len <= 0) 1 else (kotlin.math.floor(player.s / r.t.len).toInt() + 1).coerceIn(1, r.laps)
        val featureAlert = when (player.activeFeature) {
            EmberFeatureKind.BOOST_PAD -> "NITRO PAD BOOST!"
            EmberFeatureKind.WET_SLICK -> "WET SLICK SECTOR"
            EmberFeatureKind.GRAVEL_SLIDE -> "GRAVEL SLIDE"
            EmberFeatureKind.PIT_LANE -> "PIT STOP SERVICING"
            EmberFeatureKind.SHORTCUT_ENTRY -> "APEX SHORTCUT +SPEED"
            else -> r.features.firstOrNull {
                val dist = it.s - player.s
                dist in 12.0..95.0 && (it.kind == EmberFeatureKind.CHICANE_BARRIER || it.kind == EmberFeatureKind.BOOST_PAD || it.kind == EmberFeatureKind.JUMP_RAMP)
            }?.let { upcoming ->
                val d = ((upcoming.s - player.s).toInt() / 5) * 5
                when (upcoming.kind) {
                    EmberFeatureKind.CHICANE_BARRIER ->
                        if (upcoming.x < 0) "BARRIER LEFT · STEER RIGHT ${d}M" else "BARRIER RIGHT · STEER LEFT ${d}M"
                    EmberFeatureKind.BOOST_PAD -> "NITRO STRIP AHEAD ${d}M"
                    EmberFeatureKind.JUMP_RAMP -> "JUMP RAMP AHEAD ${d}M"
                    else -> null
                }
            }
        }
        val calloutAgeOk = r.calloutTick > 0 && (r.tick - r.calloutTick) < 240
        val elimRem = if (r.mode == EmberMode.ELIMINATION) max(0, (15.0 - r.elimTimerSec).toInt() + 1) else null

        _ui.update {
            it.copy(
                place = r.place,
                totalCars = r.cars.size,
                speedKmh = (player.v * 3.6).toInt(),
                p2SpeedKmh = p2?.let { c -> (c.v * 3.6).toInt() } ?: 0,
                nitro = player.nitro.toFloat(),
                p2Nitro = p2?.nitro?.toFloat() ?: 1f,
                isBoosting = player.boost,
                clockMillis = (r.time * 1000.0).toLong(),
                remainingMeters = max(0, (r.totalDistance - player.s).toInt()),
                currentLap = curLap,
                laps = r.laps,
                totalDistanceMeters = r.totalDistance,
                cleanCornerExits = player.cleanCornerExits,
                exitBoostFlare = (player.exitBoostFlareSec / 0.65).toFloat().coerceIn(0f, 1f),
                crashFlash = crashFlashLevel.coerceIn(0f, 1f),
                progressMarkers = markers,
                ghostProgress = ghostFrac,
                countdownSec = countdownRemainingSec.toFloat(),
                turnWarning = warning,
                leftHeld = controlState.uiLeftHeld,
                rightHeld = controlState.uiRightHeld,
                brakeHeld = controlState.uiBrakeHeld,
                boostHeld = controlState.uiBoostHeld,
                gasHeld = controlState.uiGasHeld,
                abilityHeld = controlState.uiAbilityHeld,
                abilitiesEnabled = !r.classicHandling && r.mode != EmberMode.TIME && r.mode != EmberMode.DUEL && r.mode != EmberMode.SPECTATE_SABOTAGE,
                abilityId = player.abilityId,
                abilityShortName = com.duelarena.core.EmberDriverAbility.fromId(player.abilityId).shortName,
                abilityReadyFrac = (1.0 - (player.abilityCooldownSec / com.duelarena.core.EmberDriverAbility.fromId(player.abilityId).cooldownSec)).toFloat().coerceIn(0f, 1f),
                abilityCooldownSec = kotlin.math.ceil(player.abilityCooldownSec).toInt().coerceAtLeast(0),
                abilityActiveSec = player.abilityActiveSec.toFloat().coerceAtLeast(0f),
                abilityAccentHex = com.duelarena.core.EmberDriverAbility.fromId(player.abilityId).accentHex,
                tandemScore = r.tandemScore,
                tandemProximity = r.tandemProximity.toFloat(),
                copBustedCount = r.copBustedCount,
                copTargetCount = r.copTargetCount,
                demolitionScore = r.demolitionScore,
                p2LeftHeld = controlState.uiP2LeftHeld,
                p2RightHeld = controlState.uiP2RightHeld,
                p2BrakeHeld = controlState.uiP2BrakeHeld,
                p2BoostHeld = controlState.uiP2BoostHeld,
                activeFeatureAlert = featureAlert,
                healthPct = (player.health * 100.0).toInt().coerceIn(0, 100),
                tyrePct = (player.tyreHealth * 100.0).toInt().coerceIn(0, 100),
                fuelPct = (player.fuel * 100.0).toInt().coerceIn(0, 100),
                driftScore = player.driftScore.toInt(),
                collectiblesPicked = player.collectibles,
                nearMisses = player.nearMisses,
                takedowns = player.takedowns,
                isDrafting = player.isDrafting,
                isAirborne = player.jumpY > 0.12,
                rewindsLeft = rewindsRemaining,
                canRewind = rewindsRemaining > 0 && rewindBuffer.isNotEmpty() && st.phase == EmberScreenPhase.RACING && r.mode != EmberMode.SPLIT_SCREEN,
                elimCountdownSec = elimRem,
                bustedPct = ((r.bustedSec / 2.5) * 100.0).toInt().coerceIn(0, 100),
                activeCallout = if (calloutAgeOk) r.calloutText else null,
                relayLeg = r.relayLeg,
                spectateFocusCarIndex = spectateCarIdx,
                sabotageCooldownSec = ((5_000_000_000L - (nowNs - sabotageLastTriggerNs)) / 1_000_000_000L).toInt().coerceIn(0, 5),
                activeSabotageRain = r.activeRainSabotageSec > 0.0,
                musicState = lastMusicUiState,
                currentMusicTitle = resolvedCurrentMusicTitle(latestSettings),
                manualShiftActive = r.manualShift,
                gear = player.gear,
                rpmNorm = player.rpmNorm,
                pursuitPhase = r.pursuitState.phase,
                pursuitHeat = r.pursuitState.heatLevel,
                pursuitCooldownSec = max(0.0, 8.0 - r.pursuitState.cooldownSec).toFloat(),
                roadblockAhead = r.pursuitState.roadblock != null,
                enduranceClockSec = r.enduranceState?.clockSec?.toFloat() ?: 0f,
                enduranceDistM = r.enduranceState?.distanceMeters ?: 0,
                enduranceCleanSectors = r.enduranceState?.cleanSectors ?: 0,
                enduranceGatesCleared = r.enduranceState?.gatesCleared ?: 0,
                longDriveDistM = r.longDriveTotalDistM,
                longDriveFork = r.longDriveActiveFork,
                activeViewpointNote = activeViewpointMsg,
                roamDuelActive = r.roamDuel.active,
                roamDuelRivalName = r.roamDuel.rivalName.ifEmpty { null },
                roamDuelLeadM = r.roamDuel.leadMeters.toFloat(),
                roamDuelHoldSec = r.roamDuel.holdSec.toFloat(),
                roamDuelSuspended = r.roamDuel.suspended,
                nearbyRoamDuelRival = if ((r.mode == EmberMode.OPEN_ROAM || r.mode == EmberMode.LONG_DRIVE) && !r.roamDuel.active) {
                    r.cars.drop(1).firstOrNull { !it.isPolice && !it.eliminated && it.index !in r.roamDuel.challengedCarIndices && abs(it.s - player.s) <= 105.0 }
                        ?.let { it.rivalName ?: it.spec.name }
                } else null,
                activeNightCupStage = activeNightCupStageIdx,
                isStuntTrial = r.mode == EmberMode.STUNT_TRIAL || r.track == EmberEngine.STUNT_TRACK_ID,
                engineTemp = player.engineTemp.toFloat().coerceIn(0f, 1f),
                engineOverheated = player.engineOverheated,
                tyrePunctured = player.tyrePunctured,
                comboMult = player.comboMult,
                comboPoints = player.comboPoints,
                timeBombSec = r.timeBombSec.toFloat(),
                trafficRushSec = r.trafficRushTimerSec.toFloat(),
                heliActive = r.pursuitState.helicopter.active,
                heliSpotlightLock = r.pursuitState.spotlightOnPlayer,
                spikeStripAhead = r.pursuitState.spikeStrip != null && r.pursuitState.spikeStrip?.triggered == false,
                crackedWindshield = player.health < 0.58,
                brokenHeadlight = player.health < 0.65,
            )
        }
    }

    private fun currentAudioMix(s: EmberSettings): EmberAudioMix =
        EmberAudioMix(
            musicVolume = s.musicVolume,
            engineVolume = s.engineVolume,
            tyreVolume = s.tyreVolume,
            collisionVolume = s.collisionVolume,
            environmentVolume = s.environmentVolume,
        ).clamped()

    private fun resolvedCurrentMusicTitle(s: EmberSettings): String {
        return if (s.useCustomMusic && s.localMusicTracks.isNotEmpty()) {
            playlistQueue.currentTrack?.title
                ?: s.localMusicTracks.getOrNull(s.currentMusicTrackIndex.coerceIn(0, s.localMusicTracks.lastIndex))?.title
                ?: "Local Track"
        } else {
            "Adaptive Synth · ${lastMusicUiState.label}"
        }
    }

    private fun syncAudioAndMusicLocked(
        r: EmberRun,
        sfxActive: Boolean,
        boostActive: Boolean,
        throttle: Double = 0.0,
        finishedOverride: Boolean = false,
    ) {
        val s = latestSettings
        val phase = _ui.value.phase
        val activeFocus = activityResumed && windowHasFocus
        val isPausedOrBlocked = phase == EmberScreenPhase.PAUSED || phase == EmberScreenPhase.HANDOFF || !activeFocus
        val isRacingOrGrid = (phase == EmberScreenPhase.RACING || phase == EmberScreenPhase.REPLAY) && !_ui.value.isGridLoading
        val isResultVictory = phase == EmberScreenPhase.RESULT || finishedOverride
        val allowMusic = s.sound && s.musicEnabled && !isPausedOrBlocked &&
            (!s.musicBetweenRacesOnly || !isRacingOrGrid) &&
            (isRacingOrGrid || isResultVictory || s.musicBetweenRacesOnly || (s.useCustomMusic && localMusicAuditioning))

        val player = r.cars.firstOrNull()
        val progressFrac = if (player != null && r.totalDistance > 0) (player.s / r.totalDistance).coerceIn(0.0, 1.0) else 0.0
        val mus = EmberMusicDirector.resolve(
            isRacingPhase = isRacingOrGrid,
            isCountingDown = countdownRemainingSec > 0.0,
            isFinished = isResultVictory,
            place = r.place,
            speedMs = player?.v ?: 0.0,
            referenceTopMs = if (r.track == EmberEngine.BREAKWATER_TRACK_ID) 59.0 else 68.0,
            boostActive = boostActive,
            driftIntensity = player?.slide ?: 0.0,
            progressFrac = progressFrac,
        )
        lastMusicUiState = mus.state

        val wantCustomPlay = allowMusic && s.useCustomMusic && !playlistQueue.isEmpty && !playlistQueue.stoppedAtEnd
        if (wantCustomPlay && !localMusicPlayer.isLocalDeckAudible) {
            playlistQueue.currentTrack?.let { localMusicPlayer.playTrack(it.uri, crossfadeMs = 900L) }
        } else if (!wantCustomPlay && localMusicPlayer.isLocalDeckAudible) {
            localMusicPlayer.pauseSmoothly()
        }

        val mix = currentAudioMix(s)
        localMusicPlayer.updateMixAndEvent(
            audible = wantCustomPlay,
            musicVolume = mix.musicVolume,
            musicState = mus.state,
            musicIntensity = mus.intensityGain,
        )

        val rainLevel = when {
            r.activeRainSabotageSec > 0.0 || r.weather == EmberWeather.STORM -> 1f
            r.weather == EmberWeather.RAIN -> 0.85f
            r.weather == EmberWeather.DYNAMIC && player != null && ((player.s / 550.0).toInt() and 1) == 1 -> 0.7f
            else -> 0f
        }
        audioEngine.updateTelemetry(
            activeAndSoundOn = sfxActive && s.sound && activeFocus && !isPausedOrBlocked,
            speedMs = player?.v ?: 0.0,
            slide = player?.slide ?: 0.0,
            surge = player?.surge ?: 0.0,
            throttle = throttle,
            reducedMotionEnabled = s.reducedMotion,
            hapticsEnabled = hapticsGlobalEnabled && s.vibrationStrength > 0.05f,
            musicEnabled = s.musicEnabled,
            commentatorEnabled = s.commentatorEnabled,
            rpmNorm = player?.rpmNorm ?: 0.35f,
            gear = player?.gear ?: 1,
            inTunnel = player?.inTunnel ?: false,
            onBridge = player?.onBridge ?: false,
            rainLevel = rainLevel,
            wheelWaterDepth = (player?.wheelWaterDepth ?: 0.0).toFloat(),
            musicState = mus.state,
            musicTempoBpm = mus.tempoBpm,
            musicIntensity = mus.intensityGain,
            musicHarmonicDrive = mus.harmonicDrive,
            mix = mix,
            externalLocalMusicActive = localMusicPlayer.isLocalDeckAudible,
            musicAudibleOverride = allowMusic,
        )
    }

    private fun computeTurnWarning(r: EmberRun, p: EmberCar): EmberTurnWarningUi? {
        if (p.v <= 9.0) return null
        val curThresh = if (r.track == EmberEngine.BREAKWATER_TRACK_ID) 0.0024 else 0.0042
        val lookThresh = if (r.track == EmberEngine.BREAKWATER_TRACK_ID) 0.0030 else 0.0048
        val curBend = abs(EmberEngine.bend(r.t, p.s))
        var d = if (curBend >= curThresh) 0 else 10
        while (d <= 128 && abs(EmberEngine.bend(r.t, p.s + d)) < lookThresh) {
            d += 3
        }
        if (d > 128 || p.s + d >= r.totalDistance) return null
        val k = EmberEngine.bend(r.t, p.s + d)
        val canStartDrift = p.v >= (r.config.driftMinSpeedKmh / 3.6 - 0.5) && !p.driftActive && (d <= 55 || curBend >= curThresh)
        return EmberTurnWarningUi(
            turnRight = sign(k) > 0,
            isNow = d < 22,
            distanceMeters = ((d + 2) / 5) * 5,
            urgent = abs(k) > 0.0075,
            driftPrompt = canStartDrift,
        )
    }

    override fun onCleared() {
        lanManager.closeSession(notify = false)
        audioEngine.stop()
        localMusicPlayer.release()
        super.onCleared()
    }

    class Factory(
        private val context: Context,
        private val storage: EmberStorage,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EmberRaceViewModel(context.applicationContext, storage) as T
        }
    }
}
