# Bằng chứng nghiệm thu issue #130

- **Trạng thái:** chưa đủ để nghiệm thu. Dữ liệu và logic đã có test tự động. Giao diện mới đã chạy trên API 34 bằng dữ liệu FAKE. Đã có 20 frame trong file Figma chung và ảnh đối chiếu. Cloud thật và cuộc gọi hai máy chưa thử.
- **Ngày chạy test:** 30/12/2026
- **Thiết bị:** máy ảo Pixel 7, API 34. Chưa chạy trên API khác.

## 1. Kiểm tra tự động

| Lệnh | Kết quả |
|---|---|
| `:app:testDebugUnitTest` | 638 test, 0 lỗi |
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
| C19 | Chọn đủ 20 tệp và bật kèm PDF thì bị chặn trước khi tạo và lưu PDF | `OfflinePackViewModelTest` |
| C01 | Server trả `STORAGE_UPSTREAM_ERROR` thì chuyển ngay sang ID tệp kế tiếp, không gửi lại ID cũ | `RenderSupabaseDocumentRemoteTest` |
| C01 | Tệp chat: người không phải người tạo hay admin bị từ chối mà không chạm trần 1.000 biểu thức; kênh gắn đợt cập nhật được | `c01.rules.test.mjs` |
| C19 | PDF chỉ gồm hồ sơ, tiền sử và thuốc; không đọc được thuốc thì ghi rõ | `OfflinePackViewModelTest` |
| C11 | Lịch sử, gọi lại, chặn gọi lại người không còn quyền | `CallViewModelTest`, `calls.rules.test.mjs` |
| C11 | Không có camera thì tiếp tục bằng thoại; thông báo đổ chuông được gỡ khi trả lời | `CallViewModelTest` |

## 3. Giao diện trên thiết bị

Ảnh do `Issue130StatesCaptureTest` chụp từ màn thật, dữ liệu FAKE cố định. Mỗi trạng thái có ảnh Sáng, Tối và EasyMode (nền sáng).

| Màn | Trạng thái | Sáng | Tối | EasyMode |
|---|---|---|---|---|
| S01 | Đang tải tệp lên | [ảnh](states/app/S01-uploading_light.png) | [ảnh](states/app/S01-uploading_dark.png) | [ảnh](states/app/S01-uploading_easy.png) |
| S01 | Đang tải tệp về; tệp khác ghi "Đã tải lên" | [ảnh](states/app/S01-downloading_light.png) | [ảnh](states/app/S01-downloading_dark.png) | [ảnh](states/app/S01-downloading_easy.png) |
| S01 | Tab Tài liệu, cuộn xuống cuối | [ảnh](states/app/S01-documents-end_light.png) | [ảnh](states/app/S01-documents-end_dark.png) | [ảnh](states/app/S01-documents-end_easy.png) |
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

## 4. Frame Figma và đối chiếu

Trong file Glueck chung, trang **Glueck Android · Bản triển khai** có section [**"Glueck G1 · Trạng thái mới S01, S19, S11 (issue #130)"**](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1261) (`3274:1261`) với 20 frame, nhân bản từ frame gốc của từng màn.

PNG được xuất 1× từ chính các frame đó ngày 30/12/2026. Mỗi ô có cặp Sáng / Tối. Phần trăm là tỷ lệ điểm ảnh lệch quá 15/255 ở cỡ 412×915 dp, không tính thanh trạng thái, thanh điều hướng hệ thống và, ở S01 · Đang tải tệp về, thanh điều hướng đáy.

| Trạng thái | Node Loopra nguồn | Node Glueck nguồn | Node Glueck mới | PNG Figma 1× | Figma · app · overlay · diff |
|---|---|---|---|---|---|
| S01 · Đang tải tệp lên | `51:100548` / `51:110804` | `2062:215` / `2062:428` | [`3274:1262`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1262) / [`3274:1429`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1429) | [Sáng](states/figma/S01-uploading_light.png) · [Tối](states/figma/S01-uploading_dark.png) | [3,62%](states/diff/S01-uploading_light.png) / [3,60%](states/diff/S01-uploading_dark.png) |
| S01 · Đang tải tệp về và kiểm tra | `51:100548` / `51:110804` | `2062:215` / `2062:428` | [`3274:1600`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1600) / [`3274:1773`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1773) | [Sáng](states/figma/S01-downloading_light.png) · [Tối](states/figma/S01-downloading_dark.png) | [8,16%](states/diff/S01-downloading_light.png) / [8,16%](states/diff/S01-downloading_dark.png) |
| S19 · Chọn tệp và bản tóm tắt PDF | `51:100383` / `51:110631` | `2062:7041` / `2062:7114` | [`3274:1950`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1950) / [`3274:1996`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-1996) | [Sáng](states/figma/S19-choose_light.png) · [Tối](states/figma/S19-choose_dark.png) | [4,80%](states/diff/S19-choose_light.png) / [4,88%](states/diff/S19-choose_dark.png) |
| S19 · Đang tạo bản tóm tắt PDF | `51:100383` / `51:110631` | `2062:7041` / `2062:7114` | [`3274:2046`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2046) / [`3274:2094`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2094) | [Sáng](states/figma/S19-preparing_light.png) · [Tối](states/figma/S19-preparing_dark.png) | [4,25%](states/diff/S19-preparing_light.png) / [4,31%](states/diff/S19-preparing_dark.png) |
| S19 · Bộ hồ sơ có bản tóm tắt | `51:100383` / `51:110631` | `2062:7041` / `2062:7114` | [`3274:2146`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2146) / [`3274:2202`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2202) | [Sáng](states/figma/S19-items_light.png) · [Tối](states/figma/S19-items_dark.png) | [3,68%](states/diff/S19-items_light.png) / [3,55%](states/diff/S19-items_dark.png) |
| S19 · Mở bản tóm tắt khi ngoại tuyến | `51:100383` / `51:110631` | `2062:7041` / `2062:7114` | [`3274:2262`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2262) / [`3274:2342`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2342) | [Sáng](states/figma/S19-offline-summary_light.png) · [Tối](states/figma/S19-offline-summary_dark.png) | [3,33%](states/diff/S19-offline-summary_light.png) / [3,20%](states/diff/S19-offline-summary_dark.png) |
| S11 · Cuộc gọi đến | `51:94875` / `51:104983` | `2062:5607` / `2062:5737` | [`3274:2426`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2426) / [`3274:2502`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2502) | [Sáng](states/figma/S11-incoming_light.png) · [Tối](states/figma/S11-incoming_dark.png) | [6,56%](states/diff/S11-incoming_light.png) / [6,56%](states/diff/S11-incoming_dark.png) |
| S11 · Không có camera, gọi thoại | `51:94875` / `51:104983` | `2062:5607` / `2062:5737` | [`3274:2578`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2578) / [`3274:2693`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2693) | [Sáng](states/figma/S11-voice-only_light.png) · [Tối](states/figma/S11-voice-only_dark.png) | [8,86%](states/diff/S11-voice-only_light.png) / [8,69%](states/diff/S11-voice-only_dark.png) |
| S11 · Danh bạ và lịch sử cuộc gọi | `51:98250` / `51:108422` | `2062:6839` / `2062:6938` | [`3274:2808`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2808) / [`3274:2851`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2851) | [Sáng](states/figma/S11-history-top_light.png) · [Tối](states/figma/S11-history-top_dark.png) | [4,13%](states/diff/S11-history-top_light.png) / [4,12%](states/diff/S11-history-top_dark.png) |
| S11 · Chưa có cuộc gọi | `51:98250` / `51:108422` | `2062:6839` / `2062:6938` | [`3274:2898`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2898) / [`3274:2930`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2930) | [Sáng](states/figma/S11-history-empty_light.png) · [Tối](states/figma/S11-history-empty_dark.png) | [2,99%](states/diff/S11-history-empty_light.png) / [2,98%](states/diff/S11-history-empty_dark.png) |

**Đã cập nhật 10 frame S11, S19 theo review của PR #144** (section dán lại nên mã node của cả 20 frame đổi từ `3257:…` sang `3274:…`):

| Frame | Đã sửa |
|---|---|
| S11 · Cuộc gọi đến | Nút Từ chối nền `#B42318`, nút Nhận nền `#067647`, icon trắng, có nhãn "Từ chối" / "Nhận" 14 SemiBold bên dưới |
| S11 · Danh bạ và lịch sử; Chưa có cuộc gọi | Nút Gọi thoại, Gọi video, Gọi lại cao 48 dp |
| S19 · Chọn tệp; Đang tạo bản tóm tắt | Dòng tổng kết: "Đã chọn 1 tệp (24 byte) + bản tóm tắt PDF", dòng dưới "Tối đa 20 tệp, 50 MB" |

Mã node từng frame được suy từ mã section và thứ tự lớp trong file `.fig`. Cách này cho đúng cả 24 mã của section #128. Link section `3274:1261` lấy trực tiếp từ Figma; link frame cuối (`3274:2930`) đã được mở thử và đúng.

Khác biệt còn lại:
- Viền chữ: khoảng cách chữ của Compose hẹp hơn Figma một chút, thấy rõ ở câu dài.
- S11 đang gọi: quả cầu và pha của sóng âm lệch so với frame gốc. Phần này có từ trước, #130 không đổi.
- S01: ở ảnh `S01-downloading`, thanh điều hướng đáy che nút "Mở bằng chứng" vì test chỉ cuộn vừa đủ. Màn đã có đệm đáy 120 dp; ảnh `S01-documents-end` cho thấy cuộn tiếp thì thẻ cuối nằm hẳn trên thanh.
- S01: ảnh bìa và thanh điều hướng đáy khác frame gốc như đã ghi ở #128.

Cần biết khi duyệt:
- **Frame được dựng sau khi đã có code**, theo màn đang chạy, nên không phải thiết kế duyệt trước. Diff cho thấy frame và app khớp nhau; bố cục vẫn cần Kiên duyệt.
- Danh bạ và lịch sử của S11 dùng nền và nút quay lại của frame S18, vì frame S11 hiện có chỉ vẽ màn đang gọi trên nền tối.
- Ba trạng thái chụp thêm (bộ hồ sơ đã sẵn sàng, mở tài liệu khi ngoại tuyến, lịch sử cuộn xuống cuối) chưa có frame riêng.

## 5. Chưa làm

| Việc | Đang chờ |
|---|---|
| Duyệt lại 10 frame S11, S19 đã sửa theo review PR #144 | Kiên |
| Ảnh và PDF thật trên S01 qua Render/Supabase | Deploy rules và index |
| Cuộc gọi hai máy, đổ chuông nền, ngắt khi thu hồi quyền (QA-02) | Deploy index, hai thiết bị (người làm không có đủ hai máy) |
