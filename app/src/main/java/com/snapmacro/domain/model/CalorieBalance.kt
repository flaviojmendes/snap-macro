package com.snapmacro.domain.model

import java.util.Locale
import kotlin.math.abs

enum class BurnSource(val label: String) {
    HEALTH_CONNECT("Health Connect"),
    HEALTH_CONNECT_CACHED("Health Connect"),
    MANUAL_ESTIMATE("Daily estimate"),
}

data class CalorieBalanceSummary(
    val caloriesSpent: Int,
    val caloriesConsumed: Int,
    val burnSource: BurnSource,
    val updatedAtEpochMs: Long? = null,
) {
    /** Negative = calorie deficit (losing weight); Positive = surplus (gaining weight). */
    val netCalories: Int
        get() = caloriesConsumed - caloriesSpent

    val isDeficit: Boolean
        get() = netCalories < 0

    val isSurplus: Boolean
        get() = netCalories > 0

    /** Estimated body-mass delta today using ~7,700 kcal per kg of body fat. */
    val weightDeltaKg: Double
        get() = netCalories.toDouble() / KCAL_PER_KG

    val weeklyProjectedKg: Double
        get() = weightDeltaKg * 7.0

    fun formattedKgDelta(): String {
        val absKg = abs(weightDeltaKg)
        if (absKg < 0.005) return "0.00 kg"
        val sign = if (weightDeltaKg < 0.0) "-" else "+"
        return String.format(Locale.US, "%s%.2f kg", sign, absKg)
    }

    fun formattedGramsDelta(): String {
        val grams = kotlin.math.round(weightDeltaKg * 1000.0).toInt()
        return when {
            grams < 0 -> "${grams}g"
            grams > 0 -> "+${grams}g"
            else -> "0g"
        }
    }

    fun formattedNetKcal(): String = when {
        netCalories < 0 -> "$netCalories kcal"
        netCalories > 0 -> "+$netCalories kcal"
        else -> "0 kcal"
    }

    fun statusHeadline(): String {
        val absKg = abs(weightDeltaKg)
        return when {
            absKg < 0.005 -> "Maintaining today"
            weightDeltaKg < 0.0 -> String.format(Locale.US, "Losing %.2f kg today", absKg)
            else -> String.format(Locale.US, "Gaining %.2f kg today", absKg)
        }
    }

    fun weeklyPaceLabel(): String {
        val absWeekly = abs(weeklyProjectedKg)
        return when {
            absWeekly < 0.05 -> "Even pace this week"
            weeklyProjectedKg < 0.0 -> String.format(Locale.US, "≈ -%.2f kg/wk pace", absWeekly)
            else -> String.format(Locale.US, "≈ +%.2f kg/wk pace", absWeekly)
        }
    }

    companion object {
        const val KCAL_PER_KG = 7700.0
    }
}
