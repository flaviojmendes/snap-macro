package com.snapmacro

import com.snapmacro.domain.model.BurnSource
import com.snapmacro.domain.model.CalorieBalanceSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieBalanceTest {

    @Test
    fun `calorie deficit computes kg lost today and weekly pace`() {
        val summary = CalorieBalanceSummary(
            caloriesSpent = 2400,
            caloriesConsumed = 1630,
            burnSource = BurnSource.HEALTH_CONNECT,
        )

        assertEquals(-770, summary.netCalories)
        assertTrue(summary.isDeficit)
        assertFalse(summary.isSurplus)
        assertEquals(-0.10, summary.weightDeltaKg, 0.0001)
        assertEquals("-0.10 kg", summary.formattedKgDelta())
        assertEquals("-100g", summary.formattedGramsDelta())
        assertEquals("-770 kcal", summary.formattedNetKcal())
        assertEquals("Losing 0.10 kg today", summary.statusHeadline())
        assertEquals("≈ -0.70 kg/wk pace", summary.weeklyPaceLabel())
    }

    @Test
    fun `calorie surplus computes kg gained today`() {
        val summary = CalorieBalanceSummary(
            caloriesSpent = 2000,
            caloriesConsumed = 2385,
            burnSource = BurnSource.MANUAL_ESTIMATE,
        )

        assertEquals(385, summary.netCalories)
        assertTrue(summary.isSurplus)
        assertFalse(summary.isDeficit)
        assertEquals(0.05, summary.weightDeltaKg, 0.0001)
        assertEquals("+0.05 kg", summary.formattedKgDelta())
        assertEquals("+50g", summary.formattedGramsDelta())
        assertEquals("+385 kcal", summary.formattedNetKcal())
        assertEquals("Gaining 0.05 kg today", summary.statusHeadline())
        assertEquals("≈ +0.35 kg/wk pace", summary.weeklyPaceLabel())
    }

    @Test
    fun `balanced calories report maintenance`() {
        val summary = CalorieBalanceSummary(
            caloriesSpent = 2200,
            caloriesConsumed = 2200,
            burnSource = BurnSource.MANUAL_ESTIMATE,
        )

        assertEquals(0, summary.netCalories)
        assertFalse(summary.isDeficit)
        assertFalse(summary.isSurplus)
        assertEquals("0.00 kg", summary.formattedKgDelta())
        assertEquals("0g", summary.formattedGramsDelta())
        assertEquals("0 kcal", summary.formattedNetKcal())
        assertEquals("Maintaining today", summary.statusHeadline())
        assertEquals("Even pace this week", summary.weeklyPaceLabel())
    }
}
