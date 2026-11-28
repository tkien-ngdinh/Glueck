# Chuẩn viết mô tả GitHub Issue (Issue Description Template)

> Dùng chuẩn này khi tạo Issue qua CLI, script hoặc khi viết nội dung chi tiết cho Task/Contract/Hạ tầng để mọi thành viên và AI Coding Agent đọc vào là triển khai được ngay mà không cần hỏi lại.

---

## Mẫu chuẩn cho Task / Contract

```markdown
## 1. Mục tiêu & Ngữ cảnh nghiệp vụ
- Giải quyết vấn đề gì trong `docs/flows/PROPOSAL_SPEC.md` (trích mã luồng Cxx / T0x)?
- Vì sao cần làm ở giai đoạn này và mở khóa cho những ai?

## 2. Phạm vi & Ranh giới kỹ thuật
- **Thư mục / File được phép sửa:** `features/gX_*/...`, `core/contracts/...`, `docs/contracts/...`
- **Ràng buộc bắt buộc:**
  - Tuân thủ kiến trúc `Compose -> ViewModel -> Contract -> DataSource (FAKE/EMULATOR/FIREBASE)`.
  - Không sửa file nội bộ của gói khác.
  - Xử lý idempotency / revision / quyền (nếu có).
- **Ngoài phạm vi Issue này (Out of scope):** Liệt kê những gì KHÔNG làm trong Issue này để giữ PR gọn <= 16h.

## 3. Đầu ra cụ thể (Deliverables)
1. Code / Interface / Schema: `<đường dẫn file cụ thể>`
2. Bản Fake / Seed data (nếu là contract hoặc luồng dữ liệu)
3. Unit Test / Instrumented Test: `<tên file test & các case bắt buộc>`
4. Tài liệu cập nhật: `docs/contracts/...` hoặc `docs/schemas/...`

## 4. Tiêu chí hoàn thành (Acceptance Criteria)
- [ ] Đáp ứng đúng luồng chính & các trạng thái lỗi/biên đã nêu trong đặc tả.
- [ ] `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` pass 100%.
- [ ] Song ngữ Việt/Anh (`strings.xml`) & hỗ trợ EasyMode nếu có UI.
- [ ] PR gắn `Closes #<issue-id>`, có ảnh/log kiểm chứng và được Reviewer duyệt.

## 5. Phụ thuộc & Điều phối
- **Chờ xong trước:** `#...` (hoặc Không có)
- **Mở khóa cho:** `G? / C??`
- **Reviewer dự kiến:** `@...` (`Đợt Thứ 5 / Đợt Chủ nhật / Review sớm`)
- **Yêu cầu thiết bị:** `AVD` / `Máy Android thật` / `Firebase Emulator`
```
