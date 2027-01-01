# Manual end-to-end UI test checklist (NOURISH Edition, Android)

A 10-step pass over the autoimmune features on a phone or emulator, about 20 minutes. Steps 2 to 8 use the 30-day synthetic cohort, so run them in order. Most of it is also automated in `AutoimmuneEndToEndTest` (see [Automated tests](#automated-tests)); step 9 is the one part that needs a real Health Connect app.

Setup: a Debug build (`com.apoorvdarshan.calorietracker.debug`) or a Release build (`com.apoorvdarshan.calorietracker`), on Android 8.0 or newer. For step 9, the [Health Connect Toolbox](https://developer.android.com/health-and-fitness/guides/health-connect/test/health-connect-toolbox) app.

For self-tracking and clinician discussion only. Nothing here is a medical diagnosis.

---

### 1. Clean launch and the lean 5-tab bar

1. Wipe the app: `adb shell pm clear com.apoorvdarshan.calorietracker.debug` (or uninstall and reinstall). Open the app and finish onboarding.
2. Close the app and open it again. Wait 5 seconds on Home.
3. Open **Settings › App Settings › Tab Bar**, turn **Workouts** on, go back, then turn it off again.

| | |
|---|---|
| **Pass** | No pop-up of any kind opens on either launch: no Wrapped 2026, no "Follow Fud AI", no Mascot Cafe video, no what's new or offer, no review request. The floating mascot above **+** is not there. The bar shows exactly **Home, Flare, Progress, Coach, Settings**. Turning Workouts on adds a sixth tab at once; turning it off removes it. |
| **Fail** | Any pop-up or story appears by itself, the mascot shows, a Workouts tab shows by default, a tab reads "Flare & Scores", or the toggle does not change the bar. |

### 2. Decluttered Settings, Data Management and the demo cohort

1. Open **Settings** and look at the list.
2. Open **Data Management**.
3. Tap **Load 30-Day Synthetic Patient Cohort**.

| | |
|---|---|
| **Pass** | The list has no **Connect to ChatGPT**, **Connect to Computer**, **Support Fud AI** or **Workout**. In Data Management, **Autoimmune demo data** is the first section and there is no **Weight Study** / **Share My Daily Numbers**. After loading, the line under the button reads **"Loaded: 30 days ending ‹today's date› · Rheumatoid Arthritis"**, and **Open Trigger Radar** appears. (Settings › App Settings › **Show baseline extras** brings the hidden rows back; turn it off again.) |
| **Fail** | Any hidden row shows, Weight Study shows or is on, the summary has the wrong end date, no condition, or still says "Not loaded", or the shortcut is missing. |

### 3. Flare Mode (zero pink)

1. Open the **Flare** tab and turn on **Flare Mode** at the top.
2. Look at the Flare screen, then switch to **Home**, then to **Progress** and back.

| | |
|---|---|
| **Pass** | Background is near-black (`#0A0A0A` / `#181818`) with warm off-white text. Every accent is warm amber `#FFB454`: the selected tab icon and label, the **Active condition** border and checkmark, buttons, sliders and switches, the Home calorie ring, macro bars and the **+** / camera / mic buttons. Controls are larger. It stays on across tab switches and after reopening the app. |
| **Fail** | Any hot-pink (`#FF375F`) or other theme colour remains on an accent, text is hard to read, or Flare Mode turns itself off. |

### 4. Active condition picker and daily check-in

1. On **Flare**, find the single **"Active condition: ✓ Rheumatoid Arthritis"** card and tap **Change**.
2. Pick **Systemic Lupus (SLE)**, then change it back to **Rheumatoid Arthritis**.
3. In **Daily flare check-in**, press **+** on **Joint pain** until it reads **6 / 10**, enter **CRP 8.4** and **ESR 24**, and tap **Save check-in**.
4. Switch to **Home** and back to **Flare**.

| | |
|---|---|
| **Pass** | The picker lists all 7 conditions with a clear radio mark and check on the selected one; the card updates to the one picked. After saving: **"Check-in saved"**, and the last check-in line shows **pain 6** with **(flare day)**. The line is still there after switching tabs. |
| **Fail** | A wall of 7 chips instead of one card, no selected indicator, the card not updating, no "(flare day)" at pain 6, or the check-in or biomarkers gone after switching tabs. |

### 5. RAPID3 and PROMIS-29

1. Tap **Fill in RAPID3**. Answer **2** on all ten items, set **Pain today** to **6** and **Overall** to **5**, and tap **Save RAPID3**.
2. Tap **Fill in PROMIS-29**, answer **2** on every item, and save. Then fill it again with **4** on every item and save.

| | |
|---|---|
| **Pass** | RAPID3 shows **"Last: 17.7 / 30, High severity (flare)"** (function 20 ÷ 3 = 6.7, + 6 + 5). PROMIS-29 shows seven **T ‹score›** rows; after the second profile, Fatigue, Anxiety and the other symptom domains say **"worse by … : meaningful"** (a change of 5.0 or more), while Physical function and Social roles do not. The linear-approximation note is shown. |
| **Fail** | A different RAPID3 score or band, Save enabled before every PROMIS item is answered, missing T rows, or no meaningful-worsening flag. |

### 6. Trigger Radar: Patient View and Researcher View

1. Tap **Open Trigger Radar** (Flare tab, the Home card, or the Data Management shortcut).
2. Read **Patient View**, then switch to **Researcher View**.

| | |
|---|---|
| **Pass** | **Nightshades** is first, **Likely trigger**, about **85–90%**. **Dairy** and **Gluten** show **Safe** (*Cleared: safe*). The **72-hour lag** timeline shows the Nightshades meals inside the shaded 24–72 h window. **Flares sleep or stress may explain** lists **Day 9** and **Day 21** with **Confounder Adjusted (Sleep < 5.5h)** and "These days count 40% less". Researcher View shows a table with **Flare**, **Calm**, **Risk ratio** and **Conf.** columns and the note **"Confounded flare days are weighted 0.6."**, plus CRP/ESR on flare vs. calm days. |
| **Fail** | Another food ranks first, Dairy or Gluten are flagged, the confounder days or badges are missing, or the table lacks those columns. |

### 7. 14-day elimination test

1. In Patient View, tap **Start 14-Day Elimination Test**.
2. Leave the radar (switch tabs), come back and open it again.
3. Tap **Stop test**.

| | |
|---|---|
| **Pass** | It reads **"Avoiding Nightshades: day 1 of 14, 14 days left."** with a progress bar, and is still running after you come back. **Stop test** returns the **Start 14-Day Elimination Test** button. |
| **Fail** | It starts for another food, is gone after navigating, or Stop leaves it running. |

### 8. HL7 FHIR JSON and the one-page Clinician Brief

1. In **Researcher View**, tap **Export HL7 FHIR JSON**, read the preview, then **Share** it to a file or an app that shows text.
2. Tap **Export Clinician Brief (PDF)** and open the PDF.

| | |
|---|---|
| **Pass** | The preview starts with `"resourceType": "Bundle"` and has `"reference": "Patient/deidentified"` and `90028-2` (RAPID3). The shared file also has `75418-4` (PROMIS-29 QuestionnaireResponse), `1988-5` (CRP, mg/L) and `4537-7` (ESR, mm/h), and **no** `71969-0`, names or other identifiers. (The preview is cut at 2,500 characters; the file is complete.) The PDF is **one page** with: Rheumatoid Arthritis, the period, Nightshades as the top trigger, the two confounder notes, the latest RAPID3 (LOINC 90028-2), PROMIS-29 T-scores (LOINC 75418-4), CRP and ESR, and the "not proof of cause" note. |
| **Fail** | `71969-0` appears, any code is missing, personal data appears, the PDF has more than one page, or a section is empty with data loaded. |

### 9. Health Connect biometrics and Early Flare Watch (Health Connect Toolbox)

The demo cohort replaces biometric days, so start this step without it: **Settings › Data Management › Reset Demo Data**.

1. In **Health Connect Toolbox**, insert for each of the **7 nights before today**: Heart rate variability (RMSSD) **60 ms**, Resting heart rate **60 bpm**, and a Sleep session of about **7.5 h** ending in the morning.
2. Insert for **last night / this morning**: HRV **45 ms**, Resting heart rate **68 bpm**, and a normal sleep session.
3. In Fud AI, open **Flare › Smartwatch recovery › Sync from Health Connect** and allow **Heart rate variability**, **Resting heart rate** and **Sleep**.
4. Open **Home**.

| | |
|---|---|
| **Pass** | The Smartwatch recovery card shows the latest values and a **7-day median** of about 60 ms / 60 bpm / 7.5 h over 7 days. Home shows **Early Flare Watch** with **"Overnight HRV -25%, RHR +8 bpm"** (45 is 25% below 60; 68 is 8 above 60) and an **Open Flare & Scores** button. With today's values at 58 ms / 61 bpm instead, no card appears. |
| **Fail** | "Could not read Health Connect" with access granted, a baseline that includes today, no card for a >15% drop **and** >5 bpm rise, or a card when only one of the two happens. |

### 10. Reset Demo Data keeps your own entries

1. Load the cohort again (step 2). Log one meal of your own on Home and save one check-in of your own on Flare. Start an elimination test (step 7).
2. **Settings › Data Management › Reset Demo Data**.

| | |
|---|---|
| **Pass** | The status line reads **"Demo data removed."** The 30 days of demo meals, check-ins, RAPID3, PROMIS-29 and synthetic watch days are gone, the elimination test is cleared, and **your own meal, check-in and any Health Connect days are still there**. |
| **Fail** | Any demo entry remains, any of your own entries is removed, or the elimination test is still running. |

---

## Automated tests

From [the testing policy](../.kiro/steering/testing-policy.md). Run from `android/` with JDK 17 (Android Studio's `jbr` works).

**Tier 1, every change: JVM unit tests.**

```sh
./gradlew testDebugUnitTest
# or only the area you changed:
./gradlew :app:testDebugUnitTest --tests '*TriggerAttributionEngineTest' --tests '*BiometricBaselineEngineTest' --tests '*FudAIRoutesTest' --tests '*WrappedLaunchGateTest'
```

**Tier 2, UI changes: compile the instrumented tests**, and run only the affected test when an emulator is attached.

```sh
./gradlew assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.apoorvdarshan.calorietracker.autoimmune.AutoimmuneEndToEndTest#methodName
```

**Tier 3, milestones only (major merges, releases, pre-demo): the full end-to-end suite** (13 tests, about 90 seconds on an emulator).

```sh
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.apoorvdarshan.calorietracker.autoimmune.AutoimmuneEndToEndTest
```

The instrumented tests run only on an emulator (the test runner refuses a personal phone). Biometrics are injected through an in-memory repository, so they never need Health Connect or the Toolbox. Step 9 above is the only manual check for the real Health Connect path.
