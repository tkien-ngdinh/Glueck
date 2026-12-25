# C03-T08: đo OCR và tra cứu DAV trên 30 mẫu (#126)

Đo ngày 24/12/2026 bằng ML Kit Latin có sẵn trong app, `c03Fields` và tra cứu FTS5 trên danh mục DAV đủ 55.030 dòng. Thiết bị: AVD `sdk_gphone16k_x86_64`, API 37. Chưa đo trên máy thật hay ảnh chụp thật.

## Bộ mẫu

- 30 ảnh giả lập, gồm 15 đơn thuốc và 15 hóa đơn, tổng 59 dòng thuốc: `app/src/androidTest/assets/c03-benchmark/`.
- `ground-truth.json` ghi tên, hàm lượng, số lượng, đơn vị và `source_id` DAV của từng dòng.
- Thuốc lấy ngẫu nhiên (seed 126) trong 26.150 dòng DAV vừa một dòng in. Bộ lọc chỉ xét độ dài và có hàm lượng, không xét dòng nào dễ nhận dạng. Thuốc quá dài hoặc thiếu hàm lượng không có trong bộ mẫu.
- Người bệnh, nhà thuốc, số lượng, đơn vị và giá đều là dữ liệu bịa. Có 5 phông chữ và 5 điều kiện: rõ, nghiêng 3–4°, mờ, nhạt màu, nhiễu.
- Tạo lại: `python scripts/build_c03_benchmark.py --catalog <dav_catalog.sqlite>`.

## Kết quả

| Nhóm | Dòng | Tên | Hàm lượng | Số lượng | Đơn vị | Top-1 | Top-5 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **Tất cả** | 59 | 47 (80%) | 41 (69%) | 50 (85%) | 50 (85%) | 43 (73%) | **45 (76%)** |
| Đơn thuốc | 28 | 24 | 20 | 22 | 22 | 20 | 21 |
| Hóa đơn | 31 | 23 | 21 | 28 | 28 | 23 | 24 |
| Rõ | 12 | 10 | 8 | 12 | 12 | 7 | 7 |
| Nghiêng | 15 | 13 | 13 | 13 | 13 | 13 | 13 |
| Mờ | 13 | 9 | 9 | 11 | 11 | 8 | 10 |
| Nhạt | 11 | 11 | 7 | 11 | 11 | 11 | 11 |
| Nhiễu | 8 | 4 | 4 | 3 | 3 | 4 | 4 |

Trường được tính đúng khi khớp hoàn toàn sau khi bỏ dấu, hoa/thường, khoảng trắng và dấu câu. Top-5 chỉ tính khi có đúng `source_id`. Người dùng tự chọn dòng trên màn, nên test lấy dòng OCR gần nhất với dòng in.

Số lượng và đơn vị tách được **chỉ để đo, app chưa dùng**. Khi chọn một dòng OCR, form chỉ nhận tên và hàm lượng. Người dùng tự nhập số lượng và đơn vị khi ghi lô vào kho.

Hai mốc so sánh của Top-5:

- **Cách tách dòng trước #126: 22/59.** Truy vấn cũ giữ cả phần "SL: 28 viên" nên đơn thuốc chỉ đạt 4/28.
- **Chữ đọc đúng hoàn toàn: 54/59.** Đây là mức cao nhất tra cứu đạt được trên bộ này. Bốn dòng trượt vì tên chung khớp quá nhiều thuốc, ví dụ "Paracetamol 500mg" khớp 885 dòng. "Tiocolis, tablets, 4 mg" không có kết quả vì "4 mg" có khoảng trắng không khớp "4mg" trong danh mục.

Bản tách dòng được sửa một lần sau khi xem lỗi của chính bộ mẫu này: nhận đơn vị mất dấu ("vỉ" thành "vi"), Top-5 tăng từ 39 lên 45. Vì vậy 45/59 có thể cao hơn kết quả trên ảnh mới.

## Lỗi còn lại

- **Hàm lượng sai nhưng trông hợp lệ: 1/59.** "Erythromycin 500mg" bị đọc thành "50mg". App không thể tự phát hiện lỗi này, nên bước đối chiếu với chứng từ gốc và xác nhận từng dòng là bắt buộc.
- Nhầm ký tự trong hàm lượng: "1Omg", "10nmg", "Smg", "l00mg". App để nguyên cho người dùng sửa, không tự đoán số.
- Phần số lượng cách xa tên bị tách sang dòng khác hoặc mất (6 dòng).
- Hàm lượng nhiều thành phần ("80mg, 5mg"), đơn vị "GM" hoặc hàm lượng nằm giữa tên chưa được tách riêng. Tra cứu vẫn dùng cả dòng.
- Ảnh nhiễu kém nhất: 4/8 ở Top-5.

Nhận dạng mất khoảng 8 giây mỗi ảnh trên emulator x86_64. Con số này không đại diện cho điện thoại thật.

## Chạy lại

Nạp danh mục theo [dav_catalog.md](../schemas/dav_catalog.md), rồi:

```powershell
adb shell am instrument -w -e davSnapshot true -e class com.glueck.app.features.g2_medication.ui.C03OcrBenchmarkTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

Kết quả từng dòng nằm ở `files/c03_benchmark.json` của app. Test báo lỗi nếu Top-5 dưới 41 hoặc số lượng dưới 46.
