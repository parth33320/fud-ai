# Testing policy (Android)

Keep builds fast and avoid unnecessary emulator runs. Pick the lowest tier that covers the change.

1. **Every code change: fast JVM check.** Run `./gradlew testDebugUnitTest`, or the targeted unit test class for the edited area (`--tests '*ClassName'`). Do not run instrumented end-to-end tests for routine logic, copy or small polish changes.
2. **Targeted UI changes.** Also compile the instrumented tests with `./gradlew assembleDebugAndroidTest`. Only when an emulator is attached and the change affects that specific flow, run just the affected class or method:
   `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.apoorvdarshan.calorietracker.autoimmune.AutoimmuneEndToEndTest#methodName`
3. **Full end-to-end suite: milestone gate only.** Run the whole `AutoimmuneEndToEndTest` class only for major merges, releases or pre-demo verification.

Rules for tests:
- Unit tests stay fast, deterministic and independent of external apps.
- Use fake or in-memory repositories for Health Connect (for example `BiometricRepository.replaceAll` / `upsert`), never the Health Connect Toolbox.

Every PR states which tier ran, the exact commands, the results, and which tests were skipped.

Known baseline on `main`: `testDebugUnitTest` has 42 failures in ChallengeGroups, SharedPreferencesDataStore, WeeklyChallengeSending, RepeatingFood*, StorageMaintenance and ChallengeGroupsViewModel tests (plus order-dependent flakes such as DriveConsentCompletionTest). They are not caused by new work; compare against them rather than treating them as new failures.
