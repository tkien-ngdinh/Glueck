# Issue #75 — S03, S04, S05, S17, S21 visual review

Updated: 2026-12-17 (Asia/Saigon). Branch `feat/75-g2-figma-screens`, `main` integrated up to `3d00a6b`. Evidence was generated on source commit `65bf506523680c11076be41f8ee695705184cdd7` (`source-manifest.json` lists SHA-256 of every app source file and both APKs; `dirtyAppSourceFiles` is empty).

## Verification on `65bf506`

| Check | Result |
|---|---|
| `:app:testDebugUnitTest` | PASS · 398/398, 0 failures/errors/skips |
| `:app:lintDebug` | PASS · 0 errors |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | PASS |
| `G2RouteCaptureTest` on emulator (real MainActivity/NavHost routes) | PASS · 4/4: Light/Dark × Normal/Easy, each capturing S03, S04, S05, S17, S21 |
| S04 extra scenarios (snooze/confirm, saved target, action error, degraded permissions, controls, empty, error/retry, loading, read-only, access denied, long list) | PASS · 11/11 (`s04-states/`) |
| Issue74 (15), Issue74UiMatrix (4), G2Acceptance (1), G2ReminderOwner (2), DavS03 (2), DavCatalog (4), ReminderPendingIntent (1), ReminderReceiver (2) on emulator | PASS · 31/31 |
| `AppNavigationTest` on emulator | 1/3 · `bottomBar_switchesAcrossAllFivePackageTabs` ("Hôm nay" tab) and `navHost_navigatesSafelyThroughAll25ScreensAndPopsBack` (S02 title) fail. Both fail the same way on base commit `864cc8d`, without this branch |
| Overlay/diff vs Figma | Generated for all five screens, Light and Dark |
| Tap on a notification in the system shade by hand | NOT RUN |

## Environment

Headless emulator (`-no-window`), AVD `Glueck75Capture`: API 37.2, 1080×2400, 420 dpi, font scale 1.0, locale `vi-VN` (`device_env.txt`). Fixtures use a fixed review clock (2026-12-16), so the emulator RTC is set to the same day:

```powershell
$env:ANDROID_AVD_HOME = 'D:\glueck75-avd'
emulator -avd Glueck75Capture -port 5584 -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -qemu -rtc base=2026-12-16T11:20:00
.\scripts\run_visual_review.ps1 -Serial emulator-5584 -Screens S03,S04,S05,S17,S21 -NavScreens 'S04,S05,S21' -RequireEasy `
  -TestClass "com.glueck.app.features.g2_medication.ui.G2RouteCaptureTest#lightNormal,...#darkNormal,...#lightEasy,...#darkEasy" `
  -OutputDir docs\assets\issue75\<run>
```

**DAV review catalog:** the catalog lives outside the APK. Before capturing, build and provision the 3-row fixture `scripts/fixtures/dav_demo.jsonl`: `python -B scripts/build_dav_catalog.py --input scripts/fixtures/dav_demo.jsonl --output <out>.sqlite --expected-rows 3 --expected-input-sha256 <sha256 of the jsonl>` then `python -B scripts/provision_dav_catalog.py --serial emulator-5584 <out>.sqlite`. Rows are synthetic ("Demo A/B/C"), not DAV data.

Evidence: [overlay/diff](../assets/issue75/g2-20261217-rebuild/diff/index.html) · [Android captures](../assets/issue75/g2-20261217-rebuild/android/) · [S04 states](../assets/issue75/g2-20261217-rebuild/s04-states/) · [instrumentation log](../assets/issue75/g2-20261217-rebuild/instrumentation.log).

## Per-screen table

| Screen | Route / Compose | Figma (file `2vbh4lukNRRKH7iwZkuGGT`) | Android captures (Light/Dark, Normal/Easy) |
|---|---|---|---|
| S03 Nhập thuốc / DAV | `importScreen` · `MedicationImportScreen.kt` | `2062-3219` / `2062-3437` | `vi_S03_{light,dark}_{normal,easy}[_ime,_selected,_scroll].png` |
| S04 Lịch uống thuốc | `today` · `S04ScheduleSections.kt` | `2062-645` / `2062-928` | `vi_S04_*` |
| S05 Kho thuốc | `stock` · `G2InventoryScreen.kt` | `2062-3659` / `2062-3991` | `vi_S05_*` |
| S17 Đối chiếu đơn | `transition` · `G2TransitionScreen.kt` | `2062-6651` / `2062-6743` | `vi_S17_*` |
| S21 Sổ tiêm chủng | `vaccination` · `G2VaccinationScreen.kt` | `2062-7581` / `2062-7864` | `vi_S21_*` |

Shared pieces are in `G2FigmaKit.kt`. Sizes, radii, colours and gradient stops come from the layers of the Figma file; colours are primitives in `Color.kt`, with no raw hex in the G2 screens.

## Deliberate differences from the frames

| Where | Difference | Reason |
|---|---|---|
| All | Labels the frame draws off-centre or past their box (tabs, S03 tiles, S05 shortcuts and legend, S21 "2 mũi", S05 "Sắp hết hạn", S04 times) are centred or given room | They are text-offset artifacts of the frame; copying them clips or overlaps text |
| S04, S05, S21 | Light bottom bar is the shared glass bar | Agreed in #69; the frame keeps the dark bar |
| All | Letter spacing of small text is widened slightly | The bundled Google Sans Flex has no optical-size cut |

## Elements without data or behaviour behind them

| Screen | State |
|---|---|
| S03 | "Số lô" chip and mic are inert: the DAV catalog has no lot column and there is no speech feature. Medicines A/B appear for the FAKE profile only |
| S04 | Weekly figures and trends are sample data of the FAKE profile |
| S05 | Xuất kho, Lịch sử, Kiểm kê, Điều chỉnh are inert (no screens). 7-day chart, trends, profile shortcuts and portraits are FAKE-only; a real household sees its valid/attention lots and a "no data for the last 7 days" line |
| S17 | "Áp dụng thay đổi" opens a dialog saying the change cannot be applied yet: there is no write contract |
| S21 | Trend chips and sample doses are FAKE-only; real profiles keep the saved-vaccination forms |

## Diff vs Figma

Mean ΔRGB, before this round → now.

| Screen | Region | Light | Dark |
|---|---|---|---|
| S03 | full | 37.14 → 6.46 | 32.60 → 6.43 |
| S04 | top | 10.33 → 6.23 | 10.22 → 6.65 |
| S04 | scroll | 10.39 → 4.60 | 9.99 → 4.94 |
| S05 | top | 37.32 → 4.20 | 28.89 → 4.55 |
| S05 | scroll | 28.25 → 4.79 | 19.90 → 5.10 |
| S17 | full | 20.65 → 4.62 | 16.35 → 4.68 |
| S21 | top | 21.02 → 6.58 | 21.56 → 7.02 |
| S21 | scroll | 29.65 → 4.96 | 16.27 → 5.31 |
| S04, S05, S21 | bottom bar | 114.5–114.7 (glass bar, see above) | 9.4–9.8 |
