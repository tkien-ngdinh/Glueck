# Contract: LocalReminderScheduler (`T02a`)

- **Chủ sở hữu (Provider):** Trần Lê Xuân Tân · G2
- **Bên tiêu thụ (Consumers):** G2 (C04/C17/C21), G3, G4, G5 (C13)
- **Issue GitHub:** #30 — [tkien-ngdinh/Glueck#30](https://github.com/tkien-ngdinh/Glueck/issues/30)
- **Vị trí Kotlin Interface:** [LocalReminderScheduler.kt](../../app/src/main/java/com/glueck/app/core/contracts/LocalReminderScheduler.kt)
- **Trạng thái:** [x] Đề xuất chữ ký (chờ review liên gói) · [x] Bản Fake · [ ] Bản AlarmManager thật · [ ] Bản Emulator/Firebase

---

## 1. Mục đích & Ranh giới sở hữu

T02a quản lý đăng ký nhắc cục bộ trên **một thiết bị**, độc lập UI và các gói tiêu thụ.
G2 sở hữu implementation/binding; mỗi miền sở hữu lịch nghiệp vụ, occurrence, quyền và kết quả thực hiện của mình.
`scheduleId`, `occurrenceId`, `sourceId` là ID opaque, không phải route UI, thông tin thuốc hay call state.
Consumer phải namespace `scheduleId` theo miền/hồ sơ và bảo đảm `occurrenceId` duy nhất trên thiết bị.
Không ghi thẳng vào state của scheduler; không suy ra đã uống thuốc/đã tiêm từ việc đặt hoặc phát nhắc.

Phạm vi #30: contract, FAKE có trạng thái, binding Hilt, receiver khung, unit test.
Không triển khai notification/action UI, AlarmManager thật, Room/Firestore, Worker đồng bộ, C17 ChangeSet hay #31/#37.

### 1.1 AlarmManager và WorkManager

- Adapter thật về sau dùng **AlarmManager** để đăng ký/hủy nhắc; khi được phép mới dùng exact alarm.
  Identity của alarm phải ổn định theo `occurrenceId`, tránh PendingIntent trùng hoặc tồn tại alarm cũ sau update.
- **WorkManager** phục vụ sync/unique work và retry đối soát từ nguồn lịch đã commit.
  Thời điểm Worker chạy không phải thời điểm nhắc chính xác. #30 không thêm Worker hay dependency WorkManager.
- C17 commit phiên bản lịch trên server chưa chứng minh thiết bị đã đối soát. Chỉ báo hoàn tất ở mức backend đã thực thi;
  kết quả `isSimulated = true` chưa xác nhận alarm hệ thống.

## 2. Kotlin Interface & DTO

Chữ ký dưới đây khớp contract Kotlin; `StateFlow` chỉ cung cấp quan sát, không cho consumer ghi state.

```kotlin
interface LocalReminderScheduler {
    val scheduledReminders: StateFlow<List<ScheduledReminder>>

    suspend fun schedule(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder>

    suspend fun update(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder>

    suspend fun cancel(scheduleId: String, scheduleVersion: Long, occurrenceId: String): Result<Unit>
    suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult>
    fun hasExactAlarmPermission(): Boolean
}

data class ReminderOccurrence(
    val occurrenceId: String,
    val triggerAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val sourceId: String,
)

data class ReminderScheduleSnapshot(
    val scheduleId: String,
    val scheduleVersion: Long,
    val reminders: List<ReminderOccurrence>,
)

enum class ReminderTiming { EXACT, INEXACT }

data class ScheduledReminder(
    val scheduleId: String,
    val scheduleVersion: Long,
    val reminder: ReminderOccurrence,
    val timing: ReminderTiming,
    val isSimulated: Boolean,
)

data class ReminderReconcileResult(
    val scheduleId: String,
    val scheduleVersion: Long,
    val scheduledCount: Int,
    val cancelledCount: Int,
    val skippedPastCount: Int,
    val isSimulated: Boolean,
)

interface LocalReminderScheduleSource {
    suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>>
}
```

### 2.1 Dữ liệu thời gian và phiên bản

- Thời gian là **UTC epoch milliseconds**, không dùng `LocalDateTime` hay `java.time` để tránh yêu cầu desugaring/API 26.
  Clock được truyền vào FAKE; mặc định dùng `System.currentTimeMillis`.
- ID không được blank; `scheduleVersion >= 1`; `triggerAtEpochMillis > 0` và `expiresAtEpochMillis > triggerAtEpochMillis`.
- Đây là lịch one-shot đã được miền khai triển thành occurrence, không phải biểu thức lặp.
  Đổi timezone không tự tính lại giờ địa phương từ timestamp; miền phải cung cấp snapshot mới nếu lịch theo giờ địa phương thay đổi.
- Phiên bản tăng đơn điệu **trong từng `scheduleId`**, không so sánh giữa hai lịch.
  Caller cấp version, scheduler không tự tăng. `schedule/update/cancel` là delta và giữ các occurrence khác của cùng lịch.
  Delta có version mới nâng watermark của cả lịch; tất cả đăng ký còn lại mang version hiện hành.
  Caller phải tuần tự hóa transaction miền và các delta; ưu tiên snapshot đầy đủ cho C17.

### 2.2 Nguồn đối soát

`reconcile(scheduleVersion)` được cụ thể hóa thành **`reconcile(snapshot)`**, luôn có ID lịch, version và **toàn bộ tập occurrence mong muốn của lịch đó**.
Không nhận version trần rồi tự đoán lịch, không coi snapshot là delta. Snapshot rỗng hủy toàn bộ đăng ký của lịch và giữ watermark.
Các lịch khác không bị thay thế. Caller phải đưa cả những occurrence giữ nguyên vào snapshot mới.

Receiver đọc `LocalReminderScheduleSource.currentSchedules()` qua DI rồi gọi cùng API này.
Trong #30, source và scheduler được bind vào **cùng một singleton FakeLocalReminderScheduler**:
source là snapshot mong muốn cuối cùng đã chấp nhận qua schedule/update/cancel/reconcile, không phải một bộ fixture rời rạc.
Không có seed tự đặt alarm khi khởi động app. Muốn thử, gọi API bằng dữ liệu giả.
Source giữ cả occurrence đã qua giờ và lịch rỗng để chống rollback; không xóa lịch sử y tế vì scheduler không sở hữu lịch sử đó.

Khi tích hợp thật, source cần đọc nhanh snapshot local bền vững do miền đã commit (cùng transaction/outbox phù hợp T03).
Lỗi/không có nguồn **không được giả thành snapshot rỗng** để hủy nhắc. Không truy cập mạng trong receiver.
Nếu version mới xuất hiện giữa lúc đọc source và reconcile thì watermark từ chối bản cũ bằng `Conflict`; không phục hồi lịch cũ.

## 3. Quy tắc quyền, Idempotency & Mã lỗi

### 3.1 Quyền và lỗi

Contract dùng `Result<T>` như AuthRepository, với failure là `ContractError` hiện có; không thêm mã lỗi chung.
Chưa có AccessChecker tích hợp trong #30: caller phải kiểm quyền hồ sơ/scope/TTL trước khi gửi dữ liệu.
FAKE không chứng minh RBAC, không tin role hay permission cache làm quyền ghi nghiệp vụ.

| Trường hợp | Kết quả |
|---|---|
| ID blank, version < 1, interval sai, trùng ID trong snapshot | `ContractError.Conflict` (input không nhất quán; chưa có InvalidArgument) |
| Version thấp hơn watermark | `Conflict(serverRevision = version hiện hành)`; không đổi state |
| Cùng version nhưng snapshot khác nội dung, hoặc cùng occurrenceId ở lịch khác | `Conflict`; không đổi state |
| `schedule` ID đã có với nội dung khác | `Conflict`; dùng `update` hoặc snapshot version mới |
| `update` ID chưa tồn tại trong lịch | `NotFound`; không tạo mới |
| `schedule/update` với trigger <= clock hiện tại | `Expired`; không tạo/cập nhật nhắc |
| Thiếu quyền exact alarm / permission check ném SecurityException | Thành công với `INEXACT`, không crash; xem 3.3 |
| Source trả lỗi | Dispatcher trả failure, không chạy reconcile bằng dữ liệu rỗng |

Lỗi validation được kiểm trước mutation; reconcile sai một mục không hủy một phần lịch đang dùng.
Không bắt/swallow coroutine cancellation thành `Result.success`.

### 3.2 Idempotency và scheduleVersion

**Quy tắc chốt:** `scheduleVersion` là watermark chống lùi của từng lịch, **không phải định danh nội dung bất biến**.
Ba hàm delta là lệnh sửa rõ ràng; `reconcile` là đối soát toàn bộ trạng thái, không phải lệnh replay các delta cũ.
Bản AlarmManager thật phải giữ đúng quy tắc này như FAKE.

| API khi version bằng watermark | Nội dung được chấp nhận |
|---|---|
| `schedule` | Thêm ID chưa có; ID đã có phải giữ nguyên nội dung |
| `update` | Sửa nội dung ID đang tồn tại; không tạo ID mới |
| `cancel` | Bỏ ID nếu có; gọi lại khi ID vắng mặt vẫn thành công |
| `reconcile` | Snapshot phải khớp tập mong muốn **sau delta cuối cùng**, bỏ qua thứ tự; khác nội dung trả `Conflict` |

Ví dụ version 1: `schedule(A)` → `schedule(B)` → `update(A')` → `cancel(B)` đều hợp lệ.
Lúc này `reconcile(v1, [A'])` hợp lệ; `[A]` hoặc `[A', B]` ở v1 bị từ chối.
**Không có bảo đảm chống replay delta cũ cùng version:** ví dụ `schedule(B)` sau cancel có thể thêm B trở lại.
Caller phải tuần tự hóa các delta; không dùng cùng version cho hai transaction nghiệp vụ độc lập.
C17 nên commit thay đổi nghiệp vụ bằng **snapshot đầy đủ và version mới hơn**, rồi retry nguyên snapshot đó;
không dựng lại snapshot trước delta mới nhất ở cùng version.

- Một `occurrenceId` chỉ có tối đa một đăng ký. Mutex bảo vệ mutation trong FAKE.
- `schedule` cùng ID/nội dung lặp lại không nhân bản. `update` thay đăng ký cùng ID, lặp lại nội dung mới vẫn chỉ một.
- `cancel` ID vắng mặt thành công; vẫn giữ watermark (kể cả lịch chưa từng có nhắc) để chặn sự kiện cũ đến muộn.
- Delta có version **bằng hoặc lớn hơn** watermark được áp dụng. Nội dung delta cùng version được thay đổi qua update/cancel rõ ràng;
  do đó caller không được replay delta cũ có nội dung khác mà vẫn mong scheduler phân biệt transaction. Snapshot là đường ưu tiên khi chuyển lịch.
- Reconcile version **mới hơn** thay thế đầy đủ tập mong muốn: hủy ID bị bỏ, giữ/đổi ID còn lại và thêm ID mới.
- Reconcile version **bằng** chỉ chấp nhận cùng tập/nội dung (bỏ qua thứ tự); đối soát lại thời gian và capability hiện tại.
  Vì thế cùng version vẫn có thể bỏ nhắc đã qua giờ hoặc đổi EXACT → INEXACT khi quyền bị thu hồi.
- Version **cũ hơn** luôn conflict; không tự rollback, kể cả sau cancel hoặc snapshot rỗng.
- Khi reconcile, trigger **<= now** được bỏ khỏi đăng ký, giữ trong snapshot để retry cùng version hợp lệ.
  Không bù nhắc quá giờ, không suy missed/intake. `expiresAtEpochMillis` là hạn nguồn, không phải cam kết phát trước hạn.
- `scheduledCount`: số đăng ký hiện hành của lịch sau đối soát; `cancelledCount`: số ID trước đó đã đăng ký và nay bị loại;
  `skippedPastCount`: số mục trong snapshot có trigger <= now. Cùng version gọi lại trước khi clock/quyền đổi có cancelledCount = 0.
  Ví dụ retry snapshot có 2 nhắc tương lai vẫn trả `scheduledCount = 2`, dù không thêm ID mới nào.
- `update` có trigger đã qua trả `Expired` và giữ nguyên occurrence cũ, registration cũ và watermark;
  kết quả lỗi không tự hủy nhắc đang có. Muốn bỏ nhắc, caller phải gọi `cancel` hoặc gửi snapshot version mới loại mục đó.

### 3.3 Exact alarm, fallback và giới hạn

`AndroidExactAlarmPermission` chỉ đọc capability: API < 31 trả true; API >= 31 gọi `AlarmManager.canScheduleExactAlarms()`;
không có service hoặc SecurityException trả false. Manifest khai báo `SCHEDULE_EXACT_ALARM`, không dùng `USE_EXACT_ALARM`.
Không tự mở Settings hay xin quyền từ receiver. `hasExactAlarmPermission()` không đại diện quyền POST_NOTIFICATIONS/kênh thông báo.

FAKE dùng capability này qua DI, nhưng **chỉ mô phỏng** quyết định: có quyền → `EXACT`; thiếu quyền → `INEXACT`;
mọi đăng ký và kết quả reconcile đều có `isSimulated = true`. Test inject capability có thể đổi và clock có thể điều khiển.
FAKE không gọi `setExact*`, `set*`, PendingIntent, NotificationManager hay WorkManager.

`timing` được tính lúc commit, không tự cập nhật khi capability thay đổi.
Consumer phải gọi lại `reconcile` với snapshot local hiện hành khi quyền đổi (kể cả sau khi quay lại từ Settings).
Chưa có receiver cho `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`; đây là phần tích hợp adapter thật,
không được suy từ `timing` cũ rằng quyền hiện tại vẫn còn.

Fallback chọn nhắc không chính xác; không hứa thời điểm thực tế, có thể bị trễ do Doze/battery/OEM.
Adapter AlarmManager thật về sau phải kiểm quyền ngay trước khi đặt, xử lý cả SecurityException do quyền đổi giữa check/set,
hủy/thay alarm cũ theo identity rồi đăng ký inexact an toàn; việc đó **chưa được triển khai/kiểm chứng bởi FAKE**.
Nếu không thể bảo đảm hạn nguồn tại thời điểm phát, adapter thật phải đọc lại trạng thái nguồn và bỏ nhắc hết hạn.

### 3.4 Receiver

| Receiver | Action hợp lệ | Quyền / đăng ký |
|---|---|---|
| `BootCompletedReceiver` | `android.intent.action.BOOT_COMPLETED` | `RECEIVE_BOOT_COMPLETED`; exported=false |
| `TimeChangeReceiver` | `android.intent.action.TIME_SET`, `android.intent.action.TIMEZONE_CHANGED` | Broadcast hệ thống; exported=false |

Receiver Hilt inject runner → dispatcher → source/scheduler interfaces. Sai/null action bị bỏ qua trước `goAsync`.
Action hợp lệ dùng `goAsync`, chạy coroutine có timeout phối hợp 8 giây (tính khi coroutine bắt đầu) và `finish()` trong `finally`.
Dispatcher nhường thực thi giữa các lịch; FAKE kiểm cancellation trong vòng lặp và trước commit để không tiếp tục ghi khi đã hủy.
Timeout không phải giới hạn cứng của Android: thời gian chờ dispatcher/đoạn CPU không nhường thực thi có thể làm chậm `finish()`;
nguồn local phải nhỏ/nhanh. Deadline receiver thực tế vẫn cần test thiết bị.
Không gọi mạng, sync nền hay call state. Nếu một snapshot trả failure (kể cả `Conflict`/version cũ),
dispatcher vẫn đối soát các snapshot còn lại; mỗi lịch thành công được giữ nguyên, không rollback cả batch.
Sau vòng lặp, dispatcher trả lỗi đầu tiên và gắn các lỗi tiếp theo vào `suppressed` (không tự suppress cùng instance).
Source lỗi vẫn dừng ngay vì chưa có tập snapshot đáng tin cậy. Coroutine cancellation/timeout luôn dừng ngay và được ném lại,
kể cả cancellation được bọc trong `Result.failure`; không coi đó là lỗi lịch thông thường để tiếp tục.
Runner chỉ log thông báo lỗi chung, không log throwable, snapshot/ID/nguồn y tế.

Đây là khung xử lý nhanh bằng nguồn local. Khi cần I/O dài, phải chuyển sang unique background work ở task tích hợp,
không kéo dài receiver. Không đăng ký LOCKED_BOOT_COMPLETED/directBootAware vì chưa có nguồn device-protected.
**FAKE mất toàn bộ state khi process chết/reboot**: nguồn singleton mới rỗng, receiver không khôi phục được lịch cũ.
Không có bằng chứng alarm được tái lập sau reboot, Doze, force-stop hay timezone trên thiết bị.

## 4. Hành vi Fake Implementation

Đường dẫn: [FakeLocalReminderScheduler.kt](../../app/src/main/java/com/glueck/app/features/g2_medication/data/FakeLocalReminderScheduler.kt).
Hilt binding tại [G2DiModule.kt](../../app/src/main/java/com/glueck/app/features/g2_medication/di/G2DiModule.kt) luôn dùng FAKE cho T02a trong #30,
kể cả khi chọn Firebase Emulator cho phần khác; không trình bày đây là adapter Emulator/Firebase.
FAKE hiện cũng chưa bị chặn ở build release: chưa dùng scheduler này để phát hành tính năng nhắc thật.
Khi adapter thật sẵn sàng, thay provider và hai binding interface trong `G2DiModule`, giữ chung nguồn local bền vững;
bổ sung kiểm tra cấu hình release không dùng FAKE trong task tích hợp.

Dữ liệu test là dữ liệu tổng hợp: `g2:profile-01`, `dose-01`, `dose-02`, `fake-prescription-01`;
lịch thứ hai dùng `g3:profile-02`/`fake-visit-01` để chứng minh contract trung lập với miền. Không có dữ liệu sức khỏe thật.
Fixture clock bắt đầu ở 1.000 ms, trigger 2.000/4.000 ms, expires 3.000/5.000 ms, hoàn toàn không phụ thuộc giờ chạy test.

### 4.1 Kế hoạch và kiểm tra PowerShell

Thứ tự triển khai: (1) contract + test hành vi RED; (2) state/idempotency/version/fallback FAKE GREEN;
(3) dispatcher test + receiver/DI/Manifest; (4) chạy toàn bộ unit test, lint, assemble và rà diff.
Giữ nguyên test skeleton, thư viện và thay đổi ngoài task; không commit/push/PR.

Tại gốc repo, với JDK 21 đã cấu hình trong terminal:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*FakeLocalReminderSchedulerTest' --tests '*ReminderReconcileDispatcherTest' --console=plain
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --console=plain
git diff --check
git status --short
git diff -- app/src/main/AndroidManifest.xml app/src/main/java/com/glueck/app/core/contracts app/src/main/java/com/glueck/app/core/notification app/src/main/java/com/glueck/app/features/g2_medication docs/contracts/T02a_local_scheduler.md app/src/test
```

Nếu PowerShell thiếu `JAVA_HOME`, trỏ biến môi trường **của terminal hiện tại** tới JDK 21 đã cài rồi chạy lại;
không chép đường dẫn máy cá nhân vào Gradle/config được commit.
Lưu ý `git diff` không hiển thị nội dung file untracked; cần mở các file mới trong GitHub Desktop trước khi commit.

Các test JVM kiểm tra state/nguồn lịch, state không bị sửa qua ép kiểu, cancellation trước đối soát,
chống trùng, update/cancel, version mới/cũ/cùng version,
input lỗi, time boundary, collision giữa lịch, từ chối/thu hồi quyền và action dispatch có tác động quan sát được.
Dispatcher dùng cùng source/scheduler FAKE thật trong test, không chỉ assert hằng số hoặc tự kiểm mock.
Hạ tầng hiện có là JUnit + coroutines-test, chưa có Robolectric: test action/logic dispatcher **không phải** test lifecycle
Android `BroadcastReceiver`, delivery broadcast, API capability thật hay đăng ký alarm thật.

### 4.2 Kết quả local thực chạy (2026-11-29)

Gradle Wrapper chạy tại gốc repo trong PowerShell với JDK 21 đã cài. Lệnh chạy lại cả ba task và báo **BUILD SUCCESSFUL** với 61 task thực thi.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --console=plain --rerun-tasks --continue
```

JUnit XML mới ghi nhận **32/32 test pass**, 0 failure, 0 error, 0 skip. Tên test trong XML khớp với mã nguồn.

- `FakeLocalReminderSchedulerTest.kt` — **19/19 PASS**. Báo cáo `app/build/test-results/testDebugUnitTest/TEST-com.glueck.app.features.g2_medication.FakeLocalReminderSchedulerTest.xml`.
- `ReminderReconcileDispatcherTest.kt` — **9/9 PASS**. Báo cáo `app/build/test-results/testDebugUnitTest/TEST-com.glueck.app.core.notification.ReminderReconcileDispatcherTest.xml`.
- `GlueckSkeletonTest.kt` — **4/4 PASS**. Báo cáo `app/build/test-results/testDebugUnitTest/TEST-com.glueck.app.GlueckSkeletonTest.xml`.

| Kiểm tra | Kết quả | Bằng chứng |
|---|---|---|
| 1. `schedule` lặp cùng `occurrenceId` | PASS | `duplicateSchedule_registersOneOccurrenceAcrossRepeatedCoroutineCalls` xác nhận 10 lần gọi chỉ tạo một bản đăng ký. |
| 2. `update` nhắc hiện có | PASS | `update_replacesTimeAndVersionWithoutDuplicatingOccurrence` xác nhận gọi lại vẫn chỉ có một bản đăng ký với giờ và version mới. |
| 3. `cancel` và gọi lại | PASS | `cancel_isIdempotentAndSameVersionReconcileCannotResurrectIt` xác nhận cả hai lần hủy thành công và snapshot cũ về nội dung không khôi phục được nhắc. |
| 4. Thiếu quyền exact alarm | PASS (Fake) | `deniedExactAlarm_registersOnlySimulatedInexactFallback`, `securityExceptionFromPermission_isTreatedAsDeniedWithoutCrashing` và `permissionRevocation_sameVersionReconcileDowngradesExistingRegistration` xác nhận fallback mô phỏng `INEXACT`. |
| 5. `reconcile` phiên bản mới | PASS | `newerSnapshot_cancelsRemovedOccurrenceAndPreservesOtherSchedules` kiểm tra bỏ/thêm ID. `newerSnapshot_replacesTimeForRetainedOccurrenceAndPreservesOtherSchedules` kiểm tra cùng ID chuyển từ 2.000 ms ở version 1 sang 2.500 ms ở version 2, chỉ còn một bản đăng ký cho ID đó, lịch khác giữ nguyên và `cancelledCount = 0`. |
| 6. `reconcile` lại cùng version | PASS | `sameVersion_repeatsWithoutDuplicatesOrUnnecessaryCancellations` phát lại cùng snapshot ba lần. Sau mỗi lần, list gốc có đúng hai phần tử và hai ID riêng biệt, nội dung và giờ giữ nguyên, `cancelledCount = 0`. |
| 7. Receiver | **PASS** dispatcher/action · **NOT RUN** Android delivery/`onReceive` | Cả 9 test dispatcher chạy và pass, gồm ba action hợp lệ và các action sai/null. Manifest đóng gói xác nhận đúng ba action và hai receiver đều `exported=false`. Android giao broadcast, gọi `onReceive` và hoàn tất `goAsync` chưa được kiểm thử trên thiết bị. |
| 8. Unit test, lint và build | PASS | 32/32 test pass. Lint có 0 lỗi và 19 cảnh báo (17 về phiên bản dependency, 2 resource chưa dùng). Báo cáo `app/build/reports/lint-results-debug.html`. APK tại `app/build/outputs/apk/debug/app-debug.apk`. |
| 9. Smoke trên `emulator-5554` (API 37) | PASS (lần chạy trước) | Mở lạnh app, chạm Meds và thấy Package 2 · Medication & Vaccines. Logcat ghi nhận 0 crash và 0 ANR của app từ 16:15:42 đến 16:15:50 giờ AVD. APK build lại có cùng SHA-256 với APK đã smoke. Bằng chứng tại `app/build/reports/t02a-smoke/smoke.txt` và `app/build/reports/t02a-smoke/02-g2.xml`. |

**NOT RUN trên thiết bị** gồm kiểm tra quyền exact alarm thật, đăng ký/phát alarm thật, reboot/khôi phục sau process death, Doze, force-stop, broadcast đổi giờ/múi giờ, notification delivery/action và deadline receiver.

**GitHub Actions CI — NOT RUN.** Các kết quả trên đến từ PowerShell cục bộ và smoke test trên AVD.

### 4.3 Sửa theo review PR #40 (2026-12-03)

- Dispatcher tiếp tục sau snapshot lỗi, trả lỗi đầu tiên kèm các lỗi tiếp theo trong `suppressed` sau khi xử lý hết batch.
  Cancellation không bị gom như lỗi lịch. Test dùng scheduler FAKE thật để xác nhận lịch sau mục stale vẫn được đăng ký.
- Giữ semantics delta + watermark hiện có; bảng ở mục 3.2, KDoc và test đã chốt hành vi cùng version cho cả bốn API.
- Bổ sung test `update` đã quá giờ giữ registration/version cũ. Test từ chối quyền exact alarm vẫn assert trực tiếp
  `INEXACT`, `isSimulated = true` và danh sách registration; không chỉ kiểm `isSuccess`.
- **35/35 test JVM PASS:** dispatcher 13, scheduler 22. Biên dịch trực tiếp các source/test Kotlin bằng Kotlin 2.2.10,
  JDK 21, JUnit 4.13.2 và coroutines/core-test 1.10.2 (đúng phiên bản khai báo trong repo), không dùng Android stubs.
  Log tại `app/build/reports/pr40-review/compile.txt` và `app/build/reports/pr40-review/junit.txt` trên workspace chạy sửa.
- Lần này **chưa chạy được Gradle unit-test/lint/assemble**: wrapper không tải được Gradle 9.6.0 (`Network is unreachable`).
  Kết quả JVM trực tiếp không thay thế Android build, Hilt codegen, lint, bốn skeleton test hay smoke test AVD.
  CI trên commit sửa cần được xác nhận riêng tại tab Checks của PR; không dùng kết quả local ngày 29/11 cho commit mới.
- Không thêm `gradle/gradle-daemon-jvm.properties` hay thay dependency/cấu hình máy cá nhân.

## 5. Ký duyệt giữa Provider & Consumers

- [ ] Provider đã mở PR kèm unit test cho Fake implementation (người dùng tự quản lý GitHub Desktop).
- [ ] Các Consumer chính đã comment xác nhận chữ ký đủ cho màn hình của mình.
- [ ] Provider/Consumers duyệt semantics snapshot, namespace ID, version và fallback.

Tài liệu theo [_TEMPLATE.md](./_TEMPLATE.md), [OVERVIEW.md](./OVERVIEW.md) và [T02a/C17 trong PROPOSAL_SPEC.md](../flows/PROPOSAL_SPEC.md).
Chưa có ký duyệt liên gói; không đánh dấu issue Done chỉ dựa trên bản FAKE.
