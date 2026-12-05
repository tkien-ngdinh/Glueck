# Contract đọc thuốc và kho gia đình (G2-API)

- **Provider** · Tân, G2
- **Consumer** · C06 (G3), C12–C14 (G5), C19 (G1)
- **Issue** · [#37](https://github.com/tkien-ngdinh/Glueck/issues/37)
- **Trạng thái** · Chữ ký và Fake có thể dùng để tích hợp ở chế độ FAKE. Chờ Diệp và Quỳnh xác nhận, cùng binding dữ liệu thật và kiểm thử CI.

## Chữ ký và quyền đọc

Các interface và DTO nằm trong `core/contracts/G2MedicationContracts.kt`. G2 sở hữu dữ liệu thuốc, lịch dùng và số dư kho. Consumer inject interface qua Hilt.

| Chữ ký `suspend` | Phạm vi phải được phép đọc | Kết quả |
| --- | --- | --- |
| `MedicationSummaryProvider.currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>>` | Thuốc của đúng hồ sơ đang hoạt động trong T01 | Các mục đang dùng đã được rà soát, kèm nguồn, dữ liệu còn thiếu và lần dùng ghi nhận gần nhất nếu có |
| `MedicationSummaryProvider.upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long): Result<MedicationSnapshot<MedicationOccurrence>>` | Thuốc của đúng hồ sơ đang hoạt động trong T01 | Các lần sắp tới còn mở trong khoảng yêu cầu, có ID lần/lịch, version, nguồn và trạng thái |
| `MedicationSummaryProvider.openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long): Result<MedicationSnapshot<MedicationOccurrence>>` | Thuốc của đúng hồ sơ đang hoạt động trong T01 | Các lần còn mở trong khoảng chỉ định, gồm cả quá giờ chưa xác nhận cho C13/C14 |
| `CabinetStockQuery.stock(householdId: String): Result<CabinetStockSnapshot>` | Kho của đúng gia đình được yêu cầu | Số dư và cảnh báo theo mặt hàng và đơn vị đã đối soát |

`profileId` và `householdId` là ID đích opaque, phân biệt chữ hoa/thường. Provider lấy UID và hồ sơ hiện tại từ `AuthRepository.currentSession.value` (T01 ProfileContext). Chọn hồ sơ chỉ thiết lập ngữ cảnh. Grant kho kiểm riêng theo UID và `householdId`, kể cả khi hồ sơ đang chọn thay đổi. Hai interface chỉ nhận ID đích và mốc lịch. Role mặc định và UID do màn hình hay model cung cấp không tham gia phép kiểm.

## Hành vi dữ liệu

### Thuốc đang dùng

- `items` chỉ gồm mục đã được xác nhận đang dùng. G2 giữ các mục tạm dừng, đã ngừng, chưa rõ và bản nháp ngoài kết quả. Kết quả sắp theo `medicationId` tăng dần theo thứ tự chuỗi mặc định của Kotlin, độc lập với locale.
- `source` ghi loại khai báo hoặc đơn đã xác nhận, ID tham chiếu và giờ cập nhật nguồn. `doseText` là hướng dẫn đã ghi nhận ở hồ sơ, có thể là `null`. `activeIngredientText`, `strengthText` và `dosageForm` giữ nguyên từ nguồn, gồm cả `null` và chuỗi rỗng. `dav` có thể là `null`; khi có thì giữ ID DAV, URL và thời điểm truy xuất UTC nguyên văn từ #31. Nguồn DAV hỗ trợ nhận diện sản phẩm. Hướng dẫn dùng phải có nguồn riêng từ hồ sơ. Hoạt chất được map nguyên văn từ DAV khi có; thiếu dữ liệu vẫn là `null`, không suy từ tên thuốc và không tự kết luận tương tác hay dị ứng.
- `lastRecordedIntake` là bản ghi dùng thuốc hợp lệ gần nhất theo giờ ghi nhận của mục đang dùng, với nguồn tự khai hoặc người chăm sóc khai. `reportedTakenAtEpochMillis` có thể vắng nếu người khai chưa cho biết giờ dùng. `lastRecordedIntake = null` nghĩa là chưa có bản ghi. Thời gian lên lịch và nhắc T02a không xác nhận việc đã dùng.

### Lần dùng sắp tới

- Chỉ lấy occurrence của thuốc đang dùng, thuộc version hiện hành của lịch, có trạng thái `SCHEDULED` hoặc `SNOOZED`. Lần đã ghi nhận, đã hủy hoặc thuộc lịch cũ nằm ngoài cả hai API. Quá giờ chỉ phản ánh thời gian chưa có phản hồi, không có nghĩa là đã uống hoặc đã bỏ thuốc. `occurrenceId` là khóa ổn định để C13 khử thẻ trùng và C14 xác định mục tiêu.
- `upcomingIntakes` giữ cửa sổ `[now, untilExclusiveEpochMillis)` theo `dueAtEpochMillis`; không gồm các lần đã quá giờ. Provider lấy `now` một lần cho mỗi truy vấn.
- `openIntakes` dùng cửa sổ `[fromInclusiveEpochMillis, untilExclusiveEpochMillis)` theo `dueAtEpochMillis`, không tự nâng mốc đầu thành `now`. C13/C14 truyền đầu ngày đến cuối ngày hoặc khoảng cần rà để giữ cả các lần quá giờ còn `SCHEDULED`/`SNOOZED`. Ví dụ lúc 08:05, liều 08:00 chưa xác nhận vẫn có trong `openIntakes` của ngày; `upcomingIntakes` chỉ lấy từ 08:05 trở đi. Chỉ đọc danh sách không thay trạng thái và không ghi kết quả dùng thuốc.
- Cả hai API sắp tăng dần theo `dueAtEpochMillis`, rồi `occurrenceId` theo thứ tự chuỗi mặc định của Kotlin. Nếu mốc cuối bằng hoặc trước mốc đầu, trả danh sách rỗng sau khi kiểm tra phiên/quyền; khoảng rỗng không bỏ qua kiểm quyền.
- `scheduledAtEpochMillis` giữ giờ đặt ban đầu. `dueAtEpochMillis` bằng giờ đặt ở trạng thái `SCHEDULED` và là giờ nhắc sau hoãn ở trạng thái `SNOOZED`. Trường `scheduleZoneId` là múi giờ IANA của lịch, ví dụ `Asia/Ho_Chi_Minh`. Tất cả trường hậu tố `EpochMillis` dùng mili giây từ Unix epoch UTC. Consumer trình bày theo múi giờ phù hợp và đổi ranh giới ngày địa phương thành epoch khi lọc. Đổi múi giờ thiết bị không làm contract tự tính lại occurrence.
- `revision` là phiên bản bản chiếu G2 trong phạm vi hồ sơ. G2 cập nhật revision và `updatedAtEpochMillis` khi nguồn, nội dung thuốc, lần ghi nhận hoặc occurrence đổi. Kết quả theo cửa sổ cũng có thể đổi khi thời gian trôi qua. Hai lượt đọc riêng có thể thấy revision khác nhau. `updatedAtEpochMillis` là thời điểm nguồn cập nhật. C12 tự lưu `reviewedAt` khi người dùng rà thẻ và so revision khi mở lại.

### Kho gia đình

- Kết quả xếp theo `stockId` tăng dần theo thứ tự chuỗi mặc định của Kotlin. Mỗi dòng là số dư khả dụng đã đối soát trong một đơn vị kho. Số lượng và ngưỡng dùng `BigDecimal` không âm, cùng đơn vị, so theo giá trị số. G2 chuẩn bị số dư từ dữ liệu kho đã chốt, loại phần không khả dụng như lô hết hạn hoặc giao dịch chờ đối soát. Không tự quy đổi hộp/vỉ/viên, trộn đơn vị hay suy ngày đủ thuốc.
- Thiếu lượng, lượng âm hoặc thiếu đơn vị → `UNKNOWN`. Lượng bằng 0 với đơn vị xác định → `OUT_OF_STOCK`. Lượng dương và có ngưỡng: nhỏ hơn hoặc bằng ngưỡng → `LOW`, lớn hơn ngưỡng → `IN_STOCK`. Lượng dương thiếu ngưỡng hoặc có ngưỡng âm → `UNKNOWN`. Không biến dữ liệu lỗi thành cảnh báo thiếu thuốc hợp lệ. Consumer lọc `LOW` và `OUT_OF_STOCK` để lấy cảnh báo thiếu.
- DTO kho chỉ gồm hàng và số dư, không chứa hồ sơ, người nhận, đơn cá nhân, hướng dẫn dùng hay giao dịch cấp phát. `updatedAtEpochMillis` là giờ cập nhật bản chiếu kho.

## Rỗng, lỗi và đổi phiên

| Tình huống | Kết quả |
| --- | --- |
| Được phép đọc, không có dữ liệu phù hợp | `Result.success` với `items = emptyList()`. Metadata phiên bản/thời điểm là `null` nếu chưa có bản chiếu nguồn |
| Phiên thiếu hoặc đã đăng xuất | `ContractError.Unauthenticated` |
| ID đích trắng | `ContractError.Conflict` (dùng mã lỗi input hiện có, sau kiểm tra phiên) |
| Hồ sơ yêu cầu không trùng hồ sơ đang mở hoặc chưa chọn hồ sơ | `ContractError.Forbidden` |
| Thiếu grant đúng UID/đích, hoặc grant đã thu hồi | `ContractError.Forbidden`. ID ngoài quyền phản hồi giống nhau dù có dữ liệu hay không |
| Grant đúng UID/đích đã hết hạn | `ContractError.Expired` tại `now >= expiresAtEpochMillis`. Grant đã thu hồi vẫn là `Forbidden` |
| `EMULATOR` hoặc `FIREBASE` trong #37 | `ContractError.NotFound` cho nguồn G2 chưa được cấu hình |

Đây là các lượt đọc snapshot. Fake lấy phiên hiện hành và kiểm quyền lại mỗi lần; trước khi trả dữ liệu, Fake kiểm lại UID với cả hai API và hồ sơ đang mở với API thuốc. Consumer quan sát `currentSession` theo UID và hồ sơ, xóa bản hiển thị cũ và hủy lượt tải cũ khi phạm vi đổi. Khi đổi kho đã chọn, consumer cũng xóa dữ liệu kho cũ và tải đúng ID mới. Sau khi tích hợp C02, consumer cần xóa dữ liệu tương ứng khi quyền đổi và xác minh lại quyền trước khi hiển thị hay xuất dữ liệu cho người được chia sẻ.

## Ví dụ consumer

```kotlin
// Trong ViewModel, lấy các provider qua constructor injection.
val session = authRepository.currentSession.value
val profileId = session.activeProfileId
if (session.isSignedIn && profileId != null) {
    val summary = medicationSummaryProvider.currentMedications(profileId)
    val upcoming = medicationSummaryProvider.upcomingIntakes(profileId, endOfDayEpochMillis)
    // C13/C14: giữ các lần trong ngày đã quá giờ nhưng chưa xác nhận.
    val queue = medicationSummaryProvider.openIntakes(profileId, startOfDayEpochMillis, endOfDayEpochMillis)
    // Xử lý Result độc lập. Chỉ hiển thị khi phiên và hồ sơ vẫn khớp yêu cầu.
}
val stock = cabinetStockQuery.stock(selectedHouseholdId)
val alerts = stock.map { snapshot ->
    snapshot.items.filter { it.alert in setOf(CabinetStockAlert.LOW, CabinetStockAlert.OUT_OF_STOCK) }
}
```

C06 lấy thuốc hiện hành và nguồn cho phần tổng quan PDF. Truy vấn lịch sử theo ngày và điều kiện xuất/chia sẻ thuộc Report API và tích hợp sau. C19 có thể dùng bản chiếu thuốc khi chuẩn bị tổng hợp cho hồ sơ của chính chủ. C01/C02 và C19 vẫn kiểm ownership, điều kiện lưu ngoại tuyến và dọn bộ đã lưu khi phiên đổi.

## Fake và điểm nối cần xác nhận

- `FAKE` dùng dữ liệu tổng hợp trong bộ nhớ và cấp quyền theo hai bảng UID/đích độc lập. Tài khoản demo OWNER đọc được `profile-self-001` và `household-demo-001`. FAMILY_CAREGIVER chỉ đọc thuốc khi chọn `profile-self-001`. VIEW_ONLY chỉ đọc kho `household-demo-001`. Fixture có một thuốc thiếu hàm lượng/dạng/liều và một occurrence đến hạn sau một giờ kể từ lúc tạo Fake. Unit test cấp fixture và đồng hồ riêng, chạy được khi chưa provision catalog DAV.
- Diệp (C12) xác nhận ID nguồn, revision, nhãn trường thiếu và cách chọn lần dùng đã ghi gần nhất đủ cho ICE. Diệp (C13) xác nhận cửa sổ, thời điểm hoãn, khóa `occurrenceId` và metadata đủ cho hàng đợi/widget. Widget cần áp dụng quy tắc chỉ chủ hồ sơ và ẩn chi tiết mặc định của C13. Diệp (C14) xác nhận ID lịch/lần, version và trạng thái đủ để chọn mục tiêu khi trùng giờ. Việc xác nhận đã uống cần API riêng và kiểm quyền lúc thực thi.
- Quỳnh (C02) xác nhận cách nối `AccessChecker` cho luồng đọc thuốc theo hồ sơ và luồng đọc kho theo `householdId`, nguồn UID tin cậy, TTL, thu hồi và tín hiệu `AccessChanged`. Đối chiếu bản dự thảo thấy hai hàng riêng `MEDICATION × READ` và `HOUSEHOLD_INVENTORY × READ`. Tích hợp chờ chữ ký và ma trận C02 được merge. [PR #43](https://github.com/tkien-ngdinh/Glueck/pull/43)
- G2-API chưa tích hợp `AccessChecker` C02. Hết hạn (TTL) và thu hồi mới được kiểm thử bằng fixture Fake. Hành vi TTL, thu hồi và `AccessChanged` qua C02 thật, cùng Security Rules và backend production, vẫn chờ kiểm chứng.

## Kết quả kiểm tra local trước chỉnh sửa review ngày 05/12/2026

Chạy tại repo root bằng PowerShell trên Windows với Temurin JDK 21.0.13.1.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --offline --no-daemon --console=plain --continue --rerun-tasks --no-build-cache
```

| Kiểm tra | Kết quả |
| --- | --- |
| `testDebugUnitTest` | **PASS** · 59/59 test, gồm 11 test G2-API, 0 skip |
| `lintDebug` | **PASS** · 0 lỗi, 6 cảnh báo ở file ngoài phạm vi thay đổi #37 |
| `assembleDebug` | **PASS** · tạo `app/build/outputs/apk/debug/app-debug.apk` |
| Android CI cho #37 | **NOT RUN** |
| Kiểm thử trên thiết bị và Security Rules/backend | **NOT RUN** |


## Chỉnh sửa theo review PR #46 ngày 05/12/2026

- Bổ sung `openIntakes` cho C13/C14; giữ nguyên chữ ký và hành vi của `upcomingIntakes`. Hai API dùng chung bộ lọc occurrence còn mở, version hiện hành và cùng kiểm quyền thuốc. EMULATOR/FIREBASE tiếp tục trả `ContractError.NotFound` khi nguồn chưa được cấu hình, kể cả API mới.
- Bổ sung hoạt chất nguyên văn vào `MedicationProduct.activeIngredientText: String? = null`; áp dụng cho thuốc hiện hành, occurrence và kho. Chặn số lượng kho âm và ngưỡng âm để không phân loại nhầm dữ liệu lỗi.
- Có 14 test G2-API: thêm ca overdue/khoảng tường minh, kiểm quyền API mới và giữ hoạt chất; mở rộng ca kho âm và binding nguồn chưa cấu hình.
- Kiểm tra tập trung **PASS 14/14** bằng Kotlin compiler 2.2.10, JDK 21 và JUnit 4.13.2. Chạy các tệp Kotlin thật của contract, Fake, auth, DI và test, với stub chỉ để biên dịch phụ thuộc Android/Hilt/SQLite; không kiểm thử Android runtime, sinh mã Hilt hay SQLite trong phép chạy này.
- Bộ Gradle đầy đủ (`testDebugUnitTest`, `lintDebug`, `assembleDebug`) cần kiểm tra qua Android CI cho commit sau sửa. Kết quả 59 test và lint ở mục trước là của bản trước review, không được dùng để khẳng định bản sửa đã qua Gradle.
- Chưa tích hợp C02 thật, Security Rules/backend hoặc chạy trên thiết bị. Phản hồi xác nhận cuối từ consumer C12–C14 vẫn đang chờ.
