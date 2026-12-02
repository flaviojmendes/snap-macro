package com.snapmacro.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import com.snapmacro.domain.model.MealSlot
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "favorite_meals",
    indices = [
        Index(value = ["mealName"]),
        Index(value = ["lastUsedAtEpochMs"]),
    ],
)
data class FavoriteMealEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val mealName: String,
    val mealSlot: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val notes: String = "",
    val useCount: Int = 1,
    val lastUsedAtEpochMs: Long = System.currentTimeMillis(),
) {
    val resolvedSlot: MealSlot
        get() = MealSlot.fromApiName(mealSlot)
}

@Dao
interface FavoriteMealDao {

    @Query("SELECT * FROM favorite_meals ORDER BY useCount DESC, lastUsedAtEpochMs DESC")
    fun observeAll(): Flow<List<FavoriteMealEntity>>

    @Query("SELECT * FROM favorite_meals ORDER BY useCount DESC, lastUsedAtEpochMs DESC")
    suspend fun getAllOnce(): List<FavoriteMealEntity>

    @Query("SELECT * FROM favorite_meals WHERE LOWER(mealName) = LOWER(:mealName) AND calories = :calories LIMIT 1")
    suspend fun findMatching(mealName: String, calories: Int): FavoriteMealEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteMealEntity): Long

    @Update
    suspend fun update(favorite: FavoriteMealEntity)

    @Query("DELETE FROM favorite_meals WHERE id = :id")
    suspend fun deleteById(id: Long)
}
