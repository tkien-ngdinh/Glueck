# G3 Health Report API (C06 / C07 / C25)

**Chủ sở hữu** — G3 (Kiên). **Nơi dùng** — G3 (S06, S07, S25), G5 (C12/C14) và G1 (C19).

Kotlin SSOT: [G3HealthContracts.kt](../../app/src/main/java/com/glueck/app/core/contracts/G3HealthContracts.kt). Quyền đọc theo [C02](C02_access_checker.md) và phiên/hồ sơ hiện tại theo [T01](T01_auth_session.md).

## Hợp đồng đọc

| API | Phạm vi đọc C02 | Dữ liệu trả về |
|---|---|---|
| `VisitSummaryProvider.visitSummary(profileId, visitId)` | `VISITS_REPORTS + READ` | `VisitSummary` gồm hồ sơ, ID lần khám, tiêu đề, giờ hẹn, giờ ghi nhận và revision. ID lần khám được tra trong đúng hồ sơ yêu cầu. |
| `HealthTimelineQuery.healthTimeline(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis)` | `HEALTH_TRACKING + READ` | `HealthTimelineSnapshot` chứa hồ sơ, khoảng truy vấn và các bản ghi đã được phép đọc. Mỗi bản ghi có `SourceRef`, thời điểm diễn ra/ghi nhận, nhãn, giá trị nguyên văn và đơn vị nếu có. |

Thời gian là UTC epoch milliseconds. Khoảng truy vấn bao gồm cận đầu và loại trừ cận cuối. Bản ghi mới nhất đứng trước. Khi trùng thời điểm, sắp theo ID nguồn. Kết quả rỗng và khoảng có hai cận bằng nhau trả danh sách rỗng. Khoảng đảo cận hoặc ID rỗng trả `ContractError.Conflict`. Lần khám thiếu trả `NotFound` sau khi xác minh quyền.

API lấy tài khoản từ `AuthRepository` và dùng `AccessChecker` cho đúng scope của từng lời gọi. Thiếu phiên trả `Unauthenticated`. Hồ sơ ngoài ngữ cảnh đang xem hoặc ngoài quyền trả `Forbidden`. Lỗi hết hạn từ C02 được giữ nguyên là `Expired`. Quyền đọc lần khám và nhật ký được xác minh riêng. `VisitSummary` chỉ giữ metadata lần khám. Người tạo báo cáo phải chọn dữ liệu theo scope và kiểm lại quyền khi xuất/chia sẻ. `PrivateNote` nằm ngoài DTO.

## Tham chiếu đính kèm C25

- `ChatThreadAttachment.Document(docId)` giữ ID tài liệu của [C01](C01_profile_document.md). Khi mở, gọi `DocumentRepository` với phiên hiện tại để xác minh quyền và đọc nội dung.
- `ChatThreadAttachment.Location(shareId)` giữ ID phiên chia sẻ của C24. Khi mở, dùng `LocationShareContract` để kiểm tra quyền đọc và hiệu lực phiên.
- Cả hai ID là tham chiếu có kiểu và phải khác rỗng. Khi đưa thẻ vào kênh, C25 phải kiểm tra quyền của người nhận theo đặc tả kênh. Thẻ không cấp quyền mới, không chứa URL tải công khai, nội dung hồ sơ, hay tọa độ trực tiếp. C11 tiếp tục sở hữu cuộc gọi 1–1.

## Nguồn dữ liệu hiện tại

`G3DiModule` cấp cùng một `FakeG3HealthReadApi` cho hai interface trong `FAKE`. Fixture dùng hồ sơ demo `profile-self-001` của T01/C02 và lần khám `visit-01`. `EMULATOR` và `FIREBASE` trả lỗi nguồn chưa cấu hình. API xuất PDF, Room/Firestore thật và tích hợp gọi hoặc mở bản đồ được triển khai ở các issue tương ứng.

[Kiểm thử hợp đồng Fake](../../app/src/test/java/com/glueck/app/features/g3_tracking_chat/data/FakeG3HealthReadApiTest.kt) dùng fixture thời gian cố định cùng Fake T01/C02 để xác minh phân quyền, lọc theo thời gian, thứ tự và tham chiếu C25.
