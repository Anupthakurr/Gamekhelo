package com.duelarena.app.data.remote

import com.duelarena.core.BlockedPlayerDto
import com.duelarena.core.ClubDto
import com.duelarena.core.CosmeticItemDto
import com.duelarena.core.DeletionCodeResponse
import com.duelarena.core.GuestAuthResponse
import com.duelarena.core.InviteListDto
import com.duelarena.core.LeaderboardEntryDto
import com.duelarena.core.LiveryDto
import com.duelarena.core.LobbyStatusDto
import com.duelarena.core.OnlineMatchRecordDto
import com.duelarena.core.PlayerSummaryDto
import com.duelarena.core.ProfileDto
import com.duelarena.core.TotdStatusDto
import com.duelarena.core.TournamentDto
import com.duelarena.core.WsEnvelope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class ApiOutcome<out T> {
    data class Ok<T>(val value: T) : ApiOutcome<T>()
    data class Unavailable(val message: String = UNAVAILABLE_MESSAGE) : ApiOutcome<Nothing>()
    data class Failure(val code: String, val message: String) : ApiOutcome<Nothing>()

    companion object {
        const val UNAVAILABLE_MESSAGE = "Online play is temporarily unavailable"
    }
}

sealed class SocketConnectionState {
    data object Disconnected : SocketConnectionState()
    data object Connecting : SocketConnectionState()
    data object Connected : SocketConnectionState()
    data class Unavailable(val reason: String) : SocketConnectionState()
}

class OnlineApiClient(
    private val rawBaseUrl: String,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val defaultBaseUrl: String = rawBaseUrl.trim().trimEnd('/')
    @Volatile
    private var overrideBaseUrl: String = ""

    val baseUrl: String get() = overrideBaseUrl.ifEmpty { defaultBaseUrl }
    val isConfigured: Boolean get() = baseUrl.isNotEmpty()

    fun setDebugServerUrlOverride(url: String) {
        val cleaned = url.trim().trimEnd('/')
        if (cleaned == overrideBaseUrl) return
        disconnectWebSocket()
        overrideBaseUrl = cleaned
    }

    private val _wsState = MutableStateFlow<SocketConnectionState>(SocketConnectionState.Disconnected)
    val wsState: StateFlow<SocketConnectionState> = _wsState.asStateFlow()

    private val _wsEvents = MutableSharedFlow<WsEnvelope>(extraBufferCapacity = 32)
    val wsEvents: SharedFlow<WsEnvelope> = _wsEvents.asSharedFlow()

    private var activeSocket: WebSocket? = null
    private var activeToken: String? = null

    private fun wsEndpoint(): String? {
        if (!isConfigured) return null
        return when {
            baseUrl.startsWith("https://") -> baseUrl.replaceFirst("https://", "wss://") + "/ws"
            baseUrl.startsWith("http://") -> baseUrl.replaceFirst("http://", "ws://") + "/ws"
            else -> null
        }
    }

    suspend fun createGuestSession(
        displayName: String,
        avatarId: String = "ring",
        avatarData: String? = null,
    ): ApiOutcome<GuestAuthResponse> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject {
            put("displayName", displayName.trim().take(18))
            put("avatarId", avatarId.ifBlank { "ring" })
            if (!avatarData.isNullOrBlank()) put("avatarData", avatarData)
        }.toString()
        return executeJson("POST", "/api/auth/guest", body, token = null) {
            json.decodeFromString<GuestAuthResponse>(it)
        }
    }

    suspend fun fetchProfile(token: String): ApiOutcome<ProfileDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/profile", null, token) {
            json.decodeFromString<ProfileDto>(it)
        }
    }

    suspend fun updateProfile(
        token: String,
        displayName: String? = null,
        avatarId: String? = null,
        avatarData: String? = null,
    ): ApiOutcome<ProfileDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject {
            if (displayName != null) put("displayName", displayName.trim().take(18))
            if (avatarId != null) put("avatarId", avatarId.ifBlank { "ring" })
            if (avatarData != null) put("avatarData", avatarData)
        }.toString()
        return executeJson("PATCH", "/api/profile", body, token) {
            json.decodeFromString<ProfileDto>(it)
        }
    }

    suspend fun logout(token: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("POST", "/api/auth/logout", "{}", token) { Unit }
    }

    suspend fun deleteAccount(token: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("DELETE", "/api/account", null, token) { Unit }
    }

    suspend fun fetchLeaderboard(token: String?, gameId: String = "grid"): ApiOutcome<List<LeaderboardEntryDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/leaderboard?gameId=$gameId", null, token) {
            json.decodeFromString<List<LeaderboardEntryDto>>(it)
        }
    }

    suspend fun fetchLobby(): ApiOutcome<LobbyStatusDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/lobby", null, null) {
            json.decodeFromString<LobbyStatusDto>(it)
        }
    }

    suspend fun fetchClubs(token: String?): ApiOutcome<List<ClubDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/clubs", null, token) {
            json.decodeFromString<List<ClubDto>>(it)
        }
    }

    suspend fun joinClub(token: String, clubId: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("POST", "/api/clubs/$clubId/join", "{}", token) { Unit }
    }

    suspend fun fetchTotd(token: String?): ApiOutcome<TotdStatusDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/totd", null, token) {
            json.decodeFromString<TotdStatusDto>(it)
        }
    }

    suspend fun submitTotdTime(token: String, finishMillis: Long, carId: String): ApiOutcome<TotdStatusDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject {
            put("finishMillis", finishMillis)
            put("carId", carId)
        }.toString()
        return executeJson("POST", "/api/totd/submit", body, token) {
            json.decodeFromString<TotdStatusDto>(it)
        }
    }

    suspend fun fetchLiveries(): ApiOutcome<List<LiveryDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/liveries", null, null) {
            json.decodeFromString<List<LiveryDto>>(it)
        }
    }

    suspend fun publishLivery(token: String, liv: LiveryDto): ApiOutcome<LiveryDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject {
            put("title", liv.title)
            put("carId", liv.carId)
            put("paintIndex", liv.paintIndex)
            put("primaryHex", liv.primaryHex)
            put("accentHex", liv.accentHex)
            put("decalId", liv.decalId)
            put("wheelId", liv.wheelId)
            put("bodyKitId", liv.bodyKitId)
            put("plateTag", liv.plateTag)
        }.toString()
        return executeJson("POST", "/api/liveries", body, token) {
            json.decodeFromString<LiveryDto>(it)
        }
    }

    suspend fun useLivery(token: String, liveryId: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("POST", "/api/liveries/$liveryId/use", "{}", token) { Unit }
    }

    suspend fun fetchOnlineHistory(token: String): ApiOutcome<List<OnlineMatchRecordDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/history", null, token) {
            json.decodeFromString<List<OnlineMatchRecordDto>>(it)
        }
    }

    suspend fun fetchTournaments(token: String?): ApiOutcome<List<TournamentDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/tournaments", null, token) {
            json.decodeFromString<List<TournamentDto>>(it)
        }
    }

    suspend fun joinTournament(token: String, tournamentId: String): ApiOutcome<TournamentDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("POST", "/api/tournaments/$tournamentId/join", "{}", token) {
            json.decodeFromString<TournamentDto>(it)
        }
    }

    suspend fun fetchCosmetics(token: String): ApiOutcome<List<CosmeticItemDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/cosmetics", null, token) {
            json.decodeFromString<List<CosmeticItemDto>>(it)
        }
    }

    suspend fun unlockCosmetic(token: String, cosmeticId: String): ApiOutcome<ProfileDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("POST", "/api/cosmetics/$cosmeticId/unlock", "{}", token) {
            json.decodeFromString<ProfileDto>(it)
        }
    }

    suspend fun generateDeletionCode(token: String): ApiOutcome<DeletionCodeResponse> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("POST", "/api/account/deletion-code", "{}", token) {
            json.decodeFromString<DeletionCodeResponse>(it)
        }
    }

    suspend fun submitReport(token: String, reportedUserId: String, matchId: String?, reason: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject {
            put("reportedUserId", reportedUserId)
            if (matchId != null) put("matchId", matchId)
            put("reason", reason)
        }.toString()
        return executeJson("POST", "/api/reports", body, token) { Unit }
    }

    suspend fun blockPlayer(token: String, blockedUserId: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject { put("blockedUserId", blockedUserId) }.toString()
        return executeJson("POST", "/api/blocks", body, token) { Unit }
    }

    suspend fun fetchBlockedPlayers(token: String): ApiOutcome<List<BlockedPlayerDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/blocks", null, token) {
            json.decodeFromString<List<BlockedPlayerDto>>(it)
        }
    }

    suspend fun unblockPlayer(token: String, blockedUserId: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("DELETE", "/api/blocks/$blockedUserId", null, token) { Unit }
    }

    suspend fun fetchPlayers(token: String, query: String = ""): ApiOutcome<List<PlayerSummaryDto>> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val encoded = if (query.isBlank()) "" else "?q=${java.net.URLEncoder.encode(query.trim(), "UTF-8")}"
        return executeJson("GET", "/api/players$encoded", null, token) {
            json.decodeFromString<List<PlayerSummaryDto>>(it)
        }
    }

    suspend fun followPlayer(token: String, targetUserId: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        val body = buildJsonObject { put("targetUserId", targetUserId) }.toString()
        return executeJson("POST", "/api/follows", body, token) { Unit }
    }

    suspend fun unfollowPlayer(token: String, targetUserId: String): ApiOutcome<Unit> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("DELETE", "/api/follows/$targetUserId", null, token) { Unit }
    }

    suspend fun fetchInvites(token: String): ApiOutcome<InviteListDto> {
        if (!isConfigured) return ApiOutcome.Unavailable()
        return executeJson("GET", "/api/invites", null, token) {
            json.decodeFromString<InviteListDto>(it)
        }
    }

    fun connectWebSocket(token: String) {
        val url = wsEndpoint()
        if (url == null) {
            _wsState.value = SocketConnectionState.Unavailable(ApiOutcome.UNAVAILABLE_MESSAGE)
            return
        }
        disconnectWebSocket()
        activeToken = token
        _wsState.value = SocketConnectionState.Connecting

        // Credentials are NEVER placed in the WebSocket URL query string.
        val request = Request.Builder().url(url).build()
        activeSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val t = activeToken ?: return
                sendEnvelope(WsEnvelope(type = "auth", token = t))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val envelope = runCatching { json.decodeFromString<WsEnvelope>(text) }.getOrNull() ?: return
                if (envelope.type == "auth_ok") {
                    _wsState.value = SocketConnectionState.Connected
                } else if (envelope.type == "error" && envelope.code == "UNAUTHORIZED") {
                    _wsState.value = SocketConnectionState.Unavailable("Session expired. Please sign in again.")
                }
                _wsEvents.tryEmit(envelope)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSocket === webSocket) {
                    activeSocket = null
                    _wsState.value = if (code == 4001) {
                        SocketConnectionState.Unavailable("Session expired.")
                    } else {
                        SocketConnectionState.Disconnected
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSocket === webSocket) {
                    activeSocket = null
                    _wsState.value = SocketConnectionState.Unavailable(ApiOutcome.UNAVAILABLE_MESSAGE)
                }
            }
        })
    }

    fun sendEnvelope(envelope: WsEnvelope): Boolean {
        val ws = activeSocket ?: return false
        return ws.send(json.encodeToString(envelope))
    }

    fun disconnectWebSocket() {
        val ws = activeSocket
        activeSocket = null
        activeToken = null
        runCatching { ws?.close(1000, "client_closed") }
        _wsState.value = SocketConnectionState.Disconnected
    }

    private suspend fun <T> executeJson(
        method: String,
        path: String,
        bodyJson: String?,
        token: String?,
        parser: (String) -> T,
    ): ApiOutcome<T> = withContext(Dispatchers.IO) {
        try {
            val builder = Request.Builder().url(baseUrl + path)
            if (token != null) {
                builder.header("Authorization", "Bearer $token")
            }
            val body = bodyJson?.toRequestBody(jsonMedia)
            when (method) {
                "GET" -> builder.get()
                "POST" -> builder.post(body ?: "{}".toRequestBody(jsonMedia))
                "PATCH" -> builder.patch(body ?: "{}".toRequestBody(jsonMedia))
                "DELETE" -> builder.delete(body)
                else -> builder.method(method, body)
            }
            httpClient.newCall(builder.build()).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (resp.code == 429 || resp.code == 502 || resp.code == 503 || resp.code == 504) {
                    return@withContext ApiOutcome.Unavailable()
                }
                if (!resp.isSuccessful) {
                    val parsedErr = runCatching {
                        val obj = json.parseToJsonElement(respBody).jsonObject
                        val code = obj["code"]?.jsonPrimitive?.contentOrNull ?: "HTTP_${resp.code}"
                        val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "Request failed (${resp.code})"
                        code to msg
                    }.getOrElse {
                        val fallbackCode = if (resp.code == 401) "UNAUTHORIZED" else "HTTP_${resp.code}"
                        fallbackCode to "Request failed (${resp.code})"
                    }
                    return@withContext ApiOutcome.Failure(parsedErr.first, parsedErr.second)
                }
                ApiOutcome.Ok(parser(respBody))
            }
        } catch (_: IOException) {
            ApiOutcome.Unavailable()
        } catch (e: Exception) {
            ApiOutcome.Failure("CLIENT_ERROR", e.message ?: "Unexpected error")
        }
    }
}
