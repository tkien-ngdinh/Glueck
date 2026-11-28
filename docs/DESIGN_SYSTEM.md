# Design System — Glueck (`G5` · Diệp — FE & Design Lead)

> ⚠️ **Trạng thái hiện tại:** Các mã màu và thông số chữ có sẵn trong skeleton (`Color.kt`, `Type.kt`, `Theme.kt`, `res/values/colors.xml`) **chỉ là giá trị giữ chỗ tạm thời (starter placeholder)** để project biên dịch được ngay từ Ngày 1 — **CHƯA phải bảng màu hay phong cách thiết kế chính thức**.
>
> 🎨 **Quyền quyết định thiết kế:** **Diệp (`@bicdiep` · FE & Design Lead)** toàn quyền nghiên cứu, đề xuất và định nghĩa trọn bộ **Design System chính thức** cho ứng dụng trong **Issue `#34` (Tuần 1)** trước khi cả nhóm dựng giao diện 25 màn hình ở đầu Tuần 2.

---

## 1. Các Hạng Mục Design System Cần FE Lead Định Nghĩa (Issue `#34`)

Khi hoàn thành `#34`, tài liệu này và gói `com.glueck.app.core.designsystem` sẽ là chuẩn duy nhất cho cả 5 gói (`G1–G5`), bao gồm:

1. **Định hướng thị giác & Bảng màu (Color Tokens — Light & Dark):**
   - Màu thương hiệu chính/phụ (`primary`, `secondary`, `tertiary` + các cặp `on*`, `*Container`).
   - Màu nền & bề mặt (`background`, `surface`, `surfaceVariant`, `outline`).
   - Màu ngữ nghĩa cho nghiệp vụ chăm sóc gia đình (`success`/đã uống thuốc, `warning`/sắp hết thuốc hoặc sắp tới lịch, `danger`/khẩn cấp `C12`/`C18`, `info`).
   - Đảm bảo độ tương phản đạt tối thiểu **WCAG AA (≥ 4.5:1)** cho văn bản đọc.
2. **Typography & Chế độ Chữ Lớn (`EasyMode`):**
   - Font chữ (System hoặc Google Fonts tiếng Việt đầy đủ dấu) và thang đo chuẩn (`GlueckTypography`).
   - Thang đo chữ lớn (`GlueckEasyTypography`) cho người cao tuổi khi bật `EasyMode` trong `GlueckTheme(easyMode = ...)`.
3. **Spacing, Corner Radius & Elevation Tokens:**
   - Quy chuẩn khoảng cách chuẩn (`4dp / 8dp / 12dp / 16dp / 24dp...`), độ bo góc thẻ/nút/dialog (`Shape`), đổ bóng/viền thẻ để 25 màn hình đồng nhất bố cục.
4. **Quy ước Component Dùng Chung & Khả năng Tiếp cận (Accessibility):**
   - Quy cách Card, Primary/Secondary Button, Input Field, Badge trạng thái, TopBar/BottomBar, `UiStateHost` (`Loading / Empty / Error / Content`) và `DisclaimerBanner` (miễn trừ y tế cho `S03, S04, S14, S15, S17, S21`).
   - **Vùng chạm tối thiểu:** `48.dp × 48.dp` ở chế độ chuẩn (khuyến nghị `≥ 56.dp` ở `EasyMode`).
   - **TalkBack & Đa ngôn ngữ:** Mọi icon hành động có `contentDescription` lấy từ `strings.xml` (VI/EN).

---

## 2. Nguyên Tắc Bắt Buộc Cho Cả 5 Gói (`G1–G5`) Khi Code UI

- **Không hardcode mã màu hex (`Color(0xFF...)`) hay kích thước chữ/padding lẻ** trực tiếp trong màn hình thuộc `features/g1..g5/`.
- Luôn tham chiếu qua `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `MaterialTheme.shapes` và bộ token do FE Lead xuất bản tại `core/designsystem/`.
- Nếu một màn hình cần thêm màu ngữ nghĩa hoặc component dùng chung mới, trao đổi ngắn với **Diệp (`@bicdiep`)** để bổ sung vào `core/designsystem/` / `core/ui/` thay vì tự tạo riêng trong gói.
