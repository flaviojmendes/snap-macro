package com.snapmacro

import com.snapmacro.data.remote.MfpMealInput
import com.snapmacro.data.remote.MfpProtocol
import com.snapmacro.data.remote.MfpRepository
import com.snapmacro.data.remote.MfpSessionExpiredException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class MfpRepositoryTest {

    private lateinit var webServer: MockWebServer
    private lateinit var apiServer: MockWebServer
    private lateinit var repository: MfpRepository
    private val json = Json { ignoreUnknownKeys = true }

    private val validCookies = "__Secure-next-auth.session-token=sess-token-xyz; _mfp_session=legacy-abc"
    private val customUserAgent = "Mozilla/5.0 SnapMacroTest"

    private val sampleMeal = MfpMealInput(
        mealName = "Ovos com Nutella e torrada",
        mealSlot = "Breakfast",
        dateIso = "2025-05-10",
        calories = 385,
        proteinG = 16.5,
        carbsG = 31.0,
        fatG = 21.2,
        servings = 1.0,
    )

    @Before
    fun setUp() {
        webServer = MockWebServer()
        apiServer = MockWebServer()
        webServer.start()
        apiServer.start()
        repository = MfpRepository(
            httpClient = OkHttpClient(),
            webBaseUrl = webServer.url("/").toString().trimEnd('/'),
            apiBaseUrl = apiServer.url("/").toString().trimEnd('/'),
            json = json,
        )
    }

    @After
    fun tearDown() {
        webServer.shutdown()
        apiServer.shutdown()
    }

    @Test
    fun `logMeal fetches csrf creates custom food fetches v2 food and posts diary entry`() = runTest {
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"csrfToken":"csrf-secret-001"}"""),
        )
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""[{"id":"food-id-789","version":"ver-1"}]"""),
        )
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"bearer-tok-999","user_id":"user-id-55"}"""),
        )
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "food-id-789",
                          "version": "ver-v2-42",
                          "description": "Ovos com Nutella e torrada",
                          "serving_sizes": [
                            {
                              "id": "ss-0",
                              "value": 1.0,
                              "unit": "serving",
                              "nutrition_multiplier": 1.0,
                              "gram_weight": 1.0,
                              "index": 0
                            }
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"items":[{"id":"diary-entry-uuid-1"}]}"""),
        )

        val result = repository.logMeal(
            meal = sampleMeal,
            cookies = validCookies,
            userAgent = customUserAgent,
        )

        assertEquals("food-id-789", result.foodId)
        assertEquals("diary-entry-uuid-1", result.diaryEntryId)

        // 1. Verify GET /api/auth/csrf
        val csrfReq = webServer.takeRequest()
        assertEquals("GET", csrfReq.method)
        assertEquals("/api/auth/csrf", csrfReq.path)
        assertEquals(validCookies, csrfReq.getHeader("Cookie"))
        assertEquals(MfpProtocol.ORIGIN, csrfReq.getHeader("Origin"))
        assertEquals(MfpProtocol.REFERER, csrfReq.getHeader("Referer"))
        assertEquals(customUserAgent, csrfReq.getHeader("User-Agent"))

        // 2. Verify POST /api/services/foods
        val foodReq = webServer.takeRequest()
        assertEquals("POST", foodReq.method)
        assertEquals("/api/services/foods", foodReq.path)
        assertEquals("csrf-secret-001", foodReq.getHeader("x-csrf-token"))
        assertEquals(validCookies, foodReq.getHeader("Cookie"))
        assertEquals(MfpProtocol.ORIGIN, foodReq.getHeader("Origin"))
        assertEquals(MfpProtocol.REFERER, foodReq.getHeader("Referer"))
        assertEquals(customUserAgent, foodReq.getHeader("User-Agent"))

        val foodPayload = json.parseToJsonElement(foodReq.body.readUtf8()).jsonObject
        val itemObj = foodPayload["item"]!!.jsonObject
        assertEquals("Ovos com Nutella e torrada", itemObj["description"]?.jsonPrimitive?.content)
        assertEquals("Generic", itemObj["brand_name"]?.jsonPrimitive?.content)
        assertEquals(false, itemObj["public"]?.jsonPrimitive?.booleanOrNull)
        assertEquals("food", itemObj["type"]?.jsonPrimitive?.content)
        assertEquals("NL", itemObj["country_code"]?.jsonPrimitive?.content)
        assertFalse(itemObj.containsKey("user_id"))

        val nutrition = itemObj["nutritional_contents"]!!.jsonObject
        assertEquals("calories", nutrition["energy"]!!.jsonObject["unit"]?.jsonPrimitive?.content)
        assertEquals(385, nutrition["energy"]!!.jsonObject["value"]?.jsonPrimitive?.intOrNull)
        assertEquals(16.5, nutrition["protein"]!!.jsonPrimitive.doubleOrNull!!, 0.001)
        assertEquals(31.0, nutrition["carbohydrates"]!!.jsonPrimitive.doubleOrNull!!, 0.001)
        assertEquals(21.2, nutrition["fat"]!!.jsonPrimitive.doubleOrNull!!, 0.001)
        assertFalse(nutrition.containsKey("fiber"))

        val servingSizes = itemObj["serving_sizes"]!!.jsonArray
        assertEquals(2, servingSizes.size)

        // 3. Verify GET /user/auth_token?refresh=true
        val authTokenReq = webServer.takeRequest()
        assertEquals("GET", authTokenReq.method)
        assertEquals("/user/auth_token?refresh=true", authTokenReq.path)
        assertEquals(validCookies, authTokenReq.getHeader("Cookie"))

        // 4. Verify GET /v2/foods?ids=food-id-789
        val v2FoodReq = apiServer.takeRequest()
        assertEquals("GET", v2FoodReq.method)
        assertEquals("/v2/foods?ids=food-id-789", v2FoodReq.path)
        assertEquals("Bearer bearer-tok-999", v2FoodReq.getHeader("Authorization"))
        assertEquals(MfpProtocol.MFP_CLIENT_ID, v2FoodReq.getHeader("mfp-client-id"))
        assertEquals("user-id-55", v2FoodReq.getHeader("mfp-user-id"))

        // 5. Verify POST /v2/diary
        val diaryReq = apiServer.takeRequest()
        assertEquals("POST", diaryReq.method)
        assertEquals("/v2/diary", diaryReq.path)
        assertEquals("Bearer bearer-tok-999", diaryReq.getHeader("Authorization"))
        assertEquals(MfpProtocol.MFP_CLIENT_ID, diaryReq.getHeader("mfp-client-id"))
        assertEquals("user-id-55", diaryReq.getHeader("mfp-user-id"))

        val diaryPayload = json.parseToJsonElement(diaryReq.body.readUtf8()).jsonObject
        val items = diaryPayload["items"]!!.jsonArray
        assertEquals(1, items.size)
        val entry = items[0].jsonObject
        assertEquals("food_entry", entry["type"]?.jsonPrimitive?.content)
        assertEquals("2025-05-10", entry["date"]?.jsonPrimitive?.content)
        assertEquals("Breakfast", entry["meal_name"]?.jsonPrimitive?.content)
        assertEquals(1.0, entry["servings"]!!.jsonPrimitive.doubleOrNull!!, 0.001)

        val foodRef = entry["food"]!!.jsonObject
        assertEquals("food-id-789", foodRef["id"]?.jsonPrimitive?.content)
        assertEquals("ver-v2-42", foodRef["version"]?.jsonPrimitive?.content)

        val servingSpec = entry["serving_size"]!!.jsonObject
        assertEquals(setOf("value", "unit", "nutrition_multiplier"), servingSpec.keys)
        assertEquals(1.0, servingSpec["value"]!!.jsonPrimitive.doubleOrNull!!, 0.001)
        assertEquals("serving", servingSpec["unit"]?.jsonPrimitive?.content)
        assertEquals(1.0, servingSpec["nutrition_multiplier"]!!.jsonPrimitive.doubleOrNull!!, 0.001)
    }

    @Test
    fun `logMeal handles wrapped item response when creating custom food`() = runTest {
        webServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"csrfToken":"c1"}"""))
        webServer.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody("""{"item":{"id":"wrapped-food-99","version":"v1"}}"""),
        )
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"tok","user_id":"u1"}"""),
        )
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {"items":[{"id":"wrapped-food-99","version":"v1","serving_sizes":[{"value":1.0,"unit":"serving","nutrition_multiplier":1.0}]}]}
                    """.trimIndent(),
                ),
        )
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"items":[{"id":"entry-wrapped-1"}]}"""),
        )

        val result = repository.logMeal(sampleMeal, validCookies, customUserAgent)
        assertEquals("wrapped-food-99", result.foodId)
        assertEquals("entry-wrapped-1", result.diaryEntryId)
    }

    @Test
    fun `logMeal throws MfpSessionExpiredException on 401 during csrf fetch`() = runTest {
        webServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))

        try {
            repository.logMeal(sampleMeal, validCookies, customUserAgent)
            fail("Expected MfpSessionExpiredException")
        } catch (ex: MfpSessionExpiredException) {
            assertEquals(401, ex.statusCode)
        }
    }

    @Test
    fun `logMeal throws MfpSessionExpiredException on 403 during custom food creation`() = runTest {
        webServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"csrfToken":"c1"}"""))
        webServer.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"forbidden"}"""))

        try {
            repository.logMeal(sampleMeal, validCookies, customUserAgent)
            fail("Expected MfpSessionExpiredException")
        } catch (ex: MfpSessionExpiredException) {
            assertEquals(403, ex.statusCode)
        }
    }

    @Test
    fun `logMeal throws MfpSessionExpiredException on 401 and 403 during diary post`() = runTest {
        for (status in listOf(401, 403)) {
            webServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"csrfToken":"c1"}"""))
            webServer.enqueue(MockResponse().setResponseCode(200).setBody("""[{"id":"food-1"}]"""))
            webServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"access_token":"tok","user_id":"u1"}"""),
            )
            apiServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"items":[{"id":"food-1","version":"v1","serving_sizes":[{"value":1.0,"unit":"serving","nutrition_multiplier":1.0}]}]}""",
                    ),
            )
            apiServer.enqueue(MockResponse().setResponseCode(status).setBody("""{"error":"expired"}"""))

            try {
                repository.logMeal(sampleMeal, validCookies, customUserAgent)
                fail("Expected MfpSessionExpiredException for status $status")
            } catch (ex: MfpSessionExpiredException) {
                assertEquals(status, ex.statusCode)
            }
        }
    }

    @Test
    fun `logMeal throws MfpSessionExpiredException when cookies blank or auth token returns html`() = runTest {
        try {
            repository.logMeal(sampleMeal, "   ", customUserAgent)
            fail("Expected MfpSessionExpiredException for blank cookies")
        } catch (_: MfpSessionExpiredException) {
            // expected
        }

        webServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"csrfToken":"c1"}"""))
        webServer.enqueue(MockResponse().setResponseCode(200).setBody("""[{"id":"food-1"}]"""))
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody("<html><body>Login required</body></html>"),
        )

        try {
            repository.logMeal(sampleMeal, validCookies, customUserAgent)
            fail("Expected MfpSessionExpiredException when auth_token returns HTML")
        } catch (_: MfpSessionExpiredException) {
            // expected
        }
    }

    @Test
    fun `hasRealMfpSessionCookie distinguishes pre-auth cookies from session cookies`() {
        assertFalse(MfpProtocol.hasRealMfpSessionCookie(""))
        assertFalse(MfpProtocol.hasRealMfpSessionCookie("__Host-next-auth.csrf-token=abc; _ga=123"))
        assertTrue(MfpProtocol.hasRealMfpSessionCookie("__Secure-next-auth.session-token=tok123; path=/"))
        assertTrue(MfpProtocol.hasRealMfpSessionCookie("foo=bar; _mfp_session=legacy123"))
    }

    @Test
    fun `fetchDiaryForDate parses food entries with servings multiplier avoids double-counting diary_meal and keeps uncovered meal summaries`() = runTest {
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"bearer-diary-1","user_id":"user-77"}"""),
        )
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "entry-1",
                          "type": "food_entry",
                          "date": "2026-12-02",
                          "meal_name": "Breakfast",
                          "servings": 1.0,
                          "serving_size": { "value": 1.0, "unit": "bowl", "nutrition_multiplier": 1.0 },
                          "food": { "id": "f1", "description": "Oatmeal", "brand_name": "Quaker" },
                          "nutritional_contents": {
                            "energy": { "unit": "calories", "value": 320 },
                            "protein": 11.0,
                            "carbohydrates": 54.0,
                            "fat": 6.5
                          }
                        },
                        {
                          "id": "entry-2",
                          "type": "food_entry",
                          "date": "2026-12-02",
                          "meal_name": "Lunch",
                          "servings": 2.0,
                          "serving_size": { "value": 100.0, "unit": "g", "nutrition_multiplier": 1.0 },
                          "food": {
                            "id": "f2",
                            "description": "Grilled Chicken",
                            "brand_name": "Generic",
                            "nutritional_contents": {
                              "energy": { "unit": "calories", "value": 165 },
                              "protein": 31.0,
                              "carbohydrates": 0.0,
                              "fat": 3.6
                            }
                          }
                        },
                        {
                          "id": "meal-breakfast",
                          "type": "diary_meal",
                          "date": "2026-12-02",
                          "diary_meal": "Breakfast",
                          "nutritional_contents": {
                            "energy": { "unit": "calories", "value": 320 },
                            "protein": 11.0,
                            "carbohydrates": 54.0,
                            "fat": 6.5
                          }
                        },
                        {
                          "id": "meal-snacks-quickadd",
                          "type": "diary_meal",
                          "date": "2026-12-02",
                          "diary_meal": "Snacks",
                          "nutritional_contents": {
                            "energy": { "unit": "calories", "value": 150 },
                            "protein": 10.0,
                            "carbohydrates": 15.0,
                            "fat": 5.0
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val diary = repository.fetchDiaryForDate("2026-12-02", validCookies, customUserAgent)

        assertTrue(diary.isAuthoritativeFoodList)
        assertEquals(3, diary.entries.size)

        val oatmeal = diary.entries[0]
        assertEquals("entry-1", oatmeal.entryId)
        assertEquals("Oatmeal (Quaker)", oatmeal.description)
        assertEquals("Breakfast", oatmeal.mealSlot)
        assertEquals(320, oatmeal.calories)
        assertEquals(11.0, oatmeal.proteinG, 0.01)

        val chicken = diary.entries[1]
        assertEquals("entry-2", chicken.entryId)
        assertEquals("Grilled Chicken", chicken.description)
        assertEquals("Lunch", chicken.mealSlot)
        assertEquals(330, chicken.calories)
        assertEquals(62.0, chicken.proteinG, 0.01)

        val snackSummary = diary.entries[2]
        assertEquals("Snacks", snackSummary.mealSlot)
        assertEquals(150, snackSummary.calories)

        assertEquals(800, diary.entries.sumOf { it.calories })

        val req = apiServer.takeRequest()
        assertEquals("GET", req.method)
        assertTrue(req.path!!.startsWith("/v2/diary?entry_date=2026-12-02"))
        assertEquals("Bearer bearer-diary-1", req.getHeader("Authorization"))
        assertEquals("user-77", req.getHeader("mfp-user-id"))
    }

    @Test
    fun `fetchDiaryForDate falls back on 400 and batch-hydrates missing food nutrition`() = runTest {
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"bearer-fb","user_id":"user-88"}"""),
        )
        // First URL rejected with 400
        apiServer.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_fields"}"""))
        // Second URL succeeds with food_entry missing inline nutritional_contents
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "entry-hydrate-1",
                          "type": "food_entry",
                          "date": "2026-12-02",
                          "meal_name": "Dinner",
                          "servings": 1.5,
                          "serving_size": { "value": 1.0, "unit": "cup", "nutrition_multiplier": 1.0 },
                          "food": { "id": "food-hydrate-42", "description": "Brown Rice" }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        // Batch /v2/foods?ids=food-hydrate-42 supplies nutrition
        apiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "food-hydrate-42",
                          "nutritional_contents": {
                            "energy": { "unit": "kilojoules", "value": 836.8 },
                            "protein": 5.0,
                            "carbohydrates": 44.0,
                            "fat": 1.8
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val diary = repository.fetchDiaryForDate("2026-12-02", validCookies, customUserAgent)
        assertEquals(1, diary.entries.size)
        val rice = diary.entries[0]
        assertEquals("Brown Rice", rice.description)
        assertEquals("Dinner", rice.mealSlot)
        // 836.8 kJ / 4.184 = 200 kcal * 1.5 servings = 300 kcal
        assertEquals(300, rice.calories)
        assertEquals(7.5, rice.proteinG, 0.01)
        assertEquals(66.0, rice.carbsG, 0.01)

        apiServer.takeRequest() // first 400
        val secondReq = apiServer.takeRequest()
        assertEquals("/v2/diary?entry_date=2026-12-02&types=food_entry", secondReq.path)
        val foodsReq = apiServer.takeRequest()
        assertEquals("/v2/foods?ids=food-hydrate-42", foodsReq.path)
    }

    @Test(expected = MfpSessionExpiredException::class)
    fun `fetchDiaryForDate throws MfpSessionExpiredException on 401`() = runTest {
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"tok","user_id":"u1"}"""),
        )
        apiServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))

        repository.fetchDiaryForDate("2026-12-02", validCookies, customUserAgent)
    }

    @Test
    fun `deleteDiaryEntry calls DELETE v2 diary endpoint and treats 204 and 404 as success`() = runTest {
        for (status in listOf(204, 404)) {
            webServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"access_token":"bearer-del","user_id":"user-del"}"""),
            )
            apiServer.enqueue(MockResponse().setResponseCode(status))

            repository.deleteDiaryEntry("entry-abc-123", validCookies, customUserAgent)

            val req = apiServer.takeRequest()
            assertEquals("DELETE", req.method)
            assertEquals("/v2/diary/entry-abc-123", req.path)
            assertEquals("Bearer bearer-del", req.getHeader("Authorization"))
            assertEquals("user-del", req.getHeader("mfp-user-id"))
        }
    }

    @Test(expected = MfpSessionExpiredException::class)
    fun `deleteDiaryEntry throws MfpSessionExpiredException on 401`() = runTest {
        webServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"bearer-del","user_id":"user-del"}"""),
        )
        apiServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"expired"}"""))

        repository.deleteDiaryEntry("entry-abc-123", validCookies, customUserAgent)
    }
}
