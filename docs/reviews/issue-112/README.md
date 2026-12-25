# Bằng chứng PR #123 (issue #112)

Chạy ở commit `7678a06`, AVD API 34 (1080×2400, 420 dpi ≈ 411 dp rộng), `USE_FIREBASE_EMULATOR=true`.
Backend cục bộ: Auth + Firestore Emulator, server standalone của PR, LiveKit 1.14.1. Cổng của máy host được chuyển vào emulator bằng `adb reverse`.
Chạy bằng instrumentation test tạm (không commit). Log: [device-log.txt](device-log.txt).

## (a) S11, hai phiên của người nhận
| Bước trên S11 | Kết quả | Ảnh |
|---|---|---|
| Đang đổ chuông, bấm Từ chối | `ENDED/REJECTED` | [1](s11-1-ringing.png), [2](s11-2-rejected.png) |
| Đang đổ chuông, bấm Nhận | `CONNECTING` | [3](s11-3-accepted.png) |
| Phiên kia nhận trước, rồi bấm Từ chối | báo xung đột, cuộc gọi vẫn `CONNECTING` | [4](s11-4-reject-after-accept.png) |

"Phiên kia" là gọi `/calls/accept` bằng ID token của cùng tài khoản, không phải thiết bị thứ hai. Mạng Firestore của app bị tạm ngắt để màn hình còn đổ chuông.

## (b) Push `CALL_INCOMING` trong tiến trình mới
Payload đưa thẳng vào `FirebasePushEventRouter` (không qua FCM), chưa mở Activity: route `calls/call-pr123`, 3 lần với 3 tiến trình khác nhau.
Đối chứng với `AppRoute.kt` của `7104409`: `ExceptionInInitializerError` tại `FirebasePushEventRouter.kt:151` → `AppRoute.kt:499`.
Một lần chạy lỗi ở bước đọc phiên đăng nhập vì tiến trình bị dừng ngay sau khi đăng nhập; chờ 3 giây thì đạt.

## (c) S18, thông báo `g1_s18_need_profile`
| | Sáng | Tối |
|---|---|---|
| VI | <img src="s18_vi_light.png" width="240"> | <img src="s18_vi_dark.png" width="240"> |
| EN | <img src="s18_en_light.png" width="240"> | <img src="s18_en_dark.png" width="240"> |

Frame Glueck của S18 (theo `docs/DESIGN_SYSTEM.md`): [Sáng `2062:6839`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6839) · [Tối `2062:6938`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6938).
Tác giả không có quyền truy cập file Figma nên **chưa làm overlay/diff** và chưa thêm trạng thái này vào frame; ảnh trên là trạng thái thực tế của app. Người nhận hiện bằng UID vì dữ liệu thử không có tên.

## Thu hồi C02 khi đang gọi
[livekit-revoke-log.txt](livekit-revoke-log.txt)

## Vòng 5: tên trên S11/S18 và animation S11

AVD API 34, giao diện Tối, tiếng Việt; Firebase Emulator và server standalone cục bộ (không có LiveKit, không phải Render).

- `r5-names-s11-picker.png`, `r5-names-s18.png`: tên đọc từ `user_directory`; tài khoản chưa có mục hiện "Thành viên chăm sóc · #xxxx".
- `r5-s11-ringing.png`: tên người gọi lưu trong `calls/{callId}`, animation đang chạy.
- `r5-s11-ended.png`: cuộc gọi kết thúc, animation đứng yên.
- Hai ảnh chụp cách nhau 0,7 giây: khác nhau khi đang đổ chuông; giống nhau khi đã kết thúc, và khi đặt `animator_duration_scale = 0`.

## AC #3: chế độ FIREBASE trên Firebase và Render thật (25/12/2026)

Render `https://glueck.onrender.com` và `firestore.rules` do PM deploy tại `649d43a`; app build `USE_FIREBASE_CLOUD=true` chạy trên AVD API 34. Log: `ac3-cloud-log.txt`, ảnh: `ac3-*.png`.

- Người nhận (B) dùng app thật. Người gọi (A) là tài khoản test gọi API Render và vào phòng LiveKit bằng token do Render cấp, trong cùng tiến trình test.
- C11: gọi, nhận trên S11, `IN_CALL`, A nhận được audio track của B; thu hồi CallPolicy → `ENDED` / `PERMISSION_REVOKED` sau 19,4 giây, phòng đóng (`ROOM_DELETED`).
- C18: A tạo qua `/help/create`; B bấm nhận và hoàn tất trên S18 (revision 2, 3).
- Tên đọc từ `user_directory` và `callerDisplayName`; thông báo đẩy cuộc gọi và trợ giúp đã hiện trên máy B.

Giới hạn:

- Chưa thử hai máy thật (QA-02). A không bật micro ở lượt đạt, nên chỉ kiểm chiều âm thanh B → A; chất lượng âm thanh và video chưa kiểm.
- Ở một lượt trước, A bật micro trong cùng tiến trình với B thì WebRTC crash (`SIGABRT` ở `AudioRecordJava`, hai phòng cùng thu âm). App thật chỉ có một phòng.
- B không gửi yêu cầu mới từ S18 vì tài khoản test dùng email không xác thực được.
