package com.duelarena.app.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.duelarena.app.data.local.UserSettings
import com.duelarena.app.data.remote.SocketConnectionState
import com.duelarena.app.ui.components.ArenaBoardHost
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.GridDuelBoard
import com.duelarena.app.ui.components.PortraitVsHeader
import com.duelarena.app.ui.components.PrintDieFace
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.vm.OnlineUiState
import com.duelarena.core.ArenaAction
import com.duelarena.core.ArenaGameId
import com.duelarena.core.CellCoord
import com.duelarena.core.GameStatus
import com.duelarena.core.PlayerMark

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineHubScreen(
    ui: OnlineUiState,
    settings: UserSettings,
    onRetryConnect: () -> Unit,
    onSelectGame: (ArenaGameId) -> Unit,
    onQueueQuick: () -> Unit,
    onQueueRanked: () -> Unit,
    onCancelQueue: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: (String) -> Unit,
    onSetRoomReady: (Boolean) -> Unit,
    onLeaveRoom: () -> Unit,
    onOnlineMove: (CellCoord) -> Unit,
    onOnlineSquareTap: (Int) -> Unit,
    onOnlineDirectAction: (ArenaAction) -> Unit,
    onOnlineRollDie: () -> Unit,
    onChooseOnlinePromotion: (ArenaAction) -> Unit,
    onCancelOnlinePromotion: () -> Unit,
    onResignOnline: () -> Unit,
    onRematchOnline: () -> Unit,
    onExitFinishedMatch: () -> Unit,
    onReportOpponent: (reportedUserId: String, matchId: String?, reason: String) -> Unit,
    onBlockOpponent: (blockedUserId: String) -> Unit,
    onPlayComputerFallback: () -> Unit,
    onPlayPassPlayFallback: () -> Unit,
    onPlayLocalFriendFallback: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var roomCodeInput by remember { mutableStateOf("") }
    var myReady by remember { mutableStateOf(false) }
    var confirmResign by remember { mutableStateOf(false) }

    val match = ui.activeMatch
    if (match != null) {
        val matchGame = ArenaGameId.fromId(match.gameId) ?: ArenaGameId.GRID
        val arena = match.arenaState
        val mySeat = if (match.yourMark == PlayerMark.P1) 0 else 1
        val myTurn = if (arena != null) (!arena.isTerminal() && arena.turn == mySeat) else (!match.state.isTerminal() && match.state.currentPlayer == match.yourMark)
        val oppUserId = if (match.yourMark == PlayerMark.P1) match.playerP2Id else match.playerP1Id
        val myDelta = if (match.yourMark == PlayerMark.P1) match.ratingDeltaP1 else match.ratingDeltaP2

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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PrintColors.Paper)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${matchGame.title.uppercase()} · ${match.mode} · PLY ${arena?.ply ?: match.state.moveCount}", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                // Distinct server turn clock (60s Chess, 20s others; absent in untimed computer mode!)
                Text(
                    text = if (!match.state.isTerminal() && ui.remainingTurnSec != null) {
                        "CLOCK ${ui.remainingTurnSec}s"
                    } else if (ui.connectionState is SocketConnectionState.Connected) "ONLINE" else "RECONNECTING",
                    style = MaterialTheme.typography.labelLarge,
                    color = if ((ui.remainingTurnSec ?: 20) <= 5) PrintColors.Vermilion else PrintColors.Ink,
                )
            }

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

            PortraitVsHeader(
                p1Name = match.playerP1Name,
                p2Name = match.playerP2Name,
                activePlayer = match.state.currentPlayer,
                p1Sub = if (matchGame.rankedEligible) "${match.playerP1Rating} Elo" else "Fox",
                p2Sub = if (matchGame.rankedEligible) "${match.playerP2Rating} Elo" else "Raven",
            )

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

                if (ui.pendingPromoMoves.isNotEmpty()) {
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

                if (matchGame.isDiceGame && !arena.isTerminal()) {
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
            } else {
                GridDuelBoard(
                    state = match.state,
                    enabled = myTurn,
                    reducedMotion = settings.reducedMotion,
                    boardStyle = settings.boardStyle,
                    onCellClick = onOnlineMove,
                )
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
                    OutlineActionButton("Block", onClick = { onBlockOpponent(oppUserId) })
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
                        "No cloud backend URL is configured in this build. Play offline modes right now — zero network or account needed."
                    } else {
                        "Cloud limits or connectivity interrupted online play. Choose an offline mode below."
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

        if (ui.isConfigured) {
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
                        "SEARCHING ${ui.selectedGame.title.uppercase()} ${ui.searchingMode} · ${ui.searchElapsedSec}s",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PrintColors.Ink,
                    )
                    Text(
                        "Waiting for another human player. Bots are never silently substituted.",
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
                val roomGame = ArenaGameId.fromId(room.gameId) ?: ui.selectedGame
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("${roomGame.title.uppercase()} · CODE: ${room.roomCode}", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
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
                                putExtra(Intent.EXTRA_TEXT, "Join my ${roomGame.title} room on DuelArena! Code: ${room.roomCode}")
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Room Code"))
                        })
                        OutlineActionButton("Leave", onClick = onLeaveRoom)
                    }
                }
            } else {
                Text("SELECT ONLINE GAME", style = MaterialTheme.typography.labelLarge, color = PrintColors.Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ArenaGameId.entries.forEach { g ->
                        OutlineActionButton(
                            label = g.title,
                            accent = ui.selectedGame == g,
                            onClick = { onSelectGame(g) },
                        )
                    }
                }
                Text(
                    "${ui.selectedGame.title} · ${ui.selectedGame.onlineTurnSeconds}s clock${if (!ui.selectedGame.rankedEligible) " · Dice game (Unranked)" else " · Elo Ranked eligible"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = PrintColors.Muted,
                )
                PrintPrimaryButton(
                    text = "Quick Match (${ui.selectedGame.title})",
                    onClick = onQueueQuick,
                    reducedMotion = settings.reducedMotion,
                )
                if (ui.selectedGame.rankedEligible) {
                    OutlineActionButton(
                        label = "Ranked Match (Elo)",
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
                    Text("PRIVATE FRIEND ROOM (${ui.selectedGame.title.uppercase()})", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                    OutlineActionButton("Create 6-Char Room", onClick = onCreateRoom, modifier = Modifier.fillMaxWidth().height(44.dp))
                    OutlinedTextField(
                        value = roomCodeInput,
                        onValueChange = { roomCodeInput = it.uppercase().take(6) },
                        label = { Text("Enter 6-char room code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlineActionButton("Join Room", onClick = { onJoinRoom(roomCodeInput) }, accent = true, modifier = Modifier.fillMaxWidth().height(44.dp))
                }
            }
        }
    }
}
