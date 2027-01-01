package com.duelarena.app.iron

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duelarena.app.ui.components.SlantedBrushShape
import com.duelarena.app.ui.theme.BarlowCondensed
import com.duelarena.app.ui.theme.DmSans
import com.duelarena.app.ui.theme.printPressSettle
import com.duelarena.core.IronEngine
import com.duelarena.core.IronMode
import com.duelarena.core.IronPhase
import com.duelarena.core.IronRobotSpec

private object IronPalette {
    val Ink = Color(0xFF0E1218)
    val Plate = Color(0xE8141A22)
    val PlateSolid = Color(0xFF151C25)
    val PlateRecessed = Color(0xFF1E2632)
    val SteelRule = Color(0xFF6B6257)
    val Cream = Color(0xFFF8EAD6)
    val MutedCream = Color(0xFFBBA892)
    val Vermilion = Color(0xFFC53119)
    val Amber = Color(0xFFFFC343)
    val Teal = Color(0xFF59D7CA)
}

@Composable
fun IronCircuitHost(
    storage: IronStorage,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val vm: IronViewModel = viewModel(factory = IronViewModel.factory(storage, context))
    val state by vm.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                vm.onHostPaused()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.controls.clearAll()
            vm.foley.stopAll()
        }
    }

    BackHandler {
        when {
            state.showHelp -> vm.setShowHelp(false)
            state.screen == IronScreenPhase.FIGHT && state.matchPhase == IronPhase.DONE -> vm.returnToMenu()
            state.screen == IronScreenPhase.FIGHT && !state.paused -> vm.pauseMatch()
            state.screen == IronScreenPhase.FIGHT && state.paused -> Unit // Require explicit confirmation button
            else -> onExit()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IronPalette.Ink),
    ) {
        // Single hardware-accelerated stage driving both menu idle robots & 60 Hz combat
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                IronStageView(
                    context = ctx,
                    controls = vm.controls,
                    onStepTick = vm::stepSimulationTick,
                    onTogglePause = vm::togglePauseFromStage,
                    onToggleSound = vm::toggleSound,
                    onFocusLostPause = vm::pauseMatch,
                ).also { view ->
                    vm.attachedRenderer = view.getRenderer()
                }
            },
            update = { view ->
                val fight = state.screen == IronScreenPhase.FIGHT
                view.isMenuPreview = !fight
                view.matchState = vm.matchState
                view.previewLeftId = state.leftId
                view.previewRightId = state.rightId
                view.soundEnabled = state.sound
                view.reducedMotion = state.reducedMotion
                view.isPaused = state.paused || state.showHelp || (fight && state.matchPhase == IronPhase.DONE)
                view.showTouchControls = fight && state.matchPhase != IronPhase.DONE
                if (fight && !state.paused && !state.showHelp && !view.hasFocus()) {
                    view.requestFocus()
                }
            },
        )

        when (state.screen) {
            IronScreenPhase.INTRO -> {
                IronIntroLoadingOverlay(
                    assetsReady = state.assetsReady,
                    reducedMotion = state.reducedMotion,
                    onFinished = vm::completeIntro,
                )
            }
            IronScreenPhase.MENU -> {
                IronSelectionOverlay(
                    state = state,
                    onBack = onExit,
                    onOpenHelp = { vm.setShowHelp(true) },
                    onToggleSound = vm::toggleSound,
                    onToggleHaptics = vm::toggleHaptics,
                    onToggleReducedMotion = vm::toggleReducedMotion,
                    onCycleLeft = vm::cycleLeft,
                    onCycleRight = vm::cycleRight,
                    onSelectMode = vm::setMode,
                    onSelectLevel = vm::setLevel,
                    onStartMatch = vm::startMatch,
                )
            }
            IronScreenPhase.FIGHT -> {
                if (state.matchPhase == IronPhase.DONE && !state.paused && !state.showHelp) {
                    IronResultOverlay(
                        state = state,
                        onRematch = vm::restartMatch,
                        onSelectRobots = vm::returnToMenu,
                        onExit = onExit,
                    )
                }
            }
        }

        if (state.paused) {
            IronPauseDialog(
                state = state,
                onResume = vm::resumeMatch,
                onRestart = vm::restartMatch,
                onHelp = { vm.setShowHelp(true) },
                onToggleSound = vm::toggleSound,
                onToggleHaptics = vm::toggleHaptics,
                onToggleReducedMotion = vm::toggleReducedMotion,
                onSelectRobots = vm::returnToMenu,
                onExit = onExit,
            )
        }

        if (state.showHelp) {
            IronHowToFightDialog(
                onDismiss = { vm.setShowHelp(false) },
            )
        }
    }
}

/**
 * Foundry loading transition: lights the robot visor, locks its shoulder plates into place,
 * vents a short pressurized burst of steam, then immediately opens Robot Selection as soon as ready.
 * Skips animation immediately under reduced motion.
 */
@Composable
private fun IronIntroLoadingOverlay(
    assetsReady: Boolean,
    reducedMotion: Boolean,
    onFinished: () -> Unit,
) {
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 760, easing = FastOutSlowInEasing),
            )
        }
    }

    LaunchedEffect(assetsReady, progress.value) {
        if (assetsReady && (reducedMotion || progress.value >= 0.99f)) {
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF50B0F15))
            .clickable(enabled = assetsReady, onClick = onFinished)
            .semantics { contentDescription = "Iron Circuit loading. Tap to skip when ready." },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            val t = progress.value
            val visorLit = (t / 0.34f).coerceIn(0f, 1f)
            val shoulderLock = ((t - 0.24f) / 0.42f).coerceIn(0f, 1f)
            val steamBurst = ((t - 0.56f) / 0.44f).coerceIn(0f, 1f)

            Canvas(modifier = Modifier.size(168.dp)) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.52f
                val s = size.minDimension / 168f

                // Head & Helmet Dome
                val headPath = Path().apply {
                    moveTo(cx - 26f * s, cy - 38f * s)
                    lineTo(cx + 26f * s, cy - 38f * s)
                    lineTo(cx + 34f * s, cy - 12f * s)
                    lineTo(cx + 22f * s, cy + 8f * s)
                    lineTo(cx - 22f * s, cy + 8f * s)
                    lineTo(cx - 34f * s, cy - 12f * s)
                    close()
                }
                drawPath(headPath, color = IronPalette.PlateSolid)
                drawPath(headPath, color = IronPalette.SteelRule, style = Stroke(width = 2.4f * s))

                // Glowing visor slit lighting up from center outward
                if (visorLit > 0.02f) {
                    val halfVisor = 22f * s * visorLit
                    drawRect(
                        color = IronPalette.Vermilion.copy(alpha = 0.45f * visorLit),
                        topLeft = Offset(cx - halfVisor - 4f * s, cy - 23f * s),
                        size = Size((halfVisor + 4f * s) * 2f, 12f * s),
                    )
                    drawRect(
                        color = IronPalette.Amber.copy(alpha = visorLit),
                        topLeft = Offset(cx - halfVisor, cy - 19f * s),
                        size = Size(halfVisor * 2f, 4.5f * s),
                    )
                }

                // Core chest plate
                drawRect(
                    color = IronPalette.PlateRecessed,
                    topLeft = Offset(cx - 32f * s, cy + 12f * s),
                    size = Size(64f * s, 44f * s),
                )
                drawRect(
                    color = IronPalette.SteelRule,
                    topLeft = Offset(cx - 32f * s, cy + 12f * s),
                    size = Size(64f * s, 44f * s),
                    style = Stroke(width = 2f * s),
                )

                // Left & right locking shoulder pauldrons
                val offsetOut = (1f - shoulderLock) * 28f * s
                for (side in listOf(-1f, 1f)) {
                    val sx = cx + side * (44f * s + offsetOut)
                    val sy = cy + 20f * s
                    val pauldron = Path().apply {
                        moveTo(sx - 18f * s, sy - 14f * s)
                        lineTo(sx + 18f * s, sy - 14f * s)
                        lineTo(sx + 22f * s, sy + 16f * s)
                        lineTo(sx - 22f * s, sy + 16f * s)
                        close()
                    }
                    drawPath(pauldron, color = Color(0xFFFF492B))
                    drawPath(pauldron, color = IronPalette.Cream, style = Stroke(width = 2f * s))
                }

                // Dual steam vent bursts from collar ports
                if (steamBurst in 0.02f..0.98f) {
                    val alpha = (1f - steamBurst) * 0.72f
                    val lift = steamBurst * 36f * s
                    for (side in listOf(-1f, 1f)) {
                        val vx = cx + side * (36f * s)
                        val vy = cy + 2f * s - lift
                        drawCircle(
                            color = IronPalette.Cream.copy(alpha = alpha),
                            radius = (5f + steamBurst * 9f) * s,
                            center = Offset(vx + side * steamBurst * 12f * s, vy),
                        )
                        drawCircle(
                            color = IronPalette.MutedCream.copy(alpha = alpha * 0.75f),
                            radius = (3.5f + steamBurst * 6f) * s,
                            center = Offset(vx + side * steamBurst * 18f * s, vy + 7f * s),
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "IRON CIRCUIT",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                color = IronPalette.Cream,
                letterSpacing = 1.6.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (assetsReady) "Tap to enter foundry" else "Initializing foundry sound & rigs...",
                fontFamily = DmSans,
                fontSize = 13.sp,
                color = IronPalette.MutedCream,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IronSelectionOverlay(
    state: IronUiState,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedMotion: () -> Unit,
    onCycleLeft: (Int) -> Unit,
    onCycleRight: (Int) -> Unit,
    onSelectMode: (IronMode) -> Unit,
    onSelectLevel: (Int) -> Unit,
    onStartMatch: () -> Unit,
) {
    val leftSpec = IronEngine.roster[state.leftId]
    val rightSpec = IronEngine.roster[state.rightId]
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val isWide = maxWidth >= 600.dp && fontScale < 1.35f
        val compactHeight = maxHeight < 660.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Utility Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IronTopActionButton(
                    label = "‹ BACK",
                    contentDesc = "Return to DuelArena game picker",
                    onClick = onBack,
                    reducedMotion = state.reducedMotion,
                )

                Text(
                    text = "IRON CIRCUIT",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = IronPalette.Cream,
                    letterSpacing = 1.1.sp,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IronTopActionButton(
                        label = "?",
                        contentDesc = "How to Fight",
                        onClick = onOpenHelp,
                        reducedMotion = state.reducedMotion,
                    )
                    IronTopActionButton(
                        label = if (state.sound) "SFX ON" else "SFX OFF",
                        contentDesc = if (state.sound) "Mute sound effects" else "Enable sound effects",
                        onClick = onToggleSound,
                        reducedMotion = state.reducedMotion,
                        accent = if (state.sound) IronPalette.Amber else IronPalette.MutedCream,
                    )
                }
            }

            // Leave upper stage window open so the two full-body idling robots stand clearly on deck!
            Spacer(
                modifier = Modifier.weight(
                    when {
                        isWide -> 0.52f
                        compactHeight -> 0.45f
                        else -> 0.85f
                    },
                ),
            )

            // Fighter Selector & Match Configuration Panel
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .background(IronPalette.Plate)
                    .border(1.dp, IronPalette.SteelRule)
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val stackCards = this@BoxWithConstraints.maxWidth < 340.dp || fontScale >= 1.55f
                if (stackCards) {
                    FighterSlotCard(
                        seatTitle = "PLAYER 1",
                        spec = leftSpec,
                        accent = Color(leftSpec.colorHex),
                        onPrev = { onCycleLeft(-1) },
                        onNext = { onCycleLeft(1) },
                        reducedMotion = state.reducedMotion,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "VS",
                        fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = IronPalette.Vermilion,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                    FighterSlotCard(
                        seatTitle = when (state.mode) {
                            IronMode.CPU -> "OPPONENT CPU"
                            IronMode.VERSUS -> "PLAYER 2"
                            IronMode.PRACTICE -> "DUMMY RIG"
                        },
                        spec = rightSpec,
                        accent = Color(rightSpec.colorHex),
                        onPrev = { onCycleRight(-1) },
                        onNext = { onCycleRight(1) },
                        reducedMotion = state.reducedMotion,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FighterSlotCard(
                            seatTitle = "PLAYER 1",
                            spec = leftSpec,
                            accent = Color(leftSpec.colorHex),
                            onPrev = { onCycleLeft(-1) },
                            onNext = { onCycleLeft(1) },
                            reducedMotion = state.reducedMotion,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 6.dp)
                                .background(IronPalette.Vermilion, SlantedBrushShape(8f))
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "VS",
                                fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = IronPalette.Cream,
                            )
                        }
                        FighterSlotCard(
                            seatTitle = when (state.mode) {
                                IronMode.CPU -> "CPU"
                                IronMode.VERSUS -> "PLAYER 2"
                                IronMode.PRACTICE -> "DUMMY"
                            },
                            spec = rightSpec,
                            accent = Color(rightSpec.colorHex),
                            onPrev = { onCycleRight(-1) },
                            onNext = { onCycleRight(1) },
                            reducedMotion = state.reducedMotion,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Mode Selection
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IronChipButton(
                        label = "VS COMPUTER",
                        selected = state.mode == IronMode.CPU,
                        onClick = { onSelectMode(IronMode.CPU) },
                        reducedMotion = state.reducedMotion,
                    )
                    IronChipButton(
                        label = "2 PLAYERS",
                        selected = state.mode == IronMode.VERSUS,
                        onClick = { onSelectMode(IronMode.VERSUS) },
                        reducedMotion = state.reducedMotion,
                    )
                    IronChipButton(
                        label = "PRACTICE",
                        selected = state.mode == IronMode.PRACTICE,
                        onClick = { onSelectMode(IronMode.PRACTICE) },
                        reducedMotion = state.reducedMotion,
                    )
                }

                if (state.mode == IronMode.CPU) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0 to "ROOKIE", 1 to "FIGHTER", 2 to "ELITE").forEach { (lvl, label) ->
                            IronChipButton(
                                label = label,
                                selected = state.level == lvl,
                                selectedColor = IronPalette.Amber,
                                selectedText = IronPalette.Ink,
                                onClick = { onSelectLevel(lvl) },
                                reducedMotion = state.reducedMotion,
                            )
                        }
                    }
                } else if (state.mode == IronMode.VERSUS) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Landscape recommended · Independent simultaneous multi-touch & keyboard",
                        fontFamily = DmSans,
                        fontSize = 11.5.sp,
                        color = IronPalette.Teal,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Untimed training rig · Fast special recharge · Auto-resets after K.O.",
                        fontFamily = DmSans,
                        fontSize = 11.5.sp,
                        color = IronPalette.Teal,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Accessibility & feedback preferences row
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IronChipButton(
                        label = if (state.haptics) "HAPTICS ON" else "HAPTICS OFF",
                        selected = state.haptics,
                        selectedColor = IronPalette.PlateRecessed,
                        selectedText = IronPalette.Cream,
                        onClick = onToggleHaptics,
                        reducedMotion = state.reducedMotion,
                    )
                    IronChipButton(
                        label = if (state.reducedMotion) "REDUCED MOTION" else "FULL MOTION",
                        selected = state.reducedMotion,
                        selectedColor = IronPalette.PlateRecessed,
                        selectedText = IronPalette.Cream,
                        onClick = onToggleReducedMotion,
                        reducedMotion = state.reducedMotion,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Primary slanted CTA button
                val ctaInteraction = remember { MutableInteractionSource() }
                val ctaLabel = if (state.mode == IronMode.PRACTICE) "TRAIN" else "FIGHT"
                Box(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(SlantedBrushShape(16f))
                        .background(IronPalette.Vermilion)
                        .printPressSettle(ctaInteraction, state.reducedMotion)
                        .clickable(
                            interactionSource = ctaInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = onStartMatch,
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = ctaLabel,
                        fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = 1.4.sp,
                        color = IronPalette.Cream,
                    )
                }
            }
        }
    }
}

@Composable
private fun FighterSlotCard(
    seatTitle: String,
    spec: IronRobotSpec,
    accent: Color,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(IronPalette.PlateRecessed)
            .border(1.dp, accent.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = seatTitle,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            color = accent,
            letterSpacing = 0.9.sp,
        )
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IronArrowButton("◀", "Previous fighter for $seatTitle", onPrev, reducedMotion)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "${spec.name.uppercase()} ${spec.serial}",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    color = IronPalette.Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${spec.role} · ${spec.hp} AP",
                    fontFamily = DmSans,
                    fontSize = 11.5.sp,
                    color = IronPalette.MutedCream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IronArrowButton("▶", "Next fighter for $seatTitle", onNext, reducedMotion)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "SPECIAL: ${spec.special.uppercase()}",
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 12.5.sp,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun IronArrowButton(
    symbol: String,
    desc: String,
    onClick: () -> Unit,
    reducedMotion: Boolean,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .background(IronPalette.PlateSolid)
            .border(1.dp, IronPalette.SteelRule)
            .printPressSettle(interaction, reducedMotion)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = IronPalette.Cream,
        )
    }
}

@Composable
private fun IronTopActionButton(
    label: String,
    contentDesc: String,
    onClick: () -> Unit,
    reducedMotion: Boolean,
    accent: Color = IronPalette.Cream,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .background(IronPalette.Plate)
            .border(1.dp, IronPalette.SteelRule)
            .printPressSettle(interaction, reducedMotion)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = accent,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun IronChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    reducedMotion: Boolean,
    selectedColor: Color = IronPalette.Vermilion,
    selectedText: Color = IronPalette.Cream,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .background(if (selected) selectedColor else IronPalette.PlateSolid)
            .border(1.dp, if (selected) selectedText.copy(alpha = 0.7f) else IronPalette.SteelRule)
            .printPressSettle(interaction, reducedMotion)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = if (selected) selectedText else IronPalette.MutedCream,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
private fun IronResultOverlay(
    state: IronUiState,
    onRematch: () -> Unit,
    onSelectRobots: () -> Unit,
    onExit: () -> Unit,
) {
    val leftSpec = IronEngine.roster[state.leftId]
    val rightSpec = IronEngine.roster[state.rightId]
    val championSpec = state.champ.takeIf { it in 0..1 }?.let { idx ->
        if (idx == 0) leftSpec else rightSpec
    }
    val headline = when {
        state.champ == 0 && state.mode == IronMode.CPU -> "VICTORY · ${leftSpec.name.uppercase()} ${leftSpec.serial}"
        state.champ == 1 && state.mode == IronMode.CPU -> "DEFEAT · ${rightSpec.name.uppercase()} ${rightSpec.serial}"
        state.champ == 0 -> "PLAYER 1 WINS · ${leftSpec.name.uppercase()}"
        state.champ == 1 -> "PLAYER 2 WINS · ${rightSpec.name.uppercase()}"
        else -> "BOUT DRAW"
    }

    // Keep the fighters & downed pose visible above the result panel cleanly!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .background(IronPalette.Plate)
                .border(1.5.dp, if (championSpec != null) Color(championSpec.colorHex) else IronPalette.Amber)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = headline,
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = IronPalette.Cream,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "MATCH SCORE ${state.scoreLeft} – ${state.scoreRight}",
                fontFamily = DmSans,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = IronPalette.Amber,
            )
            val lSum = state.leftSummary
            val rSum = state.rightSummary
            if (lSum != null && rSum != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${lSum.spec.name}: ${lSum.damageDealt} DMG (${lSum.maxCombo} hit max)   ·   " +
                        "${rSum.spec.name}: ${rSum.damageDealt} DMG (${rSum.maxCombo} hit max)",
                    fontFamily = DmSans,
                    fontSize = 12.sp,
                    color = IronPalette.MutedCream,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IronDialogButton(
                    label = "REMATCH",
                    bg = IronPalette.Vermilion,
                    fg = IronPalette.Cream,
                    onClick = onRematch,
                    reducedMotion = state.reducedMotion,
                    modifier = Modifier.weight(1f),
                )
                IronDialogButton(
                    label = "SELECT ROBOTS",
                    bg = IronPalette.PlateRecessed,
                    fg = IronPalette.Cream,
                    onClick = onSelectRobots,
                    reducedMotion = state.reducedMotion,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            IronDialogButton(
                label = "EXIT TO DUELARENA",
                bg = IronPalette.PlateSolid,
                fg = IronPalette.MutedCream,
                onClick = onExit,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun IronPauseDialog(
    state: IronUiState,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onHelp: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleReducedMotion: () -> Unit,
    onSelectRobots: () -> Unit,
    onExit: () -> Unit,
) {
    Dialog(
        onDismissRequest = { /* Require explicit Resume confirmation */ },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .background(IronPalette.PlateSolid)
                .border(1.5.dp, IronPalette.SteelRule)
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "PAUSED",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                color = IronPalette.Cream,
                letterSpacing = 1.1.sp,
            )
            Spacer(Modifier.height(12.dp))

            IronDialogButton(
                label = "RESUME",
                bg = IronPalette.Vermilion,
                fg = IronPalette.Cream,
                onClick = onResume,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            IronDialogButton(
                label = "RESTART BOUT",
                bg = IronPalette.PlateRecessed,
                fg = IronPalette.Cream,
                onClick = onRestart,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IronDialogButton(
                    label = if (state.sound) "SOUND ON" else "SOUND OFF",
                    bg = IronPalette.PlateRecessed,
                    fg = IronPalette.Amber,
                    onClick = onToggleSound,
                    reducedMotion = state.reducedMotion,
                    modifier = Modifier.weight(1f),
                )
                IronDialogButton(
                    label = if (state.haptics) "HAPTICS ON" else "HAPTICS OFF",
                    bg = IronPalette.PlateRecessed,
                    fg = IronPalette.Amber,
                    onClick = onToggleHaptics,
                    reducedMotion = state.reducedMotion,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IronDialogButton(
                    label = if (state.reducedMotion) "REDUCED MOTION" else "FULL MOTION",
                    bg = IronPalette.PlateRecessed,
                    fg = IronPalette.Cream,
                    onClick = onToggleReducedMotion,
                    reducedMotion = state.reducedMotion,
                    modifier = Modifier.weight(1f),
                )
                IronDialogButton(
                    label = "HOW TO FIGHT",
                    bg = IronPalette.PlateRecessed,
                    fg = IronPalette.Cream,
                    onClick = onHelp,
                    reducedMotion = state.reducedMotion,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            IronDialogButton(
                label = "ROBOT SELECTION",
                bg = IronPalette.PlateRecessed,
                fg = IronPalette.Cream,
                onClick = onSelectRobots,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            IronDialogButton(
                label = "EXIT TO DUELARENA",
                bg = IronPalette.Ink,
                fg = IronPalette.MutedCream,
                onClick = onExit,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun IronHowToFightDialog(
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .background(IronPalette.PlateSolid)
                .border(1.5.dp, IronPalette.SteelRule)
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "HOW TO FIGHT",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = IronPalette.Amber,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "• Hold GUARD to block Jabs. Guarding within 6 ticks of an incoming strike PARRIES and stuns the attacker for 23 ticks.\n" +
                    "• HEAVY and ANVIL'S FAULT LINE smash straight through a held Guard for 48% damage.\n" +
                    "• RIVET 07 — Balanced Boxer. Special: PILE DRIVER charges forward with a heavy piston.\n" +
                    "• ANVIL 12 — Heavy Tank. Special: FAULT LINE breaks held guards. Final 6 ticks of Heavy/Special windup brush off Jabs without cancelling.\n" +
                    "• KESTREL 03 — Fast Striker. Special: FLYWHEEL delivers up to 3 rapid hits.\n" +
                    "• Build 100% power by striking, absorbing damage, or parrying to unlock SPECIAL.\n" +
                    "• Keyboard P1: A/D Move, S Guard, F/G/H Attack. P2: Arrows, Down Guard, J/K/L Attack. P Pauses, M Sound.",
                fontFamily = DmSans,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = IronPalette.Cream,
            )
            Spacer(Modifier.height(14.dp))
            IronDialogButton(
                label = "GOT IT",
                bg = IronPalette.Vermilion,
                fg = IronPalette.Cream,
                onClick = onDismiss,
                reducedMotion = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun IronDialogButton(
    label: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .background(bg)
            .border(1.dp, IronPalette.SteelRule)
            .printPressSettle(interaction, reducedMotion)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = fg,
            textAlign = TextAlign.Center,
            letterSpacing = 0.7.sp,
        )
    }
}

/**
 * Print-styled Arena entry card for Iron Circuit using local `iron_duel` artwork.
 */
@Composable
fun IronCircuitBanner(
    hideArt: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(SlantedBrushShape(14f))
            .background(Color(0xFF151B22))
            .border(1.dp, Color(0xFF5D5347), SlantedBrushShape(14f))
            .printPressSettle(interaction, reducedMotion = false)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Iron Circuit robot fighting game" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1.08f)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.duelarena.app.R.string.arena_iron_tag),
                color = Color(0xFFFFCC8A),
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
            Text(
                text = androidx.compose.ui.res.stringResource(com.duelarena.app.R.string.arena_iron_name),
                color = Color(0xFFFFF1D4),
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                lineHeight = 29.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!hideArt) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.duelarena.app.R.drawable.iron_duel),
                contentDescription = null,
                modifier = Modifier
                    .weight(1f)
                    .height(64.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        }
    }
}
