package com.duelarena.core

import kotlinx.serialization.Serializable

// ============================================================
// Local Friend (Wi-Fi / Hotspot LAN) Wire Protocol
// Host is authoritative; guest authenticates with one-time invite token.
// ============================================================

@Serializable
data class LanMessage(
    val type: String, // HELLO, WELCOME, ERROR, MOVE, STATE, RESIGN, REMATCH_REQUEST, REMATCH_ACCEPT, CLOSE
    val inviteToken: String? = null,
    val sessionKey: String? = null,
    val displayName: String? = null,
    val row: Int? = null,
    val col: Int? = null,
    val actionId: String? = null,
    val expectedVersion: Int? = null,
    val state: GridDuelState? = null,
    val hostName: String? = null,
    val guestName: String? = null,
    val yourMark: PlayerMark? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val rematchRequestedBy: PlayerMark? = null,
)

// ============================================================
// Online Cloudflare Durable Object Protocol (HTTPS + WebSocket)
// ============================================================

@Serializable
data class GuestAuthResponse(
    val userId: String,
    val displayName: String,
    val avatarId: String = "ring",
    val avatarData: String? = null,
    val token: String,
    val rating: Int,
    val coins: Int,
    val unlockedCosmetics: List<String> = emptyList(),
)

@Serializable
data class ProfileDto(
    val userId: String,
    val displayName: String,
    val avatarId: String = "ring",
    val avatarData: String? = null,
    val rating: Int,
    val tier: String,
    val coins: Int,
    val wins: Int,
    val losses: Int,
    val draws: Int,
    val unlockedCosmetics: List<String> = emptyList(),
    val equippedBoardStyle: String = "navy",
)

@Serializable
data class LeaderboardEntryDto(
    val rank: Int,
    val gameId: String = "grid",
    val userId: String,
    val displayName: String,
    val rating: Int,
    val tier: String,
    val wins: Int,
    val matches: Int,
)

@Serializable
data class OnlineMatchRecordDto(
    val matchId: String,
    val gameId: String = "grid",
    val mode: String,
    val opponentName: String,
    val result: String,
    val endReason: String?,
    val ratingDelta: Int,
    val coinsAwarded: Int,
    val endedAtMs: Long,
)

@Serializable
data class TournamentDto(
    val id: String,
    val title: String,
    val status: String,
    val maxPlayers: Int,
    val joinedCount: Int,
    val badgeReward: String,
    val isJoined: Boolean = false,
    val winnerName: String? = null,
)

@Serializable
data class CosmeticItemDto(
    val id: String,
    val name: String,
    val category: String,
    val costCoins: Int,
    val owned: Boolean,
)

@Serializable
data class ClubDto(
    val id: String,
    val name: String,
    val tag: String,
    val motto: String,
    val memberCount: Int = 0,
    val isMember: Boolean = false,
)

@Serializable
data class LobbyStatusDto(
    val waitingByGame: Map<String, Int> = emptyMap(),
    val onlinePlayers: Int = 0,
    val seasonName: String = "Season 1 · Monsoon Sprint",
    val crossplayEnabled: Boolean = true,
)

@Serializable
data class TotdEntryDto(
    val rank: Int,
    val userId: String,
    val displayName: String,
    val bestTimeMs: Long,
    val carId: String = "gt_ember",
)

@Serializable
data class TotdStatusDto(
    val dateKey: String,
    val maxAttempts: Int = 3,
    val myAttempts: Int = 0,
    val myBestMs: Long? = null,
    val entries: List<TotdEntryDto> = emptyList(),
)

@Serializable
data class LiveryDto(
    val id: String,
    val creatorUserId: String,
    val creatorName: String,
    val title: String,
    val carId: String = "gt_ember",
    val paintIndex: Int = 0,
    val primaryHex: Int = 0xFFF33E1E.toInt(),
    val accentHex: Int = 0xFFFFD06F.toInt(),
    val decalId: String = "none",
    val wheelId: String = "stock",
    val bodyKitId: String = "stock",
    val plateTag: String = "DL-01-GT",
    val usesCount: Int = 0,
)

@Serializable
data class EmberOnlineStateDto(
    val track: Int = 0,
    val carCount: Int = 4,
    val level: Int = 1,
    val coopRelay: Boolean = false,
    val p1FinishMs: Long? = null,
    val p2FinishMs: Long? = null,
    val p1TopKmh: Int = 0,
    val p2TopKmh: Int = 0,
)

@Serializable
data class OnlineMatchSnapshot(
    val matchId: String,
    val mode: String, // QUICK, RANKED, PRIVATE, TOURNAMENT
    val gameId: String = "grid",
    val rulesVersion: Int = 1,
    val turnDurationMs: Int = 20_000,
    val rolledDie: Int? = null,
    val roomCode: String? = null,
    val playerP1Id: String,
    val playerP1Name: String,
    val playerP1Rating: Int = 1000,
    val playerP2Id: String,
    val playerP2Name: String,
    val playerP2Rating: Int = 1000,
    val yourMark: PlayerMark,
    val state: GridDuelState,
    val arenaState: ArenaState? = null,
    val emberState: EmberOnlineStateDto? = null,
    val turnDeadlineMs: Long? = null,
    val serverNowMs: Long,
    val p1DisconnectedUntilMs: Long? = null,
    val p2DisconnectedUntilMs: Long? = null,
    val p1DisconnectGraceUsed: Boolean = false,
    val p2DisconnectGraceUsed: Boolean = false,
    val rematchP1: Boolean = false,
    val rematchP2: Boolean = false,
    val ratingDeltaP1: Int = 0,
    val ratingDeltaP2: Int = 0,
    val coinsAwardedYou: Int = 0,
)

@Serializable
data class WsEnvelope(
    val type: String,
    val token: String? = null,
    val mode: String? = null,
    val gameId: String? = null,
    val rulesVersion: Int? = null,
    val roomCode: String? = null,
    val matchId: String? = null,
    val expectedVersion: Int? = null,
    val actionId: String? = null,
    val row: Int? = null,
    val col: Int? = null,
    val action: ArenaAction? = null,
    val ready: Boolean? = null,
    val displayName: String? = null,
    val tournamentId: String? = null,
    val snapshot: OnlineMatchSnapshot? = null,
    val code: String? = null,
    val message: String? = null,
    val queuedAtMs: Long? = null,
    val hostReady: Boolean? = null,
    val guestReady: Boolean? = null,
    val hostName: String? = null,
    val guestName: String? = null,
    val expiresAtMs: Long? = null,
    val serverNowMs: Long? = null,
    val userId: String? = null,
    val rating: Int? = null,
    val coins: Int? = null,
    val duplicate: Boolean? = null,
    val emberTrack: Int? = null,
    val emberCarCount: Int? = null,
    val emberLevel: Int? = null,
    val coopRelay: Boolean? = null,
    val finishMillis: Long? = null,
    val topSpeedKmh: Int? = null,
    val relayLeg: Int? = null,
    val sabotageKind: String? = null,
    val sabotageBy: String? = null,
    val sabotageVotes: Int? = null,
    val spectatorsCount: Int? = null,
    val waitingByGame: Map<String, Int>? = null,
    val onlinePlayers: Int? = null,
    val targetUserId: String? = null,
    val inviteId: String? = null,
    val incomingInvites: List<MatchInviteDto>? = null,
    val outgoingInvites: List<MatchInviteDto>? = null,
    val carId: String? = null,
    val s: Double? = null,
    val x: Double? = null,
    val v: Double? = null,
    val yaw: Double? = null,
    val roll: Double? = null,
    val steer: Double? = null,
    val jumpY: Double? = null,
    val brake: Boolean? = null,
    val boost: Boolean? = null,
)

@Serializable
data class PlayerSummaryDto(
    val userId: String,
    val displayName: String,
    val avatarId: String = "ring",
    val avatarData: String? = null,
    val rating: Int = 1000,
    val tier: String = "Bronze",
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val isOnline: Boolean = false,
    val isFollowing: Boolean = false,
    val followsYou: Boolean = false,
)

@Serializable
data class MatchInviteDto(
    val inviteId: String,
    val fromUserId: String,
    val fromName: String,
    val toUserId: String,
    val toName: String,
    val gameId: String = "grid",
    val emberTrack: Int = 0,
    val emberCarCount: Int = 4,
    val emberLevel: Int = 1,
    val coopRelay: Boolean = false,
    val expiresAtMs: Long = 0L,
)

@Serializable
data class InviteListDto(
    val incoming: List<MatchInviteDto> = emptyList(),
    val outgoing: List<MatchInviteDto> = emptyList(),
)

@Serializable
data class DeletionCodeResponse(
    val deletionCode: String,
    val note: String,
)

@Serializable
data class BlockedPlayerDto(
    val userId: String,
    val displayName: String,
)

object CuratedProfileCatalog {
    val aliases: List<String> = listOf(
        "SwiftFox",
        "TacticOwl",
        "AmberRook",
        "CalmLotus",
        "VoltTiger",
        "CobaltFinch",
        "GridFalcon",
        "MintCrane",
        "IndigoWolf",
        "CrispLynx",
        "RiverKnight",
        "DawnPanda",
    )

    val avatars: List<Pair<String, String>> = listOf(
        "ring" to "Ring",
        "cross" to "Cross",
        "shield" to "Shield",
        "spark" to "Spark",
        "compass" to "Compass",
        "hex" to "Hex",
    )

    val reportReasons: List<Pair<String, String>> = listOf(
        "STALLING" to "Intentional stalling",
        "UNSPORTSMANLIKE" to "Unsportsmanlike play",
        "HARASSMENT" to "Inappropriate behavior",
        "BUG_ABUSE" to "Exploiting a bug",
    )
}
