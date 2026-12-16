# Glueck

## Thay đổi giao diện Android

1. Trước khi viết Compose, mở đúng frame Sáng/Tối trong trang **Glueck Android · Bản triển khai**. Ghi mã màn, route, node Figma và phiên bản. Dùng [bảng tra Figma và tài nguyên](docs/DESIGN_SYSTEM.md) ở mục 6.
2. Khi Glueck thiếu màn hoặc trạng thái, nhân bản frame Loopra phù hợp vào trang Glueck, cập nhật nội dung, theme và trạng thái tại đó trước khi code. Ghi cả node Loopra nguồn và node Glueck đích. Xuất PNG 1× từ chính các frame cần kiểm.
3. Dùng `GlueckTheme`, token, component và asset dùng chung. Giữ state, callback và đường điều hướng của màn thật. So từng lớp với Figma, đặc biệt font, padding/margin, asset, viền, gradient và trạng thái chọn.
4. Làm theo [quy trình triển khai và review UI](docs/UI_VISUAL_REVIEW.md). Người làm chạy app với dữ liệu cố định, tạo overlay/diff và lặp đến khi các mục đạt. Reviewer checkout đúng SHA, tự chạy lại đường điều hướng và gửi kết quả cho từng màn. Chỉ duyệt khi có bằng chứng cho từng frame và mọi sai khác có chủ đích đã được thống nhất.
