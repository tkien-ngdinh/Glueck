# Bằng chứng nghiệm thu issue #130

- **Trạng thái:** chưa đủ để nghiệm thu. Phần dữ liệu và logic đã có test tự động; giao diện mới và kiểm thử trên cloud, máy thật chưa làm.
- **Ngày chạy test:** 30/12/2026

## 1. Kiểm tra tự động

| Lệnh | Kết quả |
|---|---|
| `:app:testDebugUnitTest` | 634 test, 0 lỗi |
| `:app:lintDebug`, `:app:assembleDebug`, `:app:compileDebugAndroidTestKotlin` | Đạt |
| `firebase/tests` (13 bộ) | Đạt hết |

Cổng 8080 trên máy chạy test đang bị dịch vụ khác giữ, nên rules chạy ở cổng khác. `c02_c09_e2e` và `t129_audit_closure` ghi cứng cổng 8080, được chạy bằng bản sao tạm chỉ đổi số cổng.

## 2. Đã kiểm bằng test tự động

| Phần | Hành vi | Test |
|---|---|---|
| C01 | Bytes đi qua Render, SHA-256 được so ở hai chiều, tải dở thì đổi ID tệp | `RenderSupabaseDocumentRemoteTest` (server giả) |
| C01 | Ba phạm vi mới lưu, đọc và chặn đúng quyền | `FirestoreProfileDocumentRepositoryTest`, `c01.rules.test.mjs` |
| C01 | Người chăm sóc có quyền ghi tạo được tài liệu; rules trước đó từ chối giao dịch này | `c01.rules.test.mjs` |
| C19 | Bản tóm tắt PDF được lưu, đóng gói, mở lại; thử lại không tạo bản thứ hai | `OfflinePackViewModelTest` |
| C19 | PDF chỉ gồm hồ sơ, tiền sử và thuốc; không đọc được thuốc thì ghi rõ | `OfflinePackViewModelTest` |
| C11 | Lịch sử, gọi lại, chặn gọi lại người không còn quyền | `CallViewModelTest`, `calls.rules.test.mjs` |
| C11 | Không có camera thì tiếp tục bằng thoại; thông báo đổ chuông được gỡ khi trả lời | `CallViewModelTest` |

## 3. Chưa làm

| Việc | Đang chờ |
|---|---|
| Frame Figma Sáng/Tối cho S01 (trạng thái cloud), S19 (tùy chọn PDF), S11 (lịch sử, cuộc gọi đến) | Hạn mức Figma MCP |
| Compose cho các trạng thái trên. ViewModel đã có dữ liệu nhưng chưa màn nào hiện | Frame Figma |
| Overlay/diff và ảnh EasyMode | Compose |
| Ảnh và PDF thật trên S01 qua Render/Supabase | Deploy rules và index, thiết bị API 34 |
| Mở gói S19 khi bật chế độ máy bay (QA-05) | Compose, thiết bị |
| Cuộc gọi hai máy, đổ chuông nền, ngắt khi thu hồi quyền (QA-02) | Deploy index, hai thiết bị |
