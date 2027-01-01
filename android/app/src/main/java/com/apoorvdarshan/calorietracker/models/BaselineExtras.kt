package com.apoorvdarshan.calorietracker.models

/**
 * Settings pages the autoimmune build keeps out of the way: Connect to Computer, Connect to
 * ChatGPT and Support Fud AI. Hidden until "Show baseline extras" (Settings > App Settings) or
 * "Announcements on launch" is on; nothing is removed, and the voice assistant can still open them.
 * Workout settings follow the Workouts tab instead: hidden while that tab is hidden.
 */
object BaselineExtras {
    const val STORAGE_KEY = "showBaselineExtras"
    const val DEFAULT_SHOWN = false

    fun shown(stored: Boolean?, launchPromptsEnabled: Boolean): Boolean =
        (stored ?: DEFAULT_SHOWN) || launchPromptsEnabled
}