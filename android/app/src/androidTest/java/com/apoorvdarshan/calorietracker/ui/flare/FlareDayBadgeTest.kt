package com.apoorvdarshan.calorietracker.ui.flare

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The joint pain value turns into a flare-day badge as soon as it reaches 6, before anything is saved. */
@RunWith(AndroidJUnit4::class)
class FlareDayBadgeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun theBadgeAppearsAtSixAndGoesAwayBelowIt() {
        compose.setContent {
            MaterialTheme {
                var pain by remember { mutableIntStateOf(4) }
                ScoreSlider("Joint pain", pain, 48.dp, flareAt = SymptomCheckIn.FLARE_PAIN) { pain = it }
            }
        }
        val value = compose.onNodeWithTag("flare.score.Joint pain")
        value.assertTextEquals("4 / 10")
        compose.onNodeWithTag("flare.painBadge").assertDoesNotExist()

        compose.onNodeWithContentDescription("Increase Joint pain").performClick()
        value.assertTextEquals("5 / 10")
        compose.onNodeWithTag("flare.painBadge").assertDoesNotExist()

        compose.onNodeWithContentDescription("Increase Joint pain").performClick()
        value.assertTextEquals("6 / 10 · Flare day")
        compose.onNodeWithTag("flare.painBadge").assertExists()

        compose.onNodeWithContentDescription("Decrease Joint pain").performClick()
        value.assertTextEquals("5 / 10")
        compose.onNodeWithTag("flare.painBadge").assertDoesNotExist()
    }

    @Test
    fun otherSlidersNeverShowTheBadge() {
        compose.setContent {
            MaterialTheme { ScoreSlider("Fatigue", 9, 48.dp) {} }
        }
        compose.onNodeWithTag("flare.score.Fatigue").assertTextEquals("9 / 10")
        compose.onNodeWithTag("flare.painBadge").assertDoesNotExist()
    }
}
