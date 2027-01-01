package com.apoorvdarshan.calorietracker.ui.flare

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.services.health.BiometricBaselineEngine
import com.apoorvdarshan.calorietracker.services.health.ProdromeAssessment
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import java.time.Duration
import java.time.Instant

/** A reading older than this no longer says how the body is doing now. */
private val FRESH_WINDOW: Duration = Duration.ofHours(48)

/** The assessment of the latest reading when it is recent and shows a prodrome, otherwise null. */
internal fun activeProdrome(
    days: List<com.apoorvdarshan.calorietracker.models.DailyBiometrics>,
    now: Instant = Instant.now()
): ProdromeAssessment? {
    val latest = days.maxByOrNull { it.measuredAt } ?: return null
    if (Duration.between(latest.measuredAt, now) > FRESH_WINDOW) return null
    return BiometricBaselineEngine.assess(days, latest.date())?.takeIf { it.isProdrome }
}

/**
 * Early Flare Watch: shown at the top of Home when last night's HRV fell more than 15% below the
 * 7-day baseline and resting heart rate rose more than 5 bpm. Also pulls new Health Connect
 * readings when permission was given, so the card reacts to a fresh watch sync.
 */
@Composable
fun EarlyFlareWatchCard(container: AppContainer, modifier: Modifier = Modifier) {
    val repo = container.biometricRepository
    val days by repo.days.collectAsState(initial = emptyList())
    val hidden by container.prefs.hiddenTabs.collectAsState(initial = emptySet())
    LaunchedEffect(Unit) { runCatching { repo.syncFromHealthConnect() } }
    val prodrome = remember(days) { activeProdrome(days) } ?: return
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = AppLayout.SideMargin, vertical = 6.dp).testTag("home.earlyFlareWatch"),
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            Modifier.padding(AppLayout.CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Early Flare Watch",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                "${prodrome.summary()}: early autonomic flare signal detected. " +
                    "Log a 10-second check-in and pause high-suspect foods for 48 hours.",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            if (FudAIRoutes.FLARE !in hidden) {
                Button(
                    onClick = { container.navigator.showTab(FudAIRoutes.FLARE) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(AppLayout.ButtonCorner)
                ) { Text("Open Flare & Scores", fontSize = 17.sp) }
            }
        }
    }
}
