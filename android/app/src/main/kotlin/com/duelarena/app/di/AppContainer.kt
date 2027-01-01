package com.duelarena.app.di

import android.content.Context
import androidx.room.Room
import com.duelarena.app.BuildConfig
import com.duelarena.app.data.audio.SoundHapticsController
import com.duelarena.app.data.lan.LocalFriendSessionManager
import com.duelarena.app.data.local.DuelArenaDatabase
import com.duelarena.app.data.local.KeystoreTokenVault
import com.duelarena.app.data.local.LocalAchievementEntity
import com.duelarena.app.data.local.PreferencesStore
import com.duelarena.app.data.remote.OnlineApiClient
import com.duelarena.app.ember.EmberStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: DuelArenaDatabase = Room.databaseBuilder(
        context.applicationContext,
        DuelArenaDatabase::class.java,
        "duelarena.db",
    )
        .addMigrations(DuelArenaDatabase.MIGRATION_1_2)
        .build()

    val tokenVault = KeystoreTokenVault()
    val prefs = PreferencesStore(context.applicationContext, tokenVault)
    val emberStorage = EmberStorage(context.applicationContext)
    val ironStorage = com.duelarena.app.iron.IronStorage(context.applicationContext)
    val audio = SoundHapticsController(context.applicationContext)
    val lanManager = LocalFriendSessionManager(appScope)
    val onlineApi = OnlineApiClient(BuildConfig.ONLINE_SERVER_URL)

    init {
        appScope.launch {
            database.localAchievementDao().seedAll(
                listOf(
                    LocalAchievementEntity("first_game", "First Match", "Finish your first Grid Duel match.", null),
                    LocalAchievementEntity("beat_ai", "Bot Challenger", "Defeat the computer in offline play.", null),
                    LocalAchievementEntity("beat_hard", "Grand Tactician", "Beat the Hard or Expert computer.", null),
                    LocalAchievementEntity("five_wins", "Rising Duelist", "Record 5 victories locally.", null),
                    LocalAchievementEntity("tutorial_done", "Arena Ready", "Complete the interactive Grid Duel tutorial.", null),
                )
            )
        }
    }
}
