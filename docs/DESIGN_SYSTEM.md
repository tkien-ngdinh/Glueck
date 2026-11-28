# Design System — Glueck (`G5` · Diệp Lead)

> Tài liệu chuẩn hóa token màu, typography (bao gồm `EasyMode` chữ lớn cho người cao tuổi), khoảng cách và quy ước UI/Accessibility cho toàn bộ 25 màn hình (`S01–S25`).

## 1. Bảng màu Calm-Care (Material 3)

Định nghĩa tại `app/src/main/java/com/glueck/app/core/designsystem/Color.kt` và `res/values/colors.xml`:

| Token | Light | Dark | Mục đích sử dụng |
|---|---|---|---|
| `TealPrimary` | `#0E6B64` | `#81D5CB` | Hành động chính, thanh điều hướng, trạng thái an toàn |
| `TealContainer` | `#CDEEE9` | `#00504A` | Nền thẻ nổi bật, badge trạng thái |
| `SlateSecondary` | `#476360` | — | Hành động phụ, metadata |
| `WarmAmberTertiary` | `#7D5700` | — | Cảnh báo nhẹ, nhắc lịch sắp đến hạn |

## 2. Typography & Chế độ `EasyMode`

Định nghĩa tại `app/src/main/java/com/glueck/app/core/designsystem/Type.kt`:
- **Chế độ chuẩn (`GlueckTypography`):** Tối ưu đọc nhanh cho người chăm sóc chính (`G1–G4`).
- **Chế độ chữ lớn (`EasyTypography`):** Tăng cỡ chữ tiêu đề & nội dung (+20%–30%), tăng line-height và độ tương phản tối thiểu **WCAG AA (4.5:1)** cho người cao tuổi / người thân (`G5`).

## 3. Quy ước Thành phần & Tiếp cận (Accessibility)

1. **Vùng chạm tối thiểu:** Mọi nút bấm/thẻ tương tác tối thiểu `48.dp × 48.dp`.
2. **TalkBack:** Mọi icon hành động đều phải có `contentDescription` song ngữ (`strings.xml` VI/EN).
3. **Banner miễn trừ y tế:** Các màn hình thuốc, tiêm chủng, trợ lý AI và bài đọc (`S03, S04, S14, S15, S17, S21`) sử dụng chung `DisclaimerBanner`.
4. **Trạng thái chuẩn:** Mọi màn hình sử dụng `UiState<T>` (`Loading / Empty / Error / Content`) qua `UiStateHost`.
