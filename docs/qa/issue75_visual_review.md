# Issue #75 — S04 follow-up after review

Updated: 2026-12-16 (Asia/Saigon). Branch `feat/75-g2-figma-screens`; pushed HEAD before the current test-fixture edit is `4530d3e601ed64a82f3455a607b804962783ddde` (matches `origin/feat/75-g2-figma-screens`). The demo-panel entry step in `G2RouteCaptureTest.kt` is local and uncommitted. The PNG/overlay set under `s04-20261216-review-b1e00f8/` is historical evidence from an earlier source revision; it does not prove the current edits visually pass. No new capture, overlay, diff, or source manifest was generated in this run.

## Latest verification on current working tree

| Check | Result |
|---|---|
| `:app:testDebugUnitTest` | PASS · 385/385, 0 failures/errors/skips |
| `:app:lintDebug` | PASS |
| `:app:assembleDebug` | PASS |
| `:app:assembleDebugAndroidTest` | PASS; latest build compiled `G2RouteCaptureTest.kt` after adding the demo-account panel tap |
| S04 notification-target instrumentation on device | NOT RUN; ADB 5038 could not start and no dedicated capture AVD was active/configured in the checked AVD home |
| S04 Light/Dark × Normal/Easy recapture and current overlay/diff | NOT RUN; current screen output remains unverified visually |
| Real notification tap / PendingIntent | NOT RUN |
| Persisted pending-write retry integration | NOT RUN |
| S03/S05/S17/S21 visual review | NOT RUN; eight source PNGs remain absent |

The existing report at [historical overlay/diff](../assets/issue75/s04-20261216-review-b1e00f8/diff/index.html) and [historical Android captures](../assets/issue75/s04-20261216-review-b1e00f8/android/) remain unchanged. They are not evidence for this local follow-up.

## Environment and reproduction

Windows PowerShell; Temurin JDK `21.0.13.1+2` at `C:\Users\tranl\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2`; Android SDK at `C:\Users\tranl\AppData\Local\Android\Sdk`; private ADB port 5038. No ADB/emulator process or listener was visible; `adb devices`/shell probes failed with `could not read ok from ADB Server`. The checked AVD home contained only `Medium_Phone` (API 37, 1080×2400, 420 dpi); it was not started because it is the user's AVD. No dedicated `Glueck75Capture` AVD was present in that checked AVD home.

The checkout's existing `app/build/.../classes.jar` was locked by another process. To avoid deleting or modifying that artifact, the successful Gradle run redirected outputs into the system temporary directory with a temporary init script. The required tasks completed successfully (JDK/SDK variables set as above):

```powershell
$init = Join-Path $env:TEMP 'issue75-isolated-build.gradle'
# The temporary init script redirects each project's buildDirectory to $env:TEMP\issue75-gradle-build.
.\gradlew.bat -I $init :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --console=plain --max-workers=1 '-Pkotlin.compiler.execution.strategy=in-process' '-Dorg.gradle.jvmargs=-Xmx2048m -XX:ActiveProcessorCount=4'
```

Build output/APKs are temporary and not in Git. SHA-256: debug APK `A1AF5F8D9EAEABE2584F530D01F1A65A31F3F739A4F6202D766DE7FF5817C10F`; AndroidTest APK `4BD2A48312466190E3551F49F74B23FDF9ABC45055F43E7742FF378DE4324C18`.
## S04 changes in this worktree

- `G2NavGraph.kt`: route-owned selected tab survives loading; keep `reminderOccurrence` available while the reminder dialog is shown, and clear it when the dialog is dismissed; render action errors outside loading/error content; route inventory action in FAKE.
- `G2Components.kt`, `S04ScheduleSections.kt`, `MedicationScheduleScreens.kt`: S04 has a distinct inventory icon, theme-aware stat/label/progress colors, route-owned tab, and the existing detail callback; removed dead `scheduleStyle` branches from the generic page.
- `G2ViewModels.kt`, `FakeG2MedicationReadApi.kt`: expose demo access and isolate/reset FAKE fixture data; retryable FAKE write-error injection.
- `G2RouteCaptureTest.kt`, `Issue74UiMatrixTest.kt`, `G2Previews.kt`: regression coverage for tab after snooze/reload, notification target label persistence through dialog dismissal, action error, capture state and fixture rows; keep the real MainActivity/NavHost route. The test opens the demo-account panel before selecting a role, matching `G2AcceptanceScreensTest`. The new harness compiles, but instrumentation has not been rerun on a device in this follow-up.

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
- Historical behavior evidence: a prior 7/7 FAKE instrumentation run covered selected tab, saved notification-target return, and action-error dialog before the current follow-up. In this follow-up, all 385 unit tests, lint, debug APK and AndroidTest APK passed; the new notification-label assertion compiled but was NOT RUN on-device because ADB/AVD was unavailable. Actual notification tap and persisted pending-write retry remain NOT RUN.

S04 is ready for reviewer inspection of the implementation and unresolved design choices, **not** visual PASS or merge approval. S03/S05/S17/S21 each still lack their light/dark source PNGs; do not construct replacement frames or claim those screens pass. Issue #75 is not complete.
