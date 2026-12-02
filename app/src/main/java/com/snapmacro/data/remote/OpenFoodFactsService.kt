package com.snapmacro.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import kotlin.math.roundToInt

enum class BarcodeServingBasis {
    PER_SERVING,
    PER_100G,
}

data class BarcodeMacroValues(
    val calories: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
)

data class BarcodeProduct(
    val barcode: String,
    val name: String,
    val brand: String? = null,
    val servingSizeLabel: String? = null,
    val servingQuantityG: Double? = null,
    val perServingCalories: Double? = null,
    val perServingProteinG: Double? = null,
    val perServingCarbsG: Double? = null,
    val perServingFatG: Double? = null,
    val per100gCalories: Double? = null,
    val per100gProteinG: Double? = null,
    val per100gCarbsG: Double? = null,
    val per100gFatG: Double? = null,
) {
    val displayTitle: String
        get() {
            val cleanBrand = brand?.trim()?.takeIf { it.isNotBlank() }
            return if (cleanBrand != null && !name.contains(cleanBrand, ignoreCase = true)) {
                "$name ($cleanBrand)"
            } else {
                name
            }
        }

    val hasServingOption: Boolean
        get() = perServingCalories != null || (per100gCalories != null && servingQuantityG != null && servingQuantityG > 0.0)

    val hasPer100gOption: Boolean
        get() = per100gCalories != null

    val defaultBasis: BarcodeServingBasis
        get() = if (hasServingOption) BarcodeServingBasis.PER_SERVING else BarcodeServingBasis.PER_100G

    fun basisLabel(basis: BarcodeServingBasis): String = when (basis) {
        BarcodeServingBasis.PER_SERVING -> {
            servingSizeLabel?.takeIf { it.isNotBlank() }
                ?: servingQuantityG?.let { qty ->
                    val formatted = if (qty % 1.0 == 0.0) "${qty.toInt()}g" else "${String.format(Locale.US, "%.1f", qty)}g"
                    "1 serving ($formatted)"
                }
                ?: "1 serving"
        }
        BarcodeServingBasis.PER_100G -> "100g"
    }

    fun calculateMacros(
        basis: BarcodeServingBasis,
        servingsMultiplier: Double,
    ): BarcodeMacroValues {
        val mult = if (servingsMultiplier.isFinite() && servingsMultiplier >= 0.0) servingsMultiplier else 1.0
        val effectiveBasis = when {
            basis == BarcodeServingBasis.PER_SERVING && hasServingOption -> BarcodeServingBasis.PER_SERVING
            basis == BarcodeServingBasis.PER_100G && hasPer100gOption -> BarcodeServingBasis.PER_100G
            else -> defaultBasis
        }

        val baseCal: Double
        val baseP: Double
        val baseC: Double
        val baseF: Double

        if (effectiveBasis == BarcodeServingBasis.PER_SERVING) {
            if (perServingCalories != null) {
                baseCal = perServingCalories
                baseP = perServingProteinG ?: scaleFrom100g(per100gProteinG)
                baseC = perServingCarbsG ?: scaleFrom100g(per100gCarbsG)
                baseF = perServingFatG ?: scaleFrom100g(per100gFatG)
            } else {
                baseCal = scaleFrom100g(per100gCalories)
                baseP = scaleFrom100g(per100gProteinG)
                baseC = scaleFrom100g(per100gCarbsG)
                baseF = scaleFrom100g(per100gFatG)
            }
        } else {
            baseCal = per100gCalories ?: 0.0
            baseP = per100gProteinG ?: 0.0
            baseC = per100gCarbsG ?: 0.0
            baseF = per100gFatG ?: 0.0
        }

        return BarcodeMacroValues(
            calories = (baseCal * mult).roundToInt().coerceAtLeast(0),
            proteinG = (baseP * mult).coerceAtLeast(0.0),
            carbsG = (baseC * mult).coerceAtLeast(0.0),
            fatG = (baseF * mult).coerceAtLeast(0.0),
        )
    }

    private fun scaleFrom100g(per100g: Double?): Double {
        val v = per100g ?: return 0.0
        val g = servingQuantityG?.takeIf { it > 0.0 } ?: return 0.0
        return v * (g / 100.0)
    }
}

sealed interface BarcodeLookupResult {
    data class Found(val product: BarcodeProduct) : BarcodeLookupResult
    data class NotFound(val barcode: String) : BarcodeLookupResult
}

class OpenFoodFactsService(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val json: Json = OpenAiNutritionService.defaultJson,
) {

    suspend fun lookupBarcode(rawBarcode: String): BarcodeLookupResult = withContext(Dispatchers.IO) {
        val cleanCode = rawBarcode.trim().filter { it.isDigit() || it.isLetter() }
        if (cleanCode.length < 4) {
            throw IllegalArgumentException("Invalid barcode: '$rawBarcode'")
        }

        val url = "${baseUrl.trimEnd('/')}/api/v2/product/$cleanCode.json" +
            "?fields=code,product_name,product_name_en,product_name_pt,brands,serving_size,serving_quantity,quantity,nutriments"

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (response.code == 404) {
                return@withContext BarcodeLookupResult.NotFound(cleanCode)
            }
            if (!response.isSuccessful) {
                throw AiApiException(
                    response.code,
                    "Open Food Facts lookup failed (HTTP ${response.code}).",
                )
            }

            parseProductResponse(rawBody, cleanCode)
        }
    }

    internal fun parseProductResponse(rawBody: String, fallbackBarcode: String): BarcodeLookupResult {
        val root = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()
            ?: return BarcodeLookupResult.NotFound(fallbackBarcode)

        val status = root["status"]?.jsonPrimitive?.intOrNull ?: 0
        val productObj = root["product"] as? JsonObject
        if (status != 1 || productObj == null) {
            return BarcodeLookupResult.NotFound(fallbackBarcode)
        }

        val code = root["code"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: productObj["code"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackBarcode

        val name = listOf(
            productObj["product_name"],
            productObj["product_name_en"],
            productObj["product_name_pt"],
        ).firstNotNullOfOrNull { el ->
            (el as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotBlank() }
        } ?: "Packaged Food ($code)"

        val brand = (productObj["brands"] as? JsonPrimitive)?.content
            ?.split(',')
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val servingSizeLabel = (productObj["serving_size"] as? JsonPrimitive)?.content
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val servingQuantityG = parseDouble(productObj["serving_quantity"])
            ?: parseGramsFromLabel(servingSizeLabel)

        val nutriments = productObj["nutriments"] as? JsonObject

        val per100gKcal = parseDouble(nutriments?.get("energy-kcal_100g"))
            ?: parseDouble(nutriments?.get("energy-kj_100g"))?.let { it / 4.184 }
            ?: parseDouble(nutriments?.get("energy_100g"))?.let { raw ->
                val unit = (nutriments?.get("energy_unit") as? JsonPrimitive)?.content?.lowercase().orEmpty()
                if (unit == "kcal") raw else raw / 4.184
            }
            ?: parseDouble(nutriments?.get("energy-kcal"))

        val perServingKcal = parseDouble(nutriments?.get("energy-kcal_serving"))
            ?: parseDouble(nutriments?.get("energy-kj_serving"))?.let { it / 4.184 }
            ?: parseDouble(nutriments?.get("energy_serving"))?.let { raw ->
                val unit = (nutriments?.get("energy_unit") as? JsonPrimitive)?.content?.lowercase().orEmpty()
                if (unit == "kcal") raw else raw / 4.184
            }

        val per100gProtein = parseDouble(nutriments?.get("proteins_100g"))
            ?: parseDouble(nutriments?.get("proteins"))
        val per100gCarbs = parseDouble(nutriments?.get("carbohydrates_100g"))
            ?: parseDouble(nutriments?.get("carbohydrates"))
        val per100gFat = parseDouble(nutriments?.get("fat_100g"))
            ?: parseDouble(nutriments?.get("fat"))

        val perServingProtein = parseDouble(nutriments?.get("proteins_serving"))
        val perServingCarbs = parseDouble(nutriments?.get("carbohydrates_serving"))
        val perServingFat = parseDouble(nutriments?.get("fat_serving"))

        if (per100gKcal == null && perServingKcal == null &&
            per100gProtein == null && perServingProtein == null &&
            per100gCarbs == null && perServingCarbs == null &&
            per100gFat == null && perServingFat == null
        ) {
            return BarcodeLookupResult.NotFound(code)
        }

        return BarcodeLookupResult.Found(
            BarcodeProduct(
                barcode = code,
                name = name,
                brand = brand,
                servingSizeLabel = servingSizeLabel,
                servingQuantityG = servingQuantityG,
                perServingCalories = perServingKcal,
                perServingProteinG = perServingProtein,
                perServingCarbsG = perServingCarbs,
                perServingFatG = perServingFat,
                per100gCalories = per100gKcal,
                per100gProteinG = per100gProtein,
                per100gCarbsG = per100gCarbs,
                per100gFatG = per100gFat,
            )
        )
    }

    private fun parseDouble(element: kotlinx.serialization.json.JsonElement?): Double? {
        val prim = element as? JsonPrimitive ?: return null
        return prim.doubleOrNull ?: prim.content.trim().replace(',', '.').toDoubleOrNull()
    }

    private fun parseGramsFromLabel(label: String?): Double? {
        if (label.isNullOrBlank()) return null
        val match = GRAMS_REGEX.find(label) ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://world.openfoodfacts.org"
        private const val USER_AGENT = "BiteLog/1.4 Android (https://github.com/flaviojmendes/snap-macro)"
        private val GRAMS_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(?:g|ml)\b""", RegexOption.IGNORE_CASE)
    }
}
