# Triển khai và nghiệm thu UI Glueck

Áp dụng cho các PR đổi UI G1–G5, các màn chung và component dùng chung.

## 1. Chốt nguồn thiết kế và route

| Cần ghi trước khi code | Ví dụ từ PR #89 |
| --- | --- |
| Mã màn, trạng thái, route/composable thật | `APP-NAV`, tab Thuốc qua `MainActivity → GlueckShell → AppNavHost` |
| Node Glueck Sáng/Tối và phiên bản hoặc ngày xuất | S04 [Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-645) / [Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-928), chỉ vùng thanh đáy |
| PNG gốc 1×, fixture, token/component và thay đổi có chủ đích | `S04_light.png` / `S04_dark.png`, dữ liệu FAKE. `GlueckBottomBar` có kính Light, icon 24 dp và pill chọn 88×56 dp |

Tra [bảng frame Glueck](DESIGN_SYSTEM.md) và [danh mục PNG](assets/figma/README.md). Nếu nguồn chỉ có ảnh board, xuất riêng từng frame Sáng/Tối ở 1×. Board dùng để định vị màn. Khi Glueck thiếu frame, nhân bản một frame gần nhất từ [Loopra Android · Tham khảo](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=6-4) vào trang Glueck. Giữ bố cục và phân cấp phù hợp, thay nội dung, theme, điều hướng và trạng thái, rồi ghi node nguồn → node đích vào issue. Mẫu S01 trong [bàn giao nền](DESIGN_SYSTEM.md) ghi đủ chuỗi Loopra 53 Account → Glueck → Compose.

Nếu người làm hoặc agent chưa mở được Figma, lấy PNG 1× xuất từ đúng phiên bản và link hai node. Khi cần inspect layer hoặc xuất ảnh offline, tải [bản .fig Glueck đã bàn giao](https://github.com/tkien-ngdinh/Glueck/blob/6d26b3c0cee6331a0d0610dc5062a509906d6697/docs/reviews/pr-89/Glueck-Android-Ban-trien-khai.fig), import vào Figma rồi chọn các frame trên trang Glueck. So node và ngày xuất với file chung trước khi dùng. Với trạng thái mới chưa có frame, lấy quyết định từ reviewer và cập nhật Figma trước khi dùng làm chuẩn nghiệm thu.

## 2. Người làm tự kiểm

1. Chạy màn qua route thật bằng fixture lặp lại được, ưu tiên FAKE. Dùng mã màn và chuỗi như trong frame để so bố cục. Kèm mã từ issue, node, file Compose, trạng thái dữ liệu và SHA đã chạy.
2. Dùng AVD **API 37, 1080×2400 px, 420 dpi** (xấp xỉ 412×915 dp), cùng system image và insets với reviewer. Runner dùng `vi-VN`, font scale `1.0` và bật bàn phím mềm trên AVD. Cài Python 3 và Pillow rồi xác nhận `python -c "import PIL"` chạy được trong PowerShell.
3. Chụp đầu màn Sáng/Tối ở Normal, kiểm EasyMode và chụp cuối màn nếu có cuộn. Form cần ảnh bàn phím đang mở và kiểm CTA. Kiểm các trạng thái loading/rỗng/lỗi/thiếu quyền đã nêu trong issue. Chụp lại cả hai theme sau khi sửa component dùng chung.
4. Mở `diff/index.html` và soi bốn cột Figma, Android, overlay, diff. Kiểm lần lượt thứ tự và trục các khối, padding/margin, font/weight/line-height/tracking, glyph và tint, fill/gradient, viền/bo góc, CTA và điều hướng. Sai số làm tròn 1–2 dp chỉ áp dụng ở biên đo. Ghi từng chênh lệch đã sửa hoặc sai khác có chủ đích đã được thống nhất. Lặp lại vòng chụp → đối chiếu → sửa.

### Chạy ví dụ thật từ PR #89

Mở AVD và thay serial theo `adb devices`. Lệnh mặc định kiểm năm màn mẫu và thanh đáy trong app thật. Kết quả được ghi vào thư mục mới mỗi lần chạy.

```powershell
./scripts/run_visual_review.ps1 -Serial emulator-5554 -OutputDir build/visual-review/assignee
```

Test `ProductionNavCaptureTest` khởi chạy `MainActivity`, bấm **Thuốc**, xác nhận tab được chọn, chụp thanh đúng theme, rồi bấm về **Hôm nay**. Báo cáo `APP-NAV` chỉ đối chiếu vùng thanh đáy với frame S04. Hai ảnh chụp toàn màn để xác nhận ngữ cảnh app thật có ở thư mục `android/`. Bộ `DesignCaptureTest` kiểm riêng bố cục năm màn mẫu và test thao tác S07 với IME mở.

### Đăng ký màn nghiệp vụ mới

Thêm một test như `ProductionNavCaptureTest` mở đúng route, kiểm UI hiển thị với fixture, rồi lưu PNG trong `targetContext.filesDir/review89`. Dùng tên `vi_<MÃ_MÀN>_<light|dark>_<normal|easy>.png` và thêm `_scroll` cho ảnh cuối màn. Xuất `<MÃ_MÀN>_<light|dark>.png` từ Figma vào `docs/assets/figma` hoặc thư mục truyền qua `-FigmaDir`. Với mã có frame dài và thanh đáy nổi, thêm mã đó vào `-NavScreens`. Bộ so ảnh dùng toàn viewport cho frame dài không có thanh đáy.

```powershell
./scripts/run_visual_review.ps1 -Serial emulator-5554 -Screens S06 `
  -TestClass com.glueck.app.review.S06RouteCaptureTest -RequireEasy `
  -OutputDir build/visual-review/s06
```

`S06RouteCaptureTest` trong câu lệnh là tên ví dụ cho lớp mà người làm màn S06 sẽ bổ sung. Nếu đã có ảnh từ máy nhóm, dùng `python scripts/visual_review.py --screens S06 --android-dir <android> --figma-dir <figma> --out-dir <diff> --require-easy`. Tách ảnh của từng trạng thái đặc biệt để reviewer mở trực tiếp.

Runner trả lỗi khi thiếu frame, thiếu ảnh bắt buộc, sai kích thước ảnh hoặc sai cấu hình AVD. Khi truyền `-BaselineDir`, thư mục phải có đủ ảnh Android đã duyệt cho các trạng thái đang chạy. Chỉ số RGB giúp định vị vùng khác biệt. Việc đọc ảnh và quyết định sai khác thuộc người làm và reviewer. CI kiểm build/unit test/lint. Báo cáo hình ảnh chạy trên AVD.

## 3. Reviewer tái hiện trên đúng SHA

1. Checkout SHA cuối của PR. Mở các node Figma đã ghi, kiểm PNG đúng frame/trạng thái và tự chạy lệnh của assignee, đến đúng route với fixture đó. Lưu báo cáo mới và thông số AVD.
2. Đối chiếu từng màn theo checklist mục 2. Với màn dài, xem đầu, cuối và thanh đáy riêng. Kiểm theme và các thao tác thật liên quan đến phần UI đã sửa. Không dùng ảnh cũ hay ảnh chứa hộp thoại hệ thống làm bằng chứng.
3. Ghi kết quả theo mẫu bên dưới. Với lỗi, nêu vị trí, điều thấy ở Figma, điều thấy ở app và bằng chứng crop/overlay. Gửi **Request changes** nếu còn điểm chưa đạt. Assignee reply từng mục kèm SHA/ảnh mới. Reviewer chạy lại vùng sửa và các màn dùng chung component trước khi duyệt.
4. PR đính link frame/phiên bản, SHA, log build/test, `device_env.txt`, ảnh Android và báo cáo diff. Sau khi duyệt, lưu bộ ảnh Android theo SHA làm mốc cho lần sửa tiếp.

| Màn / trạng thái | Figma và SHA Android | Bố cục / chữ | Asset / viền / gradient | Sáng / Tối / EasyMode / thao tác | Kết quả và sai khác đã duyệt |
| --- | --- | --- | --- | --- | --- |
| Mã màn + route | Link hai node, SHA | Đạt hoặc lỗi cụ thể | Đạt hoặc lỗi cụ thể | Link ảnh hoặc đoạn chạy | Đạt / Cần sửa, ghi lý do |
