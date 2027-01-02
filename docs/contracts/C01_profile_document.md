# Contract: Profile, Document & Timeline API (`C01`)

- **Chủ sở hữu (Provider):** `Uyên - G1`
- **Bên tiêu thụ (Consumers):** `G2 (C03, C21)`, `G3 (C06, C25)`, `G4 (C22)`, `G5 (C12)`, `G1 (C19)`
- **Issue GitHub:** `#29`
- **Vị trí Kotlin Interface:** `core/contracts/ProfileDocumentContracts.kt`
- **Trạng thái:** Hồ sơ và tài liệu trên Emulator/Firebase từ #55. #107 bổ sung bootstrap hồ sơ chính và timeline Firestore cho hồ sơ/gia đình.

---

## 1. Mục đích & Ranh giới sở hữu

- **G1 sở hữu:** `Profile`, `HealthHistory`, `MedicalDocument`, `DocumentLink` và chỉ mục timeline. Consumer không ghi thẳng vào collection/table của G1.
- `TimelineItem` chỉ giữ tham chiếu (`sourceType`, `sourceId`, `timestampUtcEpochMillis`) và một `summary` ngắn tùy chọn. Bản ghi gốc vẫn thuộc gói tạo ra nó; muốn mở chi tiết, UI điều hướng sang gói đó và gói đó tự kiểm quyền.
- Liên hệ khẩn cấp (`CareContact`) thuộc G4 theo [C02](C02_access_checker.md), không nằm trong C01.
- Chưa có trong v1: tạo hồ sơ mới (cần luồng cấp grant của C02), xóa tài liệu, `Flow` quan sát/Paging 3, UI `S01` (#49).

## 2. Interface

Inject qua Hilt. Chữ ký đầy đủ và DTO nằm trong file `.kt`.

```kotlin
interface ProfileRepository {
    suspend fun visibleProfiles(): Result<List<Profile>>
    suspend fun profile(profileId: String): Result<Profile>
    suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate): Result<Profile>
    suspend fun healthHistory(profileId: String): Result<List<HealthHistoryEntry>>
    suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?): Result<HealthHistoryEntry>
    suspend fun healthHistoryRevisions(profileId: String, entryId: String): Result<List<HealthHistoryEntry>>
}

interface DocumentRepository {
    suspend fun addDocument(request: NewDocument, content: DocumentContentSource): Result<MedicalDocument>
    suspend fun replaceContent(documentId: String, baseRevision: Long, mimeType: String, content: DocumentContentSource): Result<MedicalDocument>
    suspend fun document(documentId: String): Result<MedicalDocument>
    suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>>
    suspend fun revisions(documentId: String): Result<List<MedicalDocument>>
    suspend fun openContent(documentId: String, revision: Long? = null): Result<InputStream>
    suspend fun link(documentId: String, source: SourceRef): Result<MedicalDocument>
    suspend fun unlink(documentId: String, source: SourceRef): Result<MedicalDocument>
}

interface TimelineAdapter {
    suspend fun publish(event: TimelineEvent): Result<TimelineItem>
    suspend fun withdraw(withdrawal: TimelineWithdrawal): Result<Unit>
    suspend fun timeline(query: TimelineQuery): Result<TimelinePage>
}
```

`targetId` là `profileId`; `householdId` với `HOUSEHOLD_INVENTORY` / `SHARED_ASSETS` (giống C02); `channelId` với `CARE_CHAT`. Thời gian là epoch millis UTC.

C01 cũng khai báo `ChannelAccessChecker.canAccess(channelId, accountId, action, item)` để G3 cung cấp chính sách kênh C25.

## 3. Quyền

Actor luôn lấy từ `AuthRepository.currentSession` (T01). Quyền được kiểm tại thời điểm gọi qua `AccessChecker` (C02), riêng `CARE_CHAT` qua chính sách kênh. C01 không đòi `targetId` trùng hồ sơ đang chọn.

`addDocument` / `replaceContent` đọc xong tệp rồi **kiểm lại phiên và quyền ngay trước khi ghi**; đổi tài khoản, đăng xuất (kể cả đăng nhập lại ngay cùng tài khoản) hoặc bị thu hồi giữa chừng thì không ghi gì. Lần kiểm phiên cuối và thao tác ghi là một bước không tách rời với việc đăng xuất.

**Ngoại lệ đã biết của bản thật (#55):** một giao dịch Firestore đã rời thiết bị không thu hồi được. Đăng xuất chờ tối đa 15 giây để nó được xác nhận (hoặc bị từ chối) trước khi đóng phiên; mọi thao tác mới bị từ chối ngay từ lúc T01 bắt đầu đổi phiên. Nếu hết 15 giây (ví dụ mất mạng) mà chưa có xác nhận, phiên vẫn đóng, `CleanupReport` ghi lỗi cho `c01-pending-writes`, và giao dịch đó có thể hoàn tất sau. Các gói dùng C01 không được coi "đăng xuất xong" là đã chắc chắn không còn lệnh ghi nào đang bay khi báo cáo dọn dẹp có lỗi.

| Thao tác | Quyền cần có |
|---|---|
| Đọc / sửa hồ sơ và tiền sử | `PROFILE_CORE` × `READ` / `WRITE` |
| Đọc, liệt kê, mở tệp | `scope` của tài liệu × `READ` |
| Thêm, thay nội dung, gắn/gỡ liên kết | `scope` của tài liệu × `WRITE` |
| Đẩy / gỡ timeline | `scope` của sự kiện × `WRITE`. Riêng `MEDICATION_INTAKE` chấp nhận thêm `CONFIRM_INTAKE` |
| Đọc timeline | Chỉ trả mục thuộc các `scope` actor được `READ`, kể cả `summary` |

### Loại tài liệu và scope hợp lệ

| Gói / luồng | `DocumentType` | `scope` |
|---|---|---|
| G2 · C03 ảnh đơn | `PRESCRIPTION` | `MEDICATION` |
| G2 · C03/C05 ảnh hóa đơn | `PURCHASE_RECEIPT` | `MEDICATION` hoặc `HOUSEHOLD_INVENTORY` |
| G2 · C21 chứng từ tiêm | `VACCINATION_CERTIFICATE` | `VACCINATION` |
| G3 · C06 ghi chép / PDF khám | `VISIT_NOTE`, `VISIT_REPORT_PDF` | `VISITS_REPORTS` |
| G3 · C25 ảnh, video, thoại trong chat | `CHAT_MEDIA` | `CARE_CHAT` |
| G4 · C22 ảnh thiết bị | `ASSET_CONDITION_PHOTO` | `SHARED_ASSETS` |
| Khác | `OTHER` | `PROFILE_CORE` |

### Chat media (`CARE_CHAT`)

- `targetId` là `channelId`, kể cả kênh gia đình hoặc 1–1 không gắn hồ sơ.
- Mọi thao tác đòi người gọi **đang là thành viên kênh đó**. Người ngoài kênh và người đã rời kênh (kể cả người đã gửi tệp) nhận `Forbidden`.
- `ChannelAccessChecker` được hỏi theo từng thao tác và từng tệp / mục (`ChannelItemRef`):

| Thao tác | Câu hỏi cho checker | Quy tắc G3 phải bảo đảm |
|---|---|---|
| Liệt kê kênh | `READ`, `item = null` | Là thành viên |
| Thêm tệp, đẩy mục mới | `WRITE`, `item = null` | Có quyền gửi trong kênh |
| Xem, mở tệp, đọc timeline | `READ` + item | Mặc định chỉ từ lần gia nhập **hiện tại**, tính theo lúc **tin được gửi**, áp dụng cả cho người tạo; tệp chưa gửi chỉ người tải thấy |
| Thay, gắn, gỡ tệp; sửa, gỡ mục | `WRITE` + item | Quản trị kênh, hoặc người tạo còn đọc được mục đó; đều phải còn quyền ghi |

- Grant `CARE_CHAT` của C02 không tự mở được kênh. Điều kiện theo đợt của kênh chăm sóc do bản thực thi của G3 xét.

### Đợt hỗ trợ (`engagementId`)

Tài liệu và sự kiện thuộc một đợt C10 phải ghi `engagementId`; giá trị này giữ nguyên qua các revision tài liệu.

| Bản ghi | Đọc | Ghi |
|---|---|---|
| Có `engagementId` | Grant đúng đợt đó, hoặc grant **không gắn đợt nào** (và không phải `EXTERNAL_HELPER`) | Như cột đọc, với action ghi |
| Không có `engagementId` (dùng chung của hồ sơ) | Mọi grant còn hiệu lực có đúng scope, kể cả grant theo đợt | Chỉ grant không gắn đợt; grant theo đợt và `EXTERNAL_HELPER` bị từ chối |

Grant còn hiệu lực ở đợt B không mở được bản ghi của đợt A, bất kể vai trò.

`SourceType` giới hạn tương tự cho timeline (xem enum). Liên kết tài liệu (`link`) không giới hạn loại nguồn vì nó không cấp thêm quyền.

### Không phát URL công khai

DTO không có URL hay đường dẫn Storage. Tệp chỉ đọc qua `openContent`, kiểm quyền mỗi lần mở. Bản `EMULATOR` (#55) tải qua SDK có Auth + Storage Rules; bản `FIREBASE` (#130) tải qua proxy của Render có Firebase ID token, **không** dùng `getDownloadUrl()` (token bearer dài hạn). Phần đã tải về máy không thể thu hồi từ xa; consumer lưu tạm phải tự dọn khi nhận `AccessChangedEvent` hoặc khi đăng xuất (`SessionCleanupRegistry`).

## 4. Revision, idempotency và lỗi

- `addDocument`: consumer tự sinh `documentId` ổn định và giữ nguyên khi retry. Cùng request + cùng nội dung → trả bản đã lưu; khác → `Conflict`. `DocumentContentSource.open()` phải trả stream mới mỗi lần.
- Trạng thái tải lên của revision đầu tiên đi qua cùng các bước kiểm tra như revision tiếp theo. Khi chưa có revision cũ, Firebase Rules kiểm trực tiếp metadata và trạng thái của revision đầu tiên. Ca hồi quy từ #74 nằm trong bộ kiểm thử C01.
- `replaceContent`, `updateProfile`, `saveHealthHistory`: truyền `baseRevision`. Lệch → `Conflict(serverRevision)`. Revision cũ vẫn đọc được. `replaceContent` và `saveHealthHistory` gửi lại y hệt sau khi đã thành công sẽ không tạo thêm revision; `updateProfile` gửi lại sẽ trả `Conflict`.
- Tiền sử `FROM_DOCUMENT` lưu `DocumentRevisionRef(documentId, revision)`: đúng bản đã dùng làm bằng chứng, thuộc cùng hồ sơ và người ghi đọc được. Mở lại bằng `openContent(documentId, revision)`.
- `link` / `unlink` idempotent, không đổi revision. `unlink` không bao giờ xóa tệp.
- `publish`: mỗi (`targetId`, `SourceRef`) có một mục. `sourceRevision` lớn hơn → thay; gửi lại y hệt → giữ nguyên; còn lại → `Conflict`.
- Nguồn bị hủy → `withdraw` kèm `sourceRevision`. Lệnh gỡ cũ hơn mục đang có → `Conflict`, không xóa. Mốc gỡ được giữ lại, nên `publish` có revision nhỏ hơn hoặc bằng mốc → `Conflict`, kể cả khi lệnh gỡ đến trước lần đẩy đầu tiên.
- S01 ghi lại (tài khoản, hồ sơ, loại nguồn, ID, revision) trước khi lưu tài liệu hoặc tiền sử. `publish` lỗi thì lần tải S01 sau (kể cả sau khi mở lại app) chỉ đẩy lại sự kiện từ bản đã lưu, không tạo bản nguồn mới. Tài liệu chỉ được đẩy khi revision đã `AVAILABLE`; bản `UPLOADING`/`FAILED` giữ dấu chờ, chọn lại đúng tệp đó thì tải tiếp với cùng `documentId`.
- `TimelineItem.createdByAccountId` là người đẩy lần đầu, giữ nguyên qua các revision, kể cả sau khi gỡ rồi đẩy lại; `publishedByAccountId` là người đẩy bản hiện tại.
- Timeline sắp mới nhất trước, rồi `itemId`; phân trang bằng `nextCursor`.

| Tình huống | `ContractError` |
|---|---|
| Chưa đăng nhập | `Unauthenticated` |
| Thiếu quyền, đã thu hồi, **hoặc `documentId` không tồn tại** | `Forbidden` |
| Grant hết hạn | `Expired` |
| Input trắng, tệp rỗng, scope không hợp với loại, lệch revision | `Conflict` |
| Được phép nhưng không có hồ sơ / entry / revision đó | `NotFound` |
| Không đọc được stream đầu vào | `Retryable` |
| `EMULATOR` / `FIREBASE`: timeline kênh `CARE_CHAT` | `NotFound` |
| `FIREBASE`: định dạng ngoài JPEG, PNG, WebP, HEIC, PDF, text; hoặc tệp quá 10 MB | `Conflict` |
| `FIREBASE`: bytes tải về hoặc biên nhận tải lên không khớp SHA-256 | `Retryable` |

## 5. Fake

`FakeProfileDocumentStore` (bind trong `G1DiModule`) chạy ở `DataSourceMode.FAKE`, lưu trong bộ nhớ, quyền lấy từ `FakeAccessChecker` được inject qua interface C02.

- Dữ liệu mẫu: hồ sơ `profile-self-001`, một dị ứng, đơn thuốc `doc-demo-001` và một mục timeline.
- `FakeChannelAccessChecker`: kênh mẫu `channel-demo-001` có `fake-owner-001` (quản trị); dùng `join` / `leave` / `markSent` để thử. Chưa gọi `markSent` thì tệp chỉ người tải thấy. Binding này nằm tạm ở `G1DiModule`, G3 chuyển sang gói mình khi có bản thật.
- Upload thành công ngay (`AVAILABLE`). `PENDING_UPLOAD` / `UPLOADING` / `FAILED` để dành cho bản thật, Fake không mô phỏng.
- Quyền theo seed C02: ví dụ `fake-view_only-001` đọc được đơn mẫu (có `MEDICATION`) nhưng không đọc được hồ sơ. Seed hiện chưa có grant `SHARED_ASSETS` / `HOUSEHOLD_INVENTORY` cho owner trên `household-demo-001`; G2/G4 cần `upsertGrant` khi thử luồng theo gia đình.

## Ví dụ consumer (G2 đính ảnh đơn)

```kotlin
val document = documentRepository.addDocument(
    NewDocument(documentId, profileId, CareScope.MEDICATION, DocumentType.PRESCRIPTION, title, "image/jpeg"),
) { context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException() }.getOrElse { return }

documentRepository.link(document.documentId, SourceRef(SourceType.PRESCRIPTION, prescriptionId))
timelineAdapter.publish(
    TimelineEvent(
        targetId = profileId,
        scope = CareScope.MEDICATION,
        source = SourceRef(SourceType.PRESCRIPTION, prescriptionId),
        sourceRevision = prescriptionRevision,
        timestampUtcEpochMillis = confirmedAt,
        summary = "Lưu đơn thuốc",
    ),
)
```

## 5b. Bản thật (EMULATOR / FIREBASE, #55)

`FirestoreProfileDocumentRepository` (`ProfileRepository` + `DocumentRepository`) và `FirestoreTimelineAdapter` được bind trong `G1DiModule`.

- `ProfileRepository.ensurePrimaryProfile(displayName)` tìm hồ sơ do UID sở hữu. Nếu chưa có, dùng ID ổn định và tạo hồ sơ bằng giao dịch. Grant OWNER C02 được tạo sau khi hồ sơ lưu thành công. Retry tìm cùng hồ sơ và tiếp tục tạo grant nếu lần trước bị gián đoạn.
- Timeline ghi metadata vào `profiles/{id}/timeline/{itemId}` hoặc `households/{id}/timeline/{itemId}`. ID ổn định theo loại và ID nguồn. Gỡ sự kiện giữ revision và dấu `withdrawn`, xóa timestamp và summary. S01 đọc từ server và truy vấn theo scope đã cấp quyền. Sự kiện kênh chat chờ C25 cung cấp quyền thành viên và lịch sử.

- Firestore: `profiles/{id}`, `profiles/{id}/health_history/{entryId}` (mọi revision trong `revisions`), `profiles/{id}/documents/{documentId}` (metadata + revision), `document_index/{documentId}` (tra `documentId` → hồ sơ + scope). Storage: `profiles/{id}/document_files/{documentId}@{revision}`.
- Hai lớp kiểm quyền: client (C02 `AccessChecker`, gồm quy tắc `engagementId`) và Rules theo **scope của chính tài liệu**. `PROFILE_CORE` không còn mở mọi tài liệu. Liệt kê chạy từng scope actor được `READ` vì Rules chỉ chứng minh được truy vấn đã ghim scope.
- Tải lên: ghi metadata `UPLOADING` → đẩy byte → `AVAILABLE`; lỗi → `FAILED`, gửi lại đúng request sẽ tiếp tục. `openContent` đọc qua SDK (không `getDownloadUrl()`), đối chiếu SHA-256, không khớp → `Retryable`.
- Phiên: handler `c01-pending-writes` tăng thế hệ phiên; ghi dở bị bỏ khi đăng xuất/đổi tài khoản (kể cả đăng nhập lại cùng tài khoản). Server vẫn từ chối vì token đã mất.
- MIME nhận: `image/*`, `application/pdf`, `text/plain`; tối đa 10 MiB; `documentId` khớp `[A-Za-z0-9_-]{1,100}`.
- Liệt kê tài liệu: mỗi truy vấn ghim `scope` và `engagementId` (grant theo đợt hỏi đợt của mình và phần dùng chung; grant không gắn đợt hỏi theo `scope`; `EXTERNAL_HELPER` không gắn đợt chỉ hỏi phần dùng chung). Metadata lưu `ownerAccountId` (Rules buộc bằng chủ hồ sơ) nên Storage Rules chỉ đọc 2 tài liệu Firestore (metadata + grant của người gọi). `document_index` phải khớp metadata trong cùng giao dịch.
- Rules cũng áp bảng quyền theo đợt (`engagementId`) cho metadata, `document_index` và byte; `engagementId` bất biến. Revision cũ của tài liệu và tiền sử được giữ nguyên ở backend; chỉ revision mới nhất đổi trạng thái tải (`UPLOADING` → `AVAILABLE`/`FAILED`).
- Gửi lại sau khi byte đã lưu mà metadata chưa xong: nếu object hiện có khớp SHA-256 thì chỉ hoàn tất metadata, không ghi đè; không khớp → `Retryable`.
- Đổi phiên giữa chừng: T01 đánh dấu "đang đổi phiên" (`SessionCleanupRegistry.duringTransition`) **trước** khi chạy dọn dẹp; từ lúc đó C01 từ chối mọi thao tác mới (`Forbidden`) ngay từ đầu `guarded`, trước cả khi gọi AccessChecker hay lấy giờ máy chủ. Handler của C01 hủy việc đang chạy (kể cả `UploadTask`, đợi task dừng hẳn), rồi **đợi các lệnh ghi đã gửi đi được xác nhận** (tối đa 15 giây) trước khi T01 đóng phiên Firebase; mỗi giao dịch Firestore còn kiểm lại phiên ngay trong bước ghi. Không ghi bù `FAILED` sau khi phiên đã đóng. Khe hở còn lại: nếu hết 15 giây (ví dụ mất mạng) mà lệnh ghi chưa được xác nhận thì handler `c01-pending-writes` **báo lỗi trong `CleanupReport`** (hiện ở `lastCleanup`, không báo "sạch"); T01 vẫn đóng phiên vì đăng xuất không được treo, và lệnh đó có thể đến server sau đó (SDK không thu hồi được); server từ chối mọi lệnh sau đó vì token đã mất.
- Thay tệp khi revision trước còn `UPLOADING`: trả `Busy`; quá 10 phút coi là bỏ dở, đánh dấu `FAILED` rồi mới thêm revision mới. Rules cũng không cho thêm revision khi revision trước còn `UPLOADING`.
- **Bytes ở `FIREBASE` (#130):** `RenderSupabaseDocumentRemote` gửi qua `POST /storage/upload` và đọc qua `POST /storage/download` (`mode: "proxy"`) của Render; bucket Supabase để riêng tư, app không giữ khóa Supabase. Metadata vẫn ở Firestore. ID tệp là `c01.{documentId}@{revision}`; khi một lần tải dở giữ chỗ ID đó, app dùng `.r1`, `.r2`. Gặp `502 STORAGE_UPSTREAM_ERROR`, app chuyển ID ngay, không gửi lại ID cũ. SHA-256 được so ở cả lúc gửi và lúc mở.
- **Đủ 7 phạm vi (#130):** tài liệu nằm ở `profiles|households|care_chat_channels/{targetId}/documents/{documentId}`, và `document_index` ghi `scope` cùng `targetId`. `CARE_CHAT` xét qua `ChannelAccessChecker` và Rules theo thành viên kênh. `documents()` của một kênh chỉ trả tệp do chính actor tạo; người khác mở tệp bằng `documentId` sau khi tin nhắn được công bố.
- **Giới hạn của #130:** ở `EMULATOR`, `storage.rules` chưa mở đường dẫn hộ gia đình và kênh chat nên bytes của ba phạm vi mới chỉ chạy với `FIREBASE`. Chưa có mã nào ghi `published_sources`, nên thành viên khác chưa mở được tệp chat cho tới khi C25 công bố nguồn. Server không trả bytes của tài liệu dùng chung cho grant gắn đợt hoặc `EXTERNAL_HELPER`.
- Giới hạn đã biết: bộ nhớ đệm đĩa của Firestore không bị xóa khi đăng xuất (mọi lần đọc dùng `Source.SERVER`); Rules Storage không chặn tuyệt đối việc ghi đè một revision (chặn bằng checksum khi đọc).

## 6. Điểm cần consumer xác nhận

- **G2 (Tân):** loại và scope cho ảnh đơn, hóa đơn, chứng từ tiêm đã đủ chưa?
- **G3 (Kiên):** `targetId = channelId` và các quy tắc của `ChannelAccessChecker` đã đủ cho C25 chưa?
- **G4 (Quỳnh):** xác nhận bảng quyền theo đợt ở mục 3, nhất là việc grant theo đợt đọc được nhưng không ghi được bản ghi dùng chung; và `CARE_CHAT` xét theo chính sách kênh thay vì `AccessChecker`.
- **G5 (Diệp):** C12 dùng `revision` của hồ sơ/tiền sử và C19 dùng `checksumSha256`, `sizeBytes`, `revision` của tài liệu — đã đủ chưa?

## 7. Ký duyệt

- [ ] Provider mở PR kèm unit test cho Fake
- [ ] Reviewer `@tkien-ngdinh` duyệt (kiêm consumer G3)
- [ ] Consumer G2, G4, G5 xác nhận chữ ký đủ dùng

## 8. Cập nhật MIME & giới hạn dung lượng cho `CARE_CHAT` (`#134`)

- Riêng `CareScope.CARE_CHAT`, `DocumentRepository` và `RenderSupabaseDocumentRemote` chấp nhận thêm `video/mp4` (tối đa **20 MiB**) và `audio/mp4`, `audio/m4a`, `audio/aac` (tối đa **5 MiB** trên luồng C25). Các scope khác giữ nguyên allowlist ảnh/PDF/text và giới hạn **10 MiB**.
- Khi `storageCore.ts` tra `care_chat_channels/{channelId}/published_sources/DOCUMENT:{documentId}`, server tự chuẩn hóa bỏ tiền tố `c01.` và hậu tố `@<revision>(.r<slot>)?` từ `objectId` của `RenderSupabaseDocumentRemote`.
