package com.snapmacro.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.health.HealthConnectAvailability
import com.snapmacro.data.health.HealthConnectRepository
import com.snapmacro.data.health.HealthConnectStatus
import com.snapmacro.data.health.WeightDataPoint
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.repository.MealRepository
import com.snapmacro.domain.model.WeeklyInsightsCalculator
import com.snapmacro.domain.model.WeeklyInsightsSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class InsightsUiState(
    val rangeDays: Int = 7,
    val summary: WeeklyInsightsSummary? = null,
    val selectedDayIso: String? = null,
    val hcStatus: HealthConnectStatus = HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    val isLoadingRemote: Boolean = false,
    val bannerMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(
    private val mealRepository: MealRepository,
    private val settingsStore: SettingsStore,
    private val healthConnectRepository: HealthConnectRepository,
) : ViewModel() {

    private val _rangeDays = MutableStateFlow(7)
    private val _hcBurnByDate = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _weightPoints = MutableStateFlow<List<WeightDataPoint>>(emptyList())
    private val _hcStatus = MutableStateFlow(HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE))
    private val _selectedDayIso = MutableStateFlow<String?>(null)
    private val _isLoadingRemote = MutableStateFlow(false)
    private val _bannerMessage = MutableStateFlow<String?>(null)

    private val mealsInRangeFlow = _rangeDays.flatMapLatest { range ->
        val end = LocalDate.now()
        val start = end.minusDays((range - 1).toLong())
        mealRepository.observeMealsInDateRange(start.toString(), end.toString())
    }

    private val healthDataFlow = combine(
        _hcBurnByDate,
        _weightPoints,
        _hcStatus,
    ) { burn, weights, status ->
        Triple(burn, weights, status)
    }

    private val transientFlow = combine(
        _selectedDayIso,
        _isLoadingRemote,
        _bannerMessage,
    ) { selectedDay, loading, banner ->
        Triple(selectedDay, loading, banner)
    }

    val uiState: StateFlow<InsightsUiState> = combine(
        _rangeDays,
        mealsInRangeFlow,
        settingsStore.settingsFlow,
        healthDataFlow,
        transientFlow,
    ) { rangeDays, meals, settings, healthTriple, transientTriple ->
        val (burnByDate, weights, hcStatus) = healthTriple
        val (selectedDay, isLoading, banner) = transientTriple
        val today = LocalDate.now()

        val filteredWeights = weights.filter { pt ->
            val parsed = runCatching { LocalDate.parse(pt.dateIso) }.getOrNull()
            parsed != null && !parsed.isBefore(today.minusDays((rangeDays.coerceAtLeast(14) - 1).toLong()))
        }.ifEmpty { weights }

        val summary = WeeklyInsightsCalculator.compute(
            endDate = today,
            rangeDays = rangeDays,
            meals = meals,
            hcBurnByDate = if (settings.useHealthConnectBurn) burnByDate else emptyMap(),
            manualDailyBurnKcal = settings.manualDailyBurnKcal,
            calorieGoal = settings.dailyCalorieGoal,
            proteinGoalG = settings.dailyProteinGoalG,
            carbsGoalG = settings.dailyCarbsGoalG,
            fatGoalG = settings.dailyFatGoalG,
            weightPoints = filteredWeights,
        )

        val effectiveSelectedDay = selectedDay
            ?.takeIf { iso -> summary.days.any { it.dateIso == iso } }
            ?: summary.days.lastOrNull { it.isLogged }?.dateIso
            ?: summary.days.lastOrNull()?.dateIso

        InsightsUiState(
            rangeDays = rangeDays,
            summary = summary,
            selectedDayIso = effectiveSelectedDay,
            hcStatus = hcStatus,
            isLoadingRemote = isLoading,
            bannerMessage = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = InsightsUiState(),
    )

    init {
        refreshData(syncMfp = false)
    }

    fun setRangeDays(days: Int) {
        val safe = if (days >= 14) 14 else 7
        if (_rangeDays.value == safe) return
        _rangeDays.value = safe
        refreshData(syncMfp = false)
    }

    fun selectDay(dateIso: String) {
        _selectedDayIso.value = dateIso
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    fun weightPermissionsToRequest(): Set<String> = healthConnectRepository.weightPermissionsToRequest()

    fun onHealthPermissionsResult() {
        refreshData(syncMfp = false)
    }

    fun refreshData(syncMfp: Boolean = true) {
        if (_isLoadingRemote.value) return
        viewModelScope.launch {
            _isLoadingRemote.value = true
            try {
                val status = healthConnectRepository.getStatus()
                _hcStatus.value = status

                val range = _rangeDays.value
                val today = LocalDate.now()
                val dates = (range - 1 downTo 0).map { today.minusDays(it.toLong()) }

                if (status.hasCaloriePermissions) {
                    _hcBurnByDate.value = healthConnectRepository.readDailyBurnRange(dates)
                }
                if (status.hasWeightPermission) {
                    _weightPoints.value = healthConnectRepository.readWeightHistory(days = 30)
                }

                if (syncMfp) {
                    val settings = settingsStore.currentSettings()
                    if (settings.mfpCookies.isNotBlank() && !settings.mfpSessionExpired) {
                        var syncedDays = 0
                        for (date in dates.takeLast(7)) {
                            mealRepository.syncTodayFromMfp(dateIso = date.toString())
                            syncedDays++
                        }
                        if (syncedDays > 0) {
                            _bannerMessage.value = "Refreshed last $syncedDays days from MyFitnessPal & Health Connect."
                        }
                    }
                }
            } finally {
                _isLoadingRemote.value = false
            }
        }
    }

    class Factory(
        private val mealRepository: MealRepository,
        private val settingsStore: SettingsStore,
        private val healthConnectRepository: HealthConnectRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return InsightsViewModel(
                mealRepository = mealRepository,
                settingsStore = settingsStore,
                healthConnectRepository = healthConnectRepository,
            ) as T
        }
    }
}
