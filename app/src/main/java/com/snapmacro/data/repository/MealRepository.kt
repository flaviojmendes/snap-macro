package com.snapmacro.data.repository

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.snapmacro.data.local.FavoriteMealDao
import com.snapmacro.data.local.FavoriteMealEntity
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import kotlin.math.abs

sealed interface LogMealOutcome {
    data class Synced(val meal: MealLogEntity) : LogMealOutcome
    data class SessionExpired(val meal: MealLogEntity, val reason: String) : LogMealOutcome
    data class QueuedForRetry(val meal: MealLogEntity, val reason: String) : LogMealOutcome
}

sealed interface MfpDiarySyncOutcome {
    data class Synced(
        val importedCount: Int,
        val updatedCount: Int,
        val removedCount: Int,
        val totalRemoteCount: Int,
    ) : MfpDiarySyncOutcome
    data object NotConnected : MfpDiarySyncOutcome
    data class SessionExpired(val reason: String) : MfpDiarySyncOutcome
    data class Failed(val reason: String) : MfpDiarySyncOutcome
}

sealed interface DeleteMealOutcome {
    data class Deleted(val removedFromMfp: Boolean) : DeleteMealOutcome
    data class SessionExpired(val reason: String) : DeleteMealOutcome
    data class Failed(val reason: String) : DeleteMealOutcome
}

sealed interface EditMealOutcome {
    data class Saved(val syncedToMfp: Boolean) : EditMealOutcome
    data class SessionExpired(val reason: String) : EditMealOutcome
    data class SavedLocalSyncFailed(val reason: String) : EditMealOutcome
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
    private val favoriteMealDao: FavoriteMealDao,
    private val mfpRepository: MfpRepository,
    private val settingsStore: SettingsStore,
) {

    private val mfpDiarySyncMutex = Mutex()

    fun observeTodayMeals(todayIso: String = LocalDate.now().toString()): Flow<List<MealLogEntity>> =
        mealLogDao.observeMealsForDate(todayIso)

    fun observeMealsForDate(dateIso: String): Flow<List<MealLogEntity>> =
        mealLogDao.observeMealsForDate(dateIso)

    fun observeMealsInDateRange(startDateIso: String, endDateIso: String): Flow<List<MealLogEntity>> =
        mealLogDao.observeMealsInDateRange(startDateIso, endDateIso)

    suspend fun getMealsInDateRangeOnce(startDateIso: String, endDateIso: String): List<MealLogEntity> =
        mealLogDao.getMealsInDateRangeOnce(startDateIso, endDateIso)

    fun observePendingMeals(): Flow<List<MealLogEntity>> =
        mealLogDao.observePendingMeals()

    fun observeFavorites(): Flow<List<FavoriteMealEntity>> =
        favoriteMealDao.observeAll()

    fun observeRecentMeals(limit: Int = 60): Flow<List<MealLogEntity>> =
        mealLogDao.observeRecentMeals(limit)

    suspend fun toggleFavorite(meal: MealLogEntity): Boolean {
        val existing = favoriteMealDao.findMatching(meal.mealName, meal.calories)
        return if (existing != null) {
            favoriteMealDao.deleteById(existing.id)
            false
        } else {
            favoriteMealDao.insert(
                FavoriteMealEntity(
                    mealName = meal.mealName.trim(),
                    mealSlot = meal.mealSlot,
                    calories = meal.calories.coerceAtLeast(0),
                    proteinG = meal.proteinG.coerceAtLeast(0.0),
                    carbsG = meal.carbsG.coerceAtLeast(0.0),
                    fatG = meal.fatG.coerceAtLeast(0.0),
                    notes = meal.notes,
                    useCount = 1,
                    lastUsedAtEpochMs = System.currentTimeMillis(),
                )
            )
            true
        }
    }

    suspend fun deleteFavorite(favoriteId: Long) {
        favoriteMealDao.deleteById(favoriteId)
    }

    suspend fun quickLogFavorite(
        favorite: FavoriteMealEntity,
        mealSlot: MealSlot = favorite.resolvedSlot,
        dateIso: String = LocalDate.now().toString(),
    ): LogMealOutcome {
        favoriteMealDao.update(
            favorite.copy(
                mealSlot = mealSlot.apiName,
                useCount = favorite.useCount + 1,
                lastUsedAtEpochMs = System.currentTimeMillis(),
            )
        )
        val analysis = NutritionAnalysis(
            mealName = favorite.mealName,
            mealSlot = mealSlot.apiName,
            calories = favorite.calories,
            proteinG = favorite.proteinG,
            carbsG = favorite.carbsG,
            fatG = favorite.fatG,
            notes = favorite.notes.ifBlank { "Logged from Favorites" },
        )
        return logAndPersistMeal(
            analysis = analysis,
            voiceTranscript = "",
            dateIso = dateIso,
        )
    }

    suspend fun quickLogMealTemplate(
        meal: MealLogEntity,
        mealSlot: MealSlot = meal.resolvedSlot,
        dateIso: String = LocalDate.now().toString(),
    ): LogMealOutcome {
        val analysis = NutritionAnalysis(
            mealName = meal.mealName,
            mealSlot = mealSlot.apiName,
            calories = meal.calories,
            proteinG = meal.proteinG,
            carbsG = meal.carbsG,
            fatG = meal.fatG,
            notes = meal.notes.ifBlank { "Logged again" },
        )
        return logAndPersistMeal(
            analysis = analysis,
            voiceTranscript = "",
            dateIso = dateIso,
        )
    }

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

    suspend fun deleteMeal(mealId: Long): DeleteMealOutcome = mfpDiarySyncMutex.withLock {
        val existing = mealLogDao.getById(mealId)
            ?: return@withLock DeleteMealOutcome.Deleted(removedFromMfp = false)

        val settings = settingsStore.currentSettings()
        val entryId = existing.mfpDiaryEntryId?.trim().orEmpty()
        val hasRemoteEntry = existing.status == SyncStatus.SYNCED &&
            entryId.isNotBlank() &&
            !entryId.startsWith("mfp-meal-") &&
            !entryId.startsWith("mfp-food-") &&
            settings.mfpCookies.isNotBlank()

        if (hasRemoteEntry) {
            try {
                mfpRepository.deleteDiaryEntry(
                    entryId = entryId,
                    cookies = settings.mfpCookies,
                    userAgent = settings.mfpUserAgent,
                )
                settingsStore.markMfpSessionValid("Deleted '${existing.mealName}' from MyFitnessPal")
            } catch (ex: MfpSessionExpiredException) {
                settingsStore.markMfpSessionExpired(ex.message)
                return@withLock DeleteMealOutcome.SessionExpired(
                    ex.message ?: "MyFitnessPal session expired. Sign in to delete synced meals."
                )
            } catch (ex: Exception) {
                return@withLock DeleteMealOutcome.Failed(
                    ex.message ?: "Could not delete meal from MyFitnessPal."
                )
            }
        }

        mealLogDao.deleteById(mealId)
        refreshWidgetSafely()
        DeleteMealOutcome.Deleted(removedFromMfp = hasRemoteEntry)
    }

    suspend fun editMeal(
        mealId: Long,
        mealName: String,
        mealSlot: MealSlot,
        calories: Int,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
    ): EditMealOutcome = mfpDiarySyncMutex.withLock {
        val existing = mealLogDao.getById(mealId)
            ?: return@withLock EditMealOutcome.SavedLocalSyncFailed("Meal not found.")

        val updatedBase = existing.copy(
            mealName = mealName.trim().ifBlank { existing.mealName },
            mealSlot = mealSlot.apiName,
            calories = calories.coerceAtLeast(0),
            proteinG = proteinG.coerceAtLeast(0.0),
            carbsG = carbsG.coerceAtLeast(0.0),
            fatG = fatG.coerceAtLeast(0.0),
            errorMessage = null,
        )

        val settings = settingsStore.currentSettings()
        val shouldSyncMfp = existing.status == SyncStatus.SYNCED && settings.mfpCookies.isNotBlank()

        if (!shouldSyncMfp) {
            mealLogDao.update(updatedBase)
            refreshWidgetSafely()
            return@withLock EditMealOutcome.Saved(syncedToMfp = false)
        }

        var deletedRemote = false
        return@withLock try {
            val oldEntryId = existing.mfpDiaryEntryId?.trim().orEmpty()
            if (oldEntryId.isNotBlank() &&
                !oldEntryId.startsWith("mfp-meal-") &&
                !oldEntryId.startsWith("mfp-food-")
            ) {
                mfpRepository.deleteDiaryEntry(
                    entryId = oldEntryId,
                    cookies = settings.mfpCookies,
                    userAgent = settings.mfpUserAgent,
                )
                deletedRemote = true
            }

            val newResult = mfpRepository.logMeal(
                meal = MfpMealInput(
                    mealName = updatedBase.mealName,
                    mealSlot = updatedBase.mealSlot,
                    dateIso = updatedBase.dateIso,
                    calories = updatedBase.calories,
                    proteinG = updatedBase.proteinG,
                    carbsG = updatedBase.carbsG,
                    fatG = updatedBase.fatG,
                    servings = 1.0,
                ),
                cookies = settings.mfpCookies,
                userAgent = settings.mfpUserAgent,
            )

            mealLogDao.update(
                updatedBase.copy(
                    status = SyncStatus.SYNCED,
                    mfpFoodId = newResult.foodId,
                    mfpDiaryEntryId = newResult.diaryEntryId,
                    errorMessage = null,
                )
            )
            settingsStore.markMfpSessionValid("Updated '${updatedBase.mealName}' in MyFitnessPal")
            refreshWidgetSafely()
            EditMealOutcome.Saved(syncedToMfp = true)
        } catch (ex: MfpSessionExpiredException) {
            settingsStore.markMfpSessionExpired(ex.message)
            mealLogDao.update(
                updatedBase.copy(
                    status = SyncStatus.QUEUED,
                    mfpDiaryEntryId = if (deletedRemote) null else existing.mfpDiaryEntryId,
                    errorMessage = ex.message ?: "Session expired while saving edit.",
                )
            )
            refreshWidgetSafely()
            EditMealOutcome.SessionExpired(ex.message ?: "MyFitnessPal session expired.")
        } catch (ex: Exception) {
            mealLogDao.update(
                updatedBase.copy(
                    status = SyncStatus.FAILED,
                    mfpDiaryEntryId = if (deletedRemote) null else existing.mfpDiaryEntryId,
                    errorMessage = ex.message ?: "Updated locally; failed to sync edit to MyFitnessPal.",
                )
            )
            refreshWidgetSafely()
            EditMealOutcome.SavedLocalSyncFailed(
                ex.message ?: "Saved locally, but MyFitnessPal update failed — tap Retry to sync."
            )
        }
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

    /**
     * Pulls today's food diary from MyFitnessPal and reconciles it into the local Room database
     * so meals logged directly in MyFitnessPal appear in BiteLog's Home screen and widgets.
     */
    suspend fun syncTodayFromMfp(
        dateIso: String = LocalDate.now().toString(),
        refreshWidgets: Boolean = true,
    ): MfpDiarySyncOutcome = mfpDiarySyncMutex.withLock {
        val settings = settingsStore.currentSettings()
        if (settings.mfpCookies.isBlank()) {
            return@withLock MfpDiarySyncOutcome.NotConnected
        }

        return@withLock try {
            val diary = mfpRepository.fetchDiaryForDate(
                dateIso = dateIso,
                cookies = settings.mfpCookies,
                userAgent = settings.mfpUserAgent,
            )

            val localMeals = mealLogDao.getMealsForDateOnce(dateIso)
            val matchedLocalIds = mutableSetOf<Long>()
            var importedCount = 0
            var updatedCount = 0
            val baseEpochMs = System.currentTimeMillis()

            diary.entries.forEachIndexed { index, remote ->
                val exactMatch = localMeals.firstOrNull { local ->
                    local.id !in matchedLocalIds &&
                        !local.mfpDiaryEntryId.isNullOrBlank() &&
                        local.mfpDiaryEntryId == remote.entryId
                }
                val fallbackMatch = if (exactMatch == null) {
                    localMeals.firstOrNull { local ->
                        local.id !in matchedLocalIds &&
                            local.status == SyncStatus.SYNCED &&
                            local.mfpDiaryEntryId.isNullOrBlank() &&
                            (
                                (!remote.foodId.isNullOrBlank() &&
                                    local.mfpFoodId == remote.foodId &&
                                    local.mealSlot.equals(remote.mealSlot, ignoreCase = true)) ||
                                    (local.mealName.equals(remote.description, ignoreCase = true) &&
                                        local.mealSlot.equals(remote.mealSlot, ignoreCase = true) &&
                                        local.calories == remote.calories)
                                )
                    }
                } else {
                    null
                }

                val matched = exactMatch ?: fallbackMatch
                if (matched != null) {
                    matchedLocalIds.add(matched.id)
                    val changed = matched.mealName != remote.description ||
                        !matched.mealSlot.equals(remote.mealSlot, ignoreCase = true) ||
                        matched.calories != remote.calories ||
                        abs(matched.proteinG - remote.proteinG) > 0.05 ||
                        abs(matched.carbsG - remote.carbsG) > 0.05 ||
                        abs(matched.fatG - remote.fatG) > 0.05 ||
                        matched.mfpDiaryEntryId != remote.entryId ||
                        (matched.mfpFoodId.isNullOrBlank() && !remote.foodId.isNullOrBlank()) ||
                        matched.status != SyncStatus.SYNCED

                    if (changed) {
                        mealLogDao.update(
                            matched.copy(
                                mealName = remote.description,
                                mealSlot = remote.mealSlot,
                                calories = remote.calories,
                                proteinG = remote.proteinG,
                                carbsG = remote.carbsG,
                                fatG = remote.fatG,
                                status = SyncStatus.SYNCED,
                                mfpDiaryEntryId = remote.entryId,
                                mfpFoodId = remote.foodId ?: matched.mfpFoodId,
                                errorMessage = null,
                            )
                        )
                        updatedCount++
                    }
                } else {
                    mealLogDao.insert(
                        MealLogEntity(
                            mealName = remote.description,
                            mealSlot = remote.mealSlot,
                            calories = remote.calories,
                            proteinG = remote.proteinG,
                            carbsG = remote.carbsG,
                            fatG = remote.fatG,
                            notes = remote.servingDescription,
                            voiceTranscript = "",
                            dateIso = dateIso,
                            createdAtEpochMs = baseEpochMs - index,
                            status = SyncStatus.SYNCED,
                            mfpFoodId = remote.foodId,
                            mfpDiaryEntryId = remote.entryId,
                            errorMessage = null,
                        )
                    )
                    importedCount++
                }
            }

            var removedCount = 0
            if (diary.isAuthoritativeFoodList) {
                for (local in localMeals) {
                    if (local.status == SyncStatus.SYNCED &&
                        !local.mfpDiaryEntryId.isNullOrBlank() &&
                        local.id !in matchedLocalIds
                    ) {
                        mealLogDao.deleteById(local.id)
                        removedCount++
                    }
                }
            }

            settingsStore.saveMfpDiarySyncSuccess(dateIso)
            settingsStore.markMfpSessionValid(
                "Synced ${diary.entries.size} item(s) from MyFitnessPal"
            )
            if (refreshWidgets) {
                refreshWidgetSafely()
            }
            MfpDiarySyncOutcome.Synced(
                importedCount = importedCount,
                updatedCount = updatedCount,
                removedCount = removedCount,
                totalRemoteCount = diary.entries.size,
            )
        } catch (ex: MfpSessionExpiredException) {
            settingsStore.markMfpSessionExpired(ex.message)
            MfpDiarySyncOutcome.SessionExpired(ex.message ?: "MyFitnessPal session expired.")
        } catch (ex: Exception) {
            MfpDiarySyncOutcome.Failed(ex.message ?: "Unable to sync MyFitnessPal diary.")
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

    suspend fun refreshAllWidgets() {
        refreshWidgetSafely()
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
