package com.snapmacro.data.remote

import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.coroutines.flow.Flow

class AiNutritionRouter(
    private val openAiService: OpenAiNutritionService,
    private val geminiService: GeminiNutritionService,
    private val anthropicService: AnthropicNutritionService,
    private val onDeviceService: OnDeviceNutritionService = OnDeviceNutritionService(),
) {

    suspend fun checkOnDeviceAvailability(): OnDeviceDownloadState =
        onDeviceService.checkAvailability()

    fun downloadOnDeviceModel(): Flow<OnDeviceDownloadState> =
        onDeviceService.downloadModel()

    suspend fun analyzeMeal(
        settings: AppSettingsState,
        jpegBytes: ByteArray?,
        voiceTranscript: String,
        preferredMealSlot: MealSlot? = null,
    ): NutritionAnalysis {
        val provider = settings.aiProvider
        val apiKey = settings.apiKeyFor(provider)
        val model = settings.modelFor(provider)
        return when (provider) {
            AiProvider.ON_DEVICE_NANO -> onDeviceService.analyzeMeal(
                jpegBytes = jpegBytes,
                voiceTranscript = voiceTranscript,
                preferredMealSlot = preferredMealSlot,
            )
            AiProvider.OPENAI -> openAiService.analyzeMeal(
                apiKey = apiKey,
                model = model,
                jpegBytes = jpegBytes,
                voiceTranscript = voiceTranscript,
                preferredMealSlot = preferredMealSlot,
            )
            AiProvider.GEMINI -> geminiService.analyzeMeal(
                apiKey = apiKey,
                model = model,
                jpegBytes = jpegBytes,
                voiceTranscript = voiceTranscript,
                preferredMealSlot = preferredMealSlot,
            )
            AiProvider.ANTHROPIC -> anthropicService.analyzeMeal(
                apiKey = apiKey,
                model = model,
                jpegBytes = jpegBytes,
                voiceTranscript = voiceTranscript,
                preferredMealSlot = preferredMealSlot,
            )
            AiProvider.OPENAI_COMPATIBLE -> openAiService.analyzeMeal(
                apiKey = apiKey,
                model = model,
                jpegBytes = jpegBytes,
                voiceTranscript = voiceTranscript,
                preferredMealSlot = preferredMealSlot,
                baseUrlOverride = settings.customBaseUrl,
            )
        }
    }

    suspend fun testConnection(
        provider: AiProvider,
        apiKey: String,
        customBaseUrl: String = provider.defaultBaseUrl,
    ): Result<String> = runCatching {
        when (provider) {
            AiProvider.ON_DEVICE_NANO -> onDeviceService.testConnection()
            AiProvider.OPENAI -> openAiService.testConnection(apiKey = apiKey)
            AiProvider.GEMINI -> geminiService.testConnection(apiKey = apiKey)
            AiProvider.ANTHROPIC -> anthropicService.testConnection(apiKey = apiKey)
            AiProvider.OPENAI_COMPATIBLE -> openAiService.testConnection(
                apiKey = apiKey,
                baseUrlOverride = customBaseUrl,
            )
        }
    }
}
