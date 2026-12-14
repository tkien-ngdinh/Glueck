# Review PR #89 · Nền Compose cho G1–G5

Diệp ơi, mình đề nghị **Request changes** cho commit `37f3dc6`. Phần bàn giao đã có bảng tra 39 màn, helper dùng chung và các hàm Preview cho ba màn ưu tiên. Mình muốn nhóm giữ các phần này. Có ba việc cần chốt trước khi các gói lấy mẫu đi triển khai. Cụ thể, cần sửa các component đang cho ra giao diện lệch frame, sửa hai màn mẫu đang đổi cả nội dung nghiệp vụ, và cho Quỳnh một đường chạy tái hiện được kết quả. [PR #89](https://github.com/tkien-ngdinh/Glueck/pull/89) · [Tiêu chí #69](https://github.com/tkien-ngdinh/Glueck/issues/69)

## Thứ tự sửa và cách nghiệm thu lại

@bicdiep bắt đầu bằng **S07 · Ghi chỉ số**. @doquynh1 kiểm S07 Sáng/Tối và chữ lớn trước khi Diệp áp dụng các component đã chỉnh cho S13, S04, S01 và S12. Vòng đầu tập trung vào đúng một form để hai người cùng thống nhất cách đo và nhận ra lệch ngay ở component dùng chung.

### Figma và file .fig

Mở trang **Glueck Android · Bản triển khai**, chọn đúng frame Sáng hoặc Tối qua link ở từng mục bên dưới. Ghi phiên bản hoặc ngày xuất cùng node ID vào PR. Nếu dùng bản cục bộ, chọn **Import** trong Figma và mở `Glueck Android - Ban trien khai.fig`. So tên frame, theme, kích thước và nội dung với phiên bản nhóm đã chốt. Ví dụ cặp S07 là `2062:1215` và `2062:1300`, đều rộng 412, cao 915. Bản import là bản sao độc lập. Nếu có chênh lệch phiên bản, dùng bản Glueck nhóm đã chốt và xuất lại PNG tham chiếu. Khi Glueck thiếu màn, nhân bản cặp Loopra gần nhất vào Glueck rồi chỉnh nội dung, theme và trạng thái trước khi code. [Trang Glueck](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-2) · [Hướng dẫn bản sao .fig](https://help.figma.com/hc/en-us/articles/8403626871063-Save-a-local-copy-of-files)

### Diệp sửa S07 theo thứ tự này

1. Giữ fixture tiếng Việt, thứ tự các trường và ảnh đại diện của frame. Đọc font, weight, size, tracking và line height của từng role. Hoàn thiện token và font thật để “Ghi chỉ số” render Google Sans Flex Bold 32. Kiểm cả dấu tiếng Việt. Nếu cần thay font/asset, gắn ảnh so sánh và xin duyệt trước khi đưa vào bộ chung.
2. Dựng hàng back/Lịch sử, tiêu đề, cụm avatar/camera, bốn trường, bộ chọn buổi và vùng CTA. Dùng số đo trong phụ lục để chọn padding, gap, alignment và shape. Giữ layout đáp ứng theo constraints. Ở chiều rộng 412, ô nhập cao 52, cụm chọn buổi kết thúc tại y708, CTA bắt đầu tại y831 và cách đáy 30. Khi bàn phím mở hoặc chữ lớn, kiểm vẫn cuộn tới và bấm được nút lưu.
3. Render Sáng/Tối và EasyMode từ commit sửa. So thứ tự và nội dung trước, rồi đến font, đường căn, kích thước và khoảng trống, cuối cùng là màu, icon, viền và bo góc. Cho mỗi khác biệt còn thấy được, ghi node + giá trị Figma + giá trị Android + vị trí Compose. Sửa ở token/component nếu lỗi lặp lại. Render lại cùng fixture tới khi Quỳnh đối chiếu được toàn bộ các điểm.
4. Đính ảnh Figma, Android và overlay của commit mới. Quỳnh xác nhận S07 dùng được làm mẫu, sau đó Diệp áp dụng vòng kiểm này cho bốn màn còn lại. Chỉ cập nhật ảnh chuẩn cho screenshot test sau khi duyệt.

### Tái hiện phép so sánh trên checkout của PR

Tải [bộ kiểm tra PR #89](./pr89-visual-check.zip) rồi giải nén. Gói gồm 10 PNG Figma theo mã màn/theme, `DesignCaptureTest.kt` đã dùng trong lần review này và `compare.py`. Tải [phụ lục HTML](./doi-chieu-figma.html) và mở bằng trình duyệt để tra số đo offline. Trên GitHub, mở file rồi chọn **Download raw file**.

- **Thiết bị.** Dùng AVD kiểm thử riêng, đặt viewport gần 412 × 915 dp. Lần review dùng Pixel 8, 1080 × 2400 px, 420 dpi, font scale 1.0 và tiếng Việt. Chụp toàn bộ vùng Compose, có các insets thuộc thiết kế. Ẩn điều khiển debug/gallery, giữ bottom bar thật trên màn có bottom bar. EasyMode là cấu hình riêng.
- **Chạy lại trên Windows.** Đặt file Kotlin vào `app/src/androidTest/java/com/glueck/app/review/`. Từ thư mục chứa Gradle wrapper, với một AVD kiểm thử đang kết nối, chạy các lệnh sau bằng PowerShell. Đặt Android SDK platform-tools trong PATH. Khi sửa fixture, cập nhật nhãn đích của `performScrollTo` theo đúng frame mới. Khi tách scaffold, gọi màn đã ghép scaffold ở entry test để ảnh chứa đầy đủ UI cần duyệt.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell cmd locale set-app-locales com.glueck.app --locales vi-VN
adb shell am instrument -w -e class 'com.glueck.app.review.DesignCaptureTest' com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

- **Lấy ảnh và chồng ảnh.** Kiểm kết quả instrumentation của commit mới. Để lấy riêng PNG S07 Sáng, chạy lệnh Python sau trong thư mục vừa giải nén. Đổi tên file cho theme, màn và EasyMode tương ứng. Python ghi bytes nguyên vẹn trên Windows. Cài Pillow trong môi trường Python dùng để so ảnh.

```powershell
python -c "import pathlib,subprocess; p='vi_S07_light_normal.png'; pathlib.Path(p).write_bytes(subprocess.check_output(['adb','exec-out','run-as','com.glueck.app','cat','files/review89/'+p]))"
python -m pip install Pillow
python compare.py figma/S07_light.png vi_S07_light_normal.png comparison/S07_light
```

- **Đọc kết quả.** `overlay.png` chồng ảnh 50%, `diff.png` làm nổi vùng lệch. Công cụ quy Android về đúng chiều rộng frame và giữ tỷ lệ. Với màn dài, so đầu màn trước. Khi so một viewport đã cuộn, dùng `--top N`, trong đó N là hàng thiết kế tương ứng với đầu viewport đã xác định từ mốc cuộn. Nếu nav cố định, so nav và nội dung cuộn riêng. Giữ nguyên mốc giữa các lần chạy để thấy cả sai lệch tích lũy. Không kéo giãn ảnh hay dịch từng component để che lệch. Kiểm trực tiếp layer khi viền glyph, bóng hoặc gradient có sai khác do trình render.
- **Tiêu chí duyệt chung.** Nội dung, thứ tự, hành động, font/weight, asset và màu theo đúng frame hoặc có quyết định duyệt ghi trong PR. So kích thước, gap và đường căn tại viewport chuẩn. Mức 1–2 dp là dung sai đề xuất cho làm tròn hoặc mép viền, không áp dụng cho nội dung, màu, font hay một chuỗi khoảng cách lệch cùng chiều. Kiểm riêng chữ Việt dài, phần cuối màn, EasyMode và vùng chạm. Chỉ số phần trăm pixel trùng tổng thể không đủ để duyệt một CTA sai hoặc một hàng dữ liệu bị mất.

| Màn | Quỳnh xác nhận trước khi đánh dấu đạt |
|---|---|
| S07 · Ghi chỉ số | Đúng tiêu đề, avatar/camera, pill, HA/badge, tabs. CTA 380×54 tại viewport chuẩn, màu Sáng #101828 / Tối #006B6D, chữ trắng. EasyMode đọc đủ, thao tác lưu tới được. |
| S13 · Trang chủ | Wordmark Fredoka 24, countdown Google Sans Flex SemiBold 42, đúng tỷ lệ icon/thẻ, timeline, ghi chú, hồ sơ và thẻ cuối khi cuộn. Thanh đáy chọn Trang chủ. EasyMode đọc hết hai nhãn đã bị cắt trong bản review. |
| S04 · Lịch uống thuốc | Tiêu đề Bold 34, hai số Medium 34, bộ lọc có chevron, progress cao 10, icon liều 60. Đủ 3 lượt sắp tới + 3 lượt đã qua gồm 12:00, màu nhấn đúng ở Tối. Thanh đáy chọn Thuốc. |
| S01 · Hồ sơ | Ảnh avatar và banner, đúng ba tab, số liệu và chú thích trong hai tile. Đủ nhóm Hồ sơ, Tùy chọn, Đăng xuất và thanh đáy chọn Hồ sơ. Truy được cặp Loopra nguồn và frame Glueck. Bàn giao riêng ví dụ màn hoặc trạng thái còn thiếu theo #69. |
| S12 · Thẻ khẩn cấp | Có ICE, tên chủ hồ sơ, ngày cập nhật, hai liên hệ có ảnh và ba tùy chọn chia sẻ đúng nhãn, icon, màu và thứ tự bật/bật/tắt. Đối chiếu cả hai theme. |


## Kết quả chạy lại và mức độ lệch

Mình đã so 5 màn ở cả Sáng/Tối, đọc **2.414 layer** trong file `.fig`, gồm **310 layer chữ**. Đã kiểm tên và weight trong cả bốn file font TTF của Android. [Phụ lục đối chiếu từng màn, từng nhãn và từng layer](./doi-chieu-figma.html)

| Chi tiết | Frame Glueck | Android Normal trên Pixel 8 |
|---|---|---|
| S13 · tiêu đề thương hiệu | Fredoka SemiBold 24 | Plus Jakarta Sans Bold 20sp |
| S13 · “12 phút” | Google Sans Flex SemiBold 42, tracking −1,77 px | Plus Jakarta Sans Bold 24sp, tracking −0,02 em |
| S13 · “Chăm sóc” | Google Sans Flex Bold 22 | Plus Jakarta Sans SemiBold 18sp |
| S04 · “Lịch uống thuốc” / giá trị “14” | Bold 34 / Medium 34 | Bold 24sp cho cả hai |
| S07 · “Ghi chỉ số” | Google Sans Flex Bold 32, tracking −1,12 px | Plus Jakarta Sans Bold 24sp, tracking −0,02 em |
| S07 · khoảng từ đáy thanh chọn buổi đến đầu nút lưu | 123 đơn vị thiết kế | Khoảng 32 dp trên ảnh render, thiếu khoảng 91 dp |
| S12 · switch bật | 44×26 | Khoảng 51×32 dp trên vùng nền đã tô |
| S13 · thẻ hành động Bàn giao / Nhật ký / Lịch khám | 120×118 mỗi thẻ | Khoảng 119×89 dp phần nền nhìn thấy |
| S04 · phần tổng quan | 380×334 | Khoảng 377×265 dp phần nền nhìn thấy |

Các số trên đo ở chiều rộng thiết kế 412 và Android 411,4 dp, font scale 1.0. Với thẻ và nút, vùng màu trên ảnh Android có thể nhỏ hơn khung layout khoảng 1–2 dp do viền. Riêng khoảng cách 123 so với 32 được đo giữa hai component nên không phụ thuộc status bar. Lề màn 16 và chiều cao 52 của trường nhập S07 đã có trong code. Những điểm đó có thể giữ khi sửa hình dáng, trục chữ và khoảng cách giữa các cụm.

**EasyMode có lỗi nhìn thấy được.** Ở S13, “Hồ sơ và bằng chứng” và “Chuẩn bị hồ sơ khám” bị rút gọn ngay trong fixture tiếng Việt. Code dùng một dòng với ellipsis cho phụ đề thẻ và chữ timeline. Diệp cho các dòng này xuống hàng hoặc đổi cách xếp badge khi chữ lớn, giữ đủ nhãn và vùng chạm. [Phụ đề thẻ](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L354) · [Dòng timeline](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L645)

**Kiểm chứng kỹ thuật.** Mình chạy lại `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` trên mã nguồn của commit. Có 320 unit test đạt, 0 bỏ qua, lint có 0 lỗi và 47 cảnh báo, APK Debug build thành công. Trên Pixel 8, mình mở app từ launcher, kiểm TopBar, mở các Preview qua Android tooling và chạy thêm 16 ca instrumentation tạm. 28 ảnh trong phụ lục được xuất từ Compose View, gồm 10 trạng thái Normal, 6 trạng thái EasyMode và 12 ảnh sau khi yêu cầu cuộn tới phần cuối. Các bài kiểm chụp ảnh chạy bên ngoài nhánh PR. Kết quả build và test xác nhận khả năng chạy. Tiêu chí nghiệm thu giao diện vẫn cần người duyệt đối chiếu với Figma. [CI của commit](https://github.com/tkien-ngdinh/Glueck/actions/runs/49283876678/job/151633371684)

## Sửa nền dùng chung ngay trong #69

1. **Chốt typography từ file .fig.** Phần nội dung của năm màn dùng Google Sans Flex. Riêng chữ “Glueck” trên S13 dùng Fredoka SemiBold 24. Ở commit đang review, các role chữ được dùng tại đây đều lấy Plus Jakarta Sans. Đây là cấu hình kế thừa mà #69 cần điều chỉnh. Đề nghị Diệp ánh xạ font, weight, size, line height và tracking theo từng vai trò thực tế, kiểm tiếng Việt có dấu. Ví dụ S04 dùng Bold 34 cho tiêu đề và Medium 34 cho số liệu. S01/S07/S12 dùng Bold 32 cho tiêu đề. S13 dùng SemiBold 42 cho đếm ngược, Bold 22 cho tiêu đề nhóm. Code đang đưa các tiêu đề trên, số liệu và countdown về cùng `headlineMedium` Bold 24, tiêu đề nhóm về `titleLarge` SemiBold 18. Tạo role riêng cho các vai trò có thiết kế khác nhau. Nếu nhóm chọn font thay thế, đưa hai mẫu render có cùng nội dung cho người chốt thiết kế duyệt trước. [Typography hiện tại](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/designsystem/Type.kt#L12)
2. **Bàn giao một manifest theo frame.** Với mỗi mã màn và theme, lưu node ID, phiên bản Figma hoặc ngày xuất, PNG ở 1×, kích thước frame, tên composable/Preview và dữ liệu mẫu tiếng Việt. Đưa vào repo font/asset được phép dùng kèm nguồn, resource ID và fallback. Phân biệt asset ảnh hồ sơ có ảnh, chưa có ảnh, logo thương hiệu, icon chức năng. Gắn mỗi variant dùng chung với một ví dụ Figma cụ thể, gồm pill form, tab riêng của S01, status badge, CTA Sáng/Tối, nav item chọn/chưa chọn. Các giá trị đặc thù của một màn nằm trong spec màn đó.
3. **Cho cả nhóm một lệnh tái hiện.** Từ checkout sạch, một lệnh hoặc Gradle task phải dựng được Preview dùng fixture cố định và xuất ảnh theo mã màn. Chốt viewport rộng 412 dp, mật độ, locale vi-VN, font scale 1.0, theme và bộ dữ liệu. Khi đo, dùng cùng vùng nội dung, đánh dấu insets, bỏ chrome của gallery, giữ đúng thanh đáy của app. Chụp phần cuộn dưới hoặc ảnh dài cho S01/S04/S13. EasyMode chụp riêng và kiểm chữ Việt dài, vùng chạm, cuộn tới CTA.
4. **Tách hai lần kiểm ảnh.** Lần đầu Diệp và Quỳnh đặt ảnh Android cạnh frame, thêm lớp chồng bán trong suốt để kiểm cạnh thẻ, trục chữ, mép ảnh, nút, khoảng cách và màu. Mọi khác biệt có chủ đích ghi theo node, lý do và quyết định duyệt. Chỉ sau lần này mới lưu ảnh Android đã duyệt làm ảnh chuẩn cho screenshot test. Những PR sau render lại đúng cấu hình và xuất ảnh chênh lệch cho reviewer. Với ảnh động, thanh hệ thống hoặc chữ raster khác giữa hai trình render, khoanh đúng vùng và mô tả sai số. Người duyệt xác nhận mỗi lần thay baseline.
5. **Áp dụng vào PR của G1–G5.** Trong mẫu mô tả PR, người làm điền frame Sáng/Tối, screenshot từ SHA đang xin duyệt, token/component/asset đã dùng và khác biệt đã được chấp thuận. Khi Glueck thiếu màn, nhân bản cặp Loopra gần nhất vào Glueck, chỉnh nội dung và theme, chốt frame mới trước Compose. Với ví dụ S01, cặp nguồn thực tế mở thẳng tại [53 Account Android Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-100548) và [53 Account Android Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=51-110804). Quỳnh thử trọn quy trình trên một màn hoặc trạng thái mới trước khi xác nhận bàn giao #69.

## 1. S07 · Form và nút lưu

- Trong Figma, trường nhập cao 52, bo tròn hai đầu, kể cả ô “HA”. Android dùng cùng một góc bo 14 dp cho ô đơn vị và trường giá trị, nên cả form trông vuông hơn. Ảnh hồ sơ được thay bằng chữ “MA”. Diệp bổ sung kiểu ô pill vào `GlueckLabeledInputBox`, dùng ảnh mẫu cho trạng thái có ảnh, và giữ chữ cái cho trạng thái thiếu ảnh. [Component nhập liệu](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/GlueckUiHelpers.kt#L281)
- Ở frame Tối, “Lưu chỉ số” có nền teal và chữ trắng. Trong PR nút có nền gần trắng vì dùng `Inverse`. Frame đặt nút ở đáy vùng an toàn, còn code đặt ngay sau nhóm “Thời điểm” bằng một `Spacer` cố định trong cột cuộn. Cần ghép form và vùng hành động sao cho ở viewport chuẩn nút nằm đúng đáy, đồng thời vẫn đọc và bấm được cả nút khi bật chữ lớn. Kiểm lại kích thước nút “Lịch sử” và khoảng trống giữa bộ chọn buổi với nút lưu. [Figma Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1215) · [Figma Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1300) · [Ảnh Android của PR](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/previews/S07_light.png) · [Compose](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L1202)

## 2. S13 · Trang chủ và thanh điều hướng chung

- Bố cục đã có đúng thứ tự tìm kiếm → nhắc lịch → chăm sóc → hôm nay. Tuy nhiên, ở thẻ nhắc lịch, “12 phút” trong Figma là điểm nhấn lớn nhất. Ở ảnh Android, con số gần bằng cỡ tiêu đề nhóm. Hai thẻ “Gia đình” và “Thuốc” cũng có cụm icon nhỏ hơn tương đối so với diện tích thẻ. Thanh đầu dùng chữ “MA” thay ảnh hồ sơ. Diệp đối chiếu ở cùng chiều rộng, chỉnh cỡ countdown, tỷ lệ icon/thẻ và bộ ảnh mẫu trước khi đóng các thành phần này cho nhóm. [Figma Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1615) · [Figma Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-2012) · [Ảnh Android của PR](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/previews/S13_light.png) · [Compose](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L62)
- S13, S04 và S01 đều có thanh đáy nổi tối màu với 5 icon trong Figma. Tab chọn có nền pill ngang. Preview của ba màn gọi riêng phần thân, thiếu thanh đáy. Trong shell thật, `GlueckBottomBar` lại vẽ chữ dưới cả 5 icon và vùng sáng quanh icon 36 dp. Cần ghép một scaffold mẫu cho đúng các màn có thanh đáy, chỉnh trạng thái chọn theo frame và giữ nhãn truy cập cho TalkBack. Quỳnh kiểm cả tab đầu, tab thuốc và tab hồ sơ. [Preview S13](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L1769) · [Thanh đáy trong shell](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/GlueckApp.kt#L180) · [Cách vẽ tab](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/GlueckBottomBar.kt#L149)

## 3. S04 · Thẻ tổng quan và danh sách liều

- Figma gom hai số “Đã xác nhận / Còn lại” vào một khối nền chung, với hai vùng có độ nổi khác nhau. Android vẽ hai thẻ cùng màu, mỗi thẻ một đường viền. “Tháng 12” trên frame là pill có chevron, code dùng badge tĩnh. Dòng liều thứ hai trên Figma có nền nhấn nguyên hàng. Diệp phục hồi các trạng thái thị giác đó trong mẫu và chụp cả phần danh sách “Đã qua” khi cuộn. [Figma Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-645) · [Figma Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-928) · [Ảnh Android của PR](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/previews/S04_light.png) · [Compose](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L749)
- Theme Tối còn mất tín hiệu phân nhóm. Frame dùng vạch cam ở “Tổng quan”, xanh lá ở “Lượt tiếp theo”, aqua ở “Đã qua”. Code cấp cùng `colorScheme.primary` cho cả ba. Khóa màu theo vai trò và theme, kiểm cùng thanh tiến độ và badge để các màn lịch sau lấy đúng mẫu. [Frame Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-928) · [Vạch tổng quan](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L741) · [Vạch lượt tiếp theo](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L887) · [Vạch đã qua](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L947)

## 4. S01 · Hồ sơ sức khỏe và mẫu bổ sung từ Loopra

- Figma dùng bộ tab “Tổng quan / Hồ sơ / Tài liệu”, hai thẻ “Tài liệu theo dõi / Lần khám gần nhất”, nhóm “Hồ sơ”, nhóm “Tùy chọn” và nút “Đăng xuất”. Android đổi tab thành “Tổng quan / Tài liệu / Liên hệ”, thay hai thẻ bằng lượt thuốc và chỉ số, kết thúc sau ba dòng của nhóm “Hồ sơ”. Avatar ảnh thành chữ “MA”. G1 sẽ lấy nhầm cả cấu trúc màn nếu sao chép mẫu này. Diệp dựng lại thứ tự, nhóm nội dung, ảnh, màu nền hai thẻ và thanh đáy, rồi chụp cả phần dưới. [Figma Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-215) · [Figma Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-428) · [Ảnh Android của PR](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/previews/S01_light.png) · [Compose](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L1315)
- Tài liệu gọi S01 là ví dụ thêm màn, nhưng S01 đã nằm trong danh sách 25 màn được bàn giao từ đầu. Link `6:4` mở cả trang Loopra. Tiêu chí #69 yêu cầu thử quy trình trên **một màn còn thiếu hoặc một trạng thái phụ cần có**. Có thể chọn một trạng thái phụ nhỏ, ghi rõ tên và lý do, gắn link tới từng frame nguồn Sáng/Tối, từng frame Glueck sau khi nhân bản, và Preview tương ứng. Như vậy người nhận có thể đi hết luồng từ nguồn đến code. [Tài liệu đang bàn giao](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/DESIGN_SYSTEM.md#L187) · [Issue #69](https://github.com/tkien-ngdinh/Glueck/issues/69)

## 5. S12 · Thẻ thông tin khẩn cấp

Frame mở bằng huy hiệu **ICE**, tên chủ hồ sơ, mô tả và ngày cập nhật. Bên dưới là liên hệ có ảnh và ba tùy chọn chia sẻ, gồm “Bản chia sẻ tối thiểu”. Mẫu Android đổi khối đầu thành **SOS** với lời nhắc giữ để gọi 115 và chia sẻ vị trí. Khối trong code là một `Surface` tĩnh. Mục “Bản chia sẻ tối thiểu” cũng thành cảnh báo bất thường tự động. Đây là khác biệt về hành động người dùng được hứa và thông tin được chia sẻ. Để #80 lấy đúng mẫu, Diệp khôi phục thẻ ICE, dữ liệu nhận diện, liên hệ và ba tùy chọn đúng frame. Phần này chỉ cần dữ liệu mẫu theo phạm vi #69. [Figma Sáng](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1389) · [Figma Tối](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1500) · [Ảnh Android của PR](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/previews/S12_light.png) · [Compose](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L1459)

## Các số đo cần sửa khi dựng lại năm màn

Tọa độ dưới đây tính từ góc trái trên của frame thiết kế rộng 412. Android so ở font scale 1.0, dùng dp cho bố cục và sp cho chữ. **Phụ lục HTML đi kèm** có từng nhãn Sáng/Tối, màu, khoảng cách chữ, khung layer, ảnh Android render lại và số đo có thể lấy từ cây giao diện.

| Màn | Thành phần trong file .fig | Sai khác cần xử lý trong Compose |
|---|---|---|
| S13 | Wordmark Fredoka SemiBold 24 tại x68, y58. Logo 44×44, ảnh đại diện 38 trong vòng 44. | Wordmark dùng headlineSmall 20 Bold. Hộp logo 42 và avatar chữ MA. Dùng đúng logo, ảnh và bộ chữ thương hiệu. |
| S13 | Ô tìm kiếm 380×56 tại (16,114), nút Hỏi 87×46. Thẻ nhắc 380×181 tại (16,188), hai nút đầu thẻ 44. | Nút Hỏi co theo text/padding. Hai nút hero 40. Đặt đúng kích thước thị giác và khoảng thở cho countdown 42. |
| S13 | Hai thẻ 185×140, cách 10. Nền icon Gia đình ~71×71 và Thuốc ~74×74. Ba thẻ dưới 120×118, hai icon nền ~54. | Code dùng khoảng 12 giữa thẻ, hai nền icon 54 với glyph 26, ba thẻ dưới dùng nền 40 với glyph 20. Giữ tỷ lệ và kiểm riêng artwork lịch. |
| S13 | Timeline 380×244. Nội dung bắt đầu x124, có đường nối các mốc và nền nhấn riêng dòng đầu. Hồ sơ gia đình dùng 2 thẻ 185×120. Thẻ cuối 380×104 có nền chuyển sắc. | Helper timeline vẽ từng chấm rời. Ghi chú, badge và ba cột cần căn theo frame. Hai icon hồ sơ 36 so với 40. Thẻ cuối dùng card thường, icon 48 so với nền icon ~56. |
| S04 | Tab 380×52. Tiêu đề 34 Bold, hai số 34 Medium, tiêu đề nhóm 18 SemiBold. Bộ lọc tháng 110×36, bộ lọc lịch sử 98×36, cả hai có chevron. | Ba tiêu đề/số lớn đang về 24 Bold. Tiêu đề nhóm 16. Hai bộ lọc dùng badge không có chevron. |
| S04 | Thanh tiến độ rộng 340, cao 10, ba đoạn khoảng 194/104/37. Icon liều 60×60. Sáu lượt được chia 3 sắp tới + 3 đã qua. | Thanh cao 6 với trọng số 55/30/15. Icon 42. Lịch sử thiếu lượt 12:00. Danh sách thêm divider, thiếu nền nhấn nguyên dòng thứ hai. Có thêm DisclaimerBanner dưới nút Xem cả lịch. Giữ nội dung bắt buộc đã được duyệt nếu có, ghi rõ khác biệt vào frame. |
| S07 | Nút back 48. Lịch sử 132×40. Ảnh 72×72, giữ cụm ảnh/huy hiệu 76. Bốn hàng nhập lần lượt bắt đầu y280/374/468/562, cao 52. | Back có vùng chạm và vòng vẽ riêng. Giữ vùng chạm, chỉnh phần nhìn. Nút Lịch sử co theo nội dung, ảnh là chữ. Sửa pill, căn trục và khoảng nhãn tới ô. |
| S07 | Bộ chọn buổi ở y656, cao 52. CTA tại (16,831), 380×54, cách đáy 30. Nền nút Sáng #101828, Tối #006B6D, chữ trắng ở cả hai. | CTA chữ 14 thay vì 16 SemiBold, màu nền Tối #F5F5F7. Cột cuộn đặt nút sát dưới phần nhập, tạo khoảng trống ở vị trí khác Figma. |
| S01 | Hai nút tròn 44 là chuông và cài đặt. Hero 380×150. Avatar ngoài 100, lớp ảnh 90. Bộ tab chỉ rộng 278×44, chỉ nền tab chọn. | Hero đã đúng chiều cao 150. Icon thứ hai là quả địa cầu. Avatar 96 và hiển thị chữ. Component tab kéo đầy bề ngang và vẽ nền cho cả hàng. |
| S01 | Cụm thống kê 380×124, hai tile 181×112, có dòng giải thích. Hai nhóm danh mục mỗi nhóm 380×264, cuối là Đăng xuất 380×52. | Khác dữ liệu và màu hai tile, mất hai chú thích, giá trị bên phải từng hàng, toàn bộ nhóm tùy chọn và nút Đăng xuất. |
| S12 | Card ICE 380×98 tại (16,170), huy hiệu 64, xuất hiện tên/ngày cập nhật. Hai ảnh liên hệ 44, tên và mô tả bắt đầu x90. | Badge SOS đúng cỡ 64 nhưng đổi ý nghĩa, thiếu tên và ngày. Avatar chữ MA/BS, nội dung và mối quan hệ khác frame. |
| S12 | Ba tùy chọn trong card 380×223 bắt đầu y520. Ô icon 44. Switch 44×26 tại x334. Màu bật ở Sáng là xanh đen, Tối là xanh lá. | Code dùng bộ icon tim/thuốc/chuông, nền tile chung, Material Switch và màu theo theme mặc định. Cần đúng icon khiên/khóa/người, màu riêng từng ô, giữ thứ tự bật/bật/tắt. Có thêm DisclaimerBanner bên dưới. |
| S13/S04/S01 | Thanh đáy 372×72, x20, cách cuối frame 24. Tab chọn có nền 100×56. | Preview bỏ thanh đáy. Shell vẽ chữ dưới mỗi icon, không tạo pill 100×56 cho tab chọn. |
| Năm màn | Các frame Tối có màu nền và những lớp sáng nhẹ ở rìa. | Năm hàm mẫu bắt đầu bằng nền phẳng. So phần nền ngoài card ở cả hai theme, tách lớp nền trang khỏi gradient của hero. |

## 6. Đường chạy và bằng chứng để Quỳnh duyệt lại

- Mô tả PR chỉ tới nút **Preview UI** trong Debug. Ở commit này, phần `actions` của TopBar chỉ có nút ngôn ngữ. `ShowcaseGalleryOverlay` có định nghĩa nhưng không có nơi gọi trong `app/src`. Diệp nối gallery vào Debug hoặc sửa hướng dẫn sang từng entry Preview chạy được từ checkout. Ảnh dùng để duyệt cần ẩn thanh chọn màn và thanh đổi theme của gallery vì chúng chiếm chiều cao, đặc biệt ở S07. [TopBar](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/GlueckApp.kt#L167) · [Gallery](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/app/src/main/java/com/glueck/app/core/ui/DesignSystemShowcase.kt#L1688)
- Hai file offline S11 Sáng/Tối giống nhau từng byte. Kiểm cả hai frame nguồn trong `.fig` cho thấy cùng 137 layer mỗi frame và cùng các màu nền, gradient theo thứ tự. Chỉ riêng việc PNG trùng nhau chưa đủ kết luận Diệp xuất nhầm. Gắn hai link nguồn và ghi nhận nếu hai biến thể cùng dùng một giao diện cuộc gọi. Với S04/S07, board tổng có ảnh nhưng chưa có cặp ảnh riêng đặt cạnh Android ở cùng viewport như #69 yêu cầu. [Danh mục offline](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/figma/README.md) · [Ảnh Android hiện có](https://github.com/tkien-ngdinh/Glueck/blob/37f3dc649a21ad835100ef8d7d65598441131db0/docs/assets/previews)
- Khi gửi lại, nhờ Diệp gắn cặp **frame Glueck + ảnh render từ commit sửa** ở 412 dp chiều rộng cho S13, S04, S07 và mẫu bổ sung, mỗi màn đủ Sáng/Tối. Chụp thêm phần dưới cho màn dài, S12 sau khi sửa và trạng thái tiếng Việt chữ lớn để Quỳnh kiểm được nhãn, badge, CTA. Gắn link file asset dùng trong app cho avatar/minh họa đã chọn. Quỳnh mở trên checkout, đối chiếu từng điểm trên rồi chốt #69 cho năm gói.



