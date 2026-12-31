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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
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
import com.duelarena.core.EmberMode
import com.duelarena.core.EmberSabotageKind
import com.duelarena.core.EmberTimeOfDay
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
    onCycleOrientation: () -> Unit = {},
    onlineTotdStatus: TotdStatusDto? = null,
    onlineLiveries: List<LiveryDto> = emptyList(),
    onSubmitTotdOnline: (Long, String) -> Unit = { _, _ -> },
    onPublishOnlineLivery: (LiveryDto) -> Unit = {},
    onUseOnlineLivery: (String) -> Unit = {},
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

    // 30 FPS optional fallback / low-power pacing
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
            EmberScreenPhase.PAUSED -> vm.resumeRun()
            EmberScreenPhase.HANDOFF, EmberScreenPhase.RESULT -> {
                if (ui.isOnlineSprint) onExitToArena() else vm.returnToMenu()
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
                onToggleReversed = vm::toggleReversedTrack,
                onToggleMirrored = vm::toggleMirroredTrack,
                onSelectLevel = vm::selectLevel,
                onSelectCarCount = vm::selectCarCount,
                onOpenGarage = vm::openGarage,
                onOpenTotd = vm::openTotdHub,
                onOpenCareerHub = vm::openCareerHub,
                onOpenTrackEditor = vm::openTrackEditor,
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
                onUpdateSettings = vm::updateSetting,
                onBack = vm::closeGarage,
                onDrive = vm::closeGarage,
            )
            EmberScreenPhase.TOTD_HUB -> EmberTotdHubOverlay(
                ui = ui,
                onlineStatus = onlineTotdStatus,
                onStartAttempt = vm::startTotdAttempt,
                onBack = vm::closeTotdHub,
            )
            EmberScreenPhase.CAREER_HUB -> EmberCareerHubOverlay(
                ui = ui,
                onStartCareerEvent = vm::startCareerEvent,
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
                onUpdatePhotoCamera = vm::updatePhotoCamera,
                onClose = vm::closePhotoMode,
            )
            EmberScreenPhase.RACING, EmberScreenPhase.REPLAY -> EmberHudOverlay(
                ui = ui,
                isReplay = ui.phase == EmberScreenPhase.REPLAY,
                controlState = vm.controlState,
                onToggleSound = { vm.updateSetting { s -> s.copy(sound = !s.sound) } },
                onCycleCam = vm::cycleCameraMode,
                onRewind = vm::triggerRewind,
                onCycleSpectateCar = vm::cycleSpectateCamera,
                onTriggerSabotage = vm::triggerLocalSabotage,
                onPause = vm::pauseRun,
                onExitFreeRoamOrReplay = vm::returnToMenu,
                onRecentreTilt = vm::recentreTilt,
            )
            EmberScreenPhase.CONTROLS -> EmberControlsDialog(
                ui = ui,
                orientationMode = orientationMode,
                onCycleOrientation = onCycleOrientation,
                onCycleControlPreset = vm::cycleControlPreset,
                onCycleCamera = vm::cycleCameraMode,
                onUpdate = vm::updateSetting,
                onRecentreTilt = vm::recentreTilt,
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
                    if (ui.isOnlineSprint) onExitToArena() else vm.restartCurrentRun()
                },
                onWatchReplay = vm::startReplayPlayback,
                onSecondary = {
                    if (ui.isOnlineSprint) onExitToArena() else vm.returnToMenu()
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
    init {
        setEGLContextClientVersion(3)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = true
        isFocusableInTouchMode = true
        preserveEGLContextOnPause = true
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
    onToggleReversed: () -> Unit,
    onToggleMirrored: () -> Unit,
    onSelectLevel: (Int) -> Unit,
    onSelectCarCount: (Int) -> Unit,
    onOpenGarage: () -> Unit,
    onOpenTotd: () -> Unit,
    onOpenCareerHub: () -> Unit,
    onOpenTrackEditor: () -> Unit,
    onCycleWeather: () -> Unit,
    onCycleTimeOfDay: () -> Unit,
    onStart: () -> Unit,
    onOpenControls: () -> Unit,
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
                            text = "${"%.2f".format(ui.remainingMeters / 1000.0)} KM  /  ${track.desc.uppercase()}",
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
                Spacer(Modifier.height(8.dp))

                // Quick Hubs: Track of the Day, Career/Clubs, Track Editor, Reverse/Mirrored, Weather, Time
                val totdRec = ui.settings.totdRecord
                val totdLeft = (ui.totdSpec.maxAttempts - if (totdRec.dateKey == ui.totdSpec.dateKey) totdRec.attemptsUsed else 0).coerceAtLeast(0)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    EmberSlantedTab("DAILY ($totdLeft/3)", selected = totdLeft > 0, onClick = onOpenTotd, modifier = Modifier.weight(1f).height(34.dp))
                    EmberSlantedTab("CAREER (${ui.settings.completedEventIds.size}/6)", selected = false, onClick = onOpenCareerHub, modifier = Modifier.weight(1f).height(34.dp))
                    EmberSlantedTab("EDITOR", selected = ui.customTrackName != null, onClick = onOpenTrackEditor, modifier = Modifier.weight(0.85f).height(34.dp))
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
                Spacer(Modifier.height(12.dp))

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
private fun EmberHudOverlay(
    ui: EmberHudUiState,
    isReplay: Boolean,
    controlState: EmberControlState,
    onToggleSound: () -> Unit,
    onCycleCam: () -> Unit,
    onRewind: () -> Unit,
    onCycleSpectateCar: (Int) -> Unit,
    onTriggerSabotage: (EmberSabotageKind) -> Boolean,
    onPause: () -> Unit,
    onExitFreeRoamOrReplay: () -> Unit,
    onRecentreTilt: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        val compactLandscape = isLandscape && maxHeight < 430.dp
        val isSplit = ui.mode == EmberMode.SPLIT_SCREEN

        // Full-bleed top & bottom gradient scrims
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLandscape) 104.dp else 164.dp)
                .background(Brush.verticalGradient(listOf(Color(0xC804101C), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isLandscape) 136.dp else 190.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD207111E)))),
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
                            isReplay -> "REPLAY · ${(ui.customTrackName ?: track.name).uppercase()}"
                            ui.isOnlineSprint -> "${track.name.uppercase()} · ONLINE"
                            else -> (ui.customTrackName ?: track.name).uppercase()
                        },
                        fontFamily = BarlowCondensed, fontSize = 14.sp, color = EmberPalette.Cream,
                    )
                    Text(
                        text = if (ui.mode == EmberMode.OPEN_ROAM) "FREE ROAM · ★ ${ui.collectiblesPicked}" else "${ui.remainingMeters} M",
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
                            text = when (ui.mode) {
                                EmberMode.DUEL -> "P${ui.duelPlayer}"
                                EmberMode.COOP_RELAY -> "LEG ${ui.relayLeg}/2"
                                EmberMode.SPECTATE_SABOTAGE -> "SPECTATE · CAR ${ui.spectateFocusCarIndex + 1}"
                                EmberMode.TIME -> if (ui.isTotdRun) "DAILY" else "TIME"
                                EmberMode.DRIFT -> "${ui.driftScore} PTS"
                                EmberMode.ELIMINATION -> "${ui.place}/${ui.totalCars} · ${ui.elimCountdownSec ?: 15}s"
                                EmberMode.POLICE_CHASE -> "BUST ${ui.bustedPct}%"
                                EmberMode.BATTLE -> "${ui.place}/${ui.totalCars} · KO ${ui.takedowns}"
                                EmberMode.OPEN_ROAM -> "ROAM"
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
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (ui.canRewind) {
                        EmberHudCircleButton(desc = "Rewind last crash", onClick = onRewind) {
                            Text("<<${ui.rewindsLeft}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = EmberPalette.Amber)
                        }
                    }
                    EmberHudCircleButton(desc = if (ui.settings.sound) "Mute audio" else "Unmute audio", onClick = onToggleSound) {
                        Text(if (ui.settings.sound) "VOL" else "MUTE", fontFamily = BarlowCondensed, fontSize = 12.sp, color = if (ui.settings.sound) EmberPalette.Cream else EmberPalette.BrakePeach)
                    }
                    EmberHudCircleButton(desc = "Cycle camera angle", onClick = onCycleCam) {
                        Text(ui.settings.cameraMode.take(4), fontFamily = BarlowCondensed, fontSize = 12.sp, color = EmberPalette.Amber)
                    }
                    if (isReplay || ui.mode == EmberMode.OPEN_ROAM) {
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

            if (!isLandscape) {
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
                if (ui.collectiblesPicked > 0 && ui.mode != EmberMode.OPEN_ROAM) {
                    Text("★ ${ui.collectiblesPicked}", fontFamily = BarlowCondensed, fontSize = 13.sp, color = Color(0xFFFFD43B), modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }

            // Upcoming Curve Warning Banner + Road Feature / Commentator Callout
            val warn = ui.turnWarning
            val featAlert = ui.activeCallout ?: ui.activeFeatureAlert
            if (warn != null || featAlert != null) {
                Spacer(Modifier.height(if (isLandscape) 4.dp else 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (warn != null) {
                        Row(
                            modifier = Modifier.background(EmberPalette.Dark.copy(alpha = 0.85f)).padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val accent = if (warn.urgent) EmberPalette.BrakePeach else EmberPalette.Amber
                            Text(
                                text = (if (warn.turnRight) ">  " else "<  ") + (if (warn.isNow) "NOW" else "${warn.distanceMeters} M"),
                                fontFamily = BarlowCondensed, fontSize = 18.sp, color = accent,
                            )
                        }
                    }
                    if (featAlert != null) {
                        val isBoost = featAlert.contains("NITRO") || featAlert.contains("AIRTIME") || featAlert.contains("STAR")
                        val isWarn = featAlert.contains("BARRIER") || featAlert.contains("BUST") || featAlert.contains("ELIM")
                        Box(
                            modifier = Modifier
                                .background(EmberPalette.Dark.copy(alpha = 0.88f))
                                .border(1.dp, if (isWarn) EmberPalette.Red else if (isBoost) EmberPalette.Amber else Color(0xFF70AEC4))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = featAlert,
                                fontFamily = BarlowCondensed,
                                fontSize = 15.sp,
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

        // Countdown 3 - 2 - 1 Overlay
        if (ui.countdownSec > 0f && !isReplay) {
            val digit = ceil(ui.countdownSec.toDouble()).toInt().coerceAtLeast(1)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(EmberPalette.Dark.copy(alpha = 0.86f))
                    .border(2.dp, EmberPalette.Red)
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

        // Speedometer & Nitro Meter: sits between bottom pedals in landscape or below car in portrait
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isLandscape) 12.dp else 86.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${ui.speedKmh}",
                    fontFamily = BarlowCondensed,
                    fontSize = if (isLandscape) 42.sp else 54.sp,
                    fontStyle = FontStyle.Italic,
                    color = Color(0xFFFFFAF0),
                    lineHeight = if (isLandscape) 42.sp else 54.sp,
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "KM/H",
                    fontFamily = BarlowCondensed,
                    fontSize = if (isLandscape) 15.sp else 18.sp,
                    color = EmberPalette.Cream,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            // 14-Segment Nitro Boost Meter
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val segW = if (isLandscape) 8.dp else 10.dp
                for (i in 0 until 14) {
                    val threshold = (i + 1) / 14f
                    val filled = ui.nitro >= threshold - 0.04f
                    val col = when {
                        !filled -> Color(0x4DFFF0DB)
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

        // Bottom Multi-Touch Controls (Mirrorable for left-hand/right-hand preference)
        val mainPedalSize = if (compactLandscape) 60.dp else 68.dp
        val steerPad: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EmberTouchPedal(
                    buttonId = "left",
                    label = "<",
                    subLabel = null,
                    held = ui.leftHeld,
                    accentColor = EmberPalette.Cream,
                    sizeDp = mainPedalSize,
                    controlState = controlState,
                )
                EmberTouchPedal(
                    buttonId = "right",
                    label = ">",
                    subLabel = null,
                    held = ui.rightHeld,
                    accentColor = EmberPalette.Cream,
                    sizeDp = mainPedalSize,
                    controlState = controlState,
                )
            }
        }

        val actionPedals: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                EmberTouchPedal(
                    buttonId = "brake",
                    label = "(!)",
                    subLabel = "BRAKE",
                    held = ui.brakeHeld,
                    accentColor = EmberPalette.BrakePeach,
                    sizeDp = if (compactLandscape) 56.dp else 64.dp,
                    controlState = controlState,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmberTouchPedal(
                        buttonId = "boost",
                        label = "⚡",
                        subLabel = "BOOST",
                        held = ui.isBoosting || ui.boostHeld,
                        accentColor = EmberPalette.Amber,
                        sizeDp = if (ui.settings.autoThrottle) mainPedalSize else 56.dp,
                        controlState = controlState,
                        ringFraction = ui.nitro,
                    )
                    if (!ui.settings.autoThrottle) {
                        EmberTouchPedal(
                            buttonId = "gas",
                            label = "///",
                            subLabel = "GAS",
                            held = ui.gasHeld,
                            accentColor = EmberPalette.Cream,
                            sizeDp = mainPedalSize,
                            controlState = controlState,
                        )
                    }
                }
            }
        }

        if (!isReplay && ui.mode == EmberMode.SPECTATE_SABOTAGE) {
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
        } else if (!isReplay) {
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
private fun EmberTouchPedal(
    buttonId: String,
    label: String,
    subLabel: String?,
    held: Boolean,
    accentColor: Color,
    sizeDp: Dp,
    controlState: EmberControlState,
    ringFraction: Float? = null,
) {
    val bg = if (held) accentColor else EmberPalette.Dark.copy(alpha = 0.80f)
    val fg = if (held) EmberPalette.Ink else accentColor

    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(bg)
            .semantics {
                contentDescription = subLabel ?: if (buttonId == "left") "Steer left" else "Steer right"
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
                fontSize = if (subLabel == null) 28.sp else 18.sp,
                color = fg,
                lineHeight = 20.sp,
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
    onCycleCamera: () -> Unit,
    onUpdate: ((EmberSettings) -> EmberSettings) -> Unit,
    onRecentreTilt: () -> Unit,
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
            EmberSettingRow("Camera View", s.cameraMode) {
                onCycleCamera()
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
            EmberSettingRow("Synth Music Track", if (s.musicEnabled) "On" else "Off") {
                onUpdate { it.copy(musicEnabled = !it.musicEnabled) }
            }
            EmberSettingRow("Race Commentator", if (s.commentatorEnabled) "On" else "Off") {
                onUpdate { it.copy(commentatorEnabled = !it.commentatorEnabled) }
            }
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

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Render: ${ui.perf.fps.toInt()} FPS  ·  P95 ${"%.1f".format(ui.perf.p95FrameMs)} ms",
                fontFamily = DmSans,
                fontSize = 12.sp,
                color = EmberPalette.CreamSoft,
            )
            Text(
                text = "Keyboard: Arrows/WASD steer · W gas · S brake · Space boost · C cam · P pause",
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
private fun EmberPauseDialog(
    ui: EmberHudUiState,
    onResume: () -> Unit,
    onPhotoMode: () -> Unit,
    onControls: () -> Unit,
    onRestart: () -> Unit,
    onChangeRace: () -> Unit,
    onExitArena: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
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
            Text("${track.name.uppercase()}  /  ${"%.2f".format(track.len / 1000.0)} KM", fontFamily = BarlowCondensed, fontSize = 16.sp, color = EmberPalette.Amber)
            Text("PAUSED", fontFamily = BarlowCondensed, fontSize = 44.sp, color = EmberPalette.Cream)
            Text(
                "Pit lanes repair damage, tyres & fuel. Near misses charge nitro.",
                fontFamily = DmSans,
                fontSize = 13.sp,
                color = EmberPalette.Amber,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            EmberActionButton("RESUME", accent = true, onClick = onResume, modifier = Modifier.fillMaxWidth().height(48.dp))
            Spacer(Modifier.height(8.dp))
            EmberActionButton("PHOTO MODE", accent = false, onClick = onPhotoMode, modifier = Modifier.fillMaxWidth().height(48.dp))
            Spacer(Modifier.height(8.dp))
            EmberActionButton("CONTROLS & ASSISTS", accent = false, onClick = onControls, modifier = Modifier.fillMaxWidth().height(48.dp))
            if (!ui.isOnlineSprint) {
                Spacer(Modifier.height(8.dp))
                EmberActionButton("RESTART RUN", accent = false, onClick = onRestart, modifier = Modifier.fillMaxWidth().height(48.dp))
                Spacer(Modifier.height(8.dp))
                EmberActionButton("CHANGE RACE", accent = false, onClick = onChangeRace, modifier = Modifier.fillMaxWidth().height(48.dp))
            }
            Spacer(Modifier.height(8.dp))
            EmberActionButton(
                if (ui.isOnlineSprint) "RETURN TO LOBBY" else "EXIT TO ARENA",
                accent = false,
                onClick = onExitArena,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            )
        }
    }
}

@Composable
private fun EmberResultOrHandoffDialog(
    ui: EmberHudUiState,
    isHandoff: Boolean,
    onPrimary: () -> Unit,
    onWatchReplay: () -> Unit,
    onSecondary: () -> Unit,
) {
    val track = EmberEngine.tracks[ui.trackIndex]
    val p1Ms = ui.player1FinishMillis
    val p2Ms = ui.player2FinishMillis
    val diffMs = p2Ms - p1Ms

    val headline = when {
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
        ui.mode == EmberMode.TIME -> if (ui.isNewBest) "NEW BEST!" else "FINISHED"
        else -> listOf("", "VICTORY", "2ND PLACE", "3RD PLACE", "4TH PLACE", "5TH PLACE", "6TH PLACE").getOrElse(ui.place) { "FINISHED" }
    }

    val timeSummary = when {
        isHandoff && ui.isRelayHandover -> "LEG 1 COMPLETE · ${EmberEngine.formatLapMillis(ui.clockMillis)}"
        isHandoff -> "PLAYER 1   ${EmberEngine.formatLapMillis(ui.currentFinishMillis)}"
        ui.mode == EmberMode.DUEL -> "P1 ${EmberEngine.formatLapMillis(p1Ms)}   ·   P2 ${EmberEngine.formatLapMillis(p2Ms)}"
        ui.isBusted || ui.isEliminated -> "${ui.remainingMeters} M LEFT"
        else -> EmberEngine.formatLapMillis(ui.currentFinishMillis)
    }

    val subNote = when {
        ui.isOnlineSprint -> "Uploaded to server · TOP ${ui.topSpeedKmh} KM/H"
        isHandoff && ui.isRelayHandover -> "Teammate B step to the wheel! Tyres & fuel restored in Pit Bay."
        isHandoff -> "Give the device to Player 2. All held controls have been cleared."
        ui.mode == EmberMode.DUEL -> "SAME TRACK  /  SAME CAR"
        ui.mode == EmberMode.COOP_RELAY -> "Team Co-op Endurance Finish · TOP ${ui.topSpeedKmh} KM/H"
        ui.mode == EmberMode.TIME -> if (ui.isTotdRun) "TRACK OF THE DAY SUBMITTED · MAX 3 RUNS/DAY" else "BEST  ${EmberEngine.formatLapMillis(ui.settings.bestTimesMs.getOrElse(ui.trackIndex) { ui.currentFinishMillis })}"
        else -> "${listOf("ROOKIE", "SPORT", "PRO")[ui.level]} · ${ui.totalCars} CARS · TOP ${ui.topSpeedKmh} KM/H"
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
            if (!isHandoff && !ui.isOnlineSprint) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "+${ui.lastEarnedXp} XP · +${ui.lastEarnedCredits} CR · DRIFT ${ui.driftScore} · ★ ${ui.collectiblesPicked} · KO ${ui.takedowns}",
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
            }
            Spacer(Modifier.height(18.dp))
            val primaryLabel = when {
                ui.isOnlineSprint -> "BACK TO ONLINE LOBBY"
                isHandoff && ui.isRelayHandover -> "START LEG 2 >>"
                isHandoff -> "START PLAYER 2"
                ui.mode == EmberMode.DUEL -> "REMATCH"
                else -> "RACE AGAIN"
            }
            EmberActionButton(primaryLabel, accent = true, onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(52.dp))
            if (ui.hasLastReplay && !isHandoff && !ui.isOnlineSprint) {
                Spacer(Modifier.height(10.dp))
                EmberActionButton("WATCH REPLAY", accent = false, onClick = onWatchReplay, modifier = Modifier.fillMaxWidth().height(48.dp))
            }
            if (!ui.isOnlineSprint) {
                Spacer(Modifier.height(10.dp))
                EmberActionButton("CHANGE RACE", accent = false, onClick = onSecondary, modifier = Modifier.fillMaxWidth().height(50.dp))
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
