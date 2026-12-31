package com.apoorvdarshan.calorietracker.ui.flare

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes

/** Home card that opens Trigger Radar inside Flare & Scores. Hidden along with that tab. */
@Composable
fun TriggerRadarHomeCard(container: AppContainer, modifier: Modifier = Modifier) {
    val hidden by container.prefs.hiddenTabs.collectAsState(initial = emptySet())
    if (FudAIRoutes.FLARE in hidden) return
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AppLayout.SideMargin, vertical = 6.dp)
            .clickable {
                container.navigator.triggerRadarRequested.value = true
                container.navigator.showTab(FudAIRoutes.FLARE)
            },
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(AppLayout.CardPadding)) {
            Text("Trigger Radar", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Which foods came before your flares?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}