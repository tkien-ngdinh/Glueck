# ADR-0001: Kiến trúc Hilt + Tài liệu Contract trong Git + Phân tách GitHub / Sheet

- **Ngày:** 28/11/2026
- **Trạng thái:** Đã chốt (Day-0 Setup)

## Bối cảnh
Dự án tiền nhiệm (`Taroshimaya`) sử dụng Google Doc 49 tab cho cả tài liệu nghiệp vụ lẫn schema/contract kỹ thuật, Google Sheet 13 tab cho toàn bộ 135 task cá nhân, và DI thủ công (`DefaultAppContainer`). Thực tế triển khai cho thấy:
1. Sửa 1 contract phải cập nhật tay nhiều tab Doc + Tab 8 + Sheet, dễ lệch pha với code và AI Agent.
2. Google Sheet chứa quá nhiều công thức dải dòng thủ công dẫn đến lỗi `#VALUE!` trên `Dashboard` khi đổi cấu trúc cột/trạng thái.
3. Chưa có GitHub Issues/Projects, `CODEOWNERS`, CI ngay từ ngày 1, và chưa cấu hình Firebase Emulator trong repo.

## Quyết định
1. **Android DI & Core:** Dùng **Hilt** (`GxDiModule` riêng từng gói) kết hợp `DataSourceMode` (`FAKE` / `EMULATOR` / `FIREBASE`).
2. **SSOT Quản lý công việc:** Chuyển 100% phân công, tracking task, review PR sang **GitHub Issues + GitHub Projects v2** với nhãn và trường tiếng Việt/song ngữ dễ hiểu.
3. **Google Sheet Tracking:** Tinh giản còn **5 tab** (Dashboard & Mốc, GitHub Sync tự động, Hợp đồng & Quyết định, QA & Thiết bị thật/SHA-1, Thông báo & Tuần) — không nhập task lặp lại bằng tay.
4. **SSOT Kỹ thuật & Contract:** Lưu toàn bộ quy ước, contract (`docs/contracts/*.md`), schema (`docs/schemas/*.md`), ADR (`docs/adr/`) ngay trong Git repo và duyệt qua PR; Google Doc chỉ giữ 1 file gọn cho Hub link, báo cáo giữa kỳ/cuối kỳ và kịch bản demo.
