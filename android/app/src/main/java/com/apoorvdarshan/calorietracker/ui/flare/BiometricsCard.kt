package com.apoorvdarshan.calorietracker.ui.flare

import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.services.health.BiometricBaselineEngine
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import kotlinx.coroutines.launch
import java.util.Locale

/** Smartwatch recovery numbers: connect Health Connect and see the 7-day baseline. */
@Composable
fun BiometricsCard(container: AppContainer, target: Dp, modifier: Modifier = Modifier) {
    val repo = container.biometricRepository
    val scope = rememberCoroutineScope()
    val days by repo.days.collectAsState(initial = emptyList())
    var status by remember { mutableStateOf<String?>(null) }

    fun sync() {
        scope.launch {
            val stored = repo.syncFromHealthConnect()
            status = if (stored == null) "Could not read Health Connect." else "Synced $stored days."
        }
    }

    val permission = rememberLauncherForActivityResult(container.health.permissionRequestContract()) { granted ->
        if (granted.containsAll(container.health.biometricReadPermissions)) sync()
        else status = "Allow heart rate variability, resting heart rate and sleep to read your watch data."
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier.padding(AppLayout.CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Smartwatch recovery", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val latest = days.lastOrNull()
            if (latest == null) {
                Text(
                    "No readings yet. Connect Health Connect to track overnight HRV, resting heart rate and sleep.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                val date = latest.date()
                val baseline = BiometricBaselineEngine.baseline(days, date)
                Text(
                    "Latest ($date): HRV ${fmt(latest.hrvRmssdMs)} ms, resting HR ${fmt(latest.restingHrBpm)} bpm, " +
                        "sleep ${fmt(latest.sleepHours)} h",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "7-day median: HRV ${fmt(baseline.hrvMs)} ms, resting HR ${fmt(baseline.restingHrBpm)} bpm, " +
                        "sleep ${fmt(baseline.sleepHours)} h (${baseline.daysUsed} days)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = {
                    scope.launch {
                        if (repo.canReadHealthConnect()) sync()
                        else permission.launch(container.health.biometricReadPermissions)
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = target),
                shape = RoundedCornerShape(AppLayout.ButtonCorner)
            ) { Text("Sync from Health Connect", fontSize = 17.sp) }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun fmt(value: Double?): String = value?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
