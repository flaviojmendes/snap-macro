package com.snapmacro.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

data class RemainingMacroBudget(
    val caloriesLeft: Int,
    val proteinLeftG: Double,
    val carbsLeftG: Double,
    val fatLeftG: Double,
    val calorieGoal: Int,
    val proteinGoalG: Int,
    val carbsGoalG: Int,
    val fatGoalG: Int,
    val caloriesEaten: Int,
    val proteinEatenG: Double,
    val carbsEatenG: Double,
    val fatEatenG: Double,
) {
    val isOverCalorieGoal: Boolean
        get() = caloriesLeft <= 0
}

@Serializable
data class MacroCoachResponse(
    val summary: String = "",
    val recommendations: List<MacroCoachRecommendation> = emptyList(),
)

@Serializable
data class MacroCoachRecommendation(
    val rank: Int = 1,
    val badge: String = "Best Fit",
    @SerialName("meal_name")
    val mealName: String = "",
    @SerialName("meal_slot")
    val mealSlot: String = "Snacks",
    val calories: Int = 0,
    @SerialName("protein_g")
    val proteinG: Double = 0.0,
    @SerialName("carbs_g")
    val carbsG: Double = 0.0,
    @SerialName("fat_g")
    val fatG: Double = 0.0,
    @SerialName("why_it_fits")
    val whyItFits: String = "",
    @SerialName("portion_tip")
    val portionTip: String = "",
) {
    fun resolvedMealSlot(): MealSlot = MealSlot.fromApiName(mealSlot)

    fun toNutritionAnalysis(): NutritionAnalysis = NutritionAnalysis(
        mealName = mealName.trim().ifBlank { "Coach Pick" },
        mealSlot = resolvedMealSlot().apiName,
        calories = calories.coerceAtLeast(0),
        proteinG = proteinG.coerceAtLeast(0.0),
        carbsG = carbsG.coerceAtLeast(0.0),
        fatG = fatG.coerceAtLeast(0.0),
        notes = buildString {
            if (whyItFits.isNotBlank()) append(whyItFits.trim())
            if (portionTip.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(portionTip.trim())
            }
        }.ifBlank { "Suggested by BiteLog Macro Coach" },
    )
}
