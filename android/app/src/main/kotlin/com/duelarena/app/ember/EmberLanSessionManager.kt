package com.duelarena.app.ember

import com.duelarena.core.EmberLanBeacon
import com.duelarena.core.EmberLanMatchMode
import com.duelarena.core.EmberLanPacket
import com.duelarena.core.EmberLanRole
import com.duelarena.core.EmberLanRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList

data class EmberLanRemoteCarState(
    val name: String = "Friend",
    val carId: String = "gt_ember",
    val s: Double = 0.0,
    val x: Double = 1.6,
    val v: Double = 0.0,
    val yaw: Double = 0.0,
    val roll: Double = 0.0,
    val steer: Double = 0.0,
    val jumpY: Double = 0.0,
    val brake: Boolean = false,
    val boost: Boolean = false,
    val finishMillis: Long = 0L,
    val topKmh: Int = 0,
    val forfeited: Boolean = false,
)

sealed class EmberLanStatus {
    data object Idle : EmberLanStatus()
    data class HostingLobby(
        val hostIp: String,
        val port: Int,
        val inviteCode: String,
        val trackId: Int,
        val matchMode: EmberLanMatchMode,
        val guestName: String? = null,
        val guestCarId: String? = null,
        val spectatorCount: Int = 0,
    ) : EmberLanStatus()
    data class Connecting(val target: String) : EmberLanStatus()
    data class JoinedLobby(
        val role: EmberLanRole,
        val hostName: String,
        val trackId: Int,
        val matchMode: EmberLanMatchMode,
    ) : EmberLanStatus()
    data class ActiveMatch(
        val role: EmberLanRole,
        val matchMode: EmberLanMatchMode,
        val trackId: Int,
        val localName: String,
        val localCarId: String,
        val remoteHost: EmberLanRemoteCarState,
        val remoteGuest: EmberLanRemoteCarState,
        val incomingDuelOfferFrom: String? = null,
        val activePrivateDuelAccepted: Boolean = false,
        val rematchRequestedByRemote: Boolean = false,
        val rematchRequestedByLocal: Boolean = false,
        val launchNonce: Long = 0L,
    ) : EmberLanStatus()
    data class Error(val message: String) : EmberLanStatus()
}

/**
 * Same-Wi-Fi / Hotspot LAN multiplayer manager for Ember Pass.
 * Supports:
 * - UDP LAN beacon discovery + manual IP:Port & one-time invite code join
 * - 1v1 LAN Race & Private Free-Roam Street Duels (Accept / Decline challenge)
 * - Read-only LAN Spectator slots (no input authority or race rewards)
 * - Clean forfeit on disconnect and mutual rematch negotiation
 */
class EmberLanSessionManager(
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val secureRandom = SecureRandom()

    private val _status = MutableStateFlow<EmberLanStatus>(EmberLanStatus.Idle)
    val status: StateFlow<EmberLanStatus> = _status.asStateFlow()

    private val _discoveredHosts = MutableStateFlow<List<EmberLanBeacon>>(emptyList())
    val discoveredHosts: StateFlow<List<EmberLanBeacon>> = _discoveredHosts.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var beaconSocket: DatagramSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private var hostJob: Job? = null
    private var beaconJob: Job? = null
    private var discoveryJob: Job? = null
    private var clientJob: Job? = null

    private data class ClientSlot(
        val socket: Socket,
        val writer: BufferedWriter,
        var role: EmberLanRole,
        var name: String,
        var carId: String,
    )

    private val connectedClients = CopyOnWriteArrayList<ClientSlot>()
    private var clientOutboundWriter: BufferedWriter? = null
    private var localRole: EmberLanRole = EmberLanRole.HOST
    private var localName: String = "Driver"
    private var localCarId: String = "gt_ember"
    private var currentTrackId: Int = 0
    private var currentMatchMode: EmberLanMatchMode = EmberLanMatchMode.LAN_RACE
    private var hostInviteCode: String = ""

    fun localIpv4Address(): String? = runCatching {
        val nis = NetworkInterface.getNetworkInterfaces() ?: return null
        var fallback: String? = null
        for (ni in nis) {
            if (!ni.isUp || ni.isLoopback) continue
            for (addr in ni.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val ip = addr.hostAddress ?: continue
                    if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) return ip
                    if (fallback == null) fallback = ip
                }
            }
        }
        fallback
    }.getOrNull()

    fun startDiscovery() {
        stopDiscovery()
        discoveryJob = scope.launch(Dispatchers.IO) {
            val seen = LinkedHashMap<String, EmberLanBeacon>()
            runCatching {
                val ds = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(EmberLanRules.DISCOVERY_UDP_PORT))
                    soTimeout = 900
                }
                discoverySocket = ds
                val buf = ByteArray(1024)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        ds.receive(pkt)
                        val raw = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val beacon = json.decodeFromString<EmberLanBeacon>(raw)
                            .copy(hostIp = pkt.address?.hostAddress ?: "", sentAtMs = System.currentTimeMillis())
                        val myPort = serverSocket?.localPort ?: -1
                        val isSelf = myPort > 0 && beacon.port == myPort
                        if (beacon.hostIp.isNotEmpty() && beacon.port > 0 && !isSelf) {
                            seen["${beacon.hostIp}:${beacon.port}"] = beacon
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                    val now = System.currentTimeMillis()
                    seen.entries.removeIf { now - it.value.sentAtMs > 4500L }
                    _discoveredHosts.value = seen.values.toList()
                }
            }
            closeDiscoverySocketOnly()
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        closeDiscoverySocketOnly()
        _discoveredHosts.value = emptyList()
    }

    fun startHosting(
        displayName: String,
        carId: String,
        trackId: Int,
        matchMode: EmberLanMatchMode,
    ) {
        closeSession(notify = false)
        localRole = EmberLanRole.HOST
        localName = displayName.trim().ifEmpty { "Host" }.take(18)
        localCarId = carId
        currentTrackId = trackId
        currentMatchMode = matchMode
        val invite = generateInviteCode()
        hostInviteCode = invite

        hostJob = scope.launch(Dispatchers.IO) {
            try {
                val ip = localIpv4Address()
                    ?: throw IllegalStateException("Connect two phones to the same Wi-Fi or Hotspot first.")
                val ss = ServerSocket(0).apply { soTimeout = 1000 }
                serverSocket = ss
                val expiresAt = System.currentTimeMillis() + EmberLanRules.INVITE_TTL_MS
                _status.value = EmberLanStatus.HostingLobby(
                    hostIp = ip,
                    port = ss.localPort,
                    inviteCode = invite,
                    trackId = trackId,
                    matchMode = matchMode,
                )

                // Start LAN UDP beacon broadcaster while lobby is open
                beaconJob = scope.launch(Dispatchers.IO) {
                    runCatching {
                        val bs = DatagramSocket().apply { broadcast = true }
                        beaconSocket = bs
                        val bAddr = InetAddress.getByName("255.255.255.255")
                        while (isActive && _status.value is EmberLanStatus.HostingLobby) {
                            val st = _status.value as? EmberLanStatus.HostingLobby ?: break
                            val payload = json.encodeToString(
                                EmberLanBeacon(
                                    hostName = localName,
                                    hostIp = ip,
                                    port = st.port,
                                    inviteCode = invite,
                                    trackId = st.trackId,
                                    matchMode = st.matchMode,
                                    acceptingRacers = st.guestName == null,
                                    acceptingSpectators = st.spectatorCount < 2,
                                ),
                            ).toByteArray(Charsets.UTF_8)
                            runCatching { bs.send(DatagramPacket(payload, payload.size, bAddr, EmberLanRules.DISCOVERY_UDP_PORT)) }
                            delay(900L)
                        }
                    }
                    runCatching { beaconSocket?.close() }
                    beaconSocket = null
                }

                while (isActive && System.currentTimeMillis() < expiresAt) {
                    val sock = try {
                        ss.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    handleIncomingHostPeer(sock)
                }
            } catch (ex: Exception) {
                _status.value = EmberLanStatus.Error(ex.message ?: "Unable to open LAN room.")
                closeSession(notify = false)
            }
        }
    }

    private fun handleIncomingHostPeer(sock: Socket) {
        scope.launch(Dispatchers.IO) {
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))
                val firstLine = reader.readLine() ?: throw IllegalStateException("Closed before handshake.")
                val hello = json.decodeFromString<EmberLanPacket>(firstLine)
                if (hello.type != "HELLO" || !EmberLanRules.constantTimeEquals(hostInviteCode, hello.inviteCode.trim().uppercase())) {
                    writePacket(writer, EmberLanPacket(type = "REJECT", message = "Invalid invite code."))
                    sock.close()
                    return@launch
                }
                val wantSpectator = hello.senderRole == EmberLanRole.SPECTATOR.name
                val hasRacerAlready = connectedClients.any { it.role == EmberLanRole.RACER }
                val assignedRole = if (wantSpectator || hasRacerAlready) EmberLanRole.SPECTATOR else EmberLanRole.RACER
                val peerName = hello.senderName.trim().ifEmpty { "Friend" }.take(18)
                val slot = ClientSlot(sock, writer, assignedRole, peerName, hello.carId)
                connectedClients += slot

                writePacket(
                    writer,
                    EmberLanPacket(
                        type = "WELCOME",
                        senderName = localName,
                        senderRole = assignedRole.name,
                        trackId = currentTrackId,
                        carId = localCarId,
                        matchMode = currentMatchMode.wire,
                    ),
                )

                val st = _status.value
                if (st is EmberLanStatus.HostingLobby) {
                    _status.value = if (assignedRole == EmberLanRole.RACER) {
                        st.copy(guestName = peerName, guestCarId = hello.carId)
                    } else {
                        st.copy(spectatorCount = connectedClients.count { it.role == EmberLanRole.SPECTATOR })
                    }
                }

                // Read packets from this client cleanly
                while (isActive) {
                    val line = reader.readLine() ?: break
                    val pkt = runCatching { json.decodeFromString<EmberLanPacket>(line) }.getOrNull() ?: continue
                    processHostSidePacket(slot, pkt)
                }
            } catch (_: Exception) {
            } finally {
                val dropped = connectedClients.firstOrNull { it.socket === sock }
                if (dropped != null) {
                    connectedClients.remove(dropped)
                    onPeerDisconnectedHostSide(dropped)
                }
                runCatching { sock.close() }
            }
        }
    }

    fun launchHostedLanMatch() {
        val lobby = _status.value as? EmberLanStatus.HostingLobby ?: return
        val racer = connectedClients.firstOrNull { it.role == EmberLanRole.RACER } ?: return
        stopBeaconOnly()
        val active = EmberLanStatus.ActiveMatch(
            role = EmberLanRole.HOST,
            matchMode = lobby.matchMode,
            trackId = lobby.trackId,
            localName = localName,
            localCarId = localCarId,
            remoteHost = EmberLanRemoteCarState(name = localName, carId = localCarId),
            remoteGuest = EmberLanRemoteCarState(name = racer.name, carId = racer.carId),
            launchNonce = System.currentTimeMillis(),
        )
        _status.value = active
        val startPkt = EmberLanPacket(
            type = "START",
            senderName = localName,
            senderRole = EmberLanRole.HOST.name,
            trackId = lobby.trackId,
            carId = localCarId,
            matchMode = lobby.matchMode.wire,
            message = racer.name,
            inviteCode = racer.carId,
        )
        scope.launch(Dispatchers.IO) { broadcastToClients(startPkt) }
    }

    fun joinSession(
        hostIp: String,
        port: Int,
        inviteCode: String,
        displayName: String,
        carId: String,
        asSpectator: Boolean,
    ) {
        closeSession(notify = false)
        val cleanIp = hostIp.trim()
        val code = inviteCode.trim().uppercase()
        if (cleanIp.isEmpty() || port !in 1..65535 || code.length < 4) {
            _status.value = EmberLanStatus.Error("Enter valid Host IP, port and invite code.")
            return
        }
        localName = displayName.trim().ifEmpty { "Friend" }.take(18)
        localCarId = carId
        _status.value = EmberLanStatus.Connecting("$cleanIp:$port")

        clientJob = scope.launch(Dispatchers.IO) {
            try {
                val sock = Socket()
                sock.connect(InetSocketAddress(cleanIp, port), 5000)
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))
                clientOutboundWriter = writer

                val reqRole = if (asSpectator) EmberLanRole.SPECTATOR else EmberLanRole.RACER
                writePacket(
                    writer,
                    EmberLanPacket(
                        type = "HELLO",
                        senderName = localName,
                        senderRole = reqRole.name,
                        inviteCode = code,
                        carId = localCarId,
                    ),
                )
                val replyRaw = reader.readLine() ?: throw IllegalStateException("Host disconnected during handshake.")
                val welcome = json.decodeFromString<EmberLanPacket>(replyRaw)
                if (welcome.type != "WELCOME") {
                    _status.value = EmberLanStatus.Error(welcome.message.ifEmpty { "Rejected by host." })
                    sock.close()
                    return@launch
                }
                localRole = EmberLanRole.entries.firstOrNull { it.name == welcome.senderRole } ?: reqRole
                val mode = EmberLanMatchMode.entries.firstOrNull { it.wire == welcome.matchMode } ?: EmberLanMatchMode.LAN_RACE
                _status.value = EmberLanStatus.JoinedLobby(
                    role = localRole,
                    hostName = welcome.senderName,
                    trackId = welcome.trackId,
                    matchMode = mode,
                )

                while (isActive) {
                    val line = reader.readLine() ?: break
                    val pkt = runCatching { json.decodeFromString<EmberLanPacket>(line) }.getOrNull() ?: continue
                    processClientSidePacket(pkt)
                }
                // Socket EOF -> remote forfeit if active
                val cur = _status.value
                if (cur is EmberLanStatus.ActiveMatch) {
                    _status.value = cur.copy(remoteHost = cur.remoteHost.copy(forfeited = true))
                } else {
                    _status.value = EmberLanStatus.Error("Host closed the LAN session.")
                }
            } catch (ex: Exception) {
                _status.value = EmberLanStatus.Error(ex.message ?: "Unable to connect to host on LAN.")
            } finally {
                clientOutboundWriter = null
            }
        }
    }

    private fun processHostSidePacket(sender: ClientSlot, pkt: EmberLanPacket) {
        // Strict spectator read-only guard: spectators have zero input or match control authority!
        if (!EmberLanRules.isSpectatorInputAllowed(sender.role)) return

        val cur = _status.value
        when (pkt.type) {
            "POSE" -> {
                if (cur is EmberLanStatus.ActiveMatch) {
                    val updatedGuest = cur.remoteGuest.copy(
                        s = pkt.s, x = pkt.x, v = pkt.v, yaw = pkt.yaw, roll = pkt.roll,
                        steer = pkt.steer, jumpY = pkt.jumpY, brake = pkt.brake, boost = pkt.boost,
                    )
                    _status.value = cur.copy(remoteGuest = updatedGuest)
                }
                broadcastToSpectators(pkt.copy(senderRole = EmberLanRole.RACER.name, senderName = sender.name))
            }
            "FINISH" -> {
                if (cur is EmberLanStatus.ActiveMatch) {
                    _status.value = cur.copy(remoteGuest = cur.remoteGuest.copy(finishMillis = pkt.finishMillis, topKmh = pkt.topKmh))
                }
                broadcastToSpectators(pkt)
            }
            "FORFEIT" -> {
                if (cur is EmberLanStatus.ActiveMatch) {
                    _status.value = cur.copy(remoteGuest = cur.remoteGuest.copy(forfeited = true))
                }
                broadcastToSpectators(pkt)
            }
            "DUEL_INVITE" -> {
                if (cur is EmberLanStatus.ActiveMatch) {
                    _status.value = cur.copy(incomingDuelOfferFrom = sender.name)
                }
            }
            "DUEL_RESPONSE" -> {
                if (cur is EmberLanStatus.ActiveMatch) {
                    _status.value = cur.copy(activePrivateDuelAccepted = pkt.accepted, incomingDuelOfferFrom = null)
                }
            }
            "REMATCH_REQ" -> {
                if (cur is EmberLanStatus.ActiveMatch) {
                    if (cur.rematchRequestedByLocal) {
                        val restarted = cur.copy(
                            remoteHost = EmberLanRemoteCarState(name = cur.localName, carId = cur.localCarId),
                            remoteGuest = EmberLanRemoteCarState(name = sender.name, carId = sender.carId),
                            rematchRequestedByRemote = false,
                            rematchRequestedByLocal = false,
                            activePrivateDuelAccepted = false,
                            launchNonce = System.currentTimeMillis(),
                        )
                        _status.value = restarted
                        broadcastToClients(EmberLanPacket(type = "REMATCH_GO", trackId = cur.trackId, matchMode = cur.matchMode.wire))
                    } else {
                        _status.value = cur.copy(rematchRequestedByRemote = true)
                    }
                }
            }
        }
    }

    private fun processClientSidePacket(pkt: EmberLanPacket) {
        val cur = _status.value
        when (pkt.type) {
            "START", "REMATCH_GO" -> {
                val mode = EmberLanMatchMode.entries.firstOrNull { it.wire == pkt.matchMode } ?: EmberLanMatchMode.LAN_RACE
                val hostName = (cur as? EmberLanStatus.JoinedLobby)?.hostName ?: (cur as? EmberLanStatus.ActiveMatch)?.remoteHost?.name ?: pkt.senderName.ifEmpty { "Host" }
                val guestName = if (localRole == EmberLanRole.RACER) localName else pkt.message.ifEmpty { "Guest" }
                _status.value = EmberLanStatus.ActiveMatch(
                    role = localRole,
                    matchMode = mode,
                    trackId = pkt.trackId,
                    localName = localName,
                    localCarId = localCarId,
                    remoteHost = EmberLanRemoteCarState(name = hostName, carId = pkt.carId.ifEmpty { "gt_ember" }),
                    remoteGuest = EmberLanRemoteCarState(name = guestName, carId = pkt.inviteCode.ifEmpty { "gt_ember" }),
                    launchNonce = System.currentTimeMillis(),
                )
            }
            "POSE" -> if (cur is EmberLanStatus.ActiveMatch) {
                if (pkt.senderRole == EmberLanRole.RACER.name) {
                    _status.value = cur.copy(
                        remoteGuest = cur.remoteGuest.copy(
                            s = pkt.s, x = pkt.x, v = pkt.v, yaw = pkt.yaw, roll = pkt.roll,
                            steer = pkt.steer, jumpY = pkt.jumpY, brake = pkt.brake, boost = pkt.boost,
                        ),
                    )
                } else {
                    _status.value = cur.copy(
                        remoteHost = cur.remoteHost.copy(
                            s = pkt.s, x = pkt.x, v = pkt.v, yaw = pkt.yaw, roll = pkt.roll,
                            steer = pkt.steer, jumpY = pkt.jumpY, brake = pkt.brake, boost = pkt.boost,
                        ),
                    )
                }
            }
            "FINISH" -> if (cur is EmberLanStatus.ActiveMatch) {
                if (pkt.senderRole == EmberLanRole.RACER.name) {
                    _status.value = cur.copy(remoteGuest = cur.remoteGuest.copy(finishMillis = pkt.finishMillis, topKmh = pkt.topKmh))
                } else {
                    _status.value = cur.copy(remoteHost = cur.remoteHost.copy(finishMillis = pkt.finishMillis, topKmh = pkt.topKmh))
                }
            }
            "FORFEIT" -> if (cur is EmberLanStatus.ActiveMatch) {
                if (pkt.senderRole == EmberLanRole.RACER.name) {
                    _status.value = cur.copy(remoteGuest = cur.remoteGuest.copy(forfeited = true))
                } else {
                    _status.value = cur.copy(remoteHost = cur.remoteHost.copy(forfeited = true))
                }
            }
            "DUEL_INVITE" -> if (cur is EmberLanStatus.ActiveMatch && localRole == EmberLanRole.RACER) {
                _status.value = cur.copy(incomingDuelOfferFrom = pkt.senderName)
            }
            "DUEL_RESPONSE" -> if (cur is EmberLanStatus.ActiveMatch) {
                _status.value = cur.copy(activePrivateDuelAccepted = pkt.accepted, incomingDuelOfferFrom = null)
            }
            "REMATCH_REQ" -> if (cur is EmberLanStatus.ActiveMatch) {
                _status.value = cur.copy(rematchRequestedByRemote = true)
            }
        }
    }

    private fun onPeerDisconnectedHostSide(dropped: ClientSlot) {
        val cur = _status.value
        if (dropped.role == EmberLanRole.RACER) {
            if (cur is EmberLanStatus.ActiveMatch) {
                _status.value = cur.copy(remoteGuest = cur.remoteGuest.copy(forfeited = true))
                broadcastToSpectators(EmberLanPacket(type = "FORFEIT", senderRole = EmberLanRole.RACER.name))
            } else if (cur is EmberLanStatus.HostingLobby) {
                _status.value = cur.copy(guestName = null, guestCarId = null)
            }
        } else if (cur is EmberLanStatus.HostingLobby) {
            _status.value = cur.copy(spectatorCount = connectedClients.count { it.role == EmberLanRole.SPECTATOR })
        }
    }

    fun sendPose(s: Double, x: Double, v: Double, yaw: Double, roll: Double, steer: Double, jumpY: Double, brake: Boolean, boost: Boolean, tick: Int) {
        if (!EmberLanRules.isSpectatorInputAllowed(localRole)) return
        val pkt = EmberLanPacket(
            type = "POSE",
            senderName = localName,
            senderRole = localRole.name,
            tick = tick,
            s = s, x = x, v = v, yaw = yaw, roll = roll, steer = steer, jumpY = jumpY, brake = brake, boost = boost,
        )
        scope.launch(Dispatchers.IO) {
            if (localRole == EmberLanRole.HOST) {
                val cur = _status.value
                if (cur is EmberLanStatus.ActiveMatch) {
                    _status.value = cur.copy(
                        remoteHost = cur.remoteHost.copy(
                            s = s, x = x, v = v, yaw = yaw, roll = roll, steer = steer, jumpY = jumpY, brake = brake, boost = boost,
                        ),
                    )
                }
                broadcastToClients(pkt)
            } else {
                clientOutboundWriter?.let { writePacket(it, pkt) }
            }
        }
    }

    fun sendPrivateDuelInvite() {
        if (!EmberLanRules.isSpectatorInputAllowed(localRole)) return
        val pkt = EmberLanPacket(type = "DUEL_INVITE", senderName = localName, senderRole = localRole.name)
        scope.launch(Dispatchers.IO) {
            if (localRole == EmberLanRole.HOST) broadcastToClients(pkt) else clientOutboundWriter?.let { writePacket(it, pkt) }
        }
    }

    fun respondPrivateDuelInvite(accepted: Boolean) {
        if (!EmberLanRules.isSpectatorInputAllowed(localRole)) return
        val cur = _status.value as? EmberLanStatus.ActiveMatch ?: return
        _status.value = cur.copy(incomingDuelOfferFrom = null, activePrivateDuelAccepted = accepted)
        val pkt = EmberLanPacket(type = "DUEL_RESPONSE", senderName = localName, senderRole = localRole.name, accepted = accepted)
        scope.launch(Dispatchers.IO) {
            if (localRole == EmberLanRole.HOST) broadcastToClients(pkt) else clientOutboundWriter?.let { writePacket(it, pkt) }
        }
    }

    fun sendFinish(finishMillis: Long, topKmh: Int) {
        if (!EmberLanRules.isSpectatorInputAllowed(localRole)) return
        val pkt = EmberLanPacket(type = "FINISH", senderName = localName, senderRole = localRole.name, finishMillis = finishMillis, topKmh = topKmh)
        val cur = _status.value
        if (cur is EmberLanStatus.ActiveMatch) {
            if (localRole == EmberLanRole.HOST) {
                _status.value = cur.copy(remoteHost = cur.remoteHost.copy(finishMillis = finishMillis, topKmh = topKmh))
            } else {
                _status.value = cur.copy(remoteGuest = cur.remoteGuest.copy(finishMillis = finishMillis, topKmh = topKmh))
            }
        }
        scope.launch(Dispatchers.IO) {
            if (localRole == EmberLanRole.HOST) broadcastToClients(pkt) else clientOutboundWriter?.let { writePacket(it, pkt) }
        }
    }

    fun requestRematch() {
        if (!EmberLanRules.isSpectatorInputAllowed(localRole)) return
        val cur = _status.value as? EmberLanStatus.ActiveMatch ?: return
        if (localRole == EmberLanRole.HOST && cur.rematchRequestedByRemote) {
            val restarted = cur.copy(
                remoteHost = EmberLanRemoteCarState(name = cur.localName, carId = cur.localCarId),
                remoteGuest = EmberLanRemoteCarState(name = cur.remoteGuest.name, carId = cur.remoteGuest.carId),
                rematchRequestedByRemote = false,
                rematchRequestedByLocal = false,
                activePrivateDuelAccepted = false,
                launchNonce = System.currentTimeMillis(),
            )
            _status.value = restarted
            scope.launch(Dispatchers.IO) {
                broadcastToClients(EmberLanPacket(type = "REMATCH_GO", trackId = cur.trackId, matchMode = cur.matchMode.wire, carId = cur.localCarId, inviteCode = cur.remoteGuest.carId, message = cur.remoteGuest.name))
            }
        } else {
            _status.value = cur.copy(rematchRequestedByLocal = true)
            val pkt = EmberLanPacket(type = "REMATCH_REQ", senderRole = localRole.name)
            scope.launch(Dispatchers.IO) {
                if (localRole == EmberLanRole.HOST) broadcastToClients(pkt) else clientOutboundWriter?.let { writePacket(it, pkt) }
            }
        }
    }

    fun closeSession(notify: Boolean = true) {
        if (notify && _status.value is EmberLanStatus.ActiveMatch && EmberLanRules.isSpectatorInputAllowed(localRole)) {
            val pkt = EmberLanPacket(type = "FORFEIT", senderRole = localRole.name)
            scope.launch(Dispatchers.IO) {
                if (localRole == EmberLanRole.HOST) broadcastToClients(pkt) else clientOutboundWriter?.let { writePacket(it, pkt) }
                cleanupSockets()
            }
        } else {
            cleanupSockets()
        }
        hostJob?.cancel(); hostJob = null
        clientJob?.cancel(); clientJob = null
        stopBeaconOnly()
        _status.value = EmberLanStatus.Idle
    }

    private fun stopBeaconOnly() {
        beaconJob?.cancel(); beaconJob = null
        runCatching { beaconSocket?.close() }
        beaconSocket = null
    }

    private fun closeDiscoverySocketOnly() {
        runCatching { discoverySocket?.close() }
        discoverySocket = null
    }

    private fun cleanupSockets() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        for (c in connectedClients) runCatching { c.socket.close() }
        connectedClients.clear()
        runCatching { clientOutboundWriter?.close() }
        clientOutboundWriter = null
    }

    private fun broadcastToClients(pkt: EmberLanPacket) {
        for (c in connectedClients) writePacket(c.writer, pkt)
    }

    private fun broadcastToSpectators(pkt: EmberLanPacket) {
        for (c in connectedClients) {
            if (c.role == EmberLanRole.SPECTATOR) writePacket(c.writer, pkt)
        }
    }

    private fun writePacket(writer: BufferedWriter, pkt: EmberLanPacket) {
        runCatching {
            synchronized(writer) {
                writer.write(json.encodeToString(pkt))
                writer.newLine()
                writer.flush()
            }
        }
    }

    private fun generateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(alphabet[secureRandom.nextInt(alphabet.length)]) }
        }
    }
}
