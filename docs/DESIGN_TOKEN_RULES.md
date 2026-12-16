# Quy Tắc Thiết Kế Design Token & Thành Phần Giao Diện Dùng Chung — Glueck

> Tài liệu này tổng hợp các nguyên tắc từ:
> 1. Bài viết *"Color Token Naming: What Works, What Fails & The Best Approach for Your Design System"* (John "Ojanti" Itebu · Design Systems Collective).
> 2. Bộ doctrine & adapter Jetpack Compose trích lọc từ [`plugin87/ux-ui-agent-skills`](https://github.com/plugin87/ux-ui-agent-skills) (`CLAUDE.md`, `tokens/states.json`, `frameworks/adapters/jetpack-compose.md`).
>
> Bộ quy tắc này áp dụng trực tiếp cho đồ án **Glueck** (Android · Jetpack Compose · Material 3), bổ trợ cho [DESIGN_SYSTEM.md](./DESIGN_SYSTEM.md) (Issue `#34`).

---

## 0. Thứ Tự Ưu Tiên Ra Quyết Định (Decision Framework)

Khi thiết kế token hoặc component dùng chung, luôn ưu tiên theo đúng thứ tự sau (không hy sinh cấp cao hơn cho cấp thấp hơn):
1. **User Needs:** Phục vụ đúng mục tiêu người dùng (đặc biệt người cao tuổi / gia đình dùng `EasyMode`).
2. **Accessibility (POUR):** Dễ nhận biết, dễ thao tác, dễ hiểu, bền vững. Một màu thương hiệu đẹp nhưng rớt tương phản (`< 4.5:1`) **bắt buộc phải chỉnh lại**.
3. **Consistency:** Tuân thủ đúng hệ thống token và mẫu component chung.
4. **Aesthetics:** Cân bằng thị giác, có chủ đích (mỗi màn hình có 1 điểm nhấn chính, tránh dàn đều thiếu trọng tâm).
5. **Developer Experience (DX):** Dễ hiểu, dễ autocomplete, dễ bảo trì trong Kotlin/Compose.

---

## 1. Nguyên Tắc Cốt Lõi

1. **Token theo Mục Đích (Token by Intent):**
   - Tên token ở tầng sử dụng phải nói lên **vai trò/chức năng** của màu (`primary`, `surfaceContainer`, `success`, `danger`), **không** mô tả màu nhìn thấy (`Teal700`, `LightBlue`, `DeepSurface`).
   - **Một vai trò hành động = Một biến thể xuyên suốt app:** Hành động phá hủy/nguy hiểm (Xóa, Thu hồi quyền, Khẩn cấp) bắt buộc dùng `error`/`danger` ở **cả nút kích hoạt lẫn dialog xác nhận** (không dùng nút Xóa màu xanh `primary`). Primary dành cho 1 hành động khẳng định chính; Secondary dùng trung tính (outline/tonal), không tô màu sặc sỡ tranh chấp với Primary.
2. **Một Nguồn Chân Lý Duy Nhất (One Theme, One Source of Truth):**
   - Toàn bộ 25 màn hình dùng chung `GlueckTheme`. Cấm tạo bảng màu riêng cho từng màn hình, cấm hardcode hex (`Color(0xFF...)`), `dp` hoặc `sp` lẻ.
   - Đổi **Dark Mode** hoặc **EasyMode** chỉ sửa ánh xạ ở tầng Semantic/Theme, không sửa code ở từng màn hình.
3. **Ngữ Pháp Nhất Quán & Dễ Đoán (Predictable Naming):**
   - Đặt tên theo thứ tự tổng quát → cụ thể (trái → phải), ngắn gọn để dễ gợi ý (autocomplete) trong Android Studio và không bị cắt chữ trong Figma.
4. **Giữ Cấu Trúc Tinh Gọn (Keep Structure Lean):**
   - Phù hợp quy mô đồ án: dùng **2 tầng chính (Primitive → Semantic)** và chỉ bổ sung tầng **Component-specific** khi một thành phần thực sự cần override độc lập.

---

## 2. Kiến Trúc Phân Tầng Color Token Trong Glueck

### Tầng 1: Primitive Tokens (Giá trị gốc — `core/designsystem/Color.kt`)
- **Mục đích:** Lưu trữ bảng màu thô (raw hex) theo thang độ chuẩn (`50..900` hoặc `0..100`).
- **Quy tắc đặt tên:** `Glueck<TênMàu><ThangĐộ>` hoặc `<TênMàu><ThangĐộ>` (ví dụ: `Teal700`, `Teal200`, `Neutral900`, `Green600`, `Amber600`, `Red600`).
- **Cấm:**
  - **Không** gắn ngữ cảnh/vai trò vào tên Primitive (ví dụ: CẤM đặt `ErrorRed`, `BrandBlue`, `SuccessGreen`, `CardBackgroundWhite`).
  - **Không** gọi trực tiếp màu Primitive trong các màn hình `features/g1..g5/` hoặc component dùng chung `core/ui/`.

### Tầng 2: Semantic Tokens (Ngữ nghĩa — `core/designsystem/Theme.kt`)
Tầng này ánh xạ Primitive sang ý nghĩa sử dụng cho **Light Mode**, **Dark Mode** (và **EasyMode** nếu cần độ tương phản cao hơn):

1. **Chuẩn Material 3 (`MaterialTheme.colorScheme`):**
   - Dùng cho toàn bộ vai trò giao diện cơ bản:
     - Thương hiệu & nhấn: `primary`, `onPrimary`, `primaryContainer`, `onPrimaryContainer`, `secondary`, `tertiary`...
     - Nền & bề mặt: `background`, `onBackground`, `surface`, `onSurface`, `surfaceVariant`, `onSurfaceVariant`, `outline`, `outlineVariant`.
     - Lỗi mặc định: `error`, `onError`, `errorContainer`, `onErrorContainer`.
2. **Semantic mở rộng nghiệp vụ Glueck (`GlueckTheme.colors` qua `CompositionLocalProvider`):**
   - Chỉ thêm các vai trò nghiệp vụ chăm sóc gia đình mà Material 3 chưa có sẵn:
     - `success` / `onSuccess` / `successContainer` (đã uống thuốc, hoàn thành).
     - `warning` / `onWarning` / `warningContainer` (sắp hết thuốc, sắp tới lịch).
     - `danger` / `onDanger` / `dangerContainer` (cảnh báo khẩn cấp `C12`/`C18` — nếu cần phân biệt sắc độ/ý nghĩa với `error` form input).
     - `info` / `onInfo` / `infoContainer` (thông tin, ghi chú).
- **Quy ước đặt tên cặp tương phản:** Luôn đi theo cặp `<role>` (nền/nhấn) và `on<Role>` (chữ/icon nằm trên nền đó) để đảm bảo kiểm soát được **WCAG AA (≥ 4.5:1)**.

### Tầng 3: Component-Specific Tokens (Tối giản — chỉ dùng khi thực sự cần)
- **Mặc định KHÔNG tạo** token riêng cho từng component (tránh kiểu `PrimaryButtonBackgroundDefault`, `MedicationCardTitleColor` làm phình hệ thống).
- Component dùng chung mặc định nhận màu từ `MaterialTheme.colorScheme` và `GlueckTheme.colors`.
- Chỉ tạo token riêng cho component (đặt ngay trong file component hoặc object `Defaults` của component đó, ví dụ `GlueckButtonDefaults`) khi component có nhiều trạng thái/biến thể đặc thù không thể biểu diễn gọn bằng Semantic token.

---

## 3. Những Lỗi Đặt Tên Cần Tránh (Anti-Patterns)

| Lỗi thường gặp | Ví dụ sai | Cách sửa đúng |
| :--- | :--- | :--- |
| Đặt tên Primitive theo vai trò | `val ErrorRed = Color(0xFFD32F2F)` | `val Red600 = Color(0xFFD32F2F)` ở Primitive, map vào `error = Red600` ở Semantic |
| Đặt nhiều tên khác nhau cho cùng 1 ý nghĩa | Vừa có `dangerText`, vừa có `alertColor`, `errorPrimary` | Thống nhất 1 từ vựng duy nhất: `error` (M3) hoặc `danger` (Glueck) |
| Đưa sắc độ/độ sâu vào Semantic | `lightBlueBackground`, `deepSurface20` | `primaryContainer`, `surfaceContainerHigh` |
| Tên quá dài, nhiều tầng lồng nhau | `component.card.medication.urgent.bg.light` | Dùng `GlueckTheme.colors.dangerContainer` trực tiếp trong `MedicationCard` |
| Hardcode màu/kích thước trong UI | `Color(0xFF0E6B64)`, `14.dp` lẻ | `MaterialTheme.colorScheme.primary`, `GlueckSpacing.md` |

---

## 4. Quy Tắc Thiết Kế Các Thành Phần Giao Diện Dùng Chung (`core/ui/`)

Khi xây dựng các component dùng chung (Button, Card, Input, Badge, TopBar/BottomBar, `UiStateHost`, `DisclaimerBanner`...):

1. **100% Consume Semantic Tokens (Jetpack Compose Adapter):**
   - Màu sắc lấy từ `MaterialTheme.colorScheme` / `GlueckTheme.colors`; kiểu chữ từ `MaterialTheme.typography` và `GlueckTextStyles` (line-box `100%` với `includeFontPadding = false`); bo góc từ `MaterialTheme.shapes`.
   - Spacing, radius phụ, kích thước vùng chạm, opacity, motion cung cấp qua `CompositionLocal` (ví dụ `LocalGlueckSpacing`, `GlueckTheme.spacing`) — không hardcode `dp`/`sp` lẻ. Ngưỡng sai số `1–2 dp` chỉ dùng cho làm tròn biên; sai khác lớn hơn phải đối chiếu từng thành phần theo `docs/DESIGN_SYSTEM.md`.
2. **Đủ Trạng Thái Tương Tác (Interactive States):**
   Mọi thành phần tương tác phải xử lý rõ các trạng thái cần thiết, không nhập nhằng giữa các trạng thái:
   - **Default / Pressed / Focused:** Dùng ripple & focus system chuẩn của Material 3 (`clickable`, `focusable`).
   - **Disabled:** Giảm độ mờ nhất quán (`alpha ≈ 0.38f–0.5f`) và khóa tương tác (`enabled = false`).
   - **Loading (Async):** **Giữ nguyên độ đậm màu của trạng thái chính**, thay/kèm `CircularProgressIndicator` (không mượn style mờ của `Disabled`), đồng thời gắn `Modifier.semantics { stateDescription = ... }` cho TalkBack.
   - **Error (Input/Form):** Dùng viền/nhãn `error` kèm thông báo chỉ rõ **cách khắc phục** (không chỉ báo chung chung "Lỗi").
   - **Selected / Checked:** Dùng `primaryContainer` / `secondaryContainer` + cặp `on*Container` tương ứng.
3. **Hỗ trợ đầy đủ Light / Dark, `EasyMode` & Motion:**
   - Không giả định nền luôn sáng hoặc chữ luôn đen; mọi chữ/icon đặt trên bề mặt màu nào phải dùng đúng cặp `on*` tương ứng.
   - Ở `EasyMode`, chữ tự động scale theo `GlueckEasyTypography`, vùng chạm đạt tối thiểu `56.dp` (chế độ chuẩn tối thiểu `48.dp × 48.dp`).
   - Khi dùng `animate*AsState` hoặc `AnimatedVisibility`, dùng chung token thời gian/easing và tôn trọng cài đặt giảm chuyển động (reduced motion) của hệ thống.
4. **Chống "Slop" & Chuẩn Icon / Ngôn ngữ:**
   - **Không dùng Emoji** (⚠️, ✅, 🔍, 💊...) làm icon giao diện hoặc trạng thái trong UI/code; luôn dùng **Material Icons / Vector Drawable** ăn theo `LocalContentColor`.
   - **Không dùng dấu chấm giữa dòng (`·`)** để nối hai từ/mệnh đề trong text hiển thị UI; dùng dấu gạch ngang (` - `) hoặc tách dòng rõ ràng cho dễ đọc.
   - Mọi icon hành động phải có `contentDescription` lấy từ `strings.xml` (VI/EN), không để chuỗi cứng trong code; dùng `Modifier.semantics { role = Role.Button }` cho các thành phần tùy biến có hành vi bấm.
   - Đảm bảo độ tương phản chữ/nền tối thiểu **WCAG AA (≥ 4.5:1)** và viền ô nhập/thành phần tương tác (**≥ 3:1**, dùng `outline` đặc) ở cả Light và Dark Mode (ưu tiên **≥ 7:1** ở `EasyMode` nếu khả thi).
5. **Phân Cấp Thị Giác (Visual Hierarchy):**
   - Mỗi màn hình cần có **1 điểm nhấn chính** (ví dụ: thẻ nhắc uống thuốc tiếp theo hoặc 1 nút khẩn cấp `Danger`), tránh dàn 3–4 card giống hệt nhau hoặc nhấn đỏ đồng loạt cả nền thẻ, badge và nút.
   - Form ngắn hạn chế lồng card thừa và không lặp tiêu đề trùng với chip/tab đang chọn; sắp xếp theo thứ tự **tiêu đề → nhóm chọn → trường nhập → thao tác**.

---

## 5. Checklist Nhanh Khi Tạo Token Hoặc Component Mới

- [ ] Token mới ở `Color.kt` đã đặt tên theo **màu + thang độ**, không dính tên màn hình/chức năng chưa?
- [ ] Màu sử dụng trong UI đã đi qua **Semantic (`MaterialTheme.colorScheme` hoặc `GlueckTheme.colors`)** chưa?
- [ ] Nút hành động phá hủy/khẩn cấp (Xóa, Hủy, Cảnh báo) có dùng đúng `error`/`danger` ở cả nút bấm lẫn dialog xác nhận chưa?
- [ ] Trạng thái `Loading` có giữ nguyên độ đậm (không bị mờ như `Disabled`) và có `stateDescription` chưa?
- [ ] Đã loại bỏ hoàn toàn emoji và dấu chấm nối chữ (`·`) khỏi UI text/component (dùng Vector/Material Icon và ` - `) chưa?
- [ ] Đã kiểm tra hiển thị ở cả **Light Mode**, **Dark Mode**, **EasyMode** và màn hẹp (`320–360dp`) chưa?
- [ ] Component dùng chung đã kiểm tra **vùng chạm (≥ 48.dp / ≥ 56.dp)**, **độ tương phản chữ (≥ 4.5:1) / viền (≥ 3:1)** và **`contentDescription` từ `strings.xml`** chưa?

---

## 6. Quy Tắc Đối Chiếu Hình Ảnh & Mesh Gradient Figma (`28:106`)

1. **Nguồn ảnh tham chiếu bắt buộc (`docs/assets/figma/`):**
   - Trước khi dựng bất kỳ màn nào (`S01–S25` hoặc `APP-*`), thành viên và AI agent **bắt buộc mở và đối chiếu ảnh tham chiếu** trong `docs/assets/figma/` (`S01_light/dark.png`..`S19_light/dark.png` cho G1, `G2_board.png` cho G2, `G3_board.png` cho G3, `G4_board.png` cho G4, `G5_board.png` + `S13_light/dark.png` cho G5, `APP_board.png` + `APP-SPLASH_light.png` cho 14 màn chung) để dựng giống 100% bố cục, màu sắc, khoảng cách và thành phần UI.
2. **Mesh Gradient đa lớp vs Gradient đơn & Thanh đáy (`GlueckUiHelpers.kt`, `GlueckBottomBar.kt`):**
   - **Logo thương hiệu Glueck (`44.dp`, `2062:2036–2038`), Hero Card S13 (`2062:2091–2104`), Hero Card S01 (`2062:452–466`), Icon liều S04 (`2062:1053/1074`), nút `Hỏi` (`S13`):** Dùng **hàm mesh gradient chuyên biệt** (`glueckBrandMarkMesh`, `glueckHeroMesh`, `glueckProfileHeroMesh`, `glueckDoseIconMesh`, `glueckAskMesh`) thay cho gradient tuyến tính 2 màu, giữ đúng viền `Highlight` / `Ring` từng node Figma.
   - **Icon box chức năng (`Gia đình`, `Thuốc`, `Bàn giao`, `Nhật ký`, `Việc sắp tới`):** Dùng `GlueckTealIconBox` với bộ màu diagonal teal riêng (`2062:2162`, `2187`, `2208`, `2222`); `Lịch khám` (`2062:2236`) dùng artwork 2 tông màu `ic_calendar_clock_art.xml` không tint.
   - **Thanh điều hướng đáy `GlueckBottomBar`:** **Light Mode** áp dụng chuẩn **Liquid Glass** mới (trong mờ ánh cyan/teal, icon `Cyan700` / `Slate700`), **Dark Mode** giữ đúng nền kim loại tối + viền cyan + pill gradient Figma; cả 2 theme đều dùng nét **outline** (24 dp cho cả 5 icon, pill chọn 88×56 dp, không phát quầng glow cyan).
   - **Chữ & Badge trên vùng sáng của Hero Card:** Giờ hẹn góc phải (`15:10 – 15:30`) dùng `heroBadgeText` (`Cyan975`), pill `Đã xác nhận` / `Hồ sơ chính` dùng nền `heroBadgeSurface` (`Teal100`) + chữ `heroBadgeText`.
3. **Kích thước & Viền chuẩn theo frame Figma (`412dp × 915dp`):**
   - Nút tròn trên TopBar (`GlueckCircleIconButton` cho `Bell`, `Chat`, `Search`, `Sliders`, `Back`) đồng bộ **không viền ngoài** (`bordered = false`, `44.dp` hoặc `48.dp` cho nút Back, tự bọc vùng chạm `48.dp`/`56.dp`); `GlueckCard(border = null)` dùng cho thẻ chỉ có fill trong Figma.
   - `GlueckSegmentedTabs`: khung ngoài cao `52.dp` (`padding = 4.dp`), pill chọn bên trong cao `44.dp` (`56.dp` ở `EasyMode`).
   - Form nhập liệu (`S07`): Nhãn đặt **phía trên** ô nhập cao `52.dp` (khoảng cách nhãn–ô `12.dp`, pitch hàng `94.dp`, tracking giá trị `0.sp`, bo pill); pill mã đơn vị (`HA`) rộng `48.dp × 52.dp` + khe `11.dp` đưa mép trái ô giá trị về `x = 75.dp`; nút CTA chính dưới đáy (`Lưu chỉ số`) cao `54.dp`, bo tròn pill (`GlueckButtonVariant.Inverse`).
   - Avatar màn hồ sơ (`S01`): `100.dp × 100.dp` viền `4.dp` nổi đè lên Hero banner `150.dp` (bên dưới hàng stat giữ bộ màu WCAG AA `statTintPrimary` `#172C2F` / `statTintSecondary` `#3B2C1B` ở Dark). Avatar màn form (`S07`): `72.dp × 72.dp` kèm nút camera `32.dp`.

Trình tự chạy lại và đăng ký màn mới nằm trong [Hướng dẫn triển khai và nghiệm thu UI](UI_VISUAL_REVIEW.md).
