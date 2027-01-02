# Issue #134 / PR #148 — Visual Review Evidence (Updated)

Bộ bằng chứng hình ảnh mới nhất trên **cả 2 thiết bị** (`Pixel_8` API 37 tiếng Việt + `Redmi 23117RA68G` API 36 tiếng Anh), đối chiếu trực tiếp với **Figma gốc của nhóm** (`G3_board.png`, `2062:2413` S25 Sáng, `2062:2596` S25 Tối và `S06` Hành trình khám).

## Thiết bị đã kiểm chứng (cả 2 chạy PASS `Issue134RedmiE2ETest` trên cùng build)
- **`pixel8-api37/`** — Google `Pixel_8` AVD (`sdk_gphone16k_x86_64`, Android 17 / API 37, `1080×2400`, `420 dpi`), locale VI. **17 ảnh mới**.
- **`redmi-api36/`** — Xiaomi Redmi `23117RA68G` (`emerald_global`, Android 16 / API 36, `1080×2400`, `440 dpi`, wireless ADB), locale EN. **17 ảnh mới**.

## Trạng thái UI đã kiểm chứng
- **S25 List:** empty state card cân giữa, 1 CTA chính, 3 loại kênh (`FAMILY`/`DIRECT_1ON1`/`CARE_ENGAGEMENT`), 1 thẻ lời mời chờ xác nhận, EasyMode gọn.
- **S25 Chat Live:** `CALL_CARD`, `VOICE`, `LOCATION_CARD`, tin nhận + avatar vector, tin gửi + trả lời trích dẫn, Dark mode status bar trắng, IME keyboard, hiển thị tên từ `user_directory`, giới hạn ≤ 3 người xem C24 cho kênh 5–6 người, chọn nhanh tài liệu C01 + mở xem PDF trực tiếp bằng `PdfViewerDialog`.
- **S06 Visit & PDF:** ảnh đầu + ảnh cuộn C21/T02a (báo đúng `"Không còn nhắc lịch khám"` khi chưa đăng ký báo thức thật), đính ảnh/PDF sau khám, hộp thoại PDF nền trắng thuần không lặp tiêu đề.

## Đối chiếu Diff 4 cột (`diff/index.html`)
- `diff/s25_chat_light_2062_diff.png` — mean |ΔRGB| `27.3`, `>15: 20.0%`
- `diff/s25_chat_dark_2062_diff.png` — mean |ΔRGB| `29.8`, `>15: 25.4%`
- `diff/s06_visit_light_2062_diff.png` — mean |ΔRGB| `23.2`, `>15: 15.2%`
- `diff/s06_visit_dark_2062_diff.png` — mean |ΔRGB| `13.4`, `>15: 14.6%`

## Ghi chú Figma & Render
- Section Figma phụ `3378:1210` chưa tự cập nhật qua MCP do tài khoản Figma đang kết nối không có quyền truy cập file `2Vbh4lukNRRKH7iwZkuGGT`. Giao diện thực tế bám trực tiếp `2062:2413` / `2062:2596` & `G3_board.png`.
- Render backend `https://glueck.onrender.com/healthz` đang trả `502` (`x-render-routing: no-deploy`) nên 2 thiết bị được kiểm chứng với local Firebase Emulators + standalone backend `:8081`.
