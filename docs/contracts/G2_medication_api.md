# Contract đọc thuốc và kho gia đình (G2-API)

- **Provider** · Tân, G2
- **Consumer** · C06 (G3), C12–C14 (G5), C19 (G1)
- **Issue** · [#37](https://github.com/tkien-ngdinh/Glueck/issues/37)
- **Trạng thái** · Chữ ký dùng chung cho FAKE và bản đọc Firestore của #74. Xem kết quả local và phạm vi triển khai trong [nghiệm thu #74](../qa/issue74_acceptance.md).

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
| `EMULATOR` hoặc `FIREBASE` mất kết nối máy chủ | `ContractError.Network`; lượt đọc mới cần dữ liệu máy chủ |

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

## Binding từ #74

- `EMULATOR` và `FIREBASE` dùng Firestore và C02. Thuốc hiện hành lấy từ đơn đã lưu mà người dùng đã xác nhận dùng khi lập lịch. Cả hai truy vấn occurrence chỉ gồm lượt còn mở, giữ version và nguồn đã lưu. Metadata bản chiếu hồ sơ lấy từ version và thời điểm thay đổi của các lượt.
- Đọc kho kiểm quyền theo ID gia đình. Bản chiếu gồm lô còn hạn đã chốt, giữ nguyên lượng thập phân và đơn vị do người dùng xác nhận. Không có ngưỡng vẫn giữ `null`. Nháp mua và bút toán nằm ngoài DTO kho.
- Kho hoặc hồ sơ chưa có dữ liệu G2 trả danh sách rỗng sau khi kiểm quyền. Các client có thể dùng lại chữ ký và mã lỗi hiện có.

### Lưu dữ liệu G2 từ #74

ViewModel nhận repository nội bộ G2 qua DI. FAKE dùng fixture demo. EMULATOR và FIREBASE đọc bản đã lưu từ máy chủ Firestore, với cùng schema và C02. Các provider đọc công khai giữ nguyên chữ ký, giá trị null, nguồn DAV và quy tắc revision. Mất kết nối hoặc mất quyền được trả dưới dạng lỗi contract.

| Nguồn | Khóa và dữ liệu đã lưu |
| --- | --- |
| `profiles/{profileId}/medications/{requestId}` | Một dòng nhập đã xác nhận, `lineId` ổn định, loại `prescription` hoặc `receiptImport`, sản phẩm với trường DAV nguyên văn và tham chiếu C01 nếu có. Với đơn, `medicationId = requestId`. Hóa đơn ghim revision trong hồ sơ và tạo một nháp cùng ID ở kho đã chọn. |
| `profiles/{profileId}/medication_intakes/{occurrenceId}` | Một lịch một lượt hiện dùng chung ID cho `scheduleId`, `occurrenceId` và bản ghi xác nhận. ID giữ nguyên qua hoãn và xác nhận. Lệnh xác nhận/hoãn dùng ID lượt + version kỳ vọng. Kết quả giữ người xác nhận và trạng thái kho trong hồ sơ. |
| `profiles/{profileId}/medication_transitions/{changeSetId}` | Kết quả một ChangeSet C17 đã áp dụng: `digest`, `sourceIds`, `prescribedAt`, `appliedAt`, `appliedBy`, `lines`. Chỉ tạo một lần, Rules cấm sửa và xóa. |
| `households/{householdId}/inventory/{id}` | Nháp hóa đơn dùng ID yêu cầu, lô dùng `lot-{requestId}`, bút toán dùng `movement-{occurrenceId}` với occurrence UUID của ứng dụng (sau khi sửa: xem mục #126). Kho giữ sản phẩm và số lượng theo đơn vị đã chọn, mã bút toán opaque và bằng chứng retry dạng băm. Hồ sơ, UID người dùng thuốc, chi tiết liều, ID/revision C01 và liên kết chứng từ nằm ngoài dữ liệu kho. |
| `profiles/{profileId}/vaccinations/{recordId}` | Bản ghi thực hiện ghim `DocumentRevisionRef`. Lịch hẹn có ngày và giờ nhắc riêng. Lệnh sửa/tắt nhắc dùng ID hẹn + version và chỉ thay dữ liệu nhắc. |

- Nhập tay một dòng giữ `line-1` với UUID riêng. Ảnh dùng mã băm từ hồ sơ, loại chứng từ và bytes ảnh làm khóa nhóm. Mỗi dòng dùng `photo-{hash}-line-{n}` với thứ tự OCR từ 1 đến 50. Chọn lại cùng bytes và xác nhận cùng dòng sẽ dùng lại ID. Sửa payload đã ghi với cùng ID trả `Conflict`. Ảnh khác hoặc tệp đã qua biên tập được xem là nguồn mới.
- C01 tải ảnh bằng ID `g2-evidence-photo-{hash}` và liên kết từng dòng bằng `SourceRef` riêng. Các dòng chung ảnh dùng chung ID và revision. Lệnh cũ vẫn dùng ID chứng từ theo request đã lưu. Sau khi C01 xác nhận và liên kết, G2 mới ghi bản xác nhận. Rules kiểm đúng hồ sơ, loại, liên kết và revision `AVAILABLE`. Khi Firestore gián đoạn sau bước C01, retry tiếp tục bằng cùng ID và bytes. C01 và Firestore có ranh giới giao dịch riêng, nên chứng từ đã tải có thể vẫn tồn tại nếu lệnh G2 bị bỏ hoặc mất quyền.
- Xác nhận một lượt đọc và ghi occurrence, lô và bút toán trong một giao dịch Firestore. Rules kiểm cân bằng số nguyên, đơn vị, hạn dùng và bút toán mới đi cùng thay đổi số dư. Kho giữ lượng tối đa sáu chữ số thập phân trong đúng đơn vị, không làm tròn hoặc quy đổi. Khi phân bổ không thể ghi kho, hồ sơ ghi `PENDING` và giữ số dư. `UNLINKED` là lượt không liên kết kho. Lượt `POSTED` ghim khóa bút toán. Đối soát bù cho `PENDING` thuộc bước sau. Quyền ghi kho cho phép nghiệp vụ kho trong phạm vi gia đình. Rules yêu cầu hồ sơ có cặp ghi kho hợp lệ trước khi đánh dấu `POSTED`.
- Quyền `MEDICATION` và `VACCINATION` lấy từ hồ sơ. Kho lấy `HOUSEHOLD_INVENTORY` theo gia đình. Xác nhận hóa đơn cần cả hai quyền ghi tương ứng. Giao dịch SDK cần quyền đọc các bản ghi nó kiểm tra, và ứng dụng kiểm đúng action cho thao tác ghi. Nhắc T02a đối soát sau commit theo version đã lưu. Nếu đăng ký nhắc lỗi, mở lại màn để đối soát lại.
- Ứng dụng ghi lệnh đã xác nhận vào vùng app-private ngoài backup bằng Android Keystore và `AtomicFile`, theo chế độ, UID, loại quyền và ID đích. Lệnh chứa payload/ảnh cần retry nhưng nằm riêng với bản chiếu đã đồng bộ. Có thể thử lại từ màn G2 sau khi app mở lại. ID trùng với nội dung bất tương thích trả `Conflict`. Nháp màn hình chưa xác nhận nằm trong phiên UI. T01 hủy tác vụ và hủy khóa journal khi logout/đổi tài khoản. Đổi hồ sơ hủy lượt đang chạy và cách ly dữ liệu của hồ sơ cũ. Khi C02 thu hồi hoặc hết hạn, ứng dụng hủy tác vụ hoặc loại dữ liệu theo phạm vi đã kiểm tra. Logout không đảo ngược ghi đã gửi đến Firestore.
- Dùng lại GlueckDatabase và T03 ở các phạm vi hiện có. Journal G2 chỉ phục vụ retry của lệnh đã xác nhận và có ảnh C01, chưa có đồng bộ nền, lịch lặp hay tự tính lịch tiêm. Các bản ghi cũ thiếu trường định danh bổ sung được đọc bằng ID document tương đương.

### Lịch và lô từ #74

Sau review PR #93, tạo lịch đọc occurrence hiện có, prescription và **đúng lot** trong cùng Firestore SDK transaction rồi mới ghi. C02 READ kho (nếu có allocation) và WRITE hồ sơ được kiểm trước callback; callback chỉ đọc/kiểm tra/ghi transaction, có session/cancellation guard, không gọi suspend API hoặc scheduler. Cùng ID/payload trả bản đã có, kể cả sau sửa lịch hoặc lot hết hạn; khác payload trả Conflict. Lịch mới bị từ chối nếu lot đã đổi product/unit hoặc hết hạn sau lần UI đọc. Không đổi schema hay migration Room.

Rules của bút toán kho vẫn yêu cầu WRITE qua các writes đi kèm. Test actual SDK mới cho actor không sở hữu gia đình, MEDICATION READ/CONFIRM_INTAKE và kho chỉ READ: batch/transaction đầy đủ đều denied, không partial write; movement/posting riêng bị denied; PENDING được phép mà không đổi tồn. Chỉ bổ sung WRITE vào cùng grant thì cùng payload post được một lần. Cần owner Rules @doquynh1 review kết quả; chưa nhận owner đã xác nhận.

S04 hiện lập một lượt cho mỗi lịch từ đơn đã xác nhận. Tạo lịch cố định `scheduleId`, `occurrenceId` và `scheduleZoneId = Asia/Ho_Chi_Minh`. Sửa giờ hoặc hướng dẫn tạo version tiếp theo và giữ hai ID. `scheduledAt` là giờ đã đặt của version hiện hành. `dueAt` bằng giờ đó sau khi tạo hoặc sửa và tăng riêng khi hoãn. `scheduleOrigin` giữ giờ và hướng dẫn ban đầu để retry tạo lịch vẫn dùng đúng payload sau khi sửa. Hủy giữ bản ghi `CANCELED`, loại khỏi hàng đợi và tăng version. Bản cũ thiếu múi giờ dùng cùng mặc định.

C04 ghi Firestore trước rồi đối soát với T02a theo version đã lưu. Sửa đổi hoặc hủy dùng cùng khóa lịch và lượt. Lỗi nhắc hiện ở S04, nút thử lại chỉ tải và đối soát từ bản đã lưu. Nhắc quá giờ theo chính sách hiện có của T02a. Thông báo hiện tại mở đúng lượt ở S04 để người dùng xác nhận. Thao tác xác nhận đi cùng đường G2, dù vào S04 bằng thông báo hay điều hướng thường. Việc sửa và hủy yêu cầu `MEDICATION × WRITE`, còn hoãn và xác nhận yêu cầu `MEDICATION × CONFIRM_INTAKE`.

C05 giữ thuốc từ đúng dòng `PurchaseDraft`. Người dùng xác nhận số lô trên bao bì, lượng dương, đơn vị và hạn dùng. Mã lô nội bộ vẫn là `lot-{requestId}` để gửi lại không cộng tồn. `batchCode` là trường mới trên lô. Bản ghi và lệnh cũ có thể thiếu trường này. Hạn dùng lấy cuối ngày được chọn theo múi giờ lịch. Nhập liệu chấp nhận dấu phẩy hoặc dấu chấm làm dấu thập phân, với tối đa sáu chữ số lẻ. Firestore Rules kiểm số dư bằng số nguyên theo đơn vị kho đã chọn.

Khi đặt lịch ở S04, người dùng nhập số lô hiện trên S05. App tìm lô còn hạn, đúng thuốc và đúng đơn vị trong kho đó rồi lưu ID lô; không có lô khớp thì báo rõ và không đặt lịch. ID lô nhập trực tiếp vẫn dùng được.

Khi xác nhận một lượt, transaction kiểm version và ràng buộc bút toán theo occurrence. Nếu thiếu quyền kho, lô hoặc đơn vị chưa khớp, lô hết hạn hay hết tồn thì lần uống hợp lệ vẫn được lưu. S04 hiện `PENDING` hoặc `UNLINKED` để thông báo chờ đối soát. Quyền kho chỉ thấy bản ghi kho và bút toán theo mã lô. Ghi nhận và người xác nhận nằm ở hồ sơ. Mỗi bút toán đi cùng biến động số dư trong một commit, với quyền `HOUSEHOLD_INVENTORY × READ/WRITE` khi ghi xuất từ lần uống. Commit đồng thời tạo bản ghi `households/{householdId}/g2_intake_postings/{movementId}` với `profileId` và `occurrenceId`. Rules dùng liên kết này để xác minh occurrence chuyển sang `RECORDED` trong cùng commit. Client không được đọc bản ghi liên kết, kể cả người có quyền kho.

### Sửa lần uống ghi nhầm và số ngày tồn (#126)

Thông báo của lượt C04 có nút **Đã uống** và **Hoãn**. Mỗi nút mở đúng lượt ở S04, không tự ghi kết quả. Danh tính `PendingIntent` gồm action riêng của nút và URI chứa `scheduleId`/`occurrenceId`, không dùng requestCode. Lịch hẹn C21 không có hai nút này.

`CorrectionEvent` rút lại một lần `RECORDED` ghi nhầm. Lệnh gồm `occurrenceId`, version kỳ vọng và lý do bắt buộc (1–200 ký tự), cần `MEDICATION × CONFIRM_INTAKE` và dùng chung khóa `intake-{occurrenceId}-{version}` với xác nhận/hoãn. Trong một giao dịch:

- Lượt về `SCHEDULED` với version + 1, giữ `dueAt`. Các trường kết quả (`recordedAt`, `recordedBy`, `selfReported`, `stockDeducted`, `stockPosting`, `movementId`) được bỏ khỏi bản hiện hành.
- Kết quả cũ được nối vào `corrections` kèm `version`, `reason`, `correctedAt`, `correctedBy` và `reversal`. Rules cấm sửa phần tử cũ. Tối đa 20 lần sửa mỗi lượt.
- Nếu lần uống đã trừ kho và người sửa có quyền ghi kho, lô được cộng lại đúng lượng đã trừ bằng bút toán `correction-{movementId}` loại `intakeReversal`. ID suy ra từ bút toán gốc nên chỉ tạo được một lần. Lô đã hết hạn vẫn nhận lại. Lý do và hồ sơ không ghi sang kho.
- `reversal` là `NONE` (lần uống chưa trừ kho), `POSTED` (đã cộng lại), `PENDING` (thiếu quyền kho, lô vẫn bị trừ) hoặc `COUNTED` (lô đã kiểm kê sau lần ghi, số tồn giữ nguyên). Lượt `PENDING` khi xác nhận lại dùng lại bút toán cũ, không trừ thêm.
- `COUNTED` (#138): mỗi lần kiểm kê ghi ID bút toán của nó vào `lastStocktakeId` của lô, và bút toán trừ kho của lần uống chép lại giá trị đang có trên lô. Hai giá trị khác nhau nghĩa là lô đã được đếm lại sau lần ghi, nên số đếm đã đúng và không cộng thêm. App và Rules cùng so ID, không so giờ máy. Rules cấm cộng kho khi hai giá trị khác nhau, cấm ghi `COUNTED` khi chúng bằng nhau, và `COUNTED` cần `HOUSEHOLD_INVENTORY × WRITE`. Lịch sử sửa trên S04 hiện "Đã kiểm kê".
- Lượt `PENDING` mà lô được kiểm kê sau đó thì khi xác nhận lại, người có quyền kho tạo bút toán trừ mới, vì số đếm đã gồm lượng của lượt này.
- `PENDING` chỉ được ghi khi C02 xác nhận người sửa không có quyền kho. Rules từ chối cả lệnh ghi trên số dư đã cũ, nên khi bị từ chối app kiểm lại quyền kho: còn quyền thì chạy lại một lần trên dữ liệu mới, vẫn bị từ chối thì trả `Retryable` và giữ lệnh để thử lại. Lỗi mạng lúc kiểm quyền cũng trả lỗi, không thành `PENDING`.
- Lượt đang `PENDING` không hủy lịch được, kể cả qua ChangeSet C17 (dừng hoặc đổi thuốc). App và Rules đều chặn, vì lượt đã hủy không còn đường trả kho. Để trả kho, xác nhận lại lượt rồi để người có quyền kho sửa.

Giới hạn đã biết:

- Kiểm kê ra đúng số đang ghi thì C05 không lưu gì, nên không có dấu kiểm kê và lần sửa sau đó vẫn cộng kho. Kiểm kê từ trước khi có `lastStocktakeId` cũng vậy.
- Người không có quyền kho xác nhận lại một lượt `PENDING` đã được kiểm kê thì vẫn dùng bút toán cũ, vì app không đọc được lô. Lô khi đó còn dư đúng lượng của lượt này, cần kiểm kê lại.
- Bản app chưa có `lastStocktakeId` không kiểm kê được sau khi deploy Rules mới, cần cập nhật app trước.
- S04 cho mở lại lượt đã xác nhận trong 7 ngày trước hôm nay (#139), ở thẻ riêng của tab **Đã qua**, lần ghi mới nhất nằm trên. Các lượt này không tính vào danh sách và số đếm trong ngày. Khi sửa xong, lượt mở lại và nằm trong danh sách của ngày như mọi lượt chưa uống. Lượt cũ hơn 7 ngày chưa sửa được trên màn; lệnh và Rules không giới hạn ngày.

Xác nhận lại sau khi sửa tạo bút toán `movement-{occurrenceId}-v{version mới}`. Lần xác nhận đầu giữ `movement-{occurrenceId}`.

Số ngày tồn C05 chỉ tính các lượt đã lưu của hồ sơ đang chọn, và nhãn trên S05 ghi rõ phạm vi này. Lô dùng chung cho nhiều hồ sơ sẽ hết sớm hơn. App không cộng lịch của hồ sơ khác vì quyền kho không cho đọc lịch uống. Cách tính bắt đầu từ đầu ngày hôm nay, theo đúng thứ tự giờ. Không suy ra lịch lặp và không quy đổi đơn vị. Lượt sau hạn dùng của lô không được tính là đủ thuốc. Thiếu liên kết lô, khác đơn vị, không có lượt nào hoặc không có quyền đọc lịch đều trả "Chưa đủ dữ liệu quy đổi". Kết quả đánh dấu riêng trường hợp lịch kết thúc trước khi hết lô.

### Chứng từ nguồn và timeline C01 (#131)

**Mở chứng từ.** S03, S05, S17 và S21 dùng chung `EvidenceViewer`. Mỗi lần mở, kể cả đổi trang PDF, đều kiểm C02 `READ` rồi đọc bytes qua `DocumentRepository.openContent(...)` ở đúng revision đã ghim. Tài liệu phải khớp hồ sơ/gia đình, scope, loại và liên kết `SourceRef`, nếu không thì trả `Forbidden`. Quyền và phiên được kiểm lại sau khi tải xong. Khi có tín hiệu quyền thay đổi, G2 kiểm lại `READ` của đúng chứng từ đang mở: mất quyền hoặc đổi phiên thì đóng, còn quyền hoặc C02 tạm thời không trả lời thì giữ. Khi chuyển trang, trang cũ còn hiện đến lúc đọc xong trang mới. Lỗi tạm thời khi chuyển trang được báo ngay trong hộp thoại và trang cũ vẫn giữ; mất quyền hoặc tài liệu đã xóa thì đóng. `CertificateRenderer` là interface, bind trong `G2ReminderDiModule`.

| Màn | Chứng từ | Nơi lưu |
| --- | --- | --- |
| S03 | Ảnh của dòng vừa lưu | Hồ sơ, `MEDICATION` |
| S05 | Ảnh hóa đơn của lô, tìm theo `STOCK_RECEIPT\|{purchaseId}` | Gia đình, `HOUSEHOLD_INVENTORY` |
| S17 | Ảnh đơn của từng dòng trong `TransitionReview.sources` | Hồ sơ, `MEDICATION` |
| S21 | Chứng nhận tiêm | Hồ sơ, `VACCINATION` |

Ảnh hóa đơn gốc vẫn nằm trong hồ sơ và được bản xác nhận ghim lại. Sau khi hóa đơn đã lưu, G2 chép thêm một bản `g2-receipt-{evidenceRequestId hoặc requestId}` sang gia đình để thành viên có quyền kho mở được từ S05. Việc chép chạy nền nên không giữ lệnh, và chép lỗi không làm hỏng lệnh: G2 ghi nợ trên máy (chỉ gồm ID) rồi chép lại từ ảnh gốc ở lần tải S05 kế tiếp của tài khoản đã lưu hóa đơn, cho tới khi gia đình có ảnh. Mỗi lần chép phải tải cả ảnh gốc, nên sau mỗi lần lỗi, lần kế tiếp của ảnh đó phải chờ 30 giây, rồi gấp đôi, tối đa 6 giờ. Thời gian chờ tính lại khi mở lại app. Khi không có bản này, S05 dùng bản gốc nếu người xem đọc được `MEDICATION` của hồ sơ đang mở.

**Timeline.** `FirestoreG2Repository` gọi `TimelineAdapter` sau khi giao dịch đã commit:

| Luồng | Nguồn, đích | Revision | Gỡ khỏi timeline |
| --- | --- | --- | --- |
| C03 xác nhận đơn | `PRESCRIPTION`, hồ sơ | 1 | Không |
| C03 xác nhận hóa đơn | `STOCK_RECEIPT`, gia đình | 1 | Không |
| C04 ghi nhận uống | `MEDICATION_INTAKE`, hồ sơ | Version của lượt | Khi sửa ghi nhầm |
| C17 áp dụng đơn mới | `PRESCRIPTION` với ID `cs-…`, hồ sơ | 1 | Không |
| C21 mũi đã tiêm | `VACCINATION`, hồ sơ | Version của bản ghi | Khi gộp trùng hoặc hủy |

- Lịch hẹn tiêm chưa hoàn thành và lượt uống chưa ghi nhận không lên timeline.
- Tóm tắt hóa đơn không nêu hồ sơ, vì mọi người có quyền kho đều đọc được.
- C01 không có `SourceType` cho ChangeSet, nên C17 dùng `PRESCRIPTION`.
- Lỗi timeline không làm lệnh thất bại. Lời gọi quá 5 giây bị bỏ dở. Mục chưa gửi được ghi nợ trên máy (chỉ có ID) và gửi lại khi S04, S05 hoặc S21 tải lại. Khi gửi lại, G2 đọc bản ghi hiện tại nên không gửi trạng thái cũ. `Conflict` có `serverRevision` nghĩa là timeline đã có bản bằng hoặc mới hơn nên không gửi lại. `Conflict` không có `serverRevision` là dữ liệu gửi sai, vẫn giữ trong sổ nợ.
- Bản ghi có từ trước #131 không được đưa lên timeline, vì đơn và mũi tiêm cũ không lưu người ghi.

Giới hạn đã biết:

- Người chỉ có `CONFIRM_INTAKE` (không có `WRITE`) chưa gỡ hoặc ghi lại được mục timeline của lượt đã sửa: Rules vượt trần 1.000 biểu thức khi cập nhật `profiles/{id}/timeline`. S01 vẫn hiện "Đã ghi nhận uống" cho lượt đó. Lệnh sửa và tồn kho vẫn đúng. Mục này được ghi nợ và tự gửi lại khi Rules được sửa.
- Hóa đơn chưa nhập vào lô (`PurchaseDraft`) chưa có nút xem ảnh, vì Figma chưa có frame cho trạng thái đó.
- S01 chỉ đọc timeline của hồ sơ. Sự kiện hóa đơn nằm ở timeline gia đình nên chưa hiện trên S01.
- Bản chép hóa đơn chưa chạy trọn luồng ở cả `EMULATOR` lẫn `FIREBASE`. Ở `EMULATOR`, bytes nằm trên Firebase Storage và `storage.rules` chưa mở `households/{id}/document_files`, nên không lưu được. Ở `FIREBASE`, bytes đi qua Render lên Supabase (`RenderSupabaseDocumentRemote`), không qua `storage.rules`; `firestore.rules` và máy chủ đều cho người có `HOUSEHOLD_INVENTORY × WRITE` lưu, `READ` xem.
- Trên Cloud, S02 chưa cấp được `HOUSEHOLD_INVENTORY × WRITE` cho ai, kể cả chủ kho, nên phải tạo grant bằng tay mới lưu được hóa đơn vào kho. Xem `docs/qa/issue131_acceptance.md`.
- Khi chưa có bản chép, người lưu hóa đơn chỉ mở được bản gốc nếu đang chọn đúng hồ sơ đã quét.

### Vòng đời C21 từ #74

C21 lưu ở `profiles/{profileId}/vaccinations/{id}`. `planned` và `date` giữ loại nguồn và ngày ban đầu. Kế hoạch bổ sung `appointmentAt`, `performedAt` và `status` với ACTIVE, COMPLETED hoặc CANCELED. Dữ liệu cũ dùng ngày nguồn làm ngày hẹn và mặc định ACTIVE. Hoàn thành là xác nhận tự khai của người dùng, giữ ngày hẹn riêng. Bản ghi chưa có chứng từ hiện nhãn thiếu chứng từ.

Đổi ngày hẹn, hoãn bằng ngày hẹn mới, hoàn thành hoặc hủy dùng transaction kiểm version. Mỗi thay đổi và lần đặt/tắt nhắc ghi `history` với version, ngày hẹn và giờ nhắc trước đó. Đổi ngày hẹn tắt giờ nhắc cũ để người dùng chủ động chọn giờ mới. Trạng thái cuối giữ lịch sử và từ chối nhắc mới. Gửi lại cùng lệnh và version giữ kết quả. Sửa payload bằng cùng ID xung đột. Journal mã hóa giữ lệnh qua process death theo tài khoản/hồ sơ. Mọi nhắc đối soát sau transaction với T02a.

Chứng từ dùng scope hồ sơ VACCINATION, loại VACCINATION_CERTIFICATE, nguồn VACCINATION theo ID bản ghi. ID chứng từ `g2-evidence-{requestId}` được cố định trước upload. Retry sau lỗi link dùng lại ID và bytes của journal. Bản ghi ghim DocumentRevisionRef. Khi mở, C01 kiểm quyền và trả bytes bằng openContent với đúng revision đã lưu. G2 đóng InputStream và báo lỗi khi thiếu tài liệu, revision hoặc quyền. Luồng này dùng scope hồ sơ mà C01 hỗ trợ.

Nhắc mới dùng `g2/s21/{generation}/{profileId}/vax-{id}`. S04 giữ namespace cũ. G2 còn đọc namespace S04/vax của dữ liệu cũ và hủy target cũ theo ID bền khi đối soát sang S21, kể cả khi nhắc đã phát hoặc danh sách đăng ký trong tiến trình mới đang trống. Parser từ chối G2 không nhận diện hoặc thừa đoạn đường dẫn. Target kiểm VACCINATION READ, phiên, enrollment, trạng thái ACTIVE, đúng version, giờ nhắc và dữ liệu máy chủ trước khi mở S21. Cleanup account/generation dùng chung G2. Chủ Rules @doquynh1 và chủ điều hướng @tkien-ngdinh, @bicdiep cần review.

## Kho C05 và C21 → C08 từ #108

### C05: xuất, chuyển chỗ, kiểm kê

Nghiệp vụ kho nằm trong G2 (không đổi chữ ký `CabinetStockQuery`). Mỗi lệnh là `G2WriteCommand.Stock` trong journal mã hóa, dùng UUID của lần xác nhận làm khóa bút toán `households/{householdId}/inventory/stock-{requestId}`. Gửi lại cùng lệnh không trừ kho hai lần; cùng ID với nội dung khác trả `Conflict`.

| Loại | Thay đổi lô | Ràng buộc |
| --- | --- | --- |
| `ISSUE` | Trừ lượng dương, giữ vị trí và ngưỡng | Lô còn hạn, không vượt số tồn. Cần `HOUSEHOLD_INVENTORY × WRITE` và `MEDICATION × WRITE` trên hồ sơ nhận (hồ sơ đang mở). |
| `TRANSFER` | Đổi `location` và/hoặc `minQuantityMicros`, giữ số tồn | Phải có thay đổi. |
| `STOCKTAKE` | Đặt số đếm được (tăng hoặc giảm, có thể về 0), có thể đổi ngưỡng | Bắt buộc `reason` (1–80 ký tự). Lô hết hạn vẫn kiểm kê được để loại bỏ. |

- Firestore đọc lô và bút toán, kiểm bằng `planStockChange` rồi ghi lô + bút toán trong cùng một transaction. Rules kiểm `beforeMicros` khớp số dư cũ, `afterMicros` khớp số dư mới và không âm, nên hai thiết bị tranh chấp lượng cuối chỉ một bên được commit. FAKE dùng mutex với cùng hàm kiểm tra.
- Bút toán kho chỉ giữ lô, loại, lượng, trước/sau, lý do, vị trí và ngưỡng. Với `ISSUE`, hồ sơ nhận được ghi ở `profiles/{profileId}/medication_dispenses/stock-{requestId}` trong cùng commit (người cấp, lượng, đơn vị, sản phẩm, `householdId`). Người chỉ có quyền kho không đọc được bản ghi này; bút toán kho không chứa ID hồ sơ.
- Rules chỉ nhận bút toán `ISSUE` khi cùng commit có đủ bản ghi `medication_dispenses` và bản ghi liên kết `households/{householdId}/g2_stock_postings/stock-{requestId}` (chỉ chứa `profileId`). Quyền `MEDICATION × WRITE` trên hồ sơ nhận được kiểm ở Rules khi tạo bản ghi cấp phát. Mỗi lần xuất có đúng một hồ sơ nhận. Không client nào đọc được bản ghi liên kết, giống `g2_intake_postings`.
- Lịch sử lô đọc các bút toán `stockMovement` và `intakeMovement` theo `lot`, mới nhất trước.
- Cảnh báo `stockAlerts`: sắp hết hạn trong 30 ngày, hết hạn, hết hàng, dưới ngưỡng của lô. Lô chưa có ngưỡng: S05 dùng mặc định 2 đơn vị cho nhãn; `CabinetStockQuery` vẫn trả `UNKNOWN` như cũ. Chưa nối nhắc T02a cho cảnh báo kho vì T02a hiện gắn với hồ sơ, còn kho gắn với hộ gia đình.

### C21: DuplicateReview

Hai mục nghi trùng khi cùng tên (bỏ khoảng trắng, không phân biệt hoa thường), cùng ngày theo `Asia/Ho_Chi_Minh`, lô tương thích (một bên trống hoặc giống nhau) và cùng là mũi đã tiêm (bản ghi hoặc kế hoạch `COMPLETED`) hoặc cùng là kế hoạch còn mở. Mục `CANCELED`, `MERGED` hoặc đã được xác nhận riêng (`distinctFrom`) không được đề xuất lại. Mục được giữ ưu tiên có chứng từ, rồi bản ghi hơn kế hoạch, rồi ID nhỏ hơn.

`G2WriteCommand.VaccinationReview(recordId, version, otherId, merge)` dùng transaction kiểm version và cặp nghi trùng. Gộp: `status = MERGED`, `mergedInto`, tắt nhắc. Giữ riêng: thêm `otherId` vào `distinctFrom`. Cả hai tăng version và ghi `history`. Không xóa dữ liệu, không chuyển chứng từ giữa hai mục. Rules kiểm lại cùng điều kiện cặp (tên, ngày theo UTC+7, lô, trạng thái) cho cả hai nhánh; ID mới trong `distinctFrom` phải là chuỗi, khác `recordId` và trỏ tới một mục tiêm còn hiệu lực của cùng hồ sơ.

### C21 → C08: `VaccinationScheduleQuery`

Interface và DTO nằm trong `core/contracts/G2VaccinationContracts.kt`, bind qua Hilt cho mọi chế độ.

| Chữ ký `suspend` | Quyền | Kết quả |
| --- | --- | --- |
| `VaccinationScheduleQuery.doses(profileId: String): Result<VaccinationDoseSnapshot>` | `VACCINATION × READ` trên đúng hồ sơ đang mở trong T01 | Danh sách `VaccinationDose`, sắp theo `atEpochMillis` (mục chưa có ngày ở cuối), rồi `doseId` |

- `status`: `PLANNED`, `COMPLETED` hoặc `CANCELED`. Mục `MERGED` không xuất hiện. `performedAtEpochMillis` là ngày tiêm tự khai (bản ghi dùng `date`), `appointmentAtEpochMillis` là ngày hẹn của kế hoạch.
- `duplicateReviewPending = true` khi mục còn nằm trong một cặp nghi trùng chưa xử lý; C08 không nên đếm cả hai mục.
- `version` là version của mục đã lưu (FAKE trả `null`). Đọc không đăng ký hay đối soát nhắc T02a.
- Lỗi theo bảng "Rỗng, lỗi và đổi phiên" ở trên. FAKE trả nhật ký mẫu của `profile-self-001`; hồ sơ khác trả danh sách rỗng sau kiểm quyền.

## Fake và các điểm tích hợp của #37

- `FAKE` dùng dữ liệu tổng hợp trong bộ nhớ và cấp quyền theo hai bảng UID/đích độc lập. Tài khoản demo OWNER đọc được `profile-self-001` và `household-demo-001`. FAMILY_CAREGIVER chỉ đọc thuốc khi chọn `profile-self-001`. VIEW_ONLY chỉ đọc kho `household-demo-001`. Fixture có một thuốc thiếu hàm lượng/dạng/liều và một occurrence đến hạn sau một giờ kể từ lúc tạo Fake. Unit test cấp fixture và đồng hồ riêng, chạy được khi chưa provision catalog DAV.
- Diệp (C12) xác nhận ID nguồn, revision, nhãn trường thiếu và cách chọn lần dùng đã ghi gần nhất đủ cho ICE. Diệp (C13) xác nhận cửa sổ, thời điểm hoãn, khóa `occurrenceId` và metadata đủ cho hàng đợi/widget. Widget cần áp dụng quy tắc chỉ chủ hồ sơ và ẩn chi tiết mặc định của C13. Diệp (C14) xác nhận ID lịch/lần, version và trạng thái đủ để chọn mục tiêu khi trùng giờ. Việc xác nhận đã uống cần API riêng và kiểm quyền lúc thực thi.
- Quỳnh (C02) xác nhận cách nối `AccessChecker` cho luồng đọc thuốc theo hồ sơ và luồng đọc kho theo `householdId`, nguồn UID tin cậy, TTL, thu hồi và tín hiệu `AccessChanged`. Đối chiếu bản dự thảo thấy hai hàng riêng `MEDICATION × READ` và `HOUSEHOLD_INVENTORY × READ`. Tích hợp chờ chữ ký và ma trận C02 được merge. [PR #43](https://github.com/tkien-ngdinh/Glueck/pull/43)
- Ở mốc #37, TTL và thu hồi được kiểm thử bằng fixture Fake. Kết quả của adapter C02 và Firestore sau tích hợp thuộc nghiệm thu #74.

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

## C17 · Chuyển tiếp đơn tái khám (#113)

- `changeSetId` là `cs-` cộng SHA-256 của danh sách ID đơn đã sắp xếp. Tham số route khác, như `latest`, mở nhóm đơn lưu gần nhất.
- `G2WriteCommand.Transition(changeSetId, sourceIds, decisions)` chạy trong một transaction: hủy lượt của mục ngừng hoặc đổi, tạo lượt mới và ghi `medication_transitions`. Một mục cũ phiên bản hoặc đã qua giờ thì không ghi gì.
- Gửi lại cùng nội dung trả về thành công mà không ghi thêm. Nội dung khác trên cùng ID trả `ContractError.Conflict`.
- Tối đa 10 mục và 40 lượt uống mỗi lần. Thuốc thêm mới tạo một lượt; thay đổi có hiệu lực ngay.
- Sau commit, T02a đối soát từng lượt đã hủy và đã tạo. S17 báo riêng khi máy chưa đặt đủ lời nhắc và cho thử lại.
- Khi một lượt đang đối chiếu đến giờ, S17 báo rõ và yêu cầu tải lại; không ghi gì và các mục không đổi giữ nguyên lựa chọn.

Giới hạn đã biết:

- **Lượt thêm sát lúc ghi.** Transaction của Firestore client không truy vấn được, nên bước tìm lượt uống mới thêm chạy ngay trước transaction. Lượt được tạo trong khoảng hở đó không bị hủy hay sửa: nó vẫn nằm trong C04 với lời nhắc riêng và người dùng xử lý ở S04.
- **Tồn kho của mục đổi hoặc thêm mới.** Liều là chữ tự do và sản phẩm mới chưa liên kết lượng dùng, nên S17 chỉ báo hết hoặc sắp hết, chưa so được với lượng cần. Mục giữ nguyên có liên kết kho thì so theo tổng lượng đã liên kết.

## C04/C05 → C07 · Mốc dùng thuốc trên biểu đồ

`MedicationJournalQuery.journalIntakes` đọc hồ sơ đang hoạt động trong phạm vi `MEDICATION × READ`. Truy vấn dùng khoảng `[fromInclusiveEpochMillis, untilExclusiveEpochMillis)`. Lượt còn mở dùng thời điểm đến hạn, lượt đã ghi dùng thời điểm ghi nhận và lượt hủy bị loại. Các mốc có ID occurrence ổn định và sắp theo thời điểm, rồi ID.

`stockPosted` cho biết lượt dùng thuốc đã có kết quả trừ tồn ở chính bản ghi C04. Kết quả chỉ gồm tên thuốc, ID lượt, thời điểm và trạng thái. Chi tiết hộ gia đình, lô, số lượng và lịch sử kho riêng nằm trong phạm vi C05. Truy vấn này giữ nguyên nghĩa của `openIntakes` và `upcomingIntakes`.
