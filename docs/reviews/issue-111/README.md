# Review UI · Issue #111

Nguồn triển khai là trang Glueck Android · Bản triển khai trong `Glueck.fig` Kiên bàn giao, bản xuất `2026-12-20T22:47:42.761Z`. Các section dưới đây chứa frame Sáng/Tối và trạng thái thao tác. Hai màn mở từ tab Theo dõi.

| Màn | Route | Section Figma | Frame đối chiếu |
| --- | --- | --- | --- |
| S07 Ghi chỉ số | `tracking/{profileId}` | [Bản triển khai G3](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-10) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1215) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1300) |
| S07 Lịch sử chỉ số | Ghi chỉ số → Lịch sử | [Lịch sử và mốc](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2819-72) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2819-73) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2819-356) |
| S07 Phiên bước chân | Ghi chỉ số → Chỉ số → Bước chân | [Phiên bước chân](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2818-14) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2818-16) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2818-442) |
| S07 Ngưỡng cá nhân | Lịch sử → Ngưỡng cá nhân | [Ngưỡng cá nhân](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2820-72) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2820-73) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2820-158) |
| S08 Tăng trưởng | `maternal-child/{profileId}` | [Lối vào chăm sóc và Tiêm chủng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2824-280) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2824-281) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2824-767) |
| S08 Thai kỳ | Tăng trưởng → Thai kỳ | [Thai kỳ](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2822-344) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2822-346) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2822-1536) |
| S08 Nhật ký bé | Tăng trưởng → Nhật ký bé | [Nhật ký bé](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2823-290) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2823-292) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2823-668) |
| S08 Tiêm chủng | Tăng trưởng → Tiêm chủng | [Tiêm chủng chỉ đọc](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2824-280) | [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2824-480) · [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2824-970) |

`TrackingRoutesEmulatorTest` dùng dữ liệu tổng hợp qua Auth và Firestore Emulator. Tên hồ sơ, số đo, ngày và danh sách mốc lấy từ dữ liệu của tài khoản chạy test. Tên và giá trị trên bản thiết kế là mẫu hiển thị. Form dùng bộ chọn ngày/giờ Android và có thể mở rộng khi người dùng tăng cỡ chữ. Cột mốc và đơn vị trong S07 chỉ đổi cách hiển thị. Dữ liệu huyết áp vẫn lưu theo mmHg. Nhật ký bé hiện thông báo dữ liệu lưu cục bộ khi Firestore trả về cache. Migration Room 2 → 3 bổ sung các cột nullable cho ghi chú, tình trạng tã và giờ đo.

### Kiểm tra bước chân trên thiết bị thật

1. Mở **Theo dõi → Nhật ký sức khỏe → Chỉ số → Bước chân**.
2. Bấm **Bắt đầu**, cấp quyền hoạt động thể chất và đi khoảng 20–30 bước. Kiểm tra số bước tăng trong phiên.
3. Chọn **Kết thúc → Lưu**. Kiểm tra mục Bước chân trong Lịch sử chỉ số, sau đó mở lại màn để xác nhận số bước vẫn còn.
4. Thu hồi quyền Hoạt động thể chất trong cài đặt Android. Bấm **Bắt đầu** và từ chối yêu cầu quyền, rồi kiểm tra có thể chuyển sang nhập số bước bằng tay.
