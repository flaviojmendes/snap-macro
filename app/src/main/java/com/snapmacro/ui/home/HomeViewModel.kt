package com.snapmacro.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.health.HealthConnectRepository
import com.snapmacro.data.local.MealLogEntity
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.remote.AppUpdateInfo
import com.snapmacro.data.remote.AppUpdateManager
import com.snapmacro.data.remote.AppUpdateState
import com.snapmacro.data.repository.DeleteMealOutcome
import com.snapmacro.data.repository.EditMealOutcome
import com.snapmacro.data.repository.LogMealOutcome
import com.snapmacro.data.repository.MealRepository
import com.snapmacro.data.repository.MfpDiarySyncOutcome
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.BurnSource
import com.snapmacro.domain.model.CalorieBalanceSummary
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.MfpConnectionState
import com.snapmacro.domain.model.MfpSessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.roundToInt

data class DailyMacroTotals(
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
)

data class MealEditDraft(
    val mealId: Long,
    val isSyncedToMfp: Boolean,
    val mealName: String,
    val mealSlot: MealSlot,
    val caloriesText: String,
    val proteinText: String,
    val carbsText: String,
    val fatText: String,
    val isSaving: Boolean = false,
    val validationError: String? = null,
)

data class HomeUiState(
    val todayMeals: List<MealLogEntity> = emptyList(),
    val pendingMeals: List<MealLogEntity> = emptyList(),
    val dailyTotals: DailyMacroTotals = DailyMacroTotals(),
    val calorieBalance: CalorieBalanceSummary = CalorieBalanceSummary(
        caloriesSpent = 2200,
        caloriesConsumed = 0,
        burnSource = BurnSource.MANUAL_ESTIMATE,
    ),
    val sessionStatus: MfpSessionStatus = MfpSessionStatus(MfpConnectionState.NOT_CONNECTED),
    val hasAiKey: Boolean = false,
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val activeModel: String = AiProvider.GEMINI.defaultModel,
    val isRetrying: Boolean = false,
    val isSyncingMfp: Boolean = false,
    val retryingMealId: Long? = null,
    val deletingMealId: Long? = null,
    val pendingDeleteMeal: MealLogEntity? = null,
    val editDraft: MealEditDraft? = null,
    val bannerMessage: String? = null,
    val promptMfpRelogin: Boolean = false,
)

class HomeViewModel(
    private val mealRepository: MealRepository,
    private val settingsStore: SettingsStore,
    private val appUpdateManager: AppUpdateManager,
    private val healthConnectRepository: HealthConnectRepository,
) : ViewModel() {

    private val _transientState = MutableStateFlow(TransientHomeState())
    private var lastAutoRefreshAtMs: Long = 0L

    val updateState: StateFlow<AppUpdateState> = appUpdateManager.state

    val uiState: StateFlow<HomeUiState> = combine(
        mealRepository.observeTodayMeals(),
        mealRepository.observePendingMeals(),
        settingsStore.sessionStatusFlow,
        settingsStore.settingsFlow,
        _transientState.asStateFlow(),
    ) { todayMeals, pendingMeals, sessionStatus, settings, transient ->
        val totals = DailyMacroTotals(
            calories = todayMeals.sumOf { it.calories },
            proteinG = todayMeals.sumOf { it.proteinG },
            carbsG = todayMeals.sumOf { it.carbsG },
            fatG = todayMeals.sumOf { it.fatG },
        )
        val todayIso = LocalDate.now().toString()
        val sameDay = settings.cachedHcDateIso == todayIso
        val hcTotalBurn = if (sameDay) settings.cachedHcBurnedKcal else 0
        val hcActiveBurn = if (sameDay) settings.cachedHcActiveKcal else 0
        val hcNutrition = if (sameDay) settings.cachedHcNutritionKcal else 0
        val mfpSyncedToday = settings.mfpCookies.isNotBlank() &&
            !settings.mfpSessionExpired &&
            settings.mfpLastDiarySyncDateIso == todayIso
        val consumed = when {
            mfpSyncedToday -> totals.calories
            settings.useHealthConnectBurn -> max(totals.calories, hcNutrition)
            else -> totals.calories
        }
        val manualBurn = settings.manualDailyBurnKcal.coerceAtLeast(500)
        val (spent, source) = when {
            settings.useHealthConnectBurn && hcTotalBurn > 0 -> hcTotalBurn to BurnSource.HEALTH_CONNECT
            settings.useHealthConnectBurn && hcActiveBurn > 0 -> {
                val frac = (LocalTime.now().toSecondOfDay().toDouble() / 86_400.0).coerceIn(0.05, 1.0)
                ((manualBurn * 0.72 * frac).roundToInt() + hcActiveBurn) to BurnSource.HEALTH_CONNECT
            }
            else -> manualBurn to BurnSource.MANUAL_ESTIMATE
        }
        val balance = CalorieBalanceSummary(
            caloriesSpent = spent,
            caloriesConsumed = consumed,
            burnSource = source,
            updatedAtEpochMs = if (sameDay) settings.cachedHcUpdatedAtMs else null,
        )
        HomeUiState(
            todayMeals = todayMeals,
            pendingMeals = pendingMeals,
            dailyTotals = totals,
            calorieBalance = balance,
            sessionStatus = sessionStatus,
            hasAiKey = settings.hasActiveAiKey,
            activeProvider = settings.aiProvider,
            activeModel = settings.activeModel,
            isRetrying = transient.isRetrying,
            isSyncingMfp = transient.isSyncingMfp,
            retryingMealId = transient.retryingMealId,
            deletingMealId = transient.deletingMealId,
            pendingDeleteMeal = transient.pendingDeleteMeal,
            editDraft = transient.editDraft,
            bannerMessage = transient.bannerMessage,
            promptMfpRelogin = transient.promptMfpRelogin,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun requestDeleteMeal(meal: MealLogEntity) {
        _transientState.update { it.copy(pendingDeleteMeal = meal) }
    }

    fun cancelDeleteMeal() {
        _transientState.update { it.copy(pendingDeleteMeal = null) }
    }

    fun confirmDeleteMeal() {
        val meal = _transientState.value.pendingDeleteMeal ?: return
        _transientState.update {
            it.copy(
                pendingDeleteMeal = null,
                editDraft = if (it.editDraft?.mealId == meal.id) null else it.editDraft,
                deletingMealId = meal.id,
                bannerMessage = null,
            )
        }
        viewModelScope.launch {
            when (val outcome = mealRepository.deleteMeal(meal.id)) {
                is DeleteMealOutcome.Deleted -> {
                    val msg = if (outcome.removedFromMfp) {
                        "Deleted '${meal.mealName}' from BiteLog & MyFitnessPal."
                    } else {
                        "Deleted '${meal.mealName}'."
                    }
                    _transientState.update {
                        it.copy(
                            deletingMealId = null,
                            bannerMessage = msg,
                            promptMfpRelogin = false,
                        )
                    }
                }
                is DeleteMealOutcome.SessionExpired -> {
                    _transientState.update {
                        it.copy(
                            deletingMealId = null,
                            bannerMessage = outcome.reason,
                            promptMfpRelogin = true,
                        )
                    }
                }
                is DeleteMealOutcome.Failed -> {
                    _transientState.update {
                        it.copy(
                            deletingMealId = null,
                            bannerMessage = outcome.reason,
                        )
                    }
                }
            }
        }
    }

    fun startEditMeal(meal: MealLogEntity) {
        _transientState.update {
            it.copy(
                editDraft = MealEditDraft(
                    mealId = meal.id,
                    isSyncedToMfp = meal.status == com.snapmacro.data.local.SyncStatus.SYNCED,
                    mealName = meal.mealName,
                    mealSlot = meal.resolvedSlot,
                    caloriesText = meal.calories.toString(),
                    proteinText = formatMacro(meal.proteinG),
                    carbsText = formatMacro(meal.carbsG),
                    fatText = formatMacro(meal.fatG),
                )
            )
        }
    }

    fun updateEditDraft(
        mealName: String? = null,
        mealSlot: MealSlot? = null,
        caloriesText: String? = null,
        proteinText: String? = null,
        carbsText: String? = null,
        fatText: String? = null,
    ) {
        _transientState.update { state ->
            val current = state.editDraft ?: return@update state
            state.copy(
                editDraft = current.copy(
                    mealName = mealName ?: current.mealName,
                    mealSlot = mealSlot ?: current.mealSlot,
                    caloriesText = caloriesText ?: current.caloriesText,
                    proteinText = proteinText ?: current.proteinText,
                    carbsText = carbsText ?: current.carbsText,
                    fatText = fatText ?: current.fatText,
                    validationError = null,
                )
            )
        }
    }

    fun dismissEditMeal() {
        _transientState.update {
            if (it.editDraft?.isSaving == true) it else it.copy(editDraft = null)
        }
    }

    fun saveEditMeal() {
        val draft = _transientState.value.editDraft ?: return
        val name = draft.mealName.trim()
        val calories = draft.caloriesText.trim().toIntOrNull()
        val protein = draft.proteinText.trim().replace(',', '.').toDoubleOrNull()
        val carbs = draft.carbsText.trim().replace(',', '.').toDoubleOrNull()
        val fat = draft.fatText.trim().replace(',', '.').toDoubleOrNull()

        if (name.isBlank() || calories == null || protein == null || carbs == null || fat == null ||
            calories < 0 || protein < 0.0 || carbs < 0.0 || fat < 0.0
        ) {
            _transientState.update {
                it.copy(
                    editDraft = draft.copy(
                        validationError = "Enter a meal name and valid non-negative numeric macros."
                    )
                )
            }
            return
        }

        _transientState.update {
            it.copy(editDraft = draft.copy(isSaving = true, validationError = null))
        }

        viewModelScope.launch {
            when (
                val outcome = mealRepository.editMeal(
                    mealId = draft.mealId,
                    mealName = name,
                    mealSlot = draft.mealSlot,
                    calories = calories,
                    proteinG = protein,
                    carbsG = carbs,
                    fatG = fat,
                )
            ) {
                is EditMealOutcome.Saved -> {
                    val msg = if (outcome.syncedToMfp) {
                        "Updated '$name' in BiteLog & MyFitnessPal."
                    } else {
                        "Updated '$name'."
                    }
                    _transientState.update {
                        it.copy(
                            editDraft = null,
                            bannerMessage = msg,
                            promptMfpRelogin = false,
                        )
                    }
                }
                is EditMealOutcome.SessionExpired -> {
                    _transientState.update {
                        it.copy(
                            editDraft = null,
                            bannerMessage = outcome.reason,
                            promptMfpRelogin = true,
                        )
                    }
                }
                is EditMealOutcome.SavedLocalSyncFailed -> {
                    _transientState.update {
                        it.copy(
                            editDraft = null,
                            bannerMessage = outcome.reason,
                        )
                    }
                }
            }
        }
    }

    fun retryMeal(mealId: Long) {
        viewModelScope.launch {
            _transientState.update { it.copy(retryingMealId = mealId, bannerMessage = null) }
            when (val outcome = mealRepository.retryMeal(mealId)) {
                is LogMealOutcome.Synced -> {
                    _transientState.update {
                        it.copy(
                            retryingMealId = null,
                            bannerMessage = "Logged '${outcome.meal.mealName}' to MyFitnessPal.",
                            promptMfpRelogin = false,
                        )
                    }
                }
                is LogMealOutcome.SessionExpired -> {
                    _transientState.update {
                        it.copy(
                            retryingMealId = null,
                            bannerMessage = outcome.reason,
                            promptMfpRelogin = true,
                        )
                    }
                }
                is LogMealOutcome.QueuedForRetry -> {
                    _transientState.update {
                        it.copy(
                            retryingMealId = null,
                            bannerMessage = outcome.reason,
                        )
                    }
                }
            }
        }
    }

    fun retryAllPending() {
        viewModelScope.launch {
            _transientState.update { it.copy(isRetrying = true, bannerMessage = null) }
            val summary = mealRepository.retryAllPending()
            val message = when {
                summary.sessionExpired -> "MyFitnessPal session expired. Sign in to sync ${summary.remainingCount} queued meal(s)."
                summary.remainingCount == 0 && summary.syncedCount > 0 ->
                    "Synced ${summary.syncedCount} queued meal(s) to MyFitnessPal."
                summary.remainingCount > 0 ->
                    "Synced ${summary.syncedCount}; ${summary.remainingCount} still queued (${summary.lastError ?: "retry later"})."
                else -> null
            }
            _transientState.update {
                it.copy(
                    isRetrying = false,
                    bannerMessage = message,
                    promptMfpRelogin = summary.sessionExpired,
                )
            }
        }
    }

    fun updateMealSlot(mealId: Long, mealSlot: MealSlot) {
        viewModelScope.launch {
            mealRepository.updateMealSlot(mealId, mealSlot)
        }
    }

    fun checkForUpdateOnLaunch() {
        viewModelScope.launch {
            appUpdateManager.checkForUpdate(force = false)
        }
    }

    fun refreshCalorieBalance() {
        refreshTodayData(force = false)
    }

    fun refreshTodayData(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastAutoRefreshAtMs < AUTO_REFRESH_THROTTLE_MS) {
            return
        }
        if (_transientState.value.isSyncingMfp) return
        lastAutoRefreshAtMs = now

        viewModelScope.launch {
            _transientState.update { it.copy(isSyncingMfp = true) }
            val mfpOutcome = mealRepository.syncTodayFromMfp(refreshWidgets = false)
            healthConnectRepository.syncTodayFromHealthConnect()
            healthConnectRepository.refreshBalanceWidget()
            mealRepository.refreshAllWidgets()

            _transientState.update { current ->
                when (mfpOutcome) {
                    is MfpDiarySyncOutcome.Synced -> current.copy(
                        isSyncingMfp = false,
                        bannerMessage = if (force) {
                            "Synced ${mfpOutcome.totalRemoteCount} item(s) from MyFitnessPal."
                        } else {
                            current.bannerMessage
                        },
                        promptMfpRelogin = false,
                    )
                    is MfpDiarySyncOutcome.SessionExpired -> current.copy(
                        isSyncingMfp = false,
                        bannerMessage = if (force) mfpOutcome.reason else current.bannerMessage,
                        promptMfpRelogin = if (force) true else current.promptMfpRelogin,
                    )
                    is MfpDiarySyncOutcome.Failed -> current.copy(
                        isSyncingMfp = false,
                        bannerMessage = if (force) mfpOutcome.reason else current.bannerMessage,
                    )
                    MfpDiarySyncOutcome.NotConnected -> current.copy(
                        isSyncingMfp = false,
                        bannerMessage = if (force) {
                            "Connect MyFitnessPal to pull meals logged there."
                        } else {
                            current.bannerMessage
                        },
                    )
                }
            }
        }
    }

    fun downloadUpdate(info: AppUpdateInfo) {
        viewModelScope.launch {
            appUpdateManager.downloadUpdate(info)
        }
    }

    fun dismissUpdate() {
        appUpdateManager.dismissCurrentPrompt()
    }

    fun dismissBanner() {
        _transientState.update { it.copy(bannerMessage = null, promptMfpRelogin = false) }
    }

    private fun formatMacro(value: Double): String {
        val rounded = (value * 10.0).toInt() / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    }

    private data class TransientHomeState(
        val isRetrying: Boolean = false,
        val isSyncingMfp: Boolean = false,
        val retryingMealId: Long? = null,
        val deletingMealId: Long? = null,
        val pendingDeleteMeal: MealLogEntity? = null,
        val editDraft: MealEditDraft? = null,
        val bannerMessage: String? = null,
        val promptMfpRelogin: Boolean = false,
    )

    companion object {
        private const val AUTO_REFRESH_THROTTLE_MS = 8_000L
    }

    class Factory(
        private val mealRepository: MealRepository,
        private val settingsStore: SettingsStore,
        private val appUpdateManager: AppUpdateManager,
        private val healthConnectRepository: HealthConnectRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(mealRepository, settingsStore, appUpdateManager, healthConnectRepository) as T
        }
    }
}
