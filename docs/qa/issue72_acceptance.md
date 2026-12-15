# Nghiệm thu Issue #72 — C01, C16, C19 (G1)

Trạng thái: **mã và unit test xong; bằng chứng trên thiết bị demo CHƯA có** (cần chạy tay, xem mục cuối). Không ghi PASS cho các tiêu chí thiết bị.

## Đã làm

- **C01:** đã nối repository tài liệu thật ở #55 (EMULATOR/FIREBASE). Issue này không đổi C01; việc đối chiếu nguồn/revision theo tài khoản demo cần kiểm tay.
- **C16 thật** (`EncryptedPrivateSpaceRepository`): mỗi ghi chú là một tệp riêng trong `noBackupFilesDir/g1/c16/<hash uid>/`, mã hóa AES-GCM bằng khóa Android Keystore (AAD chứa UID). Mở khóa bằng `BiometricPrompt` (`BIOMETRIC_STRONG` + khóa màn hình từ Android 11; Android 9–10 chỉ sinh trắc). Máy không có sinh trắc/khóa màn hình thì giữ khóa và báo lỗi. FAKE mode vẫn dùng hộp thoại mô phỏng.
  - Đổi tài khoản: ghi chú tách theo UID nên tài khoản khác không liệt kê/giải mã được; đăng xuất **không xóa** ghi chú (chúng chỉ nằm trên máy, xóa sẽ mất dữ liệu người dùng). "Xóa tất cả" xóa vĩnh viễn. Từ chối ghi khi T01 đang chuyển phiên.
- **C19 thật** (`FileOfflinePackRepository`): manifest mã hóa làm checkpoint + từng phần `.part` mã hóa; tải → kiểm SHA-256 theo manifest → ghi tệp tạm → đổi tên → mới đánh dấu VERIFIED. Kill process/mất mạng giữa chừng: phần đã VERIFIED giữ nguyên, phần còn lại về PENDING; `resume` chỉ tải phần thiếu. Mở bộ chỉ đọc tệp + phiên nên chạy khi tắt mạng; kiểm chủ sở hữu có fallback cục bộ khi lỗi mạng. Đăng xuất/đổi tài khoản xóa toàn bộ bộ ngoại tuyến.
  - Tải chạy trong coroutine của S19; đồng thời `OfflinePackDownloadWorker` (WorkManager, unique work theo hồ sơ, cần mạng, backoff, tối đa 6 lần) gọi `resume` để tiếp tục khi rời màn hình, mất mạng hoặc process bị dừng. Nút Tiếp tục thủ công vẫn còn.

## Sửa theo review của Kiên (vòng 1)

- S19 xem được nội dung ảnh (`image/*`) và PDF (tối đa 10 trang) từ bytes đã xác minh, offline. PDF được ghi tạm vào cache chỉ để dựng trang rồi xóa ngay.
- Handler dọn C19 đăng ký khi app khởi động (`GlueckApplication` tạo repository), không phụ thuộc đã mở S19. Mọi lần ghi/publish bị từ chối khi `isTransitioning`.
- Thay bộ: bộ mới tải vào thư mục `staging`, chỉ thay bộ đang dùng sau khi mọi phần qua checksum; gián đoạn thì bộ cũ vẫn mở được.
- C16 `delete()` trả lỗi có thể thử lại nếu tệp vẫn còn.
- **WorkManager:** đã làm (`OfflinePackDownloadWorker`), không còn là giới hạn.

## Sửa theo review của Kiên (vòng 2)

- S19 hiện riêng bộ đang dùng (còn nút mở) và thẻ "bộ mới đang chuẩn bị"; `observeReplacement` cấp dữ liệu thẻ thứ hai.
- `openItem(profileId, item)` mở đúng phần theo document + revision + checksum của mục được bấm; không còn fallback sang phiên bản khác.
- Đổi bộ không xóa bộ cũ trước: đổi tên staging sang thư mục `gen-*`, thay con trỏ `current` nguyên tử, rồi mới dọn bộ cũ; lỗi giữa chừng giữ cả hai bộ, lần tải sau thử đổi lại.
- PDF dựng qua `ProxyFileDescriptorCallback` (bộ nhớ), không ghi bản rõ ra đĩa; Android 7 không xem trước PDF.

## Sửa theo review của Kiên (vòng 3)

- Đổi bộ ghi dấu `switching` trước khi đổi tên thư mục; nếu process dừng giữa chừng, lần load sau hoàn tất việc trỏ `current` vào bộ mới đã xác minh (hoặc bỏ dấu nếu staging còn nguyên). Có test mô phỏng trạng thái sau khi bị dừng.

## Unit test (chạy `./gradlew :app:testDebugUnitTest`, toàn bộ xanh)

`PersistentG1RepositoriesTest`: ghi chú sống sau khởi động lại và không lưu plain text; tài khoản khác không thấy; xóa tất cả giữ consent; không ghi khi chuyển phiên; bộ ngoại tuyến mở được khi mất mạng sau khởi động lại; tải dang dở rồi resume chỉ tải phần thiếu; checksum sai không bao giờ VERIFIED; revision mới → STALE và chặn resume; đăng xuất xóa tệp; chỉ owner được chuẩn bị.

## Cần chạy trên thiết bị demo (chưa làm)

1. C01: đăng nhập tài khoản demo, mở hồ sơ, kiểm tài liệu/revision đúng nguồn. Đính ảnh/log.
2. C16: lưu ghi chú, khóa, mở bằng vân tay/khuôn mặt; đổi tài khoản và xác nhận ghi chú không hiện.
3. C19: bắt đầu tải, tắt mạng giữa chừng, bật lại bấm tiếp tục; kiểm checksum; tắt mạng rồi mở bộ đã tải.
