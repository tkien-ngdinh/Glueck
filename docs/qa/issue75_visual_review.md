# Issue #75 — S04 visual review

Updated: 2026-12-17 (Asia/Saigon). Branch `feat/75-g2-figma-screens`. Evidence below was generated on source commit `49328be388c7952ddeec084a0d5fe32284878f71` (the previous pushed HEAD `41938c3` plus the test-only commit `49328be`); `source-manifest.json` records that SHA, a clean `app/src` tree and the APK hashes. Only this last capture run is kept in the repository.

Scope of this PR is **S04 only** (`Refs #75`). S03, S05, S17 and S21 are not part of it and issue #75 is not complete.

## Verification on `49328be`

| Check | Result |
|---|---|
| `:app:testDebugUnitTest` | PASS · 385/385, 0 failures/errors/skips |
| `:app:lintDebug` | PASS |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | PASS |
| `G2RouteCaptureTest` on emulator (real MainActivity/NavHost route) | PASS · 7/7: `s04LightNormal`, `s04DarkNormal`, `s04LightEasy`, `s04DarkEasy`, `s04SnoozeAndConfirm`, `s04SavedNotificationTarget`, `s04ActionError` |
| S04 Light/Dark × Normal/Easy capture, overlay/diff vs Figma | Generated · 4/4 (+ scroll, saved-target, action-error and after-confirm states) |
| Real system notification tap / PendingIntent | NOT RUN |
| Persisted pending-write retry integration | NOT RUN |
| S03/S05/S17/S21 | NOT RUN; eight source PNGs remain absent |

`SavedNotificationTarget` asserts that the line "Hẹn từ thông báo nhắc" is visible while the reminder dialog is open and gone after it is closed; the capture shows the line and the dark progress track in `#183435`.

## Environment

Headless emulator (`-no-window`), AVD `Glueck75Capture`: API 37.2 (`google/sdk_gphone16k_x86_64`), 1080×2400, 420 dpi, x86_64, font scale 1.0, locale `vi-VN` (see `device_env.txt`). Windows, Temurin JDK 21 (`C:\Users\tranl\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2`), Python 3.15 with Pillow.

Fixtures use a fixed review clock (`2026-12-16`, occurrence at 19:18 +07) while the local reminder scheduler reads the device clock. A capture run after that occurrence has passed makes confirm fail with "no permission / expired" (`s04SnoozeAndConfirm`). The emulator was therefore started with `-qemu -rtc base=2026-12-16T11:20:00` and automatic time disabled. Reproduce:

```powershell
$env:ANDROID_AVD_HOME = 'D:\glueck75-avd'
emulator -avd Glueck75Capture -port 5584 -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -qemu -rtc base=2026-12-16T11:20:00
.\scripts\run_visual_review.ps1 -Serial emulator-5584 -Screens S04 -Themes light,dark -RequireEasy `
  -TestClass "com.glueck.app.features.g2_medication.ui.G2RouteCaptureTest#s04LightNormal,...#s04DarkEasy,...#s04SnoozeAndConfirm,...#s04SavedNotificationTarget,...#s04ActionError" `
  -OutputDir docs\assets\issue75\<run>
```

Evidence: [overlay/diff](../assets/issue75/s04-20261216-final-49328be/diff/index.html) · [Android captures](../assets/issue75/s04-20261216-final-49328be/android/) · [manifest](../assets/issue75/s04-20261216-final-49328be/source-manifest.json).

## S04 changes in this PR

- `G2NavGraph.kt`: route-owned selected tab survives loading/snooze; `reminderOccurrence` stays available while the reminder dialog is shown and is cleared when it is dismissed; action errors are rendered outside the detail dialog; inventory entry restored in FAKE.
- `G2Components.kt`, `S04ScheduleSections.kt`, `MedicationScheduleScreens.kt`: S04 page shell with distinct inventory icon, theme-aware stat/label/progress colors, dark track `#183435`; removed dead `scheduleStyle` branches from the generic page.
- `G2ViewModels.kt`, `FakeG2MedicationReadApi.kt`: demo access, isolated/resettable FAKE fixture data, retryable write-error injection.
- `G2RouteCaptureTest.kt`, `Issue74UiMatrixTest.kt`, `G2Previews.kt`: regression coverage for tab after snooze/reload, notification-target label through dialog dismissal, action error and fixture rows. The capture signs out first and opens the demo-account panel before choosing a role, like `G2AcceptanceScreensTest`.

## Open differences from Figma (need reviewer decision)

| Region | Figma reference | App/result | Cause | Next step |
|---|---|---|---|---|
| Header | Search, bell, avatar utility row above title | Back plus a medication/inventory affordance | S04 route has no search/bell callbacks or portrait to bind; kept to preserve navigation and #74 callbacks | Reviewer to accept the deviation, or specify the actions to wire |
| Overview | Month selector, trend chip, "Details" action, three-part progress | Card, two stats and a two-part progress exist; controls, trend and weekly data are absent | Schedule data has no weekly/trend values and none are fabricated | Add only when backed by real state/callbacks, then recapture all four variants |
| Medication rows | "All" filter, compact rows/status labels, "View all schedule" | Sections group/filter occurrences; row density, status copy and schedule CTA still differ | Rows reuse occurrence/detail components while keeping #74 callbacks | Compare scroll diff; keep confirm/snooze/version behavior intact |

Raw diff metrics against the Figma PNGs (mean ΔRGB, % pixels > 15); the "top" region includes the system status bar (clock/battery), so these are not a visual approval:

| | top | nav | scroll |
|---|---|---|---|
| Light | 16.79 · 16.45% | 114.73 · 71.98% | 9.44 · 7.21% |
| Dark | 17.61 · 19.95% | 10.45 · 11.37% | 12.16 · 11.72% |

The Light nav region remains especially divergent. Shared-foundation deviations (inactive tab text, past-accent bar, icon tile gradient, status-label text in Light) belong to the UI foundation work in #69, not to this PR.

S04 is ready for reviewer inspection of the implementation and the open design choices above; it is **not** a Figma PASS and not merge approval. Issue #75 stays open for S03/S05/S17/S21.
