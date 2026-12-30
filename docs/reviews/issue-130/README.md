# Bằng chứng nghiệm thu issue #130

- **Trạng thái:** chưa đủ để nghiệm thu. Dữ liệu và logic đã có test tự động. Giao diện mới đã viết nhưng chưa có frame Figma và chưa chạy trên thiết bị. Cloud thật chưa thử.
- **Ngày chạy test:** 30/12/2026

## 1. Kiểm tra tự động

| Lệnh | Kết quả |
|---|---|
| `:app:testDebugUnitTest` | 637 test, 0 lỗi |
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

## 3. Giao diện đã viết, chưa đối chiếu

Các trạng thái dưới đây **chưa có frame Figma**, vì tài khoản Figma chỉ có quyền View và đã hết lượt gọi MCP. Chúng dùng component và token sẵn có của G1.

| Màn | Trạng thái mới | Component | Frame gốc của màn (Sáng / Tối) |
|---|---|---|---|
| S01 | Đang tải lên, đã tải lên, đang tải về | `FormDialog`, `CardColumn`, `GlueckButton` | `2062:215` / `2062:428` |
| S19 | Công tắc kèm bản tóm tắt PDF, đang tạo PDF, hồ sơ chưa có tài liệu | `ToggleRow`, `FigmaCard`, `PillButton` | `2062:7041` / `2062:7114` |
| S11 | Lịch sử gọi: đang đọc, lỗi, trống, gọi nhỡ, gọi lại | `FigmaCard`, `PillButton` | `2062:5607` / `2062:5737` |

Cuộc gọi đến khi app chạy nền dùng lại thông báo T02b và màn S11 sẵn có, không thêm giao diện mới.

## 4. Chưa làm

| Việc | Đang chờ |
|---|---|
| Frame Figma Sáng/Tối cho các trạng thái ở mục 3, gắn node vào issue | Quyền sửa Figma |
| Ảnh Sáng/Tối/EasyMode và overlay/diff | Frame Figma, thiết bị API 34 |
| Ảnh và PDF thật trên S01 qua Render/Supabase | Deploy rules và index, thiết bị API 34 |
| Mở gói S19 khi bật chế độ máy bay (QA-05) | Thiết bị API 34 |
| Cuộc gọi hai máy, đổ chuông nền, ngắt khi thu hồi quyền (QA-02) | Deploy index, hai thiết bị (người làm không có đủ hai máy) |
