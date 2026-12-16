# Issue #75 — S04 visual review

Updated: 2026-12-17 (Asia/Saigon). Branch `feat/75-g2-figma-screens`. Evidence below was generated on source commit `ea1a5f3ce7141cb8051c0673ec3afa6ab486f9b8` (S04 Figma alignment on top of `737f826`); `source-manifest.json` records that SHA, a clean `app/src` tree and the APK hashes. Only this last capture run is kept in the repository.

Scope of this PR is **S04 only** (`Refs #75`). S03, S05, S17 and S21 are not part of it and issue #75 is not complete.

## Verification on `ea1a5f3`

| Check | Result |
|---|---|
| `:app:testDebugUnitTest` | PASS · 385/385, 0 failures/errors/skips |
| `:app:lintDebug` | PASS |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | PASS |
| `G2RouteCaptureTest` on emulator (real MainActivity/NavHost route) | PASS · 9/9: Light/Dark × Normal/Easy, `s04SnoozeAndConfirm`, `s04SavedNotificationTarget`, `s04ActionError`, `s04DegradedPermissions`, `s04Controls` (search, bell, details, past filter) |
| S04 Light/Dark × Normal/Easy capture, overlay/diff vs Figma | Generated · 4/4, plus scroll, saved-target, action-error, after-confirm, search, reminders, details and filter states |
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

Evidence: [overlay/diff](../assets/issue75/s04-20261217-final-ea1a5f3/diff/index.html) · [Android captures](../assets/issue75/s04-20261217-final-ea1a5f3/android/) · [manifest](../assets/issue75/s04-20261217-final-ea1a5f3/source-manifest.json).

## S04 changes in this PR

- Header (matches frame): search button filters rows by medicine name; reminder bell shows a dot when notifications are off or alarms are inexact and toggles the reminder panel; demo avatar (FAKE profile only). The back button and the inventory shortcut were removed from the header: S04 is a bottom-nav destination, and the inventory (Kho thuốc) is reached from the **Chi tiết** dialog.
- Tabs sit directly under the title. Overview: month pill, two stats, "N lượt sắp đến", **Chi tiết** dialog (counts by state, inventory link) and a three-part progress bar (taken / upcoming / other) computed from the loaded rows.
- Lists: short status labels (Sắp đến, Đang chờ, Đã đặt, Quá giờ, Đã uống), past rows with "Hôm nay · buổi tối" subtitles, **Tất cả** filter dropdown (All / Taken / Canceled) and **Xem cả lịch** (switches to the Đã qua tab when more than three past rows exist).
- Route behavior kept from earlier rounds: tab survives snooze/reload, `reminderOccurrence` kept until the dialog is dismissed, action errors visible outside the dialog, dark track `#183435`.
- Tests: `G2RouteCaptureTest` signs out first, opens the demo panel, and covers the new controls.

## Remaining differences from Figma

| Region | Difference | Reason |
|---|---|---|
| Overview stats | Trend chips ("↑ 8% so với tuần trước") and weekly totals are not shown; the cards show today's counts and "Chưa có dữ liệu tuần" | Needs week-over-week history; the day schedule API (`today(profileId)`) returns one day and `core/contracts/` must not change here. No values are invented |
| Month pill | Display-only, no chevron | No other month can be loaded |
| Subtitles of upcoming rows | Show dose guidance instead of "Hồ sơ của mẹ" / "Nhắc trong 12 phút" | Single profile per route; dose text is the clinically relevant line |
| Avatar | Photo only for the FAKE demo profile; hidden for real profiles | No portrait on this route's contract |
| Row highlight | The frame's highlighted middle row is not reproduced | Visual hover state with no meaning in the app |
| Fixture | Captures use 6 synthetic rows (Demo 1–6), not the frame's sample names/times | FAKE data |

Raw diff against the Figma PNGs (mean ΔRGB · % pixels > 15); the top region includes the system status bar, so these are not a visual approval:

| | top | nav | scroll |
|---|---|---|---|
| Light | 10.52 · 8.92% | 114.73 · 71.98% | 9.23 · 7.10% |
| Dark | 10.22 · 9.98% | 10.45 · 11.37% | 9.99 · 9.63% |

The Light nav region is still divergent and belongs to the shared bottom bar (UI foundation, #69), as do the inactive-tab text color, icon tile gradient and Light status-label text.

S04 is ready for review. It is **not** a full Figma PASS because of the rows above, and not merge approval. Issue #75 stays open for S03/S05/S17/S21.
