# Bằng chứng nghiệm thu issue #130

- **Trạng thái:** chưa đủ để nghiệm thu. Dữ liệu và logic đã có test tự động. Giao diện mới đã chạy trên API 34 bằng dữ liệu FAKE. Frame Figma đã dựng thành file `.fig` nhưng chưa có trong file Figma chung. Cloud thật và cuộc gọi hai máy chưa thử.
- **Ngày chạy test:** 30/12/2026
- **Thiết bị:** máy ảo Pixel 7, API 34. Chưa chạy trên API khác.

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

## 3. Giao diện trên thiết bị

Ảnh do `Issue130StatesCaptureTest` chụp từ màn thật, dữ liệu FAKE cố định. Mỗi trạng thái có ảnh Sáng, Tối và EasyMode (nền sáng).

| Màn | Trạng thái | Sáng | Tối | EasyMode |
|---|---|---|---|---|
| S01 | Đang tải tệp lên | [ảnh](states/app/S01-uploading_light.png) | [ảnh](states/app/S01-uploading_dark.png) | [ảnh](states/app/S01-uploading_easy.png) |
| S01 | Đang tải tệp về; tệp khác ghi "Đã tải lên" | [ảnh](states/app/S01-downloading_light.png) | [ảnh](states/app/S01-downloading_dark.png) | [ảnh](states/app/S01-downloading_easy.png) |
| S19 | Chọn tệp và bản tóm tắt PDF | [ảnh](states/app/S19-choose_light.png) | [ảnh](states/app/S19-choose_dark.png) | [ảnh](states/app/S19-choose_easy.png) |
| S19 | Đang tạo bản tóm tắt PDF | [ảnh](states/app/S19-preparing_light.png) | [ảnh](states/app/S19-preparing_dark.png) | [ảnh](states/app/S19-preparing_easy.png) |
| S19 | Bộ hồ sơ đã sẵn sàng | [ảnh](states/app/S19-ready_light.png) | [ảnh](states/app/S19-ready_dark.png) | [ảnh](states/app/S19-ready_easy.png) |
| S19 | Danh sách mục trong bộ | [ảnh](states/app/S19-items_light.png) | [ảnh](states/app/S19-items_dark.png) | [ảnh](states/app/S19-items_easy.png) |
| S19 | Mở tài liệu khi bật chế độ máy bay | [ảnh](states/app/S19-offline-document_light.png) | [ảnh](states/app/S19-offline-document_dark.png) | [ảnh](states/app/S19-offline-document_easy.png) |
| S19 | Mở bản tóm tắt PDF khi bật chế độ máy bay | [ảnh](states/app/S19-offline-summary_light.png) | [ảnh](states/app/S19-offline-summary_dark.png) | [ảnh](states/app/S19-offline-summary_easy.png) |
| S11 | Cuộc gọi đến | [ảnh](states/app/S11-incoming_light.png) | [ảnh](states/app/S11-incoming_dark.png) | [ảnh](states/app/S11-incoming_easy.png) |
| S11 | Không có camera, tiếp tục bằng thoại | [ảnh](states/app/S11-voice-only_light.png) | [ảnh](states/app/S11-voice-only_dark.png) | [ảnh](states/app/S11-voice-only_easy.png) |
| S11 | Danh bạ và lịch sử cuộc gọi | [ảnh](states/app/S11-history-top_light.png) | [ảnh](states/app/S11-history-top_dark.png) | [ảnh](states/app/S11-history-top_easy.png) |
| S11 | Lịch sử cuộc gọi, cuộn xuống cuối | [ảnh](states/app/S11-history_light.png) | [ảnh](states/app/S11-history_dark.png) | [ảnh](states/app/S11-history_easy.png) |
| S11 | Chưa có cuộc gọi | [ảnh](states/app/S11-history-empty_light.png) | [ảnh](states/app/S11-history-empty_dark.png) | [ảnh](states/app/S11-history-empty_easy.png) |

S19 (QA-05): bộ gồm một đơn thuốc và bản tóm tắt PDF được tạo trước, sau đó bật chế độ máy bay và mở cả hai. Hai ảnh `S19-offline-*` chụp lúc đang ngắt mạng.

## 4. Frame Figma

Các frame dưới đây đã dựng trong file `.fig`, nhân bản từ frame gốc của màn trong trang **Glueck Android · Bản triển khai**. Node đích và ảnh đối chiếu sẽ được điền khi section có trong file Figma chung.

| Trạng thái | Frame nhân bản (Sáng / Tối) | Node Loopra nguồn (Sáng / Tối) | Node Glueck đích |
|---|---|---|---|
| S01 · Đang tải tệp lên | `2062:215` / `2062:428` | `51:100548` / `51:110804` | Chờ dán vào file chung |
| S01 · Đang tải tệp về; tệp khác ghi "Đã tải lên" | `2062:215` / `2062:428` | `51:100548` / `51:110804` | Chờ dán vào file chung |
| S19 · Chọn tệp và bản tóm tắt PDF | `2062:7041` / `2062:7114` | `51:100383` / `51:110631` | Chờ dán vào file chung |
| S19 · Đang tạo bản tóm tắt PDF | `2062:7041` / `2062:7114` | `51:100383` / `51:110631` | Chờ dán vào file chung |
| S19 · Danh sách mục trong bộ | `2062:7041` / `2062:7114` | `51:100383` / `51:110631` | Chờ dán vào file chung |
| S19 · Mở bản tóm tắt PDF khi bật chế độ máy bay | `2062:7041` / `2062:7114` | `51:100383` / `51:110631` | Chờ dán vào file chung |
| S11 · Cuộc gọi đến | `2062:5607` / `2062:5737` | `51:94875` / `51:104983` | Chờ dán vào file chung |
| S11 · Không có camera, tiếp tục bằng thoại | `2062:5607` / `2062:5737` | `51:94875` / `51:104983` | Chờ dán vào file chung |
| S11 · Danh bạ và lịch sử cuộc gọi | `2062:6839` / `2062:6938` | `51:98250` / `51:108422` | Chờ dán vào file chung |
| S11 · Chưa có cuộc gọi | `2062:6839` / `2062:6938` | `51:98250` / `51:108422` | Chờ dán vào file chung |

Hai trạng thái danh bạ và lịch sử của S11 dùng nền và nút quay lại của frame S18, vì frame S11 hiện có chỉ vẽ màn đang gọi trên nền tối.

## 5. Chưa làm

| Việc | Đang chờ |
|---|---|
| Đưa section #130 vào file Figma chung, gắn node vào issue, overlay/diff với PNG 1× | Dán file `.fig` |
| Ảnh và PDF thật trên S01 qua Render/Supabase | Deploy rules và index |
| Cuộc gọi hai máy, đổ chuông nền, ngắt khi thu hồi quyền (QA-02) | Deploy index, hai thiết bị (người làm không có đủ hai máy) |
