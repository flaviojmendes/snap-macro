package com.snapmacro.data.remote

import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64

@Serializable
private data class AnthropicMessageResponse(
    val id: String? = null,
    val content: List<AnthropicContentBlock> = emptyList(),
    val stop_reason: String? = null,
    val error: AnthropicErrorDetail? = null,
)

@Serializable
private data class AnthropicContentBlock(
    val type: String? = null,
    val text: String? = null,
    val name: String? = null,
    val input: JsonElement? = null,
)

@Serializable
private data class AnthropicErrorDetail(
    val type: String? = null,
    val message: String? = null,
)

class AnthropicNutritionService(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = AiProvider.ANTHROPIC.defaultBaseUrl,
    private val json: Json = OpenAiNutritionService.defaultJson,
) {

    suspend fun analyzeMeal(
        apiKey: String,
        model: String,
        jpegBytes: ByteArray?,
        voiceTranscript: String,
        localDateTimeIso: String = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        preferredMealSlot: MealSlot? = null,
    ): NutritionAnalysis = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw AiApiException(401, "Anthropic API key is not configured. Please add it in Settings.")
        }
        NutritionPromptSpec.requireImageOrTranscript(jpegBytes, voiceTranscript)

        val effectiveModel = model.trim().ifBlank { AiProvider.ANTHROPIC.defaultModel }
        val encodedImage = jpegBytes?.takeIf { it.isNotEmpty() }?.let { Base64.getEncoder().encodeToString(it) }

        val parsed = try {
            executeMessagesAttempt(
                apiKey = trimmedKey,
                payload = buildOutputConfigPayload(
                    model = effectiveModel,
                    voiceTranscript = voiceTranscript,
                    localDateTimeIso = localDateTimeIso,
                    base64Jpeg = encodedImage,
                    preferredMealSlot = preferredMealSlot,
                ),
            )
        } catch (ex: AiApiException) {
            if (ex.statusCode == 400 && ex.message?.contains("output_config", ignoreCase = true) == true) {
                executeMessagesAttempt(
                    apiKey = trimmedKey,
                    payload = buildToolUseFallbackPayload(
                        model = effectiveModel,
                        voiceTranscript = voiceTranscript,
                        localDateTimeIso = localDateTimeIso,
                        base64Jpeg = encodedImage,
                        preferredMealSlot = preferredMealSlot,
                    ),
                )
            } else {
                throw ex
            }
        }

        // Handle forced tool-use fallback response
        val toolInput = parsed.content.firstOrNull { it.type == "tool_use" && it.input != null }?.input
        val analysis = if (toolInput != null) {
            runCatching {
                json.decodeFromJsonElement(NutritionAnalysis.serializer(), toolInput)
            }.getOrElse { ex ->
                throw AiApiException(200, "Failed to deserialize Claude tool output: ${ex.message}")
            }
        } else {
            val textContent = parsed.content
                .filter { it.type == "text" && !it.text.isNullOrBlank() }
                .joinToString("\n") { it.text.orEmpty() }
            val cleaned = NutritionPromptSpec.stripMarkdownJsonFence(textContent)
            if (cleaned.isEmpty()) {
                throw AiApiException(
                    200,
                    "Claude returned empty content (stop_reason=${parsed.stop_reason ?: "unknown"}).",
                )
            }
            runCatching {
                json.decodeFromString(NutritionAnalysis.serializer(), cleaned)
            }.getOrElse { ex ->
                throw AiApiException(200, "Failed to deserialize Claude nutrition output: ${ex.message}")
            }
        }

        NutritionPromptSpec.normalizeAnalysis(analysis, preferredMealSlot)
    }

    suspend fun testConnection(apiKey: String): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw AiApiException(401, "Please enter an Anthropic API key first.")
        }
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/models?limit=1")
            .header("x-api-key", trimmedKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsedError = runCatching {
                    json.decodeFromString(AnthropicMessageResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(
                    response.code,
                    parsedError?.takeIf { it.isNotBlank() } ?: "Anthropic key check failed (HTTP ${response.code})",
                )
            }
            "Anthropic API key verified successfully."
        }
    }

    private fun executeMessagesAttempt(
        apiKey: String,
        payload: JsonObject,
    ): AnthropicMessageResponse {
        val payloadString = json.encodeToString(JsonObject.serializer(), payload)
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .post(payloadString.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsedError = runCatching {
                    json.decodeFromString(AnthropicMessageResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(
                    response.code,
                    parsedError?.takeIf { it.isNotBlank() } ?: "Anthropic API request failed with HTTP ${response.code}",
                )
            }

            return runCatching {
                json.decodeFromString(AnthropicMessageResponse.serializer(), rawBody)
            }.getOrElse { ex ->
                throw AiApiException(response.code, "Failed to parse Anthropic response envelope: ${ex.message}")
            }
        }
    }

    private fun buildUserContentBlocks(
        voiceTranscript: String,
        localDateTimeIso: String,
        base64Jpeg: String?,
        preferredMealSlot: MealSlot?,
    ) = buildJsonArray {
        val hasImage = !base64Jpeg.isNullOrBlank()
        if (hasImage) {
            add(
                buildJsonObject {
                    put("type", "image")
                    put(
                        "source",
                        buildJsonObject {
                            put("type", "base64")
                            put("media_type", "image/jpeg")
                            put("data", base64Jpeg)
                        }
                    )
                }
            )
        }
        add(
            buildJsonObject {
                put("type", "text")
                put(
                    "text",
                    NutritionPromptSpec.buildUserPromptText(
                        voiceTranscript = voiceTranscript,
                        localDateTimeIso = localDateTimeIso,
                        preferredMealSlot = preferredMealSlot,
                        hasImage = hasImage,
                    )
                )
            }
        )
    }

    private fun buildOutputConfigPayload(
        model: String,
        voiceTranscript: String,
        localDateTimeIso: String,
        base64Jpeg: String?,
        preferredMealSlot: MealSlot?,
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", 2048)
        put("system", NutritionPromptSpec.systemPrompt(hasImage = !base64Jpeg.isNullOrBlank()))
        put(
            "output_config",
            buildJsonObject {
                put(
                    "format",
                    buildJsonObject {
                        put("type", "json_schema")
                        put("schema", NutritionPromptSpec.buildStandardJsonSchema())
                    }
                )
            }
        )
        put(
            "messages",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("role", "user")
                        put(
                            "content",
                            buildUserContentBlocks(voiceTranscript, localDateTimeIso, base64Jpeg, preferredMealSlot)
                        )
                    }
                )
            }
        )
    }

    private fun buildToolUseFallbackPayload(
        model: String,
        voiceTranscript: String,
        localDateTimeIso: String,
        base64Jpeg: String?,
        preferredMealSlot: MealSlot?,
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", 2048)
        put("system", NutritionPromptSpec.systemPrompt(hasImage = !base64Jpeg.isNullOrBlank()))
        put(
            "tools",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("name", "record_nutrition")
                        put("description", "Record structured calories and macronutrient estimates for the meal.")
                        put("input_schema", NutritionPromptSpec.buildStandardJsonSchema())
                    }
                )
            }
        )
        put(
            "tool_choice",
            buildJsonObject {
                put("type", "tool")
                put("name", "record_nutrition")
            }
        )
        put(
            "messages",
            buildJsonArray {
                add(
                    buildJsonObject {
                        put("role", "user")
                        put(
                            "content",
                            buildUserContentBlocks(voiceTranscript, localDateTimeIso, base64Jpeg, preferredMealSlot)
                        )
                    }
                )
            }
        )
    }

    companion object {
        const val ANTHROPIC_VERSION = "2023-06-01"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
