# Design System — Glueck (`G5` · Diệp — FE & Design Lead)

> ✅ **Trạng thái:** Bộ Design System chính thức cho **Issue `#34`** đã được định nghĩa tại `core/designsystem/` và `core/ui/`, tuân thủ bộ quy tắc tại [DESIGN_TOKEN_RULES.md](./DESIGN_TOKEN_RULES.md).

---

## 1. Kiến Trúc Token (`com.glueck.app.core.designsystem`)

1. **Bảng màu (Primitive → Semantic — Light & Dark):**
   - **Primitive (`Color.kt`):** Bảng màu gốc Cyan/Teal (`Cyan50..Cyan950`), Gold/Amber, Green, Red, Blue và Neutral/Slate (`Neutral0..Neutral950`).
   - **Semantic (`Theme.kt`):**
     - Chuẩn Material 3 (`MaterialTheme.colorScheme`): `primary` (`#006B6D` Light / `#8BE2E3` Dark), `primaryContainer`, `surface`, `surfaceVariant` (`Mint Mist #F0FAFA` Light), `onSurface` (`Deep Slate #111827` Light), `error`, `outline`... đạt chuẩn tương phản **WCAG AA (≥ 4.5:1)**.
     - Mở rộng nghiệp vụ (`GlueckTheme.colors`): `success`, `warning`, `danger`, `info` (kèm cặp `on*`, `*Container`), màu nền chuyển tiếp dịu mắt (`backgroundGradientTop` → `backgroundGradientBottom`), và màu cho thanh điều hướng nổi (`navPillSurface`, `navGlowCenter`, `onNavGlow`, `cardBorder`).
2. **Typography & `EasyMode` (`Type.kt` + `res/font/`):**
   - Font chữ chính thức: **Plus Jakarta Sans** (`Regular`, `Medium`, `SemiBold`, `Bold` lưu cục bộ trong `res/font/`).
   - `GlueckTheme(easyMode = true)` tự động chuyển sang `GlueckEasyTypography` (cỡ chữ lớn `bodyLarge 20.sp`, `bodyMedium 18.sp`) và `EasyGlueckSpacing` (`minTouchTarget = 56.dp`, `cardPadding = 20.dp`).
3. **Shapes & Spacing (`Shape.kt`, `Spacing.kt`):**
   - `MaterialTheme.shapes`: `extraSmall` (`8.dp`), `small` (`14.dp` cho Button/Input), `medium` (`20.dp` cho Card), `large` (`24.dp` cho Sheet/Dialog), `extraLarge` (`28.dp` cho Floating Bottom Bar).
   - `GlueckTheme.spacing`: `xs (4.dp)`, `sm (8.dp)`, `md (12.dp)`, `lg (16.dp)`, `xl (20.dp)`, `xxl (24.dp)`, `minTouchTarget (48.dp / 56.dp)`.

---

## 2. Thành Phần Giao Diện Dùng Chung (`com.glueck.app.core.ui`)

- `GlueckGradientBackground`: Nền chuyển tiếp dọc dịu mắt (Mint Mist → White ở Light, Deep Teal → Dark Surface ở Dark).
- `GlueckBottomBar`: Thanh điều hướng nổi dạng pill (`extraLarge`), có nhãn chữ rõ ràng và hiệu ứng **Radial Glow (Cách A)** ở tab đang chọn (`Brush.radialGradient`, tương thích `minSdk = 24`).
- `GlueckButton`: Hỗ trợ 3 biến thể theo mục đích (`Primary`, `Secondary`, `Danger`), giữ nguyên độ đậm màu khi `loading = true` và gắn `stateDescription` cho TalkBack.
- `GlueckCard`: Thẻ nền đặc sạch, viền mảnh `1.dp` (`cardBorder`), bo góc `20.dp`, padding tự thích ứng `EasyMode`.
- `GlueckTextField`: Ô nhập liệu chuẩn hỗ trợ `errorMessage` và `supportingText`.
- `GlueckStatusBadge`: Nhãn trạng thái ngữ nghĩa (`Success`, `Warning`, `Danger`, `Info`, `Neutral`).
- `UiStateHost` & `DisclaimerBanner`: Đã đồng bộ sử dụng token mới (`GlueckCard`, `GlueckButton`, `GlueckTheme.spacing`).

---

## 3. Nguyên Tắc Bắt Buộc Cho Cả 5 Gói (`G1–G5`) Khi Code UI

- **Không hardcode mã màu hex (`Color(0xFF...)`), `dp`/`sp` lẻ, hay emoji làm icon** trong các màn hình thuộc `features/g1..g5/`.
- Luôn tham chiếu qua `MaterialTheme.colorScheme`, `GlueckTheme.colors`, `GlueckTheme.spacing`, `MaterialTheme.typography`, `MaterialTheme.shapes` và bộ component trong `core/ui/`.
- Mọi icon hành động đều phải có `contentDescription` lấy từ `strings.xml` (VI/EN).
- Nếu cần thêm màu ngữ nghĩa hoặc component dùng chung mới, trao đổi ngắn với **Diệp (`@bicdiep`)** để bổ sung vào `core/designsystem/` / `core/ui/` thay vì tự tạo riêng trong gói.
