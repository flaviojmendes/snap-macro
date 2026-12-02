package com.snapmacro.ui.coach

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.remote.AiMacroCoachService
import com.snapmacro.data.repository.LogMealOutcome
import com.snapmacro.data.repository.MealRepository
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MacroCoachRecommendation
import com.snapmacro.domain.model.MacroCoachResponse
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.RemainingMacroBudget
import com.snapmacro.util.ImageCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.max

data class CoachOptionPhoto(
    val id: Long,
    val jpegBytes: ByteArray,
    val previewBitmap: Bitmap?,
)

data class MacroCoachUiState(
    val targetDateIso: String = LocalDate.now().toString(),
    val budget: RemainingMacroBudget = RemainingMacroBudget(
        caloriesLeft = 2000,
        proteinLeftG = 150.0,
        carbsLeftG = 200.0,
        fatLeftG = 65.0,
        calorieGoal = 2000,
        proteinGoalG = 150,
        carbsGoalG = 200,
        fatGoalG = 65,
        caloriesEaten = 0,
        proteinEatenG = 0.0,
        carbsEatenG = 0.0,
        fatEatenG = 0.0,
    ),
    val eatenMealNames: List<String> = emptyList(),
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val activeModel: String = AiProvider.GEMINI.defaultModel,
    val hasAiKey: Boolean = false,
    val optionPhotos: List<CoachOptionPhoto> = emptyList(),
    val promptText: String = "",
    val selectedMealSlot: MealSlot? = null,
    val isLoading: Boolean = false,
    val response: MacroCoachResponse? = null,
    val loggedRanks: Set<Int> = emptySet(),
    val loggingRank: Int? = null,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
)

class MacroCoachViewModel(
    private val targetDateIso: String,
    private val mealRepository: MealRepository,
    private val settingsStore: SettingsStore,
    private val coachService: AiMacroCoachService,
) : ViewModel() {

    private var photoCounter = 0L
    private val _transient = MutableStateFlow(TransientCoachState())

    val uiState: StateFlow<MacroCoachUiState> = combine(
        mealRepository.observeMealsForDate(targetDateIso),
        settingsStore.settingsFlow,
        _transient,
    ) { meals, settings, transient ->
        val eatenCalories = meals.sumOf { it.calories }
        val eatenProtein = meals.sumOf { it.proteinG }
        val eatenCarbs = meals.sumOf { it.carbsG }
        val eatenFat = meals.sumOf { it.fatG }

        val budget = RemainingMacroBudget(
            caloriesLeft = settings.dailyCalorieGoal - eatenCalories,
            proteinLeftG = max(0.0, settings.dailyProteinGoalG - eatenProtein),
            carbsLeftG = max(0.0, settings.dailyCarbsGoalG - eatenCarbs),
            fatLeftG = max(0.0, settings.dailyFatGoalG - eatenFat),
            calorieGoal = settings.dailyCalorieGoal,
            proteinGoalG = settings.dailyProteinGoalG,
            carbsGoalG = settings.dailyCarbsGoalG,
            fatGoalG = settings.dailyFatGoalG,
            caloriesEaten = eatenCalories,
            proteinEatenG = eatenProtein,
            carbsEatenG = eatenCarbs,
            fatEatenG = eatenFat,
        )

        MacroCoachUiState(
            targetDateIso = targetDateIso,
            budget = budget,
            eatenMealNames = meals.map { it.mealName }.distinct(),
            activeProvider = settings.aiProvider,
            activeModel = settings.modelFor(settings.aiProvider),
            hasAiKey = settings.hasActiveAiKey,
            optionPhotos = transient.optionPhotos,
            promptText = transient.promptText,
            selectedMealSlot = transient.selectedMealSlot,
            isLoading = transient.isLoading,
            response = transient.response,
            loggedRanks = transient.loggedRanks,
            loggingRank = transient.loggingRank,
            errorMessage = transient.errorMessage,
            bannerMessage = transient.bannerMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MacroCoachUiState(targetDateIso = targetDateIso),
    )

    fun updatePrompt(text: String) {
        _transient.update { it.copy(promptText = text, errorMessage = null) }
    }

    fun applyQuickChip(chipText: String) {
        _transient.update { state ->
            val updated = if (state.promptText.isBlank()) {
                chipText
            } else if (state.promptText.contains(chipText, ignoreCase = true)) {
                state.promptText
            } else {
                "${state.promptText.trim()}, $chipText"
            }
            state.copy(promptText = updated, errorMessage = null)
        }
    }

    fun selectMealSlot(slot: MealSlot?) {
        _transient.update { it.copy(selectedMealSlot = slot) }
    }

    fun addPhotoUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val currentCount = _transient.value.optionPhotos.size
        val remainingSlots = (AiMacroCoachService.MAX_OPTION_IMAGES - currentCount).coerceAtLeast(0)
        if (remainingSlots == 0) {
            _transient.update {
                it.copy(bannerMessage = "Up to ${AiMacroCoachService.MAX_OPTION_IMAGES} option photos can be compared at once.")
            }
            return
        }

        val appContext = context.applicationContext
        val urisToLoad = uris.take(remainingSlots)
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                urisToLoad.mapNotNull { uri ->
                    runCatching {
                        val bytes = ImageCompressor.compressUri(
                            context = appContext,
                            uri = uri,
                            maxDimension = 1024,
                            jpegQuality = 78,
                        )
                        val preview = ImageCompressor.decodePreviewBitmap(bytes)
                        photoCounter++
                        CoachOptionPhoto(
                            id = photoCounter,
                            jpegBytes = bytes,
                            previewBitmap = preview,
                        )
                    }.getOrNull()
                }
            }
            if (loaded.isEmpty()) {
                _transient.update { it.copy(errorMessage = "Could not load selected photo(s).") }
            } else {
                _transient.update { state ->
                    state.copy(
                        optionPhotos = (state.optionPhotos + loaded).take(AiMacroCoachService.MAX_OPTION_IMAGES),
                        errorMessage = null,
                    )
                }
            }
        }
    }

    fun removePhoto(id: Long) {
        _transient.update { state ->
            state.copy(optionPhotos = state.optionPhotos.filterNot { it.id == id })
        }
    }

    fun dismissBanner() {
        _transient.update { it.copy(bannerMessage = null) }
    }

    fun askCoach() {
        val current = uiState.value
        if (current.isLoading) return
        if (!current.hasAiKey) {
            _transient.update {
                it.copy(errorMessage = "Set up an AI provider in Settings to use Macro Coach.")
            }
            return
        }

        viewModelScope.launch {
            _transient.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    bannerMessage = null,
                    loggedRanks = emptySet(),
                )
            }
            runCatching {
                val settings = settingsStore.currentSettings()
                coachService.suggestMeals(
                    settings = settings,
                    budget = current.budget,
                    optionImagesJpeg = current.optionPhotos.map { it.jpegBytes },
                    userPrompt = current.promptText,
                    preferredMealSlot = current.selectedMealSlot,
                    eatenMealNames = current.eatenMealNames,
                )
            }.onSuccess { coachResponse ->
                _transient.update {
                    it.copy(
                        isLoading = false,
                        response = coachResponse,
                        errorMessage = null,
                    )
                }
            }.onFailure { ex ->
                _transient.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ex.message ?: "Macro Coach couldn't generate suggestions.",
                    )
                }
            }
        }
    }

    fun logRecommendation(rec: MacroCoachRecommendation) {
        val state = _transient.value
        if (state.loggingRank != null || rec.rank in state.loggedRanks) return

        viewModelScope.launch {
            _transient.update { it.copy(loggingRank = rec.rank, bannerMessage = null) }
            val outcome = mealRepository.logAndPersistMeal(
                analysis = rec.toNutritionAnalysis(),
                voiceTranscript = "Macro Coach: ${rec.mealName}",
                dateIso = targetDateIso,
            )
            val msg = when (outcome) {
                is LogMealOutcome.Synced -> "Logged \"${rec.mealName}\" (${rec.calories} kcal) & synced to MFP."
                is LogMealOutcome.SessionExpired -> "Saved \"${rec.mealName}\" locally. Reconnect MFP to sync."
                is LogMealOutcome.QueuedForRetry -> "Saved \"${rec.mealName}\" locally (queued for MFP sync)."
            }
            _transient.update {
                it.copy(
                    loggingRank = null,
                    loggedRanks = it.loggedRanks + rec.rank,
                    bannerMessage = msg,
                )
            }
        }
    }

    private data class TransientCoachState(
        val optionPhotos: List<CoachOptionPhoto> = emptyList(),
        val promptText: String = "",
        val selectedMealSlot: MealSlot? = null,
        val isLoading: Boolean = false,
        val response: MacroCoachResponse? = null,
        val loggedRanks: Set<Int> = emptySet(),
        val loggingRank: Int? = null,
        val errorMessage: String? = null,
        val bannerMessage: String? = null,
    )

    class Factory(
        private val targetDateIso: String,
        private val mealRepository: MealRepository,
        private val settingsStore: SettingsStore,
        private val coachService: AiMacroCoachService,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MacroCoachViewModel(
                targetDateIso = targetDateIso,
                mealRepository = mealRepository,
                settingsStore = settingsStore,
                coachService = coachService,
            ) as T
        }
    }
}
