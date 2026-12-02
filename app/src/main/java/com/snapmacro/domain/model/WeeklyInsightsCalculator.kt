package com.snapmacro.domain.model

import com.snapmacro.data.health.WeightDataPoint
import com.snapmacro.data.local.MealLogEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class DailyInsightPoint(
    val dateIso: String,
    val shortDayLabel: String,
    val shortDateLabel: String,
    val caloriesEaten: Int,
    val caloriesBurned: Int,
    val calorieGoal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val mealCount: Int,
) {
    val isLogged: Boolean
        get() = mealCount > 0 || caloriesEaten > 0

    val netCalories: Int
        get() = caloriesEaten - caloriesBurned

    val isOverGoal: Boolean
        get() = calorieGoal > 0 && caloriesEaten > calorieGoal
}

data class WeeklyInsightsSummary(
    val rangeDays: Int,
    val days: List<DailyInsightPoint>,
    val loggedDaysCount: Int,
    val currentStreakDays: Int,
    val avgCaloriesEaten: Int,
    val avgProteinG: Int,
    val avgCarbsG: Int,
    val avgFatG: Int,
    val calorieGoal: Int,
    val proteinGoalG: Int,
    val carbsGoalG: Int,
    val fatGoalG: Int,
    val totalNetCalories: Int,
    val projectedWeightDeltaKg: Double,
    val weightPoints: List<WeightDataPoint>,
    val latestWeightKg: Double?,
    val weightDeltaKg: Double?,
)

object WeeklyInsightsCalculator {

    private const val KCAL_PER_KG_BODY_WEIGHT = 7700.0
    private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
    private val DATE_FORMAT = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())

    fun compute(
        endDate: LocalDate,
        rangeDays: Int,
        meals: List<MealLogEntity>,
        hcBurnByDate: Map<String, Int>,
        manualDailyBurnKcal: Int,
        calorieGoal: Int,
        proteinGoalG: Int,
        carbsGoalG: Int,
        fatGoalG: Int,
        weightPoints: List<WeightDataPoint>,
    ): WeeklyInsightsSummary {
        val safeRange = rangeDays.coerceIn(1, 30)
        val safeManualBurn = manualDailyBurnKcal.coerceAtLeast(500)
        val mealsByDate = meals.groupBy { it.dateIso }

        val days = (safeRange - 1 downTo 0).map { offset ->
            val date = endDate.minusDays(offset.toLong())
            val iso = date.toString()
            val dayMeals = mealsByDate[iso].orEmpty()
            val eaten = dayMeals.sumOf { it.calories }
            val protein = dayMeals.sumOf { it.proteinG }
            val carbs = dayMeals.sumOf { it.carbsG }
            val fat = dayMeals.sumOf { it.fatG }
            val burned = hcBurnByDate[iso]?.takeIf { it > 0 } ?: safeManualBurn

            DailyInsightPoint(
                dateIso = iso,
                shortDayLabel = date.format(DAY_FORMAT).take(3),
                shortDateLabel = date.format(DATE_FORMAT),
                caloriesEaten = eaten,
                caloriesBurned = burned,
                calorieGoal = calorieGoal.coerceAtLeast(1),
                proteinG = protein,
                carbsG = carbs,
                fatG = fat,
                mealCount = dayMeals.size,
            )
        }

        val loggedDays = days.filter { it.isLogged }
        val loggedCount = loggedDays.size
        val avgCalories = if (loggedCount > 0) {
            (loggedDays.sumOf { it.caloriesEaten }.toDouble() / loggedCount).roundToInt()
        } else {
            0
        }
        val avgProtein = if (loggedCount > 0) {
            (loggedDays.sumOf { it.proteinG } / loggedCount).roundToInt()
        } else {
            0
        }
        val avgCarbs = if (loggedCount > 0) {
            (loggedDays.sumOf { it.carbsG } / loggedCount).roundToInt()
        } else {
            0
        }
        val avgFat = if (loggedCount > 0) {
            (loggedDays.sumOf { it.fatG } / loggedCount).roundToInt()
        } else {
            0
        }

        val totalNet = loggedDays.sumOf { it.netCalories }
        val projectedDeltaKg = totalNet.toDouble() / KCAL_PER_KG_BODY_WEIGHT

        // Compute logging streak walking backwards from endDate (allowing today to still be in progress)
        var streak = 0
        val startIndex = if (days.lastOrNull()?.isLogged == true) {
            days.lastIndex
        } else {
            days.lastIndex - 1
        }
        for (i in startIndex downTo 0) {
            if (days[i].isLogged) {
                streak++
            } else {
                break
            }
        }

        val sortedWeights = weightPoints.sortedBy { it.dateIso }
        val latestWeight = sortedWeights.lastOrNull()?.weightKg
        val weightDelta = if (sortedWeights.size >= 2) {
            sortedWeights.last().weightKg - sortedWeights.first().weightKg
        } else {
            null
        }

        return WeeklyInsightsSummary(
            rangeDays = safeRange,
            days = days,
            loggedDaysCount = loggedCount,
            currentStreakDays = streak,
            avgCaloriesEaten = avgCalories,
            avgProteinG = avgProtein,
            avgCarbsG = avgCarbs,
            avgFatG = avgFat,
            calorieGoal = calorieGoal,
            proteinGoalG = proteinGoalG,
            carbsGoalG = carbsGoalG,
            fatGoalG = fatGoalG,
            totalNetCalories = totalNet,
            projectedWeightDeltaKg = projectedDeltaKg,
            weightPoints = sortedWeights,
            latestWeightKg = latestWeight,
            weightDeltaKg = weightDelta,
        )
    }
}
