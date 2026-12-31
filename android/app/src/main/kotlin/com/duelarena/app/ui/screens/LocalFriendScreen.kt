package com.duelarena.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.duelarena.app.data.lan.LanStatus
import com.duelarena.app.data.local.UserSettings
import com.duelarena.app.ui.components.BackLineIcon
import com.duelarena.app.ui.components.GridDuelBoard
import com.duelarena.app.ui.components.PortraitVsHeader
import com.duelarena.app.ui.components.PrintPrimaryButton
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.core.CellCoord
import com.duelarena.core.GameStatus
import com.duelarena.core.PlayerMark

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalFriendScreen(
    status: LanStatus,
    settings: UserSettings,
    onHost: () -> Unit,
    onJoin: (ip: String, port: Int, inviteCode: String) -> Unit,
    onMove: (CellCoord) -> Unit,
    onResign: () -> Unit,
    onRequestRematch: () -> Unit,
    onClose: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var hostIpInput by remember { mutableStateOf("") }
    var portInput by remember { mutableStateOf("") }
    var inviteInput by remember { mutableStateOf("") }
    var permissionDeniedNote by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionDeniedNote = null
            onHost()
        } else {
            permissionDeniedNote =
                "Nearby Wi-Fi permission was denied. Enable Nearby devices in Android Settings to retry, or use Pass & Play."
        }
    }

    fun requestHostWithPermissionCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                permissionLauncher.launch(Manifest.permission.NEARBY_WIFI_DEVICES)
                return
            }
        }
        onHost()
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
                modifier = Modifier.clickable { onClose(); onBack() }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackLineIcon(PrintColors.Ink, 20.dp)
                Spacer(Modifier.width(4.dp))
                Text("FRIENDS", style = MaterialTheme.typography.labelLarge, color = PrintColors.Ink)
            }
            Text("LOCAL WI-FI", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
            Spacer(Modifier.width(40.dp))
        }

        if (permissionDeniedNote != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintColors.PaperRecessed)
                    .border(1.5.dp, PrintColors.Vermilion)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(permissionDeniedNote!!, style = MaterialTheme.typography.bodySmall, color = PrintColors.Ink)
                OutlineActionButton("Retry Permission", onClick = { requestHostWithPermissionCheck() }, accent = true)
            }
        }

        when (status) {
            is LanStatus.Idle, is LanStatus.Closed -> {
                if (status is LanStatus.Closed) {
                    Text("Local session closed.", color = PrintColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("HOST ON WI-FI OR HOTSPOT", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                    Text(
                        "No internet or cloud backend required. Creates a short-lived one-time invite and closes automatically when finished.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Muted,
                    )
                    PrintPrimaryButton(
                        text = "Host Local Match",
                        onClick = { requestHostWithPermissionCheck() },
                        reducedMotion = settings.reducedMotion,
                        modifier = Modifier.height(48.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, PrintColors.GridEssential)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("JOIN A FRIEND'S PHONE", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                    OutlinedTextField(
                        value = hostIpInput,
                        onValueChange = { hostIpInput = it },
                        label = { Text("Host IP (e.g. 192.168.43.1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = inviteInput,
                        onValueChange = { inviteInput = it.uppercase().take(6) },
                        label = { Text("One-Time 6-Char Invite Code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlineActionButton(
                        label = "Connect & Join",
                        onClick = { onJoin(hostIpInput, portInput.toIntOrNull() ?: 0, inviteInput) },
                        accent = true,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    )
                }
            }

            is LanStatus.Hosting -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Ink)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("WAITING FOR FRIEND", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Ink)
                    Text("IP: ${status.hostIp}", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink)
                    Text("Port: ${status.port}", style = MaterialTheme.typography.bodyMedium, color = PrintColors.Ink)
                    Text(
                        "INVITE CODE: ${status.inviteCode}",
                        style = MaterialTheme.typography.displaySmall,
                        color = PrintColors.Vermilion,
                    )
                    Text(
                        "Keep both phones on the same Wi-Fi or hotspot. Code expires after 10 minutes or first connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrintColors.Muted,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineActionButton("Share Invite", accent = true, onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Join my local Grid Duel match!\nIP: ${status.hostIp}\nPort: ${status.port}\nInvite Code: ${status.inviteCode}",
                                )
                            }
                            context.startActivity(Intent.createChooser(share, "Share Local Invite"))
                        })
                        OutlineActionButton("Cancel", onClick = onClose)
                    }
                }
            }

            is LanStatus.Connecting -> {
                Text("Authenticating invite with host…", color = PrintColors.Ink, style = MaterialTheme.typography.bodyMedium)
            }

            is LanStatus.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PrintColors.PaperRecessed)
                        .border(1.5.dp, PrintColors.Vermilion)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("CONNECTION ISSUE", style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                    Text(status.message, style = MaterialTheme.typography.bodySmall, color = PrintColors.Ink)
                    OutlineActionButton("Try Again", onClick = onClose)
                }
            }

            is LanStatus.Connected -> {
                val st = status.state
                val myTurn = !st.isTerminal() && st.currentPlayer == status.role

                PortraitVsHeader(
                    p1Name = status.hostName,
                    p2Name = status.guestName,
                    activePlayer = st.currentPlayer,
                    p1Sub = if (status.role == PlayerMark.P1) "You · Ring" else "Host · Ring",
                    p2Sub = if (status.role == PlayerMark.P2) "You · Cross" else "Guest · Cross",
                )

                GridDuelBoard(
                    state = st,
                    enabled = myTurn,
                    reducedMotion = settings.reducedMotion,
                    boardStyle = settings.boardStyle,
                    onCellClick = onMove,
                )

                if (st.isTerminal()) {
                    val outcome = when {
                        st.status == GameStatus.DRAW -> "Draw"
                        st.winner == status.role -> "You Win"
                        else -> "Friend Wins"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PrintColors.PaperRecessed)
                            .border(1.5.dp, PrintColors.Ink)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(outcome.uppercase(), style = MaterialTheme.typography.headlineSmall, color = PrintColors.Vermilion)
                        PrintPrimaryButton(
                            text = when {
                                status.rematchRequestedBy == status.role -> "Waiting for Friend…"
                                status.rematchRequestedBy != null -> "Accept Rematch"
                                else -> "Request Rematch"
                            },
                            enabled = status.rematchRequestedBy != status.role,
                            reducedMotion = settings.reducedMotion,
                            onClick = onRequestRematch,
                            modifier = Modifier.height(48.dp),
                        )
                    }
                } else {
                    Text(
                        text = if (myTurn) "YOUR TURN · MOVE #${st.moveCount}" else "FRIEND'S TURN · MOVE #${st.moveCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (myTurn) PrintColors.Vermilion else PrintColors.Muted,
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!st.isTerminal()) {
                        OutlineActionButton("Resign", onClick = onResign, accent = true)
                    }
                    OutlineActionButton("Close Room", onClick = onClose)
                }
            }
        }
    }
}
