# Issue #75 — S03, S04, S05, S17, S21 visual review

Updated: 2026-12-17 (Asia/Saigon). Branch `feat/75-g2-figma-screens`. Evidence was generated on source commit `1aa8d599ed470233f1a28b5168687d762d3a9720` (`source-manifest.json` lists SHA-256 of every app source file and both APKs; `dirtyAppSourceFiles` is empty).

## Verification on `1aa8d59`

| Check | Result |
|---|---|
| `:app:testDebugUnitTest` | PASS · 385/385, 0 failures/errors/skips |
| `:app:lintDebug` | PASS · 0 errors |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | PASS |
| `G2RouteCaptureTest` on emulator (real MainActivity/NavHost routes) | PASS · 4/4: Light/Dark × Normal/Easy, each capturing S03, S04, S05, S17, S21 |
| Overlay/diff vs Figma | Generated for all five screens, Light and Dark |
| S04 extra scenarios (snooze/confirm, saved target, action error, degraded permissions, controls, empty, error/retry, loading, read-only, access denied, long list) | PASS · 11/11 on the installed `1aa8d59` APK |
| Real system notification tap / PendingIntent | NOT RUN |
| Persisted pending-write retry integration | NOT RUN |
| S03 with DAV results and selected drug | Captured (`vi_S03_*_ime.png`, `*_selected.png`) using the review catalog below |

## Environment

Headless emulator (`-no-window`), AVD `Glueck75Capture`: API 37.2, 1080×2400, 420 dpi, font scale 1.0, locale `vi-VN` (`device_env.txt`). Fixtures use a fixed review clock (2026-12-16), so the emulator RTC is set to the same day:

```powershell
$env:ANDROID_AVD_HOME = 'D:\glueck75-avd'
emulator -avd Glueck75Capture -port 5584 -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -qemu -rtc base=2026-12-16T11:20:00
.\scripts\run_visual_review.ps1 -Serial emulator-5584 -Screens S03,S04,S05,S17,S21 -RequireEasy `
  -TestClass "com.glueck.app.features.g2_medication.ui.G2RouteCaptureTest#lightNormal,...#darkNormal,...#lightEasy,...#darkEasy" `
  -OutputDir docs\assets\issue75\<run>
```

**DAV review catalog:** the catalog lives outside the APK. Before capturing, build and provision the 3-row fixture `scripts/fixtures/dav_demo.jsonl`: `python -B scripts/build_dav_catalog.py --input scripts/fixtures/dav_demo.jsonl --output <out>.sqlite --expected-rows 3 --expected-input-sha256 <sha256 of the jsonl>` then `python -B scripts/provision_dav_catalog.py --serial emulator-5584 <out>.sqlite`. Rows are synthetic ("Demo A/B/C"), not DAV data.

Evidence: [overlay/diff](../assets/issue75/g2-20261217-final/diff/index.html) · [Android captures](../assets/issue75/g2-20261217-final/android/) · [instrumentation log](../assets/issue75/g2-20261217-final/instrumentation.log). Figma references are cropped 1:1 from `docs/assets/figma/G2_board.png` into `docs/assets/figma/S0x_{light,dark}.png` (method validated pixel-exact on S04).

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
- **S05 (later round):** "Nhập lô" opens the receipt import (S03) for the FAKE demo profile; a "Tổng quan nhập xuất · 7 ngày qua" block keeps the frame layout (period pill, Đã nhập / Đã cấp, T2–CN axis) but shows "—" and "Chưa có dữ liệu nhập xuất 7 ngày qua" because no movement history exists.
- **S21 (later round):** the month pill is a dropdown over the months present in the data and filters the overview and upcoming list; the FAKE fixture now has 3 recorded and 2 planned doses.
- **S03 (later round):** a disabled mic icon sits in the search pill; the review catalog makes result and selected states capturable.
- **S17:** centered hero "N thay đổi", comparison card (previous/follow-up prescription, one row per medicine with Giữ lịch / Đổi lịch / Dừng lịch / Chưa rõ and old→new times), note banner, pinned actions.
- **S03:** back button + search pill, import-kind chips, "Danh mục DAV" card with three info tiles (filled from the selected DAV drug) and Chụp ảnh / Chọn ảnh, results card, manual entry and confirm unchanged. All OCR/DAV/save logic and test tags (`s03-dav-input`, `s03-dav-results`, `s03-dav-empty`) are preserved.

## Known gaps vs Figma (no invented data)

Where the frame has an element that needs data the app does not have, the element is omitted or shown as "—" / "Chưa có dữ liệu"; nothing is fabricated.

| Screen | Gap | Reason |
|---|---|---|
| S03 | Scope chips (Tất cả / Theo tên / Số ĐK / Số lô), "Nguồn" and "Gần đây" rows omitted; mic is disabled | No search-scope, history or speech feature exists. Chips show the real import kind (Đơn thuốc / Hóa đơn) |
| S03 | Captures use a 3-row synthetic catalog | The real 55,030-row DAV snapshot is provisioned outside Git |
| S05 | 4 shortcuts (Xuất kho, Lịch sử, Kiểm kê, Điều chỉnh) are inert; "Nhập lô" works for the FAKE profile only | No screens behind them |
| S05 | 7-day block shows "—" with no bars or trend %; household avatars row omitted | No stock-movement history API and no member list on this route; contracts are frozen |
| S05 | Fixture shows two lots (both "Demo A"), not the frame's three | FAKE data |
| S17 | "Xem đơn" / "Áp dụng thay đổi" are disabled; date/profile rows replaced by prescription ids | No write contract to apply a change set; change set has no date or profile name |
| S21 | Trend chips omitted | No weekly data |
| S21 | Real (non-demo) profiles keep the existing saved-vaccination forms below the new header | Those forms carry edit/reminder logic the frame does not show |
| S04 | Trend chips omitted, synthetic Demo rows, shared bottom bar (#69) | See earlier QA notes |
| All | Real system notification tap and persisted pending-write retry were not run in this round | Covered by `Issue74InstrumentedTest`, not re-run |

## Diff vs Figma

Mean ΔRGB · % pixels > 15. Top regions include the system status bar and the shell title bar ("Glueck v0.1"), so these figures are not a visual approval.

| Screen | Theme | Region | ΔRGB | % |
|---|---|---|---|---|
| S03 | Light / Dark | full | 37.14 / 32.60 | 30.08 / 26.77 |
| S04 | Light / Dark | top | 10.33 / 10.22 | 9.00 / 9.98 |
| S04 | Light / Dark | nav | 114.73 / 10.45 | 71.98 / 11.37 |
| S04 | Light / Dark | scroll | 10.39 / 9.99 | 8.76 / 9.63 |
| S05 | Light / Dark | top | 37.32 / 28.89 | 36.35 / 31.84 |
| S05 | Light / Dark | scroll | 28.25 / 19.90 | 19.73 / 17.06 |
| S17 | Light / Dark | full | 20.65 / 16.35 | 18.00 / 16.38 |
| S21 | Light / Dark | top | 21.02 / 21.56 | 22.01 / 22.29 |
| S21 | Light / Dark | scroll | 29.65 / 16.27 | 21.64 / 17.23 |

Open items: reviewer approval, CI green, `Closes #75` in the PR body (only once the gaps above are accepted).
