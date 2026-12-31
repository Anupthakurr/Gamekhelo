package com.duelarena.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.duelarena.app.ember.EmberPassHost
import com.duelarena.app.ember.EmberRaceViewModel
import com.duelarena.app.ui.components.DuelIntroOverlay
import com.duelarena.app.ui.components.MainNavTab
import com.duelarena.app.ui.components.PrintBottomRail
import com.duelarena.app.ui.screens.ArenaMatchScreen
import com.duelarena.app.ui.screens.FriendHubScreen
import com.duelarena.app.ui.screens.GameOpponentScreen
import com.duelarena.app.ui.screens.HomeScreen
import com.duelarena.app.ui.screens.LocalFriendScreen
import com.duelarena.app.ui.screens.LockerScreen
import com.duelarena.app.ui.screens.OnlineHubScreen
import com.duelarena.app.ui.screens.ProfileScreen
import com.duelarena.app.ui.screens.RanksScreen
import com.duelarena.app.ui.screens.TutorialScreen
import com.duelarena.app.ui.theme.DuelArenaTheme
import com.duelarena.app.ui.theme.PrintColors
import com.duelarena.app.vm.ArenaGameViewModel
import com.duelarena.app.vm.OfflineMode
import com.duelarena.app.vm.OnlineViewModel
import com.duelarena.core.ArenaGameId
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as DuelArenaApp).container

        setContent {
            DuelArenaTheme {
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route

                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (currentRoute != "ember") Modifier.safeDrawingPadding() else Modifier),
                    color = if (currentRoute == "ember") Color(0xFF0A1018) else PrintColors.Paper,
                ) {
                    val scope = rememberCoroutineScope()

                    val arenaVm: ArenaGameViewModel = viewModel(
                        factory = ArenaGameViewModel.Factory(container.database, container.prefs, container.audio)
                    )
                    val onlineVm: OnlineViewModel = viewModel(
                        factory = OnlineViewModel.Factory(container.onlineApi, container.prefs, container.database)
                    )

                    val settings by arenaVm.settings.collectAsState()
                    val matchUi by arenaVm.ui.collectAsState()
                    val savedGameIds by arenaVm.savedGameIds.collectAsState()
                    val onlineUi by onlineVm.ui.collectAsState()
                    val lanStatus by container.lanManager.status.collectAsState()
                    val history by container.database.matchHistoryDao().observeRecent().collectAsState(initial = emptyList())
                    val achievements by container.database.localAchievementDao().observeAll().collectAsState(initial = emptyList())

                    // Genuine cold launch or explicit Replay Intro in Profile only.
                    var showIntro by rememberSaveable { mutableStateOf(savedInstanceState == null) }
                    val showBottomRail = currentRoute in setOf("home", "ranks", "locker", "profile")

                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.weight(1f)) {
                                NavHost(navController = navController, startDestination = "home") {
                                    composable("home") {
                                        HomeScreen(
                                            savedGameIds = savedGameIds,
                                            onPickGame = { game ->
                                                navController.navigate("opponent/${game.id}") { launchSingleTop = true }
                                            },
                                            onOpenEmber = {
                                                navController.navigate("ember") { launchSingleTop = true }
                                            },
                                        )
                                    }

                                    composable("ember") {
                                        val emberVm: EmberRaceViewModel = viewModel(
                                            factory = EmberRaceViewModel.Factory(applicationContext, container.emberStorage),
                                        )
                                        EmberPassHost(
                                            vm = emberVm,
                                            globalHapticsEnabled = settings.hapticsEnabled,
                                            globalReducedMotion = settings.reducedMotion,
                                            onExitToArena = { navController.popBackStack() },
                                        )
                                    }

                                    composable("opponent/{gameId}") { entry ->
                                        val game = ArenaGameId.fromId(entry.arguments?.getString("gameId") ?: "grid") ?: ArenaGameId.GRID
                                        GameOpponentScreen(
                                            game = game,
                                            hasSavedMatch = game.id in savedGameIds,
                                            selectedDifficulty = settings.aiDifficulty,
                                            onlineConfigured = container.onlineApi.isConfigured,
                                            reducedMotion = settings.reducedMotion,
                                            onSelectDifficulty = arenaVm::changeDifficulty,
                                            onContinueSaved = {
                                                arenaVm.resumeSaved(game)
                                                navController.navigate("play") { launchSingleTop = true }
                                            },
                                            onPlayComputer = {
                                                arenaVm.startFresh(game, OfflineMode.COMPUTER, settings.aiDifficulty, 0)
                                                navController.navigate("play") { launchSingleTop = true }
                                            },
                                            onPassAndPlay = {
                                                arenaVm.startFresh(game, OfflineMode.PASS_AND_PLAY, settings.aiDifficulty, 0)
                                                navController.navigate("play") { launchSingleTop = true }
                                            },
                                            onPlayFriend = {
                                                if (game == ArenaGameId.GRID) {
                                                    onlineVm.selectGame(game)
                                                    navController.navigate("friends") { launchSingleTop = true }
                                                } else {
                                                    onlineVm.selectGame(game)
                                                    onlineVm.initializeIfConfigured()
                                                    navController.navigate("online") { launchSingleTop = true }
                                                }
                                            },
                                            onPlayOnline = {
                                                onlineVm.selectGame(game)
                                                onlineVm.initializeIfConfigured()
                                                navController.navigate("online") { launchSingleTop = true }
                                            },
                                            onBack = { navController.popBackStack() },
                                        )
                                    }

                                    composable("play") {
                                        ArenaMatchScreen(
                                            ui = matchUi,
                                            settings = settings,
                                            onSquareTap = arenaVm::onSquareTapped,
                                            onDirectAction = arenaVm::onDirectAction,
                                            onRollDie = arenaVm::onRollDie,
                                            onChoosePromotion = arenaVm::choosePromotion,
                                            onCancelPromotion = arenaVm::cancelPromotion,
                                            onRestart = arenaVm::restartSameGame,
                                            onRematch = arenaVm::rematchSwapSeats,
                                            onResign = arenaVm::resign,
                                            onToggleSound = { on -> scope.launch { container.prefs.setSoundEnabled(on) } },
                                            onBackToGames = {
                                                arenaVm.stopActiveBotAndLeave()
                                                navController.popBackStack("home", false)
                                            },
                                        )
                                    }

                                    composable("friends") {
                                        FriendHubScreen(
                                            onlineConfigured = container.onlineApi.isConfigured,
                                            reducedMotion = settings.reducedMotion,
                                            onPassAndPlay = {
                                                arenaVm.startFresh(ArenaGameId.GRID, OfflineMode.PASS_AND_PLAY, settings.aiDifficulty, 0)
                                                navController.navigate("play") { launchSingleTop = true }
                                            },
                                            onLocalWifi = { navController.navigate("lan") { launchSingleTop = true } },
                                            onOnlinePrivateRoom = {
                                                onlineVm.initializeIfConfigured()
                                                navController.navigate("online") { launchSingleTop = true }
                                            },
                                            onBack = { navController.popBackStack() },
                                        )
                                    }

                                    composable("lan") {
                                        LocalFriendScreen(
                                            status = lanStatus,
                                            settings = settings,
                                            onHost = { container.lanManager.startHosting(settings.displayName) },
                                            onJoin = { ip, port, code -> container.lanManager.joinHost(ip, port, code, settings.displayName) },
                                            onMove = container.lanManager::submitMove,
                                            onResign = container.lanManager::resign,
                                            onRequestRematch = container.lanManager::requestRematch,
                                            onClose = { container.lanManager.closeSession() },
                                            onBack = { navController.popBackStack() },
                                        )
                                    }

                                    composable("online") {
                                        OnlineHubScreen(
                                            ui = onlineUi,
                                            settings = settings,
                                            onRetryConnect = onlineVm::initializeIfConfigured,
                                            onSelectGame = onlineVm::selectGame,
                                            onQueueQuick = { onlineVm.startQueue("QUICK") },
                                            onQueueRanked = { onlineVm.startQueue("RANKED") },
                                            onCancelQueue = onlineVm::cancelQueue,
                                            onCreateRoom = onlineVm::createPrivateRoom,
                                            onJoinRoom = onlineVm::joinPrivateRoom,
                                            onSetRoomReady = onlineVm::setRoomReady,
                                            onLeaveRoom = onlineVm::leaveRoom,
                                            onOnlineMove = onlineVm::submitOnlineMove,
                                            onOnlineSquareTap = onlineVm::onOnlineSquareTapped,
                                            onOnlineDirectAction = onlineVm::onOnlineDirectAction,
                                            onOnlineRollDie = onlineVm::onOnlineRollDie,
                                            onChooseOnlinePromotion = onlineVm::onChooseOnlinePromotion,
                                            onCancelOnlinePromotion = onlineVm::onCancelOnlinePromotion,
                                            onResignOnline = onlineVm::resignOnlineMatch,
                                            onRematchOnline = onlineVm::requestOnlineRematch,
                                            onExitFinishedMatch = onlineVm::clearActiveMatch,
                                            onReportOpponent = onlineVm::reportOpponent,
                                            onBlockOpponent = onlineVm::blockOpponent,
                                            onPlayComputerFallback = {
                                                arenaVm.startFresh(onlineUi.selectedGame, OfflineMode.COMPUTER, settings.aiDifficulty, 0)
                                                navController.navigate("play") { popUpTo("home"); launchSingleTop = true }
                                            },
                                            onPlayPassPlayFallback = {
                                                arenaVm.startFresh(onlineUi.selectedGame, OfflineMode.PASS_AND_PLAY, settings.aiDifficulty, 0)
                                                navController.navigate("play") { popUpTo("home"); launchSingleTop = true }
                                            },
                                            onPlayLocalFriendFallback = {
                                                navController.navigate("lan") { popUpTo("home"); launchSingleTop = true }
                                            },
                                            onBack = { navController.popBackStack() },
                                        )
                                    }

                                    composable("ranks") {
                                        RanksScreen(
                                            onlineUi = onlineUi,
                                            localHistory = history,
                                            onRefreshOnline = onlineVm::refreshMeta,
                                            onJoinTournament = onlineVm::joinTournament,
                                            onPlayComputerFallback = {
                                                arenaVm.startFresh(ArenaGameId.GRID, OfflineMode.COMPUTER, settings.aiDifficulty, 0)
                                                navController.navigate("play") { launchSingleTop = true }
                                            },
                                        )
                                    }

                                    composable("locker") {
                                        LockerScreen(
                                            settings = settings,
                                            achievements = achievements,
                                            onlineUi = onlineUi,
                                            onSelectBoardStyle = { style -> scope.launch { container.prefs.setBoardStyle(style) } },
                                            onUnlockCosmetic = onlineVm::unlockCosmetic,
                                        )
                                    }

                                    composable("profile") {
                                        ProfileScreen(
                                            settings = settings,
                                            onlineUi = onlineUi,
                                            serverUrl = BuildConfig.ONLINE_SERVER_URL,
                                            privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
                                            deleteAccountUrl = BuildConfig.DELETE_ACCOUNT_URL,
                                            onUpdateName = { name -> scope.launch { container.prefs.setDisplayName(name) } },
                                            onToggleSound = { on -> scope.launch { container.prefs.setSoundEnabled(on) } },
                                            onToggleHaptics = { on -> scope.launch { container.prefs.setHapticsEnabled(on) } },
                                            onToggleReducedMotion = { on -> scope.launch { container.prefs.setReducedMotion(on) } },
                                            onReplayIntro = { showIntro = true },
                                            onGenerateDeletionCode = onlineVm::generateDeletionCode,
                                            onLogout = onlineVm::logoutOnline,
                                            onDeleteProfile = onlineVm::deleteOnlineProfile,
                                            onClearHistory = { scope.launch { container.database.matchHistoryDao().clearAll() } },
                                        )
                                    }

                                    composable("tutorial") {
                                        TutorialScreen(
                                            settings = settings,
                                            onComplete = {
                                                scope.launch {
                                                    container.prefs.setTutorialDone(true)
                                                    container.database.localAchievementDao().unlockIfLocked(
                                                        "tutorial_done",
                                                        System.currentTimeMillis(),
                                                    )
                                                }
                                            },
                                            onBack = { navController.popBackStack() },
                                        )
                                    }
                                }
                            }

                            if (showBottomRail) {
                                PrintBottomRail(
                                    currentRoute = currentRoute,
                                    onSelect = { tab: MainNavTab ->
                                        navController.navigate(tab.route) {
                                            popUpTo("home") { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                )
                            }
                        }

                        if (showIntro) {
                            DuelIntroOverlay(
                                reducedMotion = settings.reducedMotion,
                                isReady = true,
                                onFinished = { showIntro = false },
                            )
                        }
                    }
                }
            }
        }
    }
}
