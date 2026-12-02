package com.snapmacro.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MfpConnectionState
import com.snapmacro.domain.model.MfpSessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettingsState(
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val providerApiKeys: Map<AiProvider, String> = emptyMap(),
    val providerModels: Map<AiProvider, String> = AiProvider.entries.associateWith { it.defaultModel },
    val customBaseUrl: String = AiProvider.OPENAI_COMPATIBLE.defaultBaseUrl,
    val onboardingCompleted: Boolean = false,
    val autoLogWithoutConfirmation: Boolean = false,
    val speechLocaleTag: String = DEFAULT_SPEECH_LOCALE,
    val mfpCookies: String = "",
    val mfpUserAgent: String = DEFAULT_USER_AGENT,
    val mfpCookiesSavedAtMs: Long? = null,
    val mfpSessionExpired: Boolean = false,
    val mfpLastCheckedAtMs: Long? = null,
    val mfpLastStatusMessage: String? = null,
    val mfpLastDiarySyncDateIso: String = "",
    val mfpLastDiarySyncAtMs: Long? = null,
    val manualDailyBurnKcal: Int = DEFAULT_MANUAL_DAILY_BURN_KCAL,
    val useHealthConnectBurn: Boolean = true,
    val cachedHcDateIso: String = "",
    val cachedHcBurnedKcal: Int = 0,
    val cachedHcActiveKcal: Int = 0,
    val cachedHcNutritionKcal: Int = 0,
    val cachedHcUpdatedAtMs: Long? = null,
    val dailyCalorieGoal: Int = DEFAULT_CALORIE_GOAL,
    val dailyProteinGoalG: Int = DEFAULT_PROTEIN_GOAL_G,
    val dailyCarbsGoalG: Int = DEFAULT_CARBS_GOAL_G,
    val dailyFatGoalG: Int = DEFAULT_FAT_GOAL_G,
) {
    val activeApiKey: String
        get() = apiKeyFor(aiProvider)

    val activeModel: String
        get() = modelFor(aiProvider)

    val hasActiveAiKey: Boolean
        get() = !aiProvider.requiresApiKey || activeApiKey.isNotBlank()

    // Backwards-compatible accessors
    val openAiApiKey: String
        get() = apiKeyFor(AiProvider.OPENAI)

    val openAiModel: String
        get() = modelFor(AiProvider.OPENAI)

    fun apiKeyFor(provider: AiProvider): String = providerApiKeys[provider].orEmpty()

    fun modelFor(provider: AiProvider): String =
        providerModels[provider]?.takeIf { it.isNotBlank() } ?: provider.defaultModel

    fun toSessionStatus(): MfpSessionStatus {
        val state = when {
            mfpCookies.isBlank() -> MfpConnectionState.NOT_CONNECTED
            mfpSessionExpired -> MfpConnectionState.EXPIRED
            else -> MfpConnectionState.CONNECTED
        }
        return MfpSessionStatus(
            state = state,
            savedAtEpochMs = mfpCookiesSavedAtMs,
            lastCheckedEpochMs = mfpLastCheckedAtMs,
            detail = mfpLastStatusMessage,
        )
    }

    companion object {
        const val DEFAULT_OPENAI_MODEL = "gpt-6.1-terra"
        const val DEFAULT_SPEECH_LOCALE = "pt-BR"
        const val DEFAULT_MANUAL_DAILY_BURN_KCAL = 2200
        const val DEFAULT_CALORIE_GOAL = 2000
        const val DEFAULT_PROTEIN_GOAL_G = 150
        const val DEFAULT_CARBS_GOAL_G = 200
        const val DEFAULT_FAT_GOAL_G = 65
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val MODEL_PRESETS = AiProvider.OPENAI.modelPresets
    }
}

interface SettingsStore {
    val settingsFlow: StateFlow<AppSettingsState>
    val sessionStatusFlow: StateFlow<MfpSessionStatus>

    fun currentSettings(): AppSettingsState
    fun setAiProvider(provider: AiProvider)
    fun setApiKey(provider: AiProvider, apiKey: String)
    fun setModel(provider: AiProvider, model: String)
    fun setCustomBaseUrl(baseUrl: String)
    fun setOnboardingCompleted(completed: Boolean)
    fun setOpenAiApiKey(apiKey: String)
    fun setOpenAiModel(model: String)
    fun setAutoLogWithoutConfirmation(enabled: Boolean)
    fun setSpeechLocaleTag(localeTag: String)
    fun saveMfpSession(cookies: String, userAgent: String? = null)
    fun markMfpSessionValid(message: String? = null)
    fun markMfpSessionExpired(reason: String? = null)
    fun saveMfpDiarySyncSuccess(dateIso: String)
    fun clearMfpSession()
    fun setManualDailyBurnKcal(kcal: Int)
    fun setUseHealthConnectBurn(enabled: Boolean)
    fun saveHealthConnectSnapshot(
        dateIso: String,
        totalBurnedKcal: Int,
        activeBurnedKcal: Int,
        nutritionKcal: Int,
    )
    fun setDailyMacroGoals(
        calories: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int,
    )
}

class SecurePreferences(context: Context) : SettingsStore {

    private val prefs: SharedPreferences = createEncryptedPrefs(context.applicationContext)

    private val _settingsFlow = MutableStateFlow(readState())
    override val settingsFlow: StateFlow<AppSettingsState> = _settingsFlow.asStateFlow()

    private val _sessionStatusFlow = MutableStateFlow(_settingsFlow.value.toSessionStatus())
    override val sessionStatusFlow: StateFlow<MfpSessionStatus> = _sessionStatusFlow.asStateFlow()

    override fun currentSettings(): AppSettingsState = _settingsFlow.value

    override fun setAiProvider(provider: AiProvider) {
        prefs.edit().putString(KEY_AI_PROVIDER, provider.id).apply()
        refresh()
    }

    override fun setApiKey(provider: AiProvider, apiKey: String) {
        prefs.edit().putString(apiKeyPrefKey(provider), apiKey.trim()).apply()
        refresh()
    }

    override fun setModel(provider: AiProvider, model: String) {
        val cleaned = model.trim().ifBlank { provider.defaultModel }
        prefs.edit().putString(modelPrefKey(provider), cleaned).apply()
        refresh()
    }

    override fun setCustomBaseUrl(baseUrl: String) {
        val cleaned = baseUrl.trim().ifBlank { AiProvider.OPENAI_COMPATIBLE.defaultBaseUrl }
        prefs.edit().putString(KEY_CUSTOM_BASE_URL, cleaned).apply()
        refresh()
    }

    override fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
        refresh()
    }

    override fun setOpenAiApiKey(apiKey: String) = setApiKey(AiProvider.OPENAI, apiKey)

    override fun setOpenAiModel(model: String) = setModel(AiProvider.OPENAI, model)

    override fun setAutoLogWithoutConfirmation(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOG, enabled).apply()
        refresh()
    }

    override fun setSpeechLocaleTag(localeTag: String) {
        val cleaned = localeTag.trim().ifBlank { AppSettingsState.DEFAULT_SPEECH_LOCALE }
        prefs.edit().putString(KEY_SPEECH_LOCALE, cleaned).apply()
        refresh()
    }

    override fun saveMfpSession(cookies: String, userAgent: String?) {
        val now = System.currentTimeMillis()
        prefs.edit().apply {
            putString(KEY_MFP_COOKIES, cookies.trim())
            putLong(KEY_MFP_COOKIES_SAVED_AT, now)
            putLong(KEY_MFP_LAST_CHECKED_AT, now)
            putBoolean(KEY_MFP_SESSION_EXPIRED, false)
            putString(KEY_MFP_LAST_STATUS_MSG, "Session saved")
            if (!userAgent.isNullOrBlank()) {
                putString(KEY_MFP_USER_AGENT, userAgent.trim())
            }
        }.apply()
        refresh()
    }

    override fun markMfpSessionValid(message: String?) {
        val now = System.currentTimeMillis()
        prefs.edit().apply {
            putBoolean(KEY_MFP_SESSION_EXPIRED, false)
            putLong(KEY_MFP_LAST_CHECKED_AT, now)
            putString(KEY_MFP_LAST_STATUS_MSG, message ?: "Connected")
        }.apply()
        refresh()
    }

    override fun markMfpSessionExpired(reason: String?) {
        val now = System.currentTimeMillis()
        prefs.edit().apply {
            putBoolean(KEY_MFP_SESSION_EXPIRED, true)
            putLong(KEY_MFP_LAST_CHECKED_AT, now)
            putString(KEY_MFP_LAST_STATUS_MSG, reason ?: "Session expired — please sign in again")
        }.apply()
        refresh()
    }

    override fun saveMfpDiarySyncSuccess(dateIso: String) {
        prefs.edit().apply {
            putString(KEY_MFP_LAST_DIARY_SYNC_DATE, dateIso)
            putLong(KEY_MFP_LAST_DIARY_SYNC_AT, System.currentTimeMillis())
        }.apply()
        refresh()
    }

    override fun clearMfpSession() {
        prefs.edit().apply {
            remove(KEY_MFP_COOKIES)
            remove(KEY_MFP_COOKIES_SAVED_AT)
            remove(KEY_MFP_LAST_CHECKED_AT)
            remove(KEY_MFP_LAST_STATUS_MSG)
            remove(KEY_MFP_LAST_DIARY_SYNC_DATE)
            remove(KEY_MFP_LAST_DIARY_SYNC_AT)
            putBoolean(KEY_MFP_SESSION_EXPIRED, false)
        }.apply()
        refresh()
    }

    override fun setManualDailyBurnKcal(kcal: Int) {
        val clamped = kcal.coerceIn(500, 10_000)
        prefs.edit().putInt(KEY_MANUAL_DAILY_BURN, clamped).apply()
        refresh()
    }

    override fun setUseHealthConnectBurn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_HC_BURN, enabled).apply()
        refresh()
    }

    override fun saveHealthConnectSnapshot(
        dateIso: String,
        totalBurnedKcal: Int,
        activeBurnedKcal: Int,
        nutritionKcal: Int,
    ) {
        prefs.edit().apply {
            putString(KEY_HC_DATE_ISO, dateIso)
            putInt(KEY_HC_BURNED_KCAL, totalBurnedKcal.coerceAtLeast(0))
            putInt(KEY_HC_ACTIVE_KCAL, activeBurnedKcal.coerceAtLeast(0))
            putInt(KEY_HC_NUTRITION_KCAL, nutritionKcal.coerceAtLeast(0))
            putLong(KEY_HC_UPDATED_AT, System.currentTimeMillis())
        }.apply()
        refresh()
    }

    override fun setDailyMacroGoals(
        calories: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int,
    ) {
        prefs.edit().apply {
            putInt(KEY_GOAL_CALORIES, calories.coerceIn(500, 10_000))
            putInt(KEY_GOAL_PROTEIN_G, proteinG.coerceIn(10, 600))
            putInt(KEY_GOAL_CARBS_G, carbsG.coerceIn(0, 1200))
            putInt(KEY_GOAL_FAT_G, fatG.coerceIn(10, 400))
        }.apply()
        refresh()
    }

    private fun refresh() {
        val state = readState()
        _settingsFlow.value = state
        _sessionStatusFlow.value = state.toSessionStatus()
    }

    private fun readState(): AppSettingsState {
        val savedAt = if (prefs.contains(KEY_MFP_COOKIES_SAVED_AT)) {
            prefs.getLong(KEY_MFP_COOKIES_SAVED_AT, 0L).takeIf { it > 0L }
        } else {
            null
        }
        val checkedAt = if (prefs.contains(KEY_MFP_LAST_CHECKED_AT)) {
            prefs.getLong(KEY_MFP_LAST_CHECKED_AT, 0L).takeIf { it > 0L }
        } else {
            null
        }

        val keys = AiProvider.entries.associateWith { provider ->
            prefs.getString(apiKeyPrefKey(provider), "").orEmpty()
        }
        val models = AiProvider.entries.associateWith { provider ->
            prefs.getString(modelPrefKey(provider), provider.defaultModel)
                ?.takeIf { it.isNotBlank() }
                ?: provider.defaultModel
        }

        val mfpCookies = prefs.getString(KEY_MFP_COOKIES, "").orEmpty()
        val storedProvider = prefs.getString(KEY_AI_PROVIDER, null)
        val resolvedProvider = when {
            !storedProvider.isNullOrBlank() -> AiProvider.fromId(storedProvider)
            keys[AiProvider.OPENAI].orEmpty().isNotBlank() -> AiProvider.OPENAI
            else -> AiProvider.GEMINI
        }

        val hasLegacySetup = keys.values.any { it.isNotBlank() } || mfpCookies.isNotBlank()
        val onboardingDone = if (prefs.contains(KEY_ONBOARDING_COMPLETED)) {
            prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        } else {
            hasLegacySetup
        }

        return AppSettingsState(
            aiProvider = resolvedProvider,
            providerApiKeys = keys,
            providerModels = models,
            customBaseUrl = prefs.getString(KEY_CUSTOM_BASE_URL, AiProvider.OPENAI_COMPATIBLE.defaultBaseUrl)
                ?.takeIf { it.isNotBlank() }
                ?: AiProvider.OPENAI_COMPATIBLE.defaultBaseUrl,
            onboardingCompleted = onboardingDone,
            autoLogWithoutConfirmation = prefs.getBoolean(KEY_AUTO_LOG, false),
            speechLocaleTag = prefs.getString(KEY_SPEECH_LOCALE, AppSettingsState.DEFAULT_SPEECH_LOCALE)
                ?: AppSettingsState.DEFAULT_SPEECH_LOCALE,
            mfpCookies = mfpCookies,
            mfpUserAgent = prefs.getString(KEY_MFP_USER_AGENT, AppSettingsState.DEFAULT_USER_AGENT)
                ?: AppSettingsState.DEFAULT_USER_AGENT,
            mfpCookiesSavedAtMs = savedAt,
            mfpSessionExpired = prefs.getBoolean(KEY_MFP_SESSION_EXPIRED, false),
            mfpLastCheckedAtMs = checkedAt,
            mfpLastStatusMessage = prefs.getString(KEY_MFP_LAST_STATUS_MSG, null),
            mfpLastDiarySyncDateIso = prefs.getString(KEY_MFP_LAST_DIARY_SYNC_DATE, "").orEmpty(),
            mfpLastDiarySyncAtMs = if (prefs.contains(KEY_MFP_LAST_DIARY_SYNC_AT)) {
                prefs.getLong(KEY_MFP_LAST_DIARY_SYNC_AT, 0L).takeIf { it > 0L }
            } else {
                null
            },
            manualDailyBurnKcal = prefs.getInt(KEY_MANUAL_DAILY_BURN, AppSettingsState.DEFAULT_MANUAL_DAILY_BURN_KCAL),
            useHealthConnectBurn = prefs.getBoolean(KEY_USE_HC_BURN, true),
            cachedHcDateIso = prefs.getString(KEY_HC_DATE_ISO, "").orEmpty(),
            cachedHcBurnedKcal = prefs.getInt(KEY_HC_BURNED_KCAL, 0),
            cachedHcActiveKcal = prefs.getInt(KEY_HC_ACTIVE_KCAL, 0),
            cachedHcNutritionKcal = prefs.getInt(KEY_HC_NUTRITION_KCAL, 0),
            cachedHcUpdatedAtMs = if (prefs.contains(KEY_HC_UPDATED_AT)) {
                prefs.getLong(KEY_HC_UPDATED_AT, 0L).takeIf { it > 0L }
            } else {
                null
            },
            dailyCalorieGoal = prefs.getInt(KEY_GOAL_CALORIES, AppSettingsState.DEFAULT_CALORIE_GOAL),
            dailyProteinGoalG = prefs.getInt(KEY_GOAL_PROTEIN_G, AppSettingsState.DEFAULT_PROTEIN_GOAL_G),
            dailyCarbsGoalG = prefs.getInt(KEY_GOAL_CARBS_G, AppSettingsState.DEFAULT_CARBS_GOAL_G),
            dailyFatGoalG = prefs.getInt(KEY_GOAL_FAT_G, AppSettingsState.DEFAULT_FAT_GOAL_G),
        )
    }

    private fun apiKeyPrefKey(provider: AiProvider): String = when (provider) {
        AiProvider.ON_DEVICE_NANO -> KEY_ON_DEVICE_API_KEY
        AiProvider.OPENAI -> KEY_OPENAI_API_KEY
        AiProvider.GEMINI -> KEY_GEMINI_API_KEY
        AiProvider.ANTHROPIC -> KEY_ANTHROPIC_API_KEY
        AiProvider.OPENAI_COMPATIBLE -> KEY_CUSTOM_API_KEY
    }

    private fun modelPrefKey(provider: AiProvider): String = when (provider) {
        AiProvider.ON_DEVICE_NANO -> KEY_ON_DEVICE_MODEL
        AiProvider.OPENAI -> KEY_OPENAI_MODEL
        AiProvider.GEMINI -> KEY_GEMINI_MODEL
        AiProvider.ANTHROPIC -> KEY_ANTHROPIC_MODEL
        AiProvider.OPENAI_COMPATIBLE -> KEY_CUSTOM_MODEL
    }

    companion object {
        private const val PREFS_NAME = "snapmacro_secure_prefs"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_ON_DEVICE_API_KEY = "on_device_api_key"
        private const val KEY_ON_DEVICE_MODEL = "on_device_model"
        private const val KEY_OPENAI_API_KEY = "openai_api_key"
        private const val KEY_OPENAI_MODEL = "openai_model"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_ANTHROPIC_API_KEY = "anthropic_api_key"
        private const val KEY_ANTHROPIC_MODEL = "anthropic_model"
        private const val KEY_CUSTOM_API_KEY = "custom_ai_api_key"
        private const val KEY_CUSTOM_MODEL = "custom_ai_model"
        private const val KEY_CUSTOM_BASE_URL = "custom_ai_base_url"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_AUTO_LOG = "auto_log_without_confirmation"
        private const val KEY_SPEECH_LOCALE = "speech_locale"
        private const val KEY_MFP_COOKIES = "mfp_cookies"
        private const val KEY_MFP_USER_AGENT = "mfp_user_agent"
        private const val KEY_MFP_COOKIES_SAVED_AT = "mfp_cookies_saved_at"
        private const val KEY_MFP_SESSION_EXPIRED = "mfp_session_expired"
        private const val KEY_MFP_LAST_CHECKED_AT = "mfp_last_checked_at"
        private const val KEY_MFP_LAST_STATUS_MSG = "mfp_last_status_msg"
        private const val KEY_MFP_LAST_DIARY_SYNC_DATE = "mfp_last_diary_sync_date"
        private const val KEY_MFP_LAST_DIARY_SYNC_AT = "mfp_last_diary_sync_at"
        private const val KEY_MANUAL_DAILY_BURN = "manual_daily_burn_kcal"
        private const val KEY_USE_HC_BURN = "use_health_connect_burn"
        private const val KEY_HC_DATE_ISO = "hc_date_iso"
        private const val KEY_HC_BURNED_KCAL = "hc_burned_kcal"
        private const val KEY_HC_ACTIVE_KCAL = "hc_active_kcal"
        private const val KEY_HC_NUTRITION_KCAL = "hc_nutrition_kcal"
        private const val KEY_HC_UPDATED_AT = "hc_updated_at"
        private const val KEY_GOAL_CALORIES = "goal_daily_calories"
        private const val KEY_GOAL_PROTEIN_G = "goal_daily_protein_g"
        private const val KEY_GOAL_CARBS_G = "goal_daily_carbs_g"
        private const val KEY_GOAL_FAT_G = "goal_daily_fat_g"

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }
}
