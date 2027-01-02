package com.duelarena.app.ui.screens

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.duelarena.app.BuildConfig
import com.duelarena.app.data.local.UserSettings
import com.duelarena.app.data.remote.SocketConnectionState
import com.duelarena.app.ui.components.ArenaBoardHost
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.GridDuelBoard
import com.duelarena.app.ui.components.PlayerAvatarCircle
import com.duelarena.app.ui.components.PortraitVsHeader
import com.duelarena.app.ui.components.PrintDieFace
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.vm.OnlineUiState
import com.duelarena.core.ArenaAction
import com.duelarena.core.ArenaGameId
import com.duelarena.core.CellCoord
import com.duelarena.core.EmberEngine
import com.duelarena.core.GameStatus
import com.duelarena.core.PlayerMark
import com.duelarena.core.PlayerSummaryDto

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineHubScreen(
    ui: OnlineUiState,
    settings: UserSettings,
    selectedEmberCarId: String = "gt_ember",
    onSelectEmberCar: (String) -> Unit = {},
    onRetryConnect: () -> Unit,
    onSelectOnlineGame: (String) -> Unit,
    onSelectEmberConfig: (track: Int?, carCount: Int?, level: Int?) -> Unit,
    onApplyDebugServerUrl: (String) -> Unit,
    onQueueQuick: () -> Unit,
    onQueueRanked: () -> Unit,
    onCancelQueue: () -> Unit,
    onToggleEmberCoopRelay: () -> Unit = {},
    onCreateRoom: () -> Unit,
    onJoinRoom: (String) -> Unit,
    onSpectateRoom: (String) -> Unit = {},
    onCastSabotage: (String, String) -> Unit = { _, _ -> },
    onLeaveSpectate: () -> Unit = {},
    onSetRoomReady: (Boolean) -> Unit,
    onLeaveRoom: () -> Unit,
    onOnlineMove: (CellCoord) -> Unit,
    onOnlineSquareTap: (Int) -> Unit,
    onOnlineDirectAction: (ArenaAction) -> Unit,
    onOnlineRollDie: () -> Unit,
    onChooseOnlinePromotion: (ArenaAction) -> Unit,
    onCancelOnlinePromotion: () -> Unit,
    onLaunchOnlineEmberSprint: (matchId: String, track: Int, carCount: Int, level: Int) -> Unit,
    onResignOnline: () -> Unit,
    onRematchOnline: () -> Unit,
    onExitFinishedMatch: () -> Unit,
    onReportOpponent: (reportedUserId: String, matchId: String?, reason: String) -> Unit,
    onBlockOpponent: (blockedUserId: String) -> Unit,
    onRefreshPlayers: (String) -> Unit = {},
    onSelectPlayerFilter: (String) -> Unit = {},
    onToggleFollow: (PlayerSummaryDto) -> Unit = {},
    onInvitePlayer: (userId: String, displayName: String) -> Unit = { _, _ -> },
    onAcceptInvite: (String) -> Unit = {},
    onDeclineInvite: (String) -> Unit = {},
    onPlayComputerFallback: () -> Unit,
    onPlayPassPlayFallback: () -> Unit,
    onPlayLocalFriendFallback: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenHeightDp < 520

    var roomCodeInput by remember { mutableStateOf("") }
    var playerSearchInput by remember { mutableStateOf("") }
    var debugUrlInput by remember(ui.debugServerUrl) { mutableStateOf(ui.debugServerUrl) }
    var myReady by remember { mutableStateOf(false) }
    var confirmResign by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }

    val match = ui.activeMatch
    if (match != null) {
        if (confirmResign) {
            AlertDialog(
                onDismissRequest = { confirmResign = false },
                containerColor = PrintColors.Paper,
                title = { Text("Resign online match?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
                text = { Text("Resigning counts as a loss in your match history.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
                confirmButton = {
                    TextButton(onClick = { confirmResign = false; onResignOnline() }) {
                        Text("RESIGN", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmResign = false }) {
                        Text("CANCEL", color = PrintColors.Ink, style = MaterialTheme.typography.labelLarge)
                    }
                },
            )
        }

        val oppUserId = if (match.yourMark == PlayerMark.P1) match.playerP2Id else match.playerP1Id
        val oppDisplayName = if (match.yourMark == PlayerMark.P1) match.playerP2Name else match.playerP1Name
        val myDelta = if (match.yourMark == PlayerMark.P1) match.ratingDeltaP1 else match.ratingDeltaP2

        if (confirmBlock) {
            AlertDialog(
                onDismissRequest = { confirmBlock = false },
                containerColor = PrintColors.Paper,
                title = { Text("Block $oppDisplayName?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
                text = { Text("You won't see each other in Players or matchmaking. You can unblock anytime in Profile.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
                confirmButton = {
                    TextButton(onClick = { confirmBlock = false; onBlockOpponent(oppUserId) }) {
                        Text("BLOCK", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmBlock = false }) {
                        Text("CANCEL", color = PrintColors.Ink, style = MaterialTheme.typography.labelLarge)
                    }
                },
            )
        }

        // Ember Pass Online Sprint lobby/card view
        if (match.gameId == "ember") {
            val es = match.emberState
            val trackIdx = (es?.track ?: ui.emberTrack).coerceIn(0, EmberEngine.tracks.lastIndex)
            val carCount = (es?.carCount ?: ui.emberCarCount).coerceIn(2, 6)
            val levelIdx = (es?.level ?: ui.emberLevel).coerceIn(0, 2)
            val myFinishMs = if (match.yourMark == PlayerMark.P1) es?.p1FinishMs else es?.p2FinishMs
            val oppFinishMs = if (match.yourMark == PlayerMark.P1) es?.p2FinishMs else es?.p1FinishMs
            val oppName = if (match.yourMark == PlayerMark.P1) match.playerP2Name else match.playerP1Name
            val myName = if (match.yourMark == PlayerMark.P1) match.playerP1Name else match.playerP2Name

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PrintColors.Paper)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("EMBER PASS SPRINT · ${match.mode}", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                    Text(
                        text = if (!match.state.isTerminal() && ui.remainingTurnSec != null) "CLOCK ${ui.remainingTurnSec}s" else "ONLINE",
                        style = MaterialTheme.typography.labelLarge,
                        color = PrintColors.Vermilion,
                    )
                }

                PortraitVsHeader(
                    p1Name = match.playerP1Name,
                    p2Name = match.playerP2Name,
                    activePlayer = null,
                    p1Sub = es?.p1FinishMs?.let { EmberEngine.formatLapMillis(it) } ?: "Racing…",
                    p2Sub = es?.p2FinishMs?.let { EmberEngine.formatLapMillis(it) } ?: "Racing…",
                    compact = isLandscape,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "COURSE: ${EmberEngine.tracks[trackIdx].name.uppercase()} · $carCount CARS · ${listOf("ROOKIE", "SPORT", "PRO")[levelIdx]}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PrintColors.Ink,
                    )
                    Text(
                        "$myName: ${myFinishMs?.let { EmberEngine.formatLapMillis(it) } ?: "Not finished"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PrintColors.Ink,
                    )
                    Text(
                        "$oppName: ${oppFinishMs?.let { EmberEngine.formatLapMillis(it) } ?: "Still racing…"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PrintColors.Muted,
                    )

                    if (ui.spectatingRoomCode != null) {
                        Text(
                            "SPECTATING LIVE ROOM ${ui.spectatingRoomCode} — VOTE SABOTAGE!",
                            style = MaterialTheme.typography.headlineSmall,
                            color = PrintColors.Vermilion,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineActionButton("Rain Storm", accent = true, onClick = { onCastSabotage(match.matchId, "rain") })
                            OutlineActionButton("Oil Slick", accent = true, onClick = { onCastSabotage(match.matchId, "oil") })
                            OutlineActionButton("Barrier", accent = true, onClick = { onCastSabotage(match.matchId, "barrier") })
                            OutlineActionButton("Crosswind", accent = true, onClick = { onCastSabotage(match.matchId, "wind") })
                        }
                        OutlineActionButton("Leave Spectator Mode", onClick = onLeaveSpectate)
                    } else if (!match.state.isTerminal() && myFinishMs == null) {
                        PrintPrimaryButton(
                            text = if (es?.coopRelay == true) "Launch Co-op Relay >>" else "Launch 3D Sprint Race >>",
                            onClick = { onLaunchOnlineEmberSprint(match.matchId, trackIdx, carCount, levelIdx) },
                            reducedMotion = settings.reducedMotion,
                        )
                    } else if (!match.state.isTerminal()) {
                        Text(
                            "Your time is locked! Waiting for opponent to finish the course…",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintColors.Vermilion,
                        )
                    }
                }

                if (match.state.isTerminal()) {
                    val heading = when {
                        match.state.status == GameStatus.VOID_OUTAGE -> "Sprint Voided (Outage)"
                        match.state.status == GameStatus.DRAW -> "Dead Heat"
                        match.state.winner == match.yourMark -> "Fastest Time — Victory!"
                        else -> "2nd Place — Defeat"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PrintColors.PaperRecessed)
                            .border(1.5.dp, PrintColors.Ink)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(heading.uppercase(), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                        Text("Arena Coins earned: +${match.coinsAwardedYou}", style = MaterialTheme.typography.bodySmall, color = PrintColors.Ink)
                        PrintPrimaryButton(
                            text = "Rematch",
                            onClick = onRematchOnline,
                            reducedMotion = settings.reducedMotion,
                            modifier = Modifier.height(48.dp),
                        )
                        OutlineActionButton("Back to Lobby", onClick = onExitFinishedMatch, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineActionButton("Forfeit Sprint", onClick = { confirmResign = true }, accent = true)
                        OutlineActionButton("Report", onClick = { onReportOpponent(oppUserId, match.matchId, "STALLING") })
                        OutlineActionButton("Block", onClick = { confirmBlock = true })
                    }
                }
            }
            return
        }

        val matchGame = ArenaGameId.fromId(match.gameId) ?: ArenaGameId.GRID
        val arena = match.arenaState
        val mySeat = if (match.yourMark == PlayerMark.P1) 0 else 1
        val myTurn = if (arena != null) (!arena.isTerminal() && arena.turn == mySeat) else (!match.state.isTerminal() && match.state.currentPlayer == match.yourMark)

        val onlineBoardBlock: @Composable (Modifier) -> Unit = { mod ->
            Box(modifier = mod) {
                if (arena != null) {
                    ArenaBoardHost(
                        game = matchGame,
                        state = arena,
                        legalActions = ui.legalActions,
                        selectedSquare = ui.selectedSquare,
                        enabled = myTurn,
                        reducedMotion = settings.reducedMotion,
                        onSquareTap = onOnlineSquareTap,
                        onDirectAction = onOnlineDirectAction,
                    )
                } else {
                    GridDuelBoard(
                        state = match.state,
                        enabled = myTurn,
                        reducedMotion = settings.reducedMotion,
                        boardStyle = settings.boardStyle,
                        onCellClick = onOnlineMove,
                    )
                }
            }
        }

        val onlineControlsBlock: @Composable () -> Unit = {
            if (ui.opponentGraceSec != null && ui.opponentGraceSec > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Vermilion)
                        .padding(10.dp),
                ) {
                    Text(
                        "Opponent disconnected · ${ui.opponentGraceSec}s grace remaining.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Ink,
                    )
                }
            }

            if (arena != null && ui.pendingPromoMoves.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.5.dp, PrintColors.Ink).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("PROMOTE PAWN", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ui.pendingPromoMoves.forEach { pm ->
                            val label = when (pm.promote) {
                                5 -> "Queen"
                                4 -> "Rook"
                                3 -> "Bishop"
                                else -> "Knight"
                            }
                            OutlineActionButton(label, accent = pm.promote == 5, onClick = { onChooseOnlinePromotion(pm) })
                        }
                        OutlineActionButton("Cancel", onClick = onCancelOnlinePromotion)
                    }
                }
            }

            if (arena != null && matchGame.isDiceGame && !arena.isTerminal()) {
                val needsRoll = myTurn && ui.legalActions.any { it.roll == true }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrintDieFace(
                        value = if (matchGame == ArenaGameId.LUDO && arena.die > 0) arena.die else (match.rolledDie ?: arena.last?.die ?: 0),
                        size = 48.dp,
                    )
                    if (needsRoll) {
                        PrintPrimaryButton(
                            text = "Roll Fair Die (Server)",
                            onClick = onOnlineRollDie,
                            reducedMotion = settings.reducedMotion,
                            modifier = Modifier.weight(1f).height(48.dp),
                        )
                    } else {
                        Text(
                            text = if (myTurn && matchGame == ArenaGameId.LUDO && arena.die > 0) "Tap highlighted token A–D" else if (myTurn) "Choose your move" else "Waiting for opponent…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PrintColors.Muted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (match.state.isTerminal()) {
                val heading = when {
                    match.state.status == GameStatus.VOID_OUTAGE -> "Match Voided (Outage)"
                    match.state.status == GameStatus.DRAW -> "Draw"
                    match.state.winner == match.yourMark -> "Victory"
                    else -> "Defeat"
                }
                val eloLine = if (match.mode == "RANKED") {
                    "Elo ${if (myDelta >= 0) "+$myDelta" else "$myDelta"} · "
                } else "Unranked · "

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(heading.uppercase(), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                    Text(
                        "${eloLine}Arena Coins earned: +${match.coinsAwardedYou}",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Ink,
                    )
                    PrintPrimaryButton(
                        text = "Rematch",
                        onClick = onRematchOnline,
                        reducedMotion = settings.reducedMotion,
                        modifier = Modifier.height(48.dp),
                    )
                    OutlineActionButton("Back to Lobby", onClick = onExitFinishedMatch, modifier = Modifier.fillMaxWidth())
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineActionButton("Resign", onClick = { confirmResign = true }, accent = true)
                    OutlineActionButton("Report", onClick = { onReportOpponent(oppUserId, match.matchId, "STALLING") })
                    OutlineActionButton("Block", onClick = { confirmBlock = true })
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PrintColors.Paper)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${matchGame.title.uppercase()} · ${match.mode} · PLY ${arena?.ply ?: match.state.moveCount}", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                Text(
                    text = if (!match.state.isTerminal() && ui.remainingTurnSec != null) {
                        "CLOCK ${ui.remainingTurnSec}s"
                    } else if (ui.connectionState is SocketConnectionState.Connected) "ONLINE" else "RECONNECTING",
                    style = MaterialTheme.typography.labelLarge,
                    color = if ((ui.remainingTurnSec ?: 20) <= 5) PrintColors.Vermilion else PrintColors.Ink,
                )
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    onlineBoardBlock(Modifier.weight(1f))
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PortraitVsHeader(
                            p1Name = match.playerP1Name,
                            p2Name = match.playerP2Name,
                            activePlayer = match.state.currentPlayer,
                            p1Sub = if (matchGame.rankedEligible) "${match.playerP1Rating} Elo" else "Fox",
                            p2Sub = if (matchGame.rankedEligible) "${match.playerP2Rating} Elo" else "Raven",
                            compact = true,
                        )
                        onlineControlsBlock()
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PortraitVsHeader(
                        p1Name = match.playerP1Name,
                        p2Name = match.playerP2Name,
                        activePlayer = match.state.currentPlayer,
                        p1Sub = if (matchGame.rankedEligible) "${match.playerP1Rating} Elo" else "Fox",
                        p2Sub = if (matchGame.rankedEligible) "${match.playerP2Rating} Elo" else "Raven",
                    )
                    onlineBoardBlock(Modifier.fillMaxWidth())
                    onlineControlsBlock()
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackLineIcon(PrintColors.Ink, 20.dp)
                Spacer(Modifier.width(4.dp))
                Text("ARENA", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
            }
            Text("PLAY ONLINE", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Spacer(Modifier.width(40.dp))
        }

        // Offline primary fallback whenever server is unconfigured or unavailable
        if (!ui.isConfigured || ui.errorBanner != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintColors.PaperRecessed)
                    .border(1.5.dp, PrintColors.Ink)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    (ui.errorBanner ?: "Online play is temporarily unavailable").uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = PrintColors.Vermilion,
                )
                Text(
                    if (!ui.isConfigured) {
                        "Online play isn't available right now. Jump into an offline game below!"
                    } else {
                        "Couldn't connect right now. Check your internet or play offline below."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = PrintColors.Muted,
                )
                // Make offline choice PRIMARY whenever connection is unavailable!
                PrintPrimaryButton(
                    text = "Play Computer (Offline)",
                    onClick = onPlayComputerFallback,
                    reducedMotion = settings.reducedMotion,
                    modifier = Modifier.height(48.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineActionButton("Pass & Play", onClick = onPlayPassPlayFallback)
                    OutlineActionButton("Local Friend", onClick = onPlayLocalFriendFallback)
                    if (ui.isConfigured) OutlineActionButton("Retry", onClick = onRetryConnect, accent = true)
                }
            }
        }

        if (ui.infoBanner != null) {
            Text(ui.infoBanner, style = MaterialTheme.typography.bodySmall, color = PrintColors.Vermilion)
        }

        if (ui.isConfigured && ui.incomingInvites.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintColors.PaperRecessed)
                    .border(2.dp, PrintColors.Vermilion)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("MATCH REQUESTS (${ui.incomingInvites.size})", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                ui.incomingInvites.forEach { inv ->
                    val gLabel = if (inv.gameId == "ember") "Ember Pass" else (ArenaGameId.fromId(inv.gameId)?.title ?: "Match")
                    Column(
                        modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.RuleDecorative).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("${inv.fromName} wants to play $gLabel", style = MaterialTheme.typography.titleSmall, color = PrintColors.Ink)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlineActionButton("Accept", accent = true, onClick = { onAcceptInvite(inv.inviteId) }, modifier = Modifier.weight(1f).height(40.dp))
                            OutlineActionButton("Decline", onClick = { onDeclineInvite(inv.inviteId) }, modifier = Modifier.weight(1f).height(40.dp))
                        }
                    }
                }
            }
        }

        if (ui.isConfigured && ui.outgoingInvites.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintColors.PaperRecessed)
                    .border(1.dp, PrintColors.GridEssential)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("SENT REQUESTS", style = MaterialTheme.typography.labelLarge, color = PrintColors.Muted)
                ui.outgoingInvites.forEach { inv ->
                    val gLabel = if (inv.gameId == "ember") "Ember Pass" else (ArenaGameId.fromId(inv.gameId)?.title ?: "Match")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Waiting for ${inv.toName} · $gLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintColors.Ink,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        OutlineActionButton("Cancel", onClick = { onDeclineInvite(inv.inviteId) })
                    }
                }
            }
        }

        if (BuildConfig.DEBUG && !ui.isConfigured) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintColors.PaperRecessed)
                    .border(1.dp, PrintColors.RuleDecorative)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("LOCAL TEST SERVER", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                OutlinedTextField(
                    value = debugUrlInput,
                    onValueChange = { debugUrlInput = it },
                    label = { Text("Server address (e.g. http://192.168.1.5:8787)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineActionButton("Connect", accent = true, onClick = { onApplyDebugServerUrl(debugUrlInput) })
                    if (debugUrlInput.isNotEmpty()) {
                        OutlineActionButton("Clear", onClick = { debugUrlInput = ""; onApplyDebugServerUrl("") })
                    }
                }
            }
        }

        if (ui.isConfigured) {
            val isEmber = ui.selectedOnlineGameId == "ember"
            val selectedTitle = if (isEmber) "Ember Pass Sprint" else ui.selectedGame.title
            if (ui.searchingMode != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Vermilion)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "SEARCHING ${selectedTitle.uppercase()} ${ui.searchingMode} · ${ui.searchElapsedSec}s",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PrintColors.Ink,
                    )
                    Text(
                        "Finding an opponent for $selectedTitle…",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Muted,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineActionButton("Cancel", onClick = onCancelQueue, accent = true)
                        OutlineActionButton("Play Computer", onClick = onPlayComputerFallback)
                    }
                }
            } else if (ui.privateRoom != null) {
                val room = ui.privateRoom
                val roomTitle = if (room.gameId == "ember") "Ember Pass Sprint" else (ArenaGameId.fromId(room.gameId)?.title ?: ui.selectedGame.title)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("${roomTitle.uppercase()} · CODE: ${room.roomCode}", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                    Text("Host: ${room.hostName ?: "Waiting"} (${if (room.hostReady) "Ready" else "Not ready"})", color = PrintColors.Ink)
                    Text("Guest: ${room.guestName ?: "Waiting"} (${if (room.guestReady) "Ready" else "Not ready"})", color = PrintColors.Ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineActionButton(
                            label = if (myReady) "Unready" else "Ready",
                            accent = true,
                            onClick = { myReady = !myReady; onSetRoomReady(myReady) },
                        )
                        OutlineActionButton("Share Code", onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Join my $roomTitle room on DuelArena! Code: ${room.roomCode}")
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Room Code"))
                        })
                        OutlineActionButton("Leave", onClick = onLeaveRoom)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("CHOOSE A GAME", style = MaterialTheme.typography.labelLarge, color = PrintColors.Muted)
                        Text(
                            ui.seasonName,
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintColors.Ink,
                            maxLines = 1,
                        )
                    }
                    if (ui.onlinePlayers > 0) {
                        Text(
                            text = "${ui.onlinePlayers} ONLINE",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrintColors.Vermilion,
                            maxLines = 1,
                            softWrap = false,
                        )
                    } else if (ui.connectionState !is SocketConnectionState.Connected) {
                        Text(
                            text = if (ui.connectionState is SocketConnectionState.Unavailable) "RECONNECTING…" else "CONNECTING…",
                            style = MaterialTheme.typography.labelSmall,
                            color = PrintColors.Muted,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ArenaGameId.entries.forEach { g ->
                        val waitCount = ui.waitingByGame[g.id] ?: 0
                        OutlineActionButton(
                            label = if (waitCount > 0) "${g.title} ($waitCount)" else g.title,
                            accent = ui.selectedOnlineGameId == g.id,
                            onClick = { onSelectOnlineGame(g.id) },
                        )
                    }
                    val emberWait = ui.waitingByGame["ember"] ?: 0
                    OutlineActionButton(
                        label = if (emberWait > 0) "Ember Pass ($emberWait)" else "Ember Pass",
                        accent = isEmber,
                        onClick = { onSelectOnlineGame("ember") },
                    )
                }

                if (isEmber) {
                    val chosenCar = EmberEngine.carSpecById(selectedEmberCarId)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PrintColors.PaperRecessed)
                            .border(1.dp, PrintColors.RuleDecorative)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Ember Pass Sprint · ${EmberEngine.tracks[ui.emberTrack].name} · ${ui.emberCarCount} Cars · ${chosenCar.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintColors.Ink,
                        )
                        Text("TRACK (${EmberEngine.tracks.size} COURSES)", style = MaterialTheme.typography.labelSmall, color = PrintColors.Muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EmberEngine.tracks.forEachIndexed { idx, t ->
                                OutlineActionButton(t.name, accent = ui.emberTrack == idx, onClick = { onSelectEmberConfig(idx, null, null) })
                            }
                        }
                        Text("NUMBER OF CARS", style = MaterialTheme.typography.labelSmall, color = PrintColors.Muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (2..6).forEach { cnt ->
                                OutlineActionButton("$cnt Cars", accent = ui.emberCarCount == cnt, onClick = { onSelectEmberConfig(null, cnt, null) })
                            }
                            OutlineActionButton(
                                label = if (ui.emberCoopRelay) "Co-op Relay: ON" else "Co-op Relay: OFF",
                                accent = ui.emberCoopRelay,
                                onClick = onToggleEmberCoopRelay,
                            )
                        }
                        Text("YOUR GARAGE CAR (${chosenCar.badge})", style = MaterialTheme.typography.labelSmall, color = PrintColors.Muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EmberEngine.carCatalog.forEach { spec ->
                                OutlineActionButton(
                                    label = spec.name,
                                    accent = spec.id == chosenCar.id,
                                    onClick = { onSelectEmberCar(spec.id) },
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        "${ui.selectedGame.title} · ${ui.selectedGame.onlineTurnSeconds}s per turn · ${if (!ui.selectedGame.rankedEligible) "Casual" else "Ranked"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Muted,
                    )
                }

                PrintPrimaryButton(
                    text = "Quick Match · ${if (isEmber) "Ember Pass" else selectedTitle}",
                    onClick = onQueueQuick,
                    reducedMotion = settings.reducedMotion,
                )
                if (!isEmber && ui.selectedGame.rankedEligible) {
                    OutlineActionButton(
                        label = "Ranked Match",
                        onClick = onQueueRanked,
                        accent = true,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PrintColors.GridEssential)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("PLAY WITH A FRIEND", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                    OutlineActionButton("Create Private Room", onClick = onCreateRoom, modifier = Modifier.fillMaxWidth().height(44.dp))
                    OutlinedTextField(
                        value = roomCodeInput,
                        onValueChange = { roomCodeInput = it.uppercase().take(6) },
                        label = { Text("Enter room code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineActionButton("Join Room", onClick = { onJoinRoom(roomCodeInput) }, accent = true, modifier = Modifier.weight(1f).height(44.dp))
                        OutlineActionButton("Spectate", onClick = { onSpectateRoom(roomCodeInput) }, modifier = Modifier.weight(1f).height(44.dp))
                    }
                }

                // Players Directory: see players, follow them, and send direct match requests
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PrintColors.GridEssential)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("PLAYERS", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                        OutlineActionButton("Refresh", onClick = { onRefreshPlayers(playerSearchInput) })
                    }
                    LaunchedEffect(playerSearchInput) {
                        if (playerSearchInput.isNotEmpty()) {
                            kotlinx.coroutines.delay(320L)
                        }
                        onRefreshPlayers(playerSearchInput)
                    }
                    OutlinedTextField(
                        value = playerSearchInput,
                        onValueChange = { playerSearchInput = it.take(20) },
                        label = { Text("Search players") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val onlineCount = ui.players.count { it.isOnline }
                    val followingCount = ui.players.count { it.isFollowing }
                    val followersCount = ui.players.count { it.followsYou }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "ALL" to "All (${ui.players.size})",
                            "ONLINE" to "Online ($onlineCount)",
                            "FOLLOWING" to "Following ($followingCount)",
                            "FOLLOWERS" to "Followers ($followersCount)",
                        ).forEach { (key, lbl) ->
                            OutlineActionButton(lbl, accent = ui.playerFilterMode == key, onClick = { onSelectPlayerFilter(key) })
                        }
                    }
                    val filteredPlayers = ui.players.filter { p ->
                        when (ui.playerFilterMode) {
                            "ONLINE" -> p.isOnline
                            "FOLLOWING" -> p.isFollowing
                            "FOLLOWERS" -> p.followsYou
                            else -> true
                        }
                    }
                    if (filteredPlayers.isEmpty()) {
                        Text(
                            when (ui.playerFilterMode) {
                                "ONLINE" -> "No other players online right now."
                                "FOLLOWING" -> "You aren't following anyone yet. Tap Follow on any player!"
                                "FOLLOWERS" -> "No followers yet. Share DuelArena with friends!"
                                else -> if (ui.blockedPlayers.isNotEmpty()) {
                                    "${ui.blockedPlayers.size} blocked player(s) hidden. You can unblock them in Profile."
                                } else {
                                    "No other players yet. Share DuelArena with a friend to play together!"
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintColors.Muted,
                        )
                    } else {
                        filteredPlayers.forEach { p ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(PrintColors.PaperRecessed)
                                    .border(1.dp, PrintColors.RuleDecorative)
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    PlayerAvatarCircle(
                                        avatarId = p.avatarId,
                                        avatarData = p.avatarData,
                                        size = 40.dp,
                                        borderColor = if (p.isOnline) Color(0xFF1F9D55) else PrintColors.GridEssential,
                                        borderWidth = 1.5.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .background(if (p.isOnline) Color(0xFF1F9D55) else PrintColors.Muted.copy(alpha = 0.45f)),
                                            )
                                            Text(p.displayName, style = MaterialTheme.typography.titleSmall, color = PrintColors.Ink, maxLines = 1)
                                        }
                                        val followNote = when {
                                            p.isFollowing && p.followsYou -> " · Mutual"
                                            p.followsYou -> " · Follows you"
                                            else -> ""
                                        }
                                        Text(
                                            "${p.rating} · W${p.wins} L${p.losses}$followNote",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = PrintColors.Muted,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlineActionButton(
                                        label = when {
                                            p.isFollowing -> "Following"
                                            p.followsYou -> "Follow Back"
                                            else -> "Follow"
                                        },
                                        accent = p.isFollowing,
                                        onClick = { onToggleFollow(p) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlineActionButton(
                                        label = "Invite",
                                        accent = true,
                                        onClick = { onInvitePlayer(p.userId, p.displayName) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
