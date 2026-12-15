## Liên kết Issue
<!-- Bắt buộc gắn mã Issue để GitHub Project tự chuyển sang In Review / Done -->
Closes #

## Gói / Luồng nghiệp vụ
- Gói phụ trách: `G1 / G2 / G3 / G4 / G5 / Core`
- Mã luồng / nền: `Cxx / T0x`

## Mô tả thay đổi
<!-- Tóm tắt ngắn gọn 2–5 dòng: làm gì, vì sao, ảnh hưởng tới contract nào nếu có -->
- 

## Đối chiếu tiêu chí hoàn thành (Acceptance Criteria)
- [ ] Đã bám sát đặc tả luồng / contract trong `docs/contracts/` và `docs/flows/`
- [ ] Đủ trạng thái UI (Đang tải / Rỗng / Lỗi / Thành công / Thiếu quyền nếu có)
- [ ] Song ngữ Việt – Anh (`strings.xml` + `values-en/strings.xml`) và tương thích Chế độ chữ lớn (Easy Mode)

## Cách kiểm tra & Thiết bị đã thử
1. 
2. 
- Thiết bị / Môi trường đã thử: `AVD API ...` hoặc `Máy Android thật ...`
- Chế độ dữ liệu: `FAKE / EMULATOR / FIREBASE`

## Ảnh chụp màn hình / Log kiểm thử
<!-- Với UI: đính kèm cặp ảnh Figma (`node-id` & phiên bản), ảnh Android Light/Dark (Normal + EasyMode + cuộn đáy nếu màn dài), overlay/diff và bảng quyết định sai khác có chủ đích. Với logic/contract: log test/lint -->
- **Figma Node / Version:** `...`
- **Mã màn / route thật / fixture / SHA đã kiểm:** `...`
- **Cách chạy lại và báo cáo UI:** `...` · [Hướng dẫn kiểm UI](https://github.com/tkien-ngdinh/Glueck/blob/main/docs/UI_VISUAL_REVIEW.md)
- **Sai khác có chủ đích (nếu có):** `...`

## Checklist trước khi gửi review
- [ ] Nhánh đặt đúng mẫu `<loại>/<issue-id>-<mô-tả-ngắn>` (vd: `feat/12-c02-access-checker`)
- [ ] Đã chạy `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` xanh
- [ ] Nếu là PR UI: đã đối chiếu Sáng/Tối & EasyMode theo `docs/DESIGN_SYSTEM.md` §6 (ngưỡng `1–2 dp` chỉ cho làm tròn, không lệch cấu trúc/tracking/line-box)
- [ ] Nếu là PR UI: reviewer tự chạy lại đúng SHA, đối chiếu từng màn và xác nhận các sai khác có chủ đích
- [ ] Không sửa file nội bộ của gói khác (`features/gX_*` của người khác)
- [ ] Không commit secret (`google-services.json`, `local.properties`, `*.jks`, `.env`)
- [ ] Nếu có thay đổi Contract / Schema, đã cập nhật file trong `docs/contracts/` hoặc `docs/schemas/` và tag chủ gói liên quan
