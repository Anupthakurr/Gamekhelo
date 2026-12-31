package com.duelarena.app.ui.screens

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
import androidx.compose.ui.unit.dp
import com.duelarena.app.data.local.UserSettings
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.GridDuelBoard
import com.duelarena.app.ui.components.PortraitVsHeader
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.vm.OfflineGameUiState
import com.duelarena.app.vm.OfflineMode
import com.duelarena.core.CellCoord
import com.duelarena.core.EndReason
import com.duelarena.core.GameStatus
import com.duelarena.core.PlayerMark

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineGameScreen(
    ui: OfflineGameUiState,
    settings: UserSettings,
    onCellClick: (CellCoord) -> Unit,
    onRestart: () -> Unit,
    onRematch: () -> Unit,
    onResign: () -> Unit,
    onHint: () -> Unit,
    onCancelAi: () -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenHeightDp < 520
    val isCompact = config.screenWidthDp < 360

    var confirmRestart by remember { mutableStateOf(false) }
    var confirmResign by remember { mutableStateOf(false) }

    val state = ui.state
    val p1Name = if (ui.mode == OfflineMode.COMPUTER) settings.displayName else "Player 1"
    val p2Name = if (ui.mode == OfflineMode.COMPUTER) "Computer (${ui.aiDifficulty.label})" else "Player 2"

    val resultHeading = when (state.status) {
        GameStatus.WIN -> if (state.winner == PlayerMark.P1) "$p1Name Wins" else "$p2Name Wins"
        GameStatus.DRAW -> "Draw"
        GameStatus.FORFEIT -> {
            val winner = if (state.winner == PlayerMark.P1) p1Name else p2Name
            if (state.endReason == EndReason.RESIGN) "$winner Wins · Resignation" else "$winner Wins · Forfeit"
        }
        else -> null
    }

    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            containerColor = PrintColors.Paper,
            title = { Text("Restart match?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text("The current board will be cleared and started fresh.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
            confirmButton = {
                TextButton(onClick = { confirmRestart = false; onRestart() }) {
                    Text("RESTART", style = MaterialTheme.typography.labelLarge, color = PrintColors.Vermilion)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestart = false }) {
                    Text("CANCEL", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                }
            },
        )
    }

    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { confirmResign = false },
            containerColor = PrintColors.Paper,
            title = { Text("Resign this match?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text("Your opponent will be awarded the win.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
            confirmButton = {
                TextButton(onClick = { confirmResign = false; onResign() }) {
                    Text("RESIGN", style = MaterialTheme.typography.labelLarge, color = PrintColors.Vermilion)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResign = false }) {
                    Text("KEEP PLAYING", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
                }
            },
        )
    }

    val controlsBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Status / Move counter (clearly marks untimed offline play)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "UNTIMED · MOVE #${state.moveCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PrintColors.Muted,
                )
                Text(
                    text = when {
                        state.isTerminal() -> "FINAL POSITION"
                        ui.isAiThinking -> "COMPUTER THINKING…"
                        state.currentPlayer == PlayerMark.P1 -> "$p1Name · RING"
                        else -> "$p2Name · CROSS"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.currentPlayer == PlayerMark.P1) PrintColors.Vermilion else PrintColors.Ink,
                )
            }

            // Result replaces action area BELOW the board — NEVER covers the board with a modal!
            if (resultHeading != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(resultHeading.uppercase(), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                    Text(
                        text = "Study the final position above. Rematch alternates who starts first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Muted,
                    )
                    PrintPrimaryButton(
                        text = "Rematch",
                        onClick = onRematch,
                        reducedMotion = settings.reducedMotion,
                        modifier = Modifier.height(48.dp),
                    )
                    OutlineActionButton("Restart Same Starter", onClick = onRestart)
                }
            } else if (ui.isAiThinking) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.dp, PrintColors.Ink)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Evaluating on device…", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink)
                    OutlineActionButton("Stop", onClick = onCancelAi, accent = true)
                }
            } else {
                if (ui.statusNote != null) {
                    Text(ui.statusNote, style = MaterialTheme.typography.bodySmall, color = PrintColors.Vermilion)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlineActionButton(
                        label = if (ui.isHintLoading) "Checking…" else "Hint",
                        onClick = onHint,
                    )
                    OutlineActionButton("Restart", onClick = { confirmRestart = true })
                    OutlineActionButton("Resign", onClick = { confirmResign = true }, accent = true)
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
        // Compact header bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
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
            Text(
                text = if (ui.mode == OfflineMode.COMPUTER) "VS ${ui.aiDifficulty.label.uppercase()}" else "PASS & PLAY",
                style = MaterialTheme.typography.headlineSmall,
                color = PrintColors.Ink,
            )
            OutlineActionButton(
                label = if (settings.soundEnabled) "SFX" else "MUTE",
                onClick = { onToggleSound(!settings.soundEnabled) },
            )
        }

        if (isLandscape) {
            // Side-by-side landscape composition: square board left, portraits & controls right
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GridDuelBoard(
                    state = state,
                    enabled = !ui.isAiThinking && !state.isTerminal() &&
                        (ui.mode == OfflineMode.PASS_AND_PLAY || state.currentPlayer == ui.humanMark),
                    reducedMotion = settings.reducedMotion,
                    hintCoord = ui.hint?.coord,
                    boardStyle = settings.boardStyle,
                    onCellClick = onCellClick,
                    modifier = Modifier.weight(1f),
                )
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PortraitVsHeader(
                        p1Name = p1Name,
                        p2Name = p2Name,
                        activePlayer = state.currentPlayer,
                        p1Sub = "Score ${ui.p1Wins}",
                        p2Sub = "Score ${ui.p2Wins}",
                        compact = true,
                    )
                    controlsBlock()
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PortraitVsHeader(
                    p1Name = p1Name,
                    p2Name = p2Name,
                    activePlayer = state.currentPlayer,
                    p1Sub = "Ring · ${ui.p1Wins}",
                    p2Sub = "Cross · ${ui.p2Wins}",
                    compact = isCompact,
                )

                GridDuelBoard(
                    state = state,
                    enabled = !ui.isAiThinking && !state.isTerminal() &&
                        (ui.mode == OfflineMode.PASS_AND_PLAY || state.currentPlayer == ui.humanMark),
                    reducedMotion = settings.reducedMotion,
                    hintCoord = ui.hint?.coord,
                    boardStyle = settings.boardStyle,
                    onCellClick = onCellClick,
                )

                controlsBlock()
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
fun OutlineActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    Box(
        modifier = modifier
            .border(1.dp, if (accent) PrintColors.Vermilion else PrintColors.Ink)
            .background(PrintColors.Paper)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = if (accent) PrintColors.Vermilion else PrintColors.Ink,
            maxLines = 1,
        )
    }
}
