package com.snapmacro

import com.snapmacro.data.local.AppSettingsState
import com.snapmacro.data.local.MealLogEntity
import com.snapmacro.data.local.SyncStatus
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.ui.home.DailyMacroGoals
import com.snapmacro.ui.home.HomeUiState
import com.snapmacro.ui.navigation.CaptureLaunchRequest
import com.snapmacro.ui.navigation.CaptureStartMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HomeJourneyTest {

    @Test
    fun `favoriteKey normalizes case and surrounding whitespace`() {
        val keyA = HomeUiState.favoriteKey("  Greek Yogurt Bowl ", 340)
        val keyB = HomeUiState.favoriteKey("greek yogurt bowl", 340)
        val keyDifferentCalories = HomeUiState.favoriteKey("greek yogurt bowl", 420)

        assertEquals(keyA, keyB)
        assertFalse(keyA == keyDifferentCalories)
    }

    @Test
    fun `isFavorited matches meals against normalized favoriteKeys`() {
        val meal = MealLogEntity(
            id = 1L,
            mealName = "Oatmeal & Whey",
            mealSlot = MealSlot.BREAKFAST.apiName,
            calories = 460,
            proteinG = 35.0,
            carbsG = 52.0,
            fatG = 11.0,
            notes = "",
            voiceTranscript = "",
            dateIso = LocalDate.now().toString(),
            createdAtEpochMs = 1_700_000_000_000L,
            status = SyncStatus.SYNCED,
        )
        val stateWithFavorite = HomeUiState(
            favoriteKeys = setOf(HomeUiState.favoriteKey("oatmeal & whey ", 460)),
        )
        val stateWithoutFavorite = HomeUiState(
            favoriteKeys = setOf(HomeUiState.favoriteKey("Chicken Salad", 510)),
        )

        assertTrue(stateWithFavorite.isFavorited(meal))
        assertFalse(stateWithoutFavorite.isFavorited(meal))
    }

    @Test
    fun `isViewingToday reflects whether selectedDateIso matches today`() {
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)

        assertTrue(HomeUiState(selectedDateIso = today.toString()).isViewingToday)
        assertFalse(HomeUiState(selectedDateIso = yesterday.toString()).isViewingToday)
    }

    @Test
    fun `daily macro goals default to sensible baseline targets`() {
        val goals = DailyMacroGoals()
        assertEquals(AppSettingsState.DEFAULT_CALORIE_GOAL, goals.calories)
        assertEquals(AppSettingsState.DEFAULT_PROTEIN_GOAL_G, goals.proteinG)
        assertEquals(AppSettingsState.DEFAULT_CARBS_GOAL_G, goals.carbsG)
        assertEquals(AppSettingsState.DEFAULT_FAT_GOAL_G, goals.fatG)
    }

    @Test
    fun `capture launch request preserves explicit targetDateIso`() {
        val yesterdayIso = LocalDate.now().minusDays(1).toString()
        val request = CaptureLaunchRequest(
            nonce = 7,
            mode = CaptureStartMode.VOICE_TEXT,
            targetDateIso = yesterdayIso,
        )
        assertEquals(yesterdayIso, request.targetDateIso)
        assertEquals(CaptureStartMode.VOICE_TEXT, request.mode)
    }
}
