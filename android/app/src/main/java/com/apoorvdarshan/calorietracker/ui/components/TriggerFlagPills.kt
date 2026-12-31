package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.models.AutoimmuneTriggers

/** One color per trigger category, so a flag reads the same on every card. */
fun triggerFlagColor(id: String): Color = when (id) {
    "NIGHTSHADES" -> Color(0xFFD94F4F)
    "GLUTEN" -> Color(0xFFD9962B)
    "DAIRY" -> Color(0xFF4A90D9)
    "ADDED_SUGAR" -> Color(0xFFD9578F)
    "SEED_OILS" -> Color(0xFF8A6D3B)
    "EMULSIFIERS" -> Color(0xFF8E5BD0)
    "HIGH_FODMAP" -> Color(0xFF3FA37A)
    "ALCOHOL" -> Color(0xFF8C2F4B)
    else -> Color(0xFF7A7A7A)
}

/**
 * Pill badges for autoimmune trigger flags.
 *
 * With [showAll] false only the active [flags] show (diary cards). With it true every category
 * shows and the inactive ones are outlined, so a tap can add a flag the AI missed. A tap calls
 * [onToggle] with the category ID; with a null [onToggle] the pills are display only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TriggerFlagPills(
    flags: List<String>,
    modifier: Modifier = Modifier,
    showAll: Boolean = false,
    onToggle: ((String) -> Unit)? = null
) {
    val ids = if (showAll) AutoimmuneTriggers.ids else AutoimmuneTriggers.ids.filter { it in flags }
    if (ids.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ids.forEach { id ->
            val active = id in flags
            val color = triggerFlagColor(id)
            val name = AutoimmuneTriggers.displayName(id)
            val pillModifier = Modifier.semantics {
                contentDescription = if (active) "$name trigger flag on" else "$name trigger flag off"
            }
            val shape = RoundedCornerShape(50)
            val content: @Composable () -> Unit = {
                Text(
                    name,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White else color
                )
            }
            if (onToggle != null) {
                Surface(
                    checked = active,
                    onCheckedChange = { onToggle(id) },
                    modifier = pillModifier,
                    shape = shape,
                    color = if (active) color else MaterialTheme.colorScheme.surface,
                    border = if (active) null else BorderStroke(1.dp, color.copy(alpha = 0.6f)),
                    content = content
                )
            } else {
                Surface(
                    modifier = pillModifier,
                    shape = shape,
                    color = if (active) color else MaterialTheme.colorScheme.surface,
                    border = if (active) null else BorderStroke(1.dp, color.copy(alpha = 0.6f)),
                    content = content
                )
            }
        }
    }
}
