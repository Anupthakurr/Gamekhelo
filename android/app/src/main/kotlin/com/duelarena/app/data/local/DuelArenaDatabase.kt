package com.duelarena.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "match_history")
data class MatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val matchKey: String,
    val gameId: String = "grid",
    val mode: String,
    val opponentName: String,
    val result: String, // WIN, LOSS, DRAW, VOID
    val endReason: String,
    val movesCount: Int,
    val ratingDelta: Int = 0,
    val coinsEarned: Int = 0,
    val playedAtMs: Long,
)

@Entity(tableName = "local_achievements")
data class LocalAchievementEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val unlockedAtMs: Long?,
)

/**
 * One persistent offline save slot per gameId ("game_grid", "game_chess", ...).
 * Stores gameId + rulesVersion explicitly; legacy Grid Duel saves migrate cleanly to ("game_grid", v1).
 */
@Entity(tableName = "saved_offline_games")
data class SavedOfflineGameEntity(
    @PrimaryKey val slotKey: String,
    val gameId: String = "grid",
    val rulesVersion: Int = 1,
    val mode: String,
    val aiDifficulty: String,
    val humanMark: String,
    val stateJson: String,
    val updatedAtMs: Long,
)

@Dao
interface MatchHistoryDao {
    @Query("SELECT * FROM match_history ORDER BY playedAtMs DESC LIMIT 60")
    fun observeRecent(): Flow<List<MatchHistoryEntity>>

    @Query("SELECT * FROM match_history WHERE gameId = :gameId ORDER BY playedAtMs DESC LIMIT 40")
    fun observeByGame(gameId: String): Flow<List<MatchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: MatchHistoryEntity)

    @Query("SELECT COUNT(*) FROM match_history WHERE result = 'WIN'")
    suspend fun countWins(): Int

    @Query("DELETE FROM match_history")
    suspend fun clearAll()
}

@Dao
interface LocalAchievementDao {
    @Query("SELECT * FROM local_achievements ORDER BY id ASC")
    fun observeAll(): Flow<List<LocalAchievementEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun seedAll(items: List<LocalAchievementEntity>)

    @Query("UPDATE local_achievements SET unlockedAtMs = :nowMs WHERE id = :id AND unlockedAtMs IS NULL")
    suspend fun unlockIfLocked(id: String, nowMs: Long)
}

@Dao
interface SavedOfflineGameDao {
    @Query("SELECT * FROM saved_offline_games WHERE slotKey = :slotKey LIMIT 1")
    suspend fun get(slotKey: String): SavedOfflineGameEntity?

    @Query("SELECT * FROM saved_offline_games")
    fun observeAll(): Flow<List<SavedOfflineGameEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entity: SavedOfflineGameEntity)

    @Query("DELETE FROM saved_offline_games WHERE slotKey = :slotKey")
    suspend fun delete(slotKey: String)
}

@Database(
    entities = [MatchHistoryEntity::class, LocalAchievementEntity::class, SavedOfflineGameEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class DuelArenaDatabase : RoomDatabase() {
    abstract fun matchHistoryDao(): MatchHistoryDao
    abstract fun localAchievementDao(): LocalAchievementDao
    abstract fun savedOfflineGameDao(): SavedOfflineGameDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE match_history ADD COLUMN gameId TEXT NOT NULL DEFAULT 'grid'")
                db.execSQL("ALTER TABLE saved_offline_games ADD COLUMN gameId TEXT NOT NULL DEFAULT 'grid'")
                db.execSQL("ALTER TABLE saved_offline_games ADD COLUMN rulesVersion INTEGER NOT NULL DEFAULT 1")
                // Migrate legacy Grid Duel save slot safely if recognized; never guess unknown schemas.
                db.execSQL("UPDATE saved_offline_games SET slotKey = 'game_grid', gameId = 'grid', rulesVersion = 1 WHERE slotKey = 'active_offline' AND stateJson LIKE '%\"boardSize\"%'")
            }
        }
    }
}
