package com.duelarena.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.duelarena.app.data.local.LocalAchievementEntity
import com.duelarena.app.data.local.MatchHistoryEntity
import com.duelarena.app.data.local.UserSettings
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.FriendsLineIcon
import com.duelarena.app.ui.components.GridDuelBoard
import com.duelarena.app.ui.components.PlayerAvatarCircle
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.components.encodePickedPhotoToDataUrl
import com.duelarena.app.ui.components.PrintQuietActionRow
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.vm.OnlineUiState
import com.duelarena.core.CellCoord
import com.duelarena.core.CuratedProfileCatalog
import com.duelarena.core.GridDuelEngine
import com.duelarena.core.MoveResult
import com.duelarena.core.PlayerMark

@Composable
fun FriendHubScreen(
    onlineConfigured: Boolean,
    reducedMotion: Boolean,
    onPassAndPlay: () -> Unit,
    onLocalWifi: () -> Unit,
    onOnlinePrivateRoom: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BackLineIcon(PrintColors.Ink, 20.dp)
                Spacer(Modifier.width(4.dp))
                Text("ARENA", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
            }
            Text("PLAY A FRIEND", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Spacer(Modifier.width(40.dp))
        }

        PrintQuietActionRow(
            title = "Pass & Play",
            subtitle = "Share this phone offline — alternating starters on rematch.",
            leading = { FriendsLineIcon(PrintColors.Ink, 22.dp) },
            trailing = "OFFLINE",
            onClick = onPassAndPlay,
            reducedMotion = reducedMotion,
        )
        PrintQuietActionRow(
            title = "Local Wi-Fi / Hotspot",
            subtitle = "Two phones on the same network with a one-time invite code.",
            leading = { FriendsLineIcon(PrintColors.Ink, 22.dp) },
            trailing = "NO NET",
            onClick = onLocalWifi,
            reducedMotion = reducedMotion,
        )
        PrintQuietActionRow(
            title = "Online Room Code",
            subtitle = if (onlineConfigured) "Create or join a private room with a code." else "Currently offline — try again later.",
            leading = { FriendsLineIcon(PrintColors.Ink, 22.dp) },
            trailing = if (onlineConfigured) "ONLINE" else "OFFLINE",
            onClick = onOnlinePrivateRoom,
            reducedMotion = reducedMotion,
        )
    }
}

@Composable
fun RanksScreen(
    onlineUi: OnlineUiState,
    localHistory: List<MatchHistoryEntity>,
    onRefreshOnline: () -> Unit,
    onJoinTournament: (String) -> Unit,
    onJoinClub: (String) -> Unit = {},
    onPlayComputerFallback: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("RANKS & CLUBS", style = MaterialTheme.typography.headlineLarge, color = PrintColors.Ink)
                Text(onlineUi.seasonName.uppercase(), style = MaterialTheme.typography.labelSmall, color = PrintColors.Vermilion)
            }
            if (onlineUi.isConfigured) {
                OutlineActionButton("Refresh", onClick = onRefreshOnline)
            }
        }

        if (onlineUi.clubs.isNotEmpty()) {
            Text("CLUBS & TEAMS", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            onlineUi.clubs.forEach { club ->
                Row(
                    modifier = Modifier.fillMaxWidth().border(1.dp, if (club.isMember) PrintColors.Vermilion else PrintColors.GridEssential).padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("[${club.tag}] ${club.name}", style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                        Text("${club.motto} · ${club.memberCount} members", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                    }
                    if (club.isMember) {
                        Text("JOINED", style = MaterialTheme.typography.labelLarge, color = PrintColors.Vermilion)
                    } else {
                        OutlineActionButton("Join Club", onClick = { onJoinClub(club.id) }, accent = true)
                    }
                }
            }
        }

        if (!onlineUi.isConfigured || onlineUi.leaderboard.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintColors.PaperRecessed)
                    .border(1.dp, PrintColors.RuleDecorative)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (onlineUi.isConfigured) "NO RANKED MATCHES YET" else "ONLINE LEADERBOARD OFFLINE",
                    style = MaterialTheme.typography.headlineSmall,
                    color = PrintColors.Ink,
                )
                Text(
                    "Only ranked public human matches affect Elo. Local play stays on your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PrintColors.Muted,
                )
                OutlineActionButton("Play Computer", onClick = onPlayComputerFallback, accent = true)
            }
        } else {
            onlineUi.leaderboard.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PrintColors.RuleDecorative)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("#${entry.rank}  ${entry.displayName} · ${entry.tier}", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink)
                    Text("${entry.rating}", style = MaterialTheme.typography.titleLarge, color = PrintColors.Vermilion)
                }
            }
        }

        if (onlineUi.tournaments.isNotEmpty()) {
            Text("FREE TOURNAMENTS", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            onlineUi.tournaments.forEach { t ->
                Column(
                    modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.GridEssential).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(t.title, style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                    Text("${t.joinedCount}/${t.maxPlayers} · Badge: ${t.badgeReward}", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                    if (!t.isJoined && t.status == "OPEN") {
                        OutlineActionButton("Join Free", onClick = { onJoinTournament(t.id) }, accent = true)
                    }
                }
            }
        }

        Text("LOCAL MATCH HISTORY", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
        if (localHistory.isEmpty()) {
            Text("Finish a match to record your local history here.", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
        } else {
            localHistory.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PrintColors.RuleDecorative)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("vs ${item.opponentName}", style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                        Text("${item.mode} · ${item.movesCount} moves", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                    }
                    Text(
                        item.result,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (item.result == "WIN") PrintColors.Vermilion else PrintColors.Ink,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockerScreen(
    settings: UserSettings,
    achievements: List<LocalAchievementEntity>,
    onlineUi: OnlineUiState,
    onSelectBoardStyle: (String) -> Unit,
    onUnlockCosmetic: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("LOCKER", style = MaterialTheme.typography.headlineLarge, color = PrintColors.Ink)
        Text(
            "Earned cosmetics only — non-purchasable, non-transferable, and zero gameplay advantage.",
            style = MaterialTheme.typography.bodySmall,
            color = PrintColors.Muted,
        )

        Text("BOARD PAPER SURFACE", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("paper" to "Warm Paper", "parchment" to "Parchment", "newsprint" to "Newsprint").forEach { (id, label) ->
                val selected = settings.boardStyle == id
                Box(
                    modifier = Modifier
                        .background(if (selected) PrintColors.Ink else PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .clickable { onSelectBoardStyle(id) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (selected) PrintColors.Paper else PrintColors.Ink)
                }
            }
        }

        if (onlineUi.cosmetics.isNotEmpty()) {
            Text("ONLINE COSMETICS (${onlineUi.profile?.coins ?: 0} COINS)", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            onlineUi.cosmetics.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.RuleDecorative).padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                        Text("${item.costCoins} Arena Coins", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                    }
                    if (item.owned) {
                        Text("OWNED", style = MaterialTheme.typography.labelLarge, color = PrintColors.Vermilion)
                    } else {
                        OutlineActionButton("Unlock", onClick = { onUnlockCosmetic(item.id) })
                    }
                }
            }
        }

        Text("LOCAL BADGES", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
        achievements.forEach { a ->
            val unlocked = a.unlockedAtMs != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (unlocked) PrintColors.PaperRecessed else PrintColors.Paper)
                    .border(1.dp, if (unlocked) PrintColors.Ink else PrintColors.RuleDecorative)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(a.title, style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                    Text(a.description, style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                }
                Text(
                    if (unlocked) "EARNED" else "LOCKED",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unlocked) PrintColors.Vermilion else PrintColors.Muted,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    settings: UserSettings,
    onlineUi: OnlineUiState,
    serverUrl: String,
    privacyPolicyUrl: String,
    deleteAccountUrl: String,
    onUpdateName: (String) -> Unit,
    onUpdateProfile: (name: String?, avatarId: String?, avatarData: String?) -> Unit = { n, _, _ -> if (n != null) onUpdateName(n) },
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onSelectOrientation: (String) -> Unit,
    onReplayIntro: () -> Unit,
    onGenerateDeletionCode: () -> Unit,
    onLogout: () -> Unit,
    onDeleteProfile: () -> Unit,
    onUnblockPlayer: (String) -> Unit = {},
    onClearHistory: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPrivacyNote by remember { mutableStateOf(false) }
    var confirmDeleteProfile by remember { mutableStateOf(false) }
    var nameInput by remember(settings.displayName) { mutableStateOf(settings.displayName) }
    var photoStatus by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val encoded = withContext(Dispatchers.IO) { encodePickedPhotoToDataUrl(context, uri) }
                if (encoded != null) {
                    onUpdateProfile(null, null, encoded)
                    photoStatus = "Photo updated!"
                } else {
                    photoStatus = "Couldn't use that image — try another photo."
                }
            }
        }
    }

    if (confirmDeleteProfile) {
        AlertDialog(
            onDismissRequest = { confirmDeleteProfile = false },
            containerColor = PrintColors.Paper,
            title = { Text("Delete guest profile?", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink) },
            text = { Text("Removes your online guest profile, sessions, ratings, history, and block list immediately.", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Muted) },
            confirmButton = {
                TextButton(onClick = { confirmDeleteProfile = false; onDeleteProfile() }) {
                    Text("DELETE", color = PrintColors.Vermilion, style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteProfile = false }) {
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
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("PROFILE & SETTINGS", style = MaterialTheme.typography.headlineLarge, color = PrintColors.Ink)

        // Custom Name & Profile Picture
        Column(
            modifier = Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.5.dp, PrintColors.Ink).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("YOUR PROFILE", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PlayerAvatarCircle(
                    avatarId = settings.avatarId,
                    avatarData = settings.avatarData,
                    size = 72.dp,
                    borderColor = PrintColors.Ink,
                    borderWidth = 2.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(settings.displayName, style = MaterialTheme.typography.titleMedium, color = PrintColors.Ink)
                    if (onlineUi.profile != null) {
                        val followersCount = onlineUi.players.count { it.followsYou }
                        val followingCount = onlineUi.players.count { it.isFollowing }
                        Text(
                            "$followersCount Followers · $followingCount Following",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintColors.Muted,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlineActionButton(
                            label = "Choose Photo",
                            accent = true,
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                        if (settings.avatarData.isNotBlank()) {
                            OutlineActionButton(
                                label = "Remove",
                                onClick = {
                                    onUpdateProfile(null, null, "")
                                    photoStatus = "Photo removed"
                                },
                            )
                        }
                    }
                    if (photoStatus != null) {
                        Text(photoStatus!!, style = MaterialTheme.typography.bodySmall, color = PrintColors.Vermilion)
                    }
                }
            }

            Text("OR PICK AN ICON", style = MaterialTheme.typography.labelSmall, color = PrintColors.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CuratedProfileCatalog.avatars.forEach { (avId, _) ->
                    val selected = settings.avatarData.isBlank() && settings.avatarId == avId
                    Box(
                        modifier = Modifier
                            .clickable {
                                onUpdateProfile(null, avId, "")
                                photoStatus = null
                            }
                            .padding(2.dp),
                    ) {
                        PlayerAvatarCircle(
                            avatarId = avId,
                            avatarData = null,
                            size = 42.dp,
                            borderColor = if (selected) PrintColors.Vermilion else PrintColors.GridEssential,
                            borderWidth = if (selected) 2.5.dp else 1.dp,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { next ->
                        nameInput = next.filter { it.isLetterOrDigit() || it == ' ' || it == '_' || it == '-' || it == '.' }.take(18)
                    },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlineActionButton(
                    label = "Save",
                    accent = true,
                    onClick = {
                        val cleaned = nameInput.trim().replace(Regex("\\s+"), " ")
                        if (cleaned.length >= 2) {
                            onUpdateProfile(cleaned, null, null)
                            photoStatus = "Name saved!"
                        } else {
                            photoStatus = "Enter at least 2 characters."
                        }
                    },
                )
            }

            Text("QUICK NAMES", style = MaterialTheme.typography.labelSmall, color = PrintColors.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CuratedProfileCatalog.aliases.forEach { alias ->
                    val sel = settings.displayName == alias
                    Box(
                        modifier = Modifier
                            .background(if (sel) PrintColors.Ink else PrintColors.Paper)
                            .border(1.dp, PrintColors.Ink)
                            .clickable {
                                nameInput = alias
                                onUpdateProfile(alias, null, null)
                                photoStatus = "Name saved!"
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text(alias, style = MaterialTheme.typography.labelSmall, color = if (sel) PrintColors.Paper else PrintColors.Ink)
                    }
                }
            }
        }

        // Followers list (people who follow you)
        if (onlineUi.profile != null) {
            val followers = onlineUi.players.filter { it.followsYou }
            Column(
                modifier = Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.dp, PrintColors.RuleDecorative).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("FOLLOWERS (${followers.size})", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                if (followers.isEmpty()) {
                    Text("No followers yet.", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                } else {
                    followers.forEach { f ->
                        Row(
                            modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.RuleDecorative).background(PrintColors.Paper).padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PlayerAvatarCircle(avatarId = f.avatarId, avatarData = f.avatarData, size = 34.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.displayName, style = MaterialTheme.typography.titleSmall, color = PrintColors.Ink, maxLines = 1)
                                Text(
                                    if (f.isFollowing) "Mutual · ${f.rating}" else "Follows you · ${f.rating}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PrintColors.Muted,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Blocked players list with one-tap Unblock
        if (onlineUi.blockedPlayers.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.dp, PrintColors.RuleDecorative).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("BLOCKED PLAYERS (${onlineUi.blockedPlayers.size})", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                onlineUi.blockedPlayers.forEach { b ->
                    Row(
                        modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.RuleDecorative).background(PrintColors.Paper).padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(b.displayName, style = MaterialTheme.typography.titleSmall, color = PrintColors.Ink, modifier = Modifier.weight(1f))
                        OutlineActionButton("Unblock", accent = true, onClick = { onUnblockPlayer(b.userId) })
                    }
                }
            }
        }

        // Guest online account controls
        onlineUi.profile?.let { p ->
            Column(
                modifier = Modifier.fillMaxWidth().border(1.5.dp, PrintColors.Ink).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("ONLINE GUEST · ${p.tier} (${p.rating})", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                Text("W ${p.wins} · L ${p.losses} · D ${p.draws} · ${p.coins} Arena Coins", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                Text("Uninstalling may lose guest access. Save a Deletion Code before uninstalling.", style = MaterialTheme.typography.bodySmall, color = PrintColors.Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineActionButton("Deletion Code", onClick = onGenerateDeletionCode)
                    OutlineActionButton("Log Out", onClick = onLogout)
                    OutlineActionButton("Delete Profile", onClick = { confirmDeleteProfile = true }, accent = true)
                }
                onlineUi.deletionCodePreview?.let { code ->
                    Text("Saved Code (shown once): $code", style = MaterialTheme.typography.titleMedium, color = PrintColors.Vermilion)
                }
            }
        }

        // Toggles & Replay Intro
        Column(
            modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.RuleDecorative).padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            PrintToggleRow("Sound effects", settings.soundEnabled, onToggleSound)
            PrintToggleRow("Haptic feedback", settings.hapticsEnabled, onToggleHaptics)
            PrintToggleRow("Reduced motion", settings.reducedMotion, onToggleReducedMotion)
        }

        // Screen Orientation (works even when Android Auto-Rotate is disabled)
        Column(
            modifier = Modifier.fillMaxWidth().border(1.dp, PrintColors.RuleDecorative).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("SCREEN ORIENTATION · ${settings.orientationMode}", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AUTO" to "Auto", "LANDSCAPE" to "Landscape", "PORTRAIT" to "Portrait").forEach { (modeKey, modeLabel) ->
                    val sel = settings.orientationMode == modeKey
                    Box(
                        modifier = Modifier
                            .background(if (sel) PrintColors.Ink else PrintColors.Paper)
                            .border(1.dp, PrintColors.Ink)
                            .clickable { onSelectOrientation(modeKey) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(modeLabel.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (sel) PrintColors.Paper else PrintColors.Ink)
                    }
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineActionButton("Replay Intro", onClick = onReplayIntro)
            OutlineActionButton("Clear Local History", onClick = onClearHistory, accent = true)
        }

        // Privacy & local endpoint notes
        Column(
            modifier = Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.dp, PrintColors.RuleDecorative).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("PRIVACY & DATA", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Text(
                "No ads, no purchases, and no tracking.",
                style = MaterialTheme.typography.bodySmall,
                color = PrintColors.Muted,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineActionButton("Privacy Policy", accent = true, onClick = {
                    if (privacyPolicyUrl.startsWith("https://")) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(privacyPolicyUrl)))
                    } else {
                        showPrivacyNote = !showPrivacyNote
                    }
                })
                if (deleteAccountUrl.startsWith("https://")) {
                    OutlineActionButton("Delete Web Page", onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deleteAccountUrl)))
                    })
                }
            }
            if (showPrivacyNote) {
                Text(
                    "Offline games stay on your phone. Online play saves only your player name, rating, and recent matches.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PrintColors.Ink,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PrintToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun TutorialScreen(
    settings: UserSettings,
    onComplete: () -> Unit,
    onBack: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var boardState by remember {
        mutableStateOf(
            GridDuelEngine.createFromBoardRows(
                listOf("0000000", "0000000", "0111100", "0222000", "0000000", "0000000", "0000000"),
                firstPlayer = PlayerMark.P1,
            )
        )
    }
    var feedback by remember { mutableStateOf("Tap the ringed cell on row 3, column 6 to complete five vermilion rings.") }
    val targetCell = if (step == 0) CellCoord(2, 5) else CellCoord(3, 4)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintColors.Paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.clickable(onClick = onBack).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BackLineIcon(PrintColors.Ink, 20.dp)
                Spacer(Modifier.width(4.dp))
                Text("ARENA", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
            }
            Text("TUTORIAL ${step + 1}/2", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Spacer(Modifier.width(40.dp))
        }

        Box(modifier = Modifier.fillMaxWidth().background(PrintColors.PaperRecessed).border(1.dp, PrintColors.Ink).padding(12.dp)) {
            Text(feedback, style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink)
        }

        GridDuelBoard(
            state = boardState,
            enabled = step < 2 && !boardState.isTerminal(),
            reducedMotion = settings.reducedMotion,
            hintCoord = if (step < 2) targetCell else null,
            boardStyle = settings.boardStyle,
            onCellClick = { coord ->
                if (coord != targetCell) {
                    feedback = "Tap the highlighted target cell to complete this lesson."
                    return@GridDuelBoard
                }
                val res = GridDuelEngine.applyMove(boardState, PlayerMark.P1, coord)
                if (res is MoveResult.Success) {
                    boardState = res.state
                    if (step == 0) {
                        step = 1
                        boardState = GridDuelEngine.createFromBoardRows(
                            listOf("0000000", "0000000", "0110000", "0222200", "0000000", "0000000", "0000000"),
                            firstPlayer = PlayerMark.P1,
                        )
                        feedback = "Now block the four ink crosses on row 4."
                    } else {
                        step = 2
                        feedback = "Complete. Five or more in a row wins horizontally, vertically, or diagonally. Rematches swap starters."
                        onComplete()
                    }
                }
            },
        )

        if (step == 2) {
            PrintPrimaryButton(text = "Start Playing", onClick = onBack, reducedMotion = settings.reducedMotion)
        }
    }
}
