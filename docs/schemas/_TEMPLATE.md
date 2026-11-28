# Schema: `<tên_collection / room_table>`

- **Chủ sở hữu:** `<Tên · Gx>`
- **Loại lưu trữ:** `Firestore Collection` / `Room Entity` / `Cả hai`
- **Issue / PR:** `#<id>`

## 1. Cấu trúc trường (Fields)

| Tên trường | Kiểu dữ liệu | Bắt buộc | Ý nghĩa & Ràng buộc |
|---|---|---|---|
| `id` | `String` | Có | Document ID / Primary Key |
| `profileId` | `String` | Tùy miền | Mã hồ sơ (nếu gắn hồ sơ) |
| `revision` | `Long` | Có | Số phiên bản tăng dần để phát hiện xung đột |
| `updatedAtUtc` | `Timestamp` | Có | Thời điểm cập nhật chuẩn UTC từ máy chủ |
| `isDeleted` | `Boolean` | Có | Tombstone xóa mềm (`false` mặc định) |

## 2. Composite Indexes & Security Rules
- Liệt kê index cần khai báo trong `firebase/firestore.indexes.json`.
- Nêu quy tắc đọc/ghi theo `AccessChecker` / server token trong `firebase/firestore.rules`.

## 3. Ví dụ bản ghi JSON

```json
{
  "id": "example-001",
  "revision": 1,
  "isDeleted": false
}
```
