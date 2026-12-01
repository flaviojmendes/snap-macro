package com.snapmacro.ui.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.remote.AiNutritionRouter
import com.snapmacro.data.repository.LogMealOutcome
import com.snapmacro.data.repository.MealRepository
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CaptureInputMode {
    CAMERA,
    IMPORTED_PHOTO,
    VOICE_TEXT,
}

class ImportedPhoto(
    val id: Long,
    val jpegBytes: ByteArray,
    val sourceLabel: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImportedPhoto) return false
        return id == other.id && sourceLabel == other.sourceLabel
    }

    override fun hashCode(): Int = 31 * id.hashCode() + sourceLabel.hashCode()
}

sealed interface CapturePhase {
    data object Ready : CapturePhase
    data class Analyzing(
        val providerName: String,
        val modelName: String,
        val hasImage: Boolean = true,
        val hasDescription: Boolean = false,
    ) : CapturePhase
    data class Review(
        val mealName: String,
        val mealSlot: MealSlot,
        val caloriesText: String,
        val proteinText: String,
        val carbsText: String,
        val fatText: String,
        val notes: String,
        val transcript: String,
        val isSubmitting: Boolean = false,
        val validationError: String? = null,
    ) : CapturePhase
    data class LoggingAuto(val mealName: String) : CapturePhase
    data class LoggedSuccess(val mealName: String) : CapturePhase
    data class SessionExpiredPrompt(val mealName: String, val reason: String) : CapturePhase
    data class QueuedNotice(val mealName: String, val reason: String) : CapturePhase
    data class Error(val message: String, val missingApiKey: Boolean = false) : CapturePhase
}

data class CaptureUiState(
    val phase: CapturePhase = CapturePhase.Ready,
    val inputMode: CaptureInputMode = CaptureInputMode.CAMERA,
    val importedPhoto: ImportedPhoto? = null,
    val isLoadingPhoto: Boolean = false,
    val selectedMealSlot: MealSlot? = null,
    val activeProvider: AiProvider = AiProvider.GEMINI,
    val activeModel: String = AiProvider.GEMINI.defaultModel,
    val autoLogEnabled: Boolean = false,
    val preferredSpeechLocale: String = AppSettingsState.DEFAULT_SPEECH_LOCALE,
)

class CaptureViewModel(
    private val aiRouter: AiNutritionRouter,
    private val mealRepository: MealRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private var photoSequence = 0L

    private val _uiState = MutableStateFlow(
        settingsStore.currentSettings().let { settings ->
            CaptureUiState(
                activeProvider = settings.aiProvider,
                activeModel = settings.activeModel,
                autoLogEnabled = settings.autoLogWithoutConfirmation,
                preferredSpeechLocale = settings.speechLocaleTag,
            )
        }
    )
    val uiState: StateFlow<CaptureUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { settings ->
                _uiState.update {
                    it.copy(
                        activeProvider = settings.aiProvider,
                        activeModel = settings.activeModel,
                        autoLogEnabled = settings.autoLogWithoutConfirmation,
                        preferredSpeechLocale = settings.speechLocaleTag,
                    )
                }
            }
        }
    }

    fun selectMealSlot(mealSlot: MealSlot?) {
        _uiState.update { it.copy(selectedMealSlot = mealSlot) }
    }

    fun setInputMode(mode: CaptureInputMode) {
        _uiState.update { state ->
            when (mode) {
                CaptureInputMode.CAMERA -> state.copy(
                    inputMode = if (state.importedPhoto != null) CaptureInputMode.IMPORTED_PHOTO else CaptureInputMode.CAMERA,
                )
                CaptureInputMode.IMPORTED_PHOTO -> state.copy(
                    inputMode = if (state.importedPhoto != null) CaptureInputMode.IMPORTED_PHOTO else CaptureInputMode.CAMERA,
                )
                CaptureInputMode.VOICE_TEXT -> state.copy(
                    inputMode = CaptureInputMode.VOICE_TEXT,
                )
            }
        }
    }

    fun beginLoadingPhoto() {
        _uiState.update { it.copy(isLoadingPhoto = true) }
    }

    fun setImportedPhoto(jpegBytes: ByteArray, sourceLabel: String) {
        photoSequence++
        _uiState.update {
            it.copy(
                isLoadingPhoto = false,
                inputMode = CaptureInputMode.IMPORTED_PHOTO,
                importedPhoto = ImportedPhoto(
                    id = photoSequence,
                    jpegBytes = jpegBytes,
                    sourceLabel = sourceLabel,
                ),
                phase = if (it.phase is CapturePhase.Error) CapturePhase.Ready else it.phase,
            )
        }
    }

    fun clearImportedPhoto(targetMode: CaptureInputMode = CaptureInputMode.CAMERA) {
        _uiState.update {
            it.copy(
                isLoadingPhoto = false,
                importedPhoto = null,
                inputMode = if (targetMode == CaptureInputMode.IMPORTED_PHOTO) CaptureInputMode.CAMERA else targetMode,
            )
        }
    }

    fun reportPhotoImportError(message: String) {
        _uiState.update {
            it.copy(
                isLoadingPhoto = false,
                phase = CapturePhase.Error(message = message),
            )
        }
    }

    fun analyzeCapturedMeal(jpegBytes: ByteArray, voiceTranscript: String) {
        analyzeMeal(jpegBytes = jpegBytes, voiceTranscript = voiceTranscript)
    }

    fun analyzeMeal(jpegBytes: ByteArray?, voiceTranscript: String) {
        val cleanedTranscript = voiceTranscript.trim()
        val effectiveBytes = jpegBytes?.takeIf { it.isNotEmpty() }
        val hasImage = effectiveBytes != null
        if (!hasImage && cleanedTranscript.isBlank()) {
            _uiState.update {
                it.copy(
                    phase = CapturePhase.Error(
                        message = "Please snap or pick a photo, or describe your meal by voice or text first.",
                    )
                )
            }
            return
        }

        val settings = settingsStore.currentSettings()
        if (!settings.hasActiveAiKey) {
            _uiState.update {
                it.copy(
                    phase = CapturePhase.Error(
                        message = "${settings.aiProvider.displayName} API key is not configured yet. Add it in Settings or choose another AI provider.",
                        missingApiKey = true,
                    )
                )
            }
            return
        }

        val providerName = settings.aiProvider.shortName
        val modelName = settings.activeModel
        val chosenSlot = _uiState.value.selectedMealSlot
        _uiState.update {
            it.copy(
                phase = CapturePhase.Analyzing(
                    providerName = providerName,
                    modelName = modelName,
                    hasImage = hasImage,
                    hasDescription = cleanedTranscript.isNotBlank(),
                )
            )
        }

        viewModelScope.launch {
            try {
                val analysis = aiRouter.analyzeMeal(
                    settings = settings,
                    jpegBytes = effectiveBytes,
                    voiceTranscript = cleanedTranscript,
                    preferredMealSlot = chosenSlot,
                )
                val resolvedSlot = chosenSlot ?: analysis.resolvedMealSlot()
                val resolvedAnalysis = analysis.copy(mealSlot = resolvedSlot.apiName)

                if (settings.autoLogWithoutConfirmation) {
                    _uiState.update { it.copy(phase = CapturePhase.LoggingAuto(resolvedAnalysis.mealName)) }
                    persistAndSync(resolvedAnalysis, cleanedTranscript)
                } else {
                    _uiState.update {
                        it.copy(
                            phase = CapturePhase.Review(
                                mealName = resolvedAnalysis.mealName,
                                mealSlot = resolvedSlot,
                                caloriesText = resolvedAnalysis.calories.toString(),
                                proteinText = formatMacroInput(resolvedAnalysis.proteinG),
                                carbsText = formatMacroInput(resolvedAnalysis.carbsG),
                                fatText = formatMacroInput(resolvedAnalysis.fatG),
                                notes = resolvedAnalysis.notes,
                                transcript = cleanedTranscript,
                            )
                        )
                    }
                }
            } catch (ex: Exception) {
                val isAuth = ex.message?.contains("API key", ignoreCase = true) == true ||
                    ex.message?.contains("401", ignoreCase = true) == true
                _uiState.update {
                    it.copy(
                        phase = CapturePhase.Error(
                            message = ex.message ?: "Failed to analyze meal.",
                            missingApiKey = isAuth,
                        )
                    )
                }
            }
        }
    }

    fun updateReviewField(
        mealName: String? = null,
        mealSlot: MealSlot? = null,
        caloriesText: String? = null,
        proteinText: String? = null,
        carbsText: String? = null,
        fatText: String? = null,
    ) {
        _uiState.update { state ->
            val current = state.phase as? CapturePhase.Review ?: return@update state
            state.copy(
                phase = current.copy(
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

    fun confirmAndLogReview() {
        val review = _uiState.value.phase as? CapturePhase.Review ?: return
        val name = review.mealName.trim()
        val calories = review.caloriesText.trim().toIntOrNull()
        val protein = review.proteinText.trim().replace(',', '.').toDoubleOrNull()
        val carbs = review.carbsText.trim().replace(',', '.').toDoubleOrNull()
        val fat = review.fatText.trim().replace(',', '.').toDoubleOrNull()

        if (name.isBlank() || calories == null || protein == null || carbs == null || fat == null ||
            calories < 0 || protein < 0.0 || carbs < 0.0 || fat < 0.0
        ) {
            _uiState.update {
                it.copy(
                    phase = review.copy(
                        validationError = "Please enter a meal name and valid non-negative numeric macros.",
                    )
                )
            }
            return
        }

        _uiState.update { it.copy(phase = review.copy(isSubmitting = true, validationError = null)) }

        viewModelScope.launch {
            val analysis = NutritionAnalysis(
                mealName = name,
                mealSlot = review.mealSlot.apiName,
                calories = calories,
                proteinG = protein,
                carbsG = carbs,
                fatG = fat,
                notes = review.notes,
            )
            persistAndSync(analysis, review.transcript)
        }
    }

    fun dismissToReady() {
        _uiState.update { it.copy(phase = CapturePhase.Ready) }
    }

    fun reportCameraError(message: String) {
        _uiState.update { it.copy(phase = CapturePhase.Error(message = message)) }
    }

    private suspend fun persistAndSync(analysis: NutritionAnalysis, transcript: String) {
        when (val outcome = mealRepository.logAndPersistMeal(analysis, transcript)) {
            is LogMealOutcome.Synced -> {
                _uiState.update {
                    it.copy(phase = CapturePhase.LoggedSuccess(outcome.meal.mealName))
                }
            }
            is LogMealOutcome.SessionExpired -> {
                _uiState.update {
                    it.copy(
                        phase = CapturePhase.SessionExpiredPrompt(
                            mealName = outcome.meal.mealName,
                            reason = outcome.reason,
                        )
                    )
                }
            }
            is LogMealOutcome.QueuedForRetry -> {
                _uiState.update {
                    it.copy(
                        phase = CapturePhase.QueuedNotice(
                            mealName = outcome.meal.mealName,
                            reason = outcome.reason,
                        )
                    )
                }
            }
        }
    }

    private fun formatMacroInput(value: Double): String {
        val rounded = (value * 10.0).toInt() / 10.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    }

    class Factory(
        private val aiRouter: AiNutritionRouter,
        private val mealRepository: MealRepository,
        private val settingsStore: SettingsStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CaptureViewModel(aiRouter, mealRepository, settingsStore) as T
        }
    }
}
