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
import com.duelarena.core.ArenaAction
import com.duelarena.core.ArenaGameId
import com.duelarena.core.ArenaRules
import com.duelarena.core.ArenaState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class ArenaMatchUiState(
    val game: ArenaGameId = ArenaGameId.GRID,
    val mode: OfflineMode = OfflineMode.COMPUTER,
    val difficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val humanSeat: Int = 0, // Seat 0 = Fox (Vermilion Ring / Light), Seat 1 = Raven (Ink Cross / Dark)
    val state: ArenaState = ArenaRules.create("grid"),
    val legalActions: List<ArenaAction> = emptyList(),
    val selectedSquare: Int = -1,
    val pendingPromoMoves: List<ArenaAction> = emptyList(),
    val isBotThinking: Boolean = false,
    val statusNote: String? = null,
    val matchKey: String = UUID.randomUUID().toString(),
    val matchSaved: Boolean = false,
    val seat0Wins: Int = 0,
    val seat1Wins: Int = 0,
)

/**
 * Unified offline ViewModel for all 6 games (`grid`, `chess`, `ludo`, `checkers`, `boxes`, `snakes`).
 * - One persistent Room save slot per game (`game_<id>`).
 * - Never overwrites an unfinished save without explicit confirmation in the UI.
 * - Fair uniform dice via SecureRandom; persisted immediately so pausing/reopening cannot reroll!
 * - Off-thread bot with monotonic generation guard cancelling stale work on restart/switch.
 */
class ArenaGameViewModel(
    private val database: DuelArenaDatabase,
    private val prefs: PreferencesStore,
    private val audio: SoundHapticsController,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val secureRandom = SecureRandom()

    private val _ui = MutableStateFlow(ArenaMatchUiState())
    val ui: StateFlow<ArenaMatchUiState> = _ui.asStateFlow()

    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings(),
    )

    val savedGameIds: StateFlow<Set<String>> = database.savedOfflineGameDao().observeAll()
        .map { list -> list.map { it.gameId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private var botJob: Job? = null
    private var botCancelFlag = AtomicBoolean(false)
    private var generation = 0L

    private fun slotKey(game: ArenaGameId): String = "game_${game.id}"

    fun startFresh(game: ArenaGameId, mode: OfflineMode, difficulty: AiDifficulty = settings.value.aiDifficulty, humanSeat: Int = 0) {
        cancelBot()
        generation++
        viewModelScope.launch {
            if (game.hasDifficulty) prefs.setAiDifficulty(difficulty)
            val initial = ArenaRules.create(game.id)
            val legal = ArenaRules.actions(initial)
            _ui.value = ArenaMatchUiState(
                game = game,
                mode = mode,
                difficulty = difficulty,
                humanSeat = humanSeat,
                state = initial,
                legalActions = legal,
                matchKey = UUID.randomUUID().toString(),
            )
            persistCurrent()
            maybeScheduleBot()
        }
    }

    fun resumeSaved(game: ArenaGameId) {
        cancelBot()
        generation++
        viewModelScope.launch {
            val saved = withContext(ioDispatcher) { database.savedOfflineGameDao().get(slotKey(game)) }
            if (saved == null) {
                startFresh(game, OfflineMode.COMPUTER)
                return@launch
            }
            val parsed = runCatching { json.decodeFromString<ArenaState>(saved.stateJson) }.getOrNull()
            if (parsed == null || parsed.id != game.id || saved.rulesVersion != game.rulesVersion || parsed.isTerminal()) {
                // Unknown or outdated save: never guess game! Clear safely and start fresh.
                startFresh(game, OfflineMode.COMPUTER)
                return@launch
            }
            val mode = runCatching { OfflineMode.valueOf(saved.mode) }.getOrDefault(OfflineMode.COMPUTER)
            val diff = runCatching { AiDifficulty.valueOf(saved.aiDifficulty) }.getOrDefault(AiDifficulty.MEDIUM)
            val seat = if (saved.humanMark == "1" || saved.humanMark == "P2") 1 else 0
            _ui.value = ArenaMatchUiState(
                game = game,
                mode = mode,
                difficulty = diff,
                humanSeat = seat,
                state = parsed,
                legalActions = ArenaRules.actions(parsed),
                statusNote = "Resumed saved ${game.title} match.",
            )
            maybeScheduleBot()
        }
    }

    fun stopActiveBotAndLeave() {
        cancelBot()
        generation++
    }

    fun changeDifficulty(diff: AiDifficulty) {
        viewModelScope.launch { prefs.setAiDifficulty(diff) }
        _ui.update { it.copy(difficulty = diff) }
    }

    fun onSquareTapped(idx: Int) {
        val cur = _ui.value
        if (cur.state.isTerminal() || cur.isBotThinking || cur.pendingPromoMoves.isNotEmpty()) return
        if (cur.mode == OfflineMode.COMPUTER && cur.state.turn != cur.humanSeat) return

        when (cur.game) {
            ArenaGameId.GRID -> {
                val act = cur.legalActions.firstOrNull { it.to == idx } ?: return
                commitAction(act)
            }
            ArenaGameId.CHESS, ArenaGameId.CHECKERS -> {
                val matchingTargets = cur.legalActions.filter { it.from == cur.selectedSquare && it.to == idx }
                if (matchingTargets.isNotEmpty()) {
                    if (cur.game == ArenaGameId.CHESS && matchingTargets.size > 1 && matchingTargets.any { it.promote != null }) {
                        // Show inline Queen/Rook/Bishop/Knight promotion picker!
                        _ui.update { it.copy(pendingPromoMoves = matchingTargets) }
                    } else {
                        commitAction(matchingTargets.first())
                    }
                    return
                }
                val canSelect = cur.legalActions.any { it.from == idx }
                _ui.update { it.copy(selectedSquare = if (canSelect) idx else -1, pendingPromoMoves = emptyList()) }
            }
            else -> Unit
        }
    }

    fun choosePromotion(action: ArenaAction) {
        _ui.update { it.copy(pendingPromoMoves = emptyList()) }
        commitAction(action)
    }

    fun cancelPromotion() {
        _ui.update { it.copy(pendingPromoMoves = emptyList()) }
    }

    fun onDirectAction(action: ArenaAction) {
        val cur = _ui.value
        if (cur.state.isTerminal() || cur.isBotThinking) return
        if (cur.mode == OfflineMode.COMPUTER && cur.state.turn != cur.humanSeat) return
        commitAction(action)
    }

    fun onRollDie() {
        val cur = _ui.value
        if (cur.state.isTerminal() || cur.isBotThinking) return
        if (cur.mode == OfflineMode.COMPUTER && cur.state.turn != cur.humanSeat) return
        val rollAct = cur.legalActions.firstOrNull { it.roll == true } ?: return
        val die = secureRandom.nextInt(6) + 1
        commitAction(rollAct, die = die)
    }

    fun rematchSwapSeats() {
        val cur = _ui.value
        cancelBot()
        generation++
        val nextHuman = if (cur.mode == OfflineMode.COMPUTER) cur.humanSeat else 1 - cur.humanSeat
        val fresh = ArenaRules.create(cur.game.id)
        _ui.value = cur.copy(
            state = fresh,
            legalActions = ArenaRules.actions(fresh),
            humanSeat = nextHuman,
            selectedSquare = -1,
            pendingPromoMoves = emptyList(),
            isBotThinking = false,
            matchSaved = false,
            matchKey = UUID.randomUUID().toString(),
            statusNote = "Rematch started — seats swapped.",
        )
        persistCurrent()
        maybeScheduleBot()
    }

    fun restartSameGame() {
        val cur = _ui.value
        startFresh(cur.game, cur.mode, cur.difficulty, cur.humanSeat)
    }

    fun resign() {
        val cur = _ui.value
        if (cur.state.isTerminal()) return
        cancelBot()
        generation++
        val winner = 1 - (if (cur.mode == OfflineMode.COMPUTER) cur.humanSeat else cur.state.turn)
        val ended = cur.state.copy(result = winner, reason = "Resignation")
        _ui.update {
            it.copy(
                state = ended,
                legalActions = emptyList(),
                selectedSquare = -1,
                pendingPromoMoves = emptyList(),
                isBotThinking = false,
                statusNote = null,
            )
        }
        recordFinished(ended)
    }

    private fun commitAction(requested: ArenaAction, die: Int? = null) {
        val cur = _ui.value
        val next = runCatching { ArenaRules.apply(cur.state, requested, die) }.getOrNull() ?: return
        val nextLegal = ArenaRules.actions(next)
        val autoSelectChain = if (cur.game == ArenaGameId.CHECKERS && next.chain >= 0) next.chain else -1

        _ui.update {
            it.copy(
                state = next,
                legalActions = nextLegal,
                selectedSquare = autoSelectChain,
                pendingPromoMoves = emptyList(),
                statusNote = next.last?.skip,
            )
        }
        viewModelScope.launch {
            val s = settings.value
            if (next.isTerminal()) audio.playWin(s.soundEnabled, s.hapticsEnabled)
            else audio.playPlace(cur.state.turn == 0, s.soundEnabled, s.hapticsEnabled)
        }
        if (next.isTerminal()) {
            recordFinished(next)
        } else {
            persistCurrent()
            maybeScheduleBot()
        }
    }

    private fun maybeScheduleBot() {
        val cur = _ui.value
        if (cur.mode != OfflineMode.COMPUTER || cur.state.isTerminal() || cur.state.turn == cur.humanSeat) return
        val capturedGen = generation
        val capturedPly = cur.state.ply
        val capturedState = cur.state
        val capturedDiff = cur.difficulty
        val capturedGame = cur.game

        botCancelFlag.set(true)
        val localCancel = AtomicBoolean(false)
        botCancelFlag = localCancel
        botJob?.cancel()

        _ui.update { it.copy(isBotThinking = true) }
        botJob = viewModelScope.launch {
            // Brief natural beat so player sees their own piece land before bot replies
            delay(if (capturedGame.isDiceGame) 380L else 220L)
            if (localCancel.get() || capturedGen != generation) return@launch

            val legal = ArenaRules.actions(capturedState)
            val rollNeeded = legal.firstOrNull { it.roll == true }
            val chosenAction: ArenaAction?
            val dieValue: Int?
            if (rollNeeded != null) {
                chosenAction = rollNeeded
                dieValue = secureRandom.nextInt(6) + 1
            } else {
                dieValue = null
                chosenAction = withContext(computeDispatcher) {
                    ArenaRules.bot(capturedState, capturedDiff) { localCancel.get() || capturedGen != generation }
                }
            }
            if (localCancel.get() || capturedGen != generation || _ui.value.state.ply != capturedPly || _ui.value.state.isTerminal()) {
                return@launch
            }
            _ui.update { it.copy(isBotThinking = false) }
            if (chosenAction != null) commitAction(chosenAction, dieValue)
        }
    }

    private fun persistCurrent() {
        val cur = _ui.value
        if (cur.state.isTerminal()) return
        val encoded = json.encodeToString(cur.state)
        viewModelScope.launch(ioDispatcher) {
            database.savedOfflineGameDao().save(
                SavedOfflineGameEntity(
                    slotKey = slotKey(cur.game),
                    gameId = cur.game.id,
                    rulesVersion = cur.game.rulesVersion,
                    mode = cur.mode.name,
                    aiDifficulty = cur.difficulty.name,
                    humanMark = cur.humanSeat.toString(),
                    stateJson = encoded,
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun recordFinished(finalState: ArenaState) {
        val cur = _ui.value
        if (cur.matchSaved) return
        val win0 = if (finalState.result == 0) 1 else 0
        val win1 = if (finalState.result == 1) 1 else 0
        _ui.update {
            it.copy(
                matchSaved = true,
                seat0Wins = it.seat0Wins + win0,
                seat1Wins = it.seat1Wins + win1,
            )
        }
        val modeLabel = if (cur.mode == OfflineMode.COMPUTER) "COMPUTER_${cur.difficulty.name}" else "PASS_AND_PLAY"
        val oppName = if (cur.mode == OfflineMode.COMPUTER) "Computer (${cur.difficulty.label})" else "Friend (Shared)"
        val resLabel = when (finalState.result) {
            2 -> "DRAW"
            cur.humanSeat -> "WIN"
            else -> "LOSS"
        }
        val now = System.currentTimeMillis()
        viewModelScope.launch(ioDispatcher) {
            database.savedOfflineGameDao().delete(slotKey(cur.game))
            database.matchHistoryDao().insert(
                MatchHistoryEntity(
                    matchKey = cur.matchKey,
                    gameId = cur.game.id,
                    mode = modeLabel,
                    opponentName = oppName,
                    result = resLabel,
                    endReason = finalState.reason,
                    movesCount = finalState.ply,
                    playedAtMs = now,
                )
            )
            database.localAchievementDao().unlockIfLocked("first_game", now)
            if (cur.mode == OfflineMode.COMPUTER && resLabel == "WIN") {
                database.localAchievementDao().unlockIfLocked("beat_ai", now)
            }
            if (database.matchHistoryDao().countWins() >= 5) {
                database.localAchievementDao().unlockIfLocked("five_wins", now)
            }
        }
    }

    private fun cancelBot() {
        botCancelFlag.set(true)
        botJob?.cancel()
        botJob = null
    }

    override fun onCleared() {
        cancelBot()
        super.onCleared()
    }

    class Factory(
        private val database: DuelArenaDatabase,
        private val prefs: PreferencesStore,
        private val audio: SoundHapticsController,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ArenaGameViewModel(database, prefs, audio) as T
        }
    }
}
