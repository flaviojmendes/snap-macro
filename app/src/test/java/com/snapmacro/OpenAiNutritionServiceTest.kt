package com.snapmacro

import com.snapmacro.data.remote.OpenAiApiException
import com.snapmacro.data.remote.OpenAiNutritionService
import com.snapmacro.domain.model.MealSlot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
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
import org.junit.Before
import org.junit.Test
import java.util.Base64

class OpenAiNutritionServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var service: OpenAiNutritionService
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        service = OpenAiNutritionService(
            httpClient = OkHttpClient(),
            baseUrl = baseUrl,
            json = json,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `analyzeMeal sends structured outputs schema and deserializes response`() = runTest {
        val structuredJson = """
            {
              "meal_name": "2 ovos cozidos, torrada com Nutella",
              "meal_slot": "Breakfast",
              "calories": 385,
              "protein_g": 16.5,
              "carbs_g": 31.0,
              "fat_g": 21.2,
              "notes": "2 large boiled eggs (~140 kcal), 1 slice whole wheat toast (~85 kcal), 1 tbsp Nutella (~160 kcal)."
            }
        """.trimIndent()

        val completionBody = """
            {
              "id": "chatcmpl-test-123",
              "object": "chat.completion",
              "model": "gpt-5",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": ${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)},
                    "refusal": null
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(completionBody),
        )

        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x10, 0x20)
        val result = service.analyzeMeal(
            apiKey = "  sk-test-12345  ",
            model = "gpt-5",
            jpegBytes = fakeJpeg,
            voiceTranscript = "dois ovos cozidos, uma colher de Nutella e uma torrada",
            localDateTimeIso = "2025-05-10T08:15:00",
        )

        assertEquals("2 ovos cozidos, torrada com Nutella", result.mealName)
        assertEquals("Breakfast", result.mealSlot)
        assertEquals(385, result.calories)
        assertEquals(16.5, result.proteinG, 0.001)
        assertEquals(31.0, result.carbsG, 0.001)
        assertEquals(21.2, result.fatG, 0.001)
        assertTrue(result.notes.contains("Nutella"))

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1/chat/completions", recorded.path)
        assertEquals("Bearer sk-test-12345", recorded.getHeader("Authorization"))

        val reqJson = json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        assertEquals("gpt-5", reqJson["model"]?.jsonPrimitive?.content)
        assertEquals(8192, reqJson["max_completion_tokens"]?.jsonPrimitive?.intOrNull)
        assertEquals("low", reqJson["reasoning_effort"]?.jsonPrimitive?.content)
        assertFalse(reqJson.containsKey("temperature"))

        val responseFormat = reqJson["response_format"]!!.jsonObject
        assertEquals("json_schema", responseFormat["type"]?.jsonPrimitive?.content)
        val jsonSchema = responseFormat["json_schema"]!!.jsonObject
        assertEquals(true, jsonSchema["strict"]?.jsonPrimitive?.booleanOrNull)

        val messages = reqJson["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]?.jsonPrimitive?.content)

        val userMsg = messages[1].jsonObject
        assertEquals("user", userMsg["role"]?.jsonPrimitive?.content)
        val contentParts = userMsg["content"]!!.jsonArray
        assertEquals(2, contentParts.size)

        val textPart = contentParts[0].jsonObject
        assertEquals("text", textPart["type"]?.jsonPrimitive?.content)
        val textValue = textPart["text"]!!.jsonPrimitive.content
        assertTrue(textValue.contains("dois ovos cozidos, uma colher de Nutella e uma torrada"))
        assertTrue(textValue.contains("2025-05-10T08:15:00"))

        val imagePart = contentParts[1].jsonObject
        assertEquals("image_url", imagePart["type"]?.jsonPrimitive?.content)
        val expectedBase64 = Base64.getEncoder().encodeToString(fakeJpeg)
        val imageUrl = imagePart["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        assertEquals("data:image/jpeg;base64,$expectedBase64", imageUrl)
    }

    @Test(expected = OpenAiApiException::class)
    fun `analyzeMeal throws OpenAiApiException on HTTP error`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"message":"Incorrect API key provided"}}"""),
        )

        service.analyzeMeal(
            apiKey = "sk-invalid",
            model = "gpt-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "banana",
            localDateTimeIso = "2025-05-10T10:00:00",
        )
    }

    @Test(expected = OpenAiApiException::class)
    fun `analyzeMeal throws OpenAiApiException on model refusal`() = runTest {
        val refusalBody = """
            {
              "id": "chatcmpl-refusal",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": null,
                    "refusal": "Unable to analyze non-food image."
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(refusalBody),
        )

        service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "",
            localDateTimeIso = "2025-05-10T12:00:00",
        )
    }

    @Test(expected = OpenAiApiException::class)
    fun `analyzeMeal throws OpenAiApiException on malformed JSON content`() = runTest {
        val badContentBody = """
            {
              "id": "chatcmpl-bad-json",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": "not valid json"
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(badContentBody),
        )

        service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-5-mini",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "apple",
            localDateTimeIso = "2025-05-10T15:00:00",
        )
    }

    @Test
    fun `analyzeMeal preserves explicit preferredMealSlot in prompt and result`() = runTest {
        val structuredJson = """
            {
              "meal_name": "Eggs and Toast",
              "meal_slot": "Breakfast",
              "calories": 320,
              "protein_g": 18.0,
              "carbs_g": 24.0,
              "fat_g": 16.0,
              "notes": "2 eggs and 1 toast"
            }
        """.trimIndent()

        val completionBody = """
            {
              "id": "chatcmpl-slot-override",
              "choices": [
                {
                  "index": 0,
                  "message": {
                    "role": "assistant",
                    "content": ${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}
                  },
                  "finish_reason": "stop"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(completionBody),
        )

        val result = service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "brinner eggs",
            localDateTimeIso = "2025-05-10T19:30:00",
            preferredMealSlot = MealSlot.DINNER,
        )

        assertEquals("Dinner", result.mealSlot)
        val recorded = server.takeRequest()
        val reqJson = json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        val textValue = reqJson["messages"]!!
            .jsonArray[1].jsonObject["content"]!!
            .jsonArray[0].jsonObject["text"]!!
            .jsonPrimitive.content
        assertTrue(textValue.contains("User-selected meal_slot: \"Dinner\""))
    }

    @Test
    fun `analyzeMeal omits reasoning_effort for non-reasoning model gpt-4_1`() = runTest {
        val structuredJson = """
            {"meal_name":"Banana","meal_slot":"Snacks","calories":105,"protein_g":1.3,"carbs_g":27.0,"fat_g":0.4,"notes":"1 medium banana"}
        """.trimIndent()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}},"finish_reason":"stop"}]}""",
                ),
        )

        val result = service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-4.1",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "banana",
            localDateTimeIso = "2025-05-10T16:00:00",
        )

        assertEquals("Banana", result.mealName)
        val reqJson = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertFalse(reqJson.containsKey("reasoning_effort"))
        assertEquals(8192, reqJson["max_completion_tokens"]?.jsonPrimitive?.intOrNull)
    }

    @Test
    fun `analyzeMeal retries without max_completion_tokens when finish_reason is length with empty content`() = runTest {
        val structuredJson = """
            {"meal_name":"Café com Leite","meal_slot":"Breakfast","calories":120,"protein_g":6.0,"carbs_g":9.0,"fat_g":6.0,"notes":"200ml"}
        """.trimIndent()

        // First response: reasoning exhausted token cap, empty content
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"choices":[{"message":{"role":"assistant","content":""},"finish_reason":"length"}]}"""),
        )
        // Second response: retry succeeds
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}},"finish_reason":"stop"}]}""",
                ),
        )

        val result = service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "café com leite",
            localDateTimeIso = "2025-05-10T08:00:00",
        )

        assertEquals("Café com Leite", result.mealName)
        assertEquals(120, result.calories)

        val firstReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertTrue(firstReq.containsKey("max_completion_tokens"))

        val secondReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertFalse(secondReq.containsKey("max_completion_tokens"))
    }

    @Test
    fun `analyzeMeal retries without reasoning_effort if model rejects parameter`() = runTest {
        val structuredJson = """
            {"meal_name":"Toast","meal_slot":"Breakfast","calories":90,"protein_g":3.0,"carbs_g":16.0,"fat_g":1.0,"notes":"1 slice"}
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"message":"Unsupported parameter: 'reasoning_effort' is not supported with this model."}}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}},"finish_reason":"stop"}]}""",
                ),
        )

        val result = service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "toast",
            localDateTimeIso = "2025-05-10T08:00:00",
        )

        assertEquals("Toast", result.mealName)
        val firstReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertTrue(firstReq.containsKey("reasoning_effort"))

        val secondReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertFalse(secondReq.containsKey("reasoning_effort"))
    }

    @Test(expected = OpenAiApiException::class)
    fun `analyzeMeal throws OpenAiApiException on empty string content`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"choices":[{"message":{"role":"assistant","content":""},"finish_reason":"stop"}]}"""),
        )

        service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-5",
            jpegBytes = byteArrayOf(1, 2, 3),
            voiceTranscript = "apple",
            localDateTimeIso = "2025-05-10T15:00:00",
        )
    }

    @Test
    fun `analyzeMeal defaults blank model to gpt-6_1-terra and sets low reasoning effort for gpt-6 family`() = runTest {
        val structuredJson = """
            {"meal_name":"Grilled Chicken Bowl","meal_slot":"Lunch","calories":540,"protein_g":42.0,"carbs_g":48.0,"fat_g":16.0,"notes":"180g chicken breast, rice, broccoli"}
        """.trimIndent()

        for (inputModel in listOf("", "gpt-6.1-terra", "gpt-6-luna", "gpt-6.1-sol")) {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"choices":[{"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}},"finish_reason":"stop"}]}""",
                    ),
            )

            val result = service.analyzeMeal(
                apiKey = "sk-test",
                model = inputModel,
                jpegBytes = byteArrayOf(1, 2, 3),
                voiceTranscript = "chicken bowl",
                localDateTimeIso = "2026-11-16T12:15:00",
            )

            assertEquals("Grilled Chicken Bowl", result.mealName)
            val reqJson = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            val expectedModel = inputModel.ifBlank { OpenAiNutritionService.DEFAULT_MODEL }
            assertEquals(expectedModel, reqJson["model"]?.jsonPrimitive?.content)
            assertEquals("low", reqJson["reasoning_effort"]?.jsonPrimitive?.content)
            assertEquals(8192, reqJson["max_completion_tokens"]?.jsonPrimitive?.intOrNull)
            assertFalse(reqJson.containsKey("temperature"))
        }
    }

    @Test
    fun `analyzeMeal supports text-only voice description without image_url part`() = runTest {
        val structuredJson = """
            {"meal_name":"Whey + Milk + Banana","meal_slot":"Snacks","calories":350,"protein_g":32.0,"carbs_g":40.0,"fat_g":6.0,"notes":"1 scoop whey, 200ml milk, 1 medium banana"}
        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":${json.encodeToString(kotlinx.serialization.serializer<String>(), structuredJson)}},"finish_reason":"stop"}]}""",
                ),
        )

        val result = service.analyzeMeal(
            apiKey = "sk-test",
            model = "gpt-6.1-terra",
            jpegBytes = null,
            voiceTranscript = "1 scoop whey, 200ml milk, 1 banana",
            localDateTimeIso = "2026-12-01T16:30:00",
        )

        assertEquals("Whey + Milk + Banana", result.mealName)
        assertEquals(350, result.calories)

        val reqJson = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val userContent = reqJson["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertEquals(1, userContent.size)
        assertEquals("text", userContent[0].jsonObject["type"]?.jsonPrimitive?.content)
        assertTrue(userContent[0].jsonObject["text"]!!.jsonPrimitive.content.contains("No photo was provided"))
    }
}
