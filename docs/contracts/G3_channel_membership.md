# Quyền kênh C25 và cảnh báo ngưỡng C07

## C25 và C01

G3 cung cấp `ChannelAccessChecker` qua Hilt. EMULATOR và FIREBASE kiểm tra trực tiếp trên Firestore. C01 dùng `targetId = channelId` cho `CARE_CHAT`. ID kênh cần duy nhất trong dự án.

| Đường dẫn | Dữ liệu |
|---|---|
| `care_chat_channels/{channelId}` | `type` là `FAMILY`, `DIRECT_1ON1` hoặc `CARE_ENGAGEMENT`. Kênh theo đợt có `profileId`, `engagementId`, `expiresAtEpochMillis`. Đặt `closed = true` khi đóng. |
| `care_chat_channels/{channelId}/members/{accountId}` | `role` là `READER`, `MEMBER` hoặc `ADMIN`, có `joinedAtEpochMillis` và `removedAtEpochMillis` khi bị gỡ. |
| `care_chat_channels/{channelId}/published_sources/{sourceType}:{sourceId}` | `createdByAccountId` và `sentAtEpochMillis` lấy từ tin nhắn mang nguồn tham chiếu. |

Máy chủ tin cậy cấp các bản ghi. Firestore Rules chặn client tự cấp hoặc sửa thành viên. Khi gia nhập lại, cập nhật mốc của lần gia nhập mới. Kênh chăm sóc yêu cầu đợt ở trạng thái `AGREED` hoặc `ACTIVE`, chưa hết hạn và quyền C02 tương ứng. Quyền kênh không cấp thêm quyền dữ liệu hồ sơ.

Consumer tạo `ChannelItemRef` từ metadata đáng tin cậy và kiểm lại quyền tại từng điểm đọc, ghi hoặc tải tệp. Khi đọc, thành viên chỉ được xem nguồn trong lịch sử được phép. Khi sửa, cần là tác giả hoặc quản trị viên có quyền ghi.

- [#130](https://github.com/tkien-ngdinh/Glueck/issues/130) áp dụng checker và cùng policy tại kho tệp CARE_CHAT.
- [#134](https://github.com/tkien-ngdinh/Glueck/issues/134) cấp metadata từ quan hệ gia đình, quan hệ 1–1 đã chấp nhận hoặc đợt chăm sóc; ghi metadata nguồn khi công bố tin. Trường hợp chuyển dữ liệu cũ cần lấy mốc gia nhập từ dữ liệu đáng tin cậy.

## C07 và T02b

Android gửi `HEALTH_THRESHOLD_EXCEEDED` qua Render `POST /dispatchPushEvent`. `eventId = c07-{healthLogId}`, `targetRouteId = profileId`, title key `push_title_health_threshold`. Sự kiện chỉ đến chính người ghi có quyền đọc. Render xác minh quyền ghi của caller, bản ghi đã lưu và ngưỡng rồi mới gửi. Payload chứa ID và title chung, không chứa giá trị đo hoặc triệu chứng.

Cờ `thresholdPushPending` ghi đồng thời với bản ghi. Gửi lại dùng cùng event ID để T02b dùng chung receipt chống lặp. App thử lại bản ghi còn pending khi mở S07. Render cần chạy phiên bản nhận diện sự kiện này trong môi trường nghiệm thu.
