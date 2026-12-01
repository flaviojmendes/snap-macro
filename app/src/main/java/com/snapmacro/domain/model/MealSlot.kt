package com.snapmacro.domain.model

enum class MealSlot(
    val apiName: String,
    val displayName: String,
) {
    BREAKFAST("Breakfast", "Breakfast"),
    LUNCH("Lunch", "Lunch"),
    DINNER("Dinner", "Dinner"),
    SNACKS("Snacks", "Snacks");

    companion object {
        fun fromApiName(raw: String?): MealSlot {
            val normalized = raw?.trim()?.lowercase() ?: return SNACKS
            return when (normalized) {
                "breakfast" -> BREAKFAST
                "lunch" -> LUNCH
                "dinner" -> DINNER
                "snack", "snacks" -> SNACKS
                else -> entries.firstOrNull { it.apiName.equals(normalized, ignoreCase = true) } ?: SNACKS
            }
        }

        fun inferFromHour(hour: Int): MealSlot = when (hour) {
            in 5..10 -> BREAKFAST
            in 11..14 -> LUNCH
            in 18..22 -> DINNER
            else -> SNACKS
        }
    }
}
