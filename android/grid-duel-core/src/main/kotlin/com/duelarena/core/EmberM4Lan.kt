package com.duelarena.core

import kotlinx.serialization.Serializable

@Serializable
enum class EmberLanRole(
    val label: String,
    val hasInputAuthority: Boolean,
    val canEarnRewards: Boolean,
) {
    HOST("HOST", hasInputAuthority = true, canEarnRewards = true),
    RACER("RACER", hasInputAuthority = true, canEarnRewards = true),
    SPECTATOR("SPECTATOR", hasInputAuthority = false, canEarnRewards = false),
}

@Serializable
enum class EmberLanMatchMode(val wire: String, val label: String, val description: String) {
    LAN_RACE("race", "1v1 LAN RACE", "Head-to-head sprint across any built-in track with shared countdown."),
    LAN_ROAM_DUEL("duel", "PRIVATE ROAM DUEL", "Cruise together on Free Roam and send/accept a 150m street duel."),
}

@Serializable
data class EmberLanBeacon(
    val hostName: String,
    val hostIp: String = "",
    val port: Int,
    val inviteCode: String,
    val trackId: Int,
    val matchMode: EmberLanMatchMode,
    val acceptingRacers: Boolean,
    val acceptingSpectators: Boolean,
    val sentAtMs: Long = 0L,
)

@Serializable
data class EmberLanPacket(
    val type: String,
    val senderName: String = "",
    val senderRole: String = EmberLanRole.HOST.name,
    val inviteCode: String = "",
    val trackId: Int = 0,
    val carId: String = "gt_ember",
    val matchMode: String = EmberLanMatchMode.LAN_RACE.wire,
    val tick: Int = 0,
    val s: Double = 0.0,
    val x: Double = 0.0,
    val v: Double = 0.0,
    val yaw: Double = 0.0,
    val roll: Double = 0.0,
    val steer: Double = 0.0,
    val jumpY: Double = 0.0,
    val brake: Boolean = false,
    val boost: Boolean = false,
    val finishMillis: Long = 0L,
    val topKmh: Int = 0,
    val accepted: Boolean = false,
    val message: String = "",
)

data class EmberLanOutcome(
    val finished: Boolean,
    val winnerRole: EmberLanRole?,
    val headline: String,
    val detail: String,
)

object EmberLanRules {
    const val DISCOVERY_UDP_PORT: Int = 41975
    const val INVITE_TTL_MS: Long = 10 * 60 * 1000L

    fun constantTimeEquals(expected: String?, actual: String?): Boolean {
        if (expected == null || actual == null) return false
        if (expected.length != actual.length) return false
        var acc = 0
        for (i in expected.indices) {
            acc = acc or (expected[i].code xor actual[i].code)
        }
        return acc == 0
    }

    fun isSpectatorInputAllowed(role: EmberLanRole): Boolean = role.hasInputAuthority

    fun canReceiveRewards(role: EmberLanRole): Boolean = role.canEarnRewards

    fun resolveOutcome(
        hostFinishMs: Long,
        guestFinishMs: Long,
        hostForfeited: Boolean,
        guestForfeited: Boolean,
        hostName: String,
        guestName: String,
    ): EmberLanOutcome {
        return when {
            hostForfeited && !guestForfeited -> EmberLanOutcome(
                finished = true,
                winnerRole = EmberLanRole.RACER,
                headline = "$guestName WINS BY FORFEIT",
                detail = "$hostName disconnected or retired from the LAN session.",
            )
            guestForfeited && !hostForfeited -> EmberLanOutcome(
                finished = true,
                winnerRole = EmberLanRole.HOST,
                headline = "$hostName WINS BY FORFEIT",
                detail = "$guestName disconnected or retired from the LAN session.",
            )
            hostFinishMs > 0L && (guestFinishMs <= 0L || hostFinishMs <= guestFinishMs) -> EmberLanOutcome(
                finished = true,
                winnerRole = EmberLanRole.HOST,
                headline = "$hostName WINS LAN DUEL",
                detail = "Host ${EmberEngine.formatLapMillis(hostFinishMs)} vs Guest ${if (guestFinishMs > 0L) EmberEngine.formatLapMillis(guestFinishMs) else "DNF"}",
            )
            guestFinishMs > 0L -> EmberLanOutcome(
                finished = true,
                winnerRole = EmberLanRole.RACER,
                headline = "$guestName WINS LAN DUEL",
                detail = "Guest ${EmberEngine.formatLapMillis(guestFinishMs)} vs Host ${if (hostFinishMs > 0L) EmberEngine.formatLapMillis(hostFinishMs) else "DNF"}",
            )
            else -> EmberLanOutcome(
                finished = false,
                winnerRole = null,
                headline = "LAN MATCH IN PROGRESS",
                detail = "Waiting for both drivers to cross the finish line.",
            )
        }
    }
}
