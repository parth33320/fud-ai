package com.apoorvdarshan.calorietracker.ui.flare

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/**
 * One compact row for the primary condition, "Active condition: ✓ Rheumatoid Arthritis", with a
 * Change button that opens a picker of all seven. Replaces the always-open chip wall, so the
 * check-in and scores sit higher on the screen. The accent is the theme colour, amber in Flare Mode.
 */
@Composable
internal fun ConditionRow(condition: AutoimmuneCondition?, target: Dp, onPick: (AutoimmuneCondition?) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val accent = AppColors.Calorie
    Card(
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (condition != null) BorderStroke(1.5.dp, accent) else null,
        modifier = Modifier.testTag("flare.condition")
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = AppLayout.CardPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Active condition:", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (condition != null) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        condition?.label ?: "Not selected",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (condition != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "Shown on your Clinician Brief. Trigger Radar analyzes your logged meals and symptoms.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = { picking = true },
                modifier = Modifier.heightIn(min = target).testTag("flare.condition.change")
                    .semantics { contentDescription = "Change condition" },
                border = BorderStroke(1.dp, accent)
            ) { Text("Change", color = accent) }
        }
    }
    if (picking) {
        ConditionPicker(selected = condition, onDismiss = { picking = false }) {
            onPick(it)
            picking = false
        }
    }
}

@Composable
private fun ConditionPicker(
    selected: AutoimmuneCondition?,
    onDismiss: () -> Unit,
    onPick: (AutoimmuneCondition?) -> Unit
) {
    val accent = AppColors.Calorie
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Primary condition") },
        text = {
            Column {
                AutoimmuneCondition.entries.forEach { option ->
                    val chosen = option == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("flare.condition.option.${option.storageKey}")
                            .selectable(selected = chosen, role = Role.RadioButton) { onPick(option) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = chosen,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = accent)
                        )
                        Text(
                            option.label,
                            modifier = Modifier.padding(start = 8.dp).weight(1f),
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal
                        )
                        if (chosen) Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = accent)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = accent) } },
        dismissButton = if (selected != null) {
            { TextButton(onClick = { onPick(null) }) { Text("Clear") } }
        } else null
    )
}