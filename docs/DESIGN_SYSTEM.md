# Design System — Glueck (`G5` · Diệp — FE & Design Lead)

> ✅ **Trạng thái:** Bộ Design System chính thức cho **Issue `#34`** đã được hoàn thiện tại `core/designsystem/` và `core/ui/`, tuân thủ bộ quy tắc tại [DESIGN_TOKEN_RULES.md](./DESIGN_TOKEN_RULES.md).

---

## 1. Kiến Trúc Token (`com.glueck.app.core.designsystem`)

1. **Bảng màu (Primitive → Semantic — Light & Dark, đạt WCAG AA ≥ 4.5:1):**
   - **Primitive (`Color.kt`):** Bảng màu gốc Cyan/Teal (`Cyan50..Cyan950`), Gold/Amber, Green, Red, Blue và Neutral/Slate (`Neutral0..Neutral950`).
   - **Semantic (`Theme.kt`):**
     - Chuẩn Material 3 (`MaterialTheme.colorScheme`): `primary` (`#006B6D` Light / `#8BE2E3` Dark), `secondary` (`#007678` Light — 5.51:1), `primaryContainer`, `surface`, `surfaceVariant`, `onSurface` (`#111827` Light), `error`, `outline`...
     - Mở rộng nghiệp vụ (`GlueckTheme.colors`): `success`, `warning`, `danger`, `info` (kèm cặp `on*`, `*Container`), màu nền chuyển tiếp (`backgroundGradientTop`/`Bottom`), và màu thanh điều hướng (`navPillSurface`, `navGlowCenter`, `onNavGlow`, `cardBorder`).
2. **Typography & `EasyMode` (`Type.kt` + `res/font/`):**
   - Font chính thức: **Plus Jakarta Sans** (`Regular`, `Medium`, `SemiBold`, `Bold` tại `res/font/plus_jakarta_sans_*.ttf`).
   - `EasyMode` được quản lý ở cấp app qua `EasyModeManager` và truyền trực tiếp vào `GlueckTheme(easyMode = ...)` trong `GlueckApp.kt` (có thể bật/tắt nhanh trong hộp thoại cài đặt trên TopBar).
3. **Shapes & Spacing (`Shape.kt`, `Spacing.kt`):**
   - `MaterialTheme.shapes`: `extraSmall` (`8.dp`), `small` (`14.dp` cho Button/Input), `medium` (`20.dp` cho Card), `large` (`24.dp` cho Sheet/Dialog), `extraLarge` (`28.dp` cho Floating Bottom Bar).
   - `GlueckTheme.spacing`: `xs (4.dp)`, `sm (8.dp)`, `md (12.dp)`, `lg (16.dp)`, `xl (20.dp)`, `xxl (24.dp)`, `screenPadding (16.dp)`, `minTouchTarget (48.dp / 56.dp ở EasyMode)`.

---

## 2. Quy Ước Style, Bố Cục & Phân Cấp Chữ Cho 5 Gói (`G1–G5`)

### A. Nền, Thẻ, Lề & Vị trí nút chính
* **Nền chuyển sắc (`GlueckGradientBackground`) vs Nền phẳng (`MaterialTheme.colorScheme.background`):**
  - Dùng `GlueckGradientBackground` cho các màn **Tổng quan / Trang chính / Lịch theo ngày** (như `S04`, `S13`, trang chủ từng gói).
  - Dùng **nền phẳng `background`** cho **Form nhập liệu dài** (`S07`), **Màn hình thông tin khẩn cấp** (`S12`), hoặc danh sách dày đặc để tối ưu độ tập trung và tương phản.
* **Card (`GlueckCard`) vs Danh sách phẳng:**
  - Dùng `GlueckCard` cho nhóm thông tin độc lập, thẻ nổi bật đầu màn hình (Hero Card), hoặc mục có nhiều trường thông tin + nút hành động.
  - Danh sách đơn giản (nhiều dòng đồng nhất) đặt chung trong 1 `GlueckCard` phân tách bằng `HorizontalDivider` thay vì bọc mỗi dòng 1 card riêng.
* **Lề chuẩn & Khoảng cách:** Lề ngoài màn hình `GlueckTheme.spacing.screenPadding` (`16.dp`), khoảng cách giữa các khối `spacing.md` (`12.dp`), trong thẻ `spacing.cardPadding` (`16.dp`, tự nâng lên `20.dp` ở `EasyMode`).
* **Vị trí nút chính:** Mỗi màn hình/khối chỉ có **1 nút hành động chính** (`GlueckButtonVariant.Primary` hoặc `Danger` cho thao tác khẩn cấp/xóa). Trong form hoặc dialog, nút chính đặt **bên phải** (hoặc full-width ở dưới cùng), nút phụ (`Secondary`) đặt bên trái.

**Ví dụ Compose mẫu (copy-paste áp dụng ngay):**
```kotlin
val spacing = GlueckTheme.spacing
Column(
    modifier = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .padding(spacing.screenPadding),
    verticalArrangement = Arrangement.spacedBy(spacing.md),
) {
    Text("Tiêu đề màn", style = MaterialTheme.typography.headlineSmall)
    GlueckCard {
        Text("Nội dung chính", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(spacing.sm))
        GlueckButton(text = "Xác nhận", onClick = { /* ... */ })
    }
}
```

### B. Bảng Phân Cấp Chữ (`MaterialTheme.typography`)
Giữ nguyên tên role dưới đây trên mọi màn hình để `GlueckTheme(easyMode = true)` tự động tăng cỡ chữ đồng bộ:

| Vai trò trên màn hình | Style `MaterialTheme.typography` | Normal | EasyMode |
| :--- | :--- | :--- | :--- |
| **Tiêu đề màn hình** | `headlineSmall` | `20.sp` Bold | `24.sp` Bold |
| **Tiêu đề nhóm / Card chính** | `titleLarge` / `titleMedium` | `18.sp` / `16.sp` SemiBold | `22.sp` / `20.sp` |
| **Nội dung chính** | `bodyLarge` | `16.sp` Regular | `20.sp` Regular |
| **Thông tin phụ / Ghi chú** | `bodyMedium` / `bodySmall` | `14.sp` / `12.sp` | `18.sp` / `16.sp` |
| **Nhãn nút / Badge** | `labelLarge` / `labelMedium` | `14.sp` / `12.sp` SemiBold | `17.sp` / `15.sp` SemiBold |

---

## 3. Quy Ước Asset & Icon Dùng Chung

* **Bộ icon chuẩn:** **Lucide Icons** (nét viền bo tròn `2px`, `24dp` viewport) ưu tiên cho icon điều hướng & hệ thống; có thể dùng `Icons.Rounded.*` của Material Icons Extended cho các icon thao tác chuẩn Android. Với điều hướng theo trạng thái chọn/chưa chọn (như `AppRoute` fallback hoặc tab), dùng cặp **Outlined (`Icons.Outlined.*`) khi chưa chọn** và **Filled (`Icons.Filled.*` / `*_filled`) khi đang chọn** để tăng UX phân biệt trạng thái hoạt động. **Cấm dùng emoji** làm icon trạng thái/nút bấm.
* **Nơi lưu trữ & đặt tên:** Toàn bộ vector tự thêm đặt tại `app/src/main/res/drawable/ic_<tên>.xml` (chỉ chữ thường và `_`).
* **Màu sắc:** Không hardcode màu trong XML (`tint` luôn lấy từ `LocalContentColor` hoặc `MaterialTheme.colorScheme.*` khi gọi `Icon(...)`).
* **Icon thống nhất cho các hành động lặp lại xuyên suốt app:**
  - **Điều hướng đáy:** `ic_nav_home` / `_filled`, `ic_nav_profiles` / `_filled`, `ic_nav_meds` / `_filled`, `ic_nav_tracking` / `_filled`, `ic_nav_care` / `_filled`.
  - **Ngôn ngữ / Cài đặt:** `ic_globe`.
  - **Xác nhận / Hoàn thành:** `ic_check` hoặc `Icons.Rounded.Check`.
  - **Quay lại / Đóng / Thêm / Cảnh báo:** `Icons.AutoMirrored.Rounded.ArrowBack`, `Icons.Rounded.Close`, `Icons.Rounded.Add`, `Icons.Rounded.Warning`.

---

## 4. Thành Phần Dùng Chung & 3 Màn Mẫu (`core/ui/`)

* **Components:** `GlueckGradientBackground`, `GlueckBottomBar`, `GlueckButton` (`Primary`/`Secondary`/`Danger`, đủ trạng thái `loading`/`enabled`), `GlueckCard`, `GlueckTextField`, `GlueckStatusBadge`, `UiStateHost`, `DisclaimerBanner`.
* **3 Màn Compose Mẫu (`DesignSystemShowcase.kt`):**
  1. `ShowcaseS04MedicationSchedule` (**S04 – Lịch uống thuốc**): Mẫu danh sách + Hero Card nhắc liều kế tiếp + `DisclaimerBanner`.
  2. `ShowcaseS07HealthLogForm` (**S07 – Ghi chỉ số sức khỏe**): Mẫu form nền phẳng + `GlueckTextField` có hướng dẫn & báo lỗi.
  3. `ShowcaseS12EmergencyCard` (**S12 – Thẻ khẩn cấp**): Mẫu ưu tiên thông tin khẩn cấp + CTA `Danger`.
  *(Mở Android Studio Split/Design view tại `DesignSystemShowcase.kt` để xem trực tiếp Preview Light/Dark × Normal/EasyMode.)*

### Quy Ước Motion & Effect Dùng Chung (`GlueckEffects.kt`)

Mọi hiệu ứng đều dùng chung `GlueckMotionTokens` (`QuickMs = 140ms`, `StandardMs = 220ms`, `GentleMs = 300ms`) và **bắt buộc tôn trọng `rememberPrefersReducedMotion()`** (tự tắt animation khi người dùng tắt hoạt ảnh trong Cài đặt Android):

| Effect / Transition | Mục đích & Khi nào ĐƯỢC dùng | Khi nào KHÔNG được dùng |
| :--- | :--- | :--- |
| `Modifier.glueckPressScale` (`1f → 0.97f`) | Tự động gắn trong `GlueckButton` và `GlueckCard(onClick != null)` để tạo phản hồi bấm nhẹ, chắc tay. | Không gắn lên item trong danh sách cuộn dài dễ chạm nhầm hoặc phần tử tĩnh. |
| `Modifier.glueckRadialGlow` | **Chỉ dùng** cho tab đang chọn ở `GlueckBottomBar`. | Không gắn lên icon TopBar, icon trong danh sách hay nhiều nút cùng lúc (gây loãng điểm nhấn). |
| `glueckScreenEnter/ExitTransition` | Chuyển trang trong `AppNavHost` và chuyển trạng thái `UiStateHost` (`fade + trượt dọc nhẹ 4%`). | Không dùng trượt ngang mạnh hoặc hiệu ứng xoay/nảy lò xo gây chóng mặt. |
| `Modifier.glueckUrgentPulse` (`1600ms` chậm) | **Chỉ dùng** cho huy hiệu hoặc nút khẩn cấp (`C12`, `C18`). | Cấm dùng cho thông báo thường, nút CTA bình thường hoặc quảng cáo/trang trí. |

---

## 5. Checklist Review UI Chung Cho Các PR Dựng Màn Hình

- [ ] Đính kèm ảnh hoặc Compose Preview, ghi rõ màn mẫu gần nhất (`S04` / `S07` / `S12`) để reviewer đối chiếu.
- [ ] Bố cục theo quy ước về lề (`16.dp`), khoảng cách (`GlueckTheme.spacing`), nhóm nội dung và vị trí hành động chính.
- [ ] Tiêu đề, nội dung, chữ phụ và nhãn nút dùng đúng vai trò typography. Màu, icon và các component lặp lại lấy từ theme hoặc `core/ui/`.
- [ ] Có một hành động chính rõ ràng. Dùng đúng biến thể cho hành động phụ (`Secondary`) và thao tác nguy hiểm (`Danger`), kể cả trong dialog xác nhận.
- [ ] Có đủ trạng thái tải, rỗng và lỗi (`UiStateHost`), kèm cách thử lại hoặc khắc phục phù hợp.
- [ ] Kiểm tra Light/Dark và Normal/EasyMode, gồm tương phản chữ (≥ 4.5:1), chữ dài VI/EN, vùng chạm (≥ 48dp / 56dp) và nhãn TalkBack (`contentDescription` từ `strings.xml`) cho icon hành động.
