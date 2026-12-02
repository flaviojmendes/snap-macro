package com.snapmacro

import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.data.remote.AiMacroCoachService
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.RemainingMacroBudget
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiMacroCoachServiceTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun sampleBudget() = RemainingMacroBudget(
        caloriesLeft = 620,
        proteinLeftG = 52.0,
        carbsLeftG = 48.0,
        fatLeftG = 20.0,
        calorieGoal = 2000,
        proteinGoalG = 150,
        carbsGoalG = 200,
        fatGoalG = 65,
        caloriesEaten = 1380,
        proteinEatenG = 98.0,
        carbsEatenG = 152.0,
        fatEatenG = 45.0,
    )

    @Test
    fun `gemini coach sends multiple option photos and parses ranked recommendations`() = runBlocking {
        val coachJson = """
            {
              "summary": "From your two menu photos, Grilled Chicken Quinoa Bowl best closes your 52g protein gap.",
              "recommendations": [
                {
                  "rank": 1,
                  "badge": "Best Fit",
                  "meal_name": "Grilled Chicken Quinoa Bowl",
                  "meal_slot": "Dinner",
                  "calories": 560,
                  "protein_g": 49.0,
                  "carbs_g": 44.0,
                  "fat_g": 16.0,
                  "why_it_fits": "Hits 94% of your remaining protein while staying 60 kcal under target.",
                  "portion_tip": "Ask for dressing on the side."
                },
                {
                  "rank": 2,
                  "badge": "Lighter Pick",
                  "meal_name": "Tuna Sashimi & Edamame",
                  "meal_slot": "Dinner",
                  "calories": 410,
                  "protein_g": 45.0,
                  "carbs_g": 22.0,
                  "fat_g": 12.0,
                  "why_it_fits": "Very lean protein option with extra calorie headroom.",
                  "portion_tip": ""
                }
              ]
            }
        """.trimIndent()

        val geminiEnvelope = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": ${kotlinx.serialization.json.JsonPrimitive(coachJson)} }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(geminiEnvelope))

        val service = AiMacroCoachService(
            httpClient = OkHttpClient(),
            geminiBaseUrlOverride = server.url("/").toString().trimEnd('/'),
        )
        val settings = AppSettingsState(
            aiProvider = AiProvider.GEMINI,
            providerApiKeys = mapOf(AiProvider.GEMINI to "test-gemini-key"),
            providerModels = mapOf(AiProvider.GEMINI to "gemini-2.5-flash"),
        )

        val result = service.suggestMeals(
            settings = settings,
            budget = sampleBudget(),
            optionImagesJpeg = listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5, 6)),
            userPrompt = "Pick the best dinner option from these two photos",
            preferredMealSlot = MealSlot.DINNER,
            eatenMealNames = listOf("Greek Yogurt Bowl", "Turkey Wrap"),
        )

        val recorded = server.takeRequest()
        val requestBody = recorded.body.readUtf8()
        assertTrue(requestBody.contains("REMAINING BUDGET: 620 kcal"))
        assertTrue(requestBody.contains("Attached option photos: 2 photo(s)"))
        assertEquals(2, Regex("inline_data").findAll(requestBody).count())

        assertEquals(2, result.recommendations.size)
        val top = result.recommendations.first()
        assertEquals("Grilled Chicken Quinoa Bowl", top.mealName)
        assertEquals("Dinner", top.mealSlot)
        assertEquals(560, top.calories)
        assertEquals("Ask for dressing on the side.", top.portionTip)

        val analysis = top.toNutritionAnalysis()
        assertEquals("Grilled Chicken Quinoa Bowl", analysis.mealName)
        assertEquals(560, analysis.calories)
        assertTrue(analysis.notes.contains("Ask for dressing on the side."))
    }

    @Test
    fun `parseAndNormalize strips markdown fences and clamps negative values`() {
        val service = AiMacroCoachService(httpClient = OkHttpClient())
        val raw = """
            ```json
            {
              "summary": "Quick protein boost.",
              "recommendations": [
                {
                  "rank": 99,
                  "badge": "",
                  "meal_name": "  Skyr & Whey Shake ",
                  "meal_slot": "Snacks",
                  "calories": 280,
                  "protein_g": 42.0,
                  "carbs_g": -5.0,
                  "fat_g": 2.0,
                  "why_it_fits": "Fills remaining protein fast."
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = service.parseAndNormalize(raw, preferredMealSlot = MealSlot.SNACKS)
        assertEquals(1, parsed.recommendations.size)
        val rec = parsed.recommendations.first()
        assertEquals(1, rec.rank)
        assertEquals("Best Fit", rec.badge)
        assertEquals("Skyr & Whey Shake", rec.mealName)
        assertEquals(0.0, rec.carbsG, 0.001)
    }
}
