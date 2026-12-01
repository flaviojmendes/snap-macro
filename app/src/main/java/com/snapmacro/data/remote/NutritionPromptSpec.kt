package com.snapmacro.data.remote

import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.max

open class AiApiException(
    val statusCode: Int,
    message: String,
) : Exception(message)

internal object NutritionPromptSpec {

    val SYSTEM_PROMPT = """
        You are an expert registered dietitian and clinical nutritionist analyzing meal photos paired with the user's spoken meal description.
        Rules:
        1. Treat the user's spoken description as authoritative for exact ingredient identities, quantities, brands, and items that may not be fully visible.
        2. Use the photo to estimate portion sizes (volume, weight, counts), cooking preparation methods (fried, grilled, sautéed, dressed), and hidden calories such as cooking oils, butter, sauces, cheese, or spreads.
        3. Combine both sources into accurate total meal calories and macronutrients (protein_g, carbs_g, fat_g in grams).
        4. Infer the most appropriate MyFitnessPal meal_slot ("Breakfast", "Lunch", "Dinner", or "Snacks") based on the meal type and the provided current local date/time.
        5. Keep meal_name concise and descriptive (matching the language of the user's note if provided, otherwise clear English).
        6. In notes, briefly summarize the key portion and hidden-fat assumptions.
    """.trimIndent()

    fun buildUserPromptText(
        voiceTranscript: String,
        localDateTimeIso: String,
        preferredMealSlot: MealSlot? = null,
        includeJsonFormatHint: Boolean = false,
    ): String = buildString {
        append("Current local date/time: ")
        append(localDateTimeIso)
        append("\n")
        if (preferredMealSlot != null) {
            append("User-selected meal_slot: \"")
            append(preferredMealSlot.apiName)
            append("\". Return this exact meal_slot.\n")
        }
        if (voiceTranscript.isNotBlank()) {
            append("User spoken meal description: \"")
            append(voiceTranscript.trim())
            append("\"")
        } else {
            append("No spoken description was provided. Estimate the meal solely from the photo and current local date/time.")
        }
        if (includeJsonFormatHint) {
            append(
                "\nReturn ONLY a valid JSON object with exact keys: " +
                    "meal_name (string), meal_slot (\"Breakfast\"|\"Lunch\"|\"Dinner\"|\"Snacks\"), " +
                    "calories (integer), protein_g (number), carbs_g (number), fat_g (number), notes (string)."
            )
        }
    }

    fun buildStandardJsonSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put(
            "properties",
            buildJsonObject {
                put("meal_name", buildJsonObject { put("type", "string") })
                put(
                    "meal_slot",
                    buildJsonObject {
                        put("type", "string")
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
                put("calories", buildJsonObject { put("type", "integer") })
                put("protein_g", buildJsonObject { put("type", "number") })
                put("carbs_g", buildJsonObject { put("type", "number") })
                put("fat_g", buildJsonObject { put("type", "number") })
                put("notes", buildJsonObject { put("type", "string") })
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
        put("additionalProperties", false)
    }

    fun stripMarkdownJsonFence(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val closingFence = trimmed.lastIndexOf("```")
        if (firstNewline <= 0 || closingFence <= firstNewline) return trimmed
        return trimmed.substring(firstNewline + 1, closingFence).trim()
    }

    fun extractJsonObject(raw: String?): String {
        val unfenced = stripMarkdownJsonFence(raw)
        if (unfenced.startsWith("{") && unfenced.endsWith("}")) return unfenced
        val start = unfenced.indexOf('{')
        val end = unfenced.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return unfenced.substring(start, end + 1).trim()
        }
        return unfenced
    }

    fun normalizeAnalysis(
        analysis: NutritionAnalysis,
        preferredMealSlot: MealSlot?,
    ): NutritionAnalysis = analysis.copy(
        mealName = analysis.mealName.trim().ifBlank { "Meal" },
        mealSlot = preferredMealSlot?.apiName ?: analysis.resolvedMealSlot().apiName,
        calories = max(0, analysis.calories),
        proteinG = max(0.0, analysis.proteinG),
        carbsG = max(0.0, analysis.carbsG),
        fatG = max(0.0, analysis.fatG),
        notes = analysis.notes.trim(),
    )
}
