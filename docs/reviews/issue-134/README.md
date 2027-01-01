# Issue #134 / PR #148 — Visual Review Evidence (Round 3)

Bộ bằng chứng hình ảnh đối chiếu trực tiếp với **Figma gốc của nhóm** (`G3_board.png`, `2062:2413` S25 Sáng, `2062:2596` S25 Tối và `S06` Hành trình khám).

## Thiết bị kiểm chứng vòng 3
- **`pixel8-api37/`** — Google `Pixel_8` AVD (`sdk_gphone16k_x86_64`, Android 17 / API 37, `1080×2400`, `420 dpi`). Xem `pixel8-api37/device_env.txt`.
- Lưu ý: `redmi-api36/` lưu bộ ảnh từ vòng 2 (`588c562`). Ở vòng 3 người dùng yêu cầu kiểm chứng trên `Pixel_8` trước và chỉ kích hoạt Redmi khi chạy kiểm thử 2 máy cloud (sau khi redeploy Render backend).

## Các trạng thái mới đã chụp trên `pixel8-api37/` (17 ảnh)
- **S25 · Danh sách kênh (đủ 3 loại kênh + 1 lời mời chờ xác nhận):**
  - `s25_list_empty_light.png` (empty state card cân giữa, 1 CTA chính)
  - `s25_list_light.png`, `s25_list_dark.png`, `s25_list_easy.png`
- **S25 · Phòng chat live (khớp `2062:2413` / `2062:2596`):**
  - `s25_chat_light.png` (tin nhận + avatar + CALL_CARD + VOICE + LOCATION_CARD + tin gửi)
  - `s25_chat_reply_light.png` (trả lời trích dẫn, timestamp đã ổn định)
  - `s25_chat_dark.png` (bong bóng gửi trắng, CTA teal đậm `#006B6D`, icon thanh trạng thái trắng)
  - `s25_chat_easy.png` (EasyMode giữ nguyên tỉ lệ composer thoáng)
  - `s25_chat_ime_light.png` (trạng thái mở bàn phím IME)
- **S06 · Hành trình khám, C21, T02a & PDF:**
  - `s06_visit_light.png`, `s06_visit_dark.png`, `s06_visit_easy.png`
  - `s06_visit_light_scroll.png`, `s06_visit_dark_scroll.png`, `s06_visit_easy_scroll.png`
  - `s06_visit_light_outcome.png` (Sổ tiêm chủng C21, badge nhắc lịch khám T02a, nút Đính ảnh/PDF sau khám)
  - `s06_pdf_viewer.png` (nền trắng thuần, tiêu đề không lặp chữ `Báo cáo Khám định kỳ E2E`, mục `6. Sổ tiêm chủng (C21)`)

## Đối chiếu Diff 4 cột (`diff/index.html`)
- `diff/s25_chat_light_2062_diff.png` — mean |ΔRGB| `29.9`, `>15: 22.4%` (khác chủ yếu do nội dung dữ liệu seed thực tế gồm call/voice/location card thay vì card demo tĩnh).
- `diff/s25_chat_dark_2062_diff.png` — mean |ΔRGB| `29.8`, `>15: 25.4%`.
- `diff/s06_visit_light_2062_diff.png` — mean |ΔRGB| `23.1`, `>15: 15.2%`.
- `diff/s06_visit_dark_2062_diff.png` — mean |ΔRGB| `13.4`, `>15: 14.6%`.

## Hạng mục chờ Figma cập nhật thêm
- Section Figma phụ `3378:1210` chưa được đồng bộ lại qua MCP trong phiên này do lỗi quyền truy cập file key `2Vbh4lukNRRKH7iwZkuGGT` từ tài khoản Figma đang kết nối — cần chủ file kiểm tra/cập nhật sau nếu muốn giữ section phụ đồng bộ với `2062:2413` / `2062:2596`.
