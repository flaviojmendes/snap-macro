package com.snapmacro.data.remote

import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64

@Serializable
private data class GeminiGenerateContentResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
    val promptFeedback: GeminiPromptFeedback? = null,
    val error: GeminiErrorDetail? = null,
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null,
    val finishReason: String? = null,
)

@Serializable
private data class GeminiContent(
    val parts: List<GeminiPart> = emptyList(),
)

@Serializable
private data class GeminiPart(
    val text: String? = null,
    val thought: Boolean? = null,
)

@Serializable
private data class GeminiPromptFeedback(
    val blockReason: String? = null,
)

@Serializable
private data class GeminiErrorDetail(
    val message: String? = null,
    val status: String? = null,
)

class GeminiNutritionService(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = AiProvider.GEMINI.defaultBaseUrl,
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
            throw AiApiException(401, "Gemini API key is not configured. Please add it in Settings.")
        }
        NutritionPromptSpec.requireImageOrTranscript(jpegBytes, voiceTranscript)

        val effectiveModel = model.trim().removePrefix("models/").ifBlank { AiProvider.GEMINI.defaultModel }
        val encodedModel = URLEncoder.encode(effectiveModel, StandardCharsets.UTF_8.name())
        val encodedImage = jpegBytes?.takeIf { it.isNotEmpty() }?.let { Base64.getEncoder().encodeToString(it) }

        val payload = buildGenerateContentPayload(
            voiceTranscript = voiceTranscript,
            localDateTimeIso = localDateTimeIso,
            base64Jpeg = encodedImage,
            preferredMealSlot = preferredMealSlot,
        )
        val payloadString = json.encodeToString(JsonObject.serializer(), payload)

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1beta/models/$encodedModel:generateContent")
            .header("x-goog-api-key", trimmedKey)
            .header("Content-Type", "application/json")
            .post(payloadString.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsedError = runCatching {
                    json.decodeFromString(GeminiGenerateContentResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(
                    response.code,
                    parsedError?.takeIf { it.isNotBlank() } ?: "Gemini API request failed with HTTP ${response.code}",
                )
            }

            val parsed = runCatching {
                json.decodeFromString(GeminiGenerateContentResponse.serializer(), rawBody)
            }.getOrElse { ex ->
                throw AiApiException(response.code, "Failed to parse Gemini response envelope: ${ex.message}")
            }

            if (!parsed.promptFeedback?.blockReason.isNullOrBlank()) {
                throw AiApiException(
                    response.code,
                    "Gemini blocked meal analysis (${parsed.promptFeedback?.blockReason}).",
                )
            }

            val candidate = parsed.candidates.firstOrNull()
                ?: throw AiApiException(response.code, "Gemini returned no candidates.")

            val parts = candidate.content?.parts.orEmpty()
            val visibleText = parts
                .filter { it.thought != true }
                .mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .joinToString("\n")
                .ifBlank {
                    parts.mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }.joinToString("\n")
                }

            val cleaned = NutritionPromptSpec.stripMarkdownJsonFence(visibleText)
            if (cleaned.isEmpty()) {
                throw AiApiException(
                    response.code,
                    "Gemini returned empty content (finishReason=${candidate.finishReason ?: "unknown"}).",
                )
            }

            val analysis = runCatching {
                json.decodeFromString(NutritionAnalysis.serializer(), cleaned)
            }.getOrElse { ex ->
                throw AiApiException(
                    response.code,
                    "Failed to deserialize Gemini nutrition output: ${ex.message}",
                )
            }

            NutritionPromptSpec.normalizeAnalysis(analysis, preferredMealSlot)
        }
    }

    suspend fun testConnection(apiKey: String): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw AiApiException(401, "Please enter a Gemini API key first.")
        }
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1beta/models?pageSize=1")
            .header("x-goog-api-key", trimmedKey)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsedError = runCatching {
                    json.decodeFromString(GeminiGenerateContentResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(
                    response.code,
                    parsedError?.takeIf { it.isNotBlank() } ?: "Gemini key check failed (HTTP ${response.code})",
                )
            }
            "Gemini API key verified successfully."
        }
    }

    private fun buildGenerateContentPayload(
        voiceTranscript: String,
        localDateTimeIso: String,
        base64Jpeg: String?,
        preferredMealSlot: MealSlot?,
    ): JsonObject {
        val hasImage = !base64Jpeg.isNullOrBlank()
        val userPromptText = NutritionPromptSpec.buildUserPromptText(
            voiceTranscript = voiceTranscript,
            localDateTimeIso = localDateTimeIso,
            preferredMealSlot = preferredMealSlot,
            hasImage = hasImage,
        )

        val responseSchema = buildJsonObject {
            put("type", "OBJECT")
            put(
                "properties",
                buildJsonObject {
                    put("meal_name", buildJsonObject { put("type", "STRING") })
                    put(
                        "meal_slot",
                        buildJsonObject {
                            put("type", "STRING")
                            put(
                                "enum",
                                buildJsonArray {
                                    add(JsonPrimitive("Breakfast"))
                                    add(JsonPrimitive("Lunch"))
                                    add(JsonPrimitive("Dinner"))
                                    add(JsonPrimitive("Snacks"))
                                }
                            )
                        }
                    )
                    put("calories", buildJsonObject { put("type", "INTEGER") })
                    put("protein_g", buildJsonObject { put("type", "NUMBER") })
                    put("carbs_g", buildJsonObject { put("type", "NUMBER") })
                    put("fat_g", buildJsonObject { put("type", "NUMBER") })
                    put("notes", buildJsonObject { put("type", "STRING") })
                }
            )
            put(
                "required",
                buildJsonArray {
                    add(JsonPrimitive("meal_name"))
                    add(JsonPrimitive("meal_slot"))
                    add(JsonPrimitive("calories"))
                    add(JsonPrimitive("protein_g"))
                    add(JsonPrimitive("carbs_g"))
                    add(JsonPrimitive("fat_g"))
                    add(JsonPrimitive("notes"))
                }
            )
        }

        return buildJsonObject {
            put(
                "system_instruction",
                buildJsonObject {
                    put(
                        "parts",
                        buildJsonArray {
                            add(buildJsonObject { put("text", NutritionPromptSpec.systemPrompt(hasImage = hasImage)) })
                        }
                    )
                }
            )
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "parts",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", userPromptText) })
                                    if (hasImage) {
                                        add(
                                            buildJsonObject {
                                                put(
                                                    "inline_data",
                                                    buildJsonObject {
                                                        put("mime_type", "image/jpeg")
                                                        put("data", base64Jpeg)
                                                    }
                                                )
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    )
                }
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("responseMimeType", "application/json")
                    put("responseSchema", responseSchema)
                    put("maxOutputTokens", 4096)
                }
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
