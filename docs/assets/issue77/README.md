# Issue #77 · G3 screens, splash and intro

Implementation notes and local Figma crops for [Issue #77](https://github.com/tkien-ngdinh/Glueck/issues/77). The PNGs in this folder are pixel crops from the checked-in `G3_board.png` and `APP_board.png` references; use the linked Figma nodes as the source of truth when a crop and node differ.

## Links to track

- Repository: <https://github.com/tkien-ngdinh/Glueck>
- Issue #77: <https://github.com/tkien-ngdinh/Glueck/issues/77>
- PR #100 (review requested): <https://github.com/tkien-ngdinh/Glueck/pull/100>
- Project board: <https://github.com/users/tkien-ngdinh/projects/3>
- Tracking and QA sheet: <https://docs.google.com/spreadsheets/d/1tLBeIywJNOXLRiAWWmXc-DDDozBXcVTjn2WeD5GcCGg/edit>
- Team hub and report: <https://docs.google.com/document/d/1INEVTzQc4BSPfHBn0KjuGWkxI3GDutGdVkjXx4xeE5Y/edit>
- Figma G3 board: <https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-10>
- Figma common screens: <https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-13>
- Loopra source reference (use only if a frame is absent): <https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=6-4>
- Shared UI implementation PR #89: <https://github.com/tkien-ngdinh/Glueck/pull/89>
- Visual review process: [docs/UI_VISUAL_REVIEW.md](../../UI_VISUAL_REVIEW.md)
- Full local Figma export catalog: [docs/assets/figma/README.md](../figma/README.md)

## Frame and implementation map

| Screen | Figma Light / Dark nodes | Local comparison crops | Implementation entry point |
| --- | --- | --- | --- |
| S06 · Visit summary | [`2062:4343`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-4343) / [`2062:4517`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-4517) | `S06_light.png`, `S06_dark.png` | `G3NavGraph` → `VisitRoute` (merged with #76 in PR #97) |
| S07 · Health log | [`2062:1215`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1215) / [`2062:1300`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1300) | `S07_light.png`, `S07_dark.png` | `G3NavGraph` → `HealthJournalRoute` → `HealthJournalEntryForm` |
| S08 · Child growth | [`2062:4695`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-4695) / [`2062:4888`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-4888) | `S08_light.png`, `S08_dark.png` | `G3NavGraph` → `MaternalChildRoute` |
| S20 · Weekly goals | [`2062:7191`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-7191) / [`2062:7384`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-7384) | `S20_light.png`, `S20_dark.png` | `G3NavGraph` → `GoalsRoute` |
| S25 · Family chat | [`2062:2413`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-2413) / [`2062:2596`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-2596) | `S25_light.png`, `S25_dark.png` | `G3NavGraph` → `ChatRoute` |
| APP-SPLASH | [`2074:6`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-6) / [`2074:77`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-77) | `APP-SPLASH_light.png`, `APP-SPLASH_dark.png` | `GlueckLaunchGate` → `GlueckSplashScreen` |
| APP-INTRO-01 | [`2074:148`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-148) / [`2074:262`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-262) | `APP-INTRO-01_light.png`, `APP-INTRO-01_dark.png` | `GlueckLaunchGate` → page 1 of `GlueckIntroPager` |
| APP-INTRO-02 | [`2074:380`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-380) / [`2074:486`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-486) | `APP-INTRO-02_light.png`, `APP-INTRO-02_dark.png` | `GlueckLaunchGate` → page 2 of `GlueckIntroPager` |
| APP-INTRO-03 | [`2074:596`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-596) / [`2074:676`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2074-676) | `APP-INTRO-03_light.png`, `APP-INTRO-03_dark.png` | `GlueckLaunchGate` → page 3 of `GlueckIntroPager` |

The onboarding is one horizontal pager with three pages. Artwork resources live in `app/src/main/res/drawable[-night]-nodpi/`; shared, translated text and actions are composed above the artwork. The S07 Figma frame records blood pressure; the UI saves systolic and diastolic values together and routes to the existing history state.

## Plan, dependencies and deferred work

1. Confirm README links, issue acceptance, Figma nodes, route ownership and existing UI contracts.
2. Implement the five G3 route screens and a three-page startup pager, reusing current navigation, state, authentication and repository access patterns.
3. Compare Android Light and Dark captures at the issue's 1080×2400, 420 dpi, `vi-VN`, font scale 1.0 profile. Record any design deviation with the reason and reviewer approval.
4. Run the build and the visual review workflow in [docs/UI_VISUAL_REVIEW.md](../../UI_VISUAL_REVIEW.md); include screenshots and a short Splash → Intro → login recording in the PR.
5. Open PR #100 with `Closes #77`, target `main` (now that #76 is merged), and request reviewer Diệp (`@bicdiep`).

Prerequisites #51, #69, and #76 are merged. #76 landed in `main` via [PR #97](https://github.com/tkien-ngdinh/Glueck/pull/97) at merge commit `3ba293935540b49ca3621f4d78435a3bae92a1d0`; S06 and the shared `ShortReportRenderer` now come from that merge. [PR #100](https://github.com/tkien-ngdinh/Glueck/pull/100) is based directly on `main` and contains the remaining #77 changes. Issue owner: Kiên (`@tkien-ngdinh`); reviewer: Diệp (`@bicdiep`); issue schedule: Dec 13–17, 2026.

The visual-review runner documented by the issue is `./scripts/run_visual_review.ps1 -Serial <serial> -Screens <codes> -TestClass <testclass> -RequireEasy -OutputDir <newdir>`. Use a fresh output directory for each capture batch. CI, Android screenshots, the startup recording, reviewer approval and accepted deviations remain required before merge.

## Validation and remaining review

- `:app:testDebugUnitTest`: 45 suites, 390 tests, 0 failures, 0 errors, 0 skipped (run before the #76 rebase; #77 code is unchanged by that rebase).
- `:app:lintDebug` and `:app:assembleDebug`: successful before the #76 rebase. A post-rebase rerun is blocked in this workspace because the pre-existing untracked `gradle/gradle-daemon-jvm.properties` requests Java 25, which is unavailable here, and the toolchain download is network-blocked.
- Physical-device smoke: Xiaomi 23117RA68G, Android 16 / API 36, 1080×2400, 440 dpi; Intro 01 dark renders without the former white edge strip. The screenshot is [here](evidence/APP-INTRO-01_dark_api36.png). It is smoke evidence only; it does not meet the issue's API 37 / 420 dpi visual-review profile.
- GitHub `governance-check` checks reported for PR #100 pass. No Gradle build/unit CI result is published for this PR.
- API 37 Pixel 8 AVD screenshots for all five G3 screens and Splash/Intro Light/Dark are attached in the PR comment and indexed in [evidence/README.md](evidence/README.md). Instrumentation captured 10 G3 screenshots successfully. The visual runner could not produce its diff report because the checked-in Figma crops are 380 px wide (S25 is 378 px) while the validator expects 412 px; resolve/confirm the frame export width before treating a pixel-diff score as acceptance evidence.
- The Splash → Intro → login recording and reviewer approval are still required before merge. The API 36 physical-device smoke screenshot remains [here](evidence/APP-INTRO-01_dark_api36.png).
