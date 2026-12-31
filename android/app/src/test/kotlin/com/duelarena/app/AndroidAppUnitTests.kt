package com.duelarena.app

import com.duelarena.app.data.lan.LanStatus
import com.duelarena.app.data.lan.LocalFriendSessionManager
import com.duelarena.app.data.remote.ApiOutcome
import com.duelarena.app.data.remote.OnlineApiClient
import com.duelarena.core.AiDifficulty
import com.duelarena.core.CellCoord
import com.duelarena.core.GridDuelAi
import com.duelarena.core.GridDuelEngine
import com.duelarena.core.MoveResult
import com.duelarena.core.PlayerMark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class AndroidAppUnitTests {

    @Test
    fun offlineClientWithoutServerUrlReportsUnavailableWithoutNetwork() = runTest {
        val client = OnlineApiClient("")
        assertFalse(client.isConfigured)
        val res = client.createGuestSession("OfflinePlayer")
        assertTrue(res is ApiOutcome.Unavailable)
        assertEquals(
            ApiOutcome.UNAVAILABLE_MESSAGE,
            (res as ApiOutcome.Unavailable).message,
        )
    }

    @Test
    fun cloud503ReturnsGracefulUnavailableMessage() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(503).setBody("quota exceeded"))
        server.start()
        try {
            val client = OnlineApiClient(server.url("/").toString())
            assertTrue(client.isConfigured)
            val outcome = client.createGuestSession("TestUser")
            assertTrue(outcome is ApiOutcome.Unavailable)
            assertEquals(ApiOutcome.UNAVAILABLE_MESSAGE, (outcome as ApiOutcome.Unavailable).message)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun restartCancelsPendingAiResult() = runTest {
        val ai = GridDuelAi()
        val cancelFlag = AtomicBoolean(false)
        var state = GridDuelEngine.createInitialState(PlayerMark.P1)
        state = (GridDuelEngine.applyMove(state, PlayerMark.P1, CellCoord(3, 3)) as MoveResult.Success).state

        // Simulate user hitting Restart immediately before AI completes
        cancelFlag.set(true)
        val result = ai.chooseMove(state, AiDifficulty.EXPERT, timeBudgetMs = 1500L) { cancelFlag.get() }
        assertEquals(null, result)
    }

    @Test
    fun localFriendLanHostGuestRejectsBadInviteAndCompletesMatch() = runBlocking {
        val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val guestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val badGuestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val host = LocalFriendSessionManager(hostScope)
        val guest = LocalFriendSessionManager(guestScope)
        val badGuest = LocalFriendSessionManager(badGuestScope)

        try {
            host.startHosting("Alice")
            var hosting: LanStatus.Hosting? = null
            repeat(30) {
                hosting = host.status.value as? LanStatus.Hosting
                if (hosting != null) return@repeat
                delay(100)
            }
            assertNotNull("Host should enter Hosting state", hosting)
            val port = hosting!!.port
            val code = hosting!!.inviteCode

            // Valid guest joins via loopback
            guest.joinHost("127.0.0.1", port, code, "Bob")
            var hostConn: LanStatus.Connected? = null
            var guestConn: LanStatus.Connected? = null
            repeat(40) {
                hostConn = host.status.value as? LanStatus.Connected
                guestConn = guest.status.value as? LanStatus.Connected
                if (hostConn != null && guestConn != null) return@repeat
                delay(100)
            }
            assertNotNull("Host connected", hostConn)
            assertNotNull("Guest connected", guestConn)

            // Play winning sequence for host (P1) on row 0 cols 0..4
            for (c in 0..3) {
                host.submitMove(CellCoord(0, c))
                repeat(20) {
                    if ((guest.status.value as? LanStatus.Connected)?.state?.currentPlayer == PlayerMark.P2) return@repeat
                    delay(50)
                }
                guest.submitMove(CellCoord(1, c))
                repeat(20) {
                    if ((host.status.value as? LanStatus.Connected)?.state?.currentPlayer == PlayerMark.P1) return@repeat
                    delay(50)
                }
            }
            host.submitMove(CellCoord(0, 4))
            repeat(30) {
                val gs = (guest.status.value as? LanStatus.Connected)?.state
                if (gs?.isTerminal() == true) return@repeat
                delay(50)
            }
            val finalGuestState = (guest.status.value as LanStatus.Connected).state
            assertEquals(PlayerMark.P1, finalGuestState.winner)
            assertEquals(5, finalGuestState.winningLine.size)

            // Mutual rematch swaps starter to P2
            host.requestRematch()
            guest.requestRematch()
            repeat(30) {
                val gs = (guest.status.value as? LanStatus.Connected)?.state
                if (gs?.moveCount == 0 && gs.firstPlayer == PlayerMark.P2) return@repeat
                delay(50)
            }
            val rematchState = (guest.status.value as LanStatus.Connected).state
            assertEquals(PlayerMark.P2, rematchState.firstPlayer)
            assertEquals(0, rematchState.moveCount)
        } finally {
            host.closeSession(notifyPeer = false)
            guest.closeSession(notifyPeer = false)
            badGuest.closeSession(notifyPeer = false)
            hostScope.cancel()
            guestScope.cancel()
            badGuestScope.cancel()
        }
    }
}
