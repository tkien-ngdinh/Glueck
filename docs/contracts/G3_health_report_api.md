# G3 Health Report API (C06 / C07 / C25)

**Chủ sở hữu** — G3 (Kiên). **Nơi dùng** — G3 (S06, S07, S25), G5 (C12/C14) và G1 (C19).

Kotlin SSOT: [G3HealthContracts.kt](../../app/src/main/java/com/glueck/app/core/contracts/G3HealthContracts.kt). Quyền đọc theo [C02](C02_access_checker.md) và phiên/hồ sơ hiện tại theo [T01](T01_auth_session.md).

## Hợp đồng đọc

| API | Phạm vi đọc C02 | Dữ liệu trả về |
|---|---|---|
| `VisitSummaryProvider.visitSummary(profileId, visitId)` | `VISITS_REPORTS + READ` | `VisitSummary` gồm hồ sơ, ID lần khám, tiêu đề, giờ hẹn, giờ ghi nhận và revision. ID lần khám được tra trong đúng hồ sơ yêu cầu. |
| `HealthTimelineQuery.healthTimeline(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis)` | `HEALTH_TRACKING + READ` | `HealthTimelineSnapshot` chứa hồ sơ, khoảng truy vấn, `revision`, `updatedAtEpochMillis` và các bản ghi đã được phép đọc. Mỗi bản ghi có `SourceRef`, thời điểm diễn ra/ghi nhận, nhãn, giá trị nguyên văn và đơn vị nếu có. |
| `ShortReportRenderer.renderCompactPdf(request)` | `purpose.requiredScope + EXPORT_REPORT` & từng `section.scope + READ` | `RenderedPdfReport` chứa `pdfBytes` (`application/pdf`), `fileName`, `pageCount`, `checksumSha256`, `includedScopes` và `excludedPrivateNotes = true`. |

Thời gian là UTC epoch milliseconds. Khoảng truy vấn bao gồm cận đầu và loại trừ cận cuối. Bản ghi mới nhất đứng trước. Khi trùng thời điểm, sắp theo ID nguồn tăng dần. Khoảng có hai cận bằng nhau trả danh sách rỗng.

`revision` và `updatedAtEpochMillis` mô tả phiên bản và lần cập nhật gần nhất của timeline theo hồ sơ, độc lập với khoảng truy vấn. Một bản ghi nằm ngoài khoảng vẫn có thể làm revision thay đổi. Khi nguồn có hỗ trợ revision, revision tăng khi bản ghi được thêm, sửa hoặc xóa. Consumer có thể so sánh revision của cùng hồ sơ để yêu cầu rà lại dữ liệu. Metadata là `null` khi nguồn chưa cung cấp giá trị tương ứng.

### Thứ tự kiểm tra

1. Lấy phiên từ `AuthRepository`. Thiếu phiên hoặc UID rỗng trả `Unauthenticated`.
2. `profileId` rỗng trả `Conflict`. Hồ sơ khác `activeProfileId` trả `Forbidden`.
3. Dùng `AccessChecker` kiểm tra đúng scope của từng API. Lỗi từ C02, gồm `Expired`, được trả nguyên trạng. Sau khi được cấp quyền, đọc lại phiên để phát hiện đăng xuất, đổi tài khoản hoặc đổi hồ sơ trong lúc chờ.
4. `visitId` rỗng hoặc khoảng thời gian đảo cận trả `Conflict`. Lần khám thiếu trên hồ sơ đã xác minh quyền trả `NotFound`.

`VisitSummary` giữ metadata lần khám. Người tạo báo cáo phải chọn dữ liệu theo scope và kiểm lại quyền khi xuất hoặc chia sẻ. `PrivateNote` nằm ngoài DTO.

## Renderer bản ngắn dùng chung (`ShortReportRenderer` — C06 & C12)

`ShortReportRenderer` được G3 cung cấp qua Hilt ở mọi chế độ (`FAKE`, `EMULATOR`, `FIREBASE`) để dùng chung cho C06 (tóm tắt lần khám `S06`) và C12 (xuất bản ngắn Thẻ khẩn cấp `S12`, issue `#80`).

### Đầu vào (`ShortReportRequest`)

| Trường | Kiểu | Bắt buộc / Quy ước |
|---|---|---|
| `profileId` | `String` | Khác rỗng và phải trùng `activeProfileId` của phiên T01 hiện hành. |
| `purpose` | `ShortReportPurpose` | `VISIT_SUMMARY` (kiểm `VISITS_REPORTS + EXPORT_REPORT`, `allowedSectionScopes` gồm `VISITS_REPORTS`, `PROFILE_CORE`, `MEDICATION`, `HEALTH_TRACKING`, `CARE_TASKS_HANDOFF`, và **`VACCINATION`** từ C21 `#134`) hoặc `EMERGENCY_CARD` (kiểm `EMERGENCY_CARD + EXPORT_REPORT`). |
| `title` | `String` | Tiêu đề chính của bản PDF (khác rỗng). |
| `subtitle` | `String?` | Tên hiển thị hồ sơ / năm sinh / ngữ cảnh tóm tắt (tùy chọn). |
| `generatedAtEpochMillis` | `Long` | Mốc thời gian tạo bản PDF (UTC epoch millis). |
| `reviewedAtEpochMillis` | `Long?` | Thời điểm rà gần nhất (C12 `reviewedAt`, tùy chọn). |
| `isStaleSource` / `staleWarningText` | `Boolean` / `String?` | Cờ cảnh báo nguồn cũ và câu cảnh báo hiển thị đầu trang nếu `isStaleSource = true`. |
| `disclaimerText` | `String?` | Ghi chú phạm vi/loại trừ ghi chú riêng (nếu null dùng câu mặc định loại trừ `PrivateNote`). |
| `sections` | `List<ShortReportSection>` | Danh sách tối thiểu 1 mục. Mỗi mục **bắt buộc** khai báo `section.scope != null` nằm trong `purpose.allowedSectionScopes`, và mọi `ShortReportLine` trong mục **bắt buộc** khai báo `sourceScope == section.scope` (không chấp nhận `null`). Renderer kiểm `CareAction.READ` trên từng `section.scope` trước **và sau** khi encode; mọi dòng thiếu `sourceScope` hoặc có `sourceScope`/tiền tố nguồn mâu thuẫn (`C01`/`G2`/`C07`/`C09`/marker `C16`) đều bị từ chối với `Conflict`. |
| `sourceRefs` | `List<String>` | Danh sách nguồn tham chiếu hoặc revision đi kèm ở chân trang. |

### Đầu ra (`RenderedPdfReport`) & Lỗi

- **Thành công (`Result.success`):** `RenderedPdfReport(fileName, mimeType = "application/pdf", pdfBytes, pageCount, checksumSha256, generatedAtEpochMillis, includedScopes, excludedPrivateNotes = true)`.
- **Thất bại (`Result.failure`):** `Unauthenticated` (chưa đăng nhập), `Forbidden` (sai `activeProfileId` hoặc thiếu quyền `EXPORT_REPORT` / `READ` trên scope đã chọn — kể cả khi bị thu hồi trong lúc encode), `Expired` (grant hết hạn), `Conflict` (`profileId`/`title` rỗng, `sections` rỗng, `section.scope == null`, `line.sourceScope == null`, scope ngoài `purpose.allowedSectionScopes` hoặc payload mâu thuẫn scope).
- **Ranh giới tin cậy & Snapshot:** `ShortReportRenderer` kiểm tra phiên T01, quyền C02 trên từng scope trước/sau encode, tính khớp `section.scope == line.sourceScope` và lọc marker C16; còn nguồn DTO đầu vào thuộc trách nhiệm consumer đọc từ API hợp lệ của từng gói (renderer không đọc `PrivateSpaceRepository`). Ở C06, trước khi gọi `DocumentRepository.addDocument`, assembler kiểm tra lại quyền C02 và đối chiếu fingerprint toàn bộ trường xuất PDF của các nguồn C01 (`profile` + `healthHistory`), G2 (`medication` + `vaccination` C21 từ `#134`), C07, C09 (đây là kiểm tra lạc quan trước lúc lưu, không phải transaction nguyên tử liên gói).

### Ví dụ gọi từ C12 (`EmergencyCardViewModel` — Issue `#80`)

```kotlin
// Inject ShortReportRenderer qua constructor Hilt trong G5
val request = ShortReportRequest(
    profileId = card.profileId,
    purpose = ShortReportPurpose.EMERGENCY_CARD,
    title = "Thẻ thông tin khẩn cấp (ICE)",
    subtitle = "${card.displayName} · Nhóm máu ${card.bloodType}",
    generatedAtEpochMillis = System.currentTimeMillis(),
    reviewedAtEpochMillis = card.sourceUpdatedAtEpochMillis,
    isStaleSource = card.isStaleSource,
    staleWarningText = if (card.isStaleSource) "Nguồn dữ liệu đã cũ, cần rà lại trước khi sử dụng." else null,
    sections = listOfNotNull(
        if (selectedFields.includeAllergies) {
            ShortReportSection(
                heading = "Dị ứng đã biết",
                scope = CareScope.PROFILE_CORE,
                lines = card.allergies.map { ShortReportLine("Dị ứng", it, sourceScope = CareScope.PROFILE_CORE) },
                emptyPlaceholder = "Chưa khai báo dị ứng (không có nghĩa là không có).",
            )
        } else null,
        if (selectedFields.includeMedications) {
            ShortReportSection(
                heading = "Thuốc đang sử dụng",
                scope = CareScope.MEDICATION,
                lines = card.activeMedications.map { ShortReportLine("Thuốc", it, sourceScope = CareScope.MEDICATION) },
                emptyPlaceholder = "Chưa có thuốc đang dùng được xác nhận.",
            )
        } else null,
    ),
    sourceRefs = listOf("ICE-reviewed:${card.sourceUpdatedAtEpochMillis}"),
)

val rendered = shortReportRenderer.renderCompactPdf(request).getOrElse { error ->
    // Xử lý ContractError (Forbidden / Expired / Unauthenticated / Conflict)
    return
}
// rendered.pdfBytes là PDF A4 sẵn sàng lưu hoặc chia sẻ qua FileProvider
```

## Tham chiếu đính kèm C25

- `ChatThreadAttachment.Document(docId)` giữ ID tài liệu của [C01](C01_profile_document.md). Khi mở, gọi `DocumentRepository` với phiên hiện tại để xác minh quyền và đọc nội dung.
- `ChatThreadAttachment.Location(shareId)` giữ ID phiên chia sẻ của C24. Khi mở, dùng `LocationShareContract` để kiểm tra quyền đọc và hiệu lực phiên.
- Cả hai ID là tham chiếu có kiểu và phải khác rỗng. Khi đưa thẻ vào kênh, C25 phải kiểm tra quyền của người nhận theo đặc tả kênh. Thẻ không cấp quyền mới, không chứa URL tải công khai, nội dung hồ sơ, hay tọa độ trực tiếp. C11 tiếp tục sở hữu cuộc gọi 1–1.

## Nguồn dữ liệu hiện tại

`G3DiModule` cấp `FakeG3HealthReadApi` cho `VisitSummaryProvider` / `HealthTimelineQuery` trong `FAKE`, cấp `LiveVisitRepository` cho `VisitSummaryProvider` và `LiveTrackingRepository` cho `HealthTimelineQuery` trong `EMULATOR` / `FIREBASE`, và cấp `G3ShortReportRenderer` cho `ShortReportRenderer` ở cả 3 chế độ.

[Kiểm thử hợp đồng Fake](../../app/src/test/java/com/glueck/app/features/g3_tracking_chat/data/FakeG3HealthReadApiTest.kt) và bộ test C06/ShortReportRenderer xác minh phân quyền, lọc theo phạm vi/thời gian, loại trừ `PrivateNote` và tham chiếu C25.

## Ký duyệt giữa Provider & Consumers

- [x] G3 (Kiên) đã mở [PR #61](https://github.com/tkien-ngdinh/Glueck/pull/61) kèm unit test cho bản Fake.
- [x] G3 (Kiên) bổ sung `ShortReportRenderer` (`#76`) kèm tài liệu đầu vào/đầu ra và ví dụ cho C12 (`#80`).
- [ ] G5 (C12/C14) xác nhận chữ ký đọc, `ShortReportRenderer` và metadata đủ cho thẻ khẩn cấp và trợ lý.
- [ ] G1 (C19) xác nhận revision và tham chiếu nguồn đáp ứng manifest của bộ hồ sơ ngoại tuyến.
- [ ] G4 (C02) xác nhận ánh xạ scope và hành vi hết hạn khi nối nguồn thật (`#78`).
## Lưu trữ C07 và C08

- C07 lưu mỗi phiên bước thành một bản ghi `health_logs` có ID từ phiên và nguồn `SENSOR`. Retry dùng cùng ID, giá trị và thời điểm. Giá trị counter tích lũy của thiết bị được dùng để lấy chênh lệch trong phiên.
- `health_thresholds/{metric}` thuộc hồ sơ và phạm vi `HEALTH_TRACKING`. Mỗi ngưỡng giữ cận dưới/cận trên tùy chọn, người đặt và thời điểm hiệu lực. Chỉ so các số đo sau hiệu lực, đúng loại và đơn vị. Mốc thuốc đọc qua `MedicationJournalQuery`. Mốc khám đọc từ danh sách C06 theo quyền `VISITS_REPORTS`.
- `maternal_child` lưu `PREGNANCY`, `FEEDING`, `DIAPER`, `SLEEP` và `CHILD_MEASUREMENT` theo quyền `MATERNAL_CHILD`. Bản ghi mới có `revision`; dữ liệu tăng trưởng cũ bắt đầu từ revision 1. Sửa/xóa kiểm revision trong giao dịch. Xóa ghi `deleted: true`, giữ dấu xóa trên server và bỏ bản ghi khỏi các bản chiếu.
- Migration Room 1 → 2 giữ dữ liệu nhật ký và tăng trưởng, đồng thời thêm cache ngưỡng và hồ sơ mẹ/bé. Migration 2 → 3 bổ sung các cột nullable cho ghi chú, tình trạng tã và thời điểm đo. Cache tách theo tài khoản và hồ sơ. Observer chỉ đọc cache trong phiên đã qua kiểm quyền C02. Có thể đọc lại cache khi mất mạng trong observer đó. Mở phiên mới cần kiểm quyền server. Thu hồi hoặc logout dọn cache tương ứng.
- S08 lấy dữ liệu tiêm qua `VaccinationScheduleQuery` với quyền `VACCINATION × READ` riêng. DTO nghi trùng giữ cờ của C21 để consumer hiển thị và tránh đếm hai lần.
