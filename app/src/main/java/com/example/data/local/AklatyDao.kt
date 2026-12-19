package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DailyLogEntry
import com.example.data.model.DailyWaterEntry
import com.example.data.model.FoodItem
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodDao {
    @Query("SELECT * FROM foods ORDER BY isFavorite DESC, usageCount DESC, id ASC")
    fun observeAllFoods(): Flow<List<FoodItem>>

    @Query("SELECT * FROM foods ORDER BY id ASC")
    suspend fun getAllFoodsSnapshot(): List<FoodItem>

    @Query("SELECT COUNT(*) FROM foods")
    suspend fun countFoods(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFood(food: FoodItem): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(foods: List<FoodItem>)

    @Update
    suspend fun updateFood(food: FoodItem)

    @Query("UPDATE foods SET usageCount = usageCount + 1 WHERE id = :id")
    suspend fun incrementUsage(id: Long)

    @Query("DELETE FROM foods WHERE id = :id")
    suspend fun deleteFoodById(id: Long)

    @Query("DELETE FROM foods")
    suspend fun deleteAllFoods()
}

@Dao
interface DailyLogDao {
    @Query("SELECT * FROM daily_logs WHERE date = :date ORDER BY timestamp DESC")
    fun observeLogsForDate(date: String): Flow<List<DailyLogEntry>>

    @Query("SELECT DISTINCT date FROM daily_logs ORDER BY date DESC")
    fun observeLoggedDates(): Flow<List<String>>

    @Query("SELECT * FROM daily_logs ORDER BY date DESC, timestamp DESC")
    suspend fun getAllLogsSnapshot(): List<DailyLogEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(entry: DailyLogEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<DailyLogEntry>)

    @Query("DELETE FROM daily_logs WHERE id = :id")
    suspend fun deleteLogById(id: Long)

    @Query("DELETE FROM daily_logs WHERE date = :date")
    suspend fun deleteLogsForDate(date: String)

    @Query("DELETE FROM daily_logs")
    suspend fun deleteAllLogs()
}

@Dao
interface WaterDao {
    @Query("SELECT * FROM daily_water WHERE date = :date LIMIT 1")
    fun observeWaterForDate(date: String): Flow<DailyWaterEntry?>

    @Query("SELECT * FROM daily_water ORDER BY date DESC")
    suspend fun getAllWaterSnapshot(): List<DailyWaterEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWater(entry: DailyWaterEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<DailyWaterEntry>)

    @Query("DELETE FROM daily_water")
    suspend fun deleteAllWater()

    // BUG-08: atomic increment so rapid taps never read a stale cup count.
    @Query("INSERT OR IGNORE INTO daily_water (date, cups) VALUES (:date, 0)")
    suspend fun ensureWaterRow(date: String)

    @Query("UPDATE daily_water SET cups = MIN(:maxCups, MAX(0, cups + :delta)) WHERE date = :date")
    suspend fun addWaterCups(date: String, delta: Int, maxCups: Int)
}
