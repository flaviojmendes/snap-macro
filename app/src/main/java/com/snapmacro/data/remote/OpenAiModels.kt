package com.snapmacro.data.remote

import com.snapmacro.domain.model.MealSlot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class ChatCompletionsResponse(
    val id: String? = null,
    val model: String? = null,
    val choices: List<ChatChoice> = emptyList(),
    val error: OpenAiErrorDetail? = null,
)

@Serializable
data class ChatChoice(
    val index: Int = 0,
    val message: ChatResponseMessage? = null,
    @SerialName("finish_reason")
    val finishReason: String? = null,
)

@Serializable
data class ChatResponseMessage(
    val role: String? = null,
    val content: String? = null,
    val refusal: String? = null,
)

@Serializable
data class OpenAiErrorDetail(
    val message: String? = null,
    val type: String? = null,
    val code: String? = null,
)

class OpenAiApiException(
    statusCode: Int,
    message: String,
) : AiApiException(statusCode, message)

internal object OpenAiRequestFactory {

    private const val DEFAULT_MAX_COMPLETION_TOKENS = 8192

    internal fun isReasoningModel(model: String): Boolean {
        val normalized = model.trim().lowercase()
        val bare = normalized.substringAfterLast('/')
        return ((bare.startsWith("gpt-6") || bare.startsWith("gpt-5")) &&
            !bare.contains("chat")) ||
            bare.startsWith("o1") ||
            bare.startsWith("o3") ||
            bare.startsWith("o4")
    }

    fun buildChatCompletionsPayload(
        model: String,
        voiceTranscript: String,
        localDateTimeIso: String,
        base64Jpeg: String?,
        preferredMealSlot: MealSlot? = null,
        includeReasoningEffort: Boolean = isReasoningModel(model),
        maxCompletionTokens: Int? = DEFAULT_MAX_COMPLETION_TOKENS,
        useStrictJsonSchema: Boolean = true,
    ): JsonObject {
        val hasImage = !base64Jpeg.isNullOrBlank()
        val userPromptText = NutritionPromptSpec.buildUserPromptText(
            voiceTranscript = voiceTranscript,
            localDateTimeIso = localDateTimeIso,
            preferredMealSlot = preferredMealSlot,
            includeJsonFormatHint = !useStrictJsonSchema,
            hasImage = hasImage,
        )

        val userContent: JsonArray = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", userPromptText)
                }
            )
            if (hasImage) {
                add(
                    buildJsonObject {
                        put("type", "image_url")
                        put(
                            "image_url",
                            buildJsonObject {
                                put("url", "data:image/jpeg;base64,$base64Jpeg")
                            }
                        )
                    }
                )
            }
        }

        val responseFormat = if (useStrictJsonSchema) {
            buildJsonObject {
                put("type", "json_schema")
                put(
                    "json_schema",
                    buildJsonObject {
                        put("name", "nutrition_analysis")
                        put("strict", true)
                        put("schema", NutritionPromptSpec.buildStandardJsonSchema())
                    }
                )
            }
        } else {
            buildJsonObject {
                put("type", "json_object")
            }
        }

        return buildJsonObject {
            put("model", model)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "system")
                            put("content", NutritionPromptSpec.systemPrompt(hasImage = hasImage))
                        }
                    )
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", userContent)
                        }
                    )
                }
            )
            if (includeReasoningEffort) {
                put("reasoning_effort", "low")
            }
            if (maxCompletionTokens != null) {
                put("max_completion_tokens", maxCompletionTokens)
            }
            put("response_format", responseFormat)
        }
    }
}
