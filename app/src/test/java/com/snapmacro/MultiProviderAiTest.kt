package com.snapmacro

import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.data.remote.AiApiException
import com.snapmacro.data.remote.AiNutritionRouter
import com.snapmacro.data.remote.AnthropicNutritionService
import com.snapmacro.data.remote.GeminiNutritionService
import com.snapmacro.data.remote.MlKitGeminiNanoBackend
import com.snapmacro.data.remote.OnDeviceAvailability
import com.snapmacro.data.remote.OnDeviceDownloadState
import com.snapmacro.data.remote.OnDeviceNanoBackend
import com.snapmacro.data.remote.OnDeviceNutritionService
import com.snapmacro.data.remote.OpenAiNutritionService
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MealSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class MultiProviderAiTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `gemini analyzeMeal sends inline_data schema skips thought part and deserializes`() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val gemini = GeminiNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json)

        val structuredJson = """
            {
              "meal_name": "Salmão com Batata Doce",
              "meal_slot": "Dinner",
              "calories": 610,
              "protein_g": 44.0,
              "carbs_g": 52.0,
              "fat_g": 24.5,
              "notes": "180g grilled salmon with 200g sweet potato"
            }
        """.trimIndent()

        val geminiBody = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "thought": true, "text": "Estimating portion weights..." },
                      { "text": ${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)} }
                    ]
                  },
                  "finishReason": "STOP"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(geminiBody))

        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22)
        val result = gemini.analyzeMeal(
            apiKey = "AIza-test-key",
            model = "gemini-3.5-flash-lite",
            jpegBytes = jpeg,
            voiceTranscript = "salmão grelhado e batata doce",
            localDateTimeIso = "2026-12-01T20:00:00",
            preferredMealSlot = MealSlot.DINNER,
        )

        assertEquals("Salmão com Batata Doce", result.mealName)
        assertEquals("Dinner", result.mealSlot)
        assertEquals(610, result.calories)
        assertEquals(44.0, result.proteinG, 0.001)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", req.path)
        assertEquals("AIza-test-key", req.getHeader("x-goog-api-key"))

        val reqJson = json.parseToJsonElement(req.body.readUtf8()).jsonObject
        val genConfig = reqJson["generationConfig"]!!.jsonObject
        assertEquals("application/json", genConfig["responseMimeType"]?.jsonPrimitive?.content)
        assertEquals("OBJECT", genConfig["responseSchema"]!!.jsonObject["type"]?.jsonPrimitive?.content)

        val parts = reqJson["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        val inlineData = parts[1].jsonObject["inline_data"]!!.jsonObject
        assertEquals("image/jpeg", inlineData["mime_type"]?.jsonPrimitive?.content)
        assertEquals(Base64.getEncoder().encodeToString(jpeg), inlineData["data"]?.jsonPrimitive?.content)
    }

    @Test
    fun `anthropic analyzeMeal sends output_config schema and supports tool_use fallback`() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val claude = AnthropicNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json)

        // First attempt: older model rejects output_config
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"type":"invalid_request_error","message":"Unknown field: output_config"}}"""),
        )
        // Second attempt: tool_use fallback succeeds
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "id": "msg_123",
                      "stop_reason": "tool_use",
                      "content": [
                        {
                          "type": "tool_use",
                          "name": "record_nutrition",
                          "input": {
                            "meal_name": "Greek Yogurt & Berries",
                            "meal_slot": "Snacks",
                            "calories": 240,
                            "protein_g": 20.0,
                            "carbs_g": 26.0,
                            "fat_g": 5.0,
                            "notes": "200g plain Greek yogurt with blueberries"
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val result = claude.analyzeMeal(
            apiKey = "sk-ant-test",
            model = "claude-haiku-5-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "yogurt with blueberries",
            localDateTimeIso = "2026-12-01T15:30:00",
        )

        assertEquals("Greek Yogurt & Berries", result.mealName)
        assertEquals("Snacks", result.mealSlot)
        assertEquals(240, result.calories)

        val firstReq = server.takeRequest()
        assertEquals("/v1/messages", firstReq.path)
        assertEquals("sk-ant-test", firstReq.getHeader("x-api-key"))
        assertEquals(AnthropicNutritionService.ANTHROPIC_VERSION, firstReq.getHeader("anthropic-version"))
        val firstJson = json.parseToJsonElement(firstReq.body.readUtf8()).jsonObject
        assertTrue(firstJson.containsKey("output_config"))

        val secondReq = server.takeRequest()
        val secondJson = json.parseToJsonElement(secondReq.body.readUtf8()).jsonObject
        assertEquals("record_nutrition", secondJson["tool_choice"]!!.jsonObject["name"]?.jsonPrimitive?.content)
    }

    @Test
    fun `custom openAi compatible endpoint resolves v1 path and falls back from json_schema to json_object`() = runTest {
        val openAi = OpenAiNutritionService(httpClient = httpClient, json = json)
        val customBaseUrl = server.url("/api/v1").toString().trimEnd('/')

        val structuredJson = """
            {"meal_name":"Avocado Toast","meal_slot":"Breakfast","calories":310,"protein_g":9.0,"carbs_g":28.0,"fat_g":18.0,"notes":"1 slice sourdough with half avocado"}
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"message":"json_schema response_format is not supported by this provider"}}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}},"finish_reason":"stop"}]}""",
                ),
        )

        val result = openAi.analyzeMeal(
            apiKey = "sk-or-test",
            model = "google/gemini-3.5-flash-lite",
            jpegBytes = byteArrayOf(4, 5, 6),
            voiceTranscript = "avocado toast",
            localDateTimeIso = "2026-12-01T08:30:00",
            baseUrlOverride = customBaseUrl,
        )

        assertEquals("Avocado Toast", result.mealName)

        val req1 = server.takeRequest()
        assertEquals("/api/v1/chat/completions", req1.path)
        val req2 = server.takeRequest()
        assertEquals("/api/v1/chat/completions", req2.path)
        val req2Json = json.parseToJsonElement(req2.body.readUtf8()).jsonObject
        assertEquals("json_object", req2Json["response_format"]!!.jsonObject["type"]?.jsonPrimitive?.content)
    }

    @Test
    fun `aiNutritionRouter tests connections and routes across providers`() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val router = AiNutritionRouter(
            openAiService = OpenAiNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json),
            geminiService = GeminiNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json),
            anthropicService = AnthropicNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json),
        )

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"models":[]}"""))
        val geminiOk = router.testConnection(AiProvider.GEMINI, "AIza-ok")
        assertTrue(geminiOk.isSuccess)
        assertEquals("/v1beta/models?pageSize=1", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Invalid x-api-key"}}"""))
        val claudeFail = router.testConnection(AiProvider.ANTHROPIC, "sk-ant-bad")
        assertTrue(claudeFail.isFailure)
        assertTrue(claudeFail.exceptionOrNull() is AiApiException)
        assertEquals("/v1/models?limit=1", server.takeRequest().path)

        val customSettings = AppSettingsState(
            aiProvider = AiProvider.OPENAI_COMPATIBLE,
            providerApiKeys = mapOf(AiProvider.OPENAI_COMPATIBLE to "sk-custom"),
            providerModels = mapOf(AiProvider.OPENAI_COMPATIBLE to "my-vision-model"),
            customBaseUrl = server.url("/custom/v1").toString().trimEnd('/'),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"role":"assistant","content":"{\"meal_name\":\"Apple\",\"meal_slot\":\"Snacks\",\"calories\":95,\"protein_g\":0.5,\"carbs_g\":25.0,\"fat_g\":0.3,\"notes\":\"1 apple\"}"},"finish_reason":"stop"}]}""",
            ),
        )
        val meal = router.analyzeMeal(customSettings, byteArrayOf(1, 2), "one apple")
        assertEquals("Apple", meal.mealName)
        assertEquals("/custom/v1/chat/completions", server.takeRequest().path)
    }

    @Test
    fun `onDeviceNutritionService extracts json from prose and downloads when downloadable`() = runTest {
        var downloadCalled = false
        val fakeBackend = object : OnDeviceNanoBackend {
            override suspend fun checkStatus(): OnDeviceAvailability = OnDeviceAvailability.DOWNLOADABLE

            override fun download(): Flow<OnDeviceDownloadState> {
                downloadCalled = true
                return flowOf(
                    OnDeviceDownloadState(OnDeviceAvailability.DOWNLOADING, 0.5f, "Downloading 50%"),
                    OnDeviceDownloadState(OnDeviceAvailability.AVAILABLE, 1f, "Ready"),
                )
            }

            override suspend fun generateMealJson(
                jpegBytes: ByteArray?,
                systemPrompt: String,
                userPrompt: String,
            ): String = """
                Sure! Here is the estimated meal:
                ```json
                {"meal_name":"Pão com Ovo","meal_slot":"Breakfast","calories":290,"protein_g":14.0,"carbs_g":28.0,"fat_g":13.0,"notes":"1 bread roll with 1 fried egg"}
                ```
            """.trimIndent()
        }

        val service = OnDeviceNutritionService(backend = fakeBackend, json = json)
        val router = AiNutritionRouter(
            openAiService = OpenAiNutritionService(httpClient = httpClient, json = json),
            geminiService = GeminiNutritionService(httpClient = httpClient, json = json),
            anthropicService = AnthropicNutritionService(httpClient = httpClient, json = json),
            onDeviceService = service,
        )

        val settings = AppSettingsState(aiProvider = AiProvider.ON_DEVICE_NANO)
        assertTrue(settings.hasActiveAiKey)
        assertTrue(MlKitGeminiNanoBackend.MAX_OUTPUT_TOKENS in 1..256)

        val result = router.analyzeMeal(
            settings = settings,
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "pão com ovo",
            preferredMealSlot = MealSlot.SNACKS,
        )

        assertTrue(downloadCalled)
        assertEquals("Pão com Ovo", result.mealName)
        assertEquals("Snacks", result.mealSlot)
        assertEquals(290, result.calories)
    }

    @Test(expected = AiApiException::class)
    fun `onDeviceNutritionService throws AiApiException when device is unavailable`() = runTest {
        val unavailableBackend = object : OnDeviceNanoBackend {
            override suspend fun checkStatus(): OnDeviceAvailability = OnDeviceAvailability.UNAVAILABLE
            override fun download(): Flow<OnDeviceDownloadState> = flowOf()
            override suspend fun generateMealJson(
                jpegBytes: ByteArray?,
                systemPrompt: String,
                userPrompt: String,
            ): String = ""
        }

        val service = OnDeviceNutritionService(backend = unavailableBackend, json = json)
        service.analyzeMeal(byteArrayOf(1, 2, 3), "banana")
    }

    @Test
    fun `gemini anthropic and onDevice support text-only meal analysis without photo`() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val gemini = GeminiNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json)
        val claude = AnthropicNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json)

        // 1. Gemini text-only
        val wheyJson = """{"meal_name":"Whey Shake with Milk","meal_slot":"Snacks","calories":245,"protein_g":31.0,"carbs_g":14.0,"fat_g":6.0,"notes":"1 scoop whey + 200ml milk"}"""
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"content":{"parts":[{"text":${json.encodeToString(kotlinx.serialization.serializer<String>(), wheyJson)}}]},"finishReason":"STOP"}]}"""
            )
        )
        val geminiRes = gemini.analyzeMeal(
            apiKey = "AIza-test",
            model = "gemini-3.5-flash-lite",
            jpegBytes = null,
            voiceTranscript = "1 scoop whey + 200ml milk",
            localDateTimeIso = "2026-12-01T16:00:00",
        )
        assertEquals("Whey Shake with Milk", geminiRes.mealName)
        val geminiReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val geminiParts = geminiReq["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals(1, geminiParts.size)
        assertTrue(geminiParts[0].jsonObject["text"]!!.jsonPrimitive.content.contains("No photo was provided"))

        // 2. Anthropic text-only
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"msg_text","stop_reason":"end_turn","content":[{"type":"text","text":${json.encodeToString(kotlinx.serialization.serializer<String>(), wheyJson)}}]}"""
            )
        )
        val claudeRes = claude.analyzeMeal(
            apiKey = "sk-ant-test",
            model = "claude-haiku-5-5",
            jpegBytes = null,
            voiceTranscript = "1 scoop whey + 200ml milk",
            localDateTimeIso = "2026-12-01T16:00:00",
        )
        assertEquals(245, claudeRes.calories)
        val claudeReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val claudeBlocks = claudeReq["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals(1, claudeBlocks.size)
        assertEquals("text", claudeBlocks[0].jsonObject["type"]?.jsonPrimitive?.content)

        // 3. On-Device Gemini Nano text-only
        var receivedImage: ByteArray? = byteArrayOf(1)
        val nanoBackend = object : OnDeviceNanoBackend {
            override suspend fun checkStatus(): OnDeviceAvailability = OnDeviceAvailability.AVAILABLE
            override fun download(): Flow<OnDeviceDownloadState> = flowOf()
            override suspend fun generateMealJson(
                jpegBytes: ByteArray?,
                systemPrompt: String,
                userPrompt: String,
            ): String {
                receivedImage = jpegBytes
                return wheyJson
            }
        }
        val nanoService = OnDeviceNutritionService(backend = nanoBackend, json = json)
        val nanoRes = nanoService.analyzeMeal(
            jpegBytes = null,
            voiceTranscript = "1 scoop whey + 200ml milk",
            localDateTimeIso = "2026-12-01T16:00:00",
        )
        assertEquals(null, receivedImage)
        assertEquals(31.0, nanoRes.proteinG, 0.001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `text-only analysis rejects blank transcript when no photo is provided`() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val gemini = GeminiNutritionService(httpClient = httpClient, baseUrl = baseUrl, json = json)
        gemini.analyzeMeal(
            apiKey = "AIza-test",
            model = "gemini-3.5-flash-lite",
            jpegBytes = null,
            voiceTranscript = "   ",
        )
    }
}
