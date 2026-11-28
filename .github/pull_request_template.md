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
<!-- Với UI: ảnh màn hình. Với logic/contract: log test/lint -->

## Checklist trước khi gửi review
- [ ] Nhánh đặt đúng mẫu `<loại>/<issue-id>-<mô-tả-ngắn>` (vd: `feat/12-c02-access-checker`)
- [ ] Đã chạy `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` xanh
- [ ] Không sửa file nội bộ của gói khác (`features/gX_*` của người khác)
- [ ] Không commit secret (`google-services.json`, `local.properties`, `*.jks`, `.env`)
- [ ] Nếu có thay đổi Contract / Schema, đã cập nhật file trong `docs/contracts/` hoặc `docs/schemas/` và tag chủ gói liên quan
