# Issue #75 — S04 follow-up on PR review

Updated: 2026-12-16 (Asia/Saigon). Branch `feat/75-g2-figma-screens`; source under test was local HEAD `b7461a5dc985cc0ce844f41db4a0c255011f6821` plus the dirty source listed in the final [manifest](../assets/issue75/s04-20261216-review-b1e00f8/source-manifest.json). This is not the reviewer SHA `b1e00f8`; that object is not present in this checkout. Nothing committed or pushed; GitHub PR text was not changed.

## Latest S04 result

| Check | Result |
|---|---|
| Unit tests (372), lintDebug, debug APK, AndroidTest APK | PASS on source before the final AndroidTest-only screenshot/fixture-row edit; AndroidTest APK rebuilt after that edit |
| S04 VI Light/Dark × Normal/Easy and state captures | Instrumentation `G2RouteCaptureTest`: 7/7 PASS on the dedicated API 37 AVD during the latest run |
| Figma comparison | NOT PASS / reviewer recheck needed; unmasked raw comparison at [latest overlay/diff report](../assets/issue75/s04-20261216-review-b1e00f8/diff/index.html) |
| Actual notification tap / PendingIntent | NOT RUN |
| Persisted pending-write retry integration | NOT RUN |
| S03/S05/S17/S21 visual review | NOT RUN; eight source PNGs absent |

Latest capture files: [Android PNGs](../assets/issue75/s04-20261216-review-b1e00f8/android/), [diff panels/report](../assets/issue75/s04-20261216-review-b1e00f8/diff/), [instrumentation log](../assets/issue75/s04-20261216-review-b1e00f8/instrumentation.log), [device properties](../assets/issue75/s04-20261216-review-b1e00f8/device_env.txt). The run captured VI Light/Dark Normal/Easy plus saved-target, action-error, and after-confirm states. FAKE fixture screenshots and SavedStateHandle navigation are not proof of production notification delivery or persisted-write retry.

## Environment and reproducibility

The capture was run in Windows PowerShell against the existing dedicated AVD `Glueck75Capture`, serial `emulator-5584`, private ADB port 5038; API 37, 1080×2400, 420 dpi, vi-VN, font scale 1.0. JDK was Temurin 21.0.13.1+2 at `C:\Users\tranl\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2`; SDK at `C:\Users\tranl\AppData\Local\Android\Sdk`. No toolchain or machine config was added to Git. The final instrumentation output is `OK (7 tests)`.

After that run, a status probe of ADB 5038 failed to start the daemon (`could not read ok from ADB Server`); no emulator/adb process or listener was visible to the subsequent probe. Thus the capture evidence is from the successful run, but the AVD/ADB server is **not confirmed active now**. Do not infer this as a Java/SDK installation failure. Restart only the same dedicated AVD/server if another capture becomes necessary; do not wipe a user AVD.

Build command used for required checks:

```powershell
$env:JAVA_HOME='C:\Users\tranl\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2'
$env:ANDROID_HOME='C:\Users\tranl\AppData\Local\Android\Sdk'
$env:ANDROID_ADB_SERVER_PORT='5038'
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain --max-workers=1 '-Pkotlin.compiler.execution.strategy=in-process' '-Dorg.gradle.jvmargs=-Xmx2048m -XX:ActiveProcessorCount=4'
```

Latest artifact hashes recorded by the manifest: app APK `a06a8da2d7bb03d0fd1b1a6d982eaed91ba8b04a88870f4eeb4a95d6271115f7`; AndroidTest APK `a71815362ebf0f4db8645a576e9c7ce7c5f3a4ae4d66ba20c4418cfbabd96552`. The app APK hash predates the final AndroidTest-only capture edit; the AndroidTest APK hash is from the final capture build.

## S04 changes in this worktree

- `G2NavGraph.kt`: route-owned selected tab survives loading; consume one-shot reminder occurrence after opening; render action error outside loading/error content; route inventory action in FAKE.
- `G2Components.kt`, `S04ScheduleSections.kt`, `MedicationScheduleScreens.kt`: S04 inventory affordance outside detail, Figma-oriented theme-aware stat/label/progress colors, route-owned tab, detail callback remains.
- `G2ViewModels.kt`, `FakeG2MedicationReadApi.kt`: expose demo access and isolate/reset FAKE fixture data; retryable FAKE write-error injection.
- `G2RouteCaptureTest.kt`, `Issue74UiMatrixTest.kt`, `G2Previews.kt`: regression coverage for tab after snooze/reload, one-shot notification target, action error, capture state and fixture rows; keep real MainActivity/NavHost route.

## Review findings still open

| Region | Figma reference | App/result | Compose cause / file | Recheck |
|---|---|---|---|---|
| Header | Search, bell, avatar; aligned utility row above title | Back plus medication affordance; still differs intentionally to preserve current route navigation and available callbacks | S04 shell is custom in `G2Components.kt` / `G2NavGraph.kt`; no search/bell actions or profile portrait are supplied by this route contract | Compare latest Light/Dark Normal/Easy PNGs; reviewer must decide whether this interaction deviation is acceptable |
| Overview | Month selector, trend chip, Details action and three-part progress within the overview card | Card/stats/progress exist, but these controls and week/trend data are absent | `S04ScheduleSections.kt` only receives schedule-derived values; it must not fabricate unavailable trend/week values | Compare top diff; add controls only when backed by real state/callbacks, then recapture all four variants |
| Medication rows | “All” filter, compact medication rows/status labels, and “View all schedule” | Current sections group/filter occurrences, but row density/status copy and schedule CTA still do not fully match the frame | `S04ScheduleSections.kt` and `MedicationScheduleScreens.kt` render occurrence/detail components while preserving #74 callbacks | Compare scroll diff and inspect long/Easy captures; keep confirm/snooze/version state behavior intact |

- Header utility row still differs: design shows search/bell/avatar; app retains back and a medication affordance to preserve available navigation/contracts.
- Overview still lacks the design's month selector, trend chip, “Details” action and three-part progress semantics; available schedule data does not support inventing weekly values.
- Dose list still differs in filter/“view all schedule”, compact row/status-label presentation, and frame-matching data. The existing capture fixture is synthetic and is not production data.
- Latest raw diff metrics: Light top mean ΔRGB 11.14 (9.29% pixels >15); Light nav 114.70 (71.95%); Light scroll 9.44 (7.21%). Dark top 11.34 (10.11%); Dark nav 10.45 (11.37%); Dark scroll 12.16 (11.71%). Do not treat these metrics as visual approval; the Light nav remains especially divergent.
- Behavior fixes from the review are covered by the latest 7/7 FAKE instrumentation run for selected tab, saved notification target return, and action-error dialog. Actual notification tap and persisted pending-write retry remain NOT RUN. The earlier 372 unit tests/lint/build passed, but the final AndroidTest-only edit was checked by rebuilding/running capture, not by claiming all tests were rerun afterward.

S04 is ready for reviewer inspection of the implementation and unresolved design choices, **not** visual PASS or merge approval. S03/S05/S17/S21 each still lack their light/dark source PNGs; do not construct replacement frames or claim those screens pass. Issue #75 is not complete.
