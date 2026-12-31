package com.duelarena.app.ui.screens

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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duelarena.app.R
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.FriendsLineIcon
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.components.PrintQuietActionRow
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.core.AiDifficulty
import com.duelarena.core.ArenaGameId

/**
 * Matches `DuelArena_Six_Games_Kit/reference/opponent.png`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameOpponentScreen(
    game: ArenaGameId,
    hasSavedMatch: Boolean,
    selectedDifficulty: AiDifficulty,
    onlineConfigured: Boolean,
    reducedMotion: Boolean,
    onSelectDifficulty: (AiDifficulty) -> Unit,
    onContinueSaved: () -> Unit,
    onPlayComputer: () -> Unit,
    onPassAndPlay: () -> Unit,
    onPlayFriend: () -> Unit,
    onPlayOnline: () -> Unit,
    onBack: () -> Unit,
) {
    var pendingOverwriteAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showHowToPlay by remember { mutableStateOf(false) }

    fun guardOverwrite(action: () -> Unit) {
        if (hasSavedMatch) pendingOverwriteAction = action else action()
    }

    if (pendingOverwriteAction != null) {
        AlertDialog(
            onDismissRequest = { pendingOverwriteAction = null },
            containerColor = PrintColors.Paper,
            title = { Text("Replace saved match?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text("Starting a new ${game.title} match will replace your unfinished saved game.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
            confirmButton = {
                TextButton(onClick = { val go = pendingOverwriteAction; pendingOverwriteAction = null; go?.invoke() }) {
                    Text("START NEW", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwriteAction = null }) {
                    Text("KEEP SAVED", color = PrintColors.Ink, style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    if (showHowToPlay) {
        AlertDialog(
            onDismissRequest = { showHowToPlay = false },
            containerColor = PrintColors.Paper,
            title = { Text("HOW TO PLAY · ${game.title.uppercase()}", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text(game.rulesSummary, style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink) },
            confirmButton = {
                TextButton(onClick = { showHowToPlay = false }) {
                    Text("GOT IT", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BackLineIcon(PrintColors.Ink, 22.dp)
            }
            Text(stringResource(game.titleRes()), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Box(
                modifier = Modifier
                    .border(1.5.dp, PrintColors.Ink)
                    .clickable { showHowToPlay = true }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("?", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
            }
        }

        // Tightly cropped Fox vs Raven VS banner
        Image(
            painter = painterResource(R.drawable.duel_rivals),
            contentDescription = "Fox versus Raven",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(3.6f),
        )

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(painterResource(game.emblemRes()), contentDescription = null, modifier = Modifier.size(92.dp))
            Text(game.shortGoal.uppercase(), style = MaterialTheme.typography.headlineLarge, color = PrintColors.Ink, textAlign = TextAlign.Center)
            Text(
                text = game.rulesSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = PrintColors.Muted,
                textAlign = TextAlign.Center,
            )

            if (game.hasDifficulty) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiDifficulty.entries.forEach { d ->
                        val sel = selectedDifficulty == d
                        Box(
                            modifier = Modifier
                                .background(if (sel) PrintColors.Ink else PrintColors.Paper)
                                .border(1.dp, PrintColors.Ink)
                                .clickable { onSelectDifficulty(d) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(d.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (sel) PrintColors.Paper else PrintColors.Ink)
                        }
                    }
                }
            }

            if (hasSavedMatch) {
                PrintPrimaryButton(
                    text = "Continue Match",
                    onClick = onContinueSaved,
                    reducedMotion = reducedMotion,
                    trailingIconRes = R.drawable.duel_ic_dbl,
                )
            }

            PrintPrimaryButton(
                text = "Play Computer",
                onClick = { guardOverwrite(onPlayComputer) },
                leadingIconRes = R.drawable.duel_ic_chip,
                trailingIconRes = R.drawable.duel_ic_dbl,
                reducedMotion = reducedMotion,
            )

            PrintPrimaryButton(
                text = "Pass and Play",
                onClick = { guardOverwrite(onPassAndPlay) },
                darkVariant = true,
                leadingIconRes = R.drawable.duel_ic_friends,
                trailingIconRes = R.drawable.duel_ic_dbl,
                reducedMotion = reducedMotion,
            )

            Spacer(Modifier.height(4.dp))
            PrintQuietActionRow(
                title = "Play a Friend",
                subtitle = if (game == ArenaGameId.GRID) "Private code, Local Wi-Fi / Hotspot, or Pass & Play" else "Online private room (when server configured)",
                leading = { FriendsLineIcon(PrintColors.Ink, 20.dp) },
                onClick = onPlayFriend,
                reducedMotion = reducedMotion,
            )
            PrintQuietActionRow(
                title = if (game.rankedEligible) "Play Online · Ranked or Casual" else "Play Online · Casual Match",
                subtitle = if (onlineConfigured) "${game.onlineTurnSeconds}s turn clock · free pilot server" else "Offline right now — tap to see options",
                leading = {
                    androidx.compose.material3.Icon(
                        painter = painterResource(R.drawable.duel_ic_swords),
                        contentDescription = null,
                        tint = PrintColors.Ink,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailing = if (game.rankedEligible) "RANKED" else "CASUAL",
                onClick = onPlayOnline,
                reducedMotion = reducedMotion,
            )
        }
    }
}
