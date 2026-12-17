# Issue #75 — S03, S04, S05, S17, S21 visual review

Updated: 2026-12-17 (Asia/Saigon). Branch `feat/75-g2-figma-screens`. Evidence was generated on source commit `f84e33530b5a9cf926646b2ff4dcc4d7f8229568` (`source-manifest.json` lists SHA-256 of every app source file and both APKs; `dirtyAppSourceFiles` is empty).

## Verification on `f84e335`

| Check | Result |
|---|---|
| `:app:testDebugUnitTest` | PASS · 385/385, 0 failures/errors/skips |
| `:app:lintDebug` | PASS · 0 errors |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | PASS |
| `G2RouteCaptureTest` on emulator (real MainActivity/NavHost routes) | PASS · 4/4: Light/Dark × Normal/Easy, each capturing S03, S04, S05, S17, S21 |
| Overlay/diff vs Figma | Generated for all five screens, Light and Dark |
| S04 extra scenarios (snooze/confirm, saved target, action error, degraded permissions, controls) | Last run on `ea1a5f3` (9/9); not re-run here |
| Real system notification tap / PendingIntent | NOT RUN |
| Persisted pending-write retry integration | NOT RUN |
| S03 with DAV results | NOT CAPTURED — see "Known gaps" |

## Environment

Headless emulator (`-no-window`), AVD `Glueck75Capture`: API 37.2, 1080×2400, 420 dpi, font scale 1.0, locale `vi-VN` (`device_env.txt`). Fixtures use a fixed review clock (2026-12-16), so the emulator RTC is set to the same day:

```powershell
$env:ANDROID_AVD_HOME = 'D:\glueck75-avd'
emulator -avd Glueck75Capture -port 5584 -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -qemu -rtc base=2026-12-16T11:20:00
.\scripts\run_visual_review.ps1 -Serial emulator-5584 -Screens S03,S04,S05,S17,S21 -RequireEasy `
  -TestClass "com.glueck.app.features.g2_medication.ui.G2RouteCaptureTest#lightNormal,...#darkNormal,...#lightEasy,...#darkEasy" `
  -OutputDir docs\assets\issue75\<run>
```

Evidence: [overlay/diff](../assets/issue75/g2-20261217-all5/diff/index.html) · [Android captures](../assets/issue75/g2-20261217-all5/android/) · [instrumentation log](../assets/issue75/g2-20261217-all5/instrumentation.log). Figma references are cropped 1:1 from `docs/assets/figma/G2_board.png` into `docs/assets/figma/S0x_{light,dark}.png` (method validated pixel-exact on S04).

## Per-screen table

| Screen | Route / Compose | Figma (file `2vbh4lukNRRKH7iwZkuGGT`) | Android captures (Light/Dark, Normal/Easy) |
|---|---|---|---|
| S03 Nhập thuốc / DAV | `importScreen` · `MedicationImportScreen.kt` | `2062-3219` / `2062-3437` | `vi_S03_{light,dark}_{normal,easy}[_ime,_scroll].png` |
| S04 Lịch uống thuốc | `today` · `S04ScheduleSections.kt` | `2062-645` / `2062-928` | `vi_S04_*` |
| S05 Kho thuốc | `stock` · `G2FigmaScreens.kt` (`G2TitlePage`, `HouseholdInventoryContent`) | `2062-3659` / `2062-3991` | `vi_S05_*` |
| S17 Đối chiếu đơn | `transition` · `G2FigmaScreens.kt` (`S17Page`, `PrescriptionTransitionContent`) | `2062-6651` / `2062-6743` | `vi_S17_*` |
| S21 Sổ tiêm chủng | `vaccination` · `G2FigmaScreens.kt` (`VaccinationFigmaContent`) + `S04Page` header | `2062-7581` / `2062-7864` | `vi_S21_*` |

## What changed

- **S05:** teal hero "Kho thuốc gia đình N lô" with the five shortcut buttons, "Tổng quan" card (valid vs attention lots), "Lô thuốc cần theo dõi" rows sorted by urgency with Còn hạn / Sắp hết hạn / Đã hết hạn / Hết hàng badges. Purchase drafts, retry and error feedback remain below.
- **S21:** shared S04 header (search filters by name, bell toggles reminder status), tabs Sắp tiêm / Đã tiêm / Tất cả, overview card, progress bar, upcoming list, done list with filter and "Xem lịch sử tiêm". Row tap opens details with certificate open/attach. Real (non-demo) profiles keep the existing saved-vaccination forms below the header.
- **S17:** centered hero "N thay đổi", comparison card (previous/follow-up prescription, one row per medicine with Giữ lịch / Đổi lịch / Dừng lịch / Chưa rõ and old→new times), note banner, pinned actions.
- **S03:** back button + search pill, import-kind chips, "Danh mục DAV" card with three info tiles (filled from the selected DAV drug) and Chụp ảnh / Chọn ảnh, results card, manual entry and confirm unchanged. All OCR/DAV/save logic and test tags (`s03-dav-input`, `s03-dav-results`, `s03-dav-empty`) are preserved.

## Known gaps vs Figma (no invented data)

| Screen | Gap | Reason |
|---|---|---|
| S03 | Capture shows "Không mở được nguồn DAV" instead of results | The DAV catalog is provisioned outside the APK (`davSnapshot`); the emulator has none. Results/selected states are exercised by `DavS03InstrumentedTest`, not captured here |
| S03 | Scope chips (Tất cả / Theo tên / Số ĐK / Số lô), "Nguồn" and "Gần đây" rows, mic button | No backing search-scope, source or history feature; chips show the real import kind (Đơn thuốc / Hóa đơn) |
| S05 | Import/issue/history/count/adjust shortcuts are inert; no 7-day chart or trend %; no household avatars row | No stock-movement history API; contracts are frozen |
| S05 | Lot tile letter instead of tinted drug icons; fixture shows two lots, not the frame's three | FAKE data |
| S17 | "Xem đơn" / "Áp dụng thay đổi" are disabled | No write contract for applying a change set from this route |
| S17 | Frame's date/profile rows replaced by prescription ids | Change set carries ids/revisions, not date or name |
| S21 | Trend chips absent; month pill display-only; fixture has one saved dose, so counts differ from the frame | No weekly data; FAKE data |
| S04 | Unchanged from the previous round: trend chips, display-only month pill, synthetic Demo rows, shared bottom bar (#69) | See earlier QA notes |

## Diff vs Figma

Mean ΔRGB · % pixels > 15. Top regions include the system status bar and the shell title bar ("Glueck v0.1"), so these figures are not a visual approval.

| Screen | Theme | Region | ΔRGB | % |
|---|---|---|---|---|
| S03 | Light / Dark | full | 37.24 / 32.84 | 30.42 / 26.89 |
| S04 | Light / Dark | top | 10.33 / 10.22 | 9.00 / 9.98 |
| S04 | Light / Dark | nav | 114.73 / 10.45 | 71.98 / 11.37 |
| S04 | Light / Dark | scroll | 10.39 / 9.99 | 8.76 / 9.63 |
| S05 | Light / Dark | top | 37.73 / 32.17 | 37.18 / 33.72 |
| S05 | Light / Dark | scroll | 49.43 / 29.31 | 34.02 / 29.98 |
| S17 | Light / Dark | full | 20.65 / 16.35 | 18.00 / 16.38 |
| S21 | Light / Dark | top | 19.91 / 20.91 | 21.48 / 23.46 |
| S21 | Light / Dark | scroll | 29.70 / 17.75 | 20.72 / 18.03 |

Open items: reviewer approval, CI green, `Closes #75` in the PR body (only once the gaps above are accepted).
