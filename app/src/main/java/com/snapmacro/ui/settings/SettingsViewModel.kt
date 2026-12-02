package com.snapmacro.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.health.HealthConnectRepository
import com.snapmacro.data.health.HealthConnectStatus
import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.remote.AiNutritionRouter
import com.snapmacro.data.remote.AppUpdateInfo
import com.snapmacro.data.remote.AppUpdateManager
import com.snapmacro.data.remote.AppUpdateState
import com.snapmacro.data.remote.OnDeviceAvailability
import com.snapmacro.data.remote.OnDeviceDownloadState
import com.snapmacro.data.repository.MealRepository
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MfpSessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettingsState = AppSettingsState(),
    val sessionStatus: MfpSessionStatus = AppSettingsState().toSessionStatus(),
    val isTestingAi: Boolean = false,
    val aiTestMessage: String? = null,
    val aiTestSuccess: Boolean? = null,
    val onDeviceStatus: OnDeviceDownloadState? = null,
    val isCheckingOnDevice: Boolean = false,
    val healthConnectStatus: HealthConnectStatus? = null,
    val isTestingConnection: Boolean = false,
    val testConnectionMessage: String? = null,
    val testConnectionSuccess: Boolean? = null,
    val savedNotice: String? = null,
)

class SettingsViewModel(
    private val settingsStore: SettingsStore,
    private val mealRepository: MealRepository,
    private val aiRouter: AiNutritionRouter,
    private val appUpdateManager: AppUpdateManager,
    private val healthConnectRepository: HealthConnectRepository,
) : ViewModel() {

    private val _transient = MutableStateFlow(TransientSettingsState())

    val updateState: StateFlow<AppUpdateState> = appUpdateManager.state

    init {
        refreshOnDeviceAvailability()
        refreshHealthConnectStatus()
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsStore.settingsFlow,
        settingsStore.sessionStatusFlow,
        _transient,
    ) { settings, sessionStatus, transient ->
        SettingsUiState(
            settings = settings,
            sessionStatus = sessionStatus,
            isTestingAi = transient.isTestingAi,
            aiTestMessage = transient.aiTestMessage,
            aiTestSuccess = transient.aiTestSuccess,
            onDeviceStatus = transient.onDeviceStatus,
            isCheckingOnDevice = transient.isCheckingOnDevice,
            healthConnectStatus = transient.healthConnectStatus,
            isTestingConnection = transient.isTestingConnection,
            testConnectionMessage = transient.testConnectionMessage,
            testConnectionSuccess = transient.testConnectionSuccess,
            savedNotice = transient.savedNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(
            settings = settingsStore.currentSettings(),
            sessionStatus = settingsStore.sessionStatusFlow.value,
        ),
    )

    fun selectProvider(provider: AiProvider) {
        settingsStore.setAiProvider(provider)
        _transient.update {
            it.copy(
                aiTestMessage = null,
                aiTestSuccess = null,
                savedNotice = "AI provider switched to ${provider.displayName}.",
            )
        }
    }

    fun saveApiKey(provider: AiProvider, apiKey: String) {
        settingsStore.setApiKey(provider, apiKey)
        _transient.update {
            it.copy(
                aiTestMessage = null,
                aiTestSuccess = null,
                savedNotice = "${provider.displayName} API key saved securely.",
            )
        }
    }

    fun selectModel(provider: AiProvider, model: String) {
        settingsStore.setModel(provider, model)
        val effective = model.trim().ifBlank { provider.defaultModel }
        _transient.update { it.copy(savedNotice = "Model updated to $effective.") }
    }

    fun saveCustomBaseUrl(baseUrl: String) {
        settingsStore.setCustomBaseUrl(baseUrl)
        _transient.update { it.copy(savedNotice = "Custom endpoint URL saved.") }
    }

    fun testAiConnection(
        provider: AiProvider,
        apiKeyDraft: String,
        customBaseUrlDraft: String,
    ) {
        settingsStore.setApiKey(provider, apiKeyDraft)
        if (provider.supportsCustomBaseUrl) {
            settingsStore.setCustomBaseUrl(customBaseUrlDraft)
        }
        viewModelScope.launch {
            _transient.update {
                it.copy(
                    isTestingAi = true,
                    aiTestMessage = null,
                    aiTestSuccess = null,
                )
            }
            val result = aiRouter.testConnection(
                provider = provider,
                apiKey = apiKeyDraft,
                customBaseUrl = customBaseUrlDraft,
            )
            result.fold(
                onSuccess = { msg ->
                    _transient.update {
                        it.copy(
                            isTestingAi = false,
                            aiTestSuccess = true,
                            aiTestMessage = msg,
                        )
                    }
                },
                onFailure = { ex ->
                    _transient.update {
                        it.copy(
                            isTestingAi = false,
                            aiTestSuccess = false,
                            aiTestMessage = ex.message ?: "Could not verify ${provider.displayName} key.",
                        )
                    }
                },
            )
        }
    }

    fun setAutoLog(enabled: Boolean) {
        settingsStore.setAutoLogWithoutConfirmation(enabled)
    }

    fun setSpeechLocale(localeTag: String) {
        settingsStore.setSpeechLocaleTag(localeTag)
        _transient.update { it.copy(savedNotice = "Voice language set to $localeTag.") }
    }

    fun testMfpConnection() {
        viewModelScope.launch {
            _transient.update {
                it.copy(
                    isTestingConnection = true,
                    testConnectionMessage = null,
                    testConnectionSuccess = null,
                )
            }
            val result = mealRepository.testMfpConnection()
            result.fold(
                onSuccess = {
                    _transient.update {
                        it.copy(
                            isTestingConnection = false,
                            testConnectionSuccess = true,
                            testConnectionMessage = "Connected! MyFitnessPal session is active and valid.",
                        )
                    }
                },
                onFailure = { ex ->
                    _transient.update {
                        it.copy(
                            isTestingConnection = false,
                            testConnectionSuccess = false,
                            testConnectionMessage = ex.message ?: "Connection failed.",
                        )
                    }
                },
            )
        }
    }

    fun clearMfpSession() {
        settingsStore.clearMfpSession()
        _transient.update {
            it.copy(
                testConnectionSuccess = null,
                testConnectionMessage = null,
                savedNotice = "MyFitnessPal session cleared.",
            )
        }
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

    fun healthConnectPermissions(): Set<String> = healthConnectRepository.permissionsToRequest()

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            val status = healthConnectRepository.getStatus()
            _transient.update { it.copy(healthConnectStatus = status) }
            healthConnectRepository.refreshBalanceWidget()
        }
    }

    fun setManualDailyBurnKcal(raw: String) {
        val parsed = raw.trim().toIntOrNull()
        if (parsed == null || parsed !in 500..10_000) {
            _transient.update { it.copy(savedNotice = "Enter a daily burn between 500 and 10,000 kcal.") }
            return
        }
        settingsStore.setManualDailyBurnKcal(parsed)
        _transient.update { it.copy(savedNotice = "Daily burn estimate set to $parsed kcal.") }
        viewModelScope.launch {
            healthConnectRepository.refreshBalanceWidget()
        }
    }

    fun saveDailyMacroGoals(
        caloriesRaw: String,
        proteinRaw: String,
        carbsRaw: String,
        fatRaw: String,
    ) {
        val cal = caloriesRaw.trim().toIntOrNull()
        val p = proteinRaw.trim().toIntOrNull()
        val c = carbsRaw.trim().toIntOrNull()
        val f = fatRaw.trim().toIntOrNull()
        if (cal == null || p == null || c == null || f == null ||
            cal !in 500..10_000 || p !in 10..600 || c !in 0..1200 || f !in 10..400
        ) {
            _transient.update {
                it.copy(savedNotice = "Enter valid numeric calorie & macro goals.")
            }
            return
        }
        settingsStore.setDailyMacroGoals(calories = cal, proteinG = p, carbsG = c, fatG = f)
        _transient.update {
            it.copy(savedNotice = "Daily goals saved ($cal kcal · P ${p}g · C ${c}g · F ${f}g).")
        }
    }

    fun setUseHealthConnectBurn(enabled: Boolean) {
        settingsStore.setUseHealthConnectBurn(enabled)
        viewModelScope.launch {
            if (enabled) {
                healthConnectRepository.syncTodayFromHealthConnect()
            }
            healthConnectRepository.refreshBalanceWidget()
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            appUpdateManager.checkForUpdate(force = true)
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

    fun clearNotices() {
        _transient.update { it.copy(savedNotice = null) }
    }

    private data class TransientSettingsState(
        val isTestingAi: Boolean = false,
        val aiTestMessage: String? = null,
        val aiTestSuccess: Boolean? = null,
        val onDeviceStatus: OnDeviceDownloadState? = null,
        val isCheckingOnDevice: Boolean = false,
        val healthConnectStatus: HealthConnectStatus? = null,
        val isTestingConnection: Boolean = false,
        val testConnectionMessage: String? = null,
        val testConnectionSuccess: Boolean? = null,
        val savedNotice: String? = null,
    )

    class Factory(
        private val settingsStore: SettingsStore,
        private val mealRepository: MealRepository,
        private val aiRouter: AiNutritionRouter,
        private val appUpdateManager: AppUpdateManager,
        private val healthConnectRepository: HealthConnectRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                settingsStore = settingsStore,
                mealRepository = mealRepository,
                aiRouter = aiRouter,
                appUpdateManager = appUpdateManager,
                healthConnectRepository = healthConnectRepository,
            ) as T
        }
    }
}
