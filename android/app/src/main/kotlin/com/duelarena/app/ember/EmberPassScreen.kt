package com.duelarena.app.ember

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.ViewTreeObserver
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.duelarena.app.ui.theme.BarlowCondensed
import com.duelarena.app.ui.theme.DmSans
import com.duelarena.core.EmberBodyShape
import com.duelarena.core.EmberCameraMode
import com.duelarena.core.EmberCarClass
import com.duelarena.core.EmberCarSpec
import com.duelarena.core.EmberColorBlindMode
import com.duelarena.core.EmberControlPreset
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberLanMatchMode
import com.duelarena.core.EmberLanRole
import com.duelarena.core.EmberM3Systems
import com.duelarena.core.EmberMode
import com.duelarena.core.EmberMusicContext
import com.duelarena.core.EmberPaceLead
import com.duelarena.core.EmberPatrolAggression
import com.duelarena.core.EmberPursuitPhase
import com.duelarena.core.EmberQualityTier
import com.duelarena.core.EmberRepeatMode
import com.duelarena.core.EmberSabotageKind
import com.duelarena.core.EmberTimeOfDay
import com.duelarena.core.EmberTrafficDensity
import com.duelarena.core.EmberWeather
import com.duelarena.core.EmberWorldCatalog
import com.duelarena.core.LiveryDto
import com.duelarena.core.TotdStatusDto
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil

private object EmberPalette {
    val Ink = Color(0xFF141E25)
    val Dark = Color(0xFF0C1620)
    val PanelDark = Color(0xFF223441)
    val Cream = Color(0xFFFFF1D4)
    val CreamSoft = Color(0xFFEBC294)
    val Red = Color(0xFFED421F)
    val Amber = Color(0xFFFFD06F)
    val BrakePeach = Color(0xFFFF9471)
}

@Composable
fun EmberPassHost(
    vm: EmberRaceViewModel,
    globalHapticsEnabled: Boolean,
    globalReducedMotion: Boolean,
    orientationMode: String = "AUTO",
    defaultDriverName: String = "Driver",
    onlineConfigured: Boolean = false,
    onCycleOrientation: () -> Unit = {},
    onlineTotdStatus: TotdStatusDto? = null,
    onlineLiveries: List<LiveryDto> = emptyList(),
    onSubmitTotdOnline: (Long, String) -> Unit = { _, _ -> },
    onPublishOnlineLivery: (LiveryDto) -> Unit = {},
    onUseOnlineLivery: (String) -> Unit = {},
    onOpenPlayOnline: () -> Unit = {},
    onExitToArena: () -> Unit,
) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    LaunchedEffect(globalHapticsEnabled, globalReducedMotion) {
        vm.syncGlobalSettings(globalHapticsEnabled, globalReducedMotion)
    }

    val glView = remember {
        EmberGlSurfaceView(context, vm.glRenderer, vm.controlState, vm)
    }
    val pickAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) vm.onLocalAudioFilesPicked(uris)
    }

    // Pause / resume & focus interruption hooks
    DisposableEffect(lifecycleOwner, view) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    glView.onResume()
                    vm.onLifecycleState(resumed = true, hasFocus = view.hasWindowFocus())
                }
                Lifecycle.Event.ON_PAUSE -> {
                    vm.onLifecycleState(resumed = false, hasFocus = false)
                    glView.onPause()
                }
                else -> Unit
            }
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            vm.onLifecycleState(
                resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                hasFocus = hasFocus,
            )
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.onLifecycleState(resumed = false, hasFocus = false)
            glView.onPause()
        }
    }

    // 30 FPS optional fallback / low-power pacing + smart GL render scaling (keeps Compose HUD native full-res!)
    LaunchedEffect(ui.settings.qualityTier, ui.settings.fps30Cap) {
        val scale = when {
            ui.settings.fps30Cap || ui.settings.qualityTier == com.duelarena.core.EmberQualityTier.LOW.name -> 0.66f
            ui.settings.qualityTier == com.duelarena.core.EmberQualityTier.HIGH.name -> 0.90f
            else -> 0.78f
        }
        glView.setRenderScale(scale)
        glView.setTargetFrameRate(if (ui.settings.fps30Cap) 30f else 60f)
    }
    LaunchedEffect(ui.settings.fps30Cap, ui.phase) {
        glView.renderMode = if (ui.settings.fps30Cap) {
            GLSurfaceView.RENDERMODE_WHEN_DIRTY
        } else {
            GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        if (ui.settings.fps30Cap) {
            while (true) {
                glView.requestRender()
                delay(33L)
            }
        }
    }

    // Optional calibrated tilt sensor (active ONLY during RACING with tiltEnabled = true)
    DisposableEffect(ui.settings.tiltEnabled, ui.phase) {
        if (!ui.settings.tiltEnabled || ui.phase != EmberScreenPhase.RACING) {
            return@DisposableEffect onDispose {}
        }
        val sensorMgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorMgr?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorMgr?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorMgr == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val displayRot = if (android.os.Build.VERSION.SDK_INT >= 30) {
                    view.display?.rotation ?: Surface.ROTATION_0
                } else {
                    Surface.ROTATION_0
                }
                val gx = event.values[0]
                val gy = event.values[1]
                val lateralG = when (displayRot) {
                    Surface.ROTATION_90 -> gy
                    Surface.ROTATION_270 -> -gy
                    Surface.ROTATION_180 -> gx
                    else -> -gx
                }
                val rollRad = atan2(lateralG.toDouble(), 9.81).toFloat()
                vm.controlState.updateTiltSample(rollRad)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorMgr.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sensorMgr.unregisterListener(listener)
        }
    }

    LaunchedEffect(ui.phase, ui.isTotdRun, ui.currentFinishMillis) {
        if (ui.phase == EmberScreenPhase.RESULT && ui.isTotdRun && ui.currentFinishMillis > 0L) {
            onSubmitTotdOnline(ui.currentFinishMillis, ui.selectedCarId)
        }
    }

    BackHandler {
        when (ui.phase) {
            EmberScreenPhase.RACING, EmberScreenPhase.REPLAY -> vm.pauseRun()
            EmberScreenPhase.PHOTO_MODE -> vm.closePhotoMode()
            EmberScreenPhase.CONTROLS -> vm.closeControls()
            EmberScreenPhase.GARAGE -> vm.closeGarage()
            EmberScreenPhase.CAREER_HUB -> vm.closeCareerHub()
            EmberScreenPhase.TRACK_EDITOR -> vm.closeTrackEditor()
            EmberScreenPhase.TOTD_HUB -> vm.closeTotdHub()
            EmberScreenPhase.LAN_HUB -> vm.closeLanHub()
            EmberScreenPhase.RALLY_SERVICE -> vm.closeRallyServicePark()
            EmberScreenPhase.TOUCH_EDITOR -> vm.closeTouchLayoutEditor()
            EmberScreenPhase.PAUSED -> vm.resumeRun()
            EmberScreenPhase.HANDOFF, EmberScreenPhase.RESULT -> {
                when {
                    ui.isOnlineSprint -> onExitToArena()
                    ui.isLanSession -> vm.exitLanSession()
                    else -> vm.returnToMenu()
                }
            }
            EmberScreenPhase.MENU -> onExitToArena()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A1018))) {
        AndroidView(
            factory = {
                glView.apply {
                    requestFocus()
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        val glErr = ui.perf.glError
        if (glErr != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(EmberPalette.Dark.copy(alpha = 0.92f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Graphics Unavailable", fontFamily = BarlowCondensed, fontSize = 28.sp, color = EmberPalette.Cream)
                    Spacer(Modifier.height(8.dp))
                    Text(glErr, fontFamily = DmSans, fontSize = 14.sp, color = EmberPalette.CreamSoft, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    EmberActionButton("BACK TO ARENA", accent = true, onClick = onExitToArena)
                }
            }
            return@Box
        }

        when (ui.phase) {
            EmberScreenPhase.MENU -> EmberMenuOverlay(
                ui = ui,
                onBackHome = onExitToArena,
                onSelectMode = { mode ->
                    if (mode == EmberMode.CAREER) vm.openCareerHub() else vm.selectMode(mode)
                },
                onCycleTrack = vm::cycleTrack,
                onSelectBreakwater = vm::selectBreakwaterSprint,
                onSelectBreakwaterPreset = vm::selectBreakwaterPreset,
                onToggleReversed = vm::toggleReversedTrack,
                onToggleMirrored = vm::toggleMirroredTrack,
                onSelectLevel = vm::selectLevel,
                onSelectCarCount = vm::selectCarCount,
                onSelectLaps = vm::selectLaps,
                onOpenGarage = vm::openGarage,
                onOpenTotd = vm::openTotdHub,
                onOpenPlayOnline = onOpenPlayOnline,
                onOpenLanHub = vm::openLanHub,
                onOpenCareerHub = vm::openCareerHub,
                onOpenTrackEditor = vm::openTrackEditor,
                onlineConfigured = onlineConfigured,
                onCycleWeather = {
                    val entries = EmberWeather.entries
                    val cur = entries.indexOfFirst { it.name == ui.settings.weather }.coerceAtLeast(0)
                    val nxt = entries[(cur + 1) % entries.size]
                    vm.updateSetting { it.copy(weather = nxt.name) }
                },
                onCycleTimeOfDay = {
                    val entries = EmberTimeOfDay.entries
                    val cur = entries.indexOfFirst { it.name == ui.settings.timeOfDay }.coerceAtLeast(0)
                    val nxt = entries[(cur + 1) % entries.size]
                    vm.updateSetting { it.copy(timeOfDay = nxt.name) }
                },
                onStart = vm::startRaceFromMenu,
                onOpenControls = { vm.openControls(EmberScreenPhase.MENU) },
                onPickLocalSongs = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                onPrevTrack = vm::musicPreviousTrack,
                onNextTrack = vm::musicNextTrack,
                onRandomizeEnduranceSeed = vm::randomizeEnduranceSeed,
                onCycleTrafficDensity = vm::cycleTrafficDensity,
                onCyclePatrolAggression = vm::cyclePatrolAggression,
            )
            EmberScreenPhase.GARAGE -> EmberGarageLobbyOverlay(
                ui = ui,
                onlineLiveries = onlineLiveries,
                onUnlockOrSelectCar = vm::unlockOrSelectCar,
                onPurchaseOrSelectPart = vm::purchaseOrSelectPart,
                onRestoreWear = vm::restoreCarWear,
                onHireMechanic = vm::hireMechanic,
                onSignSponsor = vm::signSponsor,
                onBuyUpgrade = vm::buyUpgrade,
                onPublishLivery = { title ->
                    val created = vm.publishLivery(title, ui.settings.clubName.ifEmpty { "Driver" })
                    onPublishOnlineLivery(created)
                },
                onEquipLivery = { liv ->
                    vm.equipLivery(liv, grantLocalCreatorBonus = liv.creatorUserId != "local_player")
                    onUseOnlineLivery(liv.id)
                },
                onTuneSaved = vm::markCustomTuneSaved,
                onUpdateSettings = vm::updateSetting,
                onBack = vm::closeGarage,
                onDrive = vm::closeGarage,
            )
            EmberScreenPhase.RALLY_SERVICE -> EmberRallyServiceOverlay(
                ui = ui,
                onRepairPart = vm::applyRallyRepair,
                onUpdateRallySetup = { transform ->
                    vm.updateSetting { it.copy(rallySetup = transform(it.rallySetup)) }
                },
                onResetDamage = vm::resetRallyDamageForNewChampionship,
                onStartStage = vm::confirmRallyServiceStart,
                onBack = vm::closeRallyServicePark,
            )
            EmberScreenPhase.TOUCH_EDITOR -> EmberTouchLayoutEditorOverlay(
                ui = ui,
                onUpdateLayout = { transform ->
                    vm.updateSetting { it.copy(touchLayout = transform(it.touchLayout)) }
                },
                onUpdateGamepadDeadzone = { dz -> vm.updateSetting { it.copy(gamepadDeadzone = dz.coerceIn(0.04f, 0.30f)) } },
                onUpdateVibrationStrength = { v -> vm.updateSetting { it.copy(vibrationStrength = v.coerceIn(0f, 1f)) } },
                onDone = vm::closeTouchLayoutEditor,
            )
            EmberScreenPhase.TOTD_HUB -> EmberTotdHubOverlay(
                ui = ui,
                onlineStatus = if (onlineConfigured) onlineTotdStatus else null,
                onStartAttempt = vm::startTotdAttempt,
                onBack = vm::closeTotdHub,
            )
            EmberScreenPhase.LAN_HUB -> EmberLanHubOverlay(
                ui = ui,
                defaultDriverName = defaultDriverName,
                onStartHost = vm::startLanHost,
                onLaunchHostedMatch = vm::launchHostedLanMatch,
                onJoinHost = vm::joinLanHost,
                onCloseSession = { vm.lanManager.closeSession(notify = true) },
                onBack = vm::closeLanHub,
            )
            EmberScreenPhase.CAREER_HUB -> EmberCareerHubOverlay(
                ui = ui,
                onStartCareerEvent = vm::startCareerEvent,
                onStartNightCupStage = vm::startNightCupStage,
                onUpdateClubName = { name -> vm.updateSetting { it.copy(clubName = name) } },
                onBack = vm::closeCareerHub,
            )
            EmberScreenPhase.TRACK_EDITOR -> EmberTrackEditorOverlay(
                ui = ui,
                onSaveCustomTrack = vm::saveAndSelectCustomTrack,
                onBack = vm::closeTrackEditor,
            )
            EmberScreenPhase.PHOTO_MODE -> EmberPhotoModeOverlay(
                ui = ui,
                onUpdatePhotoFly = vm::updatePhotoFlyCamera,
                onSavePhotoPng = { vm.saveCleanPhotoFromView(glView) },
                onToggleHudHidden = vm::toggleHudHidden,
                onToggleStudioInspect = vm::toggleStudioInspect,
                onToggleAutoOrbit = vm::toggleAutoOrbitInspect,
                onToggleEffectsDisabled = vm::toggleEffectsDisabled,
                onJumpBendPoint = vm::jumpToBreakwaterBendPoint,
                onPlayBendClip = { vm.startFirstBendShowcase(hideHudOnStart = ui.hudHidden) },
                onClose = vm::closePhotoMode,
            )
            EmberScreenPhase.RACING, EmberScreenPhase.REPLAY -> {
                if (ui.isGridLoading) {
                    EmberGridLoadingOverlay(
                        trackName = ui.customTrackName ?: EmberEngine.tracks[ui.trackIndex].name,
                        routePoints = ui.routeMapPoints,
                        reducedMotion = ui.settings.reducedMotion,
                    )
                } else {
                    val nameTags by vm.nameTags.collectAsState()
                    EmberHudOverlay(
                        ui = ui,
                        isReplay = ui.phase == EmberScreenPhase.REPLAY,
                        nameTags = nameTags,
                        controlState = vm.controlState,
                        onToggleSound = { vm.updateSetting { s -> s.copy(sound = !s.sound) } },
                        onNextTrack = vm::musicNextTrack,
                        onCycleCam = vm::cycleCameraMode,
                        onToggleHudHidden = vm::toggleHudHidden,
                        onRewind = vm::triggerRewind,
                        onCycleSpectateCar = vm::cycleSpectateCamera,
                        onTriggerSabotage = vm::triggerLocalSabotage,
                        onAdjustLookYaw = vm::adjustLookYaw,
                        onReleaseLookYaw = vm::releaseLookYaw,
                        onToggleReplayPause = vm::toggleReplayPause,
                        onCycleReplaySpeed = vm::cycleReplaySpeed,
                        onSeekReplay = vm::seekReplay,
                        onCycleReplayCam = vm::cycleReplayCam,
                        onOpenPhotoFromReplay = vm::openPhotoMode,
                        onPause = vm::pauseRun,
                        onSkipFinishReplay = vm::skipFinishReplay,
                        onExitFreeRoamOrReplay = vm::returnToMenu,
                        onRecentreTilt = vm::recentreTilt,
                        onSkipIntro = vm::skipIntroSweep,
                        onTriggerRoamDuel = vm::triggerImpromptuDuel,
                        onSendLanDuel = vm::sendLanPrivateDuelInvite,
                        onRespondLanDuel = vm::respondLanPrivateDuelInvite,
                        onExitLan = vm::exitLanSession,
                    )
                }
            }
            EmberScreenPhase.CONTROLS -> EmberControlsDialog(
                ui = ui,
                orientationMode = orientationMode,
                onCycleOrientation = onCycleOrientation,
                onCycleControlPreset = vm::cycleControlPreset,
                onCycleTrafficDensity = vm::cycleTrafficDensity,
                onCyclePatrolAggression = vm::cyclePatrolAggression,
                onCycleCamera = vm::cycleCameraMode,
                onOpenTouchEditor = vm::openTouchLayoutEditor,
                onUpdate = vm::updateSetting,
                onRecentreTilt = vm::recentreTilt,
                onPickLocalSongs = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                onToggleMusicSource = vm::toggleMusicSource,
                onSelectTrack = vm::selectMusicTrack,
                onRemoveTrack = vm::removeLocalTrack,
                onClearTracks = vm::clearLocalTracks,
                onSaveNamedPlaylist = vm::saveNamedPlaylist,
                onPrevTrack = vm::musicPreviousTrack,
                onNextTrack = vm::musicNextTrack,
                onToggleShuffle = vm::toggleMusicShuffle,
                onCycleRepeat = vm::cycleMusicRepeatMode,
                onDone = vm::closeControls,
            )
            EmberScreenPhase.PAUSED -> EmberPauseDialog(
                ui = ui,
                onResume = vm::resumeRun,
                onPhotoMode = vm::openPhotoMode,
                onControls = { vm.openControls(EmberScreenPhase.PAUSED) },
                onRestart = vm::restartCurrentRun,
                onChangeRace = vm::returnToMenu,
                onExitArena = onExitToArena,
                onPickLocalSongs = { pickAudioLauncher.launch(arrayOf("audio/*")) },
                onToggleMusicSource = vm::toggleMusicSource,
                onPrevTrack = vm::musicPreviousTrack,
                onNextTrack = vm::musicNextTrack,
                onToggleShuffle = vm::toggleMusicShuffle,
                onCycleRepeat = vm::cycleMusicRepeatMode,
            )
            EmberScreenPhase.HANDOFF -> EmberResultOrHandoffDialog(
                ui = ui,
                isHandoff = true,
                onPrimary = {
                    if (ui.isRelayHandover) vm.completeRelayHandover() else vm.startSecondDuelDriver()
                },
                onWatchReplay = {},
                onSecondary = vm::returnToMenu,
            )
            EmberScreenPhase.RESULT -> EmberResultOrHandoffDialog(
                ui = ui,
                isHandoff = false,
                onPrimary = {
                    when {
                        ui.isOnlineSprint -> onExitToArena()
                        ui.isLanSession -> vm.requestLanRematch()
                        else -> vm.restartCurrentRun()
                    }
                },
                onWatchReplay = vm::startReplayPlayback,
                onNextNightCupStage = { stageIdx -> vm.startNightCupStage(stageIdx) },
                onSecondary = {
                    when {
                        ui.isOnlineSprint -> onExitToArena()
                        ui.isLanSession -> vm.exitLanSession()
                        else -> vm.returnToMenu()
                    }
                },
            )
        }
    }
}

private class EmberGlSurfaceView(
    context: Context,
    renderer: EmberGlRenderer,
    private val controlState: EmberControlState,
    private val vm: EmberRaceViewModel,
) : GLSurfaceView(context) {
    private var renderScale = 0.78f
    private var targetFps = 60f
    private var layoutW = 0
    private var layoutH = 0
    private var appliedW = 0
    private var appliedH = 0

    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = true
        isFocusableInTouchMode = true
        preserveEGLContextOnPause = true
    }

    fun setTargetFrameRate(fps: Float) {
        targetFps = fps
        applyFrameRateHint()
    }

    private fun applyFrameRateHint() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching {
                holder.surface?.takeIf { it.isValid }?.setFrameRate(
                    targetFps,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                )
            }
        }
    }

    override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, w: Int, h: Int) {
        super.surfaceChanged(holder, format, w, h)
        applyFrameRateHint()
    }

    fun setRenderScale(scale: Float) {
        val clamped = scale.coerceIn(0.60f, 1.0f)
        if (kotlin.math.abs(clamped - renderScale) < 0.01f) return
        renderScale = clamped
        applyFixedBufferSize()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            layoutW = w
            layoutH = h
            applyFixedBufferSize()
        }
    }

    private fun applyFixedBufferSize() {
        if (layoutW <= 0 || layoutH <= 0) return
        val maxSide = maxOf(layoutW, layoutH)
        val effScale = if (maxSide <= 1280) 1.0f else renderScale
        val targetW = (layoutW * effScale).toInt().coerceAtLeast(320)
        val targetH = (layoutH * effScale).toInt().coerceAtLeast(240)
        if (targetW != appliedW || targetH != appliedH) {
            appliedW = targetW
            appliedH = targetH
            holder.setFixedSize(targetW, targetH)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                controlState.setKeyState(left = true); return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                controlState.setKeyState(right = true); return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                controlState.setKeyState(gas = true); return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_BUTTON_B -> {
                controlState.setKeyState(brake = true); return true
            }
            KeyEvent.KEYCODE_J -> { controlState.setKeyState(p2Left = true); return true }
            KeyEvent.KEYCODE_L -> { controlState.setKeyState(p2Right = true); return true }
            KeyEvent.KEYCODE_K -> { controlState.setKeyState(p2Brake = true); return true }
            KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_ENTER -> { controlState.setKeyState(p2Boost = true); return true }
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_Y, -> {
                controlState.setKeyState(boost = true); return true
            }
            KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_BUTTON_X -> {
                controlState.setKeyState(handbrake = true); return true
            }
            KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_BUTTON_R2 -> {
                controlState.setKeyState(ability = true); return true
            }
            KeyEvent.KEYCODE_B -> {
                controlState.setKeyState(lookBack = true); return true
            }
            KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_BUTTON_R1 -> {
                if (event?.repeatCount == 0) controlState.triggerShift(up = true)
                return true
            }
            KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_BUTTON_L1 -> {
                if (event?.repeatCount == 0) controlState.triggerShift(up = false)
                return true
            }
            KeyEvent.KEYCODE_H -> {
                if (event?.repeatCount == 0) vm.toggleHudHidden()
                return true
            }
            KeyEvent.KEYCODE_R -> {
                if (event?.repeatCount == 0) vm.triggerRewind()
                return true
            }
            KeyEvent.KEYCODE_C -> {
                if (event?.repeatCount == 0) vm.cycleCameraMode()
                return true
            }
            KeyEvent.KEYCODE_M -> {
                if (event?.repeatCount == 0) vm.updateSetting { it.copy(sound = !it.sound) }
                return true
            }
            KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_BUTTON_START -> {
                if (event?.repeatCount == 0) {
                    val phase = vm.ui.value.phase
                    if (phase == EmberScreenPhase.RACING) vm.pauseRun() else if (phase == EmberScreenPhase.PAUSED) vm.resumeRun()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                controlState.setKeyState(left = false); return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                controlState.setKeyState(right = false); return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                controlState.setKeyState(gas = false); return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_BUTTON_B -> {
                controlState.setKeyState(brake = false); return true
            }
            KeyEvent.KEYCODE_J -> { controlState.setKeyState(p2Left = false); return true }
            KeyEvent.KEYCODE_L -> { controlState.setKeyState(p2Right = false); return true }
            KeyEvent.KEYCODE_K -> { controlState.setKeyState(p2Brake = false); return true }
            KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_ENTER -> { controlState.setKeyState(p2Boost = false); return true }
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_Y, -> {
                controlState.setKeyState(boost = false); return true
            }
            KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_BUTTON_X -> {
                controlState.setKeyState(handbrake = false); return true
            }
            KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_BUTTON_R2 -> {
                controlState.setKeyState(ability = false); return true
            }
            KeyEvent.KEYCODE_B -> {
                controlState.setKeyState(lookBack = false); return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val isJoystick = (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        if (!isJoystick || event.action != MotionEvent.ACTION_MOVE) return super.onGenericMotionEvent(event)

        val axisX = event.getAxisValue(MotionEvent.AXIS_X)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val steer = if (kotlin.math.abs(hatX) > 0.15f) hatX else axisX
        val rTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS),
        )
        val lTrig = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE),
        )
        controlState.setGamepadState(
            steerAxis = steer,
            gasTrigger = rTrig,
            brakePressed = lTrig > 0.18f,
            boostPressed = false,
            deadzone = vm.ui.value.settings.gamepadDeadzone,
        )
        return true
    }
}

@Composable
private fun EmberMenuOverlay(
    ui: EmberHudUiState,
    onBackHome: () -> Unit,
    onSelectMode: (EmberMode) -> Unit,
    onCycleTrack: (Int) -> Unit,
    onSelectBreakwater: () -> Unit,
    onSelectBreakwaterPreset: (Int) -> Unit,
    onToggleReversed: () -> Unit,
    onToggleMirrored: () -> Unit,
    onSelectLevel: (Int) -> Unit,
    onSelectCarCount: (Int) -> Unit,
    onSelectLaps: (Int) -> Unit,
    onOpenGarage: () -> Unit,
    onOpenTotd: () -> Unit,
    onOpenPlayOnline: () -> Unit = {},
    onOpenLanHub: () -> Unit,
    onOpenCareerHub: () -> Unit,
    onOpenTrackEditor: () -> Unit,
    onlineConfigured: Boolean = false,
    onCycleWeather: () -> Unit,
    onCycleTimeOfDay: () -> Unit,
    onStart: () -> Unit,
    onOpenControls: () -> Unit,
    onPickLocalSongs: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onRandomizeEnduranceSeed: () -> Unit,
    onCycleTrafficDensity: () -> Unit,
    onCyclePatrolAggression: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val portrait = maxWidth < maxHeight
        val bgModifier = if (portrait) {
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.36f to Color.Transparent,
                        0.54f to EmberPalette.Dark.copy(alpha = 0.88f),
                        1.0f to EmberPalette.Dark,
                    ),
                )
        } else {
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to EmberPalette.Dark,
                        0.44f to EmberPalette.Dark.copy(alpha = 0.92f),
                        0.66f to EmberPalette.Dark.copy(alpha = 0.45f),
                        1.0f to Color.Transparent,
                    ),
                )
        }

        Box(
            modifier = bgModifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            val contentModifier = Modifier
                .align(if (portrait) Alignment.BottomCenter else Alignment.CenterStart)
                .widthIn(max = 396.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())

            Column(modifier = contentModifier) {
                // < DUELARENA pill
                EmberSlantedTab(
                    label = "<  DUELARENA",
                    selected = false,
                    onClick = onBackHome,
                    modifier = Modifier.width(136.dp).height(34.dp),
                )
                Spacer(Modifier.height(10.dp))

                // EMBER PASS /// Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = EmberPalette.Cream)) { append("EMBER ") }
                            withStyle(SpanStyle(color = Color(0xFFFF572D))) { append("PASS") }
                        },
                        fontFamily = BarlowCondensed,
                        fontSize = 48.sp,
                        fontStyle = FontStyle.Italic,
                        lineHeight = 48.sp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Canvas(modifier = Modifier.size(width = 38.dp, height = 28.dp)) {
                        val barW = size.width / 3.8f
                        val skew = size.height * 0.25f
                        listOf(EmberPalette.Red, Color(0xFFF47945), EmberPalette.Amber).forEachIndexed { i, col ->
                            val x = i * (barW * 1.18f)
                            val p = Path().apply {
                                moveTo(x + skew, 0f)
                                lineTo(x + skew + barW, 0f)
                                lineTo(x + barW, size.height)
                                lineTo(x, size.height)
                                close()
                            }
                            drawPath(p, color = col)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Scrollable Mode Tabs across all 12 racing & arcade modes
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    EmberMode.entries.forEach { m ->
                        EmberSlantedTab(
                            label = m.label,
                            selected = ui.mode == m,
                            onClick = { onSelectMode(m) },
                            modifier = Modifier.height(38.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = ui.mode.description,
                    fontFamily = DmSans,
                    fontSize = 13.sp,
                    color = EmberPalette.Cream,
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(EmberPalette.CreamSoft.copy(alpha = 0.35f)))
                Spacer(Modifier.height(8.dp))

                // Track Selector row (handles built-in tracks 0..4 OR saved Custom Track)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val customName = ui.customTrackName
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (customName != null) "CUSTOM CIRCUIT" else "0${ui.trackIndex + 1}  /  0${EmberEngine.tracks.size}",
                            fontFamily = BarlowCondensed,
                            fontSize = 15.sp,
                            color = EmberPalette.Amber,
                        )
                        Text(
                            text = (customName ?: track.name).uppercase(),
                            fontFamily = BarlowCondensed,
                            fontSize = 28.sp,
                            fontStyle = FontStyle.Italic,
                            color = EmberPalette.Cream,
                            lineHeight = 30.sp,
                        )
                        Text(
                            text = if (ui.laps > 1) {
                                "${"%.2f".format(ui.totalDistanceMeters / 1000.0)} KM (${ui.laps} LAPS)  /  ${track.desc.uppercase()}"
                            } else {
                                "${"%.2f".format(ui.remainingMeters / 1000.0)} KM  /  ${track.desc.uppercase()}"
                            },
                            fontFamily = BarlowCondensed,
                            fontSize = 13.sp,
                            color = EmberPalette.CreamSoft,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EmberSlantedTab("<", selected = false, onClick = { onCycleTrack(-1) }, modifier = Modifier.size(44.dp))
                        EmberSlantedTab(">", selected = false, onClick = { onCycleTrack(1) }, modifier = Modifier.size(44.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                val isBreakwaterSelected = ui.trackIndex == EmberEngine.BREAKWATER_TRACK_ID && ui.customTrackName == null
                val bwBestStr = if (ui.settings.breakwaterBestTimeMs > 0L) {
                    " · PB ${EmberEngine.formatLapMillis(ui.settings.breakwaterBestTimeMs)}"
                } else {
                    ""
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(if (isBreakwaterSelected) EmberPalette.Red.copy(alpha = 0.24f) else Color(0xFF1A2936))
                        .border(1.dp, if (isBreakwaterSelected) EmberPalette.Amber else EmberPalette.Amber.copy(alpha = 0.45f))
                        .clickable(role = Role.Button, onClick = onSelectBreakwater)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isBreakwaterSelected) {
                                "BREAKWATER SPRINT · 115 KM/H · 43% NITRO · 2 RAMPS"
                            } else {
                                "FEATURED: BREAKWATER SPRINT · 1.12 KM · 115 KM/H"
                            },
                            fontFamily = BarlowCondensed,
                            fontSize = 13.sp,
                            color = if (isBreakwaterSelected) EmberPalette.Amber else EmberPalette.Cream,
                            maxLines = 1,
                        )
                        Text(
                            text = if (isBreakwaterSelected) "ACTIVE$bwBestStr" else "SELECT >>",
                            fontFamily = BarlowCondensed,
                            fontSize = 13.sp,
                            color = EmberPalette.Amber,
                            maxLines = 1,
                        )
                    }
                }
                if (isBreakwaterSelected) {
                    Spacer(Modifier.height(5.dp))
                    val isNightPreset = ui.settings.timeOfDay == EmberTimeOfDay.NIGHT.name
                    val isWetPreset = !isNightPreset && (ui.settings.weather == EmberWeather.RAIN.name || ui.settings.weather == EmberWeather.DYNAMIC.name)
                    val dryBestTag = if (ui.settings.breakwaterDryBestTimeMs > 0L) " · ${EmberEngine.formatLapMillis(ui.settings.breakwaterDryBestTimeMs)}" else ""
                    val wetBestTag = if (ui.settings.breakwaterWetBestTimeMs > 0L) " · ${EmberEngine.formatLapMillis(ui.settings.breakwaterWetBestTimeMs)}" else ""
                    val nightBestTag = if (ui.settings.breakwaterNightBestTimeMs > 0L) " · ${EmberEngine.formatLapMillis(ui.settings.breakwaterNightBestTimeMs)}" else ""
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        EmberSlantedTab(
                            label = "DRY RACE$dryBestTag",
                            selected = !isNightPreset && !isWetPreset && ui.mode == EmberMode.RACE,
                            onClick = { onSelectBreakwaterPreset(0) },
                            modifier = Modifier.weight(1f).height(32.dp),
                        )
                        EmberSlantedTab(
                            label = "WET TRIAL$wetBestTag",
                            selected = isWetPreset && ui.mode == EmberMode.TIME,
                            onClick = { onSelectBreakwaterPreset(1) },
                            modifier = Modifier.weight(1f).height(32.dp),
                        )
                        EmberSlantedTab(
                            label = "NIGHT RAIN$nightBestTag",
                            selected = isNightPreset,
                            onClick = { onSelectBreakwaterPreset(2) },
                            modifier = Modifier.weight(1f).height(32.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                // Quick Hubs: Track of the Day, Career/Clubs, Track Editor, Reverse/Mirrored, Weather, Time
                val totdRec = ui.settings.totdRecord
                val totdLeft = (ui.totdSpec.maxAttempts - if (totdRec.dateKey == ui.totdSpec.dateKey) totdRec.attemptsUsed else 0).coerceAtLeast(0)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    EmberSlantedTab("DAILY", selected = totdLeft > 0, onClick = onOpenTotd, modifier = Modifier.weight(1f).height(34.dp))
                    EmberSlantedTab("CAREER", selected = false, onClick = onOpenCareerHub, modifier = Modifier.weight(1f).height(34.dp))
                    EmberSlantedTab("EDITOR", selected = ui.customTrackName != null, onClick = onOpenTrackEditor, modifier = Modifier.weight(1f).height(34.dp))
                }
                Spacer(Modifier.height(5.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EmberSlantedTab(
                        label = "PLAY ONLINE",
                        selected = true,
                        onClick = onOpenPlayOnline,
                        modifier = Modifier.weight(1f).height(36.dp),
                    )
                    EmberSlantedTab(
                        label = "WI-FI PLAY",
                        selected = ui.isLanSession,
                        onClick = onOpenLanHub,
                        modifier = Modifier.weight(1f).height(36.dp),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    EmberSlantedTab(if (ui.reversedTrack) "REV: ON" else "REVERSE", selected = ui.reversedTrack, onClick = onToggleReversed, modifier = Modifier.weight(0.85f).height(32.dp))
                    EmberSlantedTab(if (ui.mirroredTrack) "MIR: ON" else "MIRROR", selected = ui.mirroredTrack, onClick = onToggleMirrored, modifier = Modifier.weight(0.85f).height(32.dp))
                    EmberSlantedTab(ui.settings.weather, selected = ui.settings.weather != "CLEAR", onClick = onCycleWeather, modifier = Modifier.weight(1f).height(32.dp))
                    EmberSlantedTab(ui.settings.timeOfDay, selected = ui.settings.timeOfDay != "SUNSET", onClick = onCycleTimeOfDay, modifier = Modifier.weight(1f).height(32.dp))
                }
                Spacer(Modifier.height(8.dp))

                val currentCar = EmberEngine.carSpecById(ui.selectedCarId)
                // Active Car Showroom Pill -> opens 14-Car Card Lobby
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmberPalette.PanelDark)
                        .border(1.dp, Color(currentCar.skinColors[0]))
                        .clickable(role = Role.Button, onClick = onOpenGarage)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(width = 6.dp, height = 34.dp)
                                .background(Color(currentCar.skinColors[0])),
                        )
                        Spacer(Modifier.width(10.dp))
                        EmberCarSilhouetteIcon(
                            shape = currentCar.shape,
                            bodyColor = Color(currentCar.skinColors[0]),
                            trimColor = Color(currentCar.skinColors[4]),
                            modifier = Modifier.size(width = 48.dp, height = 24.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = currentCar.name.uppercase(),
                                fontFamily = BarlowCondensed,
                                fontSize = 20.sp,
                                fontStyle = FontStyle.Italic,
                                color = EmberPalette.Cream,
                                lineHeight = 22.sp,
                            )
                            Text(
                                text = "${currentCar.badge} · SPD ${currentCar.speedStat} · GRIP ${currentCar.gripStat}",
                                fontFamily = DmSans,
                                fontSize = 11.sp,
                                color = EmberPalette.CreamSoft,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .background(EmberPalette.Red)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "GARAGE (${EmberEngine.carCatalog.size})",
                            fontFamily = BarlowCondensed,
                            fontSize = 14.sp,
                            color = EmberPalette.Cream,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Difficulty + Car count or PB / Player order
                if (ui.mode != EmberMode.TIME && ui.mode != EmberMode.DUEL && ui.mode != EmberMode.COOP_RELAY && ui.mode != EmberMode.OPEN_ROAM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("ROOKIE", "SPORT", "PRO").forEachIndexed { idx, label ->
                            EmberSlantedTab(
                                label = label,
                                selected = ui.level == idx,
                                onClick = { onSelectLevel(idx) },
                                modifier = Modifier.weight(1f).height(44.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "CARS",
                            fontFamily = BarlowCondensed,
                            fontSize = 17.sp,
                            color = EmberPalette.Amber,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        (2..6).forEach { count ->
                            EmberSlantedTab(
                                label = count.toString(),
                                selected = ui.settings.raceCarCount == count,
                                onClick = { onSelectCarCount(count) },
                                modifier = Modifier.weight(1f).height(38.dp),
                            )
                        }
                    }
                } else if (ui.mode == EmberMode.TIME) {
                    val bestMs = ui.settings.bestTimesMs.getOrElse(ui.trackIndex) { 0L }
                    Row(
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("PERSONAL BEST", fontFamily = BarlowCondensed, fontSize = 18.sp, color = EmberPalette.Amber)
                        Text(
                            text = if (bestMs > 0L) EmberEngine.formatLapMillis(bestMs) else "NO TIME YET",
                            fontFamily = BarlowCondensed,
                            fontSize = 23.sp,
                            fontStyle = FontStyle.Italic,
                            color = EmberPalette.Cream,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("DRIVER ORDER", fontFamily = BarlowCondensed, fontSize = 18.sp, color = EmberPalette.Amber)
                        Text("P1  /  P2", fontFamily = BarlowCondensed, fontSize = 23.sp, fontStyle = FontStyle.Italic, color = EmberPalette.Cream)
                    }
                }
                if (ui.mode == EmberMode.ENDURANCE) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF152534)).border(1.dp, EmberPalette.Amber.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ENDURANCE SEED · #${ui.settings.enduranceSeed}", fontFamily = BarlowCondensed, fontSize = 15.sp, color = EmberPalette.Amber)
                            Text("60s start · 90s cap · Best ${ui.settings.bestEnduranceDistM}m (${ui.settings.bestEnduranceCleanSectors} clean)", fontFamily = DmSans, fontSize = 11.sp, color = EmberPalette.CreamSoft)
                        }
                        EmberSlantedTab("NEW SEED", selected = false, onClick = onRandomizeEnduranceSeed, modifier = Modifier.height(30.dp))
                    }
                }
                if (ui.mode == EmberMode.ENDURANCE || ui.mode == EmberMode.OPEN_ROAM || ui.mode == EmberMode.LONG_DRIVE || ui.mode == EmberMode.POLICE_CHASE) {
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        val tLabel = EmberTrafficDensity.entries.firstOrNull { it.name == ui.settings.trafficDensity }?.label ?: "MED"
                        val pLabel = EmberPatrolAggression.entries.firstOrNull { it.name == ui.settings.patrolAggression }?.label ?: "STD"
                        EmberSlantedTab("TRAFFIC: $tLabel", selected = tLabel != "OFF", onClick = onCycleTrafficDensity, modifier = Modifier.weight(1f).height(30.dp))
                        EmberSlantedTab("PATROL: $pLabel", selected = pLabel != "OFF", onClick = onCyclePatrolAggression, modifier = Modifier.weight(1f).height(30.dp))
                    }
                }
                if (ui.mode == EmberMode.STUNT_TRIAL) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF172736)).border(1.dp, Color(0xFF66D19E)).padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("SKYLINE STUNT BOWL · LOW GRAVITY", fontFamily = BarlowCondensed, fontSize = 15.sp, color = Color(0xFF66D19E))
                            Text("Just for fun · Big jumps & separate best time", fontFamily = DmSans, fontSize = 11.sp, color = EmberPalette.CreamSoft)
                        }
                        val stPb = if (ui.settings.stuntBestTimeMs > 0L) EmberEngine.formatLapMillis(ui.settings.stuntBestTimeMs) else "--"
                        Text("PB $stPb", fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Amber)
                    }
                }
                if (!ui.settings.classicHandling && ui.mode != EmberMode.DRAG && ui.mode != EmberMode.OPEN_ROAM && ui.mode != EmberMode.LONG_DRIVE && ui.mode != EmberMode.ENDURANCE && ui.mode != EmberMode.STUNT_TRIAL) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "LAPS",
                            fontFamily = BarlowCondensed,
                            fontSize = 17.sp,
                            color = EmberPalette.Amber,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        listOf(0 to "AUTO", 1 to "1", 2 to "2", 3 to "3", 5 to "5").forEach { (lapsVal, tag) ->
                            EmberSlantedTab(
                                label = tag,
                                selected = ui.settings.selectedLaps == lapsVal,
                                onClick = { onSelectLaps(lapsVal) },
                                modifier = Modifier.weight(1f).height(34.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))

                // Compact Soundtrack & Mixer bar cleanly integrated above Start CTA
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF132230))
                        .border(1.dp, Color(0xFF2D4356))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = if (ui.settings.useCustomMusic && ui.settings.localMusicTracks.isNotEmpty()) {
                            "♪ ${ui.currentMusicTitle}"
                        } else {
                            "♪ ADAPTIVE SOUNDTRACK"
                        },
                        fontFamily = BarlowCondensed,
                        fontSize = 13.sp,
                        color = EmberPalette.Amber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (ui.settings.localMusicTracks.isNotEmpty()) {
                        EmberSlantedTab("<<", selected = false, onClick = onPrevTrack, modifier = Modifier.size(width = 34.dp, height = 28.dp))
                        EmberSlantedTab(">>", selected = false, onClick = onNextTrack, modifier = Modifier.size(width = 34.dp, height = 28.dp))
                    }
                    EmberSlantedTab("+ SONGS", selected = ui.settings.useCustomMusic && ui.settings.localMusicTracks.isNotEmpty(), onClick = onPickLocalSongs, modifier = Modifier.height(28.dp))
                    EmberSlantedTab("MIXER", selected = false, onClick = onOpenControls, modifier = Modifier.height(28.dp))
                }
                Spacer(Modifier.height(8.dp))

                // Primary CTA + Settings gear button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val startLabel = when (ui.mode) {
                        EmberMode.DUEL -> "START P1  >>"
                        EmberMode.SPLIT_SCREEN -> "SPLIT SCREEN  >>"
                        EmberMode.TIME -> "START TRIAL  >>"
                        EmberMode.OPEN_ROAM -> "FREE ROAM  >>"
                        else -> "START ${ui.mode.label}  >>"
                    }
                    EmberActionButton(
                        label = startLabel,
                        accent = true,
                        onClick = onStart,
                        modifier = Modifier.weight(1f).height(56.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(EmberPalette.PanelDark)
                            .clickable(role = Role.Button, onClick = onOpenControls)
                            .semantics { contentDescription = "Driving controls and settings" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.size(26.dp)) {
                            for (i in 0..2) {
                                val y = size.height * (0.22f + i * 0.28f)
                                drawLine(EmberPalette.Cream, Offset(2f, y), Offset(size.width - 2f, y), strokeWidth = 2.4f)
                                val cx = if (i == 1) size.width * 0.72f else size.width * 0.30f
                                drawCircle(EmberPalette.Cream, radius = 4.2f, center = Offset(cx, y))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (ui.settings.autoThrottle) {
                        "Auto throttle on  /  Hold arrows or tilt to steer"
                    } else {
                        "Manual throttle  /  Hold GAS pedal to accelerate"
                    },
                    fontFamily = DmSans,
                    fontSize = 12.sp,
                    color = EmberPalette.CreamSoft,
                )
            }
        }
    }
}

@Composable
private fun EmberGridLoadingOverlay(
    trackName: String,
    routePoints: List<Pair<Float, Float>> = emptyList(),
    reducedMotion: Boolean,
) {
    var litCount by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(if (reducedMotion) 3 else 1) }
    var routeSweep by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(if (reducedMotion) 1f else 0.18f) }
    LaunchedEffect(reducedMotion, trackName) {
        if (reducedMotion) {
            litCount = 3
            routeSweep = 1f
        } else {
            val steps = 12
            for (s in 1..steps) {
                routeSweep = (s.toFloat() / steps.toFloat()).coerceIn(0.18f, 1f)
                litCount = when {
                    s < 4 -> 1
                    s < 8 -> 2
                    else -> 3
                }
                delay(18L)
            }
        }
    }
    val ctx = LocalContext.current
    val loadingBackdrop = androidx.compose.runtime.remember {
        runCatching {
            ctx.assets.open("ember/ui/loading.webp").use { android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A1018)),
        contentAlignment = Alignment.Center,
    ) {
        if (loadingBackdrop != null) {
            androidx.compose.foundation.Image(
                bitmap = loadingBackdrop,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xB8091019), Color(0x8A091019), Color(0xCC091019)),
                        ),
                    ),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            if (routePoints.size >= 2) {
                Canvas(
                    modifier = Modifier
                        .size(width = 168.dp, height = 88.dp)
                        .background(Color(0xFF101B26))
                        .border(1.dp, Color(0xFF2B3D4D))
                        .padding(10.dp),
                ) {
                    val w = size.width
                    val h = size.height
                    val fullPath = Path()
                    val tracePath = Path()
                    val traceCount = ((routePoints.size - 1) * routeSweep).toInt().coerceIn(1, routePoints.size - 1)
                    routePoints.forEachIndexed { idx, (nx, ny) ->
                        val px = nx * w
                        val py = (1f - ny) * h
                        if (idx == 0) {
                            fullPath.moveTo(px, py)
                            tracePath.moveTo(px, py)
                        } else {
                            fullPath.lineTo(px, py)
                            if (idx <= traceCount) tracePath.lineTo(px, py)
                        }
                    }
                    drawPath(
                        path = fullPath,
                        color = Color(0xFF3E5263),
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round),
                    )
                    drawPath(
                        path = tracePath,
                        color = EmberPalette.Red,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round),
                    )
                    val startPt = routePoints.first()
                    val endPt = routePoints[traceCount]
                    drawCircle(
                        color = EmberPalette.Cream,
                        radius = 4.5f,
                        center = Offset(startPt.first * w, (1f - startPt.second) * h),
                    )
                    drawCircle(
                        color = EmberPalette.Amber,
                        radius = 5.5f,
                        center = Offset(endPt.first * w, (1f - endPt.second) * h),
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 1..3) {
                    val lit = i <= litCount
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 16.dp)
                            .background(if (lit) EmberPalette.Red else Color(0xFF281619))
                            .border(1.dp, if (lit) EmberPalette.Amber else Color(0xFF4F3832)),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "STARTING GRID · ${trackName.uppercase()}",
                fontFamily = BarlowCondensed,
                fontSize = 24.sp,
                color = EmberPalette.Cream,
            )
            Text(
                text = "Staging course route — ready for green flag",
                fontFamily = DmSans,
                fontSize = 12.sp,
                color = EmberPalette.CreamSoft,
            )
        }
    }
}

@Composable
private fun EmberCarNameTagsOverlay(nameTags: List<EmberProjectedTag>) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        nameTags.forEach { tag ->
            val accent = if (tag.isFriend) Color(0xFF66D19E) else EmberPalette.Amber
            val bg = if (tag.isFriend) Color(0xEB0E1E2B) else Color(0xC80C1520)
            val text = if (tag.behind) {
                "▼ ${tag.label.uppercase()} · ${tag.distanceM}M BEHIND"
            } else if (tag.isFriend) {
                "${tag.label.uppercase()} · ${tag.distanceM}M"
            } else {
                tag.label.uppercase()
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset {
                    val estHalfW = with(density) { (if (tag.isFriend) 48.dp else 28.dp).roundToPx() }
                    val estH = with(density) { 26.dp.roundToPx() }
                    val px = (tag.xNorm * wPx).toInt() - estHalfW
                    val py = (tag.yNorm * hPx).toInt() - estH
                    IntOffset(
                        px.coerceIn(8, (wPx.toInt() - estHalfW * 2 - 8).coerceAtLeast(8)),
                        py.coerceIn(8, (hPx.toInt() - estH - 8).coerceAtLeast(8)),
                    )
                },
            ) {
                Box(
                    modifier = Modifier
                        .background(bg)
                        .border(if (tag.isFriend) 1.5.dp else 1.dp, accent)
                        .padding(horizontal = if (tag.isFriend) 7.dp else 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = text,
                        fontFamily = BarlowCondensed,
                        fontSize = if (tag.isFriend) 13.sp else 10.sp,
                        color = if (tag.isFriend) Color(0xFFEFFFF6) else EmberPalette.Cream,
                        maxLines = 1,
                    )
                }
                if (!tag.behind) {
                    Box(modifier = Modifier.size(width = 2.dp, height = 8.dp).background(accent))
                }
            }
        }
    }
}

@Composable
private fun EmberHudOverlay(
    ui: EmberHudUiState,
    isReplay: Boolean,
    nameTags: List<EmberProjectedTag> = emptyList(),
    controlState: EmberControlState,
    onToggleSound: () -> Unit,
    onNextTrack: () -> Unit,
    onCycleCam: () -> Unit,
    onToggleHudHidden: () -> Unit,
    onRewind: () -> Unit,
    onCycleSpectateCar: (Int) -> Unit,
    onTriggerSabotage: (EmberSabotageKind) -> Boolean,
    onAdjustLookYaw: (Float) -> Unit,
    onReleaseLookYaw: () -> Unit,
    onToggleReplayPause: () -> Unit,
    onCycleReplaySpeed: () -> Unit,
    onSeekReplay: (Float) -> Unit,
    onCycleReplayCam: () -> Unit,
    onOpenPhotoFromReplay: () -> Unit,
    onPause: () -> Unit,
    onSkipFinishReplay: () -> Unit,
    onExitFreeRoamOrReplay: () -> Unit,
    onRecentreTilt: () -> Unit,
    onSkipIntro: () -> Unit = {},
    onTriggerRoamDuel: () -> Unit = {},
    onSendLanDuel: () -> Unit = {},
    onRespondLanDuel: (Boolean) -> Unit = {},
    onExitLan: () -> Unit = {},
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    val tl = ui.settings.touchLayout
    val highContrast = ui.settings.highContrastHud
    val hudPanelBg = if (highContrast) Color(0xEC060B12) else EmberPalette.Dark.copy(alpha = 0.88f)
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        val compactLandscape = isLandscape && maxHeight < 430.dp
        val isSplit = ui.mode == EmberMode.SPLIT_SCREEN

        if (ui.hudHidden) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(10.dp),
                contentAlignment = Alignment.TopEnd,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 32.dp)
                        .background(EmberPalette.Dark.copy(alpha = 0.28f))
                        .clickable(role = Role.Button, onClick = onToggleHudHidden)
                        .semantics { contentDescription = "Show HUD" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("HUD", fontFamily = BarlowCondensed, fontSize = 11.sp, color = EmberPalette.Cream.copy(alpha = 0.55f))
                }
            }
            return@BoxWithConstraints
        }

        // Optional upper-viewport drag look-around (never blocks bottom pedals or steering)
        if (!isReplay && ui.settings.lookAroundEnabled && !isSplit) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.55f)
                    .align(Alignment.TopCenter)
                    .pointerInput(ui.settings.lookAroundEnabled, ui.settings.lookAroundAutoRecenter) {
                        detectDragGestures(
                            onDrag = { _, dragAmount -> onAdjustLookYaw(dragAmount.x * 0.26f) },
                            onDragEnd = { onReleaseLookYaw() },
                            onDragCancel = { onReleaseLookYaw() },
                        )
                    },
            )
        }

        // Crisp floating 3D-projected player & rival name tags (never intercepts touch)
        if (nameTags.isNotEmpty() && !isSplit) {
            EmberCarNameTagsOverlay(nameTags = nameTags)
        }

        // Subtle cracked-windshield fracture lines when vehicle health drops below 58%
        if (ui.crackedWindshield && !isSplit && !isReplay) {
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val crackColor = Color.White.copy(alpha = 0.28f)
                val cx = w * 0.22f
                val cy = h * 0.19f
                val rays = listOf(
                    Offset(cx + w * 0.08f, cy + h * 0.16f),
                    Offset(cx - w * 0.14f, cy + h * 0.12f),
                    Offset(cx + w * 0.16f, cy - h * 0.04f),
                    Offset(cx + w * 0.03f, cy - h * 0.14f),
                    Offset(cx - w * 0.08f, cy + h * 0.26f),
                )
                for (end in rays) {
                    drawLine(crackColor, Offset(cx, cy), end, strokeWidth = 1.6f)
                }
                drawCircle(crackColor, radius = 28f, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f))
            }
        }

        // Subtle screen-edge crash vignette flash (suppressed under reducedMotion / reducedFlashes)
        if (ui.crashFlash > 0.02f && !ui.settings.reducedMotion && !ui.settings.reducedFlashes) {
            val edgeAlpha = (ui.crashFlash * 0.42f).coerceIn(0f, 0.42f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Transparent, Color(0xFFFF3A18).copy(alpha = edgeAlpha)),
                            radius = if (isLandscape) 1250f else 950f,
                        ),
                    ),
            )
        }

        // Light top & bottom gradient scrims keeping road & ground shadows unobstructed
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLandscape) 86.dp else 132.dp)
                .background(Brush.verticalGradient(listOf(Color(0x5E04101C), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLandscape) 106.dp else 142.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x4607111E)))),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
        val progressCanvas: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = when {
                            ui.isFinishReplay -> "FINISH REPLAY · ${(ui.customTrackName ?: track.name).uppercase()}"
                            isReplay -> "REPLAY · ${(ui.customTrackName ?: track.name).uppercase()}"
                            ui.isOnlineSprint -> "${track.name.uppercase()} · ONLINE"
                            ui.laps > 1 -> "${(ui.customTrackName ?: track.name).uppercase()} · LAP ${ui.currentLap}/${ui.laps}"
                            else -> (ui.customTrackName ?: track.name).uppercase()
                        },
                        fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Cream,
                    )
                    Text(
                        text = when {
                            ui.mode == EmberMode.ENDURANCE -> "ENDURANCE · #${ui.settings.enduranceSeed}"
                            ui.mode == EmberMode.LONG_DRIVE -> "LONG DRIVE · ${ui.longDriveDistM} M"
                            ui.mode == EmberMode.OPEN_ROAM -> "FREE ROAM · ★ ${ui.collectiblesPicked}"
                            else -> "${ui.remainingMeters} M"
                        },
                        fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Cream,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
                    val yMid = size.height / 2f
                    drawLine(Color(0xBC181F28), Offset(0f, yMid), Offset(size.width, yMid), strokeWidth = 5f)
                    val playerMarker = ui.progressMarkers.firstOrNull { it.isPlayer }
                    if (playerMarker != null) {
                        drawLine(EmberPalette.Amber, Offset(0f, yMid), Offset(size.width * playerMarker.fraction.coerceIn(0f, 1f), yMid), strokeWidth = 5f)
                    }
                    ui.ghostProgress?.let { gp ->
                        drawCircle(Color(0xFF9DE3F7), radius = 5.5f, center = Offset(size.width * gp.coerceIn(0f, 1f), yMid))
                    }
                    for (m in ui.progressMarkers) {
                        val cx = size.width * m.fraction.coerceIn(0f, 1f)
                        drawCircle(EmberPalette.Ink, radius = if (m.isPlayer) 7f else 4.8f, center = Offset(cx, yMid))
                        drawCircle(if (m.isPlayer) EmberPalette.Amber else EmberPalette.Cream, radius = if (m.isPlayer) 5f else 3.4f, center = Offset(cx, yMid))
                    }
                }
            }
        }

        val topActionsRow: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 5.dp)) {
                if (ui.canRewind) {
                    EmberHudCircleButton(desc = "Rewind last crash", onClick = onRewind) {
                        Text("<<${ui.rewindsLeft}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber)
                    }
                }
                EmberHudCircleButton(desc = if (ui.settings.sound) "Mute audio" else "Unmute audio", onClick = onToggleSound) {
                    Text(if (ui.settings.sound) "VOL" else "MUTE", fontFamily = BarlowCondensed, fontSize = 12.sp, color = if (ui.settings.sound) EmberPalette.Cream else EmberPalette.BrakePeach)
                }
                if (ui.settings.localMusicTracks.isNotEmpty() && !isReplay) {
                    EmberHudCircleButton(desc = "Next song", onClick = onNextTrack) {
                        Text("♪>>", fontFamily = BarlowCondensed, fontSize = 12.sp, color = EmberPalette.Amber)
                    }
                }
                EmberHudCircleButton(desc = "Cycle camera angle", onClick = onCycleCam) {
                    val camShort = when (ui.settings.cameraMode) {
                        "CLOSE" -> "NEAR"
                        "FAR" -> "FAR"
                        "COCKPIT" -> "COCK"
                        "HOOD" -> "HOOD"
                        "BUMPER" -> "BUMP"
                        else -> ui.settings.cameraMode.take(4)
                    }
                    Text(camShort, fontFamily = BarlowCondensed, fontSize = 12.sp, color = EmberPalette.Amber)
                }
                if (!isReplay) {
                    EmberTouchPedal(
                        buttonId = "look_back",
                        label = "LOOK",
                        subLabel = null,
                        held = ui.lookBackHeld,
                        accentColor = EmberPalette.Cream,
                        sizeDp = 44.dp,
                        controlState = controlState,
                        opacity = tl.opacity,
                    )
                }
                EmberHudCircleButton(desc = "Hide HUD overlay", onClick = onToggleHudHidden) {
                    Text("HUD", fontFamily = BarlowCondensed, fontSize = 11.sp, color = EmberPalette.Cream)
                }
                if (ui.isFinishReplay) {
                    EmberSlantedTab("SKIP >>", selected = true, onClick = onSkipFinishReplay, modifier = Modifier.height(48.dp))
                } else if (isReplay || ui.mode == EmberMode.OPEN_ROAM || ui.mode == EmberMode.LONG_DRIVE) {
                    EmberHudCircleButton(desc = "Exit session", onClick = onExitFreeRoamOrReplay) {
                        Text("END", fontFamily = BarlowCondensed, fontSize = 12.sp, color = EmberPalette.BrakePeach)
                    }
                } else {
                    EmberHudCircleButton(desc = "Pause race", onClick = onPause) {
                        Text("II", fontFamily = BarlowCondensed, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = EmberPalette.Cream)
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (isLandscape) 6.dp else 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.88f)).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .background(if (ui.mode == EmberMode.POLICE_CHASE && ui.bustedPct > 20) Color(0xFF288CFF) else EmberPalette.Red)
                            .padding(horizontal = if (isLandscape) 10.dp else 12.dp, vertical = if (isLandscape) 4.dp else 6.dp),
                    ) {
                        Text(
                            text = when {
                                ui.isLanSession && ui.lanRole == EmberLanRole.SPECTATOR -> "WATCHING"
                                ui.mode == EmberMode.STUNT_TRIAL -> "STUNT"
                                ui.mode == EmberMode.DUEL -> "P${ui.duelPlayer}"
                                ui.mode == EmberMode.COOP_RELAY -> "LEG ${ui.relayLeg}/2"
                                ui.mode == EmberMode.SPECTATE_SABOTAGE -> "SPECTATE · CAR ${ui.spectateFocusCarIndex + 1}"
                                ui.mode == EmberMode.TIME -> if (ui.isTotdRun) "DAILY" else "TIME"
                                ui.mode == EmberMode.DRIFT -> "${ui.driftScore} PTS"
                                ui.mode == EmberMode.ELIMINATION -> "${ui.place}/${ui.totalCars} · ${ui.elimCountdownSec ?: 15}s"
                                ui.mode == EmberMode.POLICE_CHASE -> "${ui.pursuitPhase.label} ${"★".repeat(ui.pursuitHeat.coerceIn(0, 5))}"
                                ui.mode == EmberMode.COP_VS_RACER -> "BUST ${ui.copBustedCount}/${ui.copTargetCount}"
                                ui.mode == EmberMode.BATTLE -> "${ui.place}/${ui.totalCars} · KO ${ui.takedowns}"
                                ui.mode == EmberMode.DEMOLITION -> "WRECK ${ui.demolitionScore} · KO ${ui.takedowns}"
                                ui.mode == EmberMode.TANDEM_DRIFT -> "TANDEM ${ui.tandemScore}"
                                ui.mode == EmberMode.TRAFFIC_RUSH -> "RUSH ${"%.0f".format(ui.trafficRushSec)}s"
                                ui.mode == EmberMode.TIME_BOMB -> "BOMB ${"%.1f".format(ui.timeBombSec)}s"
                                ui.mode == EmberMode.BOSS_RACE -> "BOSS ${ui.place}/2"
                                ui.mode == EmberMode.OPEN_ROAM -> "ROAM"
                                ui.mode == EmberMode.LONG_DRIVE -> "CRUISE"
                                ui.mode == EmberMode.ENDURANCE -> "⏳ ${"%.1f".format(ui.enduranceClockSec)}s"
                                else -> "${ui.place} / ${ui.totalCars}"
                            },
                            fontFamily = BarlowCondensed,
                            fontSize = if (isLandscape) 18.sp else 21.sp,
                            fontStyle = FontStyle.Italic,
                            color = EmberPalette.Cream,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = EmberEngine.formatLapMillis(ui.clockMillis),
                        fontFamily = BarlowCondensed,
                        fontSize = if (isLandscape) 19.sp else 22.sp,
                        color = EmberPalette.Cream,
                    )
                }

                if (isLandscape) {
                    progressCanvas(Modifier.weight(1f).padding(horizontal = 16.dp))
                    topActionsRow()
                }
            }

            if (!isLandscape) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    topActionsRow()
                }
                Spacer(Modifier.height(6.dp))
                progressCanvas(Modifier.fillMaxWidth().padding(horizontal = 4.dp))
            }

            // Telemetry Strip: Car Health, Tyres, Fuel + Drafting + Stars + Drift
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ui.settings.simWearEnabled || ui.mode == EmberMode.BATTLE || ui.mode == EmberMode.POLICE_CHASE) {
                    Text(
                        "HP ${ui.healthPct}% · TYRE ${ui.tyrePct}% · FUEL ${ui.fuelPct}%",
                        fontFamily = BarlowCondensed, fontSize = 13.sp,
                        color = if (ui.healthPct < 45 || ui.fuelPct < 25) EmberPalette.BrakePeach else EmberPalette.Cream,
                        modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.78f)).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (ui.isDrafting) {
                    Text("DRAFTING +SPD", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF9CE8FF), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.driftScore > 0 && ui.mode != EmberMode.DRIFT) {
                    Text("DRIFT ${ui.driftScore}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber, modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.cleanCornerExits > 0) {
                    Text("EXIT BOOST x${ui.cleanCornerExits}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber, modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.splitDeltaText != null) {
                    Text(
                        text = "SPLIT ${ui.splitDeltaText}",
                        fontFamily = BarlowCondensed,
                        fontSize = 14.sp,
                        color = if (ui.splitDeltaAhead) Color(0xFF7BE89E) else EmberPalette.BrakePeach,
                        modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.88f)).border(1.dp, if (ui.splitDeltaAhead) Color(0xFF7BE89E) else EmberPalette.BrakePeach).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (ui.collectiblesPicked > 0 && ui.mode != EmberMode.OPEN_ROAM) {
                    Text("★ ${ui.collectiblesPicked}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFFD43B), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.mode == EmberMode.ENDURANCE) {
                    Text("DIST ${ui.enduranceDistM}M · CLEAN ${ui.enduranceCleanSectors}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber, modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.comboMult > 1 || ui.comboPoints > 0) {
                    Text("COMBO x${ui.comboMult} · ${ui.comboPoints}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFFD43B), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.88f)).border(1.dp, EmberPalette.Amber).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.engineOverheated) {
                    Text("ENGINE HOT!", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFF7A66), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.90f)).border(1.dp, EmberPalette.Red).padding(horizontal = 6.dp, vertical = 2.dp))
                } else if (ui.engineTemp > 0.65f) {
                    Text("TEMP ${(ui.engineTemp * 100).toInt()}%", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber, modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.tyrePunctured) {
                    Text("FLAT TYRE · PIT", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFF944D), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.90f)).border(1.dp, EmberPalette.Amber).padding(horizontal = 6.dp, vertical = 2.dp))
                }
                if (ui.pursuitPhase != EmberPursuitPhase.PATROL) {
                    val stars = "★".repeat(ui.pursuitHeat.coerceIn(0, 5)) + "☆".repeat((5 - ui.pursuitHeat.coerceIn(0, 5)))
                    val pText = when {
                        ui.pursuitPhase == EmberPursuitPhase.COOLDOWN && ui.heliSpotlightLock -> "$stars · HELI LOCK!"
                        ui.pursuitPhase == EmberPursuitPhase.COOLDOWN -> "$stars · EVADE ${"%.1f".format(ui.pursuitCooldownSec)}s"
                        ui.spikeStripAhead -> "$stars · SPIKE STRIP"
                        ui.pursuitPhase == EmberPursuitPhase.ROADBLOCK -> "$stars · ROADBLOCK"
                        ui.heliActive -> "$stars · CHOPPER"
                        else -> "$stars (${ui.bustedPct}% PIN)"
                    }
                    Text(pText, fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF8CC4FF), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.88f)).border(1.dp, Color(0xFF288CFF)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }

            // Long Drive Fork Banner + Viewpoint Notification + One-Tap Impromptu Street Duel Bar
            if (ui.longDriveFork != null) {
                val fk = ui.longDriveFork
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().background(EmberPalette.Dark.copy(alpha = 0.90f)).border(1.dp, EmberPalette.Amber).padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("<< STEER LEFT: ${fk.leftBranch.label} (${fk.leftBranch.surfaceHint})", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber)
                    Text("RIGHT: ${fk.rightBranch.label} (${fk.rightBranch.surfaceHint}) >>", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF9CE8FF))
                }
            }
            if (ui.activeViewpointNote != null) {
                Spacer(Modifier.height(4.dp))
                Text(ui.activeViewpointNote, fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF7BE89E), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.90f)).border(1.dp, Color(0xFF66D19E)).padding(horizontal = 8.dp, vertical = 3.dp))
            }
            if (ui.roamDuelActive && ui.roamDuelRivalName != null) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.90f)).border(1.dp, if (ui.roamDuelSuspended) Color(0xFF288CFF) else EmberPalette.Red).padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val gapStr = if (ui.roamDuelLeadM >= 0f) "+${ui.roamDuelLeadM.toInt()}m" else "${ui.roamDuelLeadM.toInt()}m"
                    Text("DUEL vs ${ui.roamDuelRivalName.uppercase()} · $gapStr / 150m", fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Cream)
                    if (ui.roamDuelSuspended) {
                        Text("REJOIN ROUTE", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF8CC4FF))
                    } else if (ui.roamDuelHoldSec > 0.05f) {
                        Text("HOLD ${"%.1f".format(ui.roamDuelHoldSec)}/2.0s", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF7BE89E))
                    }
                }
            } else if (!isReplay && ui.nearbyRoamDuelRival != null) {
                Spacer(Modifier.height(4.dp))
                EmberSlantedTab("⚔ CHALLENGE ${ui.nearbyRoamDuelRival.uppercase()} TO STREET DUEL >>", selected = true, onClick = onTriggerRoamDuel, modifier = Modifier.height(34.dp))
            }
            if (ui.isLanSession && ui.lanRole == EmberLanRole.SPECTATOR) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.90f)).border(1.dp, Color(0xFF9CE8FF)).padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("WATCHING LIVE", fontFamily = BarlowCondensed, fontSize = 14.sp, color = Color(0xFF9CE8FF))
                    EmberSlantedTab("EXIT", selected = false, onClick = onExitLan, modifier = Modifier.height(28.dp))
                }
            } else if (ui.isLanSession && ui.lanMatchMode == EmberLanMatchMode.LAN_ROAM_DUEL) {
                Spacer(Modifier.height(4.dp))
                if (ui.lanIncomingDuelFrom != null) {
                    Row(
                        modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.92f)).border(1.dp, EmberPalette.Amber).padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${ui.lanIncomingDuelFrom.uppercase()} CHALLENGED YOU!", fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Amber)
                        EmberSlantedTab("ACCEPT", selected = true, onClick = { onRespondLanDuel(true) }, modifier = Modifier.height(30.dp))
                        EmberSlantedTab("DECLINE", selected = false, onClick = { onRespondLanDuel(false) }, modifier = Modifier.height(30.dp))
                    }
                } else if (!ui.lanPrivateDuelAccepted) {
                    EmberSlantedTab("⚔ CHALLENGE ${(ui.lanPeerName ?: "FRIEND").uppercase()} >>", selected = true, onClick = onSendLanDuel, modifier = Modifier.height(32.dp))
                } else {
                    Text("DUEL LIVE VS ${(ui.lanPeerName ?: "FRIEND").uppercase()}!", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFF66D19E), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.88f)).padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }

            // Rally Pace Notes Card + Upcoming Curve Warning Banner + Road Feature Callout
            val paceCall = ui.activePaceCall
            val warn = ui.turnWarning
            val featAlert = ui.activeCallout ?: ui.activeFeatureAlert
            if (paceCall != null || warn != null || featAlert != null) {
                Spacer(Modifier.height(if (isLandscape) 4.dp else 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (paceCall != null) {
                        val badgeCol = Color(paceCall.severity.badgeColorHex)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier
                                    .background(hudPanelBg)
                                    .border(2.dp, badgeCol)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (paceCall.severity == com.duelarena.core.EmberPaceSeverity.CREST || paceCall.severity == com.duelarena.core.EmberPaceSeverity.JUMP) "▲" else if (paceCall.turnRight) "↱" else "↰",
                                    fontFamily = BarlowCondensed,
                                    fontSize = 20.sp,
                                    color = badgeCol,
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = paceCall.callText,
                                    fontFamily = BarlowCondensed,
                                    fontSize = 17.sp,
                                    color = EmberPalette.Cream,
                                )
                            }
                            if (ui.settings.subtitlesEnabled && ui.subtitleText != null && !isReplay) {
                                Text(
                                    text = ui.subtitleText,
                                    fontFamily = BarlowCondensed,
                                    fontSize = 13.sp,
                                    color = EmberPalette.Cream,
                                    modifier = Modifier.background(hudPanelBg).padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (warn != null && paceCall == null) {
                        val accent = if (warn.urgent) EmberPalette.BrakePeach else EmberPalette.Amber
                        Row(
                            modifier = Modifier
                                .background(EmberPalette.Dark.copy(alpha = 0.88f))
                                .then(if (warn.driftPrompt) Modifier.border(1.dp, accent.copy(alpha = 0.75f)) else Modifier)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val arrow = if (warn.turnRight) ">" else "<"
                            val dist = if (warn.isNow) "NOW" else "${warn.distanceMeters} M"
                            Text(
                                text = if (warn.driftPrompt) "$arrow  TURN + TAP BRAKE · $dist" else "$arrow  $dist",
                                fontFamily = BarlowCondensed,
                                fontSize = if (warn.driftPrompt) 16.sp else 18.sp,
                                color = accent,
                            )
                        }
                    }
                    if (featAlert != null) {
                        val isBoost = featAlert.contains("NITRO") || featAlert.contains("AIRTIME") || featAlert.contains("STAR") || featAlert.contains("EXIT BOOST") || featAlert.contains("CLEAN LANDING") || featAlert.contains("LAUNCH") || featAlert.contains("REPAIR") || featAlert.contains("BUSTED")
                        val isWarn = featAlert.contains("BARRIER") || featAlert.contains("BUST") || featAlert.contains("ELIM") || featAlert.contains("ROUGH") || featAlert.contains("HOT")
                        Box(
                            modifier = Modifier
                                .widthIn(max = if (isLandscape) 248.dp else 300.dp)
                                .background(EmberPalette.Dark.copy(alpha = 0.88f))
                                .border(1.dp, if (isWarn) EmberPalette.Red else if (isBoost) EmberPalette.Amber else Color(0xFF70AEC4))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = featAlert,
                                fontFamily = BarlowCondensed,
                                fontSize = 13.sp,
                                maxLines = 1,
                                color = if (isWarn) EmberPalette.BrakePeach else if (isBoost) EmberPalette.Amber else Color(0xFF9CE8FF),
                            )
                        }
                    }
                }
            }
        }

        // Split-Screen Player 2 Upper Touch Pad
        if (isSplit && !isReplay) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(top = if (isLandscape) 64.dp else 118.dp, start = 14.dp, end = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmberTouchPedal("p2_left", "<", null, ui.p2LeftHeld, EmberPalette.Cream, 54.dp, controlState)
                    EmberTouchPedal("p2_right", ">", null, ui.p2RightHeld, EmberPalette.Cream, 54.dp, controlState)
                }
                Text("P2 · ${ui.p2SpeedKmh} KM/H", fontFamily = BarlowCondensed, fontSize = 18.sp, color = EmberPalette.Amber, modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.8f)).padding(horizontal = 8.dp, vertical = 3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmberTouchPedal("p2_brake", "(!)", null, ui.p2BrakeHeld, EmberPalette.BrakePeach, 52.dp, controlState)
                    EmberTouchPedal("p2_boost", "⚡", null, ui.p2BoostHeld, EmberPalette.Amber, 54.dp, controlState, ringFraction = ui.p2Nitro)
                }
            }
        }

        // Countdown 3 - 2 - 1 Overlay (tap skips pre-grid camera sweep cleanly)
        if (ui.countdownSec > 0f && !isReplay) {
            val digit = ceil(ui.countdownSec.toDouble()).toInt().coerceAtLeast(1)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(EmberPalette.Dark.copy(alpha = 0.86f))
                    .border(2.dp, EmberPalette.Red)
                    .clickable(onClick = onSkipIntro)
                    .padding(horizontal = 36.dp, vertical = 14.dp),
            ) {
                Text(
                    text = digit.toString(),
                    fontFamily = BarlowCondensed,
                    fontSize = 64.sp,
                    fontStyle = FontStyle.Italic,
                    color = EmberPalette.Cream,
                )
            }
        }

        // Speedometer, Gear Indicator & Nitro Meter: sits cleanly below the rear license plate & between bottom pedals
        val speedSizeScale = when (tl.speedoSize) { 0 -> 0.84f; 2 -> 1.18f; else -> 1.0f }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isLandscape) 6.dp else 86.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${ui.speedKmh}",
                    fontFamily = BarlowCondensed,
                    fontSize = ((if (isLandscape) 34 else 52) * speedSizeScale).sp,
                    fontStyle = FontStyle.Italic,
                    color = Color(0xFFFFFAF0),
                    lineHeight = ((if (isLandscape) 32 else 50) * speedSizeScale).sp,
                )
                Spacer(Modifier.width(5.dp))
                Row(
                    modifier = Modifier.padding(bottom = if (isLandscape) 3.dp else 6.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "KM/H",
                        fontFamily = BarlowCondensed,
                        fontSize = if (isLandscape) 12.sp else 16.sp,
                        color = EmberPalette.Cream,
                    )
                    Text(
                        text = "${if (ui.manualShiftActive) "M" else "G"}${ui.gear}",
                        fontFamily = BarlowCondensed,
                        fontSize = if (isLandscape) 12.sp else 14.sp,
                        color = EmberPalette.Amber,
                    )
                }
            }
            // 14-Segment Nitro Boost Meter (flares warm amber on Exit Boost award)
            val flareActive = ui.exitBoostFlare > 0.05f
            Row(
                modifier = if (flareActive) {
                    Modifier.border(1.5.dp, EmberPalette.Amber).background(EmberPalette.Amber.copy(alpha = 0.25f * ui.exitBoostFlare)).padding(horizontal = 4.dp, vertical = 2.dp)
                } else Modifier,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val segW = if (isLandscape) 8.dp else 10.dp
                for (i in 0 until 14) {
                    val threshold = (i + 1) / 14f
                    val filled = ui.nitro >= threshold - 0.04f
                    val col = when {
                        !filled -> Color(0x4DFFF0DB)
                        flareActive -> Color(0xFFFFE680)
                        i >= 11 -> EmberPalette.Red
                        i >= 8 -> EmberPalette.Amber
                        else -> EmberPalette.Cream
                    }
                    Box(Modifier.size(width = segW, height = 6.dp).background(col))
                }
            }
            if (ui.settings.tiltEnabled) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .background(EmberPalette.Dark.copy(alpha = 0.85f))
                        .border(1.dp, EmberPalette.Amber)
                        .clickable { onRecentreTilt() }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text("RECENTRE TILT", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber)
                }
            }
        }

        // Bottom Multi-Touch Controls (Virtual Analogue Stick + Mirrorable Buttons + Handbrake + Manual Shift)
        val rawPedalDp = (if (compactLandscape) 60f else 68f) * tl.scale
        val mainPedalSize = rawPedalDp.coerceIn(48f, 92f).dp
        val isAnalogStickPreset = ui.settings.controlPreset == EmberControlPreset.ANALOGUE_STICK.name
        val showHandbrake = ui.mode == EmberMode.RALLY || ui.mode == EmberMode.DRIFT || ui.mode == EmberMode.OFFROAD || ui.mode == EmberMode.OPEN_ROAM

        val steerPad: @Composable () -> Unit = {
            if (isAnalogStickPreset) {
                EmberTouchAnalogueStick(
                    steerValue = ui.analogSteerVal,
                    sizeDp = (mainPedalSize * 1.95f),
                    opacity = tl.opacity,
                    controlState = controlState,
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    EmberTouchPedal(
                        buttonId = "left",
                        label = "<",
                        subLabel = null,
                        held = ui.leftHeld,
                        accentColor = EmberPalette.Cream,
                        sizeDp = mainPedalSize,
                        controlState = controlState,
                        opacity = tl.opacity,
                    )
                    EmberTouchPedal(
                        buttonId = "right",
                        label = ">",
                        subLabel = null,
                        held = ui.rightHeld,
                        accentColor = EmberPalette.Cream,
                        sizeDp = mainPedalSize,
                        controlState = controlState,
                        opacity = tl.opacity,
                    )
                }
            }
        }

        val actionPedals: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                if (ui.manualShiftActive) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        EmberSlantedTab("UP", selected = false, onClick = { controlState.triggerShift(up = true) }, modifier = Modifier.size(width = 48.dp, height = 34.dp))
                        EmberSlantedTab("DN", selected = false, onClick = { controlState.triggerShift(up = false) }, modifier = Modifier.size(width = 48.dp, height = 34.dp))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (showHandbrake) {
                        EmberTouchPedal(
                            buttonId = "handbrake",
                            label = "HB",
                            subLabel = null,
                            held = ui.handbrakeHeld,
                            accentColor = EmberPalette.Amber,
                            sizeDp = 50.dp,
                            controlState = controlState,
                            opacity = tl.opacity,
                        )
                    }
                    EmberTouchPedal(
                        buttonId = "brake",
                        label = "(!)",
                        subLabel = "BRAKE",
                        held = ui.brakeHeld,
                        accentColor = EmberPalette.BrakePeach,
                        sizeDp = (rawPedalDp * 0.94f).coerceIn(48f, 88f).dp,
                        controlState = controlState,
                        opacity = tl.opacity,
                    )
                }
                if (ui.abilitiesEnabled || ui.mode != EmberMode.RALLY || !ui.settings.autoThrottle) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (ui.abilitiesEnabled) {
                            val abReady = ui.abilityCooldownSec <= 0
                            val abAccent = Color(ui.abilityAccentHex)
                            EmberTouchPedal(
                                buttonId = "ability",
                                label = when {
                                    ui.abilityActiveSec > 0f -> "ON"
                                    abReady -> "★"
                                    else -> "${ui.abilityCooldownSec}s"
                                },
                                subLabel = ui.abilityShortName,
                                held = ui.abilityHeld || ui.abilityActiveSec > 0f,
                                accentColor = if (abReady || ui.abilityActiveSec > 0f) abAccent else Color(0xFF7A8594),
                                sizeDp = (rawPedalDp * 0.84f).coerceIn(48f, 76f).dp,
                                controlState = controlState,
                                ringFraction = ui.abilityReadyFrac,
                                opacity = tl.opacity,
                            )
                        }
                        if (ui.mode != EmberMode.RALLY) {
                            EmberTouchPedal(
                                buttonId = "boost",
                                label = "⚡",
                                subLabel = "BOOST",
                                held = ui.isBoosting || ui.boostHeld,
                                accentColor = EmberPalette.Amber,
                                sizeDp = if (ui.settings.autoThrottle) mainPedalSize else (rawPedalDp * 0.86f).coerceIn(48f, 82f).dp,
                                controlState = controlState,
                                ringFraction = ui.nitro,
                                opacity = tl.opacity,
                            )
                        }
                        if (!ui.settings.autoThrottle) {
                            EmberTouchPedal(
                                buttonId = "gas",
                                label = "///",
                                subLabel = "GAS",
                                held = ui.gasHeld,
                                accentColor = EmberPalette.Cream,
                                sizeDp = mainPedalSize,
                                controlState = controlState,
                                opacity = tl.opacity,
                            )
                        }
                    }
                }
            }
        }

        if (isReplay && !ui.isFinishReplay) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(hudPanelBg)
                    .border(1.dp, EmberPalette.Amber.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Slider(
                    value = ui.replayProgressFrac,
                    onValueChange = onSeekReplay,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = EmberPalette.Amber, activeTrackColor = EmberPalette.Red),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EmberSlantedTab(if (ui.replayPaused) "PLAY" else "PAUSE", selected = ui.replayPaused, onClick = onToggleReplayPause, modifier = Modifier.weight(1f).height(34.dp))
                    EmberSlantedTab("${ui.replaySpeed}x", selected = ui.replaySpeed != 1f, onClick = onCycleReplaySpeed, modifier = Modifier.weight(0.8f).height(34.dp))
                    EmberSlantedTab(ui.replayCamMode.label, selected = true, onClick = onCycleReplayCam, modifier = Modifier.weight(1.3f).height(34.dp))
                    EmberSlantedTab("PHOTO", selected = false, onClick = onOpenPhotoFromReplay, modifier = Modifier.weight(0.9f).height(34.dp))
                    EmberSlantedTab("HIDE", selected = false, onClick = onToggleHudHidden, modifier = Modifier.weight(0.8f).height(34.dp))
                    EmberSlantedTab("EXIT", selected = false, onClick = onExitFreeRoamOrReplay, modifier = Modifier.weight(0.8f).height(34.dp))
                }
            }
        } else if (!isReplay && ui.mode == EmberMode.SPECTATE_SABOTAGE) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(EmberPalette.Dark.copy(alpha = 0.90f))
                    .border(1.dp, EmberPalette.Amber.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    EmberSlantedTab("<< PREV CAM", selected = false, onClick = { onCycleSpectateCar(-1) }, modifier = Modifier.height(34.dp))
                    Text(
                        if (ui.sabotageCooldownSec > 0) "VOTE READY IN ${ui.sabotageCooldownSec}s" else "SABOTAGE VOTE READY!",
                        fontFamily = BarlowCondensed,
                        fontSize = 15.sp,
                        color = if (ui.sabotageCooldownSec > 0) EmberPalette.CreamSoft else EmberPalette.Amber,
                    )
                    EmberSlantedTab("NEXT CAM >>", selected = false, onClick = { onCycleSpectateCar(1) }, modifier = Modifier.height(34.dp))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EmberSabotageKind.entries.forEach { kind ->
                        EmberSlantedTab(
                            label = kind.label,
                            selected = ui.sabotageCooldownSec == 0,
                            onClick = { onTriggerSabotage(kind) },
                            modifier = Modifier.weight(1f).height(42.dp),
                        )
                    }
                }
            }
        } else if (!isReplay && !(ui.isLanSession && ui.lanRole == EmberLanRole.SPECTATOR)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                if (ui.settings.mirroredControls) {
                    actionPedals()
                    steerPad()
                } else {
                    steerPad()
                    actionPedals()
                }
            }
        }
        }
    }
}

@Composable
private fun EmberTouchAnalogueStick(
    steerValue: Float,
    sizeDp: Dp,
    opacity: Float,
    controlState: EmberControlState,
) {
    val alpha = opacity.coerceIn(0.45f, 1.0f)
    Box(
        modifier = Modifier
            .size(width = sizeDp, height = (sizeDp * 0.54f).coerceAtLeast(56.dp))
            .clip(CircleShape)
            .background(EmberPalette.Dark.copy(alpha = 0.80f * alpha))
            .border(2.dp, EmberPalette.Cream.copy(alpha = 0.72f * alpha), CircleShape)
            .semantics { contentDescription = "Analogue steering slider" }
            .pointerInput("analog_stick") {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        for (change in event.changes) {
                            val pid = change.id.value.toInt()
                            if (change.changedToDownIgnoreConsumed() || change.pressed) {
                                val norm = ((change.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                                controlState.setAnalogStick(pid, active = true, xNorm = norm)
                                change.consume()
                            } else if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                controlState.setAnalogStick(pid, active = false, xNorm = 0f)
                                change.consume()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val puckOffsetDp = ((sizeDp.value * 0.34f) * steerValue.coerceIn(-1f, 1f)).dp
        Box(
            modifier = Modifier
                .offset(x = puckOffsetDp)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (kotlin.math.abs(steerValue) > 0.1f) EmberPalette.Amber else EmberPalette.Cream.copy(alpha = 0.88f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("< >", fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Ink)
        }
    }
}

@Composable
private fun EmberTouchPedal(
    buttonId: String,
    label: String,
    subLabel: String?,
    held: Boolean,
    accentColor: Color,
    sizeDp: Dp,
    controlState: EmberControlState,
    ringFraction: Float? = null,
    opacity: Float = 0.88f,
) {
    val aMult = opacity.coerceIn(0.45f, 1.0f)
    val bg = if (held) accentColor else EmberPalette.Dark.copy(alpha = 0.80f * aMult)
    val fg = if (held) EmberPalette.Ink else accentColor.copy(alpha = aMult)

    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(bg)
            .semantics {
                contentDescription = subLabel ?: when (buttonId) {
                    "left" -> "Steer left"
                    "right" -> "Steer right"
                    "handbrake" -> "Handbrake"
                    "look_back" -> "Look back"
                    else -> buttonId
                }
            }
            .pointerInput(buttonId) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        for (change in event.changes) {
                            if (change.changedToDownIgnoreConsumed()) {
                                controlState.setTouchButton(buttonId, change.id.value.toInt(), true)
                                change.consume()
                            } else if (change.changedToUpIgnoreConsumed()) {
                                controlState.setTouchButton(buttonId, change.id.value.toInt(), false)
                                change.consume()
                            } else if (!change.pressed) {
                                controlState.setTouchButton(buttonId, change.id.value.toInt(), false)
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = accentColor.copy(alpha = if (held) 1f else 0.78f),
                style = Stroke(width = 4.5f),
            )
            if (ringFraction != null) {
                drawArc(
                    color = if (held) EmberPalette.Ink else EmberPalette.Amber,
                    startAngle = -90f,
                    sweepAngle = 360f * ringFraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(7f, 7f),
                    size = androidx.compose.ui.geometry.Size(size.width - 14f, size.height - 14f),
                    style = Stroke(width = 5f, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                fontFamily = BarlowCondensed,
                fontSize = if (subLabel == null && label.length >= 3) 13.sp else if (subLabel == null) 28.sp else 18.sp,
                color = fg,
                lineHeight = 16.sp,
                maxLines = 1,
                softWrap = false,
            )
            if (subLabel != null) {
                Text(
                    text = subLabel,
                    fontFamily = BarlowCondensed,
                    fontSize = 13.sp,
                    color = fg,
                    lineHeight = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun EmberHudCircleButton(
    desc: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(EmberPalette.Dark.copy(alpha = 0.85f))
            .border(1.dp, EmberPalette.Cream.copy(alpha = 0.4f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun EmberControlsDialog(
    ui: EmberHudUiState,
    orientationMode: String,
    onCycleOrientation: () -> Unit,
    onCycleControlPreset: () -> Unit,
    onCycleTrafficDensity: () -> Unit,
    onCyclePatrolAggression: () -> Unit,
    onCycleCamera: () -> Unit,
    onOpenTouchEditor: () -> Unit,
    onUpdate: ((EmberSettings) -> EmberSettings) -> Unit,
    onRecentreTilt: () -> Unit,
    onPickLocalSongs: () -> Unit,
    onToggleMusicSource: (Boolean) -> Unit,
    onSelectTrack: (Int) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onClearTracks: () -> Unit,
    onSaveNamedPlaylist: (String, EmberMusicContext?) -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onDone: () -> Unit,
) {
    val s = ui.settings
    val track = EmberEngine.tracks[ui.trackIndex]
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x9E091321))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .background(Color(0xFC0C1825))
                .border(1.dp, EmberPalette.Cream.copy(alpha = 0.25f))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(EmberPalette.Red))
            Spacer(Modifier.height(12.dp))
            Text(
                text = "${track.name.uppercase()}  /  ${"%.2f".format(track.len / 1000.0)} KM",
                fontFamily = BarlowCondensed,
                fontSize = 16.sp,
                color = EmberPalette.Amber,
            )
            Text(
                text = "DRIVING CONTROLS",
                fontFamily = BarlowCondensed,
                fontSize = 34.sp,
                color = EmberPalette.Cream,
            )
            Spacer(Modifier.height(12.dp))

            EmberSettingRow(
                "Handling Physics",
                if (s.classicHandling) "Original (Classic)" else "Upgraded + Drift",
            ) {
                onUpdate { it.copy(classicHandling = !it.classicHandling) }
            }
            EmberSettingRow("Throttle", if (s.autoThrottle) "Automatic" else "Manual") {
                onUpdate { it.copy(autoThrottle = !it.autoThrottle) }
            }
            EmberSettingRow("Steering Assist", if (s.assist) "On" else "Off") {
                onUpdate { it.copy(assist = !it.assist) }
            }
            EmberSettingRow("Chase Camera", if (s.farCamera) "Far" else "Close") {
                onUpdate { it.copy(farCamera = !it.farCamera) }
            }
            EmberSettingRow(
                "Steering Response",
                listOf("Soft", "Standard", "Quick").getOrElse(s.response) { "Standard" },
            ) {
                onUpdate { it.copy(response = (it.response + 1) % 3) }
            }
            EmberSettingRow("Tilt Steering", if (s.tiltEnabled) "On" else "Off") {
                onUpdate { it.copy(tiltEnabled = !it.tiltEnabled) }
            }
            if (s.tiltEnabled) {
                EmberSettingRow("Calibrate Tilt Neutral", "Recentre") {
                    onRecentreTilt()
                }
            }
            EmberSettingRow("Mirrored Controls", if (s.mirroredControls) "On" else "Off") {
                onUpdate { it.copy(mirroredControls = !it.mirroredControls) }
            }
            EmberSettingRow(
                "Control Preset (Remap)",
                EmberControlPreset.entries.firstOrNull { it.name == s.controlPreset }?.label ?: "Classic Split",
            ) {
                onCycleControlPreset()
            }
            EmberSettingRow(
                "Traffic Density (Preset Rule)",
                EmberTrafficDensity.entries.firstOrNull { it.name == s.trafficDensity }?.label ?: "MEDIUM",
            ) {
                onCycleTrafficDensity()
            }
            EmberSettingRow(
                "Police Patrols (Preset Rule)",
                EmberPatrolAggression.entries.firstOrNull { it.name == s.patrolAggression }?.label ?: "STANDARD",
            ) {
                onCyclePatrolAggression()
            }
            EmberSettingRow("Camera View", s.cameraMode) {
                onCycleCamera()
            }
            EmberSettingRow("Rear-View Mirror", if (s.mirrorEnabled) "On" else "Off") {
                onUpdate { it.copy(mirrorEnabled = !it.mirrorEnabled) }
            }
            EmberSettingRow("Touch Drag Look-Around", if (s.lookAroundEnabled) (if (s.lookAroundAutoRecenter) "Auto Recenter" else "Hold Angle") else "Off") {
                onUpdate {
                    when {
                        !it.lookAroundEnabled -> it.copy(lookAroundEnabled = true, lookAroundAutoRecenter = true)
                        it.lookAroundAutoRecenter -> it.copy(lookAroundAutoRecenter = false)
                        else -> it.copy(lookAroundEnabled = false, lookAroundAutoRecenter = true)
                    }
                }
            }
            EmberSettingRow("Manual Gearbox Shift", if (s.manualShift) "Manual (UP/DN)" else "Automatic") {
                onUpdate { it.copy(manualShift = !it.manualShift) }
            }
            EmberSettingRow(
                "Rally Pace Notes Timing",
                "${EmberPaceLead.entries.firstOrNull { it.name == s.paceNoteLead }?.label ?: "Normal"} (${if (s.paceNotesSpoken) "Spoken" else "Muted"})",
            ) {
                val all = EmberPaceLead.entries
                val next = all[(all.indexOfFirst { it.name == s.paceNoteLead }.coerceAtLeast(0) + 1) % all.size]
                onUpdate { it.copy(paceNoteLead = next.name) }
            }
            EmberSettingRow("Co-Driver Spoken Notes", if (s.paceNotesSpoken) "On" else "Off") {
                onUpdate { it.copy(paceNotesSpoken = !it.paceNotesSpoken) }
            }
            EmberSettingRow("Customize Touch Layout & HUD", "${(s.touchLayout.scale * 100).toInt()}% · EDIT >") {
                onOpenTouchEditor()
            }
            if (s.showAssistNotes) {
                Text(
                    "Steer Response softens quick taps & extends lock on hairpins; Manual Shift adds rev-limit & engine braking; Rear Mirror renders on Medium/High.",
                    fontFamily = DmSans, fontSize = 11.sp, color = EmberPalette.CreamSoft, modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            EmberSettingRow(
                "Graphics Quality",
                EmberQualityTier.entries.firstOrNull { it.name == s.qualityTier }?.label ?: "Medium",
            ) {
                val all = EmberQualityTier.entries
                val next = all[(all.indexOfFirst { it.name == s.qualityTier }.coerceAtLeast(0) + 1) % all.size]
                onUpdate { it.copy(qualityTier = next.name, fps30Cap = next == EmberQualityTier.LOW) }
            }
            EmberSettingRow("Weather", s.weather) {
                val all = EmberWeather.entries
                val next = all[(all.indexOfFirst { it.name == s.weather }.coerceAtLeast(0) + 1) % all.size]
                onUpdate { it.copy(weather = next.name) }
            }
            EmberSettingRow("Time of Day", s.timeOfDay) {
                val all = EmberTimeOfDay.entries
                val next = all[(all.indexOfFirst { it.name == s.timeOfDay }.coerceAtLeast(0) + 1) % all.size]
                onUpdate { it.copy(timeOfDay = next.name) }
            }
            EmberSettingRow("Damage / Tyres / Fuel Sim", if (s.simWearEnabled) "On" else "Off") {
                onUpdate { it.copy(simWearEnabled = !it.simWearEnabled) }
            }
            EmberSettingRow(
                "Colour-Blind Assist",
                EmberColorBlindMode.entries.firstOrNull { it.name == s.colorBlindMode }?.label ?: "Standard",
            ) {
                val all = EmberColorBlindMode.entries
                val next = all[(all.indexOfFirst { it.name == s.colorBlindMode }.coerceAtLeast(0) + 1) % all.size]
                onUpdate { it.copy(colorBlindMode = next.name) }
            }
            EmberSettingRow("Engine Audio SFX", if (s.sound) "On" else "Off") {
                onUpdate { it.copy(sound = !it.sound) }
            }
            EmberSettingRow("Dynamic Music", if (s.musicEnabled) "On" else "Off") {
                onUpdate { it.copy(musicEnabled = !it.musicEnabled) }
            }
            EmberSettingRow("Music Between Races Only", if (s.musicBetweenRacesOnly) "On" else "Off") {
                onUpdate { it.copy(musicBetweenRacesOnly = !it.musicBetweenRacesOnly) }
            }
            EmberSettingRow("Subtitles & Captions", if (s.subtitlesEnabled) "On" else "Off") {
                onUpdate { it.copy(subtitlesEnabled = !it.subtitlesEnabled) }
            }
            EmberSettingRow("High-Contrast HUD", if (s.highContrastHud) "On" else "Off") {
                onUpdate { it.copy(highContrastHud = !it.highContrastHud) }
            }
            EmberSettingRow("Reduced Flashes (No Lightning)", if (s.reducedFlashes) "On" else "Off") {
                onUpdate { it.copy(reducedFlashes = !it.reducedFlashes) }
            }
            EmberSettingRow("Show Assist Descriptions", if (s.showAssistNotes) "On" else "Off") {
                onUpdate { it.copy(showAssistNotes = !it.showAssistNotes) }
            }
            EmberSettingRow("Race Commentator", if (s.commentatorEnabled) "On" else "Off") {
                onUpdate { it.copy(commentatorEnabled = !it.commentatorEnabled) }
            }

            Spacer(Modifier.height(10.dp))
            EmberMusicTransportCard(
                ui = ui,
                showPlaylistItems = true,
                onPickLocalSongs = onPickLocalSongs,
                onToggleMusicSource = onToggleMusicSource,
                onSelectTrack = onSelectTrack,
                onRemoveTrack = onRemoveTrack,
                onClearTracks = onClearTracks,
                onPrevTrack = onPrevTrack,
                onNextTrack = onNextTrack,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
            )
            if (s.localMusicTracks.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    EmberSlantedTab("SAVE -> GARAGE", selected = s.garagePlaylistId.isNotEmpty(), onClick = { onSaveNamedPlaylist("Garage Mix", EmberMusicContext.GARAGE) }, modifier = Modifier.weight(1f).height(32.dp))
                    EmberSlantedTab("SAVE -> RACE", selected = s.racePlaylistId.isNotEmpty(), onClick = { onSaveNamedPlaylist("Race Mix", EmberMusicContext.RACE) }, modifier = Modifier.weight(1f).height(32.dp))
                    EmberSlantedTab("SAVE -> RESULTS", selected = s.resultsPlaylistId.isNotEmpty(), onClick = { onSaveNamedPlaylist("Victory Mix", EmberMusicContext.RESULTS) }, modifier = Modifier.weight(1f).height(32.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "AUDIO STEM MIXER",
                fontFamily = BarlowCondensed,
                fontSize = 18.sp,
                color = EmberPalette.Amber,
                modifier = Modifier.fillMaxWidth(),
            )
            EmberVolumeSlider("Music Volume", s.musicVolume) { v -> onUpdate { it.copy(musicVolume = v) } }
            EmberVolumeSlider("Engine Volume", s.engineVolume) { v -> onUpdate { it.copy(engineVolume = v) } }
            EmberVolumeSlider("Tyres Volume", s.tyreVolume) { v -> onUpdate { it.copy(tyreVolume = v) } }
            EmberVolumeSlider("Collisions Volume", s.collisionVolume) { v -> onUpdate { it.copy(collisionVolume = v) } }
            EmberVolumeSlider("Environment Volume", s.environmentVolume) { v -> onUpdate { it.copy(environmentVolume = v) } }
            Spacer(Modifier.height(4.dp))
            EmberSettingRow("Reduce Motion", if (s.reducedMotion) "On" else "Off") {
                onUpdate { it.copy(reducedMotion = !it.reducedMotion) }
            }
            EmberSettingRow("30 FPS Battery Mode", if (s.fps30Cap) "On" else "Off") {
                onUpdate { it.copy(fps30Cap = !it.fps30Cap) }
            }
            EmberSettingRow(
                "Screen Orientation",
                when (orientationMode) {
                    "LANDSCAPE" -> "Landscape"
                    "PORTRAIT" -> "Portrait"
                    else -> "Auto"
                },
            ) {
                onCycleOrientation()
            }

            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Steer Sensitivity", fontFamily = DmSans, fontSize = 14.sp, color = EmberPalette.Cream)
                Text("${"%.1f".format(s.steerSensitivity)}x", fontFamily = BarlowCondensed, fontSize = 16.sp, color = EmberPalette.Amber)
            }
            Slider(
                value = s.steerSensitivity,
                onValueChange = { v -> onUpdate { it.copy(steerSensitivity = v) } },
                valueRange = 0.6f..1.6f,
                colors = SliderDefaults.colors(thumbColor = EmberPalette.Amber, activeTrackColor = EmberPalette.Red),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Camera FOV Bias", fontFamily = DmSans, fontSize = 13.sp, color = EmberPalette.Cream)
                Text("${if (s.cameraFovBiasDeg >= 0) "+" else ""}${s.cameraFovBiasDeg.toInt()}°", fontFamily = BarlowCondensed, fontSize = 15.sp, color = EmberPalette.Amber)
            }
            Slider(value = s.cameraFovBiasDeg, onValueChange = { v -> onUpdate { it.copy(cameraFovBiasDeg = v) } }, valueRange = -8f..10f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Camera Height / Distance", fontFamily = DmSans, fontSize = 13.sp, color = EmberPalette.Cream)
                Text("${"%.1f".format(s.cameraHeightBiasM)}m / ${"%.1f".format(s.cameraDistBiasM)}m", fontFamily = BarlowCondensed, fontSize = 15.sp, color = EmberPalette.Amber)
            }
            Slider(value = s.cameraDistBiasM, onValueChange = { v -> onUpdate { it.copy(cameraDistBiasM = v, cameraHeightBiasM = v * 0.2f) } }, valueRange = -1.2f..2.0f)

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Render: ${ui.perf.fps.toInt()} FPS  ·  P95 ${"%.1f".format(ui.perf.p95FrameMs)} ms",
                fontFamily = DmSans,
                fontSize = 12.sp,
                color = EmberPalette.CreamSoft,
            )
            Text(
                text = "Keys: WASD/Arrows steer/pedals · X handbrake · B look-back · Q/E shift · Space boost · C cam · H hide HUD · P pause",
                fontFamily = DmSans,
                fontSize = 11.sp,
                color = EmberPalette.CreamSoft,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            EmberActionButton("DONE", accent = true, onClick = onDone, modifier = Modifier.fillMaxWidth().height(50.dp))
        }
    }
}

@Composable
private fun EmberSettingRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(EmberPalette.PanelDark)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontFamily = DmSans, fontSize = 15.sp, color = EmberPalette.Cream)
        Text(value, fontFamily = BarlowCondensed, fontSize = 18.sp, color = EmberPalette.Amber)
    }
}

@Composable
private fun EmberVolumeSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontFamily = DmSans, fontSize = 13.sp, color = EmberPalette.Cream)
        Text("${(value * 100f).toInt()}%", fontFamily = BarlowCondensed, fontSize = 15.sp, color = EmberPalette.Amber)
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = 0f..1f,
        colors = SliderDefaults.colors(thumbColor = EmberPalette.Amber, activeTrackColor = EmberPalette.Red),
    )
}

@Composable
private fun EmberMusicTransportCard(
    ui: EmberHudUiState,
    showPlaylistItems: Boolean,
    onPickLocalSongs: () -> Unit,
    onToggleMusicSource: (Boolean) -> Unit,
    onSelectTrack: (Int) -> Unit = {},
    onRemoveTrack: (String) -> Unit = {},
    onClearTracks: () -> Unit = {},
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val s = ui.settings
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF12202E))
            .border(1.dp, EmberPalette.Amber.copy(alpha = 0.35f))
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("DYNAMIC MUSIC DECK", fontFamily = BarlowCondensed, fontSize = 17.sp, color = EmberPalette.Amber)
            Text(
                text = ui.musicState.label,
                fontFamily = BarlowCondensed,
                fontSize = 13.sp,
                color = EmberPalette.Cream,
                modifier = Modifier.background(EmberPalette.Red.copy(alpha = 0.32f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (s.useCustomMusic && s.localMusicTracks.isNotEmpty()) {
                "NOW PLAYING: ${ui.currentMusicTitle}"
            } else {
                "MODE: ADAPTIVE RACING SYNTH"
            },
            fontFamily = DmSans,
            fontSize = 12.sp,
            color = EmberPalette.CreamSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ui.musicStatusNote?.let { note ->
            Text(note, fontFamily = DmSans, fontSize = 11.sp, color = EmberPalette.Amber)
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EmberSlantedTab("SYNTH", selected = !s.useCustomMusic, onClick = { onToggleMusicSource(false) }, modifier = Modifier.weight(0.95f).height(34.dp))
            EmberSlantedTab("SONGS (${s.localMusicTracks.size})", selected = s.useCustomMusic, onClick = { onToggleMusicSource(true) }, modifier = Modifier.weight(1.15f).height(34.dp))
            EmberSlantedTab("+ PICK", selected = false, onClick = onPickLocalSongs, modifier = Modifier.weight(0.9f).height(34.dp))
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EmberSlantedTab("PREV", selected = false, onClick = onPrevTrack, modifier = Modifier.weight(0.95f).height(34.dp))
            EmberSlantedTab(if (s.musicShuffle) "SHF:ON" else "SHUF", selected = s.musicShuffle, onClick = onToggleShuffle, modifier = Modifier.weight(0.95f).height(34.dp))
            val rptShort = when (EmberRepeatMode.fromName(s.musicRepeatMode)) {
                EmberRepeatMode.ALL -> "RPT:ALL"
                EmberRepeatMode.ONE -> "RPT:1"
                EmberRepeatMode.OFF -> "RPT:OFF"
            }
            EmberSlantedTab(rptShort, selected = s.musicRepeatMode != EmberRepeatMode.OFF.name, onClick = onCycleRepeat, modifier = Modifier.weight(1.05f).height(34.dp))
            EmberSlantedTab("NEXT", selected = false, onClick = onNextTrack, modifier = Modifier.weight(0.95f).height(34.dp))
        }
        if (showPlaylistItems && s.localMusicTracks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("LOCAL PLAYLIST", fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.CreamSoft)
                Text(
                    text = "CLEAR ALL",
                    fontFamily = BarlowCondensed,
                    fontSize = 13.sp,
                    color = EmberPalette.BrakePeach,
                    modifier = Modifier.clickable(onClick = onClearTracks).padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            s.localMusicTracks.forEachIndexed { idx, trackItem ->
                val isCur = s.useCustomMusic && idx == s.currentMusicTrackIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .background(if (isCur) EmberPalette.Red.copy(alpha = 0.24f) else Color(0xFF1A2A38))
                        .clickable { onSelectTrack(idx) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${idx + 1}. ${trackItem.title}",
                        fontFamily = DmSans,
                        fontSize = 12.sp,
                        color = if (isCur) EmberPalette.Amber else EmberPalette.Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "✕",
                        fontFamily = BarlowCondensed,
                        fontSize = 15.sp,
                        color = EmberPalette.BrakePeach,
                        modifier = Modifier.clickable { onRemoveTrack(trackItem.uri) }.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmberPauseDialog(
    ui: EmberHudUiState,
    onResume: () -> Unit,
    onPhotoMode: () -> Unit,
    onControls: () -> Unit,
    onRestart: () -> Unit,
    onChangeRace: () -> Unit,
    onExitArena: () -> Unit,
    onPickLocalSongs: () -> Unit,
    onToggleMusicSource: (Boolean) -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x9E091321))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        val isLand = maxWidth > maxHeight
        val actionColumn: @Composable (Modifier) -> Unit = { mod ->
            Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(if (isLand) 6.dp else 8.dp)) {
                val btnH = if (isLand) 42.dp else 48.dp
                EmberActionButton("RESUME", accent = true, onClick = onResume, modifier = Modifier.fillMaxWidth().height(btnH))
                EmberActionButton("PHOTO MODE", accent = false, onClick = onPhotoMode, modifier = Modifier.fillMaxWidth().height(btnH))
                EmberActionButton("CONTROLS & AUDIO", accent = false, onClick = onControls, modifier = Modifier.fillMaxWidth().height(btnH))
                if (!ui.isOnlineSprint) {
                    EmberActionButton("RESTART RUN", accent = false, onClick = onRestart, modifier = Modifier.fillMaxWidth().height(btnH))
                    EmberActionButton("CHANGE RACE", accent = false, onClick = onChangeRace, modifier = Modifier.fillMaxWidth().height(btnH))
                }
                EmberActionButton(
                    if (ui.isOnlineSprint) "RETURN TO LOBBY" else "EXIT TO ARENA",
                    accent = false,
                    onClick = onExitArena,
                    modifier = Modifier.fillMaxWidth().height(btnH),
                )
            }
        }
        if (isLand) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .background(Color(0xFC0C1825))
                    .border(1.dp, EmberPalette.Cream.copy(alpha = 0.25f))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(EmberPalette.Red))
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1.1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("${track.name.uppercase()}  /  ${"%.2f".format(track.len / 1000.0)} KM", fontFamily = BarlowCondensed, fontSize = 15.sp, color = EmberPalette.Amber)
                        Text("PAUSED", fontFamily = BarlowCondensed, fontSize = 36.sp, color = EmberPalette.Cream, lineHeight = 36.sp)
                        Text(
                            "Pit lanes repair damage, tyres & fuel. Near misses charge nitro.",
                            fontFamily = DmSans,
                            fontSize = 12.sp,
                            color = EmberPalette.Amber,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        EmberMusicTransportCard(
                            ui = ui,
                            showPlaylistItems = false,
                            onPickLocalSongs = onPickLocalSongs,
                            onToggleMusicSource = onToggleMusicSource,
                            onPrevTrack = onPrevTrack,
                            onNextTrack = onNextTrack,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                        )
                    }
                    actionColumn(Modifier.weight(0.95f))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .background(Color(0xFC0C1825))
                    .border(1.dp, EmberPalette.Cream.copy(alpha = 0.25f))
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(EmberPalette.Red))
                Spacer(Modifier.height(10.dp))
                Text("${track.name.uppercase()}  /  ${"%.2f".format(track.len / 1000.0)} KM", fontFamily = BarlowCondensed, fontSize = 16.sp, color = EmberPalette.Amber)
                Text("PAUSED", fontFamily = BarlowCondensed, fontSize = 42.sp, color = EmberPalette.Cream)
                Text(
                    "Pit lanes repair damage, tyres & fuel. Near misses charge nitro.",
                    fontFamily = DmSans,
                    fontSize = 13.sp,
                    color = EmberPalette.Amber,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                EmberMusicTransportCard(
                    ui = ui,
                    showPlaylistItems = false,
                    onPickLocalSongs = onPickLocalSongs,
                    onToggleMusicSource = onToggleMusicSource,
                    onPrevTrack = onPrevTrack,
                    onNextTrack = onNextTrack,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                )
                Spacer(Modifier.height(12.dp))
                actionColumn(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun EmberResultOrHandoffDialog(
    ui: EmberHudUiState,
    isHandoff: Boolean,
    onPrimary: () -> Unit,
    onWatchReplay: () -> Unit,
    onNextNightCupStage: (Int) -> Unit = {},
    onSecondary: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    val p1Ms = ui.player1FinishMillis
    val p2Ms = ui.player2FinishMillis
    val diffMs = p2Ms - p1Ms

    val headline = when {
        ui.isLanSession -> ui.lanOutcome?.headline ?: if (ui.lanRole == EmberLanRole.SPECTATOR) "RACE ENDED" else "FINISH"
        ui.isStuntTrial -> if (ui.isNewBest) "STUNT PB!" else "STUNT COMPLETE"
        ui.isOnlineSprint -> "TIME SUBMITTED"
        ui.isBusted -> "BUSTED!"
        ui.isEliminated -> "ELIMINATED!"
        isHandoff && ui.isRelayHandover -> "PIT LANE HANDOVER"
        isHandoff -> "PASS THE PHONE"
        ui.mode == EmberMode.COOP_RELAY -> "RELAY FINISHED!"
        ui.mode == EmberMode.DUEL -> when {
            diffMs == 0L -> "DEAD HEAT"
            diffMs > 0L -> "PLAYER 1 WINS"
            else -> "PLAYER 2 WINS"
        }
        ui.mode == EmberMode.ENDURANCE -> "ENDURANCE COMPLETE"
        ui.mode == EmberMode.LONG_DRIVE -> "CRUISE ENDED"
        ui.activeNightCupStage == 2 -> "NIGHT CUP CHAMPION!"
        ui.activeNightCupStage != null -> "CUP STAGE ${ui.activeNightCupStage + 1}/3"
        ui.mode == EmberMode.TIME -> if (ui.isNewBest) "NEW BEST!" else "FINISHED"
        else -> listOf("", "VICTORY", "2ND PLACE", "3RD PLACE", "4TH PLACE", "5TH PLACE", "6TH PLACE").getOrElse(ui.place) { "FINISHED" }
    }

    val timeSummary = when {
        isHandoff && ui.isRelayHandover -> "LEG 1 COMPLETE · ${EmberEngine.formatLapMillis(ui.clockMillis)}"
        isHandoff -> "PLAYER 1   ${EmberEngine.formatLapMillis(ui.currentFinishMillis)}"
        ui.mode == EmberMode.DUEL -> "P1 ${EmberEngine.formatLapMillis(p1Ms)}   ·   P2 ${EmberEngine.formatLapMillis(p2Ms)}"
        ui.isBusted || ui.isEliminated -> "${ui.remainingMeters} M LEFT"
        ui.mode == EmberMode.ENDURANCE -> "${ui.enduranceDistM} M"
        ui.mode == EmberMode.LONG_DRIVE -> "${ui.longDriveDistM} M"
        else -> EmberEngine.formatLapMillis(ui.currentFinishMillis)
    }

    val subNote = when {
        ui.isLanSession -> ui.lanOutcome?.detail ?: "Waiting for friend to cross finish line…"
        ui.isStuntTrial -> "Just for fun · Separate best time"
        ui.isOnlineSprint -> "Result saved · TOP ${ui.topSpeedKmh} KM/H"
        isHandoff && ui.isRelayHandover -> "Teammate B step to the wheel! Tyres & fuel restored in Pit Bay."
        isHandoff -> "Give the device to Player 2. All held controls have been cleared."
        ui.mode == EmberMode.DUEL -> "SAME TRACK  /  SAME CAR"
        ui.mode == EmberMode.COOP_RELAY -> "Team Co-op Endurance Finish · TOP ${ui.topSpeedKmh} KM/H"
        ui.mode == EmberMode.ENDURANCE -> "Seed #${ui.settings.enduranceSeed} · ${ui.enduranceCleanSectors} Clean Sectors · ${ui.enduranceGatesCleared} Gates"
        ui.mode == EmberMode.LONG_DRIVE -> "Total Cruise Distance · ${ui.settings.discoveredViewpoints.size} Viewpoints Logged"
        ui.mode == EmberMode.TIME -> if (ui.isTotdRun) "TRACK OF THE DAY SUBMITTED · MAX 3 RUNS/DAY" else {
            val bestMs = if (ui.trackIndex == EmberEngine.BREAKWATER_TRACK_ID && ui.customTrackName == null) {
                ui.settings.breakwaterWetBestTimeMs.takeIf { it > 0L } ?: ui.settings.breakwaterBestTimeMs
            } else {
                ui.settings.bestTimesMs.getOrElse(ui.trackIndex) { 0L }
            }.takeIf { it > 0L } ?: ui.currentFinishMillis
            val diffStr = ui.pbDeltaMillis?.let { d ->
                val sec = d / 1000.0
                if (d < 0) " (${"%.3f".format(sec)}s FASTER)" else " (+${"%.3f".format(sec)}s VS PB)"
            } ?: ""
            "BEST ${EmberEngine.formatLapMillis(bestMs)}$diffStr"
        }
        else -> {
            val base = "${listOf("ROOKIE", "SPORT", "PRO")[ui.level]} · ${ui.totalCars} CARS · TOP ${ui.topSpeedKmh} KM/H"
            if (ui.trackIndex == EmberEngine.BREAKWATER_TRACK_ID && ui.customTrackName == null) {
                val dry = ui.settings.breakwaterDryBestTimeMs
                val wet = ui.settings.breakwaterWetBestTimeMs
                val night = ui.settings.breakwaterNightBestTimeMs
                buildString {
                    append(base)
                    if (dry > 0L) append(" · DRY PB ${EmberEngine.formatLapMillis(dry)}")
                    if (wet > 0L) append(" · WET PB ${EmberEngine.formatLapMillis(wet)}")
                    if (night > 0L) append(" · NIGHT PB ${EmberEngine.formatLapMillis(night)}")
                }
            } else {
                base
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x9E091321))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .background(Color(0xFC0C1825))
                .border(1.dp, EmberPalette.Cream.copy(alpha = 0.25f))
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(EmberPalette.Red))
            Spacer(Modifier.height(12.dp))
            Text("${(ui.customTrackName ?: track.name).uppercase()}  /  ${"%.2f".format(track.len / 1000.0)} KM", fontFamily = BarlowCondensed, fontSize = 16.sp, color = EmberPalette.Amber)
            Text(headline, fontFamily = BarlowCondensed, fontSize = 44.sp, color = EmberPalette.Cream, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(timeSummary, fontFamily = BarlowCondensed, fontSize = if (ui.mode == EmberMode.DUEL && !isHandoff) 24.sp else 38.sp, color = EmberPalette.Amber, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(subNote, fontFamily = DmSans, fontSize = 14.sp, color = EmberPalette.Cream, textAlign = TextAlign.Center)
            if (!isHandoff && ui.sectorSplitsMs.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                val splitLine = ui.sectorSplitsMs.mapIndexed { idx, ms ->
                    "S${idx + 1} ${EmberEngine.formatLapMillis(ms)}"
                }.joinToString("  ·  ")
                Text(splitLine, fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.CreamSoft, textAlign = TextAlign.Center)
            }
            if (!isHandoff && !ui.isOnlineSprint) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "+${ui.lastEarnedXp} XP · +${ui.lastEarnedCredits} CR · EXIT BOOST x${ui.cleanCornerExits} · DRIFT ${ui.driftScore}",
                    fontFamily = BarlowCondensed,
                    fontSize = 15.sp,
                    color = EmberPalette.Amber,
                    textAlign = TextAlign.Center,
                )
                if (ui.sponsorBonusCredits > 0 || ui.rivalBeatNote != null || ui.carScratchAfter > 0) {
                    Spacer(Modifier.height(4.dp))
                    val extras = buildList {
                        if (ui.sponsorBonusCredits > 0) add("Sponsor +${ui.sponsorBonusCredits} CR")
                        if (ui.rivalBeatNote != null) add(ui.rivalBeatNote)
                        if (ui.carScratchAfter > 0) add("Body Wear ${100 - ui.carScratchAfter}%")
                    }.joinToString(" · ")
                    Text(extras, fontFamily = DmSans, fontSize = 11.sp, color = EmberPalette.CreamSoft, textAlign = TextAlign.Center)
                }
                if (ui.newAchievements.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "ACHIEVEMENTS UNLOCKED: ${ui.newAchievements.joinToString(", ") { it.title }}",
                        fontFamily = BarlowCondensed,
                        fontSize = 15.sp,
                        color = Color(0xFF66D19E),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            val primaryLabel = when {
                ui.isOnlineSprint -> "BACK TO ONLINE LOBBY"
                ui.isLanSession && ui.lanRole == EmberLanRole.SPECTATOR -> "EXIT SPECTATE"
                ui.isLanSession && ui.lanRematchRequestedByLocal -> "WAITING FOR PEER…"
                ui.isLanSession && ui.lanRematchRequestedByRemote -> "ACCEPT REMATCH >>"
                ui.isLanSession -> "REMATCH"
                isHandoff && ui.isRelayHandover -> "START LEG 2 >>"
                isHandoff -> "START PLAYER 2"
                ui.mode == EmberMode.DUEL -> "REMATCH"
                else -> "RETRY"
            }
            EmberActionButton(primaryLabel, accent = true, onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(52.dp))
            if (ui.activeNightCupStage != null && ui.activeNightCupStage < 2 && !isHandoff) {
                Spacer(Modifier.height(10.dp))
                EmberActionButton("NEXT NIGHT CUP STAGE (${ui.activeNightCupStage + 2}/3) >>", accent = true, onClick = { onNextNightCupStage(ui.activeNightCupStage + 1) }, modifier = Modifier.fillMaxWidth().height(50.dp))
            }
            if (ui.hasLastReplay && !isHandoff && !ui.isOnlineSprint) {
                Spacer(Modifier.height(10.dp))
                EmberActionButton("WATCH FINISH REPLAY", accent = false, onClick = onWatchReplay, modifier = Modifier.fillMaxWidth().height(48.dp))
            }
            if (!ui.isOnlineSprint) {
                Spacer(Modifier.height(10.dp))
                EmberActionButton(if (ui.isLanSession) "LEAVE ROOM" else "CHANGE TRACK", accent = false, onClick = onSecondary, modifier = Modifier.fillMaxWidth().height(50.dp))
            }
        }
    }
}

@Composable
internal fun EmberSlantedTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(if (selected) EmberPalette.Cream else Color(0xFF263643))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = BarlowCondensed,
            fontSize = 18.sp,
            color = if (selected) EmberPalette.Ink else EmberPalette.Cream,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun EmberActionButton(
    label: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(if (accent) EmberPalette.Red else EmberPalette.PanelDark)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = BarlowCondensed,
            fontSize = 23.sp,
            fontStyle = FontStyle.Italic,
            color = EmberPalette.Cream,
            textAlign = TextAlign.Center,
        )
    }
}
