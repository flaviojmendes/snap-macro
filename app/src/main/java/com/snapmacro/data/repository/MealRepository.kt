package com.snapmacro.data.repository

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.snapmacro.data.local.MealLogDao
import com.snapmacro.data.local.MealLogEntity
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.local.SyncStatus
import com.snapmacro.data.remote.MfpMealInput
import com.snapmacro.data.remote.MfpRepository
import com.snapmacro.data.remote.MfpSessionExpiredException
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import com.snapmacro.widget.CalorieBalanceWidget
import com.snapmacro.widget.SnapMacroWidget
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

sealed interface LogMealOutcome {
    data class Synced(val meal: MealLogEntity) : LogMealOutcome
    data class SessionExpired(val meal: MealLogEntity, val reason: String) : LogMealOutcome
    data class QueuedForRetry(val meal: MealLogEntity, val reason: String) : LogMealOutcome
}

data class RetryAllSummary(
    val syncedCount: Int,
    val remainingCount: Int,
    val sessionExpired: Boolean,
    val lastError: String? = null,
)

class MealRepository(
    private val appContext: Context,
    private val mealLogDao: MealLogDao,
    private val mfpRepository: MfpRepository,
    private val settingsStore: SettingsStore,
) {

    fun observeTodayMeals(todayIso: String = LocalDate.now().toString()): Flow<List<MealLogEntity>> =
        mealLogDao.observeMealsForDate(todayIso)

    fun observePendingMeals(): Flow<List<MealLogEntity>> =
        mealLogDao.observePendingMeals()

    suspend fun logAndPersistMeal(
        analysis: NutritionAnalysis,
        voiceTranscript: String,
        dateIso: String = LocalDate.now().toString(),
    ): LogMealOutcome {
        val normalizedSlot = analysis.resolvedMealSlot().apiName
        val pendingEntity = MealLogEntity(
            mealName = analysis.mealName.trim().ifBlank { "Meal" },
            mealSlot = normalizedSlot,
            calories = analysis.calories.coerceAtLeast(0),
            proteinG = analysis.proteinG.coerceAtLeast(0.0),
            carbsG = analysis.carbsG.coerceAtLeast(0.0),
            fatG = analysis.fatG.coerceAtLeast(0.0),
            notes = analysis.notes.trim(),
            voiceTranscript = voiceTranscript.trim(),
            dateIso = dateIso,
            createdAtEpochMs = System.currentTimeMillis(),
            status = SyncStatus.QUEUED,
        )
        val insertedId = mealLogDao.insert(pendingEntity)
        val savedEntity = pendingEntity.copy(id = insertedId)
        return syncEntityToMfp(savedEntity)
    }

    suspend fun retryMeal(mealId: Long): LogMealOutcome {
        val existing = mealLogDao.getById(mealId)
            ?: return LogMealOutcome.QueuedForRetry(
                meal = MealLogEntity(
                    id = mealId,
                    mealName = "Meal",
                    mealSlot = "Snacks",
                    calories = 0,
                    proteinG = 0.0,
                    carbsG = 0.0,
                    fatG = 0.0,
                    notes = "",
                    voiceTranscript = "",
                    dateIso = LocalDate.now().toString(),
                    createdAtEpochMs = System.currentTimeMillis(),
                    status = SyncStatus.FAILED,
                ),
                reason = "Meal record not found.",
            )
        return syncEntityToMfp(existing)
    }

    suspend fun retryAllPending(): RetryAllSummary {
        val pending = mealLogDao.getPendingMeals()
        if (pending.isEmpty()) {
            return RetryAllSummary(syncedCount = 0, remainingCount = 0, sessionExpired = false)
        }

        var synced = 0
        var sessionExpired = false
        var lastError: String? = null

        for (meal in pending) {
            when (val outcome = syncEntityToMfp(meal)) {
                is LogMealOutcome.Synced -> synced++
                is LogMealOutcome.SessionExpired -> {
                    sessionExpired = true
                    lastError = outcome.reason
                    break
                }
                is LogMealOutcome.QueuedForRetry -> {
                    lastError = outcome.reason
                }
            }
        }

        val remaining = mealLogDao.getPendingMeals().size
        return RetryAllSummary(
            syncedCount = synced,
            remainingCount = remaining,
            sessionExpired = sessionExpired,
            lastError = lastError,
        )
    }

    suspend fun updateMealSlot(mealId: Long, mealSlot: MealSlot) {
        val existing = mealLogDao.getById(mealId) ?: return
        if (existing.status == SyncStatus.SYNCED) return
        mealLogDao.update(existing.copy(mealSlot = mealSlot.apiName))
        refreshWidgetSafely()
    }

    suspend fun deleteMeal(mealId: Long) {
        mealLogDao.deleteById(mealId)
        refreshWidgetSafely()
    }

    suspend fun testMfpConnection(): Result<Unit> {
        val settings = settingsStore.currentSettings()
        return try {
            mfpRepository.testConnection(
                cookies = settings.mfpCookies,
                userAgent = settings.mfpUserAgent,
            )
            settingsStore.markMfpSessionValid("Verified connection to MyFitnessPal")
            Result.success(Unit)
        } catch (ex: MfpSessionExpiredException) {
            settingsStore.markMfpSessionExpired(ex.message)
            Result.failure(ex)
        } catch (ex: Exception) {
            Result.failure(ex)
        }
    }

    private suspend fun syncEntityToMfp(entity: MealLogEntity): LogMealOutcome {
        val settings = settingsStore.currentSettings()
        return try {
            val result = mfpRepository.logMeal(
                meal = MfpMealInput(
                    mealName = entity.mealName,
                    mealSlot = entity.mealSlot,
                    dateIso = entity.dateIso,
                    calories = entity.calories,
                    proteinG = entity.proteinG,
                    carbsG = entity.carbsG,
                    fatG = entity.fatG,
                    servings = 1.0,
                ),
                cookies = settings.mfpCookies,
                userAgent = settings.mfpUserAgent,
            )
            val syncedEntity = entity.copy(
                status = SyncStatus.SYNCED,
                mfpFoodId = result.foodId,
                mfpDiaryEntryId = result.diaryEntryId,
                errorMessage = null,
            )
            mealLogDao.update(syncedEntity)
            settingsStore.markMfpSessionValid("Logged '${entity.mealName}' to MyFitnessPal")
            refreshWidgetSafely()
            LogMealOutcome.Synced(syncedEntity)
        } catch (ex: MfpSessionExpiredException) {
            val queuedEntity = entity.copy(
                status = SyncStatus.QUEUED,
                errorMessage = ex.message ?: "MyFitnessPal session expired.",
            )
            mealLogDao.update(queuedEntity)
            settingsStore.markMfpSessionExpired(ex.message)
            refreshWidgetSafely()
            LogMealOutcome.SessionExpired(queuedEntity, ex.message ?: "Session expired.")
        } catch (ex: Exception) {
            val failedEntity = entity.copy(
                status = SyncStatus.FAILED,
                errorMessage = ex.message ?: "Unable to sync with MyFitnessPal.",
            )
            mealLogDao.update(failedEntity)
            refreshWidgetSafely()
            LogMealOutcome.QueuedForRetry(failedEntity, ex.message ?: "Unable to sync with MyFitnessPal.")
        }
    }

    private suspend fun refreshWidgetSafely() {
        runCatching {
            SnapMacroWidget().updateAll(appContext)
        }
        runCatching {
            CalorieBalanceWidget().updateAll(appContext)
        }
    }
}
