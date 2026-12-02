package com.snapmacro.data.remote

import com.snapmacro.data.local.AppSettingsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class MfpRepository(
    private val httpClient: OkHttpClient,
    private val webBaseUrl: String = MfpProtocol.DEFAULT_WEB_BASE_URL,
    private val apiBaseUrl: String = MfpProtocol.DEFAULT_API_BASE_URL,
    private val json: Json = defaultJson,
) {

    /**
     * Logs a meal directly to MyFitnessPal without any external backend server:
     * 1. Fetch CSRF token (`GET /api/auth/csrf`)
     * 2. Create private custom food (`POST /api/services/foods`)
     * 3. Exchange web session cookies for v2 bearer token & user id (`GET /user/auth_token?refresh=true`)
     * 4. Fetch v2 food version & serving sizes (`GET /v2/foods?ids=<food_id>`)
     * 5. Add diary entry (`POST /v2/diary`)
     *
     * Throws [MfpSessionExpiredException] on HTTP 401/403 or unauthenticated HTML responses.
     */
    suspend fun logMeal(
        meal: MfpMealInput,
        cookies: String,
        userAgent: String = AppSettingsState.DEFAULT_USER_AGENT,
    ): MfpLogResult = withContext(Dispatchers.IO) {
        val cleanCookies = cookies.trim()
        if (cleanCookies.isBlank()) {
            throw MfpSessionExpiredException(401, "No MyFitnessPal session cookies saved. Please sign in.")
        }
        val effectiveUa = userAgent.ifBlank { AppSettingsState.DEFAULT_USER_AGENT }
        val mealName = MfpProtocol.normalizeMealName(meal.mealSlot)

        // Step 1a: Fetch CSRF token from web BFF
        val csrfToken = fetchCsrfToken(cleanCookies, effectiveUa)

        // Step 1b: Create private custom food on web BFF
        val foodId = createCustomFood(
            meal = meal,
            csrfToken = csrfToken,
            cookies = cleanCookies,
            userAgent = effectiveUa,
        )

        // Step 2a: Obtain OAuth bearer access_token and user_id from session cookies
        val auth = fetchAuthToken(cleanCookies, effectiveUa)

        // Step 2b: Fetch v2 food record (current version + serving_sizes)
        val foodV2 = fetchFoodV2(
            foodId = foodId,
            accessToken = auth.accessToken,
            userId = auth.userId,
            cookies = cleanCookies,
            userAgent = effectiveUa,
        )

        // Step 2c: Add entry to diary via v2 diary endpoint
        val diaryEntryId = addFoodToDiary(
            food = foodV2,
            mealName = mealName,
            dateIso = meal.dateIso,
            servings = meal.servings,
            accessToken = auth.accessToken,
            userId = auth.userId,
            cookies = cleanCookies,
            userAgent = effectiveUa,
        )

        MfpLogResult(
            foodId = foodId,
            diaryEntryId = diaryEntryId,
        )
    }

    /**
     * Deletes a diary entry from MyFitnessPal (`DELETE /v2/diary/{entryId}`).
     * HTTP 200, 202, 204, and 404 (already deleted) are treated as success.
     */
    suspend fun deleteDiaryEntry(
        entryId: String,
        cookies: String,
        userAgent: String = AppSettingsState.DEFAULT_USER_AGENT,
    ) = withContext(Dispatchers.IO) {
        val cleanId = entryId.trim()
        if (cleanId.isBlank() || cleanId.startsWith("mfp-meal-") || cleanId.startsWith("mfp-food-")) {
            return@withContext
        }
        val cleanCookies = cookies.trim()
        if (cleanCookies.isBlank()) {
            throw MfpSessionExpiredException(401, "No MyFitnessPal session cookies saved. Please sign in.")
        }
        val effectiveUa = userAgent.ifBlank { AppSettingsState.DEFAULT_USER_AGENT }
        val auth = fetchAuthToken(cleanCookies, effectiveUa)
        val encodedId = URLEncoder.encode(cleanId, StandardCharsets.UTF_8.name())

        val request = baseV2ApiRequestBuilder(
            url = "${apiBaseUrl.trimEnd('/')}/v2/diary/$encodedId",
            accessToken = auth.accessToken,
            userId = auth.userId,
            cookies = cleanCookies,
            userAgent = effectiveUa,
        )
            .delete()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            checkSessionStatus(response.code, "delete diary entry", rawBody)
            if (response.code in setOf(200, 202, 204, 404)) {
                return@use
            }
            val detail = MfpProtocol.extractApiErrorDetail(rawBody, json)
            throw MfpApiException(
                response.code,
                "Failed to delete diary entry from MyFitnessPal: HTTP ${response.code}" +
                    if (detail.isNotBlank()) " - $detail" else "",
            )
        }
    }

    /**
     * Fetches the authenticated user's MyFitnessPal food diary for [dateIso] (`YYYY-MM-DD`).
     *
     * Tries `GET /v2/diary?entry_date=...&types=food_entry,diary_meal&fields[]=nutritional_contents`
     * with automatic fallbacks if the backend rejects `fields[]` or combined `types`, and batch-hydrates
     * food nutrition from `GET /v2/foods?ids=...` if any food entry omits inline `nutritional_contents`.
     */
    suspend fun fetchDiaryForDate(
        dateIso: String,
        cookies: String,
        userAgent: String = AppSettingsState.DEFAULT_USER_AGENT,
    ): MfpDiaryDay = withContext(Dispatchers.IO) {
        val cleanCookies = cookies.trim()
        if (cleanCookies.isBlank()) {
            throw MfpSessionExpiredException(401, "No MyFitnessPal session cookies saved. Please sign in.")
        }
        val effectiveUa = userAgent.ifBlank { AppSettingsState.DEFAULT_USER_AGENT }
        val auth = fetchAuthToken(cleanCookies, effectiveUa)

        val baseApi = apiBaseUrl.trimEnd('/')
        val candidateUrls = listOf(
            "$baseApi/v2/diary?entry_date=$dateIso&types=food_entry,diary_meal&fields[]=nutritional_contents",
            "$baseApi/v2/diary?entry_date=$dateIso&types=food_entry",
            "$baseApi/v2/diary?entry_date=$dateIso&types=diary_meal&fields[]=nutritional_contents",
            "$baseApi/v2/diary?entry_date=$dateIso",
        )

        var parsed: ParsedMfpDiary? = null
        var lastError: MfpApiException? = null

        for (url in candidateUrls) {
            val attempt = executeDiaryGet(
                url = url,
                dateIso = dateIso,
                accessToken = auth.accessToken,
                userId = auth.userId,
                cookies = cleanCookies,
                userAgent = effectiveUa,
            )
            when (attempt) {
                is DiaryGetAttempt.Success -> {
                    parsed = attempt.parsed
                    break
                }
                is DiaryGetAttempt.FallbackEligibleError -> {
                    lastError = attempt.error
                }
            }
        }

        val initialParsed = parsed
            ?: throw (lastError ?: MfpApiException(500, "Failed to fetch MyFitnessPal diary."))

        // Follow pagination if present (up to 4 extra pages)
        val allFoodEntries = initialParsed.foodEntries.toMutableList()
        val allMealSummaries = initialParsed.mealSummaries.toMutableList()
        var nextHref = initialParsed.nextPageHref
        var extraPages = 0
        while (!nextHref.isNullOrBlank() && extraPages < 4) {
            extraPages++
            val resolvedNext = if (nextHref.startsWith("http", ignoreCase = true)) {
                nextHref
            } else {
                "$baseApi/${nextHref.trimStart('/')}"
            }
            val nextAttempt = executeDiaryGet(
                url = resolvedNext,
                dateIso = dateIso,
                accessToken = auth.accessToken,
                userId = auth.userId,
                cookies = cleanCookies,
                userAgent = effectiveUa,
            )
            if (nextAttempt is DiaryGetAttempt.Success) {
                allFoodEntries.addAll(nextAttempt.parsed.foodEntries)
                allMealSummaries.addAll(nextAttempt.parsed.mealSummaries)
                nextHref = nextAttempt.parsed.nextPageHref
            } else {
                break
            }
        }

        // Hydrate any food entries whose nutrition wasn't included inline
        val hydratedFoodEntries = hydrateMissingFoodNutrition(
            entries = allFoodEntries,
            accessToken = auth.accessToken,
            userId = auth.userId,
            cookies = cleanCookies,
            userAgent = effectiveUa,
        )

        val foodTotalCalories = hydratedFoodEntries.sumOf { it.calories }
        val summaryTotalCalories = allMealSummaries.sumOf { it.calories }

        when {
            hydratedFoodEntries.isNotEmpty() && (foodTotalCalories > 0 || summaryTotalCalories == 0) -> {
                val coveredSlots = hydratedFoodEntries.map { it.mealSlot }.toSet()
                val extraSlotSummaries = allMealSummaries.filter {
                    it.calories > 0 && it.mealSlot !in coveredSlots
                }
                MfpDiaryDay(
                    dateIso = dateIso,
                    entries = hydratedFoodEntries + extraSlotSummaries,
                    isAuthoritativeFoodList = true,
                )
            }
            allMealSummaries.isNotEmpty() -> {
                MfpDiaryDay(
                    dateIso = dateIso,
                    entries = allMealSummaries,
                    isAuthoritativeFoodList = false,
                )
            }
            else -> {
                MfpDiaryDay(
                    dateIso = dateIso,
                    entries = emptyList(),
                    isAuthoritativeFoodList = true,
                )
            }
        }
    }

    private sealed interface DiaryGetAttempt {
        data class Success(val parsed: ParsedMfpDiary) : DiaryGetAttempt
        data class FallbackEligibleError(val error: MfpApiException) : DiaryGetAttempt
    }

    private fun executeDiaryGet(
        url: String,
        dateIso: String,
        accessToken: String,
        userId: String,
        cookies: String,
        userAgent: String,
    ): DiaryGetAttempt {
        val request = baseV2ApiRequestBuilder(
            url = url,
            accessToken = accessToken,
            userId = userId,
            cookies = cookies,
            userAgent = userAgent,
        ).get().build()

        return httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            checkSessionStatus(response.code, "fetch diary", rawBody)
            if (!response.isSuccessful) {
                val detail = MfpProtocol.extractApiErrorDetail(rawBody, json)
                val ex = MfpApiException(
                    response.code,
                    "Failed to fetch diary: HTTP ${response.code}" +
                        if (detail.isNotBlank()) " - $detail" else "",
                )
                if (response.code == 400 || response.code == 404 || response.code == 422) {
                    return@use DiaryGetAttempt.FallbackEligibleError(ex)
                }
                throw ex
            }
            val parsed = MfpProtocol.parseDiaryResponse(rawBody, dateIso, json)
            DiaryGetAttempt.Success(parsed)
        }
    }

    private fun hydrateMissingFoodNutrition(
        entries: List<MfpDiaryEntry>,
        accessToken: String,
        userId: String,
        cookies: String,
        userAgent: String,
    ): List<MfpDiaryEntry> {
        val missingIds = entries
            .filter { it.needsNutritionLookup && !it.foodId.isNullOrBlank() }
            .mapNotNull { it.foodId }
            .distinct()
        if (missingIds.isEmpty()) return entries

        val nutritionByFoodId = mutableMapOf<String, ParsedMfpNutrition>()
        missingIds.chunked(20).forEach { batch ->
            val idsParam = batch.joinToString(",")
            val request = baseV2ApiRequestBuilder(
                url = "${apiBaseUrl.trimEnd('/')}/v2/foods?ids=$idsParam",
                accessToken = accessToken,
                userId = userId,
                cookies = cookies,
                userAgent = userAgent,
            ).get().build()

            runCatching {
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val rawBody = response.body?.string().orEmpty()
                        nutritionByFoodId.putAll(MfpProtocol.parseFoodNutritionMap(rawBody, json))
                    }
                }
            }
        }

        if (nutritionByFoodId.isEmpty()) return entries

        return entries.map { entry ->
            if (!entry.needsNutritionLookup) return@map entry
            val base = nutritionByFoodId[entry.foodId] ?: return@map entry
            val mult = if (entry.nutritionMultiplier.isFinite() && entry.nutritionMultiplier > 0.0) {
                entry.nutritionMultiplier
            } else {
                1.0
            }
            entry.copy(
                calories = kotlin.math.round(base.calories * mult).toInt().coerceAtLeast(0),
                proteinG = (base.proteinG * mult).coerceAtLeast(0.0),
                carbsG = (base.carbsG * mult).coerceAtLeast(0.0),
                fatG = (base.fatG * mult).coerceAtLeast(0.0),
                needsNutritionLookup = false,
            )
        }
    }

    /**
     * Verifies whether the stored cookies represent a live authenticated MFP session.
     */
    suspend fun testConnection(
        cookies: String,
        userAgent: String = AppSettingsState.DEFAULT_USER_AGENT,
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanCookies = cookies.trim()
        if (cleanCookies.isBlank()) {
            throw MfpSessionExpiredException(401, "No MyFitnessPal session cookies saved.")
        }
        val effectiveUa = userAgent.ifBlank { AppSettingsState.DEFAULT_USER_AGENT }
        val auth = fetchAuthToken(cleanCookies, effectiveUa)

        // Also validate web BFF custom-foods endpoint so both BFF and v2 API access are confirmed
        val request = baseWebRequestBuilder(
            url = "${webBaseUrl.trimEnd('/')}/api/services/users/foods/mine?search=",
            cookies = cleanCookies,
            userAgent = effectiveUa,
            csrfToken = null,
        ).get().build()

        httpClient.newCall(request).execute().use { response ->
            checkSessionStatus(response.code, "session check")
            if (!response.isSuccessful) {
                throw MfpApiException(response.code, "Connection check failed: HTTP ${response.code}")
            }
        }
        auth.accessToken.isNotBlank() && auth.userId.isNotBlank()
    }

    internal fun fetchCsrfToken(cookies: String, userAgent: String): String? {
        val request = baseWebRequestBuilder(
            url = "${webBaseUrl.trimEnd('/')}/api/auth/csrf",
            cookies = cookies,
            userAgent = userAgent,
            csrfToken = null,
        ).get().build()

        return httpClient.newCall(request).execute().use { response ->
            checkSessionStatus(response.code, "CSRF token fetch")
            if (!response.isSuccessful) {
                return@use null
            }
            val body = response.body?.string().orEmpty()
            runCatching {
                json.decodeFromString(MfpCsrfResponse.serializer(), body).csrfToken?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }

    internal fun createCustomFood(
        meal: MfpMealInput,
        csrfToken: String?,
        cookies: String,
        userAgent: String,
    ): String {
        val payloadObj = MfpProtocol.buildCreateCustomFoodPayload(
            description = meal.mealName,
            calories = meal.calories,
            proteinG = meal.proteinG,
            carbsG = meal.carbsG,
            fatG = meal.fatG,
        )
        val payloadStr = json.encodeToString(JsonObject.serializer(), payloadObj)

        val request = baseWebRequestBuilder(
            url = "${webBaseUrl.trimEnd('/')}/api/services/foods",
            cookies = cookies,
            userAgent = userAgent,
            csrfToken = csrfToken,
        )
            .header("Content-Type", "application/json")
            .post(payloadStr.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            val hint = if (csrfToken.isNullOrBlank()) " (no CSRF token acquired)" else ""
            checkSessionStatus(response.code, "create custom food$hint", rawBody)

            if (response.code !in setOf(200, 201)) {
                val detail = MfpProtocol.extractApiErrorDetail(rawBody, json)
                throw MfpApiException(
                    response.code,
                    "Failed to create custom food: HTTP ${response.code}$hint" +
                        if (detail.isNotBlank()) " - $detail" else "",
                )
            }

            val parsedElement = runCatching { json.parseToJsonElement(rawBody) }.getOrNull()
                ?: throw MfpApiException(response.code, "Invalid JSON returned when creating custom food.")

            MfpProtocol.extractCreatedFoodId(parsedElement)?.takeIf { it.isNotBlank() }
                ?: throw MfpApiException(response.code, "Food created but MyFitnessPal returned no food id.")
        }
    }

    internal data class ValidatedAuthToken(val accessToken: String, val userId: String)

    internal fun fetchAuthToken(cookies: String, userAgent: String): ValidatedAuthToken {
        val request = baseWebRequestBuilder(
            url = "${webBaseUrl.trimEnd('/')}/user/auth_token?refresh=true",
            cookies = cookies,
            userAgent = userAgent,
            csrfToken = null,
        ).get().build()

        return httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            checkSessionStatus(response.code, "auth token exchange", rawBody)
            if (!response.isSuccessful) {
                throw MfpApiException(response.code, "Failed to retrieve MFP auth token: HTTP ${response.code}")
            }

            val contentType = response.header("Content-Type").orEmpty()
            if (contentType.isNotBlank() && !contentType.contains("json", ignoreCase = true)) {
                throw MfpSessionExpiredException(
                    401,
                    "MyFitnessPal returned non-JSON auth response ($contentType); session expired.",
                )
            }

            val parsed = runCatching {
                json.decodeFromString(MfpAuthTokenResponse.serializer(), rawBody)
            }.getOrElse {
                throw MfpSessionExpiredException(401, "MyFitnessPal session is invalid or expired.")
            }

            val accessToken = parsed.accessToken?.takeIf { it.isNotBlank() }
                ?: throw MfpSessionExpiredException(401, "Missing access_token in MFP auth response.")
            val userId = parsed.userId?.takeIf { it.isNotBlank() }
                ?: throw MfpSessionExpiredException(401, "Missing user_id in MFP auth response.")

            ValidatedAuthToken(accessToken = accessToken, userId = userId)
        }
    }

    internal fun fetchFoodV2(
        foodId: String,
        accessToken: String,
        userId: String,
        cookies: String,
        userAgent: String,
    ): MfpFoodV2Item {
        val request = baseV2ApiRequestBuilder(
            url = "${apiBaseUrl.trimEnd('/')}/v2/foods?ids=$foodId",
            accessToken = accessToken,
            userId = userId,
            cookies = cookies,
            userAgent = userAgent,
        ).get().build()

        return httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            checkSessionStatus(response.code, "v2 food lookup", rawBody)
            if (!response.isSuccessful) {
                throw MfpApiException(response.code, "Could not look up food $foodId: HTTP ${response.code}")
            }
            val parsed = runCatching {
                json.decodeFromString(MfpFoodsV2Response.serializer(), rawBody)
            }.getOrElse { ex ->
                throw MfpApiException(response.code, "Failed to parse v2 food lookup response: ${ex.message}")
            }
            parsed.items.firstOrNull()
                ?: throw MfpApiException(response.code, "No food found with ID $foodId")
        }
    }

    internal fun addFoodToDiary(
        food: MfpFoodV2Item,
        mealName: String,
        dateIso: String,
        servings: Double,
        accessToken: String,
        userId: String,
        cookies: String,
        userAgent: String,
    ): String? {
        val foodVersion = food.version?.takeIf { it.isNotBlank() }
            ?: throw MfpApiException(500, "Food ${food.id} did not return a version for diary entry.")
        val servingSize = MfpProtocol.selectServingSize(food.servingSizes)

        val payloadObj = MfpProtocol.buildAddDiaryEntryPayload(
            dateIso = dateIso,
            mealName = mealName,
            servings = servings,
            foodId = food.id,
            foodVersion = foodVersion,
            servingSize = servingSize,
        )
        val payloadStr = json.encodeToString(JsonObject.serializer(), payloadObj)

        val request = baseV2ApiRequestBuilder(
            url = "${apiBaseUrl.trimEnd('/')}/v2/diary",
            accessToken = accessToken,
            userId = userId,
            cookies = cookies,
            userAgent = userAgent,
        )
            .header("Content-Type", "application/json")
            .post(payloadStr.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            checkSessionStatus(response.code, "add food to diary", rawBody)
            if (response.code !in setOf(200, 201)) {
                val detail = MfpProtocol.extractApiErrorDetail(rawBody, json)
                throw MfpApiException(
                    response.code,
                    "Failed to add food to diary: HTTP ${response.code}" +
                        if (detail.isNotBlank()) " - $detail" else "",
                )
            }
            runCatching {
                json.decodeFromString(MfpDiaryCreateResponse.serializer(), rawBody).items.firstOrNull()?.id
            }.getOrNull()
        }
    }

    private fun baseWebRequestBuilder(
        url: String,
        cookies: String,
        userAgent: String,
        csrfToken: String?,
    ): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cookie", cookies)
            .header("Origin", MfpProtocol.ORIGIN)
            .header("Referer", MfpProtocol.REFERER)
            .header("User-Agent", userAgent)
            .apply {
                if (!csrfToken.isNullOrBlank()) {
                    header("x-csrf-token", csrfToken)
                }
            }
    }

    private fun baseV2ApiRequestBuilder(
        url: String,
        accessToken: String,
        userId: String,
        cookies: String,
        userAgent: String,
    ): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("mfp-client-id", MfpProtocol.MFP_CLIENT_ID)
            .header("mfp-user-id", userId)
            .header("Accept", "application/json")
            .header("Cookie", cookies)
            .header("Origin", MfpProtocol.ORIGIN)
            .header("Referer", MfpProtocol.REFERER)
            .header("User-Agent", userAgent)
    }

    private fun checkSessionStatus(code: Int, operation: String, rawBody: String = "") {
        if (code == 401 || code == 403) {
            val detail = MfpProtocol.extractApiErrorDetail(rawBody, json)
            val suffix = if (detail.isNotBlank()) " - $detail" else ""
            throw MfpSessionExpiredException(
                statusCode = code,
                message = "MyFitnessPal session expired during $operation (HTTP $code)$suffix",
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
