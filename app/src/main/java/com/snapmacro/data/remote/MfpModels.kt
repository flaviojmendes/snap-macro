package com.snapmacro.data.remote

import com.snapmacro.domain.model.MealSlot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

class MfpSessionExpiredException(
    val statusCode: Int = 401,
    message: String = "MyFitnessPal session expired or unauthorized (HTTP $statusCode).",
) : Exception(message)

class MfpApiException(
    val statusCode: Int,
    message: String,
) : Exception(message)

data class MfpMealInput(
    val mealName: String,
    val mealSlot: String,
    val dateIso: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val servings: Double = 1.0,
)

data class MfpLogResult(
    val foodId: String,
    val diaryEntryId: String?,
)

data class MfpDiaryEntry(
    val entryId: String,
    val foodId: String?,
    val description: String,
    val mealSlot: String,
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val servingDescription: String,
    val dateIso: String,
    val needsNutritionLookup: Boolean = false,
    val nutritionMultiplier: Double = 1.0,
)

data class MfpDiaryDay(
    val dateIso: String,
    val entries: List<MfpDiaryEntry>,
    val isAuthoritativeFoodList: Boolean,
)

internal data class ParsedMfpDiary(
    val foodEntries: List<MfpDiaryEntry>,
    val mealSummaries: List<MfpDiaryEntry>,
    val nextPageHref: String? = null,
)

internal data class ParsedMfpNutrition(
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val hasAnyValue: Boolean,
)

@Serializable
data class MfpCsrfResponse(
    val csrfToken: String? = null,
)

@Serializable
data class MfpAuthTokenResponse(
    @SerialName("access_token")
    val accessToken: String? = null,
    @SerialName("user_id")
    val userId: String? = null,
)

@Serializable
data class MfpServingSizeSpec(
    val value: Double,
    val unit: String,
    @SerialName("nutrition_multiplier")
    val nutritionMultiplier: Double,
)

@Serializable
data class MfpFoodV2Item(
    val id: String,
    val version: String? = null,
    val description: String? = null,
    @SerialName("serving_sizes")
    val servingSizes: List<MfpRawServingSize> = emptyList(),
)

@Serializable
data class MfpRawServingSize(
    val id: String? = null,
    val value: Double,
    val unit: String,
    @SerialName("nutrition_multiplier")
    val nutritionMultiplier: Double = 1.0,
    @SerialName("gram_weight")
    val gramWeight: Double? = null,
    val index: Int? = null,
)

@Serializable
data class MfpFoodsV2Response(
    val items: List<MfpFoodV2Item> = emptyList(),
)

@Serializable
data class MfpDiaryCreateResponse(
    val items: List<MfpDiaryCreatedItem> = emptyList(),
)

@Serializable
data class MfpDiaryCreatedItem(
    val id: String? = null,
)

/**
 * Exact request/response payload helpers ported from `src/mfp_mcp/server.py`.
 */
object MfpProtocol {
    const val DEFAULT_WEB_BASE_URL = "https://www.myfitnesspal.com"
    const val DEFAULT_API_BASE_URL = "https://api.myfitnesspal.com"
    const val MFP_CLIENT_ID = "mfp-main-js"
    const val ORIGIN = "https://www.myfitnesspal.com"
    const val REFERER = "https://www.myfitnesspal.com/food/diary"
    val VALID_MEALS = setOf("Breakfast", "Lunch", "Dinner", "Snacks")

    /**
     * Port of `_has_real_mfp_session` from `src/mfp_mcp/server.py`.
     * Pre-auth responses set CSRF cookies such as `__Host-next-auth.csrf-token`,
     * so we require `session-token` or `_mfp_session`.
     */
    fun hasRealMfpSessionCookie(cookieHeader: String): Boolean {
        if (cookieHeader.isBlank()) return false
        return cookieHeader.split(';')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim()
            }
            .any { name ->
                name.contains("session-token") || name == "_mfp_session"
            }
    }

    /**
     * Port of `_serving_sizes` from `src/mfp_mcp/server.py`.
     */
    fun buildServingSizes(amount: Double = 1.0, unit: String = "serving"): JsonArray {
        val amountDisplay = if (amount % 1.0 == 0.0) amount.toInt().toString() else amount.toString()
        return buildJsonArray {
            add(
                buildJsonObject {
                    put("value", amount)
                    put("unit", unit)
                    put("nutrition_multiplier", 1)
                    put("gram_weight", 1)
                    put("fraction", false)
                    put("index", 0)
                }
            )
            add(
                buildJsonObject {
                    put("value", 1)
                    put("unit", "container ($amountDisplay $unit ea.)")
                    put("nutrition_multiplier", 1)
                    put("gram_weight", 1)
                    put("fraction", false)
                    put("index", 1)
                }
            )
        }
    }

    /**
     * Port of `create_custom_food` payload construction from `src/mfp_mcp/server.py`.
     * - `carbs` maps to `carbohydrates`
     * - `country_code` defaults to `"NL"`
     * - `user_id` is deliberately omitted
     * - Unset optional nutrients (fiber, sodium, etc.) are omitted rather than sent as 0
     */
    fun buildCreateCustomFoodPayload(
        description: String,
        calories: Int,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        brandName: String = "Generic",
        servingAmount: Double = 1.0,
        servingUnit: String = "serving",
        countryCode: String = "NL",
        isPublic: Boolean = false,
    ): JsonObject {
        val nutrition = buildJsonObject {
            put(
                "energy",
                buildJsonObject {
                    put("unit", "calories")
                    put("value", calories)
                }
            )
            put("grams", 1)
            put("fat", fatG)
            put("carbohydrates", carbsG)
            put("protein", proteinG)
        }

        val item = buildJsonObject {
            put("description", description)
            put("brand_name", brandName.ifBlank { "Generic" })
            put("public", isPublic)
            put("type", "food")
            put("nutritional_contents", nutrition)
            put("serving_sizes", buildServingSizes(servingAmount, servingUnit))
            put("country_code", countryCode.ifBlank { "NL" })
        }

        return buildJsonObject {
            put("item", item)
        }
    }

    /**
     * Port of `select_serving_size` from `src/mfp_mcp/server.py`.
     * The diary API rejects any field beyond `value`, `unit`, and `nutrition_multiplier`.
     */
    fun selectServingSize(
        servingSizes: List<MfpRawServingSize>,
        preferredUnit: String? = null,
    ): MfpServingSizeSpec {
        if (servingSizes.isEmpty()) {
            throw MfpApiException(500, "Food has no serving sizes")
        }
        var chosen = servingSizes.first()
        if (!preferredUnit.isNullOrBlank()) {
            val wanted = preferredUnit.trim().lowercase()
            val exact = servingSizes.filter { it.unit.lowercase() == wanted }
            val substring = servingSizes.filter { wanted in it.unit.lowercase() }
            val candidates = exact.ifEmpty { substring }
            if (candidates.isNotEmpty()) {
                chosen = candidates.firstOrNull { it.value == 1.0 } ?: candidates.first()
            }
        }
        return MfpServingSizeSpec(
            value = chosen.value,
            unit = chosen.unit,
            nutritionMultiplier = chosen.nutritionMultiplier,
        )
    }

    /**
     * Port of `add_food_to_diary` JSON payload from `src/mfp_mcp/server.py`.
     */
    fun buildAddDiaryEntryPayload(
        dateIso: String,
        mealName: String,
        servings: Double,
        foodId: String,
        foodVersion: String,
        servingSize: MfpServingSizeSpec,
    ): JsonObject {
        val entry = buildJsonObject {
            put("type", "food_entry")
            put("date", dateIso)
            put("meal_name", mealName)
            put("servings", servings)
            put(
                "food",
                buildJsonObject {
                    put("id", foodId)
                    put("version", foodVersion)
                }
            )
            put(
                "serving_size",
                buildJsonObject {
                    put("value", servingSize.value)
                    put("unit", servingSize.unit)
                    put("nutrition_multiplier", servingSize.nutritionMultiplier)
                }
            )
        }
        return buildJsonObject {
            put("items", buildJsonArray { add(entry) })
        }
    }

    /**
     * Port of `create_custom_food` response ID extraction (`[{id: ...}]` or `{"item": {id: ...}}`).
     */
    fun extractCreatedFoodId(element: JsonElement): String? {
        return when (element) {
            is JsonArray -> {
                val first = element.firstOrNull() as? JsonObject ?: return null
                first["id"]?.jsonPrimitive?.content
            }
            is JsonObject -> {
                val itemObj = element["item"] as? JsonObject ?: element
                itemObj["id"]?.jsonPrimitive?.content
            }
            else -> null
        }
    }

    fun extractCreatedFoodVersion(element: JsonElement): String? {
        val obj = when (element) {
            is JsonArray -> element.firstOrNull() as? JsonObject
            is JsonObject -> (element["item"] as? JsonObject) ?: element
            else -> null
        } ?: return null
        return obj["version"]?.jsonPrimitive?.content
    }

    /**
     * Port of `_api_error_detail` from `src/mfp_mcp/server.py`.
     */
    fun extractApiErrorDetail(rawBody: String, json: Json): String {
        if (rawBody.isBlank()) return ""
        val parsed = runCatching { json.parseToJsonElement(rawBody) }.getOrNull() ?: return ""
        val obj = parsed as? JsonObject ?: return ""
        val errorDesc = (obj["error_description"] as? JsonPrimitive)?.content
        if (!errorDesc.isNullOrBlank()) return errorDesc
        val itemError = ((obj["error_details"] as? JsonObject)?.get("item_error") as? JsonPrimitive)?.content
        if (!itemError.isNullOrBlank()) return itemError
        val err = (obj["error"] as? JsonPrimitive)?.content
        return err.orEmpty()
    }

    fun normalizeMealName(raw: String): String {
        val normalized = raw.trim().lowercase().replaceFirstChar { it.uppercase() }
        val resolved = if (normalized == "Snack") "Snacks" else normalized
        if (resolved !in VALID_MEALS) {
            throw IllegalArgumentException("Invalid meal '$raw'. Expected one of: ${VALID_MEALS.joinToString(", ")}")
        }
        return resolved
    }

    fun normalizeMealSlotLenient(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return MealSlot.SNACKS.apiName
        return MealSlot.fromApiName(trimmed).apiName
    }

    internal fun parseNutritionObject(
        obj: JsonObject?,
        multiplier: Double = 1.0,
    ): ParsedMfpNutrition {
        if (obj == null) {
            return ParsedMfpNutrition(0, 0.0, 0.0, 0.0, hasAnyValue = false)
        }
        val safeMultiplier = if (multiplier.isFinite() && multiplier > 0.0) multiplier else 1.0
        val energyKcal = parseEnergyKcal(obj["energy"]) ?: parseNumericElement(obj["calories"])
        val protein = parseNumericElement(obj["protein"])
        val carbs = parseNumericElement(obj["carbohydrates"]) ?: parseNumericElement(obj["carbs"])
        val fat = parseNumericElement(obj["fat"])

        val hasAny = energyKcal != null || protein != null || carbs != null || fat != null
        return ParsedMfpNutrition(
            calories = ((energyKcal ?: 0.0) * safeMultiplier).roundToInt().coerceAtLeast(0),
            proteinG = ((protein ?: 0.0) * safeMultiplier).coerceAtLeast(0.0),
            carbsG = ((carbs ?: 0.0) * safeMultiplier).coerceAtLeast(0.0),
            fatG = ((fat ?: 0.0) * safeMultiplier).coerceAtLeast(0.0),
            hasAnyValue = hasAny,
        )
    }

    internal fun parseDiaryResponse(
        rawBody: String,
        dateIso: String,
        json: Json,
    ): ParsedMfpDiary {
        val root = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()
            ?: return ParsedMfpDiary(emptyList(), emptyList(), null)

        val nextHref = ((root["_links"] as? JsonObject)?.get("next") as? JsonObject)
            ?.get("href")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

        val items = (root["items"] as? JsonArray) ?: JsonArray(emptyList())
        val foodEntries = mutableListOf<MfpDiaryEntry>()
        val mealSummaries = mutableListOf<MfpDiaryEntry>()

        items.forEachIndexed { index, element ->
            val obj = element as? JsonObject ?: return@forEachIndexed
            val itemDate = obj["date"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (itemDate.isNotEmpty() && itemDate != dateIso) return@forEachIndexed

            val type = obj["type"]?.jsonPrimitive?.content?.trim()?.lowercase().orEmpty()
            when (type) {
                "food_entry", "food", "quick_add", "quick_add_entry" -> {
                    parseFoodEntryItem(obj, dateIso, index, type)?.let { foodEntries.add(it) }
                }
                "diary_meal" -> {
                    parseDiaryMealSummaryItem(obj, dateIso, index)?.let { mealSummaries.add(it) }
                }
            }
        }

        return ParsedMfpDiary(
            foodEntries = foodEntries,
            mealSummaries = mealSummaries,
            nextPageHref = nextHref,
        )
    }

    internal fun parseFoodNutritionMap(rawBody: String, json: Json): Map<String, ParsedMfpNutrition> {
        val root = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()
            ?: return emptyMap()
        val items = (root["items"] as? JsonArray) ?: return emptyMap()
        val map = mutableMapOf<String, ParsedMfpNutrition>()
        for (el in items) {
            val obj = el as? JsonObject ?: continue
            val id = obj["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: continue
            val nutritionObj = obj["nutritional_contents"] as? JsonObject ?: continue
            val parsed = parseNutritionObject(nutritionObj, multiplier = 1.0)
            if (parsed.hasAnyValue) {
                map[id] = parsed
            }
        }
        return map
    }

    private fun parseFoodEntryItem(
        obj: JsonObject,
        dateIso: String,
        index: Int,
        type: String,
    ): MfpDiaryEntry? {
        val foodObj = (obj["food"] as? JsonObject) ?: (obj["food_item"] as? JsonObject)
        val foodId = foodObj?.get("id")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val rawMealName = obj["meal_name"]?.jsonPrimitive?.content
            ?: obj["diary_meal"]?.jsonPrimitive?.content
        val mealSlot = normalizeMealSlotLenient(rawMealName)

        val baseDesc = foodObj?.get("description")?.jsonPrimitive?.content?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: obj["description"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: if (type.contains("quick_add")) "Quick Added Calories" else mealSlot

        val brand = (foodObj?.get("brand_name") ?: foodObj?.get("brand"))
            ?.jsonPrimitive?.content?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Generic", ignoreCase = true) }

        val fullName = if (brand != null && !baseDesc.contains(brand, ignoreCase = true)) {
            "$baseDesc ($brand)"
        } else {
            baseDesc
        }

        val servings = (obj["servings"] ?: obj["number_of_servings"])
            ?.jsonPrimitive?.doubleOrNull
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: 1.0

        val servingSizeObj = obj["serving_size"] as? JsonObject
        val servingUnit = servingSizeObj?.get("unit")?.jsonPrimitive?.content?.trim().orEmpty()
        val servingValue = (servingSizeObj?.get("value") ?: servingSizeObj?.get("amount"))
            ?.jsonPrimitive?.doubleOrNull
        val servingMultiplier = servingSizeObj?.get("nutrition_multiplier")
            ?.jsonPrimitive?.doubleOrNull
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?: 1.0
        val totalMultiplier = servings * servingMultiplier

        val topNutrition = parseNutritionObject(obj["nutritional_contents"] as? JsonObject, multiplier = 1.0)
        val foodNutrition = parseNutritionObject(
            foodObj?.get("nutritional_contents") as? JsonObject,
            multiplier = totalMultiplier,
        )
        val topLevelCaloriesOnly = parseNumericElement(obj["calories"])

        val resolvedNutrition = when {
            topNutrition.hasAnyValue -> topNutrition
            foodNutrition.hasAnyValue -> foodNutrition
            topLevelCaloriesOnly != null -> ParsedMfpNutrition(
                calories = topLevelCaloriesOnly.roundToInt().coerceAtLeast(0),
                proteinG = 0.0,
                carbsG = 0.0,
                fatG = 0.0,
                hasAnyValue = true,
            )
            else -> ParsedMfpNutrition(0, 0.0, 0.0, 0.0, hasAnyValue = false)
        }

        val entryId = obj["id"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: "mfp-food-$dateIso-$mealSlot-$index-${fullName.hashCode()}"

        val servingNote = buildServingDescription(servings, servingValue, servingUnit)

        return MfpDiaryEntry(
            entryId = entryId,
            foodId = foodId,
            description = fullName,
            mealSlot = mealSlot,
            calories = resolvedNutrition.calories,
            proteinG = resolvedNutrition.proteinG,
            carbsG = resolvedNutrition.carbsG,
            fatG = resolvedNutrition.fatG,
            servingDescription = servingNote,
            dateIso = dateIso,
            needsNutritionLookup = !resolvedNutrition.hasAnyValue && foodId != null,
            nutritionMultiplier = totalMultiplier,
        )
    }

    private fun parseDiaryMealSummaryItem(
        obj: JsonObject,
        dateIso: String,
        index: Int,
    ): MfpDiaryEntry? {
        val rawMealName = obj["diary_meal"]?.jsonPrimitive?.content
            ?: obj["meal_name"]?.jsonPrimitive?.content
            ?: return null
        val mealSlot = normalizeMealSlotLenient(rawMealName)
        val nutrition = parseNutritionObject(obj["nutritional_contents"] as? JsonObject, multiplier = 1.0)
        if (!nutrition.hasAnyValue || (nutrition.calories == 0 && nutrition.proteinG == 0.0 && nutrition.carbsG == 0.0 && nutrition.fatG == 0.0)) {
            return null
        }
        val entryId = obj["id"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: "mfp-meal-$dateIso-$mealSlot-$index"
        return MfpDiaryEntry(
            entryId = entryId,
            foodId = null,
            description = "$mealSlot (MyFitnessPal)",
            mealSlot = mealSlot,
            calories = nutrition.calories,
            proteinG = nutrition.proteinG,
            carbsG = nutrition.carbsG,
            fatG = nutrition.fatG,
            servingDescription = "Synced from MyFitnessPal",
            dateIso = dateIso,
        )
    }

    private fun buildServingDescription(
        servings: Double,
        servingValue: Double?,
        servingUnit: String,
    ): String {
        if (servingUnit.isBlank()) return "Synced from MyFitnessPal"
        val qty = if (servingValue != null && servingValue > 0.0) servings * servingValue else servings
        val qtyText = if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(java.util.Locale.US, "%.1f", qty)
        return "$qtyText $servingUnit • MyFitnessPal"
    }

    private fun parseEnergyKcal(element: JsonElement?): Double? {
        if (element == null) return null
        return when (element) {
            is JsonPrimitive -> element.doubleOrNull
            is JsonObject -> {
                val raw = element["value"]?.jsonPrimitive?.doubleOrNull ?: return null
                val unit = element["unit"]?.jsonPrimitive?.content?.lowercase().orEmpty()
                if (unit.contains("kj") || unit.contains("kilojoule")) raw / 4.184 else raw
            }
            else -> null
        }
    }

    private fun parseNumericElement(element: JsonElement?): Double? {
        if (element == null) return null
        return when (element) {
            is JsonPrimitive -> element.doubleOrNull
            is JsonObject -> element["value"]?.jsonPrimitive?.doubleOrNull
            else -> null
        }
    }
}
