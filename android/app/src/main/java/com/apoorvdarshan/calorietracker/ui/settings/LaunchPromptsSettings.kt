package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.LaunchPrompts
import com.apoorvdarshan.calorietracker.ui.wrapped.WrappedNotifications
import kotlinx.coroutines.launch

/**
 * Settings > Tracking & notifications: "Announcements on launch", off by default
 * ([LaunchPrompts]). On brings back Wrapped opening by itself and its notification, the pop-ups
 * after it, the post-update introductions and offers, the review card and the welcome video.
 */
@Composable
fun LaunchPromptsSettingsRow(container: AppContainer) {
    val enabled by container.prefs.launchPromptsEnabled.collectAsState(initial = LaunchPrompts.DEFAULT_ENABLED)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SectionCard(footer = "Off keeps the app calm: it opens straight into your diary and flare tracking. Wrapped stays available from Progress.") {
        ToggleRow(
            "Announcements on launch",
            checked = enabled,
            icon = Icons.Outlined.Campaign,
            subtitle = "Year in review, what's new, offers and review requests",
            switchModifier = Modifier.testTag("settings.launchPrompts.enabled"),
            onChange = { on ->
                scope.launch {
                    container.prefs.setLaunchPromptsEnabled(on)
                    // Arms or cancels the Wrapped notification to match.
                    WrappedNotifications.refresh(context.applicationContext, container)
                }
            }
        )
    }
}