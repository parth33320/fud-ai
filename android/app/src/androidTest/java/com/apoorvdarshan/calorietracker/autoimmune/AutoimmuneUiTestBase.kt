package com.apoorvdarshan.calorietracker.autoimmune

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.testing.FudAITestState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File
import kotlin.math.abs

/**
 * Shared setup for the NOURISH autoimmune UI tests: the production MainActivity on the isolated
 * test Application ([com.apoorvdarshan.calorietracker.testing.FudAITestRunner]), reset with
 * [FudAITestState] before each launch, and a screenshot plus semantics dump on failure, the same
 * conventions as AppFlowsTest.
 */
abstract class AutoimmuneUiTestBase {
    @get:Rule(order = 0)
    val compose = createEmptyComposeRule()

    protected var activity: ActivityScenario<MainActivity>? = null
    protected val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    protected val context get() = instrumentation.targetContext
    protected val container: AppContainer get() = (context.applicationContext as FudAIApp).container
    protected val prefs get() = container.prefs

    @get:Rule(order = 1)
    val failureArtifacts = object : TestWatcher() {
        override fun failed(error: Throwable, description: Description) {
            runCatching {
                val directory = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
                val name = "${description.methodName}-${System.currentTimeMillis()}"
                instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                    File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
                File(directory, "$name.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString())
            }
        }

        override fun finished(description: Description) {
            activity?.close()
            activity = null
        }
    }

    /** Resets saved state, lets [before] seed data, then opens the app on Home. */
    protected fun launchFresh(before: suspend () -> Unit = {}) {
        FudAITestState.reset(onboarded = true)
        runBlocking { before() }
        activity = ActivityScenario.launch(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        waitFor(hasTestTag("home.add"))
        waitFor(hasTestTag("nav.home") and isSelected())
    }

    protected fun openTab(tab: String) {
        waitFor(hasTestTag("nav.$tab"))
        compose.onNodeWithTagOnly("nav.$tab").performClick()
        waitFor(hasTestTag("nav.$tab") and isSelected())
    }

    protected fun waitFor(matcher: SemanticsMatcher, timeoutMillis: Long = 15_000, useUnmergedTree: Boolean = false) {
        compose.waitUntil(timeoutMillis) {
            compose.onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    protected fun waitForAbsent(matcher: SemanticsMatcher, timeoutMillis: Long = 15_000) {
        compose.waitUntil(timeoutMillis) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
        }
    }

    protected fun count(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false): Int =
        compose.onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes(atLeastOneRootRequired = false).size

    protected fun exists(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false): Boolean = count(matcher, useUnmergedTree) > 0

    /** Clicks through the semantics action, so a node below the fold inside a tall card still works. */
    protected fun tap(matcher: SemanticsMatcher) {
        waitFor(matcher)
        compose.onAllNodes(matcher).onFirstNode().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** Scrolls [listTag] until [matcher] is in view, then returns it. */
    protected fun scrollTo(listTag: String, matcher: SemanticsMatcher): SemanticsNodeInteraction {
        waitFor(hasTestTag(listTag))
        compose.onNodeWithTagOnly(listTag).performScrollToNode(matcher)
        return compose.onAllNodes(matcher).onFirstNode()
    }

    protected fun noDialogFor(millis: Long) {
        val end = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < end) {
            check(count(isDialog()) == 0) { "A pop-up opened on launch:\n" + compose.onRoot(true).printToString() }
            Thread.sleep(250)
        }
    }

    protected fun <T> awaitPreference(flow: Flow<T>, timeoutMillis: Long = 10_000, predicate: (T) -> Boolean): T =
        runBlocking { withTimeout(timeoutMillis) { flow.first(predicate) } }

    /** Pixels of the node's screenshot that are within [tolerance] of [color] on each channel. */
    protected fun pixelsNear(node: SemanticsNodeInteraction, color: Color, tolerance: Float = 0.12f): Int {
        val map = node.captureToImage().toPixelMap()
        var hits = 0
        for (x in 0 until map.width) for (y in 0 until map.height) {
            val c = map[x, y]
            if (abs(c.red - color.red) <= tolerance && abs(c.green - color.green) <= tolerance && abs(c.blue - color.blue) <= tolerance) hits++
        }
        return hits
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithTagOnly(tag: String) =
        onAllNodes(hasTestTag(tag)).onFirstNode()

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.onFirstNode() = this[0]

    companion object {
        val FlareAmber = Color(0xFFFFB454)
        val FudPink = Color(0xFFFF375F)
    }
}
