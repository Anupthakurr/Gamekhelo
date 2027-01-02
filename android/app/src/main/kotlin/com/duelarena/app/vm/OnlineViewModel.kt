package com.duelarena.app.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duelarena.app.BuildConfig
import com.duelarena.app.data.local.DuelArenaDatabase
import com.duelarena.app.data.local.MatchHistoryEntity
import com.duelarena.app.data.local.PreferencesStore
import com.duelarena.app.data.remote.ApiOutcome
import com.duelarena.app.data.remote.OnlineApiClient
import com.duelarena.app.data.remote.SocketConnectionState
import com.duelarena.core.ArenaAction
import com.duelarena.core.ArenaGameId
import com.duelarena.core.ArenaRules
import com.duelarena.core.BlockedPlayerDto
import com.duelarena.core.CellCoord
import com.duelarena.core.ClubDto
import com.duelarena.core.CosmeticItemDto
import com.duelarena.core.GameStatus
import com.duelarena.core.LeaderboardEntryDto
import com.duelarena.core.LiveryDto
import com.duelarena.core.MatchInviteDto
import com.duelarena.core.OnlineMatchRecordDto
import com.duelarena.core.OnlineMatchSnapshot
import com.duelarena.core.PlayerMark
import com.duelarena.core.PlayerSummaryDto
import com.duelarena.core.ProfileDto
import com.duelarena.core.TotdStatusDto
import com.duelarena.core.TournamentDto
import com.duelarena.core.WsEnvelope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.min

data class PrivateRoomUi(
    val roomCode: String,
    val gameId: String = "grid",
    val hostName: String?,
    val guestName: String?,
    val hostReady: Boolean,
    val guestReady: Boolean,
    val expiresAtMs: Long,
)

data class EmberOnlineRemotePose(
    val matchId: String,
    val userId: String,
    val displayName: String,
    val carId: String,
    val s: Double,
    val x: Double,
    val v: Double,
    val yaw: Double,
    val roll: Double,
    val steer: Double,
    val jumpY: Double,
    val brake: Boolean,
    val boost: Boolean,
)

data class OnlineUiState(
    val isConfigured: Boolean = false,
    val isBusy: Boolean = false,
    val selectedOnlineGameId: String = "grid",
    val selectedGame: ArenaGameId = ArenaGameId.GRID,
    val waitingByGame: Map<String, Int> = emptyMap(),
    val onlinePlayers: Int = 0,
    val seasonName: String = "Season 1 · Monsoon Sprint",
    val crossplayEnabled: Boolean = true,
    val emberTrack: Int = 0,
    val emberCarCount: Int = 4,
    val emberLevel: Int = 1,
    val emberCoopRelay: Boolean = false,
    val debugServerUrl: String = "",
    val clubs: List<ClubDto> = emptyList(),
    val totdStatus: TotdStatusDto? = null,
    val onlineLiveries: List<LiveryDto> = emptyList(),
    val spectatingRoomCode: String? = null,
    val lastSabotageEvent: Pair<String, String>? = null, // sabotageKind to byName
    val userId: String? = null,
    val displayName: String = "Player",
    val profile: ProfileDto? = null,
    val connectionState: SocketConnectionState = SocketConnectionState.Disconnected,
    val searchingMode: String? = null,
    val searchStartedAtMs: Long? = null,
    val searchElapsedSec: Int = 0,
    val privateRoom: PrivateRoomUi? = null,
    val activeMatch: OnlineMatchSnapshot? = null,
    val legalActions: List<ArenaAction> = emptyList(),
    val selectedSquare: Int = -1,
    val pendingPromoMoves: List<ArenaAction> = emptyList(),
    val remainingTurnSec: Int? = null,
    val opponentGraceSec: Int? = null,
    val serverClockOffsetMs: Long = 0L,
    val leaderboard: List<LeaderboardEntryDto> = emptyList(),
    val history: List<OnlineMatchRecordDto> = emptyList(),
    val tournaments: List<TournamentDto> = emptyList(),
    val cosmetics: List<CosmeticItemDto> = emptyList(),
    val players: List<PlayerSummaryDto> = emptyList(),
    val blockedPlayers: List<BlockedPlayerDto> = emptyList(),
    val playerFilterMode: String = "ALL", // ALL, ONLINE, FOLLOWING
    val incomingInvites: List<MatchInviteDto> = emptyList(),
    val outgoingInvites: List<MatchInviteDto> = emptyList(),
    val deletionCodePreview: String? = null,
    val errorBanner: String? = null,
    val infoBanner: String? = null,
)

class OnlineViewModel(
    private val api: OnlineApiClient,
    private val prefs: PreferencesStore,
    private val database: DuelArenaDatabase,
) : ViewModel() {

    private val _ui = MutableStateFlow(OnlineUiState(isConfigured = api.isConfigured))
    val ui: StateFlow<OnlineUiState> = _ui.asStateFlow()

    private val _remoteEmberPose = MutableStateFlow<EmberOnlineRemotePose?>(null)
    val remoteEmberPose: StateFlow<EmberOnlineRemotePose?> = _remoteEmberPose.asStateFlow()

    private var token: String? = null
    private var timerJob: Job? = null
    private var reconnectJob: Job? = null
    private var lobbyRefreshJob: Job? = null
    private var reconnectAttempts = 0
    private val savedMatchIds = HashSet<String>()

    init {
        viewModelScope.launch {
            if (BuildConfig.DEBUG) {
                val savedUrl = prefs.settingsFlow.first().debugServerOverride
                if (savedUrl.isNotEmpty()) {
                    api.setDebugServerUrlOverride(savedUrl)
                    _ui.update { it.copy(isConfigured = api.isConfigured, debugServerUrl = savedUrl) }
                }
            }
        }
        viewModelScope.launch {
            api.wsState.collect { st ->
                _ui.update { it.copy(connectionState = st) }
                when (st) {
                    is SocketConnectionState.Unavailable -> {
                        _ui.update { it.copy(errorBanner = st.reason, searchingMode = null, searchStartedAtMs = null) }
                        if (token != null) scheduleBoundedReconnect()
                    }
                    is SocketConnectionState.Disconnected -> {
                        // Edge/network recycled closes emit Disconnected rather than Unavailable; keep reconnecting when signed in.
                        if (token != null) scheduleBoundedReconnect()
                    }
                    is SocketConnectionState.Connected -> {
                        reconnectAttempts = 0
                    }
                    is SocketConnectionState.Connecting -> Unit
                }
            }
        }
        viewModelScope.launch {
            api.wsEvents.collect { handleEnvelope(it) }
        }
        startLocalCountdownTicker()
    }

    fun initializeIfConfigured() {
        if (!api.isConfigured) {
            _ui.update {
                it.copy(
                    isConfigured = false,
                    errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE,
                )
            }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isBusy = true, errorBanner = null) }
            val existing = prefs.loadOnlineSession()
            val curSettings = prefs.settingsFlow.first()
            if (existing != null) {
                token = existing.token
                _ui.update { it.copy(userId = existing.userId, displayName = curSettings.displayName.takeIf { n -> n != "Player" } ?: existing.displayName) }
                when (val prof = api.fetchProfile(existing.token)) {
                    is ApiOutcome.Ok -> {
                        val serverProf = prof.value
                        val needName = curSettings.displayName.isNotBlank() &&
                            curSettings.displayName != "Player" &&
                            curSettings.displayName != serverProf.displayName
                        val needAvatarId = curSettings.avatarId.isNotBlank() &&
                            curSettings.avatarId != serverProf.avatarId
                        val localPhoto = curSettings.avatarData.ifBlank { null }
                        val needPhoto = localPhoto != null && localPhoto != serverProf.avatarData
                        val resolvedProf = if (needName || needAvatarId || needPhoto) {
                            when (
                                val patched = api.updateProfile(
                                    token = existing.token,
                                    displayName = if (needName) curSettings.displayName else null,
                                    avatarId = if (needAvatarId) curSettings.avatarId else null,
                                    avatarData = if (needPhoto) localPhoto else null,
                                )
                            ) {
                                is ApiOutcome.Ok -> patched.value
                                else -> serverProf
                            }
                        } else {
                            if (curSettings.displayName == "Player" && serverProf.displayName.isNotBlank()) {
                                prefs.setDisplayName(serverProf.displayName)
                            }
                            serverProf
                        }
                        prefs.saveOnlineSession(resolvedProf.userId, resolvedProf.displayName, existing.token)
                        _ui.update { it.copy(profile = resolvedProf, displayName = resolvedProf.displayName, isBusy = false) }
                        refreshPlayers()
                        refreshBlockedPlayers()
                        val wsNow = api.wsState.value
                        if (wsNow !is SocketConnectionState.Connected && wsNow !is SocketConnectionState.Connecting) {
                            api.connectWebSocket(existing.token)
                        }
                    }
                    is ApiOutcome.Unavailable -> {
                        _ui.update { it.copy(isBusy = false, errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                    }
                    is ApiOutcome.Failure -> {
                        if (prof.code == "UNAUTHORIZED" || prof.code == "HTTP_401") {
                            prefs.clearOnlineSession()
                            token = null
                            createGuestAccount()
                        } else {
                            _ui.update { it.copy(isBusy = false, errorBanner = prof.message) }
                        }
                    }
                }
            } else {
                createGuestAccount()
            }
        }
    }

    @Volatile
    private var isCreatingGuest = false

    fun createGuestAccount() {
        if (!api.isConfigured || isCreatingGuest) return
        isCreatingGuest = true
        viewModelScope.launch {
            try {
                _ui.update { it.copy(isBusy = true, errorBanner = null) }
                val curSettings = prefs.settingsFlow.first()
                when (
                    val res = api.createGuestSession(
                        displayName = curSettings.displayName,
                        avatarId = curSettings.avatarId,
                        avatarData = curSettings.avatarData.ifBlank { null },
                    )
                ) {
                    is ApiOutcome.Ok -> {
                        val auth = res.value
                        token = auth.token
                        prefs.saveOnlineSession(auth.userId, auth.displayName, auth.token)
                        _ui.update {
                            it.copy(
                                isBusy = false,
                                userId = auth.userId,
                                displayName = auth.displayName,
                                profile = ProfileDto(
                                    userId = auth.userId,
                                    displayName = auth.displayName,
                                    avatarId = auth.avatarId,
                                    avatarData = auth.avatarData,
                                    rating = auth.rating,
                                    tier = com.duelarena.core.RankTier.fromRating(auth.rating).label,
                                    coins = auth.coins,
                                    wins = 0,
                                    losses = 0,
                                    draws = 0,
                                    unlockedCosmetics = auth.unlockedCosmetics,
                                ),
                                infoBanner = "Signed in as Guest — ready to play!",
                            )
                        }
                        api.connectWebSocket(auth.token)
                    }
                    is ApiOutcome.Unavailable -> _ui.update { it.copy(isBusy = false, errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                    is ApiOutcome.Failure -> _ui.update { it.copy(isBusy = false, errorBanner = res.message) }
                }
            } finally {
                isCreatingGuest = false
            }
        }
    }

    fun selectGame(game: ArenaGameId) {
        _ui.update {
            it.copy(
                selectedOnlineGameId = game.id,
                selectedGame = game,
                errorBanner = null,
                selectedSquare = -1,
                pendingPromoMoves = emptyList(),
            )
        }
    }

    fun selectOnlineGame(gameId: String) {
        val boardGame = ArenaGameId.fromId(gameId)
        _ui.update {
            it.copy(
                selectedOnlineGameId = if (gameId == "ember") "ember" else (boardGame?.id ?: "grid"),
                selectedGame = boardGame ?: it.selectedGame,
                errorBanner = null,
                selectedSquare = -1,
                pendingPromoMoves = emptyList(),
            )
        }
    }

    fun selectEmberConfig(track: Int? = null, carCount: Int? = null, level: Int? = null) {
        _ui.update {
            it.copy(
                emberTrack = (track ?: it.emberTrack).coerceIn(0, 4),
                emberCarCount = (carCount ?: it.emberCarCount).coerceIn(2, 6),
                emberLevel = (level ?: it.emberLevel).coerceIn(0, 2),
            )
        }
    }

    fun applyDebugServerUrl(rawUrl: String) {
        if (!BuildConfig.DEBUG) return
        val cleaned = rawUrl.trim().trimEnd('/')
        if (cleaned.isNotEmpty() && !cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
            _ui.update { it.copy(errorBanner = "Debug URL must start with http:// or https://") }
            return
        }
        reconnectJob?.cancel()
        api.setDebugServerUrlOverride(cleaned)
        viewModelScope.launch {
            prefs.setDebugServerOverride(cleaned)
            prefs.clearOnlineSession(deleteKey = false)
            token = null
            _ui.update {
                it.copy(
                    isConfigured = api.isConfigured,
                    debugServerUrl = cleaned,
                    userId = null,
                    profile = null,
                    searchingMode = null,
                    privateRoom = null,
                    activeMatch = null,
                    waitingByGame = emptyMap(),
                    onlinePlayers = 0,
                    errorBanner = null,
                    infoBanner = if (cleaned.isEmpty()) "Reset to build default endpoint." else "Switched debug server to $cleaned",
                )
            }
            if (api.isConfigured) {
                initializeIfConfigured()
            }
        }
    }

    fun startQueue(mode: String) { // "QUICK" or "RANKED"
        if (!api.isConfigured) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
            return
        }
        val cur = _ui.value
        val gameId = cur.selectedOnlineGameId
        val boardGame = ArenaGameId.fromId(gameId)
        if (mode == "RANKED" && (boardGame == null || !boardGame.rankedEligible)) {
            val label = if (gameId == "ember") "Ember Pass Sprint" else boardGame?.title ?: gameId
            _ui.update { it.copy(errorBanner = "$label is unranked. Choose Quick Match or Play a Friend.") }
            return
        }
        val ok = api.sendEnvelope(
            WsEnvelope(
                type = "queue_join",
                mode = mode,
                gameId = gameId,
                rulesVersion = boardGame?.rulesVersion ?: 1,
                emberTrack = if (gameId == "ember") cur.emberTrack else null,
                emberCarCount = if (gameId == "ember") cur.emberCarCount else null,
                emberLevel = if (gameId == "ember") cur.emberLevel else null,
            ),
        )
        if (!ok) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
        } else {
            _ui.update { it.copy(searchingMode = mode, searchStartedAtMs = System.currentTimeMillis(), searchElapsedSec = 0, errorBanner = null) }
        }
    }

    fun cancelQueue() {
        api.sendEnvelope(WsEnvelope(type = "queue_cancel"))
        _ui.update { it.copy(searchingMode = null, searchStartedAtMs = null, searchElapsedSec = 0) }
    }

    fun createPrivateRoom() {
        val cur = _ui.value
        val gameId = cur.selectedOnlineGameId
        val boardGame = ArenaGameId.fromId(gameId)
        if (
            !api.sendEnvelope(
                WsEnvelope(
                    type = "room_create",
                    gameId = gameId,
                    rulesVersion = boardGame?.rulesVersion ?: 1,
                    emberTrack = if (gameId == "ember") cur.emberTrack else null,
                    emberCarCount = if (gameId == "ember") cur.emberCarCount else null,
                    emberLevel = if (gameId == "ember") cur.emberLevel else null,
                    coopRelay = if (gameId == "ember") cur.emberCoopRelay else null,
                ),
            )
        ) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
        }
    }

    fun toggleEmberCoopRelay() {
        _ui.update { it.copy(emberCoopRelay = !it.emberCoopRelay) }
    }

    fun spectateRoom(roomCode: String) {
        val clean = roomCode.trim().uppercase()
        if (clean.length != 6) {
            _ui.update { it.copy(errorBanner = "Enter a 6-character room code to spectate.") }
            return
        }
        if (!api.sendEnvelope(WsEnvelope(type = "room_spectate", roomCode = clean))) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
        } else {
            _ui.update { it.copy(spectatingRoomCode = clean, errorBanner = null) }
        }
    }

    fun leaveSpectate() {
        _ui.update { it.copy(spectatingRoomCode = null, activeMatch = null) }
    }

    fun castSabotageVote(matchId: String, kind: String) {
        if (!api.sendEnvelope(WsEnvelope(type = "sabotage_vote", matchId = matchId, sabotageKind = kind))) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
        }
    }

    fun consumeLastSabotage() {
        _ui.update { it.copy(lastSabotageEvent = null) }
    }

    fun submitTotdOnline(finishMillis: Long, carId: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.submitTotdTime(t, finishMillis, carId)) {
                is ApiOutcome.Ok -> _ui.update { it.copy(totdStatus = res.value) }
                else -> Unit
            }
        }
    }

    fun publishLiveryOnline(liv: LiveryDto) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.publishLivery(t, liv)) {
                is ApiOutcome.Ok -> {
                    _ui.update { it.copy(onlineLiveries = listOf(res.value) + it.onlineLiveries) }
                }
                else -> Unit
            }
        }
    }

    fun useLiveryOnline(liveryId: String) {
        val t = token ?: return
        viewModelScope.launch {
            api.useLivery(t, liveryId)
            val updated = api.fetchLiveries()
            if (updated is ApiOutcome.Ok) _ui.update { it.copy(onlineLiveries = updated.value) }
        }
    }

    fun submitEmberFinish(matchId: String, finishMillis: Long, topSpeedKmh: Int) {
        val ok = api.sendEnvelope(
            WsEnvelope(
                type = "ember_finish",
                matchId = matchId,
                finishMillis = finishMillis,
                topSpeedKmh = topSpeedKmh,
            ),
        )
        if (!ok) {
            _ui.update { it.copy(errorBanner = "Could not deliver race finish to server. Reconnect to sync.") }
        }
    }

    fun joinPrivateRoom(code: String) {
        val cleaned = code.trim().uppercase()
        if (cleaned.length != 6) {
            _ui.update { it.copy(errorBanner = "Room code must be 6 characters.") }
            return
        }
        if (!api.sendEnvelope(WsEnvelope(type = "room_join", roomCode = cleaned))) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
        }
    }

    fun setRoomReady(ready: Boolean) {
        val room = _ui.value.privateRoom ?: return
        api.sendEnvelope(WsEnvelope(type = "room_ready", roomCode = room.roomCode, ready = ready))
    }

    fun leaveRoom() {
        val room = _ui.value.privateRoom ?: return
        api.sendEnvelope(WsEnvelope(type = "room_leave", roomCode = room.roomCode))
        _ui.update { it.copy(privateRoom = null) }
    }

    fun submitOnlineMove(coord: CellCoord) {
        val match = _ui.value.activeMatch ?: return
        if (match.state.isTerminal() || match.state.currentPlayer != match.yourMark) return
        sendMoveAction(ArenaAction(to = coord.row * 7 + coord.col))
    }

    fun onOnlineSquareTapped(idx: Int) {
        val cur = _ui.value
        val match = cur.activeMatch ?: return
        val game = ArenaGameId.fromId(match.gameId) ?: ArenaGameId.GRID
        val arena = match.arenaState
        val mySeat = if (match.yourMark == PlayerMark.P1) 0 else 1
        if (arena == null) {
            if (game == ArenaGameId.GRID) submitOnlineMove(CellCoord(idx / 7, idx % 7))
            return
        }
        if (arena.isTerminal() || arena.turn != mySeat || cur.pendingPromoMoves.isNotEmpty()) return

        when (game) {
            ArenaGameId.GRID -> {
                val act = cur.legalActions.firstOrNull { it.to == idx } ?: return
                sendMoveAction(act)
            }
            ArenaGameId.CHESS, ArenaGameId.CHECKERS -> {
                val matchingTargets = cur.legalActions.filter { it.from == cur.selectedSquare && it.to == idx }
                if (matchingTargets.isNotEmpty()) {
                    if (game == ArenaGameId.CHESS && matchingTargets.size > 1 && matchingTargets.any { it.promote != null }) {
                        _ui.update { it.copy(pendingPromoMoves = matchingTargets) }
                    } else {
                        sendMoveAction(matchingTargets.first())
                    }
                    return
                }
                val canSelect = cur.legalActions.any { it.from == idx }
                _ui.update { it.copy(selectedSquare = if (canSelect) idx else -1, pendingPromoMoves = emptyList()) }
            }
            else -> Unit
        }
    }

    fun onChooseOnlinePromotion(action: ArenaAction) {
        _ui.update { it.copy(pendingPromoMoves = emptyList()) }
        sendMoveAction(action)
    }

    fun onCancelOnlinePromotion() {
        _ui.update { it.copy(pendingPromoMoves = emptyList()) }
    }

    fun onOnlineDirectAction(action: ArenaAction) {
        val cur = _ui.value
        val match = cur.activeMatch ?: return
        val arena = match.arenaState ?: return
        val mySeat = if (match.yourMark == PlayerMark.P1) 0 else 1
        if (arena.isTerminal() || arena.turn != mySeat) return
        sendMoveAction(action)
    }

    fun onOnlineRollDie() {
        val cur = _ui.value
        val match = cur.activeMatch ?: return
        val arena = match.arenaState ?: return
        val mySeat = if (match.yourMark == PlayerMark.P1) 0 else 1
        if (arena.isTerminal() || arena.turn != mySeat) return
        val rollAction = cur.legalActions.firstOrNull { it.roll == true } ?: return
        sendMoveAction(rollAction)
    }

    private fun sendMoveAction(action: ArenaAction) {
        val match = _ui.value.activeMatch ?: return
        val expectedVer = match.arenaState?.ply ?: match.state.version
        val sent = api.sendEnvelope(
            WsEnvelope(
                type = "move",
                matchId = match.matchId,
                expectedVersion = expectedVer,
                actionId = UUID.randomUUID().toString(),
                gameId = match.gameId,
                rulesVersion = match.rulesVersion,
                action = action,
            ),
        )
        if (!sent) {
            _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
        }
    }

    fun resignOnlineMatch() {
        val match = _ui.value.activeMatch ?: return
        api.sendEnvelope(WsEnvelope(type = "resign", matchId = match.matchId))
    }

    fun requestOnlineRematch() {
        val match = _ui.value.activeMatch ?: return
        api.sendEnvelope(WsEnvelope(type = "rematch", matchId = match.matchId))
    }

    fun sendEmberPose(
        matchId: String,
        carId: String,
        s: Double,
        x: Double,
        v: Double,
        yaw: Double,
        roll: Double,
        steer: Double,
        jumpY: Double,
        brake: Boolean,
        boost: Boolean,
    ) {
        val sent = api.sendEnvelope(
            WsEnvelope(
                type = "ember_pose",
                matchId = matchId,
                carId = carId,
                s = s, x = x, v = v, yaw = yaw, roll = roll, steer = steer,
                jumpY = jumpY, brake = brake, boost = boost,
            ),
        )
        if (!sent && token != null) {
            scheduleBoundedReconnect()
        }
    }

    fun clearActiveMatch() {
        _remoteEmberPose.value = null
        _ui.update {
            it.copy(
                activeMatch = null,
                privateRoom = null,
                legalActions = emptyList(),
                selectedSquare = -1,
                pendingPromoMoves = emptyList(),
                remainingTurnSec = null,
                opponentGraceSec = null,
            )
        }
    }

    fun refreshMeta() {
        val t = token ?: return
        val gameId = _ui.value.selectedGame.let { if (it.rankedEligible) it.id else "grid" }
        viewModelScope.launch {
            val lobby = api.fetchLobby()
            if (lobby is ApiOutcome.Ok) {
                _ui.update {
                    it.copy(
                        waitingByGame = lobby.value.waitingByGame,
                        onlinePlayers = lobby.value.onlinePlayers,
                        seasonName = lobby.value.seasonName,
                        crossplayEnabled = lobby.value.crossplayEnabled,
                    )
                }
            }
            val clubRes = api.fetchClubs(t)
            if (clubRes is ApiOutcome.Ok) _ui.update { it.copy(clubs = clubRes.value) }
            val totdRes = api.fetchTotd(t)
            if (totdRes is ApiOutcome.Ok) _ui.update { it.copy(totdStatus = totdRes.value) }
            val livRes = api.fetchLiveries()
            if (livRes is ApiOutcome.Ok) _ui.update { it.copy(onlineLiveries = livRes.value) }
            val lb = api.fetchLeaderboard(t, gameId)
            if (lb is ApiOutcome.Ok) _ui.update { it.copy(leaderboard = lb.value) }
            val hist = api.fetchOnlineHistory(t)
            if (hist is ApiOutcome.Ok) _ui.update { it.copy(history = hist.value) }
            val tours = api.fetchTournaments(t)
            if (tours is ApiOutcome.Ok) _ui.update { it.copy(tournaments = tours.value) }
            val cos = api.fetchCosmetics(t)
            if (cos is ApiOutcome.Ok) _ui.update { it.copy(cosmetics = cos.value) }
            val prof = api.fetchProfile(t)
            if (prof is ApiOutcome.Ok) _ui.update { it.copy(profile = prof.value, displayName = prof.value.displayName) }
            val playersRes = api.fetchPlayers(t)
            if (playersRes is ApiOutcome.Ok) _ui.update { it.copy(players = playersRes.value) }
            val blockedRes = api.fetchBlockedPlayers(t)
            if (blockedRes is ApiOutcome.Ok) _ui.update { it.copy(blockedPlayers = blockedRes.value) }
            val invRes = api.fetchInvites(t)
            if (invRes is ApiOutcome.Ok) {
                _ui.update { it.copy(incomingInvites = invRes.value.incoming, outgoingInvites = invRes.value.outgoing) }
            }
        }
    }

    fun saveProfile(displayName: String? = null, avatarId: String? = null, avatarData: String? = null) {
        viewModelScope.launch {
            val cleanedName = displayName?.trim()?.take(18)
            if (!cleanedName.isNullOrEmpty()) prefs.setDisplayName(cleanedName)
            if (avatarId != null) prefs.setAvatarId(avatarId)
            if (avatarData != null) prefs.setAvatarData(avatarData)
            val t = token ?: prefs.loadOnlineSession()?.token ?: return@launch
            if (token == null) token = t
            when (val res = api.updateProfile(t, cleanedName?.ifEmpty { null }, avatarId, avatarData)) {
                is ApiOutcome.Ok -> {
                    val p = res.value
                    prefs.saveOnlineSession(p.userId, p.displayName, t)
                    _ui.update {
                        it.copy(
                            displayName = p.displayName,
                            profile = p,
                            infoBanner = "Profile saved!",
                            errorBanner = null,
                        )
                    }
                    refreshPlayers()
                }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
                is ApiOutcome.Unavailable -> Unit
            }
        }
    }

    fun refreshPlayers(query: String = "") {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.fetchPlayers(t, query)) {
                is ApiOutcome.Ok -> _ui.update { it.copy(players = res.value) }
                is ApiOutcome.Failure -> {
                    if (res.code == "UNAUTHORIZED" || res.code == "HTTP_401") {
                        prefs.clearOnlineSession()
                        token = null
                        createGuestAccount()
                    } else {
                        _ui.update { it.copy(errorBanner = res.message) }
                    }
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
            }
            val invRes = api.fetchInvites(t)
            if (invRes is ApiOutcome.Ok) {
                _ui.update { it.copy(incomingInvites = invRes.value.incoming, outgoingInvites = invRes.value.outgoing) }
            }
        }
    }

    fun setPlayerFilter(mode: String) {
        _ui.update { it.copy(playerFilterMode = mode) }
    }

    fun toggleFollow(player: PlayerSummaryDto) {
        val t = token ?: return
        viewModelScope.launch {
            val res = if (player.isFollowing) {
                api.unfollowPlayer(t, player.userId)
            } else {
                api.followPlayer(t, player.userId)
            }
            when (res) {
                is ApiOutcome.Ok -> {
                    val nowFollowing = !player.isFollowing
                    _ui.update { cur ->
                        cur.copy(
                            players = cur.players.map {
                                if (it.userId == player.userId) it.copy(isFollowing = nowFollowing) else it
                            },
                            infoBanner = if (nowFollowing) "Following ${player.displayName}" else "Unfollowed ${player.displayName}",
                            errorBanner = null,
                        )
                    }
                }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
            }
        }
    }

    fun sendMatchInvite(targetUserId: String, targetName: String) {
        val st = _ui.value
        val isEmber = st.selectedOnlineGameId == "ember"
        val sent = api.sendEnvelope(
            WsEnvelope(
                type = "invite_send",
                targetUserId = targetUserId,
                gameId = if (isEmber) "ember" else st.selectedGame.id,
                rulesVersion = 1,
                emberTrack = if (isEmber) st.emberTrack else null,
                emberCarCount = if (isEmber) st.emberCarCount else null,
                emberLevel = if (isEmber) st.emberLevel else null,
                coopRelay = if (isEmber) st.emberCoopRelay else null,
            )
        )
        if (sent) {
            _ui.update { it.copy(infoBanner = "Invite sent to $targetName!", errorBanner = null) }
        } else {
            _ui.update { it.copy(errorBanner = "Not connected right now — try again in a moment.") }
        }
    }

    fun acceptInvite(inviteId: String) {
        val sent = api.sendEnvelope(WsEnvelope(type = "invite_accept", inviteId = inviteId))
        if (!sent) {
            _ui.update { it.copy(errorBanner = "Not connected right now — try again in a moment.") }
        }
    }

    fun declineInvite(inviteId: String) {
        api.sendEnvelope(WsEnvelope(type = "invite_decline", inviteId = inviteId))
    }

    fun joinClub(clubId: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.joinClub(t, clubId)) {
                is ApiOutcome.Ok -> {
                    _ui.update { it.copy(infoBanner = "Joined racing/arena club!") }
                    refreshMeta()
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun joinTournament(id: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.joinTournament(t, id)) {
                is ApiOutcome.Ok -> {
                    _ui.update { it.copy(infoBanner = "Joined ${res.value.title}!") }
                    refreshMeta()
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun unlockCosmetic(id: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.unlockCosmetic(t, id)) {
                is ApiOutcome.Ok -> {
                    _ui.update { it.copy(profile = res.value, infoBanner = "Cosmetic unlocked!") }
                    refreshMeta()
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun logoutOnline() {
        val t = token
        token = null
        reconnectJob?.cancel()
        api.disconnectWebSocket()
        viewModelScope.launch {
            if (t != null) api.logout(t)
            prefs.clearOnlineSession(deleteKey = false)
            _ui.value = OnlineUiState(isConfigured = api.isConfigured, infoBanner = "Signed out of online guest profile.")
        }
    }

    fun deleteOnlineProfile() {
        val t = token
        token = null
        reconnectJob?.cancel()
        api.disconnectWebSocket()
        viewModelScope.launch {
            if (t != null) api.deleteAccount(t)
            prefs.clearOnlineSession(deleteKey = true)
            _ui.value = OnlineUiState(isConfigured = api.isConfigured, infoBanner = "Online guest profile deleted.")
        }
    }

    fun generateDeletionCode() {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.generateDeletionCode(t)) {
                is ApiOutcome.Ok -> _ui.update {
                    it.copy(
                        deletionCodePreview = res.value.deletionCode,
                        infoBanner = "Save this deletion code safely. Only a hash is stored on the server.",
                    )
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun reportOpponent(reportedUserId: String, matchId: String?, reason: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.submitReport(t, reportedUserId, matchId, reason)) {
                is ApiOutcome.Ok -> _ui.update { it.copy(infoBanner = "Report submitted for review.") }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun blockOpponent(blockedUserId: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.blockPlayer(t, blockedUserId)) {
                is ApiOutcome.Ok -> {
                    _ui.update { it.copy(infoBanner = "Player blocked. You can unblock them anytime in Profile.") }
                    refreshPlayers()
                    refreshBlockedPlayers()
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun refreshBlockedPlayers() {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.fetchBlockedPlayers(t)) {
                is ApiOutcome.Ok -> _ui.update { it.copy(blockedPlayers = res.value) }
                else -> Unit
            }
        }
    }

    fun unblockOpponent(blockedUserId: String) {
        val t = token ?: return
        viewModelScope.launch {
            when (val res = api.unblockPlayer(t, blockedUserId)) {
                is ApiOutcome.Ok -> {
                    _ui.update { cur ->
                        cur.copy(
                            blockedPlayers = cur.blockedPlayers.filterNot { it.userId == blockedUserId },
                            infoBanner = "Player unblocked.",
                            errorBanner = null,
                        )
                    }
                    refreshPlayers()
                }
                is ApiOutcome.Unavailable -> _ui.update { it.copy(errorBanner = ApiOutcome.UNAVAILABLE_MESSAGE) }
                is ApiOutcome.Failure -> _ui.update { it.copy(errorBanner = res.message) }
            }
        }
    }

    fun dismissBanner() {
        _ui.update { it.copy(errorBanner = null, infoBanner = null) }
    }

    private fun handleEnvelope(env: WsEnvelope) {
        when (env.type) {
            "auth_ok" -> {
                val envRating = env.rating
                val envCoins = env.coins
                _ui.update { cur ->
                    val updatedProfile = if (envRating != null && envCoins != null && cur.profile != null) {
                        cur.profile.copy(rating = envRating, coins = envCoins)
                    } else {
                        cur.profile
                    }
                    cur.copy(
                        userId = env.userId ?: cur.userId,
                        profile = updatedProfile,
                        waitingByGame = env.waitingByGame ?: cur.waitingByGame,
                        onlinePlayers = env.onlinePlayers ?: cur.onlinePlayers,
                        errorBanner = null,
                    )
                }
                refreshPlayers()
                refreshBlockedPlayers()
            }
            "invite_state" -> {
                val incoming = env.incomingInvites.orEmpty()
                val outgoing = env.outgoingInvites.orEmpty()
                val prevIds = _ui.value.incomingInvites.map { it.inviteId }.toSet()
                val newest = incoming.firstOrNull { it.inviteId !in prevIds }
                _ui.update { cur ->
                    cur.copy(
                        incomingInvites = incoming,
                        outgoingInvites = outgoing,
                        infoBanner = if (newest != null) "${newest.fromName} invited you to play!" else cur.infoBanner,
                    )
                }
            }
            "lobby_status" -> {
                val prevOnline = _ui.value.onlinePlayers
                val nextOnline = env.onlinePlayers ?: prevOnline
                _ui.update {
                    it.copy(
                        waitingByGame = env.waitingByGame ?: it.waitingByGame,
                        onlinePlayers = nextOnline,
                    )
                }
                if (nextOnline != prevOnline) {
                    lobbyRefreshJob?.cancel()
                    lobbyRefreshJob = viewModelScope.launch {
                        delay(500L)
                        refreshPlayers()
                    }
                }
            }
            "ember_pose" -> {
                val mid = env.matchId ?: return
                _remoteEmberPose.value = EmberOnlineRemotePose(
                    matchId = mid,
                    userId = env.userId.orEmpty(),
                    displayName = env.displayName.orEmpty(),
                    carId = env.carId ?: "gt_ember",
                    s = env.s ?: 0.0,
                    x = env.x ?: 0.0,
                    v = env.v ?: 0.0,
                    yaw = env.yaw ?: 0.0,
                    roll = env.roll ?: 0.0,
                    steer = env.steer ?: 0.0,
                    jumpY = env.jumpY ?: 0.0,
                    brake = env.brake ?: false,
                    boost = env.boost ?: false,
                )
            }
            "queued" -> {
                _ui.update {
                    it.copy(
                        searchingMode = env.mode ?: it.searchingMode,
                        searchStartedAtMs = System.currentTimeMillis(),
                        searchElapsedSec = 0,
                        errorBanner = null,
                    )
                }
            }
            "queue_cancelled" -> {
                _ui.update { it.copy(searchingMode = null, searchStartedAtMs = null, searchElapsedSec = 0) }
            }
            "room_state" -> {
                val code = env.roomCode ?: return
                val rawGameId = env.gameId ?: _ui.value.selectedOnlineGameId
                val roomGame = ArenaGameId.fromId(rawGameId) ?: _ui.value.selectedGame
                _ui.update {
                    it.copy(
                        selectedOnlineGameId = if (rawGameId == "ember") "ember" else roomGame.id,
                        selectedGame = roomGame,
                        privateRoom = PrivateRoomUi(
                            roomCode = code,
                            gameId = if (rawGameId == "ember") "ember" else roomGame.id,
                            hostName = env.hostName,
                            guestName = env.guestName,
                            hostReady = env.hostReady ?: false,
                            guestReady = env.guestReady ?: false,
                            expiresAtMs = env.expiresAtMs ?: 0L,
                        ),
                        errorBanner = null,
                    )
                }
            }
            "match_state" -> {
                val snap = env.snapshot ?: return
                val offset = snap.serverNowMs - System.currentTimeMillis()
                val matchGame = ArenaGameId.fromId(snap.gameId)
                val arena = snap.arenaState
                val legal = if (snap.gameId != "ember" && arena != null && !arena.isTerminal()) ArenaRules.actions(arena) else emptyList()
                _ui.update {
                    it.copy(
                        selectedOnlineGameId = snap.gameId,
                        selectedGame = matchGame ?: it.selectedGame,
                        activeMatch = snap,
                        legalActions = legal,
                        selectedSquare = -1,
                        pendingPromoMoves = emptyList(),
                        searchingMode = null,
                        searchStartedAtMs = null,
                        searchElapsedSec = 0,
                        privateRoom = null,
                        serverClockOffsetMs = offset,
                        errorBanner = null,
                    )
                }
                if (snap.state.isTerminal() && savedMatchIds.add(snap.matchId)) {
                    _remoteEmberPose.value = null
                    persistOnlineResult(snap)
                    refreshMeta()
                }
            }
            "spectate_joined" -> {
                val snap = env.snapshot ?: return
                _ui.update {
                    it.copy(
                        activeMatch = snap,
                        spectatingRoomCode = env.roomCode ?: it.spectatingRoomCode,
                        infoBanner = "Spectating room ${env.roomCode.orEmpty()} — vote below to sabotage racers!",
                        errorBanner = null,
                    )
                }
            }
            "sabotage_trigger" -> {
                val kind = env.sabotageKind ?: return
                val by = env.sabotageBy ?: "Spectator"
                _ui.update {
                    it.copy(
                        lastSabotageEvent = kind to by,
                        infoBanner = "$by triggered sabotage: ${kind.uppercase()}!",
                    )
                }
            }
            "error" -> {
                val msg = env.message ?: "Action rejected."
                _ui.update { it.copy(errorBanner = msg) }
                if (env.snapshot != null) {
                    _ui.update { it.copy(activeMatch = env.snapshot) }
                }
            }
        }
    }

    private fun persistOnlineResult(snap: OnlineMatchSnapshot) {
        val opponent = if (snap.yourMark == PlayerMark.P1) snap.playerP2Name else snap.playerP1Name
        val result = when {
            snap.state.status == GameStatus.VOID_OUTAGE -> "VOID"
            snap.state.status == GameStatus.DRAW -> "DRAW"
            snap.state.winner == snap.yourMark -> "WIN"
            else -> "LOSS"
        }
        val delta = if (snap.yourMark == PlayerMark.P1) snap.ratingDeltaP1 else snap.ratingDeltaP2
        viewModelScope.launch {
            database.matchHistoryDao().insert(
                MatchHistoryEntity(
                    matchKey = "online_${snap.matchId}",
                    gameId = snap.gameId,
                    mode = "ONLINE_${snap.mode}",
                    opponentName = opponent,
                    result = result,
                    endReason = snap.state.endReason?.name ?: "FINISHED",
                    movesCount = snap.state.moveCount,
                    ratingDelta = delta,
                    coinsEarned = snap.coinsAwardedYou,
                    playedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun scheduleBoundedReconnect() {
        val t = token ?: return
        if (!api.isConfigured) return
        reconnectJob?.cancel()
        val shift = reconnectAttempts.coerceAtMost(3)
        val delayMs = min(15_000L, 2_000L * (1L shl shift))
        reconnectAttempts = (reconnectAttempts + 1).coerceAtMost(10)
        reconnectJob = viewModelScope.launch {
            delay(delayMs)
            val wsNow = api.wsState.value
            if (token != null && wsNow !is SocketConnectionState.Connected && wsNow !is SocketConnectionState.Connecting) {
                api.connectWebSocket(t)
            }
        }
    }

    private fun startLocalCountdownTicker() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(500L)
                val cur = _ui.value
                val searchStart = cur.searchStartedAtMs
                val newSearchSec = if (cur.searchingMode != null && searchStart != null) {
                    ((System.currentTimeMillis() - searchStart) / 1000L).toInt().coerceAtLeast(0)
                } else 0

                val match = cur.activeMatch
                val approxServerNow = System.currentTimeMillis() + cur.serverClockOffsetMs
                val deadline = match?.turnDeadlineMs
                val turnSec = if (match != null && !match.state.isTerminal() && deadline != null) {
                    (((deadline - approxServerNow) + 999L) / 1000L).toInt().coerceAtLeast(0)
                } else null

                val oppGrace = if (match != null && !match.state.isTerminal()) {
                    val until = if (match.yourMark == PlayerMark.P1) match.p2DisconnectedUntilMs else match.p1DisconnectedUntilMs
                    until?.let { (((it - approxServerNow) + 999L) / 1000L).toInt().coerceAtLeast(0) }
                } else null

                if (newSearchSec != cur.searchElapsedSec || turnSec != cur.remainingTurnSec || oppGrace != cur.opponentGraceSec) {
                    _ui.update { it.copy(searchElapsedSec = newSearchSec, remainingTurnSec = turnSec, opponentGraceSec = oppGrace) }
                }
            }
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        reconnectJob?.cancel()
        api.disconnectWebSocket()
        super.onCleared()
    }

    class Factory(
        private val api: OnlineApiClient,
        private val prefs: PreferencesStore,
        private val database: DuelArenaDatabase,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OnlineViewModel(api, prefs, database) as T
        }
    }
}
