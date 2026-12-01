package com.snapmacro.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NutritionAnalysis(
    @SerialName("meal_name")
    val mealName: String,
    @SerialName("meal_slot")
    val mealSlot: String,
    @SerialName("calories")
    val calories: Int,
    @SerialName("protein_g")
    val proteinG: Double,
    @SerialName("carbs_g")
    val carbsG: Double,
    @SerialName("fat_g")
    val fatG: Double,
    @SerialName("notes")
    val notes: String,
) {
    fun resolvedMealSlot(): MealSlot = MealSlot.fromApiName(mealSlot)
}
