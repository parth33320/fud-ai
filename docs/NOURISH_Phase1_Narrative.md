# FlareTrack: Food-to-Flare Tracking for People Living with Autoimmune Disease

**NOURISH Challenge, Phase 1 Narrative**

*Format note for the PDF export: 11 pt Calibri, 1-inch margins, at most 6 pages. Remove every bracketed reviewer note before export.*

## 1. Title and Executive Overview

FlareTrack is a local-first mobile app for Android and iOS. It helps people with autoimmune disease see which foods come before their flares, and it gives their clinicians a one-page summary they can read in a short visit. It is built on the MIT-licensed open-source Fud AI nutrition engine, which already handles the hardest part of diet logging: turning a photo, a barcode, a sentence or a voice note into a nutrition entry.

On top of that engine, FlareTrack adds:

- A 15-second daily flare check-in (joint pain, fatigue and gut symptoms on 0–10 scales). It has optional CRP and ESR fields and quick symptom tags for each of seven conditions.
- The validated RAPID3 and PROMIS-29 questionnaires.
- A Trigger Radar that links foods eaten 24 to 72 hours earlier to flare days, and discounts flares that poor sleep or a drop in heart-rate variability may explain instead.
- A 14-day elimination test with a recorded reintroduction outcome.
- Flare Mode, a low-glare, high-contrast interface with large touch targets and voice check-in for bad days.
- A one-page Clinician Brief (PDF) and a de-identified HL7 FHIR R4 export coded with LOINC.

All data stays on the phone unless the person chooses to share it. A working Android prototype exists today, with an automated end-to-end test suite and a 30-day synthetic patient cohort for demonstrations.

## 2. Problem, Scientific Rationale and Scope

### The problem

Autoimmune diseases such as rheumatoid arthritis (RA), systemic lupus erythematosus (SLE) and inflammatory bowel disease (IBD) follow an unpredictable cycle of flares and remission. Many patients believe that specific foods make their symptoms worse, and dietary questions are among the most common ones they bring to clinic [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. Yet the evidence a patient can bring to an appointment is usually a memory of "a bad week" rather than a dated record that links meals, symptoms and lab values.

General-purpose diet and symptom apps have not closed this gap. Studies of mobile health apps published in 2025–2026 continue to report steep drop-off in daily use within the first weeks [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. Task fatigue is a recognized cause: long forms, many taps per entry and reminders that arrive on the days a person feels worst [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. For someone with painful hands, brain fog or photosensitivity, a bright screen with small buttons makes tracking hardest on exactly the days the data matters most.

### Scientific rationale

FlareTrack uses instruments clinicians already trust rather than inventing new scores:

- **RAPID3** (Routine Assessment of Patient Index Data 3) combines physical function, pain and the patient's global estimate into a 0–30 score. Published severity bands set remission at 3 or less and high severity above 12 [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. The app exports it with LOINC code `90028-2`.
- **PROMIS-29** measures seven domains (physical function, anxiety, depression, fatigue, sleep disturbance, social participation and pain interference) plus pain intensity. T-scores are centred on 50 with a standard deviation of 10 [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. FlareTrack flags a worsening of 5 or more T-score points, a commonly cited threshold for meaningful change [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT].
- **CRP and ESR** are routine inflammatory markers (LOINC `1988-5` and `4537-7`). They are optional, because most days have no lab result.

**Note on PROMIS T-scores.** The prototype estimates T-scores with a linear approximation around each domain's reference mean. It does not use the official HealthMeasures raw-score-to-T-score lookup tables, which require a license. The app says so on screen. The estimates are suitable for tracking a person's own trend and are not a substitute for the licensed scoring in clinical or research use. Phase 2 would license and ship the official tables.

**The 24–72 hour lag.** Reported food-symptom reactions in inflammatory disease are often delayed rather than immediate [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. Trigger Radar therefore asks, for each flare day and each calm day, whether a flagged food was eaten 24 to 72 hours before. It compares how often each food came before flare days and before calm days. It reports a risk ratio and a confidence value, and it labels each food as *Likely trigger*, *Possible*, *Cleared: safe* or *Not tested*.

**Confounder weighting.** A flare after a short night is weaker evidence against a food. Poor sleep and physiological stress can trigger flares on their own [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. When the wearable data shows sleep under 5.5 hours, or an overnight HRV drop of more than 20% with no trigger meal before it, the flare day counts at 0.6 weight instead of 1.0. The day is then marked "Confounder Adjusted" in both the app and the brief. This keeps one bad night from turning an innocent food into a suspect.

### Scope

Phase 1 covers seven conditions: rheumatoid arthritis, systemic lupus, Crohn's disease and ulcerative colitis, Sjögren's syndrome, systemic sclerosis, myasthenia gravis and Hashimoto's thyroiditis. Each condition has two or three quick symptom tags, such as *Morning stiffness >30m* for RA, *Malar rash* for SLE and *Bulbar/eye weakness* for myasthenia gravis. The tags take one tap and appear in the clinician summary.

FlareTrack is a self-tracking and communication tool. It does not diagnose, prescribe or replace medical advice. Its food associations are observational N-of-1 patterns for discussion with a clinician, not proof of cause.

## 3. Engagement

### What the literature told us (secondary sources)

Published work on patient-reported outcome apps and chronic illness self-tracking shaped three design rules [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]:

1. **Keep the daily task very short.** Sustained use is linked to low-burden entries [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. The daily check-in is three sliders and an optional tag row. Voice entry lets a person say "pain 6, fatigue 7, gut 2", and in Flare Mode a complete spoken check-in saves itself.
2. **Design for the worst day.** Accessibility guidance for people with pain, fatigue, low vision and light sensitivity favours high contrast, low glare and large targets [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. Flare Mode makes every control at least 64 dp tall (the usual minimum is 48 dp). It uses a near-black background with an amber accent.
3. **Give clinicians less, not more.** Clinicians report that raw patient-generated data is hard to use in short visits [VERIFY EXACT CITATION / DOI BEFORE FINAL PDF EXPORT]. The output is therefore a single page, plus a coded FHIR file for systems that can take it.

These are secondary findings from published literature. They are not feedback gathered by this team.

### Direct stakeholder feedback

The table below is reserved for feedback collected directly from patients, caregivers, clinicians and other stakeholders, with the prototype change each one led to. **No entries have been filled in, and none may be invented.** Every row must come from a real, dated conversation, survey or usability session. Record consent and de-identify participants.

| Stakeholder Role | Date | Feedback | Prototype Change Made |
|---|---|---|---|
| **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** |
| **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** |
| **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** | **[INSERT REAL FEEDBACK HERE]** |

*[Reviewer note: if fewer than three real sessions have taken place by submission, delete the empty rows and say plainly how many took place. Do not leave placeholder rows in the final PDF.]*

Phase 2 would recruit people with each of the seven conditions, reaching out to groups under-represented in digital health research. Rheumatology, gastroenterology and neurology clinicians would review the Brief.

## 4. Potential Impact

**For patients on flare days.** Flare Mode is built against the WCAG 2.2 Level AAA contrast target. It has a dark background, warm off-white text and a single amber accent, so the whole app stays readable for someone with photosensitivity or fatigue. Voice check-in and 64 dp targets make logging possible with painful hands. The aim is to keep the data record going through flares, which is when it is most useful and when other apps tend to be abandoned.

**For patient and clinician conversations.** The one-page Clinician Brief holds the condition and period, the top foods with confidence, risk ratio and confounder adjustment, the flares that sleep or HRV may explain, the most reported symptom tags, the latest RAPID3 and PROMIS-29 results with worsening flagged, and the latest dated CRP and ESR. It is designed to be read in under a minute [target, to be validated in Phase 2]. The FHIR R4 Bundle carries the same scores as coded Observations and a QuestionnaireResponse, for practices that can import structured data.

**For food decisions.** The 14-day elimination test turns a suspicion into a structured trial. It starts with one tap from the top suspect, counts down the days and can be stopped early. When it ends, the person records how eating the food again went: *Tolerated*, *Mild reaction* or *Trigger confirmed*. That outcome is the evidence the person and their clinician can act on, and it can prevent unnecessary long-term restriction of foods that turn out to be safe.

### Proposed Phase 2 metrics

These are targets to be measured, not results:

| Area | Metric |
|---|---|
| Engagement | Share of participants still logging at day 30 and day 90; check-ins completed on self-reported flare days |
| Task burden | Median time per daily check-in (target: 15 seconds or less) |
| Accessibility | Flare Mode task completion in usability sessions with participants who have low vision, photosensitivity or hand pain |
| Clinical usefulness | Clinician ratings of the Clinician Brief for clarity and time to read |
| Decision support | Share of elimination tests completed with a recorded reintroduction outcome |
| Safety | Reports of harmful dietary restriction linked to app use (target: none) |

## 5. Feasibility

### What exists today

- **Android prototype (working).** It has every feature described above: the daily check-in with condition tags and a live "Flare day" badge, RAPID3, PROMIS-29, Health Connect reading of HRV, resting heart rate and sleep, the Early Flare Watch card, Trigger Radar with Patient and Researcher views, the elimination test, Flare Mode, the PDF brief and the FHIR export.
- **Automated testing.** 14 Compose end-to-end tests pass on an Android emulator, covering each flow above from a clean launch. Unit tests check the scoring, attribution, baseline and export logic, with Health Connect faked so no external app is needed. *[Reviewer note: 13 end-to-end tests are on `main`; the 14th, condition tags, is in the pending pull request. Update the number to match the build you submit.]*
- **iOS parity (in progress).** The data models, scoring, trigger engine, exports and main screens have been ported to Swift with matching unit tests. The iOS build has not yet been verified in continuous integration. *[Reviewer note: update once the iOS CI runner passes.]*
- **Synthetic cohort.** A reproducible 30-day synthetic patient with planted patterns: nightshades as the trigger, dairy and gluten as safe, and two sleep-confounded flares. It is generated by an open script. No real patient data has been used.

### Design choices that lower risk

- **Local-first.** Check-ins, scores, biomarkers and wearable readings are stored on the device. Nothing is uploaded unless the person exports or shares it, and the exports are de-identified (`Patient/deidentified`).
- **Standards.** The FHIR R4 export uses LOINC `90028-2` (RAPID3), `75418-4` (the PCORI PROMIS panel), `1988-5` (CRP) and `4537-7` (ESR). Each code was checked against loinc.org. An earlier candidate code for RAPID3 was rejected because it identifies a different PROMIS measure.
- **Accessibility.** Flare Mode targets WCAG 2.2 AAA contrast, and touch targets exceed the platform minimums. The app is being built toward Section 508 conformance. A formal accessibility audit is planned for Phase 2.
- **Disclaimer.** FlareTrack is not a medical device and does not diagnose or treat. Its food associations are patterns to discuss with a clinician. This statement must appear on Trigger Radar and the Clinician Brief before any participant testing. *[Reviewer note: the prototype does not show it yet. Add it, or reword this line.]*

### Roadmap

| Phase | Work |
|---|---|
| Now to end of Phase 1 | Collect and record real stakeholder feedback. Verify the iOS build in CI. Submit the narrative. |
| Phase 2, months 1–3 | License the official PROMIS scoring tables. Run an accessibility audit (WCAG 2.2 AAA, Section 508). Run moderated usability sessions across the seven conditions. |
| Phase 2, months 4–6 | A small pilot measuring the Phase 2 metrics. Clinician review of the Brief. A privacy and security review. |

## 6. Innovation

Existing symptom diaries record what happened. Existing food apps count calories. FlareTrack connects the two in a way designed for autoimmune disease:

1. **Lag-aware attribution.** The app looks back 24 to 72 hours before each flare and compares against calm days. It does not simply correlate foods with same-day symptoms.
2. **Confounder-weighted evidence.** Sleep and HRV from the person's own wearable reduce the weight of flares that have another likely explanation, and the app shows the person exactly which days were adjusted.
3. **A full evidence loop.** The app moves from suspicion (Trigger Radar) to a structured test (the 14-day elimination) to a recorded reintroduction outcome and then a clinician-ready summary, all in one place.
4. **Designed for flare days.** Flare Mode treats the worst day as the main use case rather than an edge case.
5. **Built on open source.** Reusing an MIT-licensed nutrition engine put the effort into the autoimmune science and accessibility, not food recognition.

## 7. Disclosures

### AI tool usage

An AI coding assistant (Kiro) was used in every phase, under human direction:

- **Planning and software:** it broke requirements into features and drafted the Android and iOS code, unit tests and end-to-end tests. The team reviewed, ran and accepted or corrected each change.
- **Scientific content and writing:** it drafted the descriptions of RAPID3, PROMIS-29, LOINC coding and the attribution method, and this narrative. LOINC codes were checked against loinc.org, and every literature claim is marked for checking.
- **Synthetic data:** it helped write the script that generates the demo cohort, which contains no real patient data.

No AI tool was used to create stakeholder feedback, and none may be. **Human verification owner:** [INSERT NAME AND ROLE]. This person is responsible for checking every citation, every number and every claim in this document against primary sources before submission.

### Open-source attribution

FlareTrack is built on **Fud AI** (`github.com/apoorvdarshan/fud-ai`), released under the MIT License. The original copyright notice and license are kept in the repository (`LICENSE` and `THIRD_PARTY_NOTICES.md`), and the app's About screen credits the project. The original modules reused from Fud AI include:

- AI food logging from photos (single and multi-photo), text, voice and manual entry, with review and editing before saving.
- Barcode lookup through Open Food Facts, and optional USDA reference values.
- The food diary, saved meals, repeating foods, planned foods and custom serving units.
- The AI Coach chat, and the bring-your-own-key AI provider system.
- Apple Health and Health Connect integration.
- Weight, body measurement and goal tracking, and the Progress charts.
- Widgets, Siri Shortcuts and the share extension.
- Diary export and cloud backup.

The autoimmune modules described in this narrative are the new work built on that base. FlareTrack is an independent project. It is not endorsed by the original Fud AI author, and it is not affiliated with or endorsed by NIH, HHS or any federal agency.
