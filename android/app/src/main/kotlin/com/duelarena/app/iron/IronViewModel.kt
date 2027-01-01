package com.duelarena.app.iron

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.duelarena.core.IronEngine
import com.duelarena.core.IronMatchState
import com.duelarena.core.IronMode
import com.duelarena.core.IronPhase
import com.duelarena.core.IronRobotSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class IronScreenPhase {
    INTRO,
    MENU,
    FIGHT,
}

data class IronFighterSummary(
    val spec: IronRobotSpec,
    val hp: Int,
    val maxHp: Int,
    val damageDealt: Int,
    val maxCombo: Int,
)

data class IronUiState(
    val screen: IronScreenPhase = IronScreenPhase.INTRO,
    val leftId: Int = 0,
    val rightId: Int = 1,
    val mode: IronMode = IronMode.CPU,
    val level: Int = 1,
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val reducedMotion: Boolean = false,
    val assetsReady: Boolean = false,
    val paused: Boolean = false,
    val showHelp: Boolean = false,
    val matchPhase: IronPhase = IronPhase.INTRO,
    val scoreLeft: Int = 0,
    val scoreRight: Int = 0,
    val round: Int = 1,
    val winner: Int = -1,
    val champ: Int = -1,
    val reason: String = "",
    val matchGeneration: Int = 0,
    val leftSummary: IronFighterSummary? = null,
    val rightSummary: IronFighterSummary? = null,
)

/**
 * Pure selection-pair swap rule: moving a player onto the slot occupied by the opposing
 * robot swaps both slots smoothly so each fighter remains distinct unless user explicitly wants unique pairs.
 */
object IronSelectionHelper {
    fun cycleFighter(
        currentSeat: Int,
        otherSeat: Int,
        delta: Int,
        rosterSize: Int = IronEngine.roster.size,
    ): Pair<Int, Int> {
        val nextSelf = ((currentSeat + delta) % rosterSize + rosterSize) % rosterSize
        return if (nextSelf == otherSeat) {
            nextSelf to currentSeat
        } else {
            nextSelf to otherSeat
        }
    }
}

class IronViewModel(
    private val storage: IronStorage,
    appContext: Context,
) : ViewModel() {

    val foley = IronFoleyEngine(appContext)
    val controls = IronControlState()

    private val _uiState = MutableStateFlow(IronUiState())
    val uiState: StateFlow<IronUiState> = _uiState.asStateFlow()

    @Volatile var matchState: IronMatchState? = null
        private set

    @Volatile var attachedRenderer: IronArenaRenderer? = null

    private var seedCounter = 71L
    private var settingsLoaded = false
    private var foleyLoaded = false

    init {
        viewModelScope.launch {
            val saved = storage.settingsFlow.first()
            settingsLoaded = true
            _uiState.update { cur ->
                val readiness = foleyLoaded && settingsLoaded
                cur.copy(
                    leftId = saved.leftId,
                    rightId = saved.rightId,
                    mode = saved.mode,
                    level = saved.level,
                    sound = saved.sound,
                    haptics = saved.haptics,
                    reducedMotion = saved.reducedMotion,
                    assetsReady = readiness,
                    screen = if (cur.screen == IronScreenPhase.INTRO && readiness && saved.reducedMotion) {
                        IronScreenPhase.MENU
                    } else {
                        cur.screen
                    },
                )
            }
        }

        foley.prepareAsync {
            foleyLoaded = true
            val ready = settingsLoaded && foleyLoaded
            _uiState.update { cur ->
                cur.copy(
                    assetsReady = ready,
                    screen = if (cur.screen == IronScreenPhase.INTRO && ready && cur.reducedMotion) {
                        IronScreenPhase.MENU
                    } else {
                        cur.screen
                    },
                )
            }
        }
    }

    fun completeIntro() {
        _uiState.update { cur ->
            if (cur.screen == IronScreenPhase.INTRO && cur.assetsReady) {
                cur.copy(screen = IronScreenPhase.MENU)
            } else {
                cur
            }
        }
    }

    fun cycleLeft(delta: Int) {
        val cur = _uiState.value
        val (nextL, nextR) = IronSelectionHelper.cycleFighter(cur.leftId, cur.rightId, delta)
        persistSettings { it.copy(leftId = nextL, rightId = nextR) }
    }

    fun cycleRight(delta: Int) {
        val cur = _uiState.value
        val (nextR, nextL) = IronSelectionHelper.cycleFighter(cur.rightId, cur.leftId, delta)
        persistSettings { it.copy(leftId = nextL, rightId = nextR) }
    }

    fun setMode(mode: IronMode) {
        persistSettings { it.copy(mode = mode) }
    }

    fun setLevel(level: Int) {
        persistSettings { it.copy(level = level.coerceIn(0, 2)) }
    }

    fun toggleSound() {
        val nextSound = !_uiState.value.sound
        if (!nextSound) foley.stopAll()
        persistSettings { it.copy(sound = nextSound) }
    }

    fun toggleHaptics() {
        persistSettings { it.copy(haptics = !it.haptics) }
    }

    fun toggleReducedMotion() {
        persistSettings { it.copy(reducedMotion = !it.reducedMotion) }
    }

    fun setShowHelp(show: Boolean) {
        _uiState.update { it.copy(showHelp = show) }
    }

    fun startMatch() {
        val cur = _uiState.value
        controls.clearAll()
        attachedRenderer?.clearFx()
        foley.stopAll()
        seedCounter = (seedCounter * 1103515245L + 12345L) and 0x7FFFFFFFL
        if (seedCounter == 0L) seedCounter = 71L
        val m = IronEngine.create(
            ids = listOf(cur.leftId, cur.rightId),
            mode = cur.mode,
            level = cur.level,
            seed = seedCounter,
            enhancedAi = true,
        )
        matchState = m
        _uiState.update {
            it.copy(
                screen = IronScreenPhase.FIGHT,
                paused = false,
                showHelp = false,
                matchPhase = m.phase,
                scoreLeft = m.score[0],
                scoreRight = m.score[1],
                round = m.round,
                winner = m.winner,
                champ = m.champ,
                reason = m.reason,
                matchGeneration = it.matchGeneration + 1,
                leftSummary = null,
                rightSummary = null,
            )
        }
    }

    fun restartMatch() {
        startMatch()
    }

    fun pauseMatch() {
        controls.clearAll()
        foley.stopAll()
        val cur = _uiState.value
        if (cur.screen == IronScreenPhase.FIGHT && cur.matchPhase != IronPhase.DONE && !cur.paused) {
            _uiState.update { it.copy(paused = true) }
        }
    }

    fun resumeMatch() {
        controls.clearAll()
        _uiState.update { it.copy(paused = false, showHelp = false) }
    }

    fun togglePauseFromStage() {
        val cur = _uiState.value
        if (cur.screen != IronScreenPhase.FIGHT || cur.matchPhase == IronPhase.DONE) return
        if (cur.paused) resumeMatch() else pauseMatch()
    }

    fun returnToMenu() {
        controls.clearAll()
        foley.stopAll()
        attachedRenderer?.clearFx()
        matchState = null
        _uiState.update {
            it.copy(
                screen = IronScreenPhase.MENU,
                paused = false,
                showHelp = false,
            )
        }
    }

    fun onHostPaused() {
        controls.clearAll()
        foley.stopAll()
        val cur = _uiState.value
        if (cur.screen == IronScreenPhase.FIGHT && cur.matchPhase != IronPhase.DONE && !cur.paused) {
            _uiState.update { it.copy(paused = true) }
        }
    }

    /**
     * Advances simulation strictly by one fixed 60 Hz tick from [IronStageView.doFrame].
     * Pushes FX & sound immediately without triggering per-frame Compose recomposition;
     * updates Compose [StateFlow] only on discrete match phase or score changes.
     */
    fun stepSimulationTick() {
        val m = matchState ?: return
        val s = _uiState.value
        if (s.screen != IronScreenPhase.FIGHT || s.paused) return

        val (p1, p2) = controls.pollTickInputs(m.mode == IronMode.VERSUS)
        val prevPhase = m.phase
        val prevRound = m.round
        val prevL = m.score[0]
        val prevR = m.score[1]

        IronEngine.step(m, p1, p2)

        if (m.events.isNotEmpty()) {
            attachedRenderer?.pushEvents(m.events, s.reducedMotion)
            for (ev in m.events) {
                foley.emitForEvent(ev, soundEnabled = s.sound, hapticsEnabled = s.haptics)
            }
        }

        if (m.phase != prevPhase || m.round != prevRound || m.score[0] != prevL || m.score[1] != prevR) {
            val lState = m.p.getOrNull(0)
            val rState = m.p.getOrNull(1)
            _uiState.update { cur ->
                cur.copy(
                    matchPhase = m.phase,
                    round = m.round,
                    scoreLeft = m.score[0],
                    scoreRight = m.score[1],
                    winner = m.winner,
                    champ = m.champ,
                    reason = m.reason,
                    leftSummary = if (m.phase == IronPhase.DONE && lState != null) {
                        val sp = IronEngine.roster[lState.id]
                        IronFighterSummary(sp, lState.hp, sp.hp, lState.damage, lState.high)
                    } else null,
                    rightSummary = if (m.phase == IronPhase.DONE && rState != null) {
                        val sp = IronEngine.roster[rState.id]
                        IronFighterSummary(sp, rState.hp, sp.hp, rState.damage, rState.high)
                    } else null,
                )
            }
        }
    }

    private fun persistSettings(transform: (IronSettings) -> IronSettings) {
        _uiState.update { cur ->
            val currentSettings = IronSettings(
                leftId = cur.leftId,
                rightId = cur.rightId,
                mode = cur.mode,
                level = cur.level,
                sound = cur.sound,
                haptics = cur.haptics,
                reducedMotion = cur.reducedMotion,
            )
            val next = transform(currentSettings)
            val cl = next.leftId.coerceIn(0, 2)
            val cr = next.rightId.coerceIn(0, 2).let { if (it == cl) (cl + 1) % 3 else it }
            cur.copy(
                leftId = cl,
                rightId = cr,
                mode = next.mode,
                level = next.level,
                sound = next.sound,
                haptics = next.haptics,
                reducedMotion = next.reducedMotion,
            )
        }
        viewModelScope.launch {
            storage.update(transform)
        }
    }

    override fun onCleared() {
        controls.clearAll()
        foley.stopAll()
        foley.release()
        super.onCleared()
    }

    companion object {
        fun factory(storage: IronStorage, appContext: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return IronViewModel(storage, appContext.applicationContext) as T
                }
            }
    }
}
