package com.snapmacro

import com.snapmacro.data.remote.BarcodeLookupResult
import com.snapmacro.data.remote.BarcodeServingBasis
import com.snapmacro.data.remote.OpenFoodFactsService
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenFoodFactsServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var service: OpenFoodFactsService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        service = OpenFoodFactsService(
            httpClient = OkHttpClient(),
            baseUrl = server.url("/").toString().trimEnd('/'),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `lookupBarcode parses per-serving and per-100g macros and scales cleanly`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "code": "3017624010701",
                      "status": 1,
                      "product": {
                        "product_name": "Nutella",
                        "brands": "Ferrero, Nutella",
                        "serving_size": "15 g",
                        "serving_quantity": 15,
                        "nutriments": {
                          "energy-kcal_100g": 539,
                          "energy-kcal_serving": 81,
                          "proteins_100g": 6.3,
                          "proteins_serving": 0.9,
                          "carbohydrates_100g": 57.5,
                          "carbohydrates_serving": 8.6,
                          "fat_100g": 30.9,
                          "fat_serving": 4.6
                        }
                      }
                    }
                    """.trimIndent()
                )
        )

        val result = service.lookupBarcode("3017624010701")
        assertTrue(result is BarcodeLookupResult.Found)
        val product = (result as BarcodeLookupResult.Found).product

        assertEquals("Nutella (Ferrero)", product.displayTitle)
        assertEquals(BarcodeServingBasis.PER_SERVING, product.defaultBasis)
        assertTrue(product.hasServingOption)
        assertTrue(product.hasPer100gOption)

        val oneServing = product.calculateMacros(BarcodeServingBasis.PER_SERVING, 1.0)
        assertEquals(81, oneServing.calories)
        assertEquals(0.9, oneServing.proteinG, 0.01)
        assertEquals(8.6, oneServing.carbsG, 0.01)
        assertEquals(4.6, oneServing.fatG, 0.01)

        val twoServings = product.calculateMacros(BarcodeServingBasis.PER_SERVING, 2.0)
        assertEquals(162, twoServings.calories)
        assertEquals(17.2, twoServings.carbsG, 0.01)

        val half100g = product.calculateMacros(BarcodeServingBasis.PER_100G, 0.5)
        assertEquals(270, half100g.calories)
        assertEquals(3.15, half100g.proteinG, 0.01)

        val req = server.takeRequest()
        assertTrue(req.path!!.startsWith("/api/v2/product/3017624010701.json"))
        assertTrue(req.getHeader("User-Agent")!!.contains("BiteLog"))
    }

    @Test
    fun `lookupBarcode converts kJ per 100g and scales to serving_quantity when per-serving fields are missing`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "code": "8712345678901",
                      "status": 1,
                      "product": {
                        "product_name": "Protein Bar",
                        "serving_size": "1 bar (50g)",
                        "nutriments": {
                          "energy-kj_100g": 1673.6,
                          "proteins_100g": 36.0,
                          "carbohydrates_100g": 30.0,
                          "fat_100g": 12.0
                        }
                      }
                    }
                    """.trimIndent()
                )
        )

        val result = service.lookupBarcode("8712345678901")
        assertTrue(result is BarcodeLookupResult.Found)
        val product = (result as BarcodeLookupResult.Found).product

        // 1673.6 kJ / 4.184 = 400 kcal per 100g -> 200 kcal per 50g bar
        val oneBar = product.calculateMacros(BarcodeServingBasis.PER_SERVING, 1.0)
        assertEquals(200, oneBar.calories)
        assertEquals(18.0, oneBar.proteinG, 0.01)
        assertEquals(15.0, oneBar.carbsG, 0.01)
        assertEquals(6.0, oneBar.fatG, 0.01)
    }

    @Test
    fun `lookupBarcode returns NotFound for 404 or status 0`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"status":0}"""))
        val notFound404 = service.lookupBarcode("0000000000000")
        assertTrue(notFound404 is BarcodeLookupResult.NotFound)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":"123456","status":0}"""))
        val notFoundStatus = service.lookupBarcode("123456")
        assertTrue(notFoundStatus is BarcodeLookupResult.NotFound)
    }
}
