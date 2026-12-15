# Design System — Glueck (`G5` · Diệp — FE & Design Lead)

> ✅ **Trạng thái:** Bộ Design System chính thức cho **Issue `#34`** đã được hoàn thiện tại `core/designsystem/` và `core/ui/`, tuân thủ bộ quy tắc tại [DESIGN_TOKEN_RULES.md](./DESIGN_TOKEN_RULES.md).

---

## 1. Kiến Trúc Token (`com.glueck.app.core.designsystem`)

1. **Bảng màu (Primitive → Semantic — Light & Dark, đạt WCAG AA ≥ 4.5:1):**
   - **Primitive (`Color.kt`):** Bảng màu gốc Cyan/Teal (`Teal50`, `Teal300`, `Cyan50..Cyan950`), Gold/Amber, Green/Emerald (`Emerald50..Emerald700`), Red (`Red100..Red900`), Blue và Neutral/Slate/Zinc/Charcoal (`Neutral0..Neutral950`, `Zinc50..Zinc500`, `Slate200..Slate900`, `Charcoal700..Charcoal950`).
   - **Semantic (`Theme.kt`):**
     - Chuẩn Material 3 (`MaterialTheme.colorScheme`): `primary` (`#006B6D` Light / `#49C8C3` Dark), `secondary` (`#007678` Light), `primaryContainer` (`Teal50` Light / `Cyan900` Dark), `background` (`Zinc100` Light / `Charcoal950` Dark), `surface` (`Neutral0` Light / `Charcoal900` Dark), `surfaceVariant` (`Zinc50` Light / `Charcoal850` Dark), `onSurface` (`Slate900` Light / `Zinc150` Dark), `error`, `outline`...
     - Mở rộng nghiệp vụ (`GlueckTheme.colors`): `success`, `warning`, `danger`, `info` (kèm cặp `on*`, `*Container`), màu nền chuyển tiếp (`backgroundGradientTop`/`Bottom`), thanh điều hướng (`navPillSurface`, `navPillBorder`, `navGlowCenter`, `onNavGlow`, `navIconUnselected`), bề mặt/viền/chữ (`cardBorder`, `borderStrong`, `raisedSurface`, `textSecondary`, `textMuted`), CTA đảo (`inverseCta`/`onInverseCta`), nhãn mềm (`brandSoft`/`onBrandSoft`), chấm thông báo (`dotIndicator`), và Hero gradient (`heroGradientStart`/`Mid`/`End`, `onHeroGradient`, `progressPrimary`, `progressSecondary`).
2. **Typography & `EasyMode` (`Type.kt` + `res/font/`):**
   - Font chính thức: **Google Sans Flex** (`Regular`, `Medium`, `SemiBold`, `Bold` tại `res/font/google_sans_flex_*.ttf`, giấy phép OFL-1.1) cho toàn bộ UI và **Fredoka SemiBold** (`res/font/fredoka_semibold.ttf`, OFL-1.1) cho wordmark `Glueck`. `PlusJakartaSansFontFamily` (`res/font/plus_jakarta_sans_*.ttf`) chỉ giữ lại làm fallback tương thích ngược.
   - `GlueckTypography` + `GlueckTextStyles` dùng `PlatformTextStyle(includeFontPadding = false)` và line-box `100%` khớp từng layer Figma; `EasyMode` được quản lý qua `EasyModeManager` và truyền vào `GlueckTheme(easyMode = ...)` trong `GlueckApp.kt` (tự động scale cỡ chữ & line-height qua `GlueckEasyTypography` và `scaledForEasyMode()`).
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

* **Bộ icon chuẩn:** **Lucide Icons** (nét viền bo tròn `1.8–2px`, `24dp` viewport) ưu tiên cho icon điều hướng & hệ thống; có thể dùng `Icons.Rounded.*` của Material Icons Extended cho các icon thao tác chuẩn Android khi cần. Với **thanh điều hướng đáy (`GlueckBottomBar`)**, dùng thống nhất bộ **outline** (`ic_nav_home`, `ic_nav_profiles`, `ic_nav_meds` cỡ `32.dp`, `ic_nav_tracking`, `ic_nav_care` cỡ `24.dp`) ở cả trạng thái chọn và chưa chọn (khớp `2062:2391–2410`; giữ `*_filled` chỉ làm thuộc tính fallback tương thích ngược ở `AppRoute`). Riêng artwork đa sắc không nhận tint đặt trực tiếp (ví dụ `ic_calendar_clock_art.xml` ở ô `Lịch khám`). **Cấm dùng emoji** làm icon trạng thái/nút bấm.
* **Nơi lưu trữ & đặt tên:** Toàn bộ vector tự thêm đặt tại `app/src/main/res/drawable/ic_<tên>.xml` (chỉ chữ thường và `_`).
* **Màu sắc:** Icon đơn sắc không hardcode màu trong XML khác ngoài nét vẽ `#FFFFFFFF` (`tint` luôn lấy từ `LocalContentColor` hoặc `GlueckTheme.colors` / `MaterialTheme.colorScheme.*` khi gọi `Icon(...)`). Artwork nhiều tông màu (như `ic_calendar_clock_art.xml`) hiển thị bằng `Image(...)` không truyền `tint`.
* **Icon thống nhất cho các hành động lặp lại xuyên suốt app:**
  - **Điều hướng đáy (outline):** `ic_nav_home`, `ic_nav_profiles`, `ic_nav_meds` (`32.dp`), `ic_nav_tracking`, `ic_nav_care`.
  - **Hành động & Thẻ dùng chung:** `ic_bell`, `ic_chat`, `ic_search`, `ic_sparkle`, `ic_chevron_left`, `ic_chevron_right`, `ic_arrow_right`, `ic_arrow_up_right`, `ic_calendar`, `ic_calendar_clock_art`, `ic_camera`, `ic_briefcase`, `ic_heart_outline`, `ic_vault_box`, `ic_sliders_horizontal`, `ic_shield_outline`, `ic_shield_check`, `ic_lock`, `ic_help_circle`, `ic_logout`.
  - **Ngôn ngữ / Cài đặt:** `ic_globe`, `ic_sliders_horizontal`.
  - **Xác nhận / Hoàn thành:** `ic_check` hoặc `Icons.Rounded.Check`.
  - **Quay lại / Đóng / Thêm / Cảnh báo:** `ic_chevron_left`, `Icons.AutoMirrored.Rounded.ArrowBack`, `Icons.Rounded.Close`, `Icons.Rounded.Add`, `Icons.Rounded.Warning`.

---

## 4. Thành Phần Dùng Chung & Màn Mẫu (`core/ui/`)

* **Components & Helpers:** `GlueckGradientBackground`, `GlueckBottomBar`, `GlueckButton` (`Primary`/`Secondary`/`Danger`/`Inverse`, đủ trạng thái `loading`/`enabled`, hỗ trợ `shape`), `GlueckSegmentedTabs`, `GlueckCard`, `GlueckTextField`, `GlueckLabeledInputBox`, `GlueckCircleIconButton`, `GlueckTealIconBox`, `Modifier.glueckHeroMesh()`, `Modifier.glueckAskMesh()`, `GlueckStatusBadge`, `UiStateHost`, `DisclaimerBanner`.
* **Màn Compose Mẫu (`DesignSystemShowcase.kt`, viewport `412dp × 915dp`):**
  1. `ShowcaseS13FamilyHome` (**S13 – Trang chủ & hàng đợi gia đình**): Top bar thương hiệu + chuông/chat/avatar, thanh tìm kiếm + nút `Hỏi` (`ic_sparkle`), Hero gradient card đếm ngược, cụm `Chăm sóc`, timeline `Hôm nay`, hồ sơ gia đình.
  2. `ShowcaseS04MedicationSchedule` (**S04 – Lịch uống thuốc**): `GlueckSegmentedTabs` (`Hôm nay / Đã qua / Sắp tới`), thẻ `Tổng quan` + tiến độ tuần, danh sách `Lượt tiếp theo` và `Đã qua` + `DisclaimerBanner`.
  3. `ShowcaseS07HealthLogForm` (**S07 – Ghi chỉ số sức khỏe**): Form nền phẳng, hồ sơ đính huy hiệu `ic_camera`, `GlueckTextField`, `GlueckSegmentedTabs` (`Sáng / Trưa / Tối`) và CTA pill `GlueckButtonVariant.Inverse`.
  4. `ShowcaseS01HealthProfileSample` (**S01 – Hồ sơ sức khỏe**, mẫu chuyển đổi Loopra → Glueck): Hero banner + avatar nổi + `GlueckSegmentedTabs` + danh sách điều hướng tài khoản.
  5. `ShowcaseS12EmergencyCard` (**S12 – Thẻ khẩn cấp**): Mẫu ưu tiên thông tin khẩn cấp + CTA `Danger`.
  *(Mở Android Studio Split/Design view tại `DesignSystemShowcase.kt` để xem trực tiếp Preview Light/Dark × Normal/EasyMode.)*

### Quy Ước Motion & Effect Dùng Chung (`GlueckEffects.kt`)

Mọi hiệu ứng đều dùng chung `GlueckMotionTokens` (`QuickMs = 140ms`, `StandardMs = 220ms`, `GentleMs = 300ms`) và **bắt buộc tôn trọng `rememberPrefersReducedMotion()`** (tự tắt animation khi người dùng tắt hoạt ảnh trong Cài đặt Android):

| Effect / Transition | Mục đích & Khi nào ĐƯỢC dùng | Khi nào KHÔNG được dùng |
| :--- | :--- | :--- |
| `Modifier.glueckPressScale` (`1f → 0.97f`) | Tự động gắn trong `GlueckButton` và `GlueckCard(onClick != null)` để tạo phản hồi bấm nhẹ, chắc tay. | Không gắn lên item trong danh sách cuộn dài dễ chạm nhầm hoặc phần tử tĩnh. |
| `Modifier.glueckRadialGlow` | Giữ sẵn helper hiệu ứng tỏa tròn nhẹ (`minSdk 24`) cho điểm nhấn đặc biệt nếu màn nghiệp vụ cần. | **Không dùng** trên `GlueckBottomBar` (Light dùng liquid glass pill, Dark dùng pill gradient xám Figma không phát quầng cyan) hay gắn lên nhiều nút cùng lúc. |
| `glueckScreenEnter/ExitTransition` | Chuyển trang trong `AppNavHost` và chuyển trạng thái `UiStateHost` (`fade + trượt dọc nhẹ 4%`). | Không dùng trượt ngang mạnh hoặc hiệu ứng xoay/nảy lò xo gây chóng mặt. |
| `Modifier.glueckUrgentPulse` (`1600ms` chậm) | **Chỉ dùng** cho huy hiệu hoặc nút khẩn cấp (`C12`, `C18`). | Cấm dùng cho thông báo thường, nút CTA bình thường hoặc quảng cáo/trang trí. |

---

## 5. Checklist Review UI Chung Cho Các PR Dựng Màn Hình

- [ ] Đính kèm ảnh hoặc Compose Preview, ghi rõ màn mẫu gần nhất (`S13` / `S04` / `S07` / `S01` / `S12`) và đối chiếu trực tiếp với ảnh Figma tại `docs/assets/figma/` ([README.md](./assets/figma/README.md)).
- [ ] Bố cục theo quy ước về lề (`16.dp`), khoảng cách (`GlueckTheme.spacing`), nhóm nội dung và vị trí hành động chính.
- [ ] Tiêu đề, nội dung, chữ phụ và nhãn nút dùng đúng vai trò typography. Màu, icon và các component lặp lại lấy từ theme hoặc `core/ui/`.
- [ ] Có một hành động chính rõ ràng. Dùng đúng biến thể cho hành động phụ (`Secondary`) và thao tác nguy hiểm (`Danger`), kể cả trong dialog xác nhận.
- [ ] Có đủ trạng thái tải, rỗng và lỗi (`UiStateHost`), kèm cách thử lại hoặc khắc phục phù hợp.
- [ ] Kiểm tra Light/Dark và Normal/EasyMode, gồm tương phản chữ (≥ 4.5:1), chữ dài VI/EN, vùng chạm (≥ 48dp / 56dp) và nhãn TalkBack (`contentDescription` từ `strings.xml`) cho icon hành động.

---

## 6. Bắt Đầu Triển Khai UI & Bảng Tra Bàn Giao G1–G5 (Issue `#69`)

### Điểm vào duy nhất cho cả nhóm
- **Figma chuẩn triển khai:** [Glueck Android · Bản triển khai](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-2) (`node-id=28-106`, gồm 25 màn nghiệp vụ + 14 màn chung, mỗi cặp Sáng bên trái / Tối bên phải).
- **Ảnh tham chiếu offline đầy đủ trong repo (`docs/assets/figma/`):** Xem danh mục tại [docs/assets/figma/README.md](./assets/figma/README.md) — đã có sẵn ảnh cho toàn bộ 25 màn (`S01_light/dark.png`..`S19_light/dark.png`, `S13_light/dark.png`, `G2_board.png`, `G3_board.png`, `G4_board.png`, `G5_board.png`) và 14 màn chung (`APP_board.png`, `APP-SPLASH_light.png`). **Mọi gói khi triển khai UI phải đối chiếu trực tiếp với các ảnh này.**
- **Figma tham khảo khi bổ sung màn:** [Loopra Android · Tham khảo](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=6-4).
- **Kho icon & asset Figma:** [Icons & art](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=28-13) (hệ `24×24 · 1.8 stroke` tại `Icon main components` `33:84` + các icon bổ sung theo frame Glueck).
- **Nguồn code dùng chung:** `core/designsystem/` (`GlueckTheme`, `Color.kt`, `Theme.kt`, `Type.kt`, `Shape.kt`, `Spacing.kt`) và `core/ui/` (`DesignSystemShowcase.kt`, `GlueckButton.kt`, `GlueckCard.kt`, `GlueckTextField.kt`, `GlueckStatusBadge.kt`, `GlueckBottomBar.kt`, `GlueckSegmentedTabs.kt`, `GlueckGradientBackground.kt`, `UiStateHost.kt`, `DisclaimerBanner.kt`).

### Bảng vai trò → Asset / Component → Nguồn Figma → Vị trí Compose

| Vai trò UI | Asset / Component trong repo | Nguồn Figma (`2Vbh4lukNRRKH7iwZkuGGT`) | Vị trí sử dụng trong Compose |
| :--- | :--- | :--- | :--- |
| **Thanh điều hướng đáy (5 tab)** | `GlueckBottomBar` + outline `ic_nav_home`, `ic_nav_profiles`, `ic_nav_meds` (`32.dp`), `ic_nav_tracking`, `ic_nav_care` | `Icons & art` (`11:18`, `11:30`, `11:21`, `11:38`) + `2062:2391–2410` | `GlueckBottomBar.kt`, `AppRoute.kt` |
| **Thông báo / Trò chuyện / Tìm kiếm / Cài đặt** | `ic_bell`, `ic_chat`, `ic_search`, `ic_sliders_horizontal` | `Icons & art` (`11:34`, `11:8`) + `S13` (`2062:1615`), `S01` (`2062:445`) | `DesignSystemShowcase.kt` (`ShowcaseS13FamilyHome`, `ShowcaseS04MedicationSchedule`, `ShowcaseS01HealthProfileSample`) |
| **Trợ lý AI / Gợi ý** | `ic_sparkle` | `Icons & art` (`11:12`) + `S13` (`2062:1615`) | `DesignSystemShowcase.kt` (`ShowcaseS13FamilyHome`) |
| **Quay lại / Điều hướng tiếp / Mở rộng** | `ic_chevron_left`, `ic_chevron_right`, `ic_arrow_right`, `ic_arrow_up_right` | `Icons & art` (`11:2`, `11:5`) + `S01`/`S07`/`S12`/`S13` | `DesignSystemShowcase.kt` (`ShowcaseS07HealthLogForm`, `ShowcaseS13FamilyHome`, `ShowcaseS01HealthProfileSample`, `ShowcaseS12EmergencyCard`) |
| **Hồ sơ / Lịch / Camera / Hoàn thành / Bảo mật / Ngôn ngữ** | `ic_briefcase`, `ic_vault_box`, `ic_shield_outline`, `ic_shield_check`, `ic_calendar_clock_art`, `ic_camera`, `ic_check`, `ic_globe`, `ic_heart_outline` | `Icons & art` (`11:15`, `11:38`) + `S01` (`2062:538`), `S07`, `S12`, `S13` (`2062:2236`) | `DesignSystemShowcase.kt` (`ShowcaseS01HealthProfileSample`, `ShowcaseS07HealthLogForm`, `ShowcaseS12EmergencyCard`, `ShowcaseS13FamilyHome`) |
| **Thao tác chuẩn hệ thống (Thêm, Đóng, Gọi, Cảnh báo, Mic, Gửi)** | `Icons.Rounded.*` / `Icons.AutoMirrored.Rounded.*` | `Icons & art` (`11:41`, `11:49`, `11:52`, `11:56`) | `GlueckTextField.kt`, `ShowcaseS12EmergencyCard`, màn `G1–G5` |
| **Tab phân đoạn (Pill Tabs)** | `GlueckSegmentedTabs` | `S04` (`2062:645`), `S07` (`2062:1215`), `S01` (`2062:215`) | `GlueckSegmentedTabs.kt` |
| **Nút hành động (CTA)** | `GlueckButton` (`Primary` / `Secondary` / `Danger` / `Inverse`) | `Components` (`0:1`) + `S07` (`2062:1215`) | `GlueckButton.kt` |

### Bảng tra 25 màn nghiệp vụ (`S01–S25`) cho 5 gói (`G1–G5`)

| Mã màn | Gói | Frame Figma Sáng / Tối (`node-id`) | Mẫu Compose tham chiếu gần nhất |
| :--- | :--- | :--- | :--- |
| **S01 · Hồ sơ sức khỏe** | `G1` | `2062:215` / `2062:428` | `ShowcaseS01HealthProfileSample` |
| **S11 · Cuộc gọi chăm sóc** | `G1` | `2062:5607` / `2062:5737` | `ShowcaseS13FamilyHome` + `GlueckButton` |
| **S16 · Không gian riêng tư** | `G1` | `2062:6451` / `2062:6549` | `ShowcaseS01HealthProfileSample` + `GlueckCard` |
| **S18 · Yêu cầu trợ giúp** | `G1` | `2062:6839` / `2062:6938` | `ShowcaseS12EmergencyCard` + `GlueckButton(Danger)` |
| **S19 · Bộ hồ sơ ngoại tuyến** | `G1` | `2062:7041` / `2062:7114` | `ShowcaseS04MedicationSchedule` + `GlueckCard` |
| **S03 · Nhập thuốc và tra DAV** | `G2` | `2062:3219` / `2062:3437` | `ShowcaseS07HealthLogForm` + `GlueckTextField` |
| **S04 · Lịch uống thuốc** | `G2` | `2062:645` / `2062:928` | `ShowcaseS04MedicationSchedule` |
| **S05 · Kho thuốc gia đình** | `G2` | `2062:3659` / `2062:3914` | `ShowcaseS04MedicationSchedule` + `GlueckStatusBadge` |
| **S17 · Đối chiếu đơn tái khám** | `G2` | `2062:6651` / `2062:6745` | `ShowcaseS04MedicationSchedule` + `GlueckCard` |
| **S21 · Sổ tiêm chủng** | `G2` | `2062:7581` / `2062:7865` | `ShowcaseS04MedicationSchedule` |
| **S06 · Hành trình khám và PDF** | `G3` | `2062:4343` / `2062:4519` | `ShowcaseS04MedicationSchedule` |
| **S07 · Nhật ký sức khỏe** | `G3` | `2062:1215` / `2062:1300` | `ShowcaseS07HealthLogForm` |
| **S08 · Theo dõi tăng trưởng** | `G3` | `2062:4695` / `2062:4890` | `ShowcaseS04MedicationSchedule` + `ShowcaseS07HealthLogForm` |
| **S20 · Mục tiêu sinh hoạt** | `G3` | `2062:7191` / `2062:7386` | `ShowcaseS04MedicationSchedule` |
| **S25 · Trò chuyện gia đình** | `G3` | `2062:2413` / `2062:2598` | `ShowcaseS13FamilyHome` + `GlueckTextField` |
| **S02 · Chia sẻ hồ sơ** | `G4` | `2062:2959` / `2062:3087` | `ShowcaseS01HealthProfileSample` + `GlueckButton` |
| **S09 · Kế hoạch chăm sóc & bàn giao** | `G4` | `2062:5085` / `2062:5214` | `ShowcaseS13FamilyHome` + `GlueckCard` |
| **S10 · Phân ca hỗ trợ** | `G4` | `2062:5347` / `2062:5475` | `ShowcaseS04MedicationSchedule` |
| **S22 · Mượn thiết bị bằng QR** | `G4` | `2062:8151` / `2062:8459` | `ShowcaseS13FamilyHome` + `GlueckCard` |
| **S23 · Chuyển giao ca hỗ trợ** | `G4` | `2062:8771` / `2062:8902` | `ShowcaseS13FamilyHome` + `GlueckStatusBadge` |
| **S12 · Thẻ thông tin khẩn cấp** | `G5` | `2062:1389` / `2062:1500` | `ShowcaseS12EmergencyCard` |
| **S13 · Trang chủ & hàng đợi gia đình** | `G5` | `2062:1615` / `2062:2012` | `ShowcaseS13FamilyHome` |
| **S14 · Trợ lý chăm sóc** | `G5` | `2062:5867` / `2062:6018` | `ShowcaseS13FamilyHome` + `DisclaimerBanner` |
| **S15 · Bài đọc có nguồn** | `G5` | `2062:6173` / `2062:6312` | `ShowcaseS01HealthProfileSample` + `GlueckCard` |
| **S24 · Chia sẻ vị trí** | `G5` | `2062:9037` / `2062:9214` | `ShowcaseS13FamilyHome` + `GlueckSegmentedTabs` |

### Bảng tra 14 màn chung (`APP-*`, Section `2061:13`)

| Mã màn | Vai trò | Frame Figma Sáng / Tối (`node-id`) | Thành phần Compose chính |
| :--- | :--- | :--- | :--- |
| `APP-SPLASH` | Khởi động | `2074:6` / `2074:77` | `GlueckGradientBackground` + Brand mark |
| `APP-INTRO-01` | Giới thiệu hồ sơ gia đình | `2074:148` / `2074:264` | `GlueckTheme` + `GlueckButton` |
| `APP-INTRO-02` | Giới thiệu phối hợp chăm sóc | `2074:380` / `2074:486` | `GlueckTheme` + `GlueckButton` |
| `APP-INTRO-03` | Giới thiệu nhắc lịch | `2074:596` / `2074:676` | `GlueckTheme` + `GlueckButton` |
| `APP-LOGIN` | Đăng nhập | `2062:2783` / `2062:2871` | `GlueckTextField` + `GlueckButton(Primary)` |
| `APP-SIGNUP` | Tạo tài khoản | `2074:760` / `2074:861` | `GlueckTextField` + `GlueckButton(Primary)` |
| `APP-FORGOT` | Quên mật khẩu | `2074:966` / `2074:1020` | `GlueckTextField` + `GlueckButton(Primary)` |
| `APP-RESET-SENT` | Đã gửi liên kết đặt lại | `2074:1078` / `2074:1158` | `GlueckCard` + `GlueckButton(Primary)` |
| `APP-VERIFY-EMAIL` | Xác minh email | `2074:1242` / `2074:1321` | `GlueckCard` + `GlueckButton` |
| `APP-PROFILE` | Thiết lập hồ sơ đầu tiên | `2074:1404` / `2074:1558` | `ShowcaseS07HealthLogForm` (`GlueckTextField`) |
| `APP-PERMISSIONS` | Quyền và thông báo | `2074:1716` / `2074:1834` | `GlueckCard` + `GlueckButton` |
| `APP-SETTINGS` | Cài đặt | `2062:9391` / `2062:9550` | `ShowcaseS01HealthProfileSample` + `GlueckCard` |
| `APP-TERMS` | Điều khoản sử dụng | `2074:1956` / `2074:2035` | `GlueckCard` + `GlueckButton` |
| `APP-PRIVACY` | Quyền riêng tư | `2074:2118` / `2074:2197` | `GlueckCard` + `GlueckButton` |

### Mẫu chuyển đổi Loopra → Glueck (Chuỗi đầy đủ & Trạng thái phụ)
- **Chuỗi nguồn → đích đầy đủ (`S01 · Hồ sơ sức khỏe`):**
  - **Frame Loopra nguồn:** [53 Account · Android (Sáng)](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-100548) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-110804).
  - **Frame Glueck đã chỉnh:** `S01 · Hồ sơ sức khỏe` (`2062:215` Sáng / `2062:428` Tối) trong `28:106` (`S01_light.png` / `S01_dark.png`).
  - **Compose tương ứng:** `ShowcaseS01HealthProfileSample` (giữ bố cục Loopra 53 Account, chuyển sang dữ liệu chăm sóc gia đình tiếng Việt, hero mesh `2062:452..466`, avatar 100dp và 2 nhóm danh mục `Hồ sơ` / `Tùy chọn`).
- **Trạng thái phụ thiếu ảnh đại diện trên `S07` (Compose fallback state):**
  - `ShowcaseS07MissingAvatarSample` mô phỏng trạng thái người dùng chưa tải ảnh đại diện (`GlueckAvatar(initials = "MA", avatarRes = null)`) — đây là **sai khác trạng thái có chủ đích** trong Compose. Hiện cặp frame Figma riêng cho `S07_empty` Sáng/Tối chưa có PNG tách riêng trong repo (cần xuất từ Figma Editor do Figma MCP chế độ View bị giới hạn tạo node mới).
- **Quyết định thiết kế thanh điều hướng `GlueckBottomBar` theo Light vs Dark:**
  - **Light Mode (Quyết định thiết kế mới áp dụng cho app shell & toàn bộ G1–G5):** Sử dụng bề mặt **Liquid Glass** trong mờ (`navPillSurface = Teal50`, gradient kính mờ 3 điểm dừng `#D6FFFFFF → #BAEAF8F5 → #C2D7F4F2` kết hợp ánh cyan `#49C8C3`/`#8BE2E3` và viền sáng mảnh ở cạnh trên) để nội dung cuộn bên dưới còn thoáng thấy nhẹ qua thanh đáy; pill chọn `100×56dp` dùng lớp kính nhấn sáng (`#F2FFFFFF → #B8C5EFEF`) và icon tint `Cyan700` (`#006B6D`), tab chưa chọn dùng `Slate700` (`#344054`).
  - **Dark Mode (Bám 100% Figma `2062:2387..2410`):** Giữ nền kim loại tối `#191B21 → #121418 → #0C0D10`, viền ngang cyan `#54CBC6 → #213233 → #46BCB7`, pill chọn `100×56dp` gradient dọc `#3E4046 → #1D1F24` viền highlight trắng, toàn bộ 5 tab dùng icon outline sáng (`ic_nav_meds` cỡ `32.dp`, các tab còn lại `24.dp`, không dùng quầng glow cyan).
- **Quy ước card không viền vs có viền theo layer Figma:**
  - `GlueckCard(border = null)` dùng cho các khối chỉ có fill trong Figma (S13 search, thẻ Gia đình/Thuốc, 3 tile nhanh, timeline, hồ sơ gia đình, banner cuối; S04 Tổng quan/Lượt tiếp theo/Đã qua; S01 Thống kê/Hồ sơ/Tùy chọn/Đăng xuất; S07 nút `Lịch sử`; S12 card Liên hệ & Chia sẻ).
  - Giữ viền `1.dp` cho các thành phần được Figma chỉ định stroke: Hero ring (`2062:2097`, `2062:465`), nút `Hỏi` (`2062:2085`), 4 ô nhập + pill `HA` + camera badge S07 (`2062:1332`, `1346..1373`), thẻ khẩn cấp ICE (`2062:1519` viền hồng/đỏ), pill lọc & nút `Chi tiết`/`Xem cả lịch` & badge liều S04 (`2062:982`, `1025`, `1180`, `1066`, `1087`), badge timeline S13 (`2062:2271`), và tab đang chọn (`S01`).
- **Typography & Font thật:** Đã tích hợp font thật từ Figma vào `app/src/main/res/font/`: **Fredoka SemiBold** (`fredoka_semibold.ttf` → `GlueckWordmarkStyle` 24sp) cho wordmark `Glueck`, và **Google Sans Flex** 400/500/600/700 (`google_sans_flex_*.ttf` → `GlueckTypography`, `GlueckEasyTypography`, `GlueckTextStyles`: `displayLarge` 42sp, `displayMedium` 34sp, `displaySmall` 32sp, `headlineLarge` 30sp, `headlineMedium` 22sp, `headlineSmall` 24sp, `titleLarge` 18sp, cùng các biến thể `15sp`/`13sp`/`12sp`/`11sp` khớp line-box `100%`). `PlusJakartaSansFontFamily` chỉ giữ làm fallback tương thích ngược.

### Manifest bàn giao theo Frame & Asset/Variant (`Glueck-Android-Ban-trien-khai.fig` · `2026-12-11T22:29:54.073Z`)

| Mã màn | Theme | Node ID | PNG tham chiếu (1×) | Kích thước | Composable / Preview | Dữ liệu mẫu tiếng Việt |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `S13` | Sáng / Tối | `2062:1615` / `2062:2012` | `S13_light.png` / `S13_dark.png` | `412 × 1551` | `ShowcaseS13FamilyHome` | `Glueck`, `12 phút`, `Gia đình`, `Thuốc`, `Bàn giao`, `Nhật ký`, `Lịch khám` |
| `S04` | Sáng / Tối | `2062:645` / `2062:928` | `S04_light.png` / `S04_dark.png` | `412 × 1481` | `ShowcaseS04MedicationSchedule` | `Lịch uống thuốc`, `14` (`↑ 8%`), `3` (`↓ 5%`), `Thuốc A / B / C`, `Đã qua` (`08:00`, `12:00`, `20:00`) |
| `S07` | Sáng / Tối | `2062:1215` / `2062:1300` | `S07_light.png` / `S07_dark.png` | `412 × 915` | `ShowcaseS07HealthLogForm` | `Ghi chỉ số`, `Nguyễn Minh Anh`, `Huyết áp`, `HA 120 mmHg`, `80 mmHg`, `18/12`, `Sáng / Trưa / Tối`, `Lưu chỉ số` |
| `S07_empty` *(thiếu avatar)* | Sáng / Tối | *Chờ nhân bản 2 node S07_empty trong Figma Editor* | *Chờ xuất `S07_empty_light.png` / `S07_empty_dark.png`* | `412 × 915` | `ShowcaseS07MissingAvatarSample` | Chữ viết tắt `"MA"` (`GlueckAvatar(avatarRes = null)`) + huy hiệu camera |
| `S01` | Sáng / Tối | Loopra `51:100548`/`51:110804` → `2062:215`/`2062:428` | `S01_light.png` / `S01_dark.png` | `412 × 1431` | `ShowcaseS01HealthProfileSample` | `Nguyễn Minh Anh`, `Tổng quan / Hồ sơ / Tài liệu`, `12`, `10/12`, nhóm `Hồ sơ`, `Tùy chọn`, `Đăng xuất` |
| `S12` | Sáng / Tối | `2062:1389` / `2062:1500` | `S12_light.png` / `S12_dark.png` | `412 × 915` | `ShowcaseS12EmergencyCard` | `Thẻ khẩn cấp`, `ICE`, `Nguyễn Minh Anh`, `Mẹ`, `Nguyễn Thu Hà`, `Dị ứng đã ghi` (Bật), `Thuốc đang dùng` (Bật), `Bản chia sẻ tối thiểu` (Tắt) |

- **Đối chiếu chi tiết nguồn, giấy phép & quyết định thay thế từng Asset (`res/`):**
  - **Font (`res/font/`):** `google_sans_flex_{regular,medium,semibold,bold}.ttf` (Google Fonts · OFL-1.1), `fredoka_semibold.ttf` (Google Fonts · OFL-1.1).
  - **Ảnh hồ sơ (`res/drawable/`):** `avatar_minh_anh`, `avatar_me`, `avatar_ha` (xuất từ layer ảnh trong `28:106` — `S01`/`S07`/`S12`); fallback không ảnh dùng `GlueckAvatar(initials = "MA", avatarRes = null)`.

| Vị trí UI | Asset trong repo | Layer / Node Figma gốc | Giấy phép & Quyết định |
| :--- | :--- | :--- | :--- |
| **Brand mark (S13 header)** | `GlueckTealIconBox(..., useBrandMark = true)` + `ic_nav_tracking` | `2062:2036–2038` | Lucide outline (`MIT`) trên nền mesh riêng (tách khỏi hero `S01`) + wordmark `Fredoka SemiBold 24sp`. |
| **Header S13 / S04 / S01** | `ic_bell`, `ic_chat`, `ic_search`, `ic_sliders_horizontal` | `2062:2046`, `2062:2055`, `2062:445` | Lucide icons (`MIT`). Thay `ic_sliders` (dọc) bằng `ic_sliders_horizontal.xml` để khớp hai thanh trượt ngang ở `2062:445`; nút tròn không viền ngoài. |
| **Thanh đáy 5 tab** | `ic_nav_home`, `ic_nav_profiles`, `ic_nav_meds` (`32.dp`), `ic_nav_tracking`, `ic_nav_care` | `2062:2391–2410` (S13) / `2062:619–642` (S01) / `2062:1189–1212` (S04) | Lucide / custom outline (`MIT`). Thống nhất dùng nét **outline** cho cả 5 tab (bỏ `*_filled` & bỏ quầng cyan); `ic_nav_meds` cỡ `32.dp`, 4 tab kia `24.dp`. Light dùng **Liquid Glass** mới; Dark bám gradient tối + viền cyan Figma. |
| **Thẻ Chăm sóc S13** | `ic_nav_profiles` (`Gia đình`), `ic_nav_meds` (`Thuốc`) | `2062:2162`, `2062:2187` | Thay `ic_family_users` bằng glyph 1 người (`ic_nav_profiles`) cho khớp `2062:2162`; bo icon box `20.dp`, gradient diagonal teal riêng từng thẻ. |
| **3 ô nhanh S13** | `ic_nav_care` (`Bàn giao`), `ic_nav_tracking` (`Nhật ký`), `ic_calendar_clock_art` (`Lịch khám`) | `2062:2208`, `2062:2222`, `2062:2236` | `Bàn giao`/`Nhật ký` dùng tint gradient riêng (`16.dp` corner). `Lịch khám` tạo mới `ic_calendar_clock_art.xml` hai tông màu (đầu `#006B6D`, thân `#CAF0E9`, đồng hồ trắng + kim `#006B6D`) giống `2062:2236`, render qua `Image` không tint. |
| **Icon liều thuốc S04** | `GlueckTealIconBox(ic_nav_meds, useDoseMesh = true)` | `2062:1053`, `2062:1074`, `2062:1093` | Tạo `glueckDoseIconMesh()` riêng cho liều A/B (`60×60`, bo `18.dp`, gradient navy-teal → aqua, không highlight sáng chói), liều thường dùng nền phẳng `raisedSurface` không viền. |
| **Danh mục S01** | `ic_nav_profiles`, `ic_vault_box`, `ic_shield_outline`, `ic_sliders_horizontal`, `ic_globe`, `ic_help_circle`, `ic_chevron_right` | `2062:524`, `2062:538`, `2062:548`, `2062:568`, `2062:582`, `2062:596` | Thay `ic_archive` (hộp nắp nhô) bằng `ic_vault_box.xml` khớp hộp ngang `2062:538`; thay `ic_shield_check` bằng `ic_shield_outline.xml`; thay `ic_sliders` bằng `ic_sliders_horizontal.xml`; thay `ic_arrow_right` bằng `ic_chevron_right.xml`. |
| **Thẻ khẩn cấp & chia sẻ S12** | Vòng `#FEE4E2` (`64dp`) + lõi `#D92D20` (`52dp`), `ic_chevron_right`, `ic_shield_check`, `ic_lock`, `ic_nav_profiles` | `2062:1519–1523`, `2062:1573`, `2062:1589`, `2062:1604` | Giữ stroke đỏ `1.dp` ngoài ICE (`2062:1519`) và vòng sáng `#FEE4E2` đặc; hàng chia sẻ thứ 3 dùng tông tím hồng riêng (`#392234` Dark / `#FDF2FA` Light); `GlueckSwitch` canh phải `x=334..378`. |

- **Ánh xạ Variant dùng chung → Ví dụ Figma:**
  - `GlueckLabeledInputBox(..., pillShape = true)` → 4 ô nhập `S07` (`Chỉ số`, `Tâm thu` + pill `HA` `48×52dp` đặt box giá trị tại `x=75`, `Tâm trương`, `Ngày ghi`, label-to-box `12dp`, pitch `94dp`, tracking giá trị `0sp`).
  - Tab riêng `S01` (`Tổng quan / Hồ sơ / Tài liệu`) → `ShowcaseS01HealthProfileSample` (chỉ tab đang chọn có nền pill trắng/tối kèm viền `1.dp`).
  - `GlueckStatusBadge` → hỗ trợ `GlueckBadgeTone.Teal` (viền cyan `49C8C3` ở Dark / `AEE8DE` ở Light cho S04 liều/trend & S13 timeline), `bordered = false` (`Hồ sơ`, `Hôm nay`, `Đã nhập`), `leadingDotColor` (`Đang làm`), và `textStyle = GlueckTextStyles.badge11Bold` (11 Bold).
  - CTA Sáng / Tối (`saveCtaSurface`) → Nút `Lưu chỉ số` ở `S07` (`#101828` Sáng / `#006B6D` Tối, chữ trắng).
  - `GlueckBottomBar(..., showLabels = false)` → Thanh đáy nổi `372×72dp` trên `S13`, `S04`, `S01` (pill chọn `100×56dp`, giữ `contentDescription` cho TalkBack; Sáng dùng Liquid Glass, Tối bám Figma).
  - `GlueckSwitch` → 3 công tắc `44×26dp` trên `S12` (bật `#0B1218` Sáng / `#10B981` Tối, thumb tắt trắng, canh `Alignment.CenterEnd` ở chế độ chuẩn `48dp`).

### Quy trình tái hiện, xuất ảnh, overlay/diff & tiêu chí đạt chuẩn (`G1–G5`)

- **Cấu hình thiết bị & fixture cố định để mọi người chạy lại cùng kích thước:**
  - **Emulator / AVD chuẩn:** `Pixel_7_Pro` (**API 37**, Google APIs Play Store `x86_64`, `1080 × 2400 px`, `420 dpi` ≈ `412 × 915 dp`).
  - **Cấu hình hệ thống:** `fontScale = 1.0`, `locale = vi-VN`, không bật debug chrome/banner.
  - **Theme & Dữ liệu fixture:** Chạy đủ `Light / Dark` × `Normal / EasyMode` + IME typing test S07 (`vi_S07_ime_light_normal.png`, `vi_S07_ime_light_easy.png`) trên fixture cố định trong `DesignCaptureTest.kt` (không phụ thuộc mạng/Firebase).
- **Lệnh chạy end-to-end 1 bước (từ checkout sạch → build → test → cài → chạy AVD → kéo PNG an toàn → xuất overlay/diff & `index.html`):**
```powershell
# Chạy toàn bộ 5 màn Sáng/Tối (hỗ trợ cả Windows PowerShell 5.1 & PowerShell 7+)
powershell -ExecutionPolicy Bypass -File scripts/run_visual_review.ps1 -Serial emulator-5554

# Lọc nhanh 1 màn/theme hoặc so hồi quy với thư mục Android baseline đã duyệt:
powershell -ExecutionPolicy Bypass -File scripts/run_visual_review.ps1 -Serial emulator-5554 -Screens S07,S13 -Themes dark -SkipBuild -BaselineDir build/baseline/android

# Hoặc chạy trực tiếp script Python trên bộ PNG đã có (ví dụ màn G1–G5 mới):
python scripts/visual_review.py --screens S01,S04,S07,S12,S13 --themes light,dark --android-dir build/review89/android --figma-dir docs/assets/figma --out-dir build/review89/diff
```
- **Cách script tách crop, đọc overlay/diff & bảo toàn binary PNG:**
  - `run_visual_review.ps1` truyền `-s <serial>` cho **mọi** lệnh `adb` và dùng `[System.Diagnostics.Process]` chép byte trực tiếp từ `StandardOutput.BaseStream` để không bị lỗi mã hóa UTF-16 của PowerShell làm hỏng file PNG.
  - `visual_review.py` tự scale `1080×2400 → 412×915`. Với màn dài hơn viewport có `GlueckBottomBar` (`S01`, `S04`, `S13`), script **tách riêng 3 vùng** thay vì đè thanh đáy Android lên giữa ảnh Figma: `top` (`0..780dp`), `nav` (`104dp` cuối màn) và `scroll` (`915dp` cuối frame so với ảnh `_scroll`). Xuất bảng `Figma | Android | Overlay 50% | Diff 3×` vào `build/review89/diff/index.html`.
- **Xử lý Insets, Cuộn & Sai khác có chủ đích:**
  - Mọi màn đặt `statusBarsPadding()` trước `padding(top = 9.dp)` để mép trên khớp `y = 52dp` ở `420 dpi`; màn dài đặt `glueckPageBackground()` lên cột nội dung cuộn để quầng sáng đáy chỉ xuất hiện ở đáy thực sự của trang; `scroll_bottom_anchor` nằm cuối cột sau `Spacer(innerPadding.calculateBottomPadding() + spacing.md)`.
  - Ngưỡng `1–2 dp` chỉ áp dụng cho sai số làm tròn biên; mọi sai khác lớn hơn phải soi từng thành phần (padding, tracking, line-box, màu sắc).
  - **Sai khác có chủ đích được phép (phải ghi rõ trong PR):** dấu `·` chuyển thành `-` theo quy tắc chuỗi hiện tại; `EasyMode` tăng cỡ chữ & vùng chạm tối thiểu `56.dp`; Light `GlueckBottomBar` dùng **Liquid Glass** mới (trong khi Dark bám Figma); `ShowcaseS07MissingAvatarSample` là trạng thái phụ thiếu avatar của `S07`.
- **Trạng thái Regression / CI & Tiêu chí Pass:**
  - **Lưu ý hiện trạng CI:** Repository **chưa bật automated screenshot regression trong GitHub Actions CI**; hiện tại test `DesignCaptureTest` tự kiểm tra xuất file, click nút `"Lưu chỉ số"` sau khi nhập `"125 mmHg"` ở S07 và cuộn tới `scroll_bottom_anchor`, còn việc đối chiếu ảnh khớp Figma / Baseline thực hiện cục bộ qua `scripts/run_visual_review.ps1`.
  - Sau khi Kiên (`@tkien-ngdinh`) duyệt SHA cuối cùng, lưu lại `build/review89/android/` làm thư mục baseline chuẩn trên máy và truyền `-BaselineDir` ở các PR `G1–G5` để kiểm hồi quy tự động.

### Checklist mở PR UI (`G1–G5`)
- Chạy `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` đạt `BUILD SUCCESSFUL`, 0 lỗi lint.
- Đảm bảo mọi chuỗi UI mới có đủ bản dịch VI (`res/values/strings.xml`) và EN (`res/values-en/strings.xml`).
- Chạy `scripts/run_visual_review.ps1 -Serial <serial>` và đính kèm ảnh chụp Figma, ảnh Android (`Light / Dark` × `Normal / EasyMode`, ảnh bàn phím IME/EasyMode, ảnh cuộn đáy `_scroll`) cùng các ảnh tách vùng `top / nav / scroll / full` từ `build/review89/diff/` trong mô tả PR để Kiên review.
