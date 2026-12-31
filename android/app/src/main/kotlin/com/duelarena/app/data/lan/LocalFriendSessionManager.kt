package com.duelarena.app.data.lan

import com.duelarena.core.CellCoord
import com.duelarena.core.GameStatus
import com.duelarena.core.GridDuelEngine
import com.duelarena.core.GridDuelState
import com.duelarena.core.LanMessage
import com.duelarena.core.MoveResult
import com.duelarena.core.PlayerMark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

sealed class LanStatus {
    data object Idle : LanStatus()
    data class Hosting(
        val hostIp: String,
        val port: Int,
        val inviteCode: String,
        val expiresAtMs: Long,
    ) : LanStatus()
    data object Connecting : LanStatus()
    data class Connected(
        val role: PlayerMark,
        val hostName: String,
        val guestName: String,
        val state: GridDuelState,
        val rematchRequestedBy: PlayerMark? = null,
    ) : LanStatus()
    data class Error(val message: String) : LanStatus()
    data object Closed : LanStatus()
}

/**
 * Same-Wi-Fi / phone hotspot session manager using ephemeral TCP sockets.
 * - Host runs an authoritative GridDuelEngine and validates every move.
 * - Guest authenticates using a short-lived one-time invite code (constant-time verified).
 * - Never opens a public port or requires router configuration.
 * - Closes listening and client sockets cleanly when the session ends.
 */
class LocalFriendSessionManager(
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    private val _status = MutableStateFlow<LanStatus>(LanStatus.Idle)
    val status: StateFlow<LanStatus> = _status.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var peerSocket: Socket? = null
    private var peerWriter: BufferedWriter? = null
    private var sessionJob: Job? = null

    private var isHost = false
    private var hostInviteToken: String? = null
    private var activeSessionKey: String? = null
    private var myName: String = "Host"
    private var opponentName: String = "Friend"
    private var hostState: GridDuelState = GridDuelEngine.createInitialState(PlayerMark.P1)
    private var myMark: PlayerMark = PlayerMark.P1
    private var rematchRequestedBy: PlayerMark? = null
    private val seenActions = HashSet<String>()

    fun localIpv4Address(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }

    fun startHosting(displayName: String) {
        closeSession(notifyPeer = false)
        isHost = true
        myMark = PlayerMark.P1
        myName = displayName.trim().ifEmpty { "Host" }
        val invite = generateInviteCode()
        hostInviteToken = invite
        val expiresAt = System.currentTimeMillis() + 10 * 60 * 1000L

        sessionJob = scope.launch(Dispatchers.IO) {
            try {
                val ip = localIpv4Address()
                    ?: throw IllegalStateException("No active Wi-Fi or hotspot address found.")
                val ss = ServerSocket(0)
                ss.soTimeout = 1000
                serverSocket = ss
                _status.value = LanStatus.Hosting(
                    hostIp = ip,
                    port = ss.localPort,
                    inviteCode = invite,
                    expiresAtMs = expiresAt,
                )

                var accepted: Socket? = null
                while (isActive && accepted == null) {
                    if (System.currentTimeMillis() > expiresAt) {
                        _status.value = LanStatus.Error("Invite expired. Host a new room to generate a fresh code.")
                        closeSocketsOnly()
                        return@launch
                    }
                    try {
                        accepted = ss.accept()
                    } catch (_: SocketTimeoutException) {
                        // loop to check cancellation and expiry
                    }
                }
                if (accepted == null) return@launch

                // Close listening socket immediately after one guest connects (one-time invite!)
                runCatching { ss.close() }
                serverSocket = null
                accepted.soTimeout = 0
                peerSocket = accepted

                val reader = BufferedReader(InputStreamReader(accepted.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(accepted.getOutputStream(), Charsets.UTF_8))
                peerWriter = writer

                val firstLine = reader.readLine() ?: run {
                    _status.value = LanStatus.Error("Guest disconnected before authenticating.")
                    closeSocketsOnly()
                    return@launch
                }
                val hello = json.decodeFromString<LanMessage>(firstLine)
                if (hello.type != "HELLO" || !constantTimeEquals(hello.inviteToken ?: "", invite)) {
                    sendSafe(writer, LanMessage(type = "ERROR", errorCode = "INVALID_INVITE", errorMessage = "Invalid or expired invite code."))
                    _status.value = LanStatus.Error("Rejected an unauthenticated connection attempt.")
                    closeSocketsOnly()
                    return@launch
                }

                // Consume one-time invite token immediately
                hostInviteToken = null
                val issuedKey = UUID.randomUUID().toString()
                activeSessionKey = issuedKey
                opponentName = (hello.displayName ?: "Friend").trim().take(20).ifEmpty { "Friend" }
                hostState = GridDuelEngine.createInitialState(PlayerMark.P1)
                rematchRequestedBy = null
                seenActions.clear()

                sendSafe(
                    writer,
                    LanMessage(
                        type = "WELCOME",
                        sessionKey = issuedKey,
                        yourMark = PlayerMark.P2,
                        hostName = myName,
                        guestName = opponentName,
                        state = hostState,
                    )
                )
                _status.value = LanStatus.Connected(
                    role = PlayerMark.P1,
                    hostName = myName,
                    guestName = opponentName,
                    state = hostState,
                )

                listenHostLoop(reader, writer, issuedKey)
            } catch (e: SecurityException) {
                _status.value = LanStatus.Error(
                    "Local network permission denied. Allow Nearby devices in Android Settings and retry."
                )
                closeSocketsOnly()
            } catch (e: Exception) {
                if (isActive) {
                    _status.value = LanStatus.Error(
                        "Unable to host local session (${e.message ?: "network error"}). Confirm Wi-Fi or hotspot is active and retry."
                    )
                }
                closeSocketsOnly()
            }
        }
    }

    fun joinHost(hostIp: String, port: Int, inviteCode: String, displayName: String) {
        closeSession(notifyPeer = false)
        isHost = false
        myMark = PlayerMark.P2
        myName = displayName.trim().ifEmpty { "Friend" }
        _status.value = LanStatus.Connecting

        sessionJob = scope.launch(Dispatchers.IO) {
            try {
                val cleanedIp = hostIp.trim()
                val cleanedCode = inviteCode.trim().uppercase()
                if (cleanedIp.isEmpty() || port !in 1..65535 || cleanedCode.length < 6) {
                    _status.value = LanStatus.Error("Enter the host IP, port, and 6-character invite code.")
                    return@launch
                }
                val socket = Socket()
                socket.connect(java.net.InetSocketAddress(cleanedIp, port), 6000)
                peerSocket = socket
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                peerWriter = writer

                sendSafe(writer, LanMessage(type = "HELLO", inviteToken = cleanedCode, displayName = myName))

                val line = reader.readLine()
                    ?: throw IllegalStateException("Host closed the connection.")
                val msg = json.decodeFromString<LanMessage>(line)
                if (msg.type == "ERROR") {
                    _status.value = LanStatus.Error(msg.errorMessage ?: "Invite rejected by host.")
                    closeSocketsOnly()
                    return@launch
                }
                val welcomeState = msg.state
                val welcomeKey = msg.sessionKey
                if (msg.type != "WELCOME" || welcomeState == null || welcomeKey == null) {
                    _status.value = LanStatus.Error("Unexpected response from host.")
                    closeSocketsOnly()
                    return@launch
                }

                activeSessionKey = welcomeKey
                opponentName = msg.hostName ?: "Host"
                _status.value = LanStatus.Connected(
                    role = PlayerMark.P2,
                    hostName = opponentName,
                    guestName = msg.guestName ?: myName,
                    state = welcomeState,
                )

                listenGuestLoop(reader)
            } catch (e: SecurityException) {
                _status.value = LanStatus.Error(
                    "Local network permission denied. Allow Nearby devices in Android Settings and retry."
                )
                closeSocketsOnly()
            } catch (e: Exception) {
                if (isActive) {
                    _status.value = LanStatus.Error(
                        "Could not connect to friend. Verify both phones share the same Wi-Fi or hotspot (no AP isolation), then retry."
                    )
                }
                closeSocketsOnly()
            }
        }
    }

    fun submitMove(coord: CellCoord) {
        val current = _status.value as? LanStatus.Connected ?: return
        if (current.state.isTerminal() || current.state.currentPlayer != myMark) return
        val actionId = UUID.randomUUID().toString()

        if (isHost) {
            scope.launch(Dispatchers.IO) {
                handleHostMove(PlayerMark.P1, coord.row, coord.col, actionId, hostState.version)
            }
        } else {
            val writer = peerWriter ?: return
            val key = activeSessionKey ?: return
            scope.launch(Dispatchers.IO) {
                sendSafe(
                    writer,
                    LanMessage(
                        type = "MOVE",
                        sessionKey = key,
                        row = coord.row,
                        col = coord.col,
                        actionId = actionId,
                        expectedVersion = current.state.version,
                    )
                )
            }
        }
    }

    fun resign() {
        val current = _status.value as? LanStatus.Connected ?: return
        if (current.state.isTerminal()) return
        if (isHost) {
            hostState = GridDuelEngine.resign(hostState, PlayerMark.P1)
            broadcastHostState()
        } else {
            val writer = peerWriter ?: return
            val key = activeSessionKey ?: return
            scope.launch(Dispatchers.IO) {
                sendSafe(writer, LanMessage(type = "RESIGN", sessionKey = key))
            }
        }
    }

    fun requestRematch() {
        val current = _status.value as? LanStatus.Connected ?: return
        if (!current.state.isTerminal()) return
        if (isHost) {
            if (rematchRequestedBy == PlayerMark.P2) {
                hostState = GridDuelEngine.createRematchState(hostState)
                rematchRequestedBy = null
                seenActions.clear()
            } else {
                rematchRequestedBy = PlayerMark.P1
            }
            broadcastHostState()
        } else {
            val writer = peerWriter ?: return
            val key = activeSessionKey ?: return
            scope.launch(Dispatchers.IO) {
                sendSafe(writer, LanMessage(type = "REMATCH_REQUEST", sessionKey = key))
            }
        }
    }

    fun closeSession(notifyPeer: Boolean = true) {
        if (notifyPeer) {
            val writer = peerWriter
            val key = activeSessionKey
            if (writer != null) {
                scope.launch(Dispatchers.IO) {
                    runCatching { sendSafe(writer, LanMessage(type = "CLOSE", sessionKey = key)) }
                    closeSocketsOnly()
                }
            } else {
                closeSocketsOnly()
            }
        } else {
            closeSocketsOnly()
        }
        sessionJob?.cancel()
        sessionJob = null
        hostInviteToken = null
        activeSessionKey = null
        rematchRequestedBy = null
        seenActions.clear()
        _status.value = LanStatus.Idle
    }

    private fun listenHostLoop(reader: BufferedReader, writer: BufferedWriter, expectedKey: String) {
        while (true) {
            val line = reader.readLine() ?: break
            val msg = runCatching { json.decodeFromString<LanMessage>(line) }.getOrNull() ?: continue
            if (!constantTimeEquals(msg.sessionKey ?: "", expectedKey)) {
                sendSafe(writer, LanMessage(type = "ERROR", errorCode = "UNAUTHORIZED", errorMessage = "Invalid session credential."))
                continue
            }
            when (msg.type) {
                "MOVE" -> {
                    val r = msg.row ?: continue
                    val c = msg.col ?: continue
                    val action = msg.actionId ?: continue
                    val version = msg.expectedVersion ?: continue
                    handleHostMove(PlayerMark.P2, r, c, action, version)
                }
                "RESIGN" -> {
                    hostState = GridDuelEngine.resign(hostState, PlayerMark.P2)
                    broadcastHostState()
                }
                "REMATCH_REQUEST" -> {
                    if (rematchRequestedBy == PlayerMark.P1) {
                        hostState = GridDuelEngine.createRematchState(hostState)
                        rematchRequestedBy = null
                        seenActions.clear()
                    } else {
                        rematchRequestedBy = PlayerMark.P2
                    }
                    broadcastHostState()
                }
                "CLOSE" -> {
                    _status.value = LanStatus.Closed
                    break
                }
            }
        }
        closeSocketsOnly()
        if (_status.value is LanStatus.Connected) {
            _status.value = LanStatus.Closed
        }
    }

    private fun listenGuestLoop(reader: BufferedReader) {
        while (true) {
            val line = reader.readLine() ?: break
            val msg = runCatching { json.decodeFromString<LanMessage>(line) }.getOrNull() ?: continue
            when (msg.type) {
                "STATE" -> {
                    val st = msg.state ?: continue
                    val prev = _status.value as? LanStatus.Connected
                    _status.value = LanStatus.Connected(
                        role = PlayerMark.P2,
                        hostName = msg.hostName ?: prev?.hostName ?: opponentName,
                        guestName = msg.guestName ?: prev?.guestName ?: myName,
                        state = st,
                        rematchRequestedBy = msg.rematchRequestedBy,
                    )
                }
                "ERROR" -> {
                    // non-fatal move error; host also sends latest snapshot when version mismatches
                    val syncState = msg.state
                    if (syncState != null) {
                        val prev = _status.value as? LanStatus.Connected ?: continue
                        _status.value = prev.copy(state = syncState)
                    }
                }
                "CLOSE" -> {
                    _status.value = LanStatus.Closed
                    break
                }
            }
        }
        closeSocketsOnly()
        if (_status.value is LanStatus.Connected) {
            _status.value = LanStatus.Closed
        }
    }

    private fun handleHostMove(player: PlayerMark, row: Int, col: Int, actionId: String, expectedVersion: Int) {
        val writer = peerWriter
        if (!seenActions.add(actionId)) return
        if (expectedVersion != hostState.version) {
            if (writer != null) {
                sendSafe(writer, LanMessage(type = "ERROR", errorCode = "VERSION_MISMATCH", state = hostState))
            }
            return
        }
        when (val res = GridDuelEngine.applyMove(hostState, player, CellCoord(row, col))) {
            is MoveResult.Success -> {
                hostState = res.state
                broadcastHostState()
                if (hostState.status != GameStatus.IN_PROGRESS) {
                    rematchRequestedBy = null
                }
            }
            is MoveResult.Rejected -> {
                if (player == PlayerMark.P2 && writer != null) {
                    sendSafe(writer, LanMessage(type = "ERROR", errorCode = res.error.name, state = hostState))
                }
            }
        }
    }

    private fun broadcastHostState() {
        _status.value = LanStatus.Connected(
            role = PlayerMark.P1,
            hostName = myName,
            guestName = opponentName,
            state = hostState,
            rematchRequestedBy = rematchRequestedBy,
        )
        val writer = peerWriter ?: return
        sendSafe(
            writer,
            LanMessage(
                type = "STATE",
                hostName = myName,
                guestName = opponentName,
                state = hostState,
                rematchRequestedBy = rematchRequestedBy,
            )
        )
    }

    private fun sendSafe(writer: BufferedWriter, msg: LanMessage) {
        synchronized(writer) {
            runCatching {
                writer.write(json.encodeToString(msg))
                writer.newLine()
                writer.flush()
            }
        }
    }

    private fun closeSocketsOnly() {
        runCatching { peerWriter?.close() }
        runCatching { peerSocket?.close() }
        runCatching { serverSocket?.close() }
        peerWriter = null
        peerSocket = null
        serverSocket = null
    }

    private fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }
}
