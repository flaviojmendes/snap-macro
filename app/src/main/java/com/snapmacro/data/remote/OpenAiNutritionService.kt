package com.snapmacro.data.remote

import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64

class OpenAiNutritionService(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val json: Json = defaultJson,
) {

    suspend fun analyzeMeal(
        apiKey: String,
        model: String,
        jpegBytes: ByteArray?,
        voiceTranscript: String,
        localDateTimeIso: String = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        preferredMealSlot: MealSlot? = null,
        baseUrlOverride: String? = null,
    ): NutritionAnalysis = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw OpenAiApiException(401, "API key is not configured. Please add it in Settings.")
        }
        NutritionPromptSpec.requireImageOrTranscript(jpegBytes, voiceTranscript)

        val effectiveModel = model.trim().ifBlank { DEFAULT_MODEL }
        val encodedImage = jpegBytes?.takeIf { it.isNotEmpty() }?.let { Base64.getEncoder().encodeToString(it) }
        val endpointUrl = resolveChatCompletionsUrl(baseUrlOverride?.trim().takeUnless { it.isNullOrBlank() } ?: baseUrl)

        var useReasoningEffort = OpenAiRequestFactory.isReasoningModel(effectiveModel)
        var maxTokens: Int? = DEFAULT_COMPLETION_TOKENS
        var useStrictSchema = true

        var result = try {
            executeAttempt(
                endpointUrl = endpointUrl,
                apiKey = trimmedKey,
                model = effectiveModel,
                voiceTranscript = voiceTranscript,
                localDateTimeIso = localDateTimeIso,
                base64Jpeg = encodedImage,
                preferredMealSlot = preferredMealSlot,
                includeReasoningEffort = useReasoningEffort,
                maxCompletionTokens = maxTokens,
                useStrictJsonSchema = useStrictSchema,
            )
        } catch (ex: OpenAiApiException) {
            val msg = ex.message.orEmpty()
            val rejectedReasoning = useReasoningEffort &&
                ex.statusCode == 400 &&
                msg.contains("reasoning_effort", ignoreCase = true)
            val rejectedSchema = useStrictSchema &&
                ex.statusCode == 400 &&
                (msg.contains("json_schema", ignoreCase = true) || msg.contains("response_format", ignoreCase = true))

            if (rejectedReasoning || rejectedSchema) {
                if (rejectedReasoning) useReasoningEffort = false
                if (rejectedSchema) useStrictSchema = false
                executeAttempt(
                    endpointUrl = endpointUrl,
                    apiKey = trimmedKey,
                    model = effectiveModel,
                    voiceTranscript = voiceTranscript,
                    localDateTimeIso = localDateTimeIso,
                    base64Jpeg = encodedImage,
                    preferredMealSlot = preferredMealSlot,
                    includeReasoningEffort = useReasoningEffort,
                    maxCompletionTokens = maxTokens,
                    useStrictJsonSchema = useStrictSchema,
                )
            } else {
                throw ex
            }
        }

        var choice = result.parsed.choices.firstOrNull()
            ?: throw OpenAiApiException(result.statusCode, "OpenAI response contained no choices.")
        var message = choice.message
            ?: throw OpenAiApiException(result.statusCode, "OpenAI response contained no message.")

        if (!message.refusal.isNullOrBlank()) {
            throw OpenAiApiException(result.statusCode, "OpenAI refused meal analysis: ${message.refusal}")
        }

        var content = NutritionPromptSpec.stripMarkdownJsonFence(message.content)
        if (content.isEmpty() && choice.finishReason.equals("length", ignoreCase = true) && maxTokens != null) {
            maxTokens = null
            result = executeAttempt(
                endpointUrl = endpointUrl,
                apiKey = trimmedKey,
                model = effectiveModel,
                voiceTranscript = voiceTranscript,
                localDateTimeIso = localDateTimeIso,
                base64Jpeg = encodedImage,
                preferredMealSlot = preferredMealSlot,
                includeReasoningEffort = useReasoningEffort,
                maxCompletionTokens = null,
                useStrictJsonSchema = useStrictSchema,
            )
            choice = result.parsed.choices.firstOrNull()
                ?: throw OpenAiApiException(result.statusCode, "OpenAI response contained no choices.")
            message = choice.message
                ?: throw OpenAiApiException(result.statusCode, "OpenAI response contained no message.")
            if (!message.refusal.isNullOrBlank()) {
                throw OpenAiApiException(result.statusCode, "OpenAI refused meal analysis: ${message.refusal}")
            }
            content = NutritionPromptSpec.stripMarkdownJsonFence(message.content)
        }

        if (content.isEmpty()) {
            val finishReason = choice.finishReason ?: "unknown"
            throw OpenAiApiException(
                result.statusCode,
                "AI returned empty content (finish_reason=$finishReason). Try another model in Settings.",
            )
        }

        val analysis = runCatching {
            json.decodeFromString(NutritionAnalysis.serializer(), content)
        }.getOrElse { ex ->
            throw OpenAiApiException(
                result.statusCode,
                "Failed to deserialize structured nutrition output: ${ex.message}",
            )
        }

        NutritionPromptSpec.normalizeAnalysis(analysis, preferredMealSlot)
    }

    suspend fun testConnection(
        apiKey: String,
        baseUrlOverride: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw OpenAiApiException(401, "Please enter an API key first.")
        }
        val modelsUrl = resolveModelsUrl(baseUrlOverride?.trim().takeUnless { it.isNullOrBlank() } ?: baseUrl)
        val request = Request.Builder()
            .url(modelsUrl)
            .header("Authorization", "Bearer $trimmedKey")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsedError = runCatching {
                    json.decodeFromString(ChatCompletionsResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw OpenAiApiException(
                    response.code,
                    parsedError?.takeIf { it.isNotBlank() } ?: "Authentication failed (HTTP ${response.code})",
                )
            }
            "API key verified successfully."
        }
    }

    private fun executeAttempt(
        endpointUrl: String,
        apiKey: String,
        model: String,
        voiceTranscript: String,
        localDateTimeIso: String,
        base64Jpeg: String?,
        preferredMealSlot: MealSlot?,
        includeReasoningEffort: Boolean,
        maxCompletionTokens: Int?,
        useStrictJsonSchema: Boolean,
    ): AttemptResult {
        val requestPayload = OpenAiRequestFactory.buildChatCompletionsPayload(
            model = model,
            voiceTranscript = voiceTranscript,
            localDateTimeIso = localDateTimeIso,
            base64Jpeg = base64Jpeg,
            preferredMealSlot = preferredMealSlot,
            includeReasoningEffort = includeReasoningEffort,
            maxCompletionTokens = maxCompletionTokens,
            useStrictJsonSchema = useStrictJsonSchema,
        )
        val payloadString = json.encodeToString(JsonObject.serializer(), requestPayload)

        val request = Request.Builder()
            .url(endpointUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payloadString.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsedError = runCatching {
                    json.decodeFromString(ChatCompletionsResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                val errorMessage = parsedError?.takeIf { it.isNotBlank() }
                    ?: "OpenAI API request failed with HTTP ${response.code}"
                throw OpenAiApiException(response.code, errorMessage)
            }

            val parsedResponse = runCatching {
                json.decodeFromString(ChatCompletionsResponse.serializer(), rawBody)
            }.getOrElse { ex ->
                throw OpenAiApiException(response.code, "Failed to parse OpenAI response envelope: ${ex.message}")
            }

            return AttemptResult(response.code, parsedResponse)
        }
    }

    private data class AttemptResult(
        val statusCode: Int,
        val parsed: ChatCompletionsResponse,
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com"
        const val DEFAULT_MODEL = "gpt-6.1-terra"
        private const val DEFAULT_COMPLETION_TOKENS = 8192
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        internal fun resolveChatCompletionsUrl(rawBase: String): String {
            val clean = rawBase.trim().trimEnd('/')
            return when {
                clean.endsWith("/chat/completions") -> clean
                clean.endsWith("/v1") -> "$clean/chat/completions"
                else -> "$clean/v1/chat/completions"
            }
        }

        internal fun resolveModelsUrl(rawBase: String): String {
            val clean = rawBase.trim().trimEnd('/')
            return when {
                clean.endsWith("/chat/completions") -> clean.removeSuffix("/chat/completions") + "/models"
                clean.endsWith("/v1") -> "$clean/models"
                else -> "$clean/v1/models"
            }
        }
    }
}
