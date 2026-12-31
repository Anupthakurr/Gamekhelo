package com.duelarena.app.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.duelarena.app.R
import com.duelarena.app.data.local.UserSettings
import com.duelarena.app.ui.components.ArenaBoardHost
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.PortraitVsHeader
import com.duelarena.app.ui.components.PrintDieFace
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.vm.ArenaMatchUiState
import com.duelarena.app.vm.OfflineMode
import com.duelarena.core.ArenaAction
import com.duelarena.core.ArenaGameId
import com.duelarena.core.PlayerMark

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArenaMatchScreen(
    ui: ArenaMatchUiState,
    settings: UserSettings,
    onSquareTap: (Int) -> Unit,
    onDirectAction: (ArenaAction) -> Unit,
    onRollDie: () -> Unit,
    onChoosePromotion: (ArenaAction) -> Unit,
    onCancelPromotion: () -> Unit,
    onRestart: () -> Unit,
    onRematch: () -> Unit,
    onResign: () -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onBackToGames: () -> Unit,
) {
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenHeightDp < 520
    val isCompact = config.screenWidthDp < 360

    var confirmRestart by remember { mutableStateOf(false) }
    var confirmResign by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }

    val st = ui.state
    val seat0Name = if (ui.mode == OfflineMode.COMPUTER && ui.humanSeat == 0) "Fox (You)" else if (ui.mode == OfflineMode.COMPUTER) "Computer" else "Fox"
    val seat1Name = if (ui.mode == OfflineMode.COMPUTER && ui.humanSeat == 1) "Raven (You)" else if (ui.mode == OfflineMode.COMPUTER) "Computer" else "Raven"
    val activeMark = if (st.isTerminal()) null else if (st.turn == 0) PlayerMark.P1 else PlayerMark.P2
    val seat0Sub = when (ui.game) {
        ArenaGameId.BOXES -> "Score ${st.score?.getOrElse(0) { 0 } ?: 0}"
        ArenaGameId.SNAKES -> "Sq ${st.b.getOrElse(0) { 0 }}"
        ArenaGameId.LUDO -> "${st.b.take(4).count { it == 56 }} / 4 home"
        else -> "Wins ${ui.seat0Wins}"
    }
    val seat1Sub = when (ui.game) {
        ArenaGameId.BOXES -> "Score ${st.score?.getOrElse(1) { 0 } ?: 0}"
        ArenaGameId.SNAKES -> "Sq ${st.b.getOrElse(1) { 0 }}"
        ArenaGameId.LUDO -> "${st.b.drop(4).take(4).count { it == 56 }} / 4 home"
        else -> "Wins ${ui.seat1Wins}"
    }

    val needsRoll = !st.isTerminal() && ui.legalActions.any { it.roll == true } &&
        (ui.mode != OfflineMode.COMPUTER || st.turn == ui.humanSeat)

    val resultHeading = when (st.result) {
        0 -> "$seat0Name Wins · ${st.reason}"
        1 -> "$seat1Name Wins · ${st.reason}"
        2 -> "Draw · ${st.reason}"
        else -> null
    }

    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            containerColor = PrintColors.Paper,
            title = { Text("Restart match?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text("Clears the current board and starts a fresh ${ui.game.title} match.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
            confirmButton = { TextButton(onClick = { confirmRestart = false; onRestart() }) { Text("RESTART", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge) } },
            dismissButton = { TextButton(onClick = { confirmRestart = false }) { Text("CANCEL", color = PrintColors.Ink, style = MaterialTheme.typography.labelLarge) } },
        )
    }

    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { confirmResign = false },
            containerColor = PrintColors.Paper,
            title = { Text("Resign match?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text("Concedes the match to your opponent.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
            confirmButton = { TextButton(onClick = { confirmResign = false; onResign() }) { Text("RESIGN", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge) } },
            dismissButton = { TextButton(onClick = { confirmResign = false }) { Text("KEEP PLAYING", color = PrintColors.Ink, style = MaterialTheme.typography.labelLarge) } },
        )
    }

    if (showRules) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            containerColor = PrintColors.Paper,
            title = { Text(ui.game.title.uppercase(), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text(ui.game.rulesSummary, style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink) },
            confirmButton = { TextButton(onClick = { showRules = false }) { Text("CLOSE", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge) } },
        )
    }

    val controlsArea: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (st.isTerminal()) "FINAL POSITION" else if (st.turn == 0) "Fox's turn" else "Raven's turn",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (st.turn == 0 && !st.isTerminal()) PrintColors.Vermilion else PrintColors.Ink,
                )
                Text(
                    text = when {
                        ui.isBotThinking -> "THINKING…"
                        ui.game == ArenaGameId.BOXES -> "${16 - ((st.score?.sum()) ?: 0)} boxes left"
                        ui.game == ArenaGameId.SNAKES && st.last?.die != null -> "ROLLED ${st.last!!.die}"
                        else -> "UNTIMED · PLY ${st.ply}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = PrintColors.Muted,
                )
            }

            if (ui.statusNote != null && !st.isTerminal()) {
                Text(ui.statusNote, style = MaterialTheme.typography.bodySmall, color = PrintColors.Vermilion)
            }

            // Inline Chess Promotion Picker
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
                            OutlineActionButton(label, accent = pm.promote == 5, onClick = { onChoosePromotion(pm) })
                        }
                        OutlineActionButton("Cancel", onClick = onCancelPromotion)
                    }
                }
            }

            // Result replaces action area BELOW the board — NEVER covers the board with a modal!
            if (resultHeading != null) {
                Column(
                    Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.5.dp, PrintColors.Ink).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(resultHeading.uppercase(), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                    PrintPrimaryButton(
                        text = "Rematch",
                        onClick = onRematch,
                        reducedMotion = settings.reducedMotion,
                        modifier = Modifier.height(46.dp),
                    )
                    OutlineActionButton("Choose Another Game", onClick = onBackToGames, modifier = Modifier.fillMaxWidth())
                }
            } else if (ui.game.isDiceGame) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrintDieFace(
                        value = if (ui.game == ArenaGameId.LUDO && st.die > 0) st.die else (st.last?.die ?: 0),
                        size = 48.dp,
                    )
                    if (needsRoll && !ui.isBotThinking) {
                        PrintPrimaryButton(
                            text = "Roll Dice",
                            onClick = onRollDie,
                            reducedMotion = settings.reducedMotion,
                            modifier = Modifier.weight(1f).height(48.dp),
                        )
                    } else {
                        Text(
                            text = if (ui.isBotThinking) "Computer rolling / moving…" else if (ui.game == ArenaGameId.LUDO && st.die > 0) "Choose token A–D" else "Waiting…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PrintColors.Muted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Footer Games / Restart / Resign bar matching reference PNGs
            Box(Modifier.fillMaxWidth().height(1.dp).background(PrintColors.RuleDecorative))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.clickable(onClick = onBackToGames).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackLineIcon(PrintColors.Ink, 16.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("Games", style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier.clickable { confirmRestart = true }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(painterResource(R.drawable.duel_ic_redo), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restart", style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                    }
                    if (!st.isTerminal()) {
                        Row(
                            modifier = Modifier.clickable { confirmResign = true }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(painterResource(R.drawable.duel_ic_flag), null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resign", style = MaterialTheme.typography.titleMedium, color = PrintColors.Vermilion)
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .padding(horizontal = if (isCompact) 12.dp else 18.dp, vertical = 10.dp),
    ) {
        // Top header bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(modifier = Modifier.clickable(onClick = onBackToGames).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BackLineIcon(PrintColors.Ink, 20.dp)
            }
            Text(stringResource(ui.game.titleRes()), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.duel_ic_sound),
                    contentDescription = if (settings.soundEnabled) "Mute sound" else "Enable sound",
                    modifier = Modifier.size(20.dp).clickable { onToggleSound(!settings.soundEnabled) },
                    alpha = if (settings.soundEnabled) 1f else 0.35f,
                )
                Box(
                    modifier = Modifier.border(1.2.dp, PrintColors.Ink).clickable { showRules = true }.padding(horizontal = 7.dp, vertical = 1.dp),
                ) {
                    Text("?", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                }
            }
        }

        if (isLandscape) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ArenaBoardHost(
                    game = ui.game,
                    state = st,
                    legalActions = ui.legalActions,
                    selectedSquare = ui.selectedSquare,
                    enabled = !ui.isBotThinking && !st.isTerminal() && (ui.mode != OfflineMode.COMPUTER || st.turn == ui.humanSeat),
                    reducedMotion = settings.reducedMotion,
                    onSquareTap = onSquareTap,
                    onDirectAction = onDirectAction,
                    modifier = Modifier.weight(1f),
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PortraitVsHeader(seat0Name, seat1Name, activeMark, seat0Sub, seat1Sub, compact = true)
                    controlsArea()
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PortraitVsHeader(seat0Name, seat1Name, activeMark, seat0Sub, seat1Sub, compact = isCompact)
                ArenaBoardHost(
                    game = ui.game,
                    state = st,
                    legalActions = ui.legalActions,
                    selectedSquare = ui.selectedSquare,
                    enabled = !ui.isBotThinking && !st.isTerminal() && (ui.mode != OfflineMode.COMPUTER || st.turn == ui.humanSeat),
                    reducedMotion = settings.reducedMotion,
                    onSquareTap = onSquareTap,
                    onDirectAction = onDirectAction,
                )
                controlsArea()
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
