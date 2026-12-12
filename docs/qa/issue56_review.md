# Xử lý review PR #86 / Issue #56 — 12/12/2026

Đối chiếu [review của @nguyenthanhhauyen](https://github.com/tkien-ngdinh/Glueck/pull/86#issuecomment-7645903261) với source và [T02a §3.2](../contracts/T02a_local_scheduler.md). Mốc trước sửa là `046d52f`; implementation #56 không nằm trong mốc nền `027ed363`. Không đổi chữ ký T02a, toolchain, Room T03, OCR thật hoặc Firestore.

## Phản hồi từng góp ý

| Góp ý | Xử lý | File / kiểm chứng |
| --- | --- | --- |
| 1. delivered trước notify / timeout / process death | **Đã sửa.** Ghi journal deliveryPending trước side effect, post notification, kiểm chứng active notification rồi mới ghi processed/delivered. Lỗi/timeout/ack failure giữ journal. Retry cùng URI tag/id cập nhật một notification. | AndroidLocalReminderScheduler, LocalReminderStore, ReminderNotifications/Receiver. Unit faults tại journal/notify/ack/cancellation; Android post-ack-failure-final → process teardown → app mới → post-ack-recovered, count1. |
| 2. Nuốt lỗi thu hồi | **Đã sửa.** Gom lỗi revoke, tiếp tục các lịch độc lập rồi throw; cleanup handler log loại lỗi và truyền cho registry. Start/session observation và reconcile tiếp tục retry từ desired snapshot/journal. Owner chặn phiên cũ trong lúc cleanup lỗi. | G2ReminderSessions, AndroidLocalReminderScheduler. Unit failedRevocation…; G2ReminderOwnerTest.sessionStartRetriesFailedCleanupAndStopUnregisters và UI logout/account/reopen. |
| 3. Nhắc quá giờ | **Giải thích, giữ contract.** Reconcile trigger<=now không tạo đăng ký mới, dù còn expiresAt; không tự suy missed/intake. Chỉ retry journal của delivery đã bắt đầu, còn hạn, cùng occurrence/version/trạng thái. | Unit lateBootAndDeniedNotification…, expiredPendingDelivery…, freshSourceRecoversOriginalTriggerAndSkipsPastOccurrence. Không bổ sung chính sách phát bù. |
| 4a. Channel / importance | **Đã sửa nơi tạo; giữ DEFAULT có chủ ý.** Tạo idempotent trong Application, không tạo mỗi lần notify. Không tự nâng HIGH/heads-up và không hứa đổi importance cho channel đã tồn tại. | ReminderNotifications.createChannel, GlueckApplication. Android channel-blocked pass. Tạo lại channel không nâng importance; đã bật lại bằng Settings trên AVD trước ca alarm. |
| 4b. Quyền/channel chặn notification | **Đã sửa.** processed và delivered tách biệt. Bị chặn: processed=true, delivered=false. Cấp lại không phát bù occurrence đã xử lý; future desired vẫn reconcile. | receiver-denied/granted, channel-blocked, alarm thật notification-denied-observed và notification-regrant-no-catchup. Không suy đã uống. |
| 5. Namespace / revokedSession | **Đã sửa, giữ ranh giới.** G2ReminderOwner.allows chỉ nhận scope S04 parse được + generation hiện hành, mặc định false. owns chỉ áp policy G2; scheduler opaque không áp owner G2 lên lịch G3/G4/G5. Consumer khác vẫn tự kiểm quyền theo T02a. revokedSession là reference guard trong một process; generation persist mới là cơ chế qua restart. | ReminderOwnership, G2ReminderOwner. Android reopen enrollment/revoke/write-failure/retry/account test; unit giữ lịch ngoài miền khi revoke G2. |
| 6. Immutable/checksum/provisioner/URI | **Đã sửa.** mkdir guard nguyên tử trước force-stop, kiểm pid không còn, transfer/verify, force-stop/kiểm pid lần nữa trước thay cặp, chỉ bỏ guard khi hoàn tất. DAO kiểm guard ngay cả khi đã verify. | scripts/provision_dav_catalog.py, DavCatalogDao. 3 Python fault/path tests; provision thật thành công; native guardedCatalogSupportsSpacesAndRejectsConcurrentProvisioning (Unicode/spaces) và checksum/missing/IO tests. |
| 7. OCR mô phỏng query rỗng | **Giải thích, có assert.** Demo chỉ điền tên mẫu để duyệt/nhập tay, không tự đưa Demo A thành kết quả catalog55k. Query rỗng/lookup null là chủ ý; tra DAV thật bắt đầu từ input người dùng. | G2ViewModelTest.mockOcrReceiptDoesNotCreateAnyOccurrenceReminderOrActiveMedicine: assert query/lookup, không DAV provenance giả, không tạo liều/lịch/stock action. Không mở rộng OCR. |
| 8. Dung lượng bằng chứng | **Đã đo; chưa di chuyển.** Bộ cũ33 file,1.735.503 bytes, gồm MP4 373.449 bytes. Giữ nguyên link cũ và quyền truy cập repo private. Bổ sung log chọn lọc và một ảnh reboot mới; không đưa dataset/APK/build folder vào Git. | [Bằng chứng mới](../assets/issue56-review/), manifest kích thước/hash. Chuyển sang issue/release cần đích/ACL và link thay thế được xác nhận; chưa tạo release hoặc xóa ảnh/video. |
| Nhỏ: mất nguyên nhân lỗi | **Đã sửa.** Retryable.initCause giữ exception gốc, cancellation được rethrow. Log chỉ lớp lỗi hoặc timeout, không message/stack chứa UID/profile/thuốc/path. | reminderResult, logReminderFailure; unit lỗi ghi journal xác nhận IOException còn trong cause. |
| Nhỏ: lifecycle scope | **Đã sửa.** Scope DI singleton theo process, start idempotent, giữ Job/unregister và có stop dùng trong test. Không tạo orphan scope mỗi start/Activity. | G2SessionScope/G2ReminderDiModule/G2ReminderSessions; Android start hai lần, stop/unregister và startup retry. |
| Nhỏ: exported exact grant | **Giải thích, không đổi máy móc.** Giữ exported=false: vẫn nhận broadcast hệ thống. Grant kiểm capability rồi reconcile, revoke xử lý khi mở lại; không giả định có revoke broadcast. | [SDK receiver](https://developer.android.com/guide/topics/manifest/receiver-element), [SDK AlarmManager](https://developer.android.com/reference/android/app/AlarmManager#ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED). Test grant thật đổi INEXACT→EXACT cùng due, trước Activity resume. |

## Delivery và migration

Store v3 thêm deliveryPending/processed. Snapshot/version/watermark và cancellation journal giữ semantics cũ. Store v1/v2 vẫn đọc được. Flag delivered cũ ở v2 từng bao gồm cả notification bị chặn, nên được migrate thành processed, không coi đó là bằng chứng post. Không replay lịch cũ để sửa lịch sử.

Trình tự: validate dưới mutex → ghi intent phát → post theo identity URI ổn định → xác nhận notification hiện hành → ghi acknowledgement. Timeout/cancellation/lỗi notify/lỗi ack không ghi delivered thành công. Start/boot/time/exact/resume reconcile retry journal còn hợp lệ. Duplicate sau ack không post lần nữa. Notification đã post rồi process chết trước ack có thể được post lại cùng tag/id, tối đa một notification hiện hành; không cam kết exactly-once alert/âm thanh.

Boot qua giờ nhắc không có journal thì không phát muộn, kể cả còn hạn. Journal hết hạn không post. Bị từ chối quyền/channel được xử lý nhưng không delivered, không tự replay khi cấp lại. Grant exact chỉ khôi phục đăng ký future. Không ghi IntakeRecord hoặc trừ tồn kho trong receiver.

Giới hạn còn lại: kill trước khi intent phát được ghi bền vững không phân biệt được với boot qua giờ theo contract; chưa đo power-cut đúng byte fsync/rename hoặc đúng binder call. Khi cả persistence enrollment lẫn cleanup đều thất bại vì đĩa, không thể cam kết sign-out bền vững qua mất nguồn; trong process revocationPending chặn claim/delivery, lỗi được báo và retry khi có thể ghi lại. Không tự bật backend để che giới hạn Fake auth.

## Provisioning

Guard `files/.dav_provisioning` chặn reader mới, force-stop đóng reader cũ; kiểm pid ở hai ranh giới, guard được giữ nếu transfer/thay cặp bị gián đoạn. Không chỉ dựa vào docs để dùng immutable. Nếu guard còn sau lỗi, cần dừng app, kiểm pid, kiểm tra cặp/incoming rồi thực hiện reprovision có kiểm soát. Không xóa guard trong app hoặc âm thầm dùng fixture. Mọi thay đổi file ngoài protocol này là ngoài bảo đảm immutable.

Native Android đã kiểm URI có khoảng trắng/Unicode. Provision thật đọc đường dẫn Windows có khoảng trắng và chuyển đúng hash. DAO native trên Windows/JVM **NOT RUN**; mock Python/Android không được gọi là JVM BundledSQLite trên Windows.

## Kiểm chứng mới sau sửa

Thiết bị **Glueck56Acceptance / emulator-5580 / API37**, Google sdk_gphone16k_x86_64/x86_64, SQLite3.46.0, FTS5 và55.030 dòng. Fingerprint giữ CP41.260831.015/16516427. Ngày12/12/2026, timestamp +07 lấy từ thiết bị trong logs. emulator-5554 không dùng để nghiệm thu lượt này.

- Production APK SHA-256: `9c09b88f60bb6b59b133f123df6fb3b1d4dc1b20348910bd83ce4e6f3328b306`.
- Test APK SHA-256: `b95789448b33491f88bf5780d04f7ef20c90d90a5935a278870b2b7a7bf4cb36`.
- **240 JVM tests /0failures/errors/skips**, lint **0errors/39warnings**, unit/lint/debug/debugAndroidTest build thành công. 3 Python provisioner tests +1 full source comparison mới,0skip.
- Android: **32 lượt test thành công đã chọn,0skip**, gồm stage chuẩn bị/quan sát và lượt tham số, không phải32 test độc lập. [Danh sách](../assets/issue56-review/accepted-tests.json).
- Các màn S03/S04/S05/S17/S21 mở lại ở EN/Light và VI/Dark/EasyMode:2 runs,10 captures mới. Không nhận kết quả cũ40 captures làm lần chạy mới.
- [Log tổng hợp](../assets/issue56-review/alarm-proof.txt), [ảnh reboot mới](../assets/issue56-review/reboot-notification.png), [local checks/source/APK](../assets/issue56-review/verification.json).

| Ca Android mới | Kết quả / quan sát |
| --- | --- |
| Duplicate/update/cancel/version | PASS trên AlarmManager thật |
| Alarm thường + kill -9 | PASS, PID5326→không còn, count1, trễ963 ms |
| Doze thật | PASS, IDLE trước/sau trigger, count1, trễ979 ms |
| Reboot thật | PASS, boot ID đổi, notification trước mở UI, canceled không sống lại, count1, trễ276 ms |
| Post thành công nhưng ack lỗi → process mới/resume | PASS, pending1/posted1/delivered0 trước; recovery acknowledge, count1. Instrumentation teardown đã kết thúc process ở ca cuối (pid rỗng trước mở app), không ghi là kill -9 ở ca này. |
| Exact revoked/granted | PASS, INEXACT window7m26s944ms→EXACT window0, cùng due1797059915663, trước resume sau grant |
| Notification denied/regrant | PASS, processed=true/posted=false, sau grant vẫn0notification |
| Logout/account/reopen | PASS, future alarm bị xóa, không khôi phục trái phép |
| Channel bị chặn / owner persistence fault / session retry | PASS, Android onReceive/post/store và scope lifecycle thật |
| DAO guard/checksum/spaces/IO + S03 Retry + navigation/PI | PASS,4+1+1+4 tests |

Các runner dùng `com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner`, `adb -s emulator-5580 shell am instrument -w -r`. DAV có `-e davSnapshot true`; Retry có `-e davRetry true`; receiver chọn `#manifestReceiverChecksActionVersionAndNotificationPermission` với `-e reminderPermission denied/granted`, channel chọn `#channelBlockedDoesNotAcknowledgePosted -e channelBlocked true`; owner class G2ReminderOwnerTest; alarm dùng `-e alarmAcceptance true -e class …AlarmAcceptanceTest#method`. Stage và các tham số phase/delay trong logs. Channel test cần bật lại bằng Settings trước các ca phát nhắc khác; tạo lại channel không nâng importance.

Lệnh local mới:
```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
python -B -m unittest discover -s app/src/test/python -p test_provision_dav_catalog.py -v
python -B -m unittest discover -s app/src/test/python -p test_dav_snapshot.py -k test_full_snapshot -v
python -B scripts/provision_dav_catalog.py --serial emulator-5580 --adb "$adb" "$catalog"
```

Lần lint đầu bị lỗi nội bộ FIR trong khi source còn thay đổi; chạy lại trên source chốt thành công, không disable rule. Fixture test ban đầu có lỗi ngoặc và wrapper SharedPreferences fluent bypass commit injection; đã sửa, build và chạy lại. Một lần UI logout thiếu Sign out vì instrumentation kết thúc process/auth Fake về guest; đã đăng nhập lại Owner rồi thực hiện logout trên đúng future snapshot. Một lần mở Activity quá sớm ở ca ack đã được làm lại độc lập; chỉ post-ack-failure-final/recovered được tính. Raw log thử lại giữ local, không ghi PASS cho lần lỗi.

## DAV mới và tiêu chí50 ms

Không dùng số cũ để kết luận bản sửa đạt. Lượt trước `046d52f` có warm DAO36,015 /cold85,474 /UI681,668 ms, giữ tại [báo cáo lịch sử](issue56_acceptance.md).

Lượt mới: mỗi query10 fresh DAO samples,20 warm-up/60 samples warm DAO/repository; UI3 warm-up/12 samples gồm debounce200 ms và Compose synchronization. P95 nearest rank; fresh DAO không phải storage-cold.

| Query | Prep | First prepared | Cold gồm verify | Warm DAO | Warm repo | UI |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| cephalothin | 38.119 | 2.568 | 37.366 | 1.688 | 2.160 | 462.726 |
| amoxicillin | 41.742 | 3.531 | 45.584 | 2.191 | 4.356 | 428.844 |
| 200mg | 42.385 | 6.846 | 51.828 | 5.003 | 6.456 | 433.162 |
| viên nén | 51.669 | 25.790 | 67.821 | 26.412 | 24.481 | 433.935 |
| traphaco | 42.829 | 2.592 | 44.083 | 1.919 | 2.721 | 399.927 |
| thuoc a | 41.251 | 2.924 | 41.572 | 2.211 | 3.460 | 417.581 |
| zzzxxyyqq | 42.003 | 1.231 | 39.652 | 1.611 | 1.738 | 366.890 |
| <empty> | 54.725 | 0.425 | 0.490 | 0.679 | 1.023 | 205.625 |

Warm DAO p95 cao nhất **26,412 ms**, cold gồm verify **67,821 ms**, UI gồm debounce **462,726 ms**. Prepared/warm <50 ms PASS; cold/UI <50 ms FAIL nếu AC bao gồm các đường này. Reviewer vẫn cần xác nhận phạm vi50 ms, **không PASS toàn bộ hiệu năng**. Catalog hash vẫn `2f68deece7b910b95f970b9a19276e5bf56c0cf0b146bb1c5a1667f52226890c`.

NOT RUN: storage-cold/page cache, physical/API34–36, stress quota/OEM/power-cut, native DAO Windows/JVM. AVD riêng đã unforce/reset battery và tắt, AVD người dùng giữ nguyên. CI của head sửa chỉ được ghi từ Checks thực tế sau push; local không thay CI. Chưa có kết luận Approve/merge/đóng issue.
