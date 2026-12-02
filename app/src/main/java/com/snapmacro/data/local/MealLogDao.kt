package com.snapmacro.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MealLogDao {

    @Query("SELECT * FROM meal_logs WHERE dateIso = :dateIso ORDER BY createdAtEpochMs DESC")
    fun observeMealsForDate(dateIso: String): Flow<List<MealLogEntity>>

    @Query("SELECT * FROM meal_logs WHERE status IN ('QUEUED', 'FAILED') ORDER BY createdAtEpochMs ASC")
    fun observePendingMeals(): Flow<List<MealLogEntity>>

    @Query("SELECT * FROM meal_logs WHERE status IN ('QUEUED', 'FAILED') ORDER BY createdAtEpochMs ASC")
    suspend fun getPendingMeals(): List<MealLogEntity>

    @Query("SELECT * FROM meal_logs WHERE dateIso = :dateIso ORDER BY createdAtEpochMs DESC")
    suspend fun getMealsForDateOnce(dateIso: String): List<MealLogEntity>

    @Query("SELECT * FROM meal_logs WHERE dateIso BETWEEN :startDateIso AND :endDateIso ORDER BY dateIso ASC, createdAtEpochMs DESC")
    fun observeMealsInDateRange(startDateIso: String, endDateIso: String): Flow<List<MealLogEntity>>

    @Query("SELECT * FROM meal_logs WHERE dateIso BETWEEN :startDateIso AND :endDateIso ORDER BY dateIso ASC, createdAtEpochMs DESC")
    suspend fun getMealsInDateRangeOnce(startDateIso: String, endDateIso: String): List<MealLogEntity>

    @Query("SELECT * FROM meal_logs ORDER BY createdAtEpochMs DESC LIMIT :limit")
    fun observeRecentMeals(limit: Int = 60): Flow<List<MealLogEntity>>

    @Query("SELECT * FROM meal_logs WHERE id = :id")
    suspend fun getById(id: Long): MealLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(meal: MealLogEntity): Long

    @Update
    suspend fun update(meal: MealLogEntity)

    @Query("DELETE FROM meal_logs WHERE id = :id")
    suspend fun deleteById(id: Long)
}
