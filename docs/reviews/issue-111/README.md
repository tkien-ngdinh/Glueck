# Review UI · Issue #111

| Luồng | Route thật | Nguồn bố cục |
| --- | --- | --- |
| S07 | `tracking/{profileId}` | Loopra **19 Activity** [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-95460) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-105580). Dựng theo thứ tự thanh điều hướng, tiêu đề lớn, ba phân đoạn, tổng quan hai ô số, rồi cụm sự kiện có icon. Biểu đồ và ngưỡng thay số đơn/chi tiêu. Cấu trúc form và CTA đáy lấy từ **54 Personal info** [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-100761) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-111021). |
| S08 | `maternal-child/{profileId}` | Loopra **69 Personal account** [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-102918) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-113238) là nguồn trực tiếp của S08 Glueck. Dựng lại thứ tự tiêu đề giữa, số nổi bật, thẻ có họa tiết, dải bốn nút icon và biểu đồ. Các lối tắt chuyển sang Ghi số đo, Thai kỳ, Nhật ký bé và Tiêm chủng. Các luồng con dùng hàng sự kiện từ 19 và form có CTA đáy từ 54. |

Nguồn tham chiếu là `Glueck.fig` Kiên gửi, bản xuất `2026-12-11T22:29:54Z`, trùng bản bàn giao trong issue. Các trạng thái bổ sung được chuyển thể trực tiếp trong Compose theo yêu cầu của Kiên. Dùng màu và typography Glueck, giao diện VI/EN và EasyMode. Biểu đồ phân biệt mốc bằng hình dạng, có danh sách sự kiện có thể thao tác riêng. Form mẹ và bé dùng bộ chọn ngày/giờ của Android.

Các ảnh nghiệm thu dùng tài khoản và dữ liệu tổng hợp trên Auth/Firestore Emulator. Cảm biến bước chân thật cần kiểm lại trên điện thoại Android có cảm biến.
