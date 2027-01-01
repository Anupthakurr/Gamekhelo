package com.duelarena.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duelarena.core.AiDifficulty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "duelarena_prefs")

data class UserSettings(
    val displayName: String = "Player",
    val avatarId: String = "ring",
    val avatarData: String = "",
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val tutorialDone: Boolean = false,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val boardStyle: String = "navy",
    val orientationMode: String = "AUTO",
    val debugServerOverride: String = "",
)

data class StoredOnlineSession(
    val userId: String,
    val displayName: String,
    val token: String,
)

class PreferencesStore(
    private val context: Context,
    private val tokenVault: KeystoreTokenVault,
) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_ID = stringPreferencesKey("avatar_id")
        val AVATAR_DATA = stringPreferencesKey("avatar_data")
        val SOUND = booleanPreferencesKey("sound_enabled")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val TUTORIAL_DONE = booleanPreferencesKey("tutorial_done")
        val AI_DIFFICULTY = stringPreferencesKey("ai_difficulty")
        val BOARD_STYLE = stringPreferencesKey("board_style")
        val ORIENTATION_MODE = stringPreferencesKey("orientation_mode")
        val DEBUG_SERVER_OVERRIDE = stringPreferencesKey("debug_server_override")
        val SESSION_USER_ID = stringPreferencesKey("online_user_id")
        val SESSION_NAME = stringPreferencesKey("online_user_name")
        val SESSION_TOKEN_ENC = stringPreferencesKey("online_token_enc")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            displayName = prefs[Keys.DISPLAY_NAME] ?: "Player",
            avatarId = prefs[Keys.AVATAR_ID] ?: "ring",
            avatarData = prefs[Keys.AVATAR_DATA] ?: "",
            soundEnabled = prefs[Keys.SOUND] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            tutorialDone = prefs[Keys.TUTORIAL_DONE] ?: false,
            aiDifficulty = runCatching {
                AiDifficulty.valueOf(prefs[Keys.AI_DIFFICULTY] ?: AiDifficulty.MEDIUM.name)
            }.getOrDefault(AiDifficulty.MEDIUM),
            boardStyle = prefs[Keys.BOARD_STYLE] ?: "navy",
            orientationMode = prefs[Keys.ORIENTATION_MODE] ?: "AUTO",
            debugServerOverride = prefs[Keys.DEBUG_SERVER_OVERRIDE] ?: "",
        )
    }

    suspend fun setDisplayName(name: String) {
        val cleaned = name.trim().take(18).ifEmpty { "Player" }
        context.dataStore.edit { it[Keys.DISPLAY_NAME] = cleaned }
    }

    suspend fun setAvatarId(avatarId: String) {
        context.dataStore.edit { it[Keys.AVATAR_ID] = avatarId.ifBlank { "ring" } }
    }

    suspend fun setAvatarData(avatarData: String) {
        context.dataStore.edit { it[Keys.AVATAR_DATA] = avatarData.take(18_000) }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setTutorialDone(done: Boolean) {
        context.dataStore.edit { it[Keys.TUTORIAL_DONE] = done }
    }

    suspend fun setAiDifficulty(difficulty: AiDifficulty) {
        context.dataStore.edit { it[Keys.AI_DIFFICULTY] = difficulty.name }
    }

    suspend fun setBoardStyle(style: String) {
        context.dataStore.edit { it[Keys.BOARD_STYLE] = style }
    }

    suspend fun setOrientationMode(mode: String) {
        val cleaned = when (mode.uppercase()) {
            "LANDSCAPE", "PORTRAIT", "AUTO" -> mode.uppercase()
            else -> "AUTO"
        }
        context.dataStore.edit { it[Keys.ORIENTATION_MODE] = cleaned }
    }

    suspend fun setDebugServerOverride(url: String) {
        context.dataStore.edit { it[Keys.DEBUG_SERVER_OVERRIDE] = url.trim().trimEnd('/') }
    }

    suspend fun saveOnlineSession(userId: String, displayName: String, rawToken: String) {
        val encrypted = tokenVault.encrypt(rawToken)
        context.dataStore.edit { prefs ->
            prefs[Keys.SESSION_USER_ID] = userId
            prefs[Keys.SESSION_NAME] = displayName
            prefs[Keys.SESSION_TOKEN_ENC] = encrypted
        }
    }

    suspend fun loadOnlineSession(): StoredOnlineSession? {
        val prefs = context.dataStore.data.first()
        val userId = prefs[Keys.SESSION_USER_ID] ?: return null
        val name = prefs[Keys.SESSION_NAME] ?: "Player"
        val enc = prefs[Keys.SESSION_TOKEN_ENC] ?: return null
        val raw = tokenVault.decrypt(enc) ?: return null
        return StoredOnlineSession(userId = userId, displayName = name, token = raw)
    }

    suspend fun clearOnlineSession(deleteKey: Boolean = false) {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SESSION_USER_ID)
            prefs.remove(Keys.SESSION_NAME)
            prefs.remove(Keys.SESSION_TOKEN_ENC)
        }
        if (deleteKey) tokenVault.deleteKey()
    }
}
