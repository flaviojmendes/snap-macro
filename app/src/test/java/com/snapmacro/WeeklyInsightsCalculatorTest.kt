package com.snapmacro

import com.snapmacro.data.health.WeightDataPoint
import com.snapmacro.data.local.MealLogEntity
import com.snapmacro.data.local.SyncStatus
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.WeeklyInsightsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeeklyInsightsCalculatorTest {

    private fun meal(
        date: LocalDate,
        calories: Int,
        protein: Double = 40.0,
        carbs: Double = 50.0,
        fat: Double = 15.0,
    ): MealLogEntity = MealLogEntity(
        mealName = "Meal",
        mealSlot = MealSlot.LUNCH.apiName,
        calories = calories,
        proteinG = protein,
        carbsG = carbs,
        fatG = fat,
        notes = "",
        voiceTranscript = "",
        dateIso = date.toString(),
        createdAtEpochMs = 1_700_000_000_000L,
        status = SyncStatus.SYNCED,
    )

    @Test
    fun `computes averages across logged days, streak, net balance, and weight delta`() {
        val endDate = LocalDate.of(2026, 12, 2)
        val meals = listOf(
            meal(endDate.minusDays(2), calories = 1800, protein = 150.0, carbs = 180.0, fat = 55.0),
            meal(endDate.minusDays(1), calories = 1600, protein = 140.0, carbs = 160.0, fat = 50.0),
            meal(endDate, calories = 2000, protein = 160.0, carbs = 200.0, fat = 60.0),
        )
        val hcBurn = mapOf(
            endDate.minusDays(2).toString() to 2300,
            endDate.minusDays(1).toString() to 2400,
            endDate.toString() to 2200,
        )
        val weights = listOf(
            WeightDataPoint(endDate.minusDays(6).toString(), 80.4, 1L),
            WeightDataPoint(endDate.toString(), 79.8, 2L),
        )

        val summary = WeeklyInsightsCalculator.compute(
            endDate = endDate,
            rangeDays = 7,
            meals = meals,
            hcBurnByDate = hcBurn,
            manualDailyBurnKcal = 2100,
            calorieGoal = 1900,
            proteinGoalG = 150,
            carbsGoalG = 200,
            fatGoalG = 65,
            weightPoints = weights,
        )

        assertEquals(7, summary.days.size)
        assertEquals(3, summary.loggedDaysCount)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(1800, summary.avgCaloriesEaten)
        assertEquals(150, summary.avgProteinG)
        assertEquals(180, summary.avgCarbsG)
        assertEquals(55, summary.avgFatG)
        // Net: (1800-2300) + (1600-2400) + (2000-2200) = -500 - 800 - 200 = -1500
        assertEquals(-1500, summary.totalNetCalories)
        assertEquals(-1500.0 / 7700.0, summary.projectedWeightDeltaKg, 0.0001)
        assertEquals(79.8, summary.latestWeightKg ?: 0.0, 0.001)
        assertEquals(-0.6, summary.weightDeltaKg ?: 0.0, 0.001)
    }

    @Test
    fun `streak stays alive if today is not logged yet but yesterday was`() {
        val endDate = LocalDate.of(2026, 12, 2)
        val meals = listOf(
            meal(endDate.minusDays(2), calories = 1900),
            meal(endDate.minusDays(1), calories = 1850),
        )

        val summary = WeeklyInsightsCalculator.compute(
            endDate = endDate,
            rangeDays = 7,
            meals = meals,
            hcBurnByDate = emptyMap(),
            manualDailyBurnKcal = 2200,
            calorieGoal = 2000,
            proteinGoalG = 150,
            carbsGoalG = 200,
            fatGoalG = 65,
            weightPoints = emptyList(),
        )

        assertEquals(2, summary.currentStreakDays)
        assertNull(summary.latestWeightKg)
        assertNull(summary.weightDeltaKg)
    }
}
