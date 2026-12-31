package com.apoorvdarshan.calorietracker.ui.flare

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import kotlinx.coroutines.launch

/** A one-row Flare Mode switch for the top of Home, at least 56 dp tall. */
@Composable
fun FlareModeHomeRow(container: AppContainer, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val flareMode by container.symptomRepository.flareMode.collectAsState(initial = false)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = AppLayout.SideMargin)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Flare Mode",
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = flareMode,
            onCheckedChange = { scope.launch { container.symptomRepository.setFlareMode(it) } },
            modifier = Modifier.semantics { contentDescription = "Flare Mode" }
        )
    }
}
