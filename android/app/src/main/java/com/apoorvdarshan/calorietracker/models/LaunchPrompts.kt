package com.apoorvdarshan.calorietracker.models

/**
 * Launch pop-ups and promotions: Wrapped opening by itself and its notifications, the "Follow
 * Fud AI" and support pop-ups after it, the post-update introductions and offers, the Plus
 * invite, the in-app review card and the welcome video.
 *
 * Off by default, so the app opens straight into the diary and the autoimmune screens.
 * Settings > App Settings > "Announcements on launch" turns them back on. Nothing here deletes
 * those flows: Wrapped can still be opened from Progress and Settings, and every pop-up keeps
 * its own "seen" state for when the switch is turned on.
 */
object LaunchPrompts {
    const val STORAGE_KEY = "launchPromptsEnabled"
    const val DEFAULT_ENABLED = false

    /** A missing value means the user never touched the switch. */
    fun enabled(stored: Boolean?): Boolean = stored ?: DEFAULT_ENABLED
}