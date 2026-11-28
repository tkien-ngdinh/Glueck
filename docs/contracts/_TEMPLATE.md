# Contract: <Tên Contract> (`<Mã luồng / Nền>`)

- **Chủ sở hữu (Provider):** `<Tên · Gx>`
- **Bên tiêu thụ (Consumers):** `<Danh sách gói dùng>`
- **Issue GitHub:** `#<issue-id>`
- **Vị trí Kotlin Interface:** `core/contracts/<FileName>.kt`
- **Trạng thái:** `[ ] Chốt chữ ký (Interface) · [ ] Bản Fake · [ ] Bản Emulator/Firebase`

---

## 1. Mục đích & Ranh giới sở hữu
- Mô tả ngắn nhiệm vụ của contract và dữ liệu nào thuộc quyền sở hữu của Provider (Consumer tuyệt đối không ghi thẳng vào collection/table của Provider).

## 2. Kotlin Interface & DTO

```kotlin
// Dán chữ ký interface và DTO trao đổi chính xác tại đây (khớp với core/contracts/)
```

## 3. Quy tắc quyền, Idempotency & Mã lỗi
- Kiểm tra quyền gì (vd: gọi `AccessChecker`, kiểm actor từ Auth token)?
- Dùng `requestId` / `operationId` / `baseRevision` như thế nào?
- Map các trường hợp lỗi về `ContractError` (`Forbidden`, `Conflict`, `Expired`, `Busy`, `Network`, ...).

## 4. Hành vi Fake Implementation
- Mô tả dữ liệu mẫu trả về ở chế độ `DataSourceMode.FAKE` để các gói khác phát triển song song không bị chặn.

## 5. Ký duyệt giữa Provider & Consumers
- [ ] Provider đã mở PR kèm unit test cho Fake implementation
- [ ] Các Consumer chính đã comment xác nhận chữ ký đủ cho màn hình của mình
