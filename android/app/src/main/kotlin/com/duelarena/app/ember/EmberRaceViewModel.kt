package com.duelarena.app.ember

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duelarena.core.EmberCar
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberGhostBuilder
import com.duelarena.core.EmberGhostPlayer
import com.duelarena.core.EmberInput
import com.duelarena.core.EmberMode
import com.duelarena.core.EmberRun
import com.duelarena.core.RoadNode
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
    RACING,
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
    val nitro: Float = 1f,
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
    val topSpeedKmh: Int = 0,
    val boostTotalSec: Float = 0f,
    val isOnlineSprint: Boolean = false,
)

class EmberRaceViewModel(
    private val context: Context,
    private val storage: EmberStorage,
) : ViewModel() {

    val controlState = EmberControlState()
    val audioEngine = EmberAudioEngine(context)

    private val _ui = MutableStateFlow(EmberHudUiState())
    val ui: StateFlow<EmberHudUiState> = _ui.asStateFlow()

    // Cached roads per track (generated lazily once on background/init)
    private val roadCache = arrayOfNulls<List<RoadNode>>(EmberEngine.tracks.size)
    private val stateLock = Any()

    private var activeRun: EmberRun = buildMenuPreviewRun(0, EmberMode.RACE, 1, 4)
    private var wheelAngles = FloatArray(6)
    private var onOnlineFinishCallback: ((finishMillis: Long, topSpeedKmh: Int) -> Unit)? = null
    private var ghostBuilder: EmberGhostBuilder? = null
    private var ghostPlayer: EmberGhostPlayer? = null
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
    private var latestSettings = EmberSettings()
    private var hapticsGlobalEnabled = true

    lateinit var glRenderer: EmberGlRenderer
        private set

    init {
        glRenderer = EmberGlRenderer(context) { perf ->
            _ui.update { it.copy(perf = perf) }
        }
        glRenderer.onBeforeFrameDraw = ::stepFrameSync

        viewModelScope.launch {
            storage.settingsFlow.collect { s ->
                val countChanged = latestSettings.raceCarCount != s.raceCarCount
                latestSettings = s
                synchronized(stateLock) {
                    if (countChanged && _ui.value.phase == EmberScreenPhase.MENU) {
                        val cur = _ui.value
                        activeRun = buildMenuPreviewRun(cur.trackIndex, cur.mode, cur.level, s.raceCarCount)
                        _ui.update { it.copy(settings = s, totalCars = activeRun.cars.size) }
                        pushRenderSnapshotLocked(isPortrait = true)
                    } else {
                        _ui.update { it.copy(settings = s) }
                    }
                }
            }
        }
        audioEngine.start()
        synchronized(stateLock) {
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun syncGlobalSettings(hapticsEnabled: Boolean, globalReducedMotion: Boolean) {
        hapticsGlobalEnabled = hapticsEnabled
        val merged = latestSettings.copy(reducedMotion = latestSettings.reducedMotion || globalReducedMotion)
        latestSettings = merged
        _ui.update { it.copy(hapticsAllowed = hapticsEnabled, settings = merged) }
    }

    fun selectMode(mode: EmberMode) {
        synchronized(stateLock) {
            val st = _ui.value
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
                )
            }
            pushRenderSnapshotLocked(isPortrait = true)
        }
    }

    fun cycleTrack(delta: Int) {
        synchronized(stateLock) {
            val nextTrack = ((_ui.value.trackIndex + delta) + EmberEngine.tracks.size) % EmberEngine.tracks.size
            activeRun = buildMenuPreviewRun(nextTrack, _ui.value.mode, _ui.value.level, latestSettings.raceCarCount)
            wheelAngles.fill(0f)
            _ui.update {
                it.copy(
                    trackIndex = nextTrack,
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

    fun startOnlineSprint(track: Int, carCount: Int, level: Int, onFinished: (Long, Int) -> Unit) {
        onOnlineFinishCallback = onFinished
        startFreshRun(track, if (carCount > 1) EmberMode.RACE else EmberMode.TIME, level, 1, 0L, carCount.coerceIn(1, 6), isOnline = true)
    }

    fun startRaceFromMenu() {
        onOnlineFinishCallback = null
        val st = _ui.value
        startFreshRun(st.trackIndex, st.mode, st.level, duelTurn = 1, p1Millis = 0L, carCount = latestSettings.raceCarCount)
    }

    fun startSecondDuelDriver() {
        onOnlineFinishCallback = null
        val st = _ui.value
        startFreshRun(st.trackIndex, EmberMode.DUEL, st.level, duelTurn = 2, p1Millis = st.player1FinishMillis, carCount = 1)
    }

    fun restartCurrentRun() {
        val st = _ui.value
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
    ) {
        controlState.clearAll()
        val road = roadForTrack(track)
        viewModelScope.launch {
            val loadedGhost = if (mode == EmberMode.TIME && !isOnline) storage.loadPersonalGhost(track) else null
            synchronized(stateLock) {
                activeRun = EmberEngine.newRun(track = track, mode = mode, level = level, roadCache = road, carCount = carCount)
                wheelAngles.fill(0f)
                accumulatorSec = 0.0
                countdownRemainingSec = if (latestSettings.reducedMotion) 0.0 else 3.0
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
                maxSpeedObservedKmh = 0
                prevBoostState = false
                prevBrakeSoundHaptic = false
                lastImpactRemaining = 0.0
                ghostBuilder = if (mode == EmberMode.TIME && !isOnline) EmberGhostBuilder(track) else null
                ghostPlayer = loadedGhost?.let { EmberGhostPlayer(it) }
                _ui.update {
                    it.copy(
                        phase = EmberScreenPhase.RACING,
                        mode = mode,
                        trackIndex = track,
                        level = level,
                        duelPlayer = duelTurn,
                        player1FinishMillis = p1Millis,
                        player2FinishMillis = 0L,
                        isOnlineSprint = isOnline,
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
                    )
                }
                pushRenderSnapshotLocked(isPortrait = true)
            }
        }
    }

    fun openControls(fromPhase: EmberScreenPhase = _ui.value.phase) {
        controlState.clearAll()
        audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled)
        _ui.update {
            it.copy(
                phase = EmberScreenPhase.CONTROLS,
                controlsReturnPhase = if (fromPhase == EmberScreenPhase.RACING) EmberScreenPhase.PAUSED else fromPhase,
            )
        }
    }

    fun closeControls() {
        val target = _ui.value.controlsReturnPhase
        synchronized(stateLock) {
            lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
        }
        _ui.update { it.copy(phase = target) }
    }

    fun pauseRun() {
        val st = _ui.value
        if (st.phase == EmberScreenPhase.RACING) {
            controlState.clearAll()
            audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled)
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
            _ui.update { it.copy(phase = EmberScreenPhase.RACING) }
        }
    }

    fun returnToMenu() {
        controlState.clearAll()
        onOnlineFinishCallback = null
        audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled)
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
            audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled)
            if (_ui.value.phase == EmberScreenPhase.RACING) {
                _ui.update { it.copy(phase = EmberScreenPhase.PAUSED) }
            }
        } else {
            synchronized(stateLock) {
                lastFrameTickNs = SystemClock.elapsedRealtimeNanos()
            }
        }
    }

    fun updateSetting(transform: (EmberSettings) -> EmberSettings) {
        viewModelScope.launch {
            storage.updateSettings(transform)
        }
    }

    fun recentreTilt() {
        controlState.recentreTilt()
    }

    private fun buildMenuPreviewRun(track: Int, mode: EmberMode, level: Int, carCount: Int): EmberRun {
        val run = EmberEngine.newRun(track = track, mode = mode, level = level, roadCache = roadForTrack(track), carCount = carCount)
        // Matches `drive.js` showcase spacing on menu horizon
        val sOffsets = doubleArrayOf(110.0, 126.0, 146.0, 158.0, 174.0, 188.0)
        for (i in run.cars.indices) {
            run.cars[i].s = sOffsets.getOrElse(i) { 110.0 + i * 16.0 }
        }
        return run
    }

    private fun roadForTrack(track: Int): List<RoadNode> {
        val safe = track.coerceIn(0, EmberEngine.tracks.lastIndex)
        return roadCache[safe] ?: EmberEngine.makeRoad(EmberEngine.tracks[safe]).also {
            roadCache[safe] = it
        }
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

            if (phase == EmberScreenPhase.MENU) {
                // Gentle idle preview drift on cars when motion isn't reduced
                if (!settings.reducedMotion && r.cars.isNotEmpty()) {
                    for (car in r.cars) {
                        car.s = (car.s + min(rawElapsedSec, 0.05) * 8.0) % (r.t.len - 200.0)
                        wheelAngles[car.index] += (8.0 * min(rawElapsedSec, 0.05) / 0.365).toFloat()
                    }
                    r.time += min(rawElapsedSec, 0.05)
                }
                audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled)
                pushRenderSnapshotLocked(isPortrait = false)
                return
            }

            if (phase != EmberScreenPhase.RACING) {
                audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled)
                return
            }

            // Gap > 0.6s means OS suspended / notification shade / dialog interruption -> auto-pause & clear
            if (rawElapsedSec > 0.60 || !activityResumed || !windowHasFocus) {
                pauseRun()
                return
            }

            // 30 FPS fallback / manual cap: pace GL render gently if requested without breaking 1/120 physics
            if (settings.fps30Cap || _ui.value.perf.adaptiveLowDetail) {
                // Cap doesn't alter deterministic physics dt=1/120; sleep is only in UI/GL throttling if needed.
            }

            val dtClamped = min(max(0.0, rawElapsedSec), 0.05)
            accumulatorSec += dtClamped
            val input = controlState.snapshot(settings)

            if (countdownRemainingSec > 0.0) {
                countdownRemainingSec = max(0.0, countdownRemainingSec - dtClamped)
                audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, settings.reducedMotion, hapticsGlobalEnabled)
                pushRenderSnapshotLocked(isPortrait = false)
                publishHudLocked(nowNs, force = true)
                return
            }

            var justFinished = false
            while (accumulatorSec >= EmberEngine.DT && !r.done) {
                EmberEngine.step(r, input)
                ghostBuilder?.recordTick(input)
                ghostPlayer?.stepToTick(r.tick)
                for (car in r.cars) {
                    wheelAngles[car.index] += (car.v * EmberEngine.DT / 0.365).toFloat()
                }
                val player = r.cars[0]
                val kmh = (player.v * 3.6).toInt()
                if (kmh > maxSpeedObservedKmh) maxSpeedObservedKmh = kmh

                // Event haptics
                if (player.impact > lastImpactRemaining + 0.1) {
                    audioEngine.triggerCollisionHaptic()
                }
                lastImpactRemaining = player.impact
                if (player.boost && !prevBoostState) {
                    audioEngine.triggerBoostHaptic()
                }
                prevBoostState = player.boost
                if (player.brake && !prevBrakeSoundHaptic && player.v > 22.0) {
                    audioEngine.triggerBrakeScrubHaptic()
                }
                prevBrakeSoundHaptic = player.brake

                accumulatorSec -= EmberEngine.DT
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
                throttle = input.gas,
                reducedMotionEnabled = settings.reducedMotion,
                hapticsEnabled = hapticsGlobalEnabled,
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
        audioEngine.updateTelemetry(false, 0.0, 0.0, 0.0, 0.0, latestSettings.reducedMotion, hapticsGlobalEnabled)
        val finishMillis = (player.finish * 1000.0).roundToLong()
        val st = _ui.value
        val onlineCb = onOnlineFinishCallback
        if (st.isOnlineSprint && onlineCb != null) {
            onOnlineFinishCallback = null
            viewModelScope.launch {
                onlineCb(finishMillis, maxSpeedObservedKmh)
            }
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    currentFinishMillis = finishMillis,
                    place = r.place,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    leftHeld = false,
                    rightHeld = false,
                    brakeHeld = false,
                    boostHeld = false,
                    gasHeld = false,
                )
            }
            pushRenderSnapshotLocked(isPortrait = false)
            return
        }

        if (r.mode == EmberMode.DUEL && st.duelPlayer == 1) {
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.HANDOFF,
                    player1FinishMillis = finishMillis,
                    currentFinishMillis = finishMillis,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    leftHeld = false,
                    rightHeld = false,
                    brakeHeld = false,
                    boostHeld = false,
                    gasHeld = false,
                )
            }
        } else if (r.mode == EmberMode.DUEL) {
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    player2FinishMillis = finishMillis,
                    currentFinishMillis = finishMillis,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    leftHeld = false,
                    rightHeld = false,
                    brakeHeld = false,
                    boostHeld = false,
                    gasHeld = false,
                )
            }
        } else if (r.mode == EmberMode.TIME) {
            val prevBest = st.settings.bestTimesMs.getOrElse(r.track) { 0L }
            val isPb = prevBest == 0L || finishMillis < prevBest
            val recording = if (isPb) ghostBuilder?.build(finishMillis) else null
            viewModelScope.launch {
                storage.recordBestTimeAndGhost(r.track, finishMillis, recording)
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
                    leftHeld = false,
                    rightHeld = false,
                    brakeHeld = false,
                    boostHeld = false,
                    gasHeld = false,
                )
            }
        } else {
            _ui.update {
                it.copy(
                    phase = EmberScreenPhase.RESULT,
                    currentFinishMillis = finishMillis,
                    place = r.place,
                    speedKmh = (player.v * 3.6).toInt(),
                    remainingMeters = 0,
                    topSpeedKmh = maxSpeedObservedKmh,
                    boostTotalSec = r.boostTime.toFloat(),
                    leftHeld = false,
                    rightHeld = false,
                    brakeHeld = false,
                    boostHeld = false,
                    gasHeld = false,
                )
            }
        }
        pushRenderSnapshotLocked(isPortrait = false)
    }

    private fun pushRenderSnapshotLocked(isPortrait: Boolean) {
        val r = activeRun
        val poses = r.cars.map { c ->
            EmberRenderCarPose(
                index = c.index,
                s = c.s,
                x = c.x,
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
            )
        }
        val ghostCar = ghostPlayer?.car?.let { gc ->
            EmberRenderCarPose(
                index = 1,
                s = gc.s,
                x = gc.x,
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
        glRenderer.submitFrame(
            EmberRenderFrame(
                trackId = r.track,
                road = r.road,
                trackLen = r.t.len,
                timeSec = r.time,
                cars = poses,
                ghostCar = ghostCar,
                isMenuPreview = _ui.value.phase == EmberScreenPhase.MENU,
                isPortrait = isPortrait,
                farCamera = latestSettings.farCamera,
                reducedMotion = latestSettings.reducedMotion,
                lowDetail = latestSettings.fps30Cap,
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
            st.gasHeld != controlState.uiGasHeld

        if (!force && !heldChanged && (nowNs - lastHudPublishNs) < 48_000_000L) return
        lastHudPublishNs = nowNs

        val player = r.cars[0]
        val warning = computeTurnWarning(r, player)
        val markers = r.cars.reversed().map { c ->
            EmberCarProgressUi(
                index = c.index,
                fraction = EmberEngine.sat(c.s / r.t.len).toFloat(),
                isPlayer = c.index == 0,
            )
        }
        val ghostFrac = ghostPlayer?.car?.let { EmberEngine.sat(it.s / r.t.len).toFloat() }

        _ui.update {
            it.copy(
                place = r.place,
                totalCars = r.cars.size,
                speedKmh = (player.v * 3.6).toInt(),
                nitro = player.nitro.toFloat(),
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
