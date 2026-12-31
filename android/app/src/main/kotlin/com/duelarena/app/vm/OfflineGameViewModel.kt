package com.duelarena.app.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duelarena.app.data.audio.SoundHapticsController
import com.duelarena.app.data.local.DuelArenaDatabase
import com.duelarena.app.data.local.MatchHistoryEntity
import com.duelarena.app.data.local.PreferencesStore
import com.duelarena.app.data.local.SavedOfflineGameEntity
import com.duelarena.app.data.local.UserSettings
import com.duelarena.core.AiDifficulty
import com.duelarena.core.AiHint
import com.duelarena.core.CellCoord
import com.duelarena.core.GameStatus
import com.duelarena.core.GridDuelAi
import com.duelarena.core.GridDuelEngine
import com.duelarena.core.GridDuelState
import com.duelarena.core.MoveResult
import com.duelarena.core.PlayerMark
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

enum class OfflineMode { COMPUTER, PASS_AND_PLAY }

data class OfflineGameUiState(
    val mode: OfflineMode = OfflineMode.COMPUTER,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val humanMark: PlayerMark = PlayerMark.P1,
    val state: GridDuelState = GridDuelEngine.createInitialState(PlayerMark.P1),
    val isAiThinking: Boolean = false,
    val hint: AiHint? = null,
    val isHintLoading: Boolean = false,
    val statusNote: String? = null,
    val matchSaved: Boolean = false,
    val matchKey: String = UUID.randomUUID().toString(),
    val p1Wins: Int = 0,
    val p2Wins: Int = 0,
)

class OfflineGameViewModel(
    private val database: DuelArenaDatabase,
    private val prefs: PreferencesStore,
    private val audio: SoundHapticsController,
    private val ai: GridDuelAi = GridDuelAi(),
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    private val _ui = MutableStateFlow(OfflineGameUiState())
    val ui: StateFlow<OfflineGameUiState> = _ui.asStateFlow()

    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings(),
    )

    private var aiJob: Job? = null
    private var aiCancelFlag = AtomicBoolean(false)
    private var hintJob: Job? = null
    // Monotonic session generation guards against stale AI results arriving after restart/rematch/resign.
    private var gameGeneration: Long = 0L

    fun startNewSession(mode: OfflineMode, difficulty: AiDifficulty = _ui.value.aiDifficulty, resumeIfSaved: Boolean = false) {
        cancelPendingWork()
        viewModelScope.launch {
            if (resumeIfSaved) {
                val saved = withContext(ioDispatcher) { database.savedOfflineGameDao().get("game_grid") }
                if (saved != null) {
                    val restored = runCatching { json.decodeFromString<GridDuelState>(saved.stateJson) }.getOrNull()
                    if (restored != null && !restored.isTerminal()) {
                        gameGeneration++
                        val restoredMode = runCatching { OfflineMode.valueOf(saved.mode) }.getOrDefault(mode)
                        val restoredDiff = runCatching { AiDifficulty.valueOf(saved.aiDifficulty) }.getOrDefault(difficulty)
                        val restoredHuman = runCatching { PlayerMark.valueOf(saved.humanMark) }.getOrDefault(PlayerMark.P1)
                        _ui.value = OfflineGameUiState(
                            mode = restoredMode,
                            aiDifficulty = restoredDiff,
                            humanMark = restoredHuman,
                            state = restored,
                            statusNote = "Resumed your saved match.",
                        )
                        maybeTriggerAiMove()
                        return@launch
                    }
                }
            }
            prefs.setAiDifficulty(difficulty)
            gameGeneration++
            val fresh = GridDuelEngine.createInitialState(PlayerMark.P1)
            _ui.value = OfflineGameUiState(
                mode = mode,
                aiDifficulty = difficulty,
                humanMark = PlayerMark.P1,
                state = fresh,
                matchKey = UUID.randomUUID().toString(),
            )
            persistActiveGame()
            maybeTriggerAiMove()
        }
    }

    fun changeDifficulty(difficulty: AiDifficulty) {
        if (_ui.value.aiDifficulty == difficulty) return
        viewModelScope.launch { prefs.setAiDifficulty(difficulty) }
        _ui.update { it.copy(aiDifficulty = difficulty) }
        if (_ui.value.mode == OfflineMode.COMPUTER) {
            restartGame()
        }
    }

    fun onCellTapped(coord: CellCoord) {
        val current = _ui.value
        if (current.state.isTerminal() || current.isAiThinking) return
        val activePlayer = current.state.currentPlayer ?: return
        if (current.mode == OfflineMode.COMPUTER && activePlayer != current.humanMark) return

        when (val res = GridDuelEngine.applyMove(current.state, activePlayer, coord)) {
            is MoveResult.Rejected -> {
                viewModelScope.launch {
                    val s = settings.value
                    audio.playError(s.soundEnabled, s.hapticsEnabled)
                }
                _ui.update { it.copy(statusNote = "That cell cannot be played.") }
            }
            is MoveResult.Success -> {
                cancelHint()
                _ui.update {
                    it.copy(
                        state = res.state,
                        hint = null,
                        statusNote = null,
                    )
                }
                viewModelScope.launch {
                    val s = settings.value
                    if (res.state.isTerminal()) {
                        audio.playWin(s.soundEnabled, s.hapticsEnabled)
                    } else {
                        audio.playPlace(activePlayer == PlayerMark.P1, s.soundEnabled, s.hapticsEnabled)
                    }
                }
                if (res.state.isTerminal()) {
                    recordFinishedMatch(res.state)
                } else {
                    persistActiveGame()
                    maybeTriggerAiMove()
                }
            }
        }
    }

    fun restartGame() {
        cancelPendingWork()
        gameGeneration++
        val cur = _ui.value
        val fresh = GridDuelEngine.createInitialState(cur.state.firstPlayer)
        _ui.value = cur.copy(
            state = fresh,
            isAiThinking = false,
            hint = null,
            isHintLoading = false,
            statusNote = "Match restarted.",
            matchSaved = false,
            matchKey = UUID.randomUUID().toString(),
        )
        persistActiveGame()
        maybeTriggerAiMove()
    }

    fun rematch() {
        cancelPendingWork()
        gameGeneration++
        val cur = _ui.value
        val fresh = GridDuelEngine.createRematchState(cur.state)
        _ui.value = cur.copy(
            state = fresh,
            isAiThinking = false,
            hint = null,
            isHintLoading = false,
            statusNote = "Rematch — ${if (fresh.firstPlayer == PlayerMark.P1) "Turquoise Ring" else "Amber Cross"} starts first.",
            matchSaved = false,
            matchKey = UUID.randomUUID().toString(),
        )
        persistActiveGame()
        maybeTriggerAiMove()
    }

    fun resign() {
        val cur = _ui.value
        if (cur.state.isTerminal()) return
        cancelPendingWork()
        gameGeneration++
        val resigning = if (cur.mode == OfflineMode.COMPUTER) cur.humanMark else (cur.state.currentPlayer ?: PlayerMark.P1)
        val ended = GridDuelEngine.resign(cur.state, resigning)
        _ui.value = cur.copy(
            state = ended,
            isAiThinking = false,
            hint = null,
            statusNote = "Match resigned.",
        )
        recordFinishedMatch(ended)
    }

    fun cancelAiThinking() {
        if (!_ui.value.isAiThinking) return
        cancelPendingWork()
        _ui.update { it.copy(isAiThinking = false, statusNote = "Computer turn paused. Tap Restart or Rematch.") }
    }

    fun requestHint() {
        val cur = _ui.value
        if (cur.state.isTerminal() || cur.isAiThinking || cur.isHintLoading) return
        val expectedGen = gameGeneration
        val expectedVer = cur.state.version
        hintJob?.cancel()
        _ui.update { it.copy(isHintLoading = true, hint = null) }
        hintJob = viewModelScope.launch {
            val suggestion = withContext(computeDispatcher) {
                ai.suggestHint(cur.state, timeBudgetMs = 350L) { expectedGen != gameGeneration }
            }
            if (expectedGen == gameGeneration && _ui.value.state.version == expectedVer) {
                _ui.update { it.copy(isHintLoading = false, hint = suggestion, statusNote = suggestion?.reason) }
            } else {
                _ui.update { it.copy(isHintLoading = false) }
            }
        }
    }

    private fun maybeTriggerAiMove() {
        val cur = _ui.value
        if (cur.mode != OfflineMode.COMPUTER) return
        if (cur.state.isTerminal()) return
        val active = cur.state.currentPlayer ?: return
        if (active == cur.humanMark) return

        val capturedState = cur.state
        val capturedDifficulty = cur.aiDifficulty
        val capturedGen = gameGeneration
        val capturedVersion = cur.state.version

        aiCancelFlag.set(true)
        val localCancel = AtomicBoolean(false)
        aiCancelFlag = localCancel
        aiJob?.cancel()

        _ui.update { it.copy(isAiThinking = true, hint = null) }
        aiJob = viewModelScope.launch {
            val move = withContext(computeDispatcher) {
                ai.chooseMove(
                    state = capturedState,
                    difficulty = capturedDifficulty,
                    timeBudgetMs = capturedDifficulty.timeBudgetMs,
                    isCancelled = { localCancel.get() || capturedGen != gameGeneration },
                )
            }
            // Strictly discard stale results after restart/rematch/resign/version advance.
            if (localCancel.get() || capturedGen != gameGeneration || _ui.value.state.version != capturedVersion || _ui.value.state.isTerminal()) {
                return@launch
            }
            if (move == null) {
                _ui.update { it.copy(isAiThinking = false) }
                return@launch
            }
            val applied = GridDuelEngine.applyMove(_ui.value.state, active, move)
            if (applied is MoveResult.Success) {
                _ui.update {
                    it.copy(
                        state = applied.state,
                        isAiThinking = false,
                        statusNote = null,
                    )
                }
                val s = settings.value
                if (applied.state.isTerminal()) {
                    audio.playWin(s.soundEnabled, s.hapticsEnabled)
                    recordFinishedMatch(applied.state)
                } else {
                    audio.playPlace(active == PlayerMark.P1, s.soundEnabled, s.hapticsEnabled)
                    persistActiveGame()
                }
            } else {
                _ui.update { it.copy(isAiThinking = false) }
            }
        }
    }

    private fun persistActiveGame() {
        val cur = _ui.value
        if (cur.state.isTerminal()) return
        val encoded = json.encodeToString(cur.state)
        viewModelScope.launch(ioDispatcher) {
            database.savedOfflineGameDao().save(
                SavedOfflineGameEntity(
                    slotKey = "game_grid",
                    gameId = "grid",
                    rulesVersion = 1,
                    mode = cur.mode.name,
                    aiDifficulty = cur.aiDifficulty.name,
                    humanMark = cur.humanMark.name,
                    stateJson = encoded,
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun recordFinishedMatch(finalState: GridDuelState) {
        val cur = _ui.value
        if (cur.matchSaved) return
        val p1Inc = if (finalState.winner == PlayerMark.P1) 1 else 0
        val p2Inc = if (finalState.winner == PlayerMark.P2) 1 else 0
        _ui.update {
            it.copy(
                matchSaved = true,
                p1Wins = it.p1Wins + p1Inc,
                p2Wins = it.p2Wins + p2Inc,
            )
        }

        val modeLabel = if (cur.mode == OfflineMode.COMPUTER) {
            "COMPUTER_${cur.aiDifficulty.name}"
        } else {
            "PASS_AND_PLAY"
        }
        val opponentName = if (cur.mode == OfflineMode.COMPUTER) {
            "Computer (${cur.aiDifficulty.label})"
        } else {
            "Friend (Shared)"
        }
        val resultLabel = when {
            finalState.status == GameStatus.DRAW -> "DRAW"
            finalState.winner == cur.humanMark -> "WIN"
            else -> "LOSS"
        }
        val now = System.currentTimeMillis()
        viewModelScope.launch(ioDispatcher) {
            database.savedOfflineGameDao().delete("game_grid")
            database.matchHistoryDao().insert(
                MatchHistoryEntity(
                    matchKey = cur.matchKey,
                    mode = modeLabel,
                    opponentName = opponentName,
                    result = resultLabel,
                    endReason = finalState.endReason?.name ?: "FINISHED",
                    movesCount = finalState.moveCount,
                    playedAtMs = now,
                )
            )
            // Update local offline achievements (never submitted for online ranked rewards!)
            database.localAchievementDao().unlockIfLocked("first_game", now)
            if (cur.mode == OfflineMode.COMPUTER && resultLabel == "WIN") {
                database.localAchievementDao().unlockIfLocked("beat_ai", now)
                if (cur.aiDifficulty == AiDifficulty.HARD || cur.aiDifficulty == AiDifficulty.EXPERT) {
                    database.localAchievementDao().unlockIfLocked("beat_hard", now)
                }
            }
            if (database.matchHistoryDao().countWins() >= 5) {
                database.localAchievementDao().unlockIfLocked("five_wins", now)
            }
        }
    }

    private fun cancelPendingWork() {
        aiCancelFlag.set(true)
        aiJob?.cancel()
        aiJob = null
        cancelHint()
    }

    private fun cancelHint() {
        hintJob?.cancel()
        hintJob = null
    }

    suspend fun hasSavedGame(): Boolean = withContext(ioDispatcher) {
        val saved = database.savedOfflineGameDao().get("game_grid") ?: return@withContext false
        val st = runCatching { json.decodeFromString<GridDuelState>(saved.stateJson) }.getOrNull()
        st != null && !st.isTerminal()
    }

    override fun onCleared() {
        cancelPendingWork()
        super.onCleared()
    }

    class Factory(
        private val database: DuelArenaDatabase,
        private val prefs: PreferencesStore,
        private val audio: SoundHapticsController,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OfflineGameViewModel(database, prefs, audio) as T
        }
    }
}
