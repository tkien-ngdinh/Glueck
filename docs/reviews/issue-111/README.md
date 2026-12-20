# Review UI · Issue #111

| Luồng | Route thật | Nguồn bố cục |
| --- | --- | --- |
| S07 | `tracking/{profileId}` | Cặp Glueck [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1215) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1300) dùng mẫu Loopra **54 Personal info** cho form. Lịch sử lấy cách nhóm theo ngày và hàng sự kiện ở Loopra **19 Activity**, chuyển thành biểu đồ sức khỏe và mốc thuốc/khám. |
| S08 | `maternal-child/{profileId}` | Dùng lại cặp Glueck [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-4695) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-4890) đã chuyển thể. Dùng thẻ dashboard cho số đo WHO, cấu trúc form của **54 Personal info** cho nhật ký, cấu trúc danh sách mục của **19 Activity** cho lịch sử và lịch tiêm. |

Nguồn tham chiếu là `Glueck.fig` Kiên gửi, bản xuất `2026-12-11T22:29:54Z`, trùng bản bàn giao trong issue. Các trạng thái bổ sung được chuyển thể trực tiếp trong Compose theo yêu cầu của Kiên. Dùng màu và typography Glueck, giao diện VI/EN và EasyMode. Biểu đồ phân biệt mốc bằng hình dạng, có danh sách sự kiện có thể thao tác riêng. Form mẹ và bé dùng bộ chọn ngày/giờ của Android.

Các ảnh nghiệm thu dùng tài khoản và dữ liệu tổng hợp trên Auth/Firestore Emulator. Cảm biến bước chân thật cần kiểm lại trên điện thoại Android có cảm biến.
