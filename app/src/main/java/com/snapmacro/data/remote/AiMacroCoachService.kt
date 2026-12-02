package com.snapmacro.data.remote

import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MacroCoachRecommendation
import com.snapmacro.domain.model.MacroCoachResponse
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.RemainingMacroBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
import kotlin.math.max
import kotlin.math.roundToInt

class AiMacroCoachService(
    private val httpClient: OkHttpClient,
    private val onDeviceBackend: OnDeviceNanoBackend = MlKitGeminiNanoBackend(),
    private val json: Json = OpenAiNutritionService.defaultJson,
    private val openAiBaseUrlOverride: String? = null,
    private val geminiBaseUrlOverride: String? = null,
    private val anthropicBaseUrlOverride: String? = null,
) {

    suspend fun suggestMeals(
        settings: AppSettingsState,
        budget: RemainingMacroBudget,
        optionImagesJpeg: List<ByteArray> = emptyList(),
        userPrompt: String = "",
        preferredMealSlot: MealSlot? = null,
        eatenMealNames: List<String> = emptyList(),
        localDateTimeIso: String = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
    ): MacroCoachResponse = withContext(Dispatchers.IO) {
        val validImages = optionImagesJpeg.filter { it.isNotEmpty() }.take(MAX_OPTION_IMAGES)
        val systemPrompt = buildSystemPrompt(hasImages = validImages.isNotEmpty())
        val promptText = buildUserPrompt(
            budget = budget,
            imageCount = validImages.size,
            userPrompt = userPrompt,
            preferredMealSlot = preferredMealSlot,
            eatenMealNames = eatenMealNames,
            localDateTimeIso = localDateTimeIso,
        )

        val provider = settings.aiProvider
        val apiKey = settings.apiKeyFor(provider).trim()
        val model = settings.modelFor(provider).trim().ifBlank { provider.defaultModel }

        val rawJsonText = when (provider) {
            AiProvider.GEMINI -> callGemini(
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = promptText,
                images = validImages,
            )
            AiProvider.OPENAI -> callOpenAiCompatible(
                baseUrl = openAiBaseUrlOverride ?: AiProvider.OPENAI.defaultBaseUrl,
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = promptText,
                images = validImages,
            )
            AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(
                baseUrl = openAiBaseUrlOverride ?: settings.customBaseUrl.ifBlank { provider.defaultBaseUrl },
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = promptText,
                images = validImages,
            )
            AiProvider.ANTHROPIC -> callAnthropic(
                apiKey = apiKey,
                model = model,
                systemPrompt = systemPrompt,
                userPrompt = promptText,
                images = validImages,
            )
            AiProvider.ON_DEVICE_NANO -> {
                onDeviceBackend.generateMealJson(
                    jpegBytes = validImages.firstOrNull(),
                    systemPrompt = systemPrompt,
                    userPrompt = promptText,
                )
            }
        }

        parseAndNormalize(rawJsonText, preferredMealSlot)
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        images: List<ByteArray>,
    ): String {
        if (apiKey.isBlank()) {
            throw AiApiException(401, "Gemini API key is not configured. Add it in Settings.")
        }
        val cleanModel = model.removePrefix("models/").ifBlank { AiProvider.GEMINI.defaultModel }
        val encodedModel = URLEncoder.encode(cleanModel, StandardCharsets.UTF_8.name())
        val baseUrl = (geminiBaseUrlOverride ?: AiProvider.GEMINI.defaultBaseUrl).trimEnd('/')

        val payload = buildJsonObject {
            put(
                "system_instruction",
                buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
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
                                    add(buildJsonObject { put("text", userPrompt) })
                                    images.forEach { bytes ->
                                        add(
                                            buildJsonObject {
                                                put(
                                                    "inline_data",
                                                    buildJsonObject {
                                                        put("mime_type", "image/jpeg")
                                                        put("data", Base64.getEncoder().encodeToString(bytes))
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
                    put("temperature", 0.35)
                }
            )
        }

        val request = Request.Builder()
            .url("$baseUrl/v1beta/models/$encodedModel:generateContent")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching {
                    json.decodeFromString(CoachGeminiResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(response.code, msg ?: "Gemini Macro Coach failed (HTTP ${response.code})")
            }
            val parsed = json.decodeFromString(CoachGeminiResponse.serializer(), rawBody)
            val parts = parsed.candidates.firstOrNull()?.content?.parts.orEmpty()
            val text = parts
                .filter { it.thought != true }
                .mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .joinToString("\n")
                .ifBlank {
                    parts.mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }.joinToString("\n")
                }
            if (text.isBlank()) {
                throw AiApiException(response.code, "Gemini returned an empty recommendation.")
            }
            return text
        }
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        images: List<ByteArray>,
    ): String {
        if (apiKey.isBlank()) {
            throw AiApiException(401, "API key is not configured. Add it in Settings.")
        }
        val endpoint = resolveChatCompletionsUrl(baseUrl)
        val payload = buildJsonObject {
            put("model", model)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        }
                    )
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", "text")
                                            put("text", userPrompt)
                                        }
                                    )
                                    images.forEach { bytes ->
                                        val b64 = Base64.getEncoder().encodeToString(bytes)
                                        add(
                                            buildJsonObject {
                                                put("type", "image_url")
                                                put(
                                                    "image_url",
                                                    buildJsonObject {
                                                        put("url", "data:image/jpeg;base64,$b64")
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
            put("response_format", buildJsonObject { put("type", "json_object") })
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching {
                    json.decodeFromString(CoachOpenAiResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(response.code, msg ?: "AI Macro Coach failed (HTTP ${response.code})")
            }
            val parsed = json.decodeFromString(CoachOpenAiResponse.serializer(), rawBody)
            val content = parsed.choices.firstOrNull()?.message?.content.orEmpty().trim()
            if (content.isBlank()) {
                throw AiApiException(response.code, "AI returned an empty recommendation.")
            }
            return content
        }
    }

    private fun callAnthropic(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        images: List<ByteArray>,
    ): String {
        if (apiKey.isBlank()) {
            throw AiApiException(401, "Anthropic API key is not configured. Add it in Settings.")
        }
        val baseUrl = (anthropicBaseUrlOverride ?: AiProvider.ANTHROPIC.defaultBaseUrl).trimEnd('/')
        val payload = buildJsonObject {
            put("model", model)
            put("max_tokens", 1400)
            put("system", systemPrompt)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "content",
                                buildJsonArray {
                                    images.forEach { bytes ->
                                        add(
                                            buildJsonObject {
                                                put("type", "image")
                                                put(
                                                    "source",
                                                    buildJsonObject {
                                                        put("type", "base64")
                                                        put("media_type", "image/jpeg")
                                                        put("data", Base64.getEncoder().encodeToString(bytes))
                                                    }
                                                )
                                            }
                                        )
                                    }
                                    add(
                                        buildJsonObject {
                                            put("type", "text")
                                            put("text", userPrompt)
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
        }

        val request = Request.Builder()
            .url("$baseUrl/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching {
                    json.decodeFromString(CoachAnthropicResponse.serializer(), rawBody).error?.message
                }.getOrNull()
                throw AiApiException(response.code, msg ?: "Claude Macro Coach failed (HTTP ${response.code})")
            }
            val parsed = json.decodeFromString(CoachAnthropicResponse.serializer(), rawBody)
            val text = parsed.content
                .filter { it.type == "text" && !it.text.isNullOrBlank() }
                .joinToString("\n") { it.text.orEmpty() }
            if (text.isBlank()) {
                throw AiApiException(response.code, "Claude returned an empty recommendation.")
            }
            return text
        }
    }

    internal fun parseAndNormalize(
        rawText: String,
        preferredMealSlot: MealSlot?,
    ): MacroCoachResponse {
        val cleaned = NutritionPromptSpec.extractJsonObject(rawText)
        val decoded = runCatching {
            json.decodeFromString(MacroCoachResponse.serializer(), cleaned)
        }.getOrElse { ex ->
            throw AiApiException(200, "Could not read Macro Coach response: ${ex.message}")
        }

        val normalizedRecs = decoded.recommendations
            .filter { it.mealName.isNotBlank() }
            .take(4)
            .mapIndexed { index, rec ->
                MacroCoachRecommendation(
                    rank = index + 1,
                    badge = rec.badge.trim().ifBlank {
                        if (index == 0) "Best Fit" else "Option ${index + 1}"
                    },
                    mealName = rec.mealName.trim(),
                    mealSlot = preferredMealSlot?.apiName ?: rec.resolvedMealSlot().apiName,
                    calories = max(0, rec.calories),
                    proteinG = max(0.0, rec.proteinG),
                    carbsG = max(0.0, rec.carbsG),
                    fatG = max(0.0, rec.fatG),
                    whyItFits = rec.whyItFits.trim(),
                    portionTip = rec.portionTip.trim(),
                )
            }

        if (normalizedRecs.isEmpty()) {
            throw AiApiException(200, "Macro Coach returned no meal recommendations. Try again with a short prompt.")
        }

        return MacroCoachResponse(
            summary = decoded.summary.trim().ifBlank {
                "Here are the best options for your remaining macros today."
            },
            recommendations = normalizedRecs,
        )
    }

    private fun buildSystemPrompt(hasImages: Boolean): String = buildString {
        appendLine("You are BiteLog Macro Coach — an expert sports nutritionist helping the user pick their next meal based on their EXACT remaining daily calorie and macro budget.")
        if (hasImages) {
            appendLine("The user attached one or more photos of available options (e.g., restaurant menus, dishes, fridge/pantry items, or food packages).")
            appendLine("1. Identify the concrete food options visible across the attached photo(s) and compare them directly against the user's remaining calories, protein, carbs, and fat.")
            appendLine("2. Rank the top 2 to 4 best options from BEST fit (#1) to backup picks. Prioritize hitting remaining protein without blowing past remaining calories.")
            appendLine("3. In 'why_it_fits', explicitly explain why this pick wins (and how it compares to other visible options if multiple options are shown).")
            appendLine("4. In 'portion_tip', give one crisp actionable tweak (e.g. 'Sauce on the side saves ~120 kcal' or 'Eat 3/4 portion to stay under budget').")
        } else {
            appendLine("No photo was attached. Suggest 3 realistic, easy-to-make or easy-to-order meal/snack options tailored to the user's remaining macros and preferences.")
            appendLine("1. Rank 3 practical, distinct options from BEST fit (#1) to lighter/alternative picks.")
            appendLine("2. Prioritize hitting remaining protein within the remaining calorie budget. If calories are already at or over target, suggest ultra-light high-protein or recovery options and note the budget honestly.")
            appendLine("3. Keep meal_name concise and directly loggable in MyFitnessPal.")
        }
        appendLine("Match the language of the user's prompt if they write in a non-English language (e.g., Portuguese), otherwise reply in concise, friendly English.")
        appendLine("Return ONLY valid JSON matching the exact schema below with no markdown fences or extra text.")
    }

    private fun buildUserPrompt(
        budget: RemainingMacroBudget,
        imageCount: Int,
        userPrompt: String,
        preferredMealSlot: MealSlot?,
        eatenMealNames: List<String>,
        localDateTimeIso: String,
    ): String = buildString {
        appendLine("Current local date/time: $localDateTimeIso")
        appendLine(
            "Daily Goals: ${budget.calorieGoal} kcal | Protein ${budget.proteinGoalG}g | Carbs ${budget.carbsGoalG}g | Fat ${budget.fatGoalG}g"
        )
        appendLine(
            "Already Eaten Today: ${budget.caloriesEaten} kcal | Protein ${budget.proteinEatenG.roundToInt()}g | Carbs ${budget.carbsEatenG.roundToInt()}g | Fat ${budget.fatEatenG.roundToInt()}g"
        )
        appendLine(
            "REMAINING BUDGET: ${budget.caloriesLeft} kcal | Protein ${budget.proteinLeftG.roundToInt()}g | Carbs ${budget.carbsLeftG.roundToInt()}g | Fat ${budget.fatLeftG.roundToInt()}g"
        )
        if (eatenMealNames.isNotEmpty()) {
            appendLine("Meals already logged today: ${eatenMealNames.take(8).joinToString(", ")}")
        }
        if (preferredMealSlot != null) {
            appendLine("Target meal_slot: \"${preferredMealSlot.apiName}\"")
        }
        if (imageCount > 0) {
            appendLine("Attached option photos: $imageCount photo(s) showing available food/menu/fridge options.")
        }
        if (userPrompt.isNotBlank()) {
            appendLine("User note / craving / question: \"${userPrompt.trim()}\"")
        } else if (imageCount > 0) {
            appendLine("User request: Compare the options in my photo(s) and recommend the best fit for my remaining macros.")
        } else {
            appendLine("User request: Suggest 3 great meal or snack ideas that fit my remaining macros.")
        }
        appendLine()
        append(
            """
            Return ONLY a JSON object with exact keys:
            {
              "summary": "1-2 concise sentences summarizing the strategy or winning pick.",
              "recommendations": [
                {
                  "rank": 1,
                  "badge": "Best Fit",
                  "meal_name": "Concise meal title",
                  "meal_slot": "Breakfast|Lunch|Dinner|Snacks",
                  "calories": 480,
                  "protein_g": 42.0,
                  "carbs_g": 38.0,
                  "fat_g": 14.0,
                  "why_it_fits": "Short explanation of macro fit or comparison against other options.",
                  "portion_tip": "Optional quick tip to dial in portions."
                }
              ]
            }
            """.trimIndent()
        )
    }

    private fun resolveChatCompletionsUrl(rawBase: String): String {
        val trimmed = rawBase.trim().trimEnd('/')
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }

    @Serializable
    private data class CoachGeminiResponse(
        val candidates: List<CoachGeminiCandidate> = emptyList(),
        val error: CoachErrorDetail? = null,
    )

    @Serializable
    private data class CoachGeminiCandidate(
        val content: CoachGeminiContent? = null,
    )

    @Serializable
    private data class CoachGeminiContent(
        val parts: List<CoachGeminiPart> = emptyList(),
    )

    @Serializable
    private data class CoachGeminiPart(
        val text: String? = null,
        val thought: Boolean? = null,
    )

    @Serializable
    private data class CoachOpenAiResponse(
        val choices: List<CoachOpenAiChoice> = emptyList(),
        val error: CoachErrorDetail? = null,
    )

    @Serializable
    private data class CoachOpenAiChoice(
        val message: CoachOpenAiMessage? = null,
    )

    @Serializable
    private data class CoachOpenAiMessage(
        val content: String? = null,
    )

    @Serializable
    private data class CoachAnthropicResponse(
        val content: List<CoachAnthropicBlock> = emptyList(),
        val error: CoachErrorDetail? = null,
    )

    @Serializable
    private data class CoachAnthropicBlock(
        val type: String? = null,
        val text: String? = null,
    )

    @Serializable
    private data class CoachErrorDetail(
        val message: String? = null,
    )

    companion object {
        const val MAX_OPTION_IMAGES = 4
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
