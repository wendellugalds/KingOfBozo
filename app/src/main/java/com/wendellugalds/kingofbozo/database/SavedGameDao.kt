package com.wendellugalds.kingofbozo.database

import androidx.room.*
import com.wendellugalds.kingofbozo.model.SavedGame
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedGameDao {
    @Query("SELECT * FROM saved_games ORDER BY date DESC")
    fun getAllSavedGames(): Flow<List<SavedGame>>

    @Query("SELECT * FROM saved_games")
    suspend fun getAllSavedGamesList(): List<SavedGame>

    @Query("SELECT COUNT(*) FROM saved_games")
    suspend fun getSavedGamesCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(savedGame: SavedGame): Long

    @Delete
    suspend fun delete(savedGame: SavedGame)

    @Query("DELETE FROM saved_games")
    suspend fun deleteAll()

    @Update
    suspend fun update(savedGame: SavedGame)
}
