package com.duelarena.app.iron

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duelarena.core.IronMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ironDataStore by preferencesDataStore(name = "iron_circuit_prefs")

data class IronSettings(
    val leftId: Int = 0,
    val rightId: Int = 1,
    val mode: IronMode = IronMode.CPU,
    val level: Int = 1,
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val reducedMotion: Boolean = false,
)

/**
 * Offline DataStore persistence for Iron Circuit fighter choices, difficulty, audio & haptics.
 */
class IronStorage(private val context: Context) {
    private object Keys {
        val LEFT_ID = intPreferencesKey("iron_left_id")
        val RIGHT_ID = intPreferencesKey("iron_right_id")
        val MODE = stringPreferencesKey("iron_mode")
        val LEVEL = intPreferencesKey("iron_level")
        val SOUND = booleanPreferencesKey("iron_sound")
        val HAPTICS = booleanPreferencesKey("iron_haptics")
        val REDUCED = booleanPreferencesKey("iron_reduced")
    }

    val settingsFlow: Flow<IronSettings> = context.ironDataStore.data.map { p ->
        val rawLeft = (p[Keys.LEFT_ID] ?: 0).coerceIn(0, 2)
        val rawRight = (p[Keys.RIGHT_ID] ?: 1).coerceIn(0, 2)
        val safeRight = if (rawRight == rawLeft) (rawLeft + 1) % 3 else rawRight
        val mode = IronMode.entries.firstOrNull { it.name == p[Keys.MODE] } ?: IronMode.CPU
        IronSettings(
            leftId = rawLeft,
            rightId = safeRight,
            mode = mode,
            level = (p[Keys.LEVEL] ?: 1).coerceIn(0, 2),
            sound = p[Keys.SOUND] ?: true,
            haptics = p[Keys.HAPTICS] ?: true,
            reducedMotion = p[Keys.REDUCED] ?: false,
        )
    }

    suspend fun update(transform: (IronSettings) -> IronSettings) {
        context.ironDataStore.edit { p ->
            val rawLeft = (p[Keys.LEFT_ID] ?: 0).coerceIn(0, 2)
            val rawRight = (p[Keys.RIGHT_ID] ?: 1).coerceIn(0, 2)
            val cur = IronSettings(
                leftId = rawLeft,
                rightId = if (rawRight == rawLeft) (rawLeft + 1) % 3 else rawRight,
                mode = IronMode.entries.firstOrNull { it.name == p[Keys.MODE] } ?: IronMode.CPU,
                level = (p[Keys.LEVEL] ?: 1).coerceIn(0, 2),
                sound = p[Keys.SOUND] ?: true,
                haptics = p[Keys.HAPTICS] ?: true,
                reducedMotion = p[Keys.REDUCED] ?: false,
            )
            val next = transform(cur)
            val clampedL = next.leftId.coerceIn(0, 2)
            val clampedR = next.rightId.coerceIn(0, 2).let { if (it == clampedL) (clampedL + 1) % 3 else it }
            p[Keys.LEFT_ID] = clampedL
            p[Keys.RIGHT_ID] = clampedR
            p[Keys.MODE] = next.mode.name
            p[Keys.LEVEL] = next.level.coerceIn(0, 2)
            p[Keys.SOUND] = next.sound
            p[Keys.HAPTICS] = next.haptics
            p[Keys.REDUCED] = next.reducedMotion
        }
    }
}
