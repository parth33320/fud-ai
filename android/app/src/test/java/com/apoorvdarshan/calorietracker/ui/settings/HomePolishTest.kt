package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.data.DEFAULT_HIDE_VOICE_SHORTCUT
import com.apoorvdarshan.calorietracker.models.BaselineExtras
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePolishTest {
    @After
    fun reset() {
        AppColors.setFlareMode(false)
        AppColors.setThemeColor(AppThemeColor.FUD_PINK)
    }

    @Test
    fun baselineExtrasAreHiddenByDefault() {
        assertFalse(BaselineExtras.shown(stored = null, launchPromptsEnabled = false))
        assertTrue(BaselineExtras.shown(stored = true, launchPromptsEnabled = false))
        // Announcements on launch also brings them back.
        assertTrue(BaselineExtras.shown(stored = null, launchPromptsEnabled = true))
        assertEquals(
            setOf(SettingsCategory.COMPUTER_LINK, SettingsCategory.CHATGPT_LINK, SettingsCategory.SUPPORT),
            SettingsCategory.hidden(extrasShown = false, workoutsTabShown = true)
        )
        assertEquals(emptySet<SettingsCategory>(), SettingsCategory.hidden(extrasShown = true, workoutsTabShown = true))
    }

    @Test
    fun workoutSettingsFollowTheWorkoutsTab() {
        assertTrue(SettingsCategory.WORKOUT in SettingsCategory.hidden(extrasShown = true, workoutsTabShown = false))
        assertFalse(SettingsCategory.WORKOUT in SettingsCategory.hidden(extrasShown = false, workoutsTabShown = true))
    }

    @Test
    fun flareModeTurnsTheAccentAmberAndBack() {
        AppColors.setThemeColor(AppThemeColor.FUD_PINK)
        assertEquals(AppThemeColor.FUD_PINK.start, AppColors.Calorie)
        AppColors.setFlareMode(true)
        assertEquals(AppColors.FlareAmber, AppColors.Calorie)
        assertEquals(AppColors.FlareAmber, AppColors.CalorieEnd)
        assertEquals(0xFFFFB454.toInt(), AppColors.FlareAmber.value.shr(32).toInt())
        AppColors.setFlareMode(false)
        assertEquals(AppThemeColor.FUD_PINK.start, AppColors.Calorie)
    }

    @Test
    fun theFloatingMascotIsHiddenByDefault() = assertTrue(DEFAULT_HIDE_VOICE_SHORTCUT)

    @Test
    fun demoSummarySaysHowManyDaysAndTheLastOne() {
        val zone = java.time.ZoneOffset.UTC
        val today = java.time.LocalDate.of(2027, 1, 15)
        val text = java.io.File("src/main/assets/synthetic_patient_cohort.json").readText()
        val cohort = com.apoorvdarshan.calorietracker.services.insights.SyntheticCohort.parse(text, today, zone)
        val own = com.apoorvdarshan.calorietracker.models.SymptomCheckIn(jointPain = 2, fatigue = 2, gutSymptoms = 1)
        assertEquals(30 to today, com.apoorvdarshan.calorietracker.services.insights.SyntheticCohort.loadedSummary(cohort.checkIns + own, zone))
        // The user's own entries alone are not the demo.
        assertEquals(null, com.apoorvdarshan.calorietracker.services.insights.SyntheticCohort.loadedSummary(listOf(own), zone))
        // Meals now carry carbs, fat and fiber, so Home shows no 0C / 0F rows.
        assertTrue(cohort.meals.all { it.carbs > 0 && it.fat > 0 && (it.fiber ?: 0.0) > 0 })
    }
}