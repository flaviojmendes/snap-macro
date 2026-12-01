package com.snapmacro.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.remote.AiNutritionRouter
import com.snapmacro.data.remote.OnDeviceAvailability
import com.snapmacro.data.remote.OnDeviceDownloadState
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MfpSessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val currentStep: Int = 0,
    val settings: AppSettingsState = AppSettingsState(),
    val sessionStatus: MfpSessionStatus = AppSettingsState().toSessionStatus(),
    val isTestingAi: Boolean = false,
    val aiTestMessage: String? = null,
    val aiTestSuccess: Boolean? = null,
    val onDeviceStatus: OnDeviceDownloadState? = null,
    val isCheckingOnDevice: Boolean = false,
) {
    companion object {
        const val TOTAL_STEPS = 4
    }
}

class OnboardingViewModel(
    private val settingsStore: SettingsStore,
    private val aiRouter: AiNutritionRouter,
) : ViewModel() {

    private val _transient = MutableStateFlow(TransientOnboardingState())

    init {
        refreshOnDeviceAvailability()
    }

    val uiState: StateFlow<OnboardingUiState> = combine(
        settingsStore.settingsFlow,
        settingsStore.sessionStatusFlow,
        _transient,
    ) { settings, sessionStatus, transient ->
        OnboardingUiState(
            currentStep = transient.step,
            settings = settings,
            sessionStatus = sessionStatus,
            isTestingAi = transient.isTestingAi,
            aiTestMessage = transient.aiTestMessage,
            aiTestSuccess = transient.aiTestSuccess,
            onDeviceStatus = transient.onDeviceStatus,
            isCheckingOnDevice = transient.isCheckingOnDevice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OnboardingUiState(
            settings = settingsStore.currentSettings(),
            sessionStatus = settingsStore.sessionStatusFlow.value,
        ),
    )

    fun nextStep() {
        _transient.update {
            it.copy(
                step = (it.step + 1).coerceAtMost(OnboardingUiState.TOTAL_STEPS - 1),
                aiTestMessage = null,
                aiTestSuccess = null,
            )
        }
    }

    fun previousStep() {
        _transient.update {
            it.copy(
                step = (it.step - 1).coerceAtLeast(0),
                aiTestMessage = null,
                aiTestSuccess = null,
            )
        }
    }

    fun selectProvider(provider: AiProvider) {
        settingsStore.setAiProvider(provider)
        _transient.update { it.copy(aiTestMessage = null, aiTestSuccess = null) }
    }

    fun selectModel(provider: AiProvider, model: String) {
        settingsStore.setModel(provider, model)
    }

    fun saveAiDraft(
        provider: AiProvider,
        apiKey: String,
        model: String,
        customBaseUrl: String,
    ) {
        if (apiKey.isNotBlank()) {
            settingsStore.setApiKey(provider, apiKey)
        }
        if (model.isNotBlank()) {
            settingsStore.setModel(provider, model)
        }
        if (provider.supportsCustomBaseUrl && customBaseUrl.isNotBlank()) {
            settingsStore.setCustomBaseUrl(customBaseUrl)
        }
    }

    fun verifyAiKey(
        provider: AiProvider,
        apiKey: String,
        model: String,
        customBaseUrl: String,
    ) {
        settingsStore.setApiKey(provider, apiKey)
        if (model.isNotBlank()) {
            settingsStore.setModel(provider, model)
        }
        if (provider.supportsCustomBaseUrl && customBaseUrl.isNotBlank()) {
            settingsStore.setCustomBaseUrl(customBaseUrl)
        }
        viewModelScope.launch {
            _transient.update {
                it.copy(isTestingAi = true, aiTestMessage = null, aiTestSuccess = null)
            }
            val result = aiRouter.testConnection(
                provider = provider,
                apiKey = apiKey,
                customBaseUrl = customBaseUrl,
            )
            result.fold(
                onSuccess = { msg ->
                    _transient.update {
                        it.copy(isTestingAi = false, aiTestSuccess = true, aiTestMessage = msg)
                    }
                },
                onFailure = { ex ->
                    _transient.update {
                        it.copy(
                            isTestingAi = false,
                            aiTestSuccess = false,
                            aiTestMessage = ex.message ?: "Could not verify ${provider.displayName} API key.",
                        )
                    }
                },
            )
        }
    }

    fun setSpeechLocale(localeTag: String) {
        settingsStore.setSpeechLocaleTag(localeTag)
    }

    fun setAutoLog(enabled: Boolean) {
        settingsStore.setAutoLogWithoutConfirmation(enabled)
    }

    fun refreshOnDeviceAvailability() {
        viewModelScope.launch {
            _transient.update { it.copy(isCheckingOnDevice = true) }
            val status = aiRouter.checkOnDeviceAvailability()
            _transient.update { it.copy(isCheckingOnDevice = false, onDeviceStatus = status) }
        }
    }

    fun downloadOnDeviceModel() {
        viewModelScope.launch {
            _transient.update {
                it.copy(
                    onDeviceStatus = OnDeviceDownloadState(
                        availability = OnDeviceAvailability.DOWNLOADING,
                        progressFraction = null,
                        message = "Starting Gemini Nano download via Android AICore...",
                    )
                )
            }
            aiRouter.downloadOnDeviceModel().collect { progress ->
                _transient.update { it.copy(onDeviceStatus = progress) }
            }
        }
    }

    fun completeOnboarding() {
        settingsStore.setOnboardingCompleted(true)
    }

    private data class TransientOnboardingState(
        val step: Int = 0,
        val isTestingAi: Boolean = false,
        val aiTestMessage: String? = null,
        val aiTestSuccess: Boolean? = null,
        val onDeviceStatus: OnDeviceDownloadState? = null,
        val isCheckingOnDevice: Boolean = false,
    )

    class Factory(
        private val settingsStore: SettingsStore,
        private val aiRouter: AiNutritionRouter,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OnboardingViewModel(settingsStore, aiRouter) as T
        }
    }
}
