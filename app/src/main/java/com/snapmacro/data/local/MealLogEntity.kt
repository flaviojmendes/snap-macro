package com.snapmacro.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.snapmacro.domain.model.MealSlot

enum class SyncStatus {
    SYNCED,
    QUEUED,
    FAILED,
}

@Entity(
    tableName = "meal_logs",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["status"]),
    ],
)
data class MealLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val mealName: String,
    val mealSlot: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val notes: String,
    val voiceTranscript: String,
    val dateIso: String,
    val createdAtEpochMs: Long,
    val status: SyncStatus,
    val mfpFoodId: String? = null,
    val mfpDiaryEntryId: String? = null,
    val errorMessage: String? = null,
) {
    val resolvedSlot: MealSlot
        get() = MealSlot.fromApiName(mealSlot)
}
