package com.duelarena.app.ember

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duelarena.core.EmberBodyKit
import com.duelarena.core.EmberCameraMode
import com.duelarena.core.EmberCar
import com.duelarena.core.EmberCarWearRecord
import com.duelarena.core.EmberColorBlindMode
import com.duelarena.core.EmberCustomTrackConfig
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberFeatureKind
import com.duelarena.core.EmberGhostBuilder
import com.duelarena.core.EmberGhostPlayer
import com.duelarena.core.EmberInput
import com.duelarena.core.EmberMode
import com.duelarena.core.EmberRivalRecord
import com.duelarena.core.EmberRun
import com.duelarena.core.EmberRunSnapshot
import com.duelarena.core.EmberSabotageKind
import com.duelarena.core.EmberTimeOfDay
import com.duelarena.core.EmberTotdAttemptRecord
import com.duelarena.core.EmberTrack
import com.duelarena.core.EmberTrackOfDaySpec
import com.duelarena.core.EmberWeather
import com.duelarena.core.EmberWorldCatalog
import com.duelarena.core.LiveryDto
import com.duelarena.core.RoadNode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val isTotdRun: Boolean = false,
    val totdSpec: EmberTrackOfDaySpec = EmberEngine.trackOfDayForDate("2026-12-31"),
    val relayLeg: Int = 1,
    val isRelayHandover: Boolean = false,
    val spectateFocusCarIndex: Int = 0,
    val sabotageCooldownSec: Int = 0,
    val activeSabotageRain: Boolean = false,
    val rivalBeatNote: String? = null,
    val carScratchAfter: Int = 0,
)

class EmberRaceViewModel(
    private val context: Context,
    private val storage: EmberStorage,
) : ViewModel() {

    val controlState = EmberControlState()
    val audioEngine = EmberAudioEngine(context)

    private val _ui = MutableStateFlow(EmberHudUiState())
    val ui: StateFlow<EmberHudUiState> = _ui.asStateFlow()

    private val roadCache = arrayOfNulls<List<RoadNode>>(EmberEngine.tracks.size)
    private val stateLock = Any()

    private var latestSettings = EmberSettings()
    private var hapticsGlobalEnabled = true
    private lateinit var activeRun: EmberRun
    private var wheelAngles = FloatArray(6)
    private var onOnlineFinishCallback: ((finishMillis: Long, topSpeedKmh: Int) -> Unit)? = null
    private var activeCareerId: String? = null
    private var ghostBuilder: EmberGhostBuilder? = null
    private var ghostPlayer: EmberGhostPlayer? = null
    private var replayPlayer: EmberGhostPlayer? = null
    private val rewindBuffer = ArrayDeque<EmberRunSnapshot>(10)
    private var rewindsRemaining = 4
    private var lastSnapshotTick = -60
    private var lastCalloutTickSeen = -1

    private var lastFrameTickNs = 0L
    private var accumulatorSec = 0.0
    private var countdownRemainingSec = 0.0
    private var windowHasFocus = true
    private var activityResumed = true
    private var prevBrakeSoundHaptic = false
    private var prevBoostState = false
    private var lastImpactRemaining = 0.0
    private var maxSpeedObservedKmh = 0
    private var lastHudPublishNs = 0L
    private var sabotageLastTriggerNs = 0L
    private var spectateCarIdx = 0
    private var activeTotdRun = false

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
                synchronized(stateLock) {
                    val phase = _ui.value.phase
                    if (needsMenuRebuild && (phase == EmberScreenPhase.MENU || phase == EmberScreenPhase.GARAGE || phase == EmberScreenPhase.TRACK_EDITOR || phase == EmberScreenPhase.TOTD_HUB)) {
                        val cur = _ui.value
                        activeRun = buildMenuPreviewRun(cur.trackIndex, cur.mode, cur.level, s.raceCarCount, s.selectedCarId)
                        _ui.update {
                            it.copy(
                                settings = s,
                                selectedCarId = s.selectedCarId,
                                totalCars = activeRun.cars.size,
                                customTrackName = activeCustomTrackConfig()?.name,
                                remainingMeters = activeRun.t.len,
                                reversedTrack = s.reversedTrack,
                                mirroredTrack = s.mirroredTrack,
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
                            )
                        }
                    }
                }
            }
        }
        audioEngine.start()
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
                    remainingMeters = activeRun.t.len,
                )
            }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun selectLevel(level: Int) {
        synchronized(stateLock) {
            val lvl = level.coerceIn(0, 2)
            activeRun = buildMenuPreviewRun(_ui.value.trackIndex, _ui.value.mode, lvl, latestSettings.raceCarCount)
            _ui.update { it.copy(level = lvl) }
            pushRenderSnapshotLocked(isPortrait = true)
        }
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

    fun openGarage() { _ui.update { it.copy(phase = EmberScreenPhase.GARAGE) } }
    fun closeGarage() { _ui.update { it.copy(phase = EmberScreenPhase.MENU) } }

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
        onOnlineFinishCallback = null
        updateSetting {
            it.copy(
                selectedCustomTrackId = "",
                weather = ev.weather.name,
                timeOfDay = ev.timeOfDay.name,
            )
        }
        _ui.update { it.copy(trackIndex = ev.trackIndex, mode = mode, activeCareerEventId = ev.id) }
        startFreshRun(ev.trackIndex, mode, level = 1, duelTurn = 1, p1Millis = 0L, carCount = latestSettings.raceCarCount)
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
        updateSetting {
            when (next) {
                com.duelarena.core.EmberControlPreset.CLASSIC -> it.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = true, tiltEnabled = false)
                com.duelarena.core.EmberControlPreset.MIRRORED -> it.copy(controlPreset = next.name, mirroredControls = true, autoThrottle = true, tiltEnabled = false)
                com.duelarena.core.EmberControlPreset.THUMB_AUTO -> it.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = true, tiltEnabled = false)
                com.duelarena.core.EmberControlPreset.TILT_PRO -> it.copy(controlPreset = next.name, mirroredControls = false, autoThrottle = false, tiltEnabled = true)
            }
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
        _ui.update { it.copy(phase = EmberScreenPhase.PHOTO_MODE, photoOrbitDeg = 28f, photoZoom = 1.0f) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun updatePhotoCamera(orbitDeg: Float, zoom: Float) {
        _ui.update { it.copy(photoOrbitDeg = orbitDeg.coerceIn(-180f, 180f), photoZoom = zoom.coerceIn(0.6f, 1.8f)) }
        synchronized(stateLock) { pushRenderSnapshotLocked(isPortrait = false) }
    }

    fun closePhotoMode() {
        _ui.update { it.copy(phase = EmberScreenPhase.PAUSED) }
    }

    fun startReplayPlayback() {
        viewModelScope.launch {
            val rec = storage.loadLastReplay() ?: return@launch
            val road = roadForTrack(rec.track)
            synchronized(stateLock) {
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
                )
                replayPlayer = EmberGhostPlayer(rec)
                wheelAngles.fill(0f)
                accumulatorSec = 0.0
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                _ui.update { it.copy(phase = EmberScreenPhase.REPLAY, countdownSec = 0f) }
                pushRenderSnapshotLocked(isPortrait = false)
            }
        }
    }

    fun startOnlineSprint(track: Int, carCount: Int, level: Int, coopRelay: Boolean = false, onFinished: (Long, Int) -> Unit) {
        onOnlineFinishCallback = onFinished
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

    fun startRaceFromMenu() {
        onOnlineFinishCallback = null
        activeTotdRun = false
        val st = _ui.value
        if (st.mode == EmberMode.SPECTATE_SABOTAGE) {
            startSpectateMode()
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
        val st = _ui.value
        if (st.isTotdRun) {
            startTotdAttempt()
            return
        }
        startFreshRun(st.trackIndex, st.mode, st.level, duelTurn = st.duelPlayer, p1Millis = st.player1FinishMillis, carCount = latestSettings.raceCarCount)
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
    ) {
        controlState.clearAll()
        val revFlag = overrideReversed ?: (if (isOnline) false else latestSettings.reversedTrack)
        val mirFlag = overrideMirrored ?: (if (isOnline) false else latestSettings.mirroredTrack)
        val customCfg = overrideCustomCfg ?: if (isOnline) null else activeCustomTrackConfig()
        val customTrack = customCfg?.let { EmberEngine.makeTrackFromCustom(it) }
        val baseTransformed = customTrack?.let { EmberEngine.transformTrack(it, revFlag, mirFlag) }
        val road = when {
            baseTransformed != null -> EmberEngine.makeRoad(baseTransformed)
            mode == EmberMode.DRAG -> EmberEngine.makeRoad(EmberEngine.tracks[track].copy(len = 1050, a = 0.0, b = 0.0, rise = 0.0, extraTurnAmp = 0.0, hasTunnels = false))
            revFlag || mirFlag -> EmberEngine.makeRoad(EmberEngine.transformTrack(EmberEngine.tracks[track], revFlag, mirFlag))
            else -> roadForTrack(track)
        }

        viewModelScope.launch {
            val loadedGhost = if (mode == EmberMode.TIME && !isOnline && customTrack == null && !revFlag && !mirFlag) storage.loadPersonalGhost(track) else null
            synchronized(stateLock) {
                activeRun = EmberEngine.newRun(
                    track = track,
                    mode = mode,
                    level = level,
                    roadCache = road,
                    carCount = carCount,
                    playerCarId = latestSettings.selectedCarId,
                    hazardsEnabled = true,
                    useVariedAi = true,
                    skillEffectsEnabled = true,
                    simWearEnabled = latestSettings.simWearEnabled,
                    weather = resolvedWeather(),
                    timeOfDay = resolvedTimeOfDay(),
                    tuning = latestSettings.tuning,
                    bodyKit = resolvedBodyKit(),
                    customTrack = baseTransformed,
                    reversed = revFlag,
                    mirrored = mirFlag,
                    upgrades = if (isOnline) com.duelarena.core.EmberUpgradeLevels() else latestSettings.upgrades,
                    mechanicIds = if (isOnline) emptySet() else latestSettings.hiredMechanicIds,
                    rivalHeats = latestSettings.rivals.mapValues { it.value.heat },
                )
                wheelAngles.fill(0f)
                accumulatorSec = 0.0
                rewindBuffer.clear()
                rewindsRemaining = if (isOnline || mode == EmberMode.SPLIT_SCREEN || mode == EmberMode.DRAG || mode == EmberMode.SPECTATE_SABOTAGE) 0 else 4
                lastSnapshotTick = -60
                lastCalloutTickSeen = -1
                countdownRemainingSec = if (latestSettings.reducedMotion || mode == EmberMode.SPECTATE_SABOTAGE) 0.0 else 3.0
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                maxSpeedObservedKmh = 0
                prevBoostState = false
                prevBrakeSoundHaptic = false
                lastImpactRemaining = 0.0
                replayPlayer = null
                spectateCarIdx = 0
                ghostBuilder = if (!isOnline && customTrack == null && !revFlag && !mirFlag) EmberGhostBuilder(track) else null
                ghostPlayer = loadedGhost?.let { EmberGhostPlayer(it) }
                _ui.update {
                    it.copy(
                        phase = EmberScreenPhase.RACING,
                        mode = mode,
                        trackIndex = track,
                        customTrackName = customTrack?.name,
                        level = level,
                        duelPlayer = duelTurn,
                        player1FinishMillis = p1Millis,
                        player2FinishMillis = 0L,
                        isOnlineSprint = isOnline,
                        isTotdRun = activeTotdRun,
                        isRelayHandover = false,
                        relayLeg = 1,
                        spectateFocusCarIndex = 0,
                        currentFinishMillis = 0L,
                        isNewBest = false,
                        countdownSec = countdownRemainingSec.toFloat(),
                        place = activeRun.cars.size,
                        totalCars = activeRun.cars.size,
                        speedKmh = 0,
                        nitro = 1f,
                        clockMillis = 0L,
                        remainingMeters = activeRun.t.len,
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
                    )
                }
                pushRenderSnapshotLocked(isPortrait = true)
            }
            audioEngine.speakCommentator("Engines ready! ${activeRun.t.name}, ${mode.label}!")
        }
    }

    fun openControls(fromPhase: EmberScreenPhase = _ui.value.phase) {
        controlState.clearAll()
        audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled, latestSettings.musicEnabled, latestSettings.commentatorEnabled)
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
            audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled, latestSettings.musicEnabled, latestSettings.commentatorEnabled)
            _ui.update { it.copy(phase = EmberScreenPhase.PAUSED) }
        }
    }

    fun resumeRun() {
        if (_ui.value.phase == EmberScreenPhase.PAUSED) {
            controlState.clearAll()
            synchronized(stateLock) {
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                accumulatorSec = 0.0
            }
            _ui.update { it.copy(phase = if (replayPlayer != null) EmberScreenPhase.REPLAY else EmberScreenPhase.RACING) }
        }
    }

    fun returnToMenu() {
        controlState.clearAll()
        onOnlineFinishCallback = null
        activeCareerId = null
        replayPlayer = null
        audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled, latestSettings.musicEnabled, latestSettings.commentatorEnabled)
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
                )
            }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun onLifecycleState(resumed: Boolean, hasFocus: Boolean) {
        activityResumed = resumed
        windowHasFocus = hasFocus
        if (!resumed || !hasFocus) {
            controlState.clearAll()
            audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled, latestSettings.musicEnabled, latestSettings.commentatorEnabled)
            if (_ui.value.phase == EmberScreenPhase.RACING) {
                _ui.update { it.copy(phase = EmberScreenPhase.PAUSED) }
            }
        } else {
            synchronized(stateLock) { lastFrameTickNs = SystemClock.elapsedRealtimeNanos() }
        }
    }

    fun updateSetting(transform: (EmberSettings) -> EmberSettings) {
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
        val road = when {
            customTrack != null -> EmberEngine.makeRoad(customTrack)
            revFlag || mirFlag -> EmberEngine.makeRoad(EmberEngine.transformTrack(EmberEngine.tracks[track], revFlag, mirFlag))
            else -> roadForTrack(track)
        }
        val previewMode = when (mode) {
            EmberMode.TIME, EmberMode.DUEL -> mode
            EmberMode.COOP_RELAY, EmberMode.SPECTATE_SABOTAGE, EmberMode.DRAG, EmberMode.SPLIT_SCREEN, EmberMode.ELIMINATION, EmberMode.POLICE_CHASE, EmberMode.OFFROAD, EmberMode.DRIFT, EmberMode.BATTLE, EmberMode.OPEN_ROAM -> mode
            else -> EmberMode.RACE
        }
        val run = EmberEngine.newRun(
            track = track,
            mode = previewMode,
            level = level,
            roadCache = road,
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
        )
        val sOffsets = doubleArrayOf(110.0, 126.0, 146.0, 158.0, 174.0, 188.0)
        for (i in run.cars.indices) {
            run.cars[i].s = sOffsets.getOrElse(i) { 110.0 + i * 16.0 }
        }
        return run
    }

    private fun roadForTrack(track: Int): List<RoadNode> {
        val safe = track.coerceIn(0, EmberEngine.tracks.lastIndex)
        return roadCache[safe] ?: EmberEngine.makeRoad(EmberEngine.tracks[safe]).also { roadCache[safe] = it }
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

            if (phase == EmberScreenPhase.MENU || phase == EmberScreenPhase.GARAGE || phase == EmberScreenPhase.CAREER_HUB || phase == EmberScreenPhase.TRACK_EDITOR || phase == EmberScreenPhase.TOTD_HUB) {
                if (!settings.reducedMotion && r.cars.isNotEmpty() && phase != EmberScreenPhase.PHOTO_MODE) {
                    for (car in r.cars) {
                        car.s = (car.s + min(rawElapsedSec, 0.05) * 8.0) % max(200.0, r.t.len - 200.0)
                        wheelAngles[car.index] += (8.0 * min(rawElapsedSec, 0.05) / 0.365).toFloat()
                    }
                    r.time += min(rawElapsedSec, 0.05)
                }
                audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled, settings.musicEnabled, settings.commentatorEnabled)
                pushRenderSnapshotLocked(isPortrait = false)
                return
            }

            if (phase == EmberScreenPhase.REPLAY) {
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
                        _ui.update { it.copy(phase = EmberScreenPhase.RESULT) }
                    } else {
                        pushRenderSnapshotLocked(isPortrait = false)
                        publishHudLocked(nowNs, force = false)
                    }
                }
                return
            }

            if (phase != EmberScreenPhase.RACING) {
                audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled, settings.musicEnabled, settings.commentatorEnabled)
                return
            }

            if (rawElapsedSec > 0.60 || !activityResumed || !windowHasFocus) {
                pauseRun()
                return
            }

            val dtClamped = min(max(0.0, rawElapsedSec), 0.05)
            accumulatorSec += dtClamped
            val input1 = controlState.snapshot(settings)
            val input2 = if (r.mode == EmberMode.SPLIT_SCREEN) controlState.snapshotPlayer2(settings) else null

            if (countdownRemainingSec > 0.0) {
                countdownRemainingSec = max(0.0, countdownRemainingSec - dtClamped)
                audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled, settings.musicEnabled, settings.commentatorEnabled)
                pushRenderSnapshotLocked(isPortrait = false)
                publishHudLocked(nowNs, force = true)
                return
            }

            var justFinished = false
            while (accumulatorSec >= EmberEngine.DT && !r.done) {
                if (r.tick - lastSnapshotTick >= 60 && rewindsRemaining > 0) {
                    if (rewindBuffer.size >= 8) rewindBuffer.removeFirst()
                    rewindBuffer.addLast(EmberEngine.captureSnapshot(r))
                    lastSnapshotTick = r.tick
                }

                EmberEngine.step(r, input1, input2)
                ghostBuilder?.recordTick(input1)
                ghostPlayer?.stepToTick(r.tick)
                for (car in r.cars) {
                    wheelAngles[car.index] += (car.v * EmberEngine.DT / 0.365).toFloat()
                }
                val player = r.cars[0]
                val kmh = (player.v * 3.6).toInt()
                if (kmh > maxSpeedObservedKmh) maxSpeedObservedKmh = kmh

                if (player.impact > lastImpactRemaining + 0.1) audioEngine.triggerCollisionHaptic()
                lastImpactRemaining = player.impact
                if (player.boost && !prevBoostState) audioEngine.triggerBoostHaptic()
                prevBoostState = player.boost
                if (player.brake && !prevBrakeSoundHaptic && player.v > 22.0) audioEngine.triggerBrakeScrubHaptic()
                prevBrakeSoundHaptic = player.brake

                if (r.calloutTick > lastCalloutTickSeen && r.calloutText != null) {
                    lastCalloutTickSeen = r.calloutTick
                    audioEngine.speakCommentator(r.calloutText!!)
                }

                accumulatorSec -= EmberEngine.DT
                if (r.mode == EmberMode.COOP_RELAY && r.relayHandoverPending) {
                    controlState.clearAll()
                    audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled, settings.musicEnabled, settings.commentatorEnabled)
                    _ui.update {
                        it.copy(
                            phase = EmberScreenPhase.HANDOFF,
                            isRelayHandover = true,
                            relayLeg = 2,
                            clockMillis = (r.time * 1000.0).toLong(),
                            remainingMeters = max(0, (r.t.len - player.s).toInt()),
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
            audioEngine.updateTelemetry(
                activeAndSoundOn = !justFinished && settings.sound && activityResumed && windowHasFocus,
                speedMs = player.v,
                slide = player.slide,
                surge = player.surge,
                throttle = input1.gas,
                reducedMotionEnabled = settings.reducedMotion,
                hapticsEnabled = hapticsGlobalEnabled,
                musicEnabled = settings.musicEnabled,
                commentatorEnabled = settings.commentatorEnabled,
            )

            if (justFinished) {
                onRunFinishedLocked(r, player)
            } else {
                pushRenderSnapshotLocked(isPortrait = false)
                publishHudLocked(nowNs, force = false)
            }
        }
    }

    private fun onRunFinishedLocked(r: EmberRun, player: EmberCar) {
        controlState.clearAll()
        audioEngine.triggerFinishHaptic()
        audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled, latestSettings.musicEnabled, latestSettings.commentatorEnabled)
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
        val replayRec = if (r.mode == EmberMode.SPECTATE_SABOTAGE) null else ghostBuilder?.build(finishMillis)

        // Car Wear calculation (scratches + mileage + trophy stickers)
        val damageWear = ((1.0 - player.health) * 35.0).toInt()
        val scratchDelta = ((player.wallScrapes * 2) + damageWear).coerceIn(0, 35)
        val prevWear = latestSettings.carWear[player.spec.id] ?: EmberCarWearRecord(carId = player.spec.id)
        val updatedScratch = (prevWear.scratchPct + scratchDelta).coerceIn(0, 100)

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

                val varKey = "${r.track}_${if (r.reversed) "R" else "F"}${if (r.mirrored) "M" else "S"}"
                val newVarBests = if ((r.reversed || r.mirrored) && finishMillis > 0L && r.track in 0..4 && !st.isTotdRun) {
                    val prevV = cur.variantBestTimesMs[varKey] ?: 0L
                    if (prevV == 0L || finishMillis < prevV) cur.variantBestTimesMs + (varKey to finishMillis) else cur.variantBestTimesMs
                } else {
                    cur.variantBestTimesMs
                }

                cur.copy(
                    xp = cur.xp + totalXp,
                    credits = cur.credits + totalCredits,
                    completedEventIds = newEvents,
                    completedChallengeIds = newChals,
                    carWear = newWearMap,
                    rivals = newRivals,
                    totdRecord = newTotd,
                    variantBestTimesMs = newVarBests,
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

        if (r.mode == EmberMode.DUEL && st.duelPlayer == 1) {
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.HANDOFF,
                    player1FinishMillis = finishMillis,
                    currentFinishMillis = finishMillis,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
        } else if (r.mode == EmberMode.TIME && !st.isTotdRun && !r.reversed && !r.mirrored && replayRec != null) {
            val prevBest = st.settings.bestTimesMs.getOrElse(r.track) { 0L }
            val isPb = prevBest == 0L || finishMillis < prevBest
            viewModelScope.launch {
                storage.recordBestTimeAndGhost(r.track, finishMillis, if (isPb) replayRec else null)
            }
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    currentFinishMillis = finishMillis,
                    isNewBest = isPb,
                    place = 1,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    lastEarnedXp = totalXp,
                    lastEarnedCredits = totalCredits,
                    sponsorBonusCredits = sponsorPayout,
                    rivalBeatNote = defeatedHeatedRivalName?.let { n -> "Beat Rival $n (+$rivalBonusCr CR)" },
                    carScratchAfter = updatedScratch,
                    hasLastReplay = true,
                    driftScore = player.driftScore.toInt(),
                    collectiblesPicked = player.collectibles,
                    leftHeld = false, rightHeld = false, brakeHeld = false, boostHeld = false, gasHeld = false,
                )
            }
        } else {
            val isTotdPb = st.isTotdRun && (st.settings.totdRecord.dateKey != st.totdSpec.dateKey || st.settings.totdRecord.bestMillis == 0L || finishMillis < st.settings.totdRecord.bestMillis)
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    player2FinishMillis = if (r.mode == EmberMode.DUEL) finishMillis else it.player2FinishMillis,
                    currentFinishMillis = finishMillis,
                    isNewBest = isTotdPb,
                    place = r.place,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    isEliminated = r.eliminated,
                    isBusted = r.busted,
                    lastEarnedXp = totalXp,
                    lastEarnedCredits = totalCredits,
                    sponsorBonusCredits = sponsorPayout,
                    rivalBeatNote = defeatedHeatedRivalName?.let { n -> "Beat Rival $n (+$rivalBonusCr CR)" },
                    carScratchAfter = updatedScratch,
                    hasLastReplay = replayRec != null,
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

    private fun pushRenderSnapshotLocked(isPortrait: Boolean) {
        val r = activeRun
        val st = _ui.value
        val poses = r.cars.map { c ->
            val isP1 = c.index == 0
            val pScratch = if (isP1) (latestSettings.carWear[c.spec.id]?.scratchPct ?: 0) else 0
            EmberRenderCarPose(
                index = c.index,
                specId = c.spec.id,
                s = c.s,
                x = c.x,
                jumpY = c.jumpY,
                v = c.v,
                yaw = c.yaw,
                roll = c.roll,
                steer = c.steer,
                brake = c.brake,
                boost = c.boost,
                surge = c.surge,
                slide = c.slide,
                wheelAngleRad = wheelAngles[c.index],
                isGhost = false,
                isPolice = c.isPolice,
                eliminated = c.eliminated,
                paintIndex = if (isP1) latestSettings.paintIndex else 0,
                decalId = if (isP1) latestSettings.decalId else "none",
                bodyKitId = if (isP1) latestSettings.bodyKitId else "stock",
                wheelId = if (isP1) latestSettings.wheelId else "stock",
                scratchPct = pScratch,
                rivalHeat = c.rivalHeat,
            )
        }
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
        glRenderer.submitFrame(
            EmberRenderFrame(
                trackId = r.track,
                track = r.t,
                road = r.road,
                features = r.features,
                dynamicFeatures = r.dynamicFeatures.toList(),
                trackLen = r.t.len,
                timeSec = r.time,
                cars = poses,
                focusCarIndex = if (r.mode == EmberMode.SPECTATE_SABOTAGE) spectateCarIdx.coerceIn(0, poses.lastIndex.coerceAtLeast(0)) else 0,
                ghostCar = ghostCar,
                isMenuPreview = ph == EmberScreenPhase.MENU || ph == EmberScreenPhase.GARAGE || ph == EmberScreenPhase.CAREER_HUB || ph == EmberScreenPhase.TRACK_EDITOR || ph == EmberScreenPhase.TOTD_HUB,
                isPortrait = isPortrait,
                farCamera = latestSettings.farCamera,
                cameraMode = resolvedCameraMode(),
                weather = r.weather,
                sabotageRainActive = r.activeRainSabotageSec > 0.0,
                timeOfDay = r.timeOfDay,
                colorBlindMode = resolvedColorBlind(),
                isSplitScreen = r.mode == EmberMode.SPLIT_SCREEN,
                isPhotoMode = ph == EmberScreenPhase.PHOTO_MODE,
                photoOrbitDeg = st.photoOrbitDeg,
                photoZoom = st.photoZoom,
                reducedMotion = latestSettings.reducedMotion,
                lowDetail = latestSettings.fps30Cap,
                hazardsEnabled = r.features.isNotEmpty() || r.t.hasTunnels,
                reversed = r.reversed,
                mirrored = r.mirrored,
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
            st.p2LeftHeld != controlState.uiP2LeftHeld ||
            st.p2RightHeld != controlState.uiP2RightHeld

        if (!force && !heldChanged && (nowNs - lastHudPublishNs) < 48_000_000L) return
        lastHudPublishNs = nowNs

        val player = r.cars[0]
        val p2 = r.cars.getOrNull(1)
        val warning = computeTurnWarning(r, player)
        val markers = r.cars.reversed().map { c ->
            EmberCarProgressUi(index = c.index, fraction = EmberEngine.sat(c.s / r.t.len).toFloat(), isPlayer = c.index == 0)
        }
        val ghostFrac = ghostPlayer?.car?.let { EmberEngine.sat(it.s / r.t.len).toFloat() }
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
                remainingMeters = max(0, (r.t.len - player.s).toInt()),
                progressMarkers = markers,
                ghostProgress = ghostFrac,
                countdownSec = countdownRemainingSec.toFloat(),
                turnWarning = warning,
                leftHeld = controlState.uiLeftHeld,
                rightHeld = controlState.uiRightHeld,
                brakeHeld = controlState.uiBrakeHeld,
                boostHeld = controlState.uiBoostHeld,
                gasHeld = controlState.uiGasHeld,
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
            )
        }
    }

    private fun computeTurnWarning(r: EmberRun, p: EmberCar): EmberTurnWarningUi? {
        if (p.v <= 9.0) return null
        var d = 10
        while (d <= 128 && abs(EmberEngine.bend(r.t, p.s + d)) < 0.0065) {
            d += 3
        }
        if (d > 128 || p.s + d >= r.t.len) return null
        val k = EmberEngine.bend(r.t, p.s + d)
        return EmberTurnWarningUi(
            turnRight = sign(k) > 0,
            isNow = d < 22,
            distanceMeters = ((d + 2) / 5) * 5,
            urgent = abs(k) > 0.012,
        )
    }

    override fun onCleared() {
        audioEngine.stop()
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
