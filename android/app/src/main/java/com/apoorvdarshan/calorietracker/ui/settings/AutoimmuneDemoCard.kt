package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.TabBarSettings
import com.apoorvdarshan.calorietracker.services.insights.SyntheticCohort
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Settings > Data Management > Autoimmune demo data, first on the page: load the 30-day cohort,
 * see what is loaded right under the button, open Trigger Radar, or remove exactly the demo entries.
 */
@Composable
internal fun AutoimmuneDemoCard(container: AppContainer, scope: CoroutineScope) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    /** The result of the last Reset, until the next Load. */
    var notice by remember { mutableStateOf<String?>(null) }
    val checkIns by container.symptomRepository.checkIns.collectAsState(initial = emptyList())
    val hiddenTabs by container.prefs.hiddenTabs.collectAsState(initial = TabBarSettings.DefaultHidden)
    val condition by container.symptomRepository.condition.collectAsState(initial = null)
    val loaded = remember(checkIns) { SyntheticCohort.loadedSummary(checkIns) }
    val dateText = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    SectionCard(
        title = "Autoimmune demo data",
        footer = "Adds 30 days of meals, watch data, check-ins and scores that end today. Reset removes only the demo entries."
    ) {
        SettingsActionRow("Load 30-Day Synthetic Patient Cohort", Icons.Outlined.Science, busy = busy, enabled = !busy) {
            busy = true
            scope.launch {
                notice = null
                error = runCatching { container.demoData.load() }.exceptionOrNull()?.let { "Could not load the cohort: ${it.message}" }
                busy = false
            }
        }
        Text(
            when {
                error != null -> error!!
                notice != null && loaded == null -> notice!!
                loaded != null -> "Loaded: ${loaded.first} days ending ${dateText.format(loaded.second)}" +
                    " · ${(condition ?: AutoimmuneCondition.RHEUMATOID_ARTHRITIS).label}"
                else -> "Not loaded"
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("settings.demo.summary"),
            style = MaterialTheme.typography.bodyMedium,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (loaded != null && FudAIRoutes.FLARE !in hiddenTabs) {
            SettingsDivider()
            SettingsActionRow("Open Trigger Radar", Icons.Outlined.Radar, enabled = !busy) {
                container.navigator.triggerRadarRequested.value = true
                container.navigator.showTab(FudAIRoutes.FLARE)
            }
        }
        SettingsDivider()
        SettingsActionRow("Reset Demo Data", Icons.Outlined.RestartAlt, destructive = true, enabled = !busy && loaded != null) {
            busy = true
            scope.launch {
                error = runCatching { container.demoData.reset() }.exceptionOrNull()?.let { "Could not reset: ${it.message}" }
                if (error == null) notice = "Demo data removed."
                busy = false
            }
        }
    }
}