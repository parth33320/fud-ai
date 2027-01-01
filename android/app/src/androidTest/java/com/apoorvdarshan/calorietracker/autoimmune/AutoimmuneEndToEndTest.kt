package com.apoorvdarshan.calorietracker.autoimmune

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.DEFAULT_HIDE_VOICE_SHORTCUT
import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.DailyBiometrics
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.LaunchPrompts
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import com.apoorvdarshan.calorietracker.services.health.BiometricBaselineEngine
import com.apoorvdarshan.calorietracker.services.insights.ClinicianBrief
import com.apoorvdarshan.calorietracker.services.insights.ClinicianBriefPdf
import com.apoorvdarshan.calorietracker.services.insights.FhirExport
import com.apoorvdarshan.calorietracker.services.insights.SyntheticCohort
import com.apoorvdarshan.calorietracker.services.insights.TriggerAttributionEngine
import com.apoorvdarshan.calorietracker.services.insights.toTriggerMeal
import com.apoorvdarshan.calorietracker.ui.components.PostUpdatePromptRules
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/**
 * The NOURISH Phase 1 manual verification flows, automated on the production MainActivity.
 * Each test starts from a clean, onboarded state; the 30-day cohort is loaded through the same
 * [com.apoorvdarshan.calorietracker.data.DemoDataManager] the Settings button uses. Biometrics come
 * from the repository directly, so no Health Connect app or Toolbox APK is needed.
 */
@RunWith(AndroidJUnit4::class)
class AutoimmuneEndToEndTest : AutoimmuneUiTestBase() {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val today: LocalDate get() = LocalDate.now(zone)

    private fun loadCohort() = runBlocking { container.demoData.load() }

    private fun openDataManagement() {
        openTab("settings")
        tap(hasTestTag("settings.category.DATA_MANAGEMENT"))
        waitFor(hasTestTag("settings.demo.summary"))
    }

    private fun textOf(tag: String): String =
        compose.onAllNodes(hasTestTag(tag))[0].fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }

    // 1. Clean launch and the lean 5-tab bar

    @Test
    fun cleanLaunchOpensWithoutPopUpsOnTheLeanFiveTabBar() {
        launchFresh()
        // Post-update prompts wait 2.5 s and Wrapped 0.3 s after the first frame: watch well past both.
        noDialogFor(5_000)
        assertFalse(exists(hasText("Follow Fud AI", substring = true)))
        assertFalse(exists(hasText("Wrapped", substring = true)))
        assertFalse(runBlocking { prefs.launchPromptsEnabled.first() })
        assertFalse(LaunchPrompts.DEFAULT_ENABLED)
        // The welcome video is skipped for a never-seen user while launch pop-ups are off.
        assertFalse(PostUpdatePromptRules.showsMascotCafe(seen = false, launchPromptsEnabled = false))

        listOf("home", "flare", "progress", "coach", "settings").forEach {
            assertTrue("missing tab $it", exists(hasTestTag("nav.$it")))
        }
        assertFalse(exists(hasTestTag("nav.workouts")))
        // The floating mascot above + is hidden by default.
        assertTrue(DEFAULT_HIDE_VOICE_SHORTCUT)
        assertFalse(exists(hasTestTag("voiceAssistantButton"), useUnmergedTree = true))
    }

    @Test
    fun tabBarSettingAddsAndRemovesWorkouts() {
        launchFresh()
        openTab("settings")
        tap(hasTestTag("settings.category.APP_PREFERENCES"))
        tap(hasText(context.getString(R.string.settings_tab_bar)))
        tap(hasTestTag("settings.tabBar.workouts"))
        awaitPreference(prefs.hiddenTabs) { "workouts" !in it }
        pressBack()
        waitFor(hasTestTag("nav.workouts"))
        assertEquals(6, listOf("home", "flare", "progress", "coach", "settings", "workouts").count { exists(hasTestTag("nav.$it")) })

        // Back from Tab Bar lands on App Settings, where the Tab Bar row is.
        tap(hasText(context.getString(R.string.settings_tab_bar)))
        tap(hasTestTag("settings.tabBar.workouts"))
        awaitPreference(prefs.hiddenTabs) { "workouts" in it }
        pressBack()
        waitForAbsent(hasTestTag("nav.workouts"))
    }

    // 2. Decluttered Settings and Data Management privacy

    @Test
    fun settingsHideBaselineExtrasWorkoutAndWeightStudyByDefault() {
        launchFresh()
        openTab("settings")
        waitFor(hasTestTag("settings.category.PERSONAL_INFO"))
        listOf("COMPUTER_LINK", "CHATGPT_LINK", "SUPPORT", "WORKOUT").forEach {
            assertFalse("$it should be hidden", exists(hasTestTag("settings.category.$it")))
        }
        tap(hasTestTag("settings.category.DATA_MANAGEMENT"))
        waitFor(hasTestTag("settings.demo.summary"))
        assertFalse(exists(hasText(context.getString(R.string.weight_study_toggle))))
        // A new install has no participation, so Share My Daily Numbers is off. (This emulator's own
        // key store may hold an earlier participation; the section stays hidden either way.)
        val fresh = com.apoorvdarshan.calorietracker.services.study.WeightStudyStore(
            logs = { error("not read") }, load = { null }, save = {}
        )
        assertFalse(fresh.state.value.isSharing)
        assertFalse(fresh.state.value.hasShared)

        // Show baseline extras brings the pages back.
        runBlocking { prefs.setShowBaselineExtras(true) }
        pressBack()
        waitFor(hasTestTag("settings.category.CHATGPT_LINK"))
        assertTrue(exists(hasTestTag("settings.category.COMPUTER_LINK")))
        assertTrue(exists(hasTestTag("settings.category.SUPPORT")))
        // Workout still follows the (hidden) Workouts tab.
        assertFalse(exists(hasTestTag("settings.category.WORKOUT")))
    }

    // 3. Cohort load and inline confirmation

    @Test
    fun loadingTheCohortConfirmsInlineAndLightsUpHome() {
        launchFresh()
        openDataManagement()
        assertEquals("Not loaded", textOf("settings.demo.summary"))
        tap(hasText("Load 30-Day Synthetic Patient Cohort"))
        waitFor(hasTestTag("settings.demo.summary") and hasText("Loaded: 30 days ending", substring = true), 30_000)
        val summary = textOf("settings.demo.summary")
        assertTrue(summary, summary.contains(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(today)))
        assertTrue(summary, summary.contains("Rheumatoid Arthritis"))
        assertEquals(AutoimmuneCondition.RHEUMATOID_ARTHRITIS, runBlocking { container.symptomRepository.condition.first() })
        assertTrue(exists(hasText("Open Trigger Radar")))

        val days = runBlocking { container.biometricRepository.days.first() }
        val expected = BiometricBaselineEngine.assess(days, today)!!
        assertTrue(expected.isProdrome)
        openTab("home")
        waitFor(hasTestTag("home.earlyFlareWatch"))
        assertTrue(exists(hasText(expected.summary(), substring = true) and hasAnyAncestor(hasTestTag("home.earlyFlareWatch"))))
        assertTrue(expected.summary(), expected.summary().matches(Regex("Overnight HRV -\\d+%, RHR \\+\\d+ bpm")))

        val meals = runBlocking { prefs.foodEntries.first() }.filter { it.timestamp.atZone(zone).toLocalDate() == today }
        assertEquals(3, meals.size)
        assertTrue(meals.all { it.calories > 0 && it.protein > 0 && it.carbs > 0 && it.fat > 0 })
        compose.onAllNodes(hasTestTag("home.diary"))[0].performScrollToNode(hasText("Oatmeal with blueberries and walnuts"))
        assertTrue(exists(hasText("Oatmeal with blueberries and walnuts")))
    }

    // 4. Flare Mode theming

    @Test
    fun flareModeTurnsEveryAccentAmberAndStaysOnAcrossTabs() {
        launchFresh { container.symptomRepository.setCondition(AutoimmuneCondition.RHEUMATOID_ARTHRITIS) }
        // The check itself works: the add button is pink before Flare Mode.
        val addBefore = compose.onAllNodes(hasTestTag("home.add"))[0]
        assertTrue(pixelsNear(addBefore, FudPink) > 20)

        openTab("flare")
        tap(hasContentDescription("Flare Mode"))
        awaitPreference(prefs.flareMode) { it }
        compose.waitForIdle()
        assertTrue(AppColors.isFlareMode)
        assertEquals(FlareAmber, AppColors.Calorie)
        assertEquals(FlareAmber, AppColors.CalorieEnd)

        val flareTab = compose.onAllNodes(hasTestTag("nav.flare"))[0]
        assertTrue("selected tab should be amber", pixelsNear(flareTab, FlareAmber) > 10)
        assertEquals(0, pixelsNear(flareTab, FudPink, tolerance = 0.06f))
        val condition = compose.onAllNodes(hasTestTag("flare.condition"))[0]
        assertTrue("condition border and check should be amber", pixelsNear(condition, FlareAmber) > 20)
        assertEquals(0, pixelsNear(condition, FudPink, tolerance = 0.06f))

        openTab("home")
        val add = compose.onAllNodes(hasTestTag("home.add"))[0]
        assertTrue("+ button should be amber", pixelsNear(add, FlareAmber) > 20)
        assertEquals(0, pixelsNear(add, FudPink, tolerance = 0.06f))
        openTab("progress")
        openTab("flare")
        assertTrue(runBlocking { prefs.flareMode.first() })
        assertTrue(pixelsNear(compose.onAllNodes(hasTestTag("nav.flare"))[0], FlareAmber) > 10)
    }

    // 5. Compact condition picker

    @Test
    fun conditionRowShowsTheActiveConditionAndChangesIt() {
        launchFresh { container.symptomRepository.setCondition(AutoimmuneCondition.RHEUMATOID_ARTHRITIS) }
        openTab("flare")
        waitFor(hasText("Rheumatoid Arthritis") and hasAnyAncestor(hasTestTag("flare.condition")))
        assertTrue(exists(hasText("Active condition:")))
        tap(hasTestTag("flare.condition.change"))
        waitFor(hasTestTag("flare.condition.option.RHEUMATOID_ARTHRITIS"))
        assertEquals(7, AutoimmuneCondition.entries.count { exists(hasTestTag("flare.condition.option.${it.storageKey}")) })
        assertTrue(exists(hasTestTag("flare.condition.option.RHEUMATOID_ARTHRITIS") and isSelected()))
        tap(hasTestTag("flare.condition.option.LUPUS"))
        awaitPreference(container.symptomRepository.condition) { it == AutoimmuneCondition.LUPUS }
        waitFor(hasText("Systemic Lupus (SLE)") and hasAnyAncestor(hasTestTag("flare.condition")))
    }

    // 5b. Condition-specific symptom tags in the daily check-in

    @Test
    fun switchingConditionSwapsTheSymptomTagsAndTheChosenOnesAreSaved() {
        launchFresh { container.symptomRepository.setCondition(AutoimmuneCondition.RHEUMATOID_ARTHRITIS) }
        openTab("flare")
        val list = "flare.list"
        scrollTo(list, hasTestTag("flare.tag.MORNING_STIFFNESS"))
        assertTrue(exists(hasTestTag("flare.tag.SWOLLEN_JOINTS")))
        assertFalse(exists(hasTestTag("flare.tag.MALAR_RASH")))
        // A tag picked for the old condition is dropped when the condition changes.
        tap(hasTestTag("flare.tag.MORNING_STIFFNESS"))

        scrollTo(list, hasTestTag("flare.condition.change"))
        tap(hasTestTag("flare.condition.change"))
        tap(hasTestTag("flare.condition.option.LUPUS"))
        awaitPreference(container.symptomRepository.condition) { it == AutoimmuneCondition.LUPUS }
        scrollTo(list, hasTestTag("flare.tag.MALAR_RASH"))
        assertTrue(exists(hasTestTag("flare.tag.PHOTOSENSITIVITY")))
        assertTrue(exists(hasTestTag("flare.tag.MOUTH_ULCERS")))
        assertFalse(exists(hasTestTag("flare.tag.MORNING_STIFFNESS")))

        tap(hasTestTag("flare.tag.MALAR_RASH"))
        tap(hasTestTag("flare.tag.MOUTH_ULCERS"))
        assertTrue(exists(hasTestTag("flare.tag.MALAR_RASH") and isSelected()))
        scrollTo(list, hasText("Save check-in"))
        tap(hasText("Save check-in"))
        waitFor(hasText("Check-in saved"))
        val saved = runBlocking { container.symptomRepository.checkIns.first() }.last()
        assertEquals(listOf("MALAR_RASH", "MOUTH_ULCERS"), saved.conditionTags)
        // The chips are cleared for the next check-in.
        scrollTo(list, hasTestTag("flare.tag.MALAR_RASH"))
        assertFalse(exists(hasTestTag("flare.tag.MALAR_RASH") and isSelected()))
    }

    // 6. Daily check-in with biomarkers

    @Test
    fun checkInWithFlarePainAndBiomarkersIsSavedAndKept() {
        launchFresh()
        openTab("flare")
        val list = "flare.list"
        scrollTo(list, hasContentDescription("Increase Joint pain"))
        repeat(5) { tap(hasContentDescription("Increase Joint pain")) }
        assertFalse(exists(hasTestTag("flare.painBadge")))
        tap(hasContentDescription("Increase Joint pain"))
        // The live badge shows before anything is saved.
        waitFor(hasTestTag("flare.painBadge"))
        assertEquals("6 / 10 · Flare day", textOf("flare.score.Joint pain"))
        assertTrue(runBlocking { container.symptomRepository.checkIns.first() }.isEmpty())
        scrollTo(list, hasText("CRP mg/L")).performTextInput("8.4")
        scrollTo(list, hasText("ESR mm/hr")).performTextInput("24")
        scrollTo(list, hasText("Save check-in"))
        tap(hasText("Save check-in"))
        waitFor(hasText("Check-in saved"))
        waitFor(hasText("(flare day)", substring = true))
        val saved = runBlocking { container.symptomRepository.checkIns.first() }.last()
        assertEquals(6, saved.jointPain)
        assertEquals(8.4, saved.crpMgL!!, 1e-9)
        assertEquals(24.0, saved.esrMmHr!!, 1e-9)

        openTab("home")
        openTab("flare")
        scrollTo(list, hasText("(flare day)", substring = true))
        assertTrue(exists(hasText("pain 6", substring = true)))
    }

    // 7. RAPID3 and PROMIS-29

    @Test
    fun rapid3AndPromis29ScoreAndFlagWorsening() {
        launchFresh()
        openTab("flare")
        val list = "flare.list"
        scrollTo(list, hasText("Fill in RAPID3"))
        tap(hasText("Fill in RAPID3"))
        repeat(10) { tap(hasTestTag("rapid3.item.$it.2")) } // function 20/3 = 6.7
        repeat(6) { tap(hasContentDescription("Increase Pain today")) }
        repeat(5) { tap(hasContentDescription("Increase Overall, how are you doing? (0 = very well, 10 = very badly)")) }
        tap(hasText("Save RAPID3"))
        waitFor(hasText("Last: 17.7 / 30, High severity (flare)", substring = true))
        assertEquals(17.7, runBlocking { container.symptomRepository.rapid3.first() }.last().score, 1e-9)

        fun fillPromis(answer: Int) {
            scrollTo(list, hasText("Fill in PROMIS-29"))
            tap(hasText("Fill in PROMIS-29"))
            listOf("PHYSICAL_FUNCTION", "ANXIETY", "DEPRESSION", "FATIGUE", "SLEEP_DISTURBANCE", "SOCIAL_ROLES", "PAIN_INTERFERENCE")
                .forEach { domain -> repeat(4) { tap(hasTestTag("promis.$domain.$it.$answer")) } }
            tap(hasText("Save PROMIS-29"))
        }
        fillPromis(2)
        awaitPreference(container.symptomRepository.promis) { it.size == 1 }
        waitFor(hasTestTag("promis.t.FATIGUE"))
        fillPromis(4)
        awaitPreference(container.symptomRepository.promis) { it.size == 2 }
        listOf("PHYSICAL_FUNCTION", "ANXIETY", "DEPRESSION", "FATIGUE", "SLEEP_DISTURBANCE", "SOCIAL_ROLES", "PAIN_INTERFERENCE").forEach {
            waitFor(hasTestTag("promis.t.$it"))
            assertTrue(exists(hasText("T ", substring = true) and hasAnyAncestor(hasTestTag("promis.t.$it"))))
        }
        // All answers 2 then 4: the symptom domains get worse by far more than 5 points.
        assertTrue(exists(hasText("meaningful", substring = true) and hasAnyAncestor(hasTestTag("promis.t.FATIGUE"))))
        assertTrue(exists(hasText("meaningful", substring = true) and hasAnyAncestor(hasTestTag("promis.t.ANXIETY"))))
        assertFalse(exists(hasText("meaningful", substring = true) and hasAnyAncestor(hasTestTag("promis.t.PHYSICAL_FUNCTION"))))
    }

    // 8. Trigger Radar views and the elimination test

    private fun openRadar() {
        openTab("flare")
        if (!exists(hasTestTag("radar.list"))) {
            scrollTo("flare.list", hasText("Open Trigger Radar"))
            tap(hasText("Open Trigger Radar"))
        }
        waitFor(hasTestTag("radar.culprit.NIGHTSHADES"), 20_000)
    }

    private fun inCard(id: String, text: String) =
        exists(hasText(text, substring = true) and hasAnyAncestor(hasTestTag("radar.culprit.$id")))

    @Test
    fun triggerRadarRanksNightshadesClearsDairyAndGlutenAndRunsTheEliminationTest() {
        launchFresh { loadCohort() }
        openRadar()
        assertTrue(inCard("NIGHTSHADES", "Likely trigger"))
        assertTrue(inCard("DAIRY", "Cleared: safe"))
        assertTrue(inCard("GLUTEN", "Cleared: safe"))
        val top = compose.onAllNodes(hasTestTag("radar.culprit.NIGHTSHADES"))[0].fetchSemanticsNode().boundsInRoot.top
        val dairy = compose.onAllNodes(hasTestTag("radar.culprit.DAIRY"))[0].fetchSemanticsNode().boundsInRoot.top
        assertTrue("Nightshades ranks first", top < dairy)
        val result = runBlocking {
            TriggerAttributionEngine.analyze(
                prefs.foodEntries.first().map { it.toTriggerMeal() },
                container.symptomRepository.checkIns.first(),
                container.symptomRepository.rapid3.first(),
                container.biometricRepository.days.first()
            )
        }
        assertTrue(result.top!!.confidence in 85.0..90.0)

        scrollTo("radar.list", hasTestTag("radar.lagChart"))
        scrollTo("radar.list", hasText("Day 9,", substring = true))
        assertTrue(exists(hasText("Day 21,", substring = true)))
        assertTrue(exists(hasText("These days count 40% less", substring = true)))

        tap(hasText("Researcher View"))
        waitFor(hasText("Risk ratio"))
        assertTrue(exists(hasText("Calm")))
        assertTrue(exists(hasText("Conf.")))
        assertTrue(exists(hasText("Confounded flare days are weighted 0.6.", substring = true)))
        tap(hasText("Patient View"))

        scrollTo("radar.list", hasText("Start 14-Day Elimination Test"))
        tap(hasText("Start 14-Day Elimination Test"))
        waitFor(hasText("Avoiding Nightshades: day 1 of 14", substring = true))
        assertEquals("NIGHTSHADES", runBlocking { container.symptomRepository.eliminationTest.first() }!!.triggerId)

        openTab("home")
        openRadar()
        scrollTo("radar.list", hasText("Avoiding Nightshades: day 1 of 14", substring = true))
        assertFalse(exists(hasTestTag("radar.reintro.TOLERATED")))
        tap(hasText("Stop test"))
        // Stopping early keeps the test and asks how reintroducing the food went.
        awaitPreference(container.symptomRepository.eliminationTest) { it?.isStoppedEarly == true }
        scrollTo("radar.list", hasTestTag("radar.reintro.TRIGGER_CONFIRMED"))
        assertTrue(exists(hasTestTag("radar.reintro.TOLERATED")))
        assertTrue(exists(hasTestTag("radar.reintro.MILD_REACTION")))
        tap(hasTestTag("radar.reintro.TRIGGER_CONFIRMED"))
        awaitPreference(container.symptomRepository.eliminationTest) {
            it?.reintroduction == com.apoorvdarshan.calorietracker.models.ReintroductionOutcome.TRIGGER_CONFIRMED
        }
        scrollTo("radar.list", hasText("Reintroduction: Trigger confirmed", substring = true))
        assertFalse(exists(hasTestTag("radar.reintro.TOLERATED")))
        tap(hasText("Clear test"))
        awaitPreference(container.symptomRepository.eliminationTest) { it == null }
        scrollTo("radar.list", hasText("Start 14-Day Elimination Test"))
    }

    // 9. Clinical exports

    @Test
    fun fhirPreviewAndClinicianBriefCarryTheVerifiedCodes() {
        launchFresh { loadCohort() }
        openRadar()
        tap(hasText("Researcher View"))
        scrollTo("radar.list", hasText("Export HL7 FHIR JSON"))
        tap(hasText("Export HL7 FHIR JSON"))
        waitFor(hasTestTag("radar.fhirPreview"))
        val preview = textOf("radar.fhirPreview")
        assertTrue(preview.contains("\"resourceType\": \"Bundle\""))
        assertTrue(preview.contains("\"reference\": \"Patient/deidentified\""))
        assertTrue(preview.contains("90028-2"))
        assertFalse(preview.contains("71969-0"))
        tap(hasText("Close"))

        // The preview is cut at 2,500 characters; the shared file is the whole bundle.
        val checkIns = runBlocking { container.symptomRepository.checkIns.first() }
        val rapid3 = runBlocking { container.symptomRepository.rapid3.first() }
        val promis = runBlocking { container.symptomRepository.promis.first() }
        val bundle = FhirExport.bundle(checkIns, rapid3, promis)
        listOf("90028-2", "75418-4", "1988-5", "4537-7").forEach { assertTrue(it, bundle.contains(it)) }
        assertFalse(bundle.contains("71969-0"))

        // The brief the Export button shares, drawn to a real PDF and read back.
        val result = runBlocking {
            TriggerAttributionEngine.analyze(
                prefs.foodEntries.first().map { it.toTriggerMeal() }, checkIns, rapid3, container.biometricRepository.days.first()
            )
        }
        val brief = ClinicianBrief.build(runBlocking { container.symptomRepository.condition.first() }, result, checkIns, rapid3, promis)
        assertEquals(AutoimmuneCondition.RHEUMATOID_ARTHRITIS, brief.condition)
        assertEquals("Nightshades", brief.triggers.first().name)
        assertEquals(2, brief.confounderNotes.size)
        assertNotNull(brief.rapid3)
        assertNotNull(brief.promis)
        assertNotNull(brief.latestCrp)
        assertNotNull(brief.latestEsr)
        val file = ClinicianBriefPdf.write(context, brief)
        assertTrue(file.length() > 1_000)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { assertEquals(1, it.pageCount) }
        }
    }

    // 10. Biometric baseline from injected readings, and Reset Demo Data

    @Test
    fun injectedReadingsWithAProdromeDipShowEarlyFlareWatch() {
        val now = Instant.now()
        val week = (1..7).map { daysAgo ->
            DailyBiometrics(
                measuredAt = today.minusDays(daysAgo.toLong()).atTime(7, 0).atZone(zone).toInstant(),
                hrvRmssdMs = 60.0, restingHrBpm = 60.0, sleepHours = 7.5
            )
        }
        val dip = DailyBiometrics(measuredAt = now, hrvRmssdMs = 47.4, restingHrBpm = 67.0, sleepHours = 7.2)
        launchFresh { container.biometricRepository.replaceAll(week + dip) }
        waitFor(hasTestTag("home.earlyFlareWatch"))
        assertTrue(exists(hasText("Overnight HRV -21%, RHR +7 bpm", substring = true)))
    }

    @Test
    fun aNormalNightShowsNoEarlyFlareWatch() {
        val week = (1..7).map { daysAgo ->
            DailyBiometrics(
                measuredAt = today.minusDays(daysAgo.toLong()).atTime(7, 0).atZone(zone).toInstant(),
                hrvRmssdMs = 60.0, restingHrBpm = 60.0, sleepHours = 7.5
            )
        }
        launchFresh { container.biometricRepository.replaceAll(week + DailyBiometrics(Instant.now(), 58.0, 61.0, 7.4)) }
        noDialogFor(1_000)
        assertFalse(exists(hasTestTag("home.earlyFlareWatch")))
    }

    @Test
    fun resetDemoDataRemovesOnlyDemoEntriesAndTheEliminationTest() {
        val ownMeal = FoodEntry(
            name = "My own lentil soup", calories = 320, protein = 18.0, carbs = 44.0, fat = 7.0,
            timestamp = Instant.now().minus(2, ChronoUnit.HOURS), source = FoodSource.MANUAL
        )
        val ownCheckIn = SymptomCheckIn(jointPain = 3, fatigue = 4, gutSymptoms = 1)
        val ownReading = DailyBiometrics(Instant.now(), 55.0, 62.0, 7.0)
        lateinit var cohort: SyntheticCohort
        launchFresh {
            cohort = container.demoData.load()
            container.foodRepository.addEntry(ownMeal)
            container.symptomRepository.addCheckIn(ownCheckIn)
            container.symptomRepository.startEliminationTest("NIGHTSHADES")
        }
        runBlocking { container.biometricRepository.upsert(listOf(ownReading.copy(source = DailyBiometrics.SOURCE_HEALTH_CONNECT))) }
        openDataManagement()
        waitFor(hasText("Loaded: 30 days ending", substring = true))
        tap(hasText("Reset Demo Data"))
        waitFor(hasTestTag("settings.demo.summary") and hasText("Demo data removed."))

        val meals = runBlocking { prefs.foodEntries.first() }
        assertTrue(meals.any { it.id == ownMeal.id })
        assertTrue(meals.none { it.id in cohort.foodIds })
        val checkIns = runBlocking { container.symptomRepository.checkIns.first() }
        assertEquals(listOf(ownCheckIn.id), checkIns.map { it.id })
        assertTrue(runBlocking { container.symptomRepository.rapid3.first() }.none { it.id in cohort.rapid3Ids })
        assertTrue(runBlocking { container.symptomRepository.promis.first() }.none { it.id in cohort.promisIds })
        assertNull(runBlocking { container.symptomRepository.eliminationTest.first() })
        val days = runBlocking { container.biometricRepository.days.first() }
        assertTrue(days.none { it.source == DailyBiometrics.SOURCE_SYNTHETIC })
        assertTrue(days.any { it.source == DailyBiometrics.SOURCE_HEALTH_CONNECT })
    }
}
