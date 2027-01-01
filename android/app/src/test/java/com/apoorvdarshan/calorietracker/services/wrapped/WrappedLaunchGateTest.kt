package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.models.LaunchPrompts
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedLaunchGate.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class WrappedLaunchGateTest {
    private fun decide(
        launchId: Long = 2,
        checked: Long = 1,
        taskLaunch: Boolean = false,
        onboarded: Boolean = true,
        interruptible: Boolean = true,
        onScreen: Boolean = false,
        // The rules below are for someone who turned launch pop-ups on.
        launchPromptsEnabled: Boolean = true
    ) = WrappedLaunchGate.decide(launchId, checked, taskLaunch, onboarded, interruptible, onScreen, launchPromptsEnabled)

    @Test
    fun aPlainLaunchLooks() = assertEquals(Decision.CHECK, decide())

    @Test
    fun eachLaunchLooksOnce() {
        assertEquals(Decision.DONE, decide(launchId = 5, checked = 5))
        // Coming back from the background is a new launch, so it looks again.
        assertEquals(Decision.CHECK, decide(launchId = 6, checked = 5))
    }

    @Test
    fun aLaunchThatCannotLookLeavesItToTheNextOne() {
        // Before: a launch from a notification, a shortcut or a command decided "no" for as long
        // as the screen lived, and onboarding on screen did the same.
        assertEquals(Decision.NEXT_LAUNCH, decide(taskLaunch = true))
        assertEquals(Decision.NEXT_LAUNCH, decide(onboarded = false))
        assertEquals(Decision.NEXT_LAUNCH, decide(interruptible = false))
        // The next launch, a plain one, looks.
        assertEquals(Decision.CHECK, decide(launchId = 3, checked = 1))
    }

    @Test
    fun wrappedStaysSuppressedByDefault() {
        // The app's own default, with nothing passed: a plain launch never opens Wrapped.
        assertEquals(false, LaunchPrompts.DEFAULT_ENABLED)
        assertEquals(Decision.SUPPRESSED, WrappedLaunchGate.decide(2, 1, taskLaunch = false, onboarded = true, interruptible = true, onScreen = false))
        // Not even on a later launch, or on the last day of the year.
        assertEquals(Decision.SUPPRESSED, decide(launchId = 3, checked = 2, launchPromptsEnabled = false))
        // A launch already checked stays checked, and a replay opened by hand is left alone.
        assertEquals(Decision.DONE, decide(launchId = 5, checked = 5, launchPromptsEnabled = false))
        assertEquals(Decision.ALREADY_SHOWING, decide(onScreen = true, launchPromptsEnabled = false))
    }

    @Test
    fun turningLaunchPromptsOnBringsWrappedBack() {
        assertEquals(Decision.CHECK, decide(launchPromptsEnabled = true))
        assertEquals(true, LaunchPrompts.enabled(true))
        assertEquals(false, LaunchPrompts.enabled(null))
    }

    @Test
    fun aStoryAlreadyOnScreenIsNotOpenedTwice() {
        assertEquals(Decision.ALREADY_SHOWING, decide(onScreen = true))
        assertEquals(Decision.ALREADY_SHOWING, decide(onScreen = true, taskLaunch = true))
    }
}