# Kịch Bản Thuyết Trình & Demo Live Milestone — **Glueck (`CSC13009`)**

> **Vai trò:** **Nguyễn Đình Trung Kiên (`@tkien-ngdinh`)** — Presenter chính (góc nhìn CEO/Tech Lead) · **Phối hợp bấm máy Android thật:** **Uyên (`@nguyenthanhhauyen`)**  
> **Thời lượng mục tiêu:** **15 phút** (`00:00 – 15:00`) · **Thời gian học & tập duyệt:** **5–6 tiếng**  
> **Mục tiêu kép:** (1) Thuyết phục như sản phẩm thương mại giàu tiềm năng, (2) Đánh trúng **100% chủ điểm môn học (`W01–W11`)** & tránh sạch các lỗi mất điểm từ bảng điểm lớp trước (`Layout chưa đúng`, `Không truy xuất được mã nguồn`, `Thiếu video/chạy thật`).

---

## 0. Bản Đồ Chuẩn Bị & Chiến Thuật Trước Giờ G

### 0.1. Bộ Link Mở Sẵn Trên Trình Duyệt (Tab 1 → 5)
1. **GitHub Repo:** https://github.com/tkien-ngdinh/Glueck
2. **GitHub Project #3 (Kanban SSOT):** https://github.com/users/tkien-ngdinh/projects/3
3. **Google Sheet Tracking & QA:** https://docs.google.com/spreadsheets/d/1tLBeIywJNOXLRiAWWmXc-DDDozBXcVTjn2WeD5GcCGg/edit
4. **Google Doc Hub & Báo cáo:** https://docs.google.com/document/d/1INEVTzQc4BSPfHBn0KjuGWkxI3GDutGdVkjXx4xeE5Y/edit
5. **Figma Glueck (Sáng/Tối):** https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-2

### 0.2. Thiết Bị & Dữ Liệu Persona Cho Demo Live (Uyên chuẩn bị sẵn trước khi vào)
- **Máy Android thật chính (chiếu màn hình cho thầy):** Cài APK build từ `main` (`1b9b878`, đã merge tới `PR #104`).
  - **Chế độ `FIREBASE` / `EMULATOR` (ưu tiên):** Đăng nhập sẵn **`owner@glueck.local`** (bắt buộc dùng email `DemoAccounts` để `FirebaseAuthRepository` tự gán `activeProfileId = "profile-self-001"` và `CareRole.OWNER`; email lạ sẽ ở `activeProfileId = null`), máy phải **đặt sẵn khóa màn hình / vân tay** để `BiometricPrompt` (`C16`) mở được; **nạp sẵn `dav_catalog.sqlite` + `.sha256` vào `filesDir`**; **copy sẵn `householdId` cho `S05`**; **tạo sẵn ít nhất 1 liều uống `S04` cho ngày `18/12`** (liều cũ trong Firestore hết hạn qua 0h).
  - **Nếu dùng APK `FAKE` dự phòng:** Chạm logo trên màn Login để mở bảng chọn vai trò (**Chủ hồ sơ**); `PR #104` đã sửa `FakeG2MedicationReadApi` để không ẩn liều hôm trước, nhưng lưu ý `S16` chỉ hiện hộp thoại *"Xác thực (mô phỏng)"*.
- **Máy Android thật phụ (của Uyên):** Đăng nhập **`external_helper@glueck.local`** để test đối ứng `C02`, `C09`, `C25`, `C11`.
  - **Lưu ý đặc biệt cho `C11` LiveKit:** Firebase project đang dùng gói **Spark Free** (chưa bật Blaze nên Cloud Functions chưa deploy lên Cloud). Muốn gọi `C11` LiveKit thật phải nối **Emulator Suite trên laptop (`0.0.0.0`, đã sửa ở `PR #102`) + LiveKit Cloud** và cho máy Uyên **mở sẵn màn `S11`** (vì `T02b` FCM đang ở `PR #105` chưa merge). Nếu chạy APK `FIREBASE` Spark thuần hoặc `FAKE` thì bỏ qua gọi thật.
- **Dữ liệu gia đình của Kiên đã seed sẵn trên `profile-self-001` (POV ngôi thứ nhất):**
  - Hồ sơ **Mẹ của em (65 tuổi)** — đơn thuốc mẫu, ghi chú riêng tư `C16`, bộ hồ sơ offline `C19`, liều `S04` ngày `18/12`.
  - Dữ liệu **cháu nhỏ (`S08`) & khám (`S06`)** — seed sẵn chỉ số cân nặng/chiều cao `C08` WHO trên `profile-self-001` (vì `LiveGrowthRoute` dùng `activeProfileId` hiện tại) và sẵn lần khám `visit-01` cho `S06`.

---

## 1. Phần 1 — Mở Đầu Thương Mại, Ý Nghĩa Glueck & Câu Chuyện Pivot (`00:00 – 01:15` · Tối đa 3 câu)

> **Lưu ý:** Phần này **CHỈ NÓI ĐÚNG 3 CÂU** thật dứt khoát, ánh mắt tự tin như CEO đang pitch sản phẩm. Uyên lúc này để màn hình chờ ở **`APP-SPLASH` / `APP-INTRO`** hoặc logo app.

1. **Câu 1 (Ý nghĩa Glueck + Painpoint & Giá trị thương mại):**  
   > *"Thưa thầy, **Glueck** — bắt nguồn từ chữ **Glück** trong tiếng Đức nghĩa là **'hạnh phúc và bình an'** — ra đời để giải quyết nỗi lo rất thật của các gia đình Việt: đơn thuốc giấy rời rạc, nguy cơ uống trùng liều khi nhiều người cùng chăm và việc chia sẻ hồ sơ thiếu kiểm soát."*
2. **Câu 2 (Bối cảnh 2 tuần reject → <3 tuần tái thiết):**  
   > *"Sau khi ý tưởng trước đó (Taroshimaya) buộc phải dừng lại sau 2 tuần phát triển, cả nhóm đã tức tốc tái cấu trúc từ con số 0 vào ngày 28/11, và chỉ trong **20 ngày (chưa đầy 3 tuần)** chúng em đã dựng hoàn chỉnh kiến trúc 5 gói cô lập với **243 commits** trên `main` và **41/45 issues** hoàn tất."*
3. **Câu 3 (Dẫn vào Demo Live POV ngôi thứ nhất):**  
   > *"Hôm nay, thay vì slide lý thuyết, em và bạn Uyên sẽ lấy chính **câu chuyện chăm sóc gia đình của em** để demo trực tiếp trên máy Android thật, chứng minh từ trải nghiệm sản phẩm, chiều sâu kỹ thuật môn học cho đến kỷ luật mã nguồn và Git."*

---

## 2. Phần 2 — Demo Live Theo POV Ngôi Thứ Nhất ("Gia Đình Của Em") (`01:15 – 11:00` · 9 phút 45 giây)

> **Nguyên tắc vàng khi diễn:** Kiên nói theo ngôi thứ nhất (*"em", "mẹ em", "cháu nhà em", "người hỗ trợ"*) + chêm **giải thích thuật ngữ ngay trong câu**; Uyên ngồi cạnh bấm đúng màn theo hiệu lệnh `[Uyên bấm]` và luôn giữ nhịp chậm, rõ tay để thầy kịp nhìn UI.

### Cảnh 1 (`01:15 – 02:45` | 1p30s): Em & Mẹ — Khởi động, Figma UI, Song ngữ & `EasyMode`
*Đánh trúng chủ điểm môn học: `W02–W03` Localization + Lifecycle Persistence, `W05–W06` Jetpack Compose + Figma Sáng/Tối.*

| Nhịp `[Uyên bấm]` | Lời thoại của Kiên (kèm giải thích thuật ngữ inline) |
|---|---|
| **1. Mở app:** `Splash` → `Intro 01–03` → `APP-LOGIN` (Figma thật đã nối ở `PR #103`, đăng nhập `owner@glueck.local`; nếu dùng `FAKE` thì chạm logo trên Login chọn *"Chủ hồ sơ"*, Back quay lại Intro) → đáp vào **`S13` Trang chủ** (đã sửa lỗi khởi tạo ở `PR #102` + Search mở `ModalBottomSheet` lọc nhanh ở `PR #103`). | *"Câu chuyện bắt đầu khi **em** cài Glueck để quản lý sức khỏe cho **mẹ em** lớn tuổi ở nhà và **cháu nhỏ** trong gia đình. Ngay từ màn hình chào, toàn bộ giao diện được thiết kế hệ thống trên Figma với **Jetpack Compose** và **Material 3** — tức bộ giao diện khai báo chuẩn hiện đại của Android — giúp giữ căn lề và độ tương phản đồng nhất cả chế độ Sáng lẫn Tối, khắc phục triệt để lỗi lệch layout."* |
| **2. Mở Cài đặt (`SettingsScreen` qua Avatar trên `S13` Home — lưu ý `TopAppBar` có nút Quả cầu đang ẩn trên các màn full-screen Figma):** Bấm dòng **`"Ngôn ngữ"`** riêng (vừa tách sạch khỏi `"Thiết bị đăng nhập"` trong **`PR #104`**) để đổi `VI → EN` rồi về `VI`; bật công tắc **`"Chế độ chữ lớn"` (`EasyMode`)** và đổi nhanh Sáng/Tối. *(Nếu cần, tắt hẳn app mở lại 1 lần để chứng minh không mất ngôn ngữ).* | *"Điểm ăn tiền đầu tiên cho gia đình đa thế hệ là khả năng tiếp cận: chỉ một chạm ngay trong màn hình Cài đặt, **em** có thể chuyển toàn app sang **Song ngữ Anh–Việt tức thời** nhờ **AppCompat Per-App Locales** — tức hệ điều hành tự lưu ngôn ngữ đã chọn qua vòng đời app, tắt mở lại vẫn giữ nguyên. Còn khi đưa máy cho **mẹ em** mắt kém dùng, chỉ cần bật **`EasyMode`**, toàn bộ hệ thống chữ tự phóng to và giữ vùng chạm tối thiểu `48dp` để mẹ em không bao giờ bấm nhầm."* |

---

### Cảnh 2 (`02:45 – 05:30` | 2p45s): Chuỗi Thuốc An Toàn Cho Mẹ Em (`G2 · C03, C04, C05, C21, T02a`)
*Đánh trúng chủ điểm môn học: `W07` SQLite/Local DB, `W08` Local Notification & Services, `W09` Coroutines/Flow.*

| Nhịp `[Uyên bấm]` | Lời thoại của Kiên (kèm giải thích thuật ngữ inline) |
|---|---|
| **3. Tab Thuốc (`S03`):** Mở luồng nhập đơn thuốc mẫu của mẹ, chụp/chọn ảnh chạy OCR nhận diện text → gõ/chọn tìm tên thuốc trên danh mục DAV. | *"Nỗi đau lớn nhất khi **em** đi học hay đi làm xa mà ở nhà mẹ có bệnh nền là đơn thuốc giấy dễ thất lạc hoặc đọc nhầm tên thuốc. Khi **em** đưa đơn của mẹ vào luồng **C03**, app chụp/chọn ảnh an toàn qua **`FileProvider` kết hợp `ML Kit Text Recognition`** — tức bộ nhận diện ký tự quang học ngay trên thiết bị — để bóc tách tên thuốc, rồi đối chiếu ngay với **55.030 đầu thuốc chính thức của Cục Quản lý Dược Việt Nam (DAV)**."* |
| **4. Chỉ vào danh sách ứng viên DAV hiện ra ngay lập tức:** Xác nhận chọn 1 thuốc vào đơn. | *"Điều đặc biệt về kỹ thuật — đồng thời là lợi thế cạnh tranh bản địa tại Việt Nam — là toàn bộ 55 nghìn dòng thuốc đó được tra cứu **offline hoàn toàn dưới 10 mili-giây** bằng **SQLite FTS5** — nghĩa là cơ chế đánh chỉ mục tìm kiếm toàn văn ngay trên máy — kèm kiểm tra **mã băm SHA-256** để chống sai lệch dữ liệu. App cũng giữ nguyên quy tắc an toàn y tế: hóa đơn mua thuốc chỉ nhập kho, không tự ý đẻ ra lịch uống nếu **em** chưa xác nhận."* |
| **5. Tab Lịch uống (`S04`) & Kho thuốc (`S05`):** Bấm xác nhận **"Đã uống"** liều ngày `18/12` *(cụm nút Xác nhận/Hoãn đã được giãn khoảng cách trong `PR #104`)* → hiện thông báo *"Đã trừ số lượng ở lô liên kết"* → sang Kho thuốc (`S05`), dán `householdId` *(ở `FIREBASE`)* và chỉ số lượng lô *(lưu ý: số thống kê tuần `"Đã nhập 12 / Đã cấp 8 hộp"` là mẫu cố định, không nhảy theo nút uống; tránh 4 nút lối tắt phụ trên `S05` và nút `S17`)*; mở lướt Sổ tiêm (`S21`) của cháu. | *"Sau khi chốt đơn, **T02a AlarmManager** sẽ đặt lịch nhắc chính xác ngay cả khi điện thoại vào chế độ ngủ sâu **Doze Mode** hay vừa khởi động lại máy. Khi **em** bấm xác nhận **'Đã uống'**, hệ thống thực thi một **Firestore Transaction có tính Idempotent** — tức là giao dịch nguyên tử chống ghi trùng: kể cả khi **em** và người nhà cùng bấm xác nhận một lượt thuốc hay mạng chập chờn gửi lại hai lần, **kho thuốc gia đình (`S05`) chỉ trừ tồn đúng 1 lần duy nhất**, dứt điểm cảnh uống trùng liều hay sai lệch tồn kho."* |

---

### Cảnh 3 (`05:30 – 08:30` | 3p00s): Phối Hợp Người Hỗ Trợ, Bảo Mật Vân Tay & Chế Độ Ngoại Tuyến (`G4 · C02, C09` + `G1 · C11, C16, C19`)
*Đánh trúng chủ điểm môn học: `W08` Firebase Auth/Firestore/Storage + Security Rules, `W10` Biometric Authentication, `W07–W09` Room & WorkManager.*

| Nhịp `[Uyên bấm]` | Lời thoại của Kiên (kèm giải thích thuật ngữ inline) |
|---|---|
| **6. Tab Điều phối (`S02`):** Tài khoản của Kiên cấp quyền có thời hạn (TTL) cho tài khoản **người hỗ trợ (Uyên)** (chỉ xem lịch thuốc & nhận việc, không cấp quyền xem ghi chú riêng). | *"Những ngày **em** bận việc không về kịp, **em** nhờ người thân hoặc thuê điều dưỡng hỗ trợ chăm mẹ theo ca — ở đây đóng vai bởi **bạn Uyên** trên máy thứ hai. Thay vì đưa mật khẩu hay gửi ảnh hồ sơ qua Zalo, **em** dùng luồng **C02 Phân quyền theo phạm vi và thời hạn (RBAC + TTL)** — chỉ mở đúng phần lịch thuốc và công việc trong ca trực. Về mặt thương mại, chính cơ chế này mở đường cho Glueck mở rộng từ app gia đình sang nền tảng kết nối điều dưỡng tại nhà."* |
| **7. Chuyển nhìn sang Máy 2 (`S09` & `S11`):** Máy 2 thấy việc bàn giao `S09` dạng **bất biến (`append-only`)**. *(CHÚ Ý `C11` LiveKit: chỉ bấm gọi thật nếu đang chạy với **Emulator `0.0.0.0` + LiveKit Cloud** và máy Uyên đang **mở sẵn `S11`**; nếu đang chạy APK `FIREBASE` Spark thuần hoặc `FAKE` thì BỎ QUA gọi thật để tránh lỗi token)*; sau đó trên Máy chính Kiên bấm **Thu hồi quyền**. | *"Trên màn hình **C09**, mọi ghi nhận bàn giao ca đều lưu dạng **append-only** — tức chỉ ghi nối tiếp, không thể xóa sửa lịch sử cũ để tránh chối bỏ trách nhiệm. Nhờ tách riêng quyền gọi **CallPolicy**, người hỗ trợ có thể gọi **video 1–1 qua LiveKit SDK (`C11`)** trao đổi ngay với **em** trong ngữ cảnh chăm sóc. Nhưng ngay giây phút **em** bấm **Thu hồi quyền**, **Firestore Security Rules** ở phía server lập tức khóa chặt dữ liệu và ngắt cuộc gọi, chứ không tin vào kiểm tra lỏng lẻo ở giao diện."* |
| **8. Tab Hồ sơ (`S16`):** Cuộn xuống nhóm *Liên lạc & riêng tư* → **Không gian riêng tư** → bấm **Mở khóa** → xác thực → mở ghi chú riêng. <br>🔴 **NOTE CHO KIÊN:** Ở mode **`FIREBASE` / `EMULATOR`**, app gọi **`BiometricPrompt` thật** (máy demo phải có vân tay/mã PIN); còn trên APK **`FAKE`** đây chỉ là hộp thoại *"Xác thực (mô phỏng)"* → nếu chạy `FAKE`, nhớ nói *"ở bản demo mô phỏng, bản thật gọi BiometricPrompt"*. | *"Còn những thông tin nhạy cảm **em** hoặc **mẹ em** muốn giữ kín cho riêng mình thì sao? Luồng **C16** khóa bằng **BiometricPrompt** — xác thực sinh trắc học chuẩn Android — và mã hóa cục bộ bằng **AES-GCM với khóa nằm trong Android Keystore phần cứng**. Thậm chí khi đăng xuất đổi tài khoản, bộ nhớ đệm phiên cũ được tự động dọn sạch để không bao giờ rò rỉ chéo."* |
| **9. Bật Chế độ máy bay (hoặc ngắt mạng) → Tab Hồ sơ (`S19`):** Mở **Bộ hồ sơ ngoại tuyến** đã tải trước đó. | *"Và khi **em** đưa mẹ vào phòng khám tầng hầm mất sóng, **em** vẫn mở được **Bộ hồ sơ ngoại tuyến (`C19`)** đã đóng gói kèm **checksum SHA-256** xác minh toàn vẹn tệp. Đồng thời ở nền dưới, kiến trúc **Offline-First (`T03`)** dùng **Room Database** kết hợp **WorkManager** — tức hàng đợi đồng bộ nền có kiểm tra xung đột phiên bản (`baseRevision`) — đảm bảo mọi thao tác lúc mất mạng sẽ tự đồng bộ an toàn khi có Wi-Fi trở lại."* |

---

### Cảnh 4 (`08:30 – 11:00` | 2p30s): Theo Dõi WHO, Chat Gia Đình & Xuất PDF Cho Bác Sĩ (`G3 · C07, C08, C25, C06`)
*Đánh trúng chủ điểm môn học: `W08` Firestore Real-time, `W10` Printing & Custom Document Printing (`PdfDocument`).*

| Nhịp `[Uyên bấm]` | Lời thoại của Kiên (kèm giải thích thuật ngữ inline) |
|---|---|
| **10. Bật lại mạng → Tab Theo dõi (`S07`, `S08`, `S25`):** Mở **Nhật ký sức khỏe (`S07`)** *(muốn xem biểu đồ phải bấm nút **`Lịch sử`** vì màn chính là form nhập)* → mở **Mốc mẹ bé (`S08`)** xem nhãn WHO *(lưu ý: `FAKE` hiện mock bé Linh 24 tháng 11,8 kg + biểu đồ cột; `FIREBASE` dùng `LiveGrowthRoute` vẽ trên `profile-self-001`)* → mở **Trò chuyện gia đình (`S25`)**, gõ tin & bấm gửi *(có thể bấm 2 lần nếu bàn phím che chạm đầu tiên; tuyệt đối không bấm `S20` Mục tiêu vì bị chặn `supportsLive = false`)*. <br>🔴 **NOTE CHO KIÊN:** Ở màn đầu `S07`, **không** có biểu đồ ngay — hãy nói *"ghi chỉ số huyết áp theo buổi (và xem lại ở Lịch sử)"* nếu chưa bấm vào *Lịch sử*. | *"Quay lại nhịp sống hằng ngày, **em** ghi nhanh chỉ số huyết áp của mẹ theo buổi trên **`S07`** (và xem lại lịch sử biến động); còn với **cháu nhỏ trong nhà**, màn hình **`S08`** đối chiếu **chuẩn tăng trưởng WHO** theo tuổi và giới tính để phát hiện sớm bất thường. Mọi trao đổi của cả nhà gom gọn trong **Kênh chat gia đình real-time (`S25`)** có chống gửi trùng tin nhắn."* |
| **11. *(LƯU Ý THỰC TẾ: Ở cả `FIREBASE` và `EMULATOR` trên `main` `1b9b878`, `C12/C14/C15/C24` vẫn bind `Unavailable*` nên BỎ QUA không bấm trực tiếp; chỉ mở `S12`/`S15` nếu đang chạy APK `FAKE` hoặc chỉ giới thiệu miệng khi thầy hỏi về G5).* ** | *(Chỉ nói nếu mở được trên `FAKE` hoặc giới thiệu)*: *"Trong tình huống cấp cứu, người thân mở ngay **Thẻ khẩn cấp (`S12`)** tóm tắt dị ứng và thuốc đang dùng kèm cảnh báo độ mới dữ liệu, hoặc nghe **Bài đọc có nguồn (`S15`)** bằng giọng đọc **Android Text-To-Speech**."* |
| **12. Chốt hạ ở `S06` Hành trình khám:** Tab Theo dõi → **Hành trình khám** → bấm **Xuất PDF**. Màn hiện *"Đã tạo và lưu PDF vào kho tài liệu (C01)"* và số *Tài liệu* tăng 1. <br>🔴 **NOTE CHO KIÊN:** `S06` **không có** bộ lọc chọn khoảng ngày; còn tính năng **loại trừ từng mục (`ScopedPreviewCard`)** và **nút Mở/Chia sẻ file PDF (`SavedPdfDocumentsCard` → `PdfViewerDialog`)** nằm ở **phần cuộn xuống bên dưới** (`VisitScreen.kt` L217–248) dưới khoảng trống `140.dp`. Không nói "chọn khoảng ngày"; nếu chỉ dừng ở đầu màn hình thì chỉ vào dòng xác nhận + số tài liệu tăng và giải thích luật lọc ghi chú riêng trong code, còn nếu muốn mở PDF ngay thì dặn Uyên cuộn xuống cuối trang bấm **Mở**. | *"Và đây là mảnh ghép khép kín giá trị thương mại khi **em** đưa mẹ đi tái khám: thay vì mang cả xấp giấy xét nghiệm hay đưa cả điện thoại cho bác sĩ, **em** vào **`S06`** bấm xuất báo cáo. App dùng **`PdfDocument` API thuần của Android** xuất ra một bản **hồ sơ khám PDF chuẩn in** ngay trên máy — trong đó bộ dựng báo cáo **tuyệt đối loại bỏ các ghi chú riêng tư (`C16`)** nhưng vẫn giữ nguyên nguồn chứng thực để bác sĩ tin tưởng ra quyết định."* |

---

## 3. Phần 3 — Show Code, Kiến Trúc & Quy Trình Git/Project #3 (`11:00 – 13:45` · 2 phút 45 giây)

> **Mục đích:** Đáp ứng trực tiếp yêu cầu của thầy (*"show cho thầy app, code và git để đảm bảo rằng có làm được"*), đánh tan nghi ngờ "chỉ dựng UI giả hay copy code". Kiên chuyển sang cửa sổ IDE/GitHub đã mở sẵn.

### 3.1. Mở Nhanh 4 Shortcut Code "Đắt Giá" (1p45s)
1. **Kiến trúc Modular Monolith + Hilt DI + Hoán đổi nguồn (`DataSourceMode`):**
   - **Shortcut:** [CoreBindingsModule.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/core/di/CoreBindingsModule.kt#L30-L47) & [AppNavHost.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/core/navigation/AppNavHost.kt#L21-L79)
   - **Nói ngắn:** *"Nhóm chia 5 gói độc lập (`G1–G5`) không gọi chéo vào code nội bộ của nhau mà chỉ giao tiếp qua `core/contracts/`. Nhờ **Hilt DI** (bộ tiêm phụ thuộc) và biến `DataSourceMode`, bọn em có thể chuyển mượt từ `FAKE` sang `EMULATOR` rồi `FIREBASE` thật mà không sửa một dòng UI nào."*
2. **SQLite FTS5 + SHA-256 cho 55.030 dòng DAV:**
   - **Shortcut:** [DavCatalogDao.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g2_medication/data/DavCatalogDao.kt#L28-L115)
   - **Nói ngắn:** *"Đây là hàm `prepare()` kiểm tra checksum **SHA-256** và mở SQLite read-only kết hợp `PRAGMA mmap_size` để tìm kiếm FTS5 55 nghìn thuốc ngay trên thiết bị."*
3. **Bảo mật Server-side (`Firestore Rules`) + Phòng thủ Offline (`Room Outbox`):**
   - **Shortcut:** [firestore.rules](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/firebase/firestore.rules#L101-L150) (`isGrantValidNow`, `hasDocumentAccess`) & [GlueckDatabase.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/core/database/GlueckDatabase.kt#L19-L35) (`SyncOutboxEntity`)
   - **Nói ngắn:** *"Hơn 900 dòng Firestore Rules đảm bảo quyền hết hạn TTL là server từ chối ngay; còn `SyncOutboxEntity` khóa chính theo `operationId` để WorkManager đồng bộ offline không bao giờ ghi trùng."*
4. **Xuất PDF chuẩn in & Localization bền vững:**
   - **Shortcut:** [G3ShortReportRenderer.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g3_tracking_chat/data/G3ShortReportRenderer.kt#L43-L110) (`AndroidPdfByteEncoder`) & [LanguageManager.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/core/data/LanguageManager.kt#L15-L39)

### 3.2. Show Git, CI/CD & Quản trị Dự án (`Project #3` + `Google Sheet`) (1p00s)
- **Mở Tab GitHub Repo → Insights/Commits & Actions:**
  - Chỉ vào **243 commits trên `main` (`1b9b878`)** từ `28/11/2026` đóng góp đều bởi đủ 5 thành viên (Tân `69`, Kiên `57`, Uyên `48`, Diệp `35`, Quỳnh `33` commits, kèm 1 commit `Iris`), CI `Android CI` & `Secret & Hygiene Scan` trên `main` đều xanh.
  - Chỉ vào `.github/workflows/` (**6 workflows tự động**: `android-ci.yml` chạy **`403/403` Unit Tests + `0` lỗi Lint** + build APK, `functions-ci.yml` + **`7/7` bộ test Firebase Rules/E2E (`48/48` tests)**, `secret-scan.yml` chặn commit nhầm key, `pr-governance-guard.yml` khóa ranh giới gói & check vòng review 1–1), cùng script **`run_visual_review.ps1`** đo sai số pixel `Mean Δ RGB` đối chiếu Figma.
  - Nhấn mạnh kiến trúc **`ROOM + MVVM`** (`GlueckDatabase` + `G3TrackingDatabase` + `StateFlow<UiState<T>>` và `GlueckApp.kt` 5 Bottom Tabs + `SettingsScreen`) bám sát tuần W09–W11 của môn học.
- **Mở Tab GitHub Project #3 & Google Sheet Daily Dashboard:**
  - *"Toàn bộ **45 issues** được quản lý theo nguyên tắc **Single Source of Truth** trên Kanban 4 cột (`Todo / In Progress / In Review / Done` — hiện **41/45 đã `Done`**) với vòng review cố định 1–1 (`Quỳnh → Tân → Uyên → Kiên → Diệp → Quỳnh`) và tự động đồng bộ về Google Sheet lúc 07:45 và 20:30 mỗi ngày — gắn đúng tinh thần **SDLC cho Mobile Dev (W10)**."*

---

## 4. Phần 4 — Lộ Trình Tuần Cuối (`20/12 – 26/12`) & Chốt Thương Mại (`13:45 – 15:00` · 1 phút 15 giây)

1. **Minh bạch hiện trạng & kế hoạch trước Đóng băng (`20/12`) và Bảo vệ (`26/12`):**
   - *"Hiện tại **41/45 issues đã `Done`**, toàn bộ 4 PR UI (`#96, #99, #100, #101`) cùng các PR nghiệm thu & sửa demo (`#83, #102, #103, #104`) đều đã merge xanh CI vào `main` (`1b9b878`). Nhóm còn lại `PR #105` (**FCM Push Router `T02b` `#81`** — đã xong `21/21` Functions unit tests + `50/50` Rules + `1/1` Emulator E2E + `standaloneServer.ts` tương thích Spark, chủ động giữ Draft chờ merge ngay sau buổi báo cáo). Trong 2 ngày cuối trước mốc đóng băng tính năng **20/12**, nhóm hoàn tất merge `T02b` và nối dữ liệu thật cho các luồng mở rộng còn đang ở chế độ `FAKE` / `Unavailable` (`C10/C22/C23` của G4 và `C12/C13/C14/C15/C24` của G5 theo phạm vi đã cam kết), sau đó dành trọn Tuần 4 để test chéo xoay vòng 5 cặp và tối ưu ProGuard/R8 cho bản release."*
2. **Chốt tầm nhìn thương mại (CEO Pitch & Ý nghĩa Glueck):**
   - *"Về mô hình kinh doanh, Glueck đi theo hướng **Freemium B2C cho gia đình** (miễn phí hồ sơ cơ bản & nhắc thuốc; gói Plus cho lưu trữ tài liệu mã hóa, gọi video không giới hạn & chia sẻ ca điều dưỡng) và **B2B2C kết nối nhà thuốc/phòng khám** qua chuẩn xuất báo cáo PDF và danh mục DAV sẵn có — để mỗi gia đình đều giữ trọn sự chủ động và bình an đúng như tên gọi **Glueck (Glück)**. Em xin phép kết thúc phần trình bày tiến độ tại đây và rất mong nhận được góp ý cũng như câu hỏi kiểm tra của thầy cho cả 5 thành viên ạ!"*

---

## 5. Vùng Cấm Khi Demo Live & Chiến Thuật Xử Lý Điểm Yếu

> **Cực kỳ quan trọng (kết quả kiểm tra từng mục trên `main` `1b9b878`):** Dù 25 màn hình đều đã có UI Figma, ở bản chạy `DataSourceMode.FIREBASE` hoặc `EMULATOR`, một số luồng phụ chưa nối backend thật sẽ trả về `Unavailable` (fail-closed) hoặc còn ràng buộc dữ liệu/UI dưới đây (và ở bản `FAKE` cũng có vài điểm UI không khớp lời thoại cũ).

| Điểm còn yếu / Chưa làm được / Lệch lời thoại trên `main` (`1b9b878`) | Vị trí trong code | Chiến thuật & Note xử lý khi Demo Live |
|---|---|---|
| **Shell / Auth / Settings:** (1) `TopAppBar` nút Quả cầu ẩn ở các màn full-screen Figma; (2) Chỉ `DemoAccounts` (`owner@glueck.local`) tự có `activeProfileId` + `OWNER` ở `FIREBASE`; (3) Project Firebase dùng **Spark Free** (chưa bật Blaze). *(Tin vui từ `PR #104`: `SettingsScreen` đã tách dòng `"Ngôn ngữ"` riêng sạch sẽ!)* | [GlueckApp.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/GlueckApp.kt#L183-L218), [SettingsScreen.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/core/ui/SettingsScreen.kt#L319-L377) & [FirebaseAuthRepository.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/core/auth/FirebaseAuthRepository.kt) | Luôn vào `SettingsScreen` qua Avatar trên `S13` → bấm dòng **`"Ngôn ngữ"`**; đăng nhập `owner@glueck.local` + `external_helper@glueck.local` (nếu chạy `FAKE` thì chạm logo Login chọn *"Chủ hồ sơ"*). Với `C11` LiveKit, chỉ gọi thật khi nối **Emulator `0.0.0.0` (`PR #102`)** + LiveKit Cloud. |
| **G5 (`C12, C14, C15, C24` & `C13` Glance):** Ở `EMULATOR`/`FIREBASE`, `C12/C14/C15/C24` vẫn bind `Unavailable*`; chưa gắn Glance/Maps SDK trong `build.gradle.kts` (`C12/C15` mới chạy fixture `FAKE`). *(Đã sửa sạch `S13` Home fallback `PR #102` + Search Quick-Filter Sheet `PR #103`)* | [G5DiModule.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g5_experience_location/di/G5DiModule.kt#L92-L140) & `UnavailableG5Sources.kt` | **Tuyệt đối không bấm** `C14` AI, `C24` GPS, hay `C12/C15` khi chạy `FIREBASE`/`EMULATOR`. Ở G5, demo các điểm chạy thật: **`S13` Home (sync `T03` + Search Quick-Filter)**, **`T03 SyncOutbox` (Room + WorkManager)** và **`SettingsScreen` (Sáng/Tối, VI/EN, `EasyMode`)**. |
| **G4 (`C10, C22, C23` & `T02b` FCM):** `C10/C22/C23` fail closed (`notConfigured()`); `T02b` FCM trên `main` vẫn bind `UnavailablePushEventRouter` (`PR #105` giữ Draft sau demo) | [FirestoreG4CareRepository.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g4_care_coordination/data/FirestoreG4CareRepository.kt#L374-L390) & [G4DiModule.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g4_care_coordination/di/G4DiModule.kt#L98-L155) | Chỉ demo **`C02` (RBAC + Rules)** và **`C09` (Bàn giao append-only)**; **không bấm ghi** ở `S10/S22/S23` trên `FIREBASE`; không demo FCM server push (chỉ demo Local Notification `T02a`). |
| **G2 (`S04, S05, S17` & `DAV`):** `dav_catalog.sqlite` + `.sha256` phải nạp ngoài APK vào `filesDir`; ở `FIREBASE` liều `S04` hôm qua hết hạn qua 0h *(FAKE đã sửa ở `PR #104`)*; ở `S05` thống kê tuần `"Đã nhập 12 / Đã cấp 8 hộp"` là số mẫu cố định, 4 nút phụ + nút `S17` chưa nối action | [MedicationScheduleScreens.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g2_medication/ui/MedicationScheduleScreens.kt#L117-L125) & [FakeG2MedicationReadApi.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g2_medication/data/FakeG2MedicationReadApi.kt#L256-L263) | Nạp file DAV vào `filesDir`, tạo liều `S04` ngày `18/12`, copy `householdId` cho `S05`. Khi xác nhận `S04`, chỉ vào thông báo *"Đã trừ số lượng ở lô liên kết"* và số lượng lô trên `S05` (không chỉ ô thống kê tuần cố định). Tránh 4 nút phụ `S05` và nút `S17`. |
| **G3 (`S07, S08, S20, S06`):** `S07` mở lên là form nhập (biểu đồ nằm trong nút *Lịch sử*); `S08` trên `FAKE` là mock bé Linh 24 tháng, trên `FIREBASE` vẽ theo `activeProfileId`; `S20` Mục tiêu bị chặn `supportsLive = false`; `S06` không có chọn khoảng ngày, phần loại trừ mục & Mở PDF nằm ở **cuộn dưới (`VisitScreen.kt`)** | [VisitScreen.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g3_tracking_chat/ui/VisitScreen.kt#L217-L248), [G3NavGraph.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g3_tracking_chat/ui/G3NavGraph.kt#L164-L185) & [TrackingViewModels.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g3_tracking_chat/viewmodel/TrackingViewModels.kt#L75) | Ở `S07`, nói *"ghi huyết áp theo buổi"* (bấm *Lịch sử* nếu muốn xem chart). **Không bấm `S20`**. Ở `S06`, không nói *"chọn khoảng ngày"*; chỉ dòng *"Đã tạo và lưu PDF vào kho tài liệu (C01)"* + số tài liệu tăng (hoặc cuộn xuống cuối `S06` bấm **Mở** `PdfViewerDialog`). |
| **G1 (`C01` Timeline, `C16` `FAKE`, `C18`):** `TimelineAdapter` (`ProfileViewModel` ẩn mượt) và `HelpRequestRepository` (`C18`) là `Unavailable` ở real mode; `S16` ở `FAKE` hiện dialog mô phỏng (chỉ mode thật mới gọi `BiometricPrompt`); `C11` thiếu FCM trước `#105` | [G1DiModule.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g1_profile_comms/di/G1DiModule.kt#L123-L208) & [PrivateSpaceScreen.kt](file:///c:/Users/Trung%20Kien/Downloads/FOR%20STUDYING/MOBILE/mobile-glueck/glueck-app/app/src/main/java/com/glueck/app/features/g1_profile_comms/ui/privacy/PrivateSpaceScreen.kt#L248-L258) | Tập trung demo **`C01`, `C16`, `C19`** (và `C11` nếu có Emulator `0.0.0.0` + `S11` mở sẵn). **Không bấm `C18`**. Đặt khóa màn hình/vân tay trên máy thật nếu demo `FIREBASE` để `BiometricPrompt` không báo khóa. |
| **Lưu ý Repo Visibility (từ bảng điểm `h07-GK`):** | Lớp trước từng bị trừ `-2đ` vì `"git public"` ở bài nộp cá nhân | Trước ngày nộp cuối kỳ (`26/12`), rà soát lại yêu cầu Private/Public của thầy đối với repo đồ án. Khi demo live trực tiếp cho thầy xem commit/CI là hoàn toàn hợp lệ. |

### 5.1. Quy Tắc Giữ Giờ Khi Bị Hụt Thời Gian (Time-Box Guard)
- **Mốc `08:30`:** Nếu Cảnh 3 bị chậm (do mạng hoặc chuyển 2 máy gọi `C11`), **cắt ngắn `C11`** xuống mô tả 15 giây / skip nếu không chạy Emulator `0.0.0.0`, để giữ trọn thời gian cho **Cảnh 4 (`C06` Xuất PDF)** và **Phần 3 (Code + Git + Project #3)** — vì theo bảng điểm lớp trước, mất phần truy xuất mã nguồn là rủi ro trừ điểm nặng nhất.

### 5.2. 3 Câu Hỏi Xoáy Dự Phòng Cho Kiên (PM / Tech Lead)
1. *"Thấy trong code có chỗ ghi `Unavailable` ở chế độ Firebase, vậy nhóm có đủ 5 màn/thành viên như yêu cầu không?"*  
   → Trả lời: **Đủ 25/25 màn chính (`S01–S25`)** ở cả UI Figma lẫn luồng nghiệp vụ `DataSourceMode.FAKE` (từ GĐ1 `#49–#53` và chuyển UI ở `#73, #75, #77, #79, #80`). Hôm nay là báo cáo **Milestone** trước hạn đóng băng `20/12`, nên nhóm khóa chạy thật `FIREBASE` cho các luồng lõi trước (cùng `PR #102, #103, #104` và `403/403` unit tests, `48/48` Rules E2E); phần real backend còn lại (`T02b` FCM `#81` đã sẵn ở `PR #105`, G5 mở rộng) hoàn tất trong 2 ngày tới trước `20/12`.
2. *"Vì sao nhóm bỏ idea cũ sau 2 tuần mà làm lại Glueck kịp trong 20 ngày?"*  
   → Trả lời: Nhờ giữ nguyên các nền tảng kỹ thuật tốt (`DataSourceMode`, song ngữ, `UiStateHost`), nâng cấp lên **Hilt DI** cô lập 5 module (`G1DiModule..G5DiModule`) để 5 người code song song không conflict, và dùng **GitHub Project #3 + CI/CD tự động** kiểm soát tiến độ mỗi ngày.
3. *"Làm sao chứng minh không phải 1 người làm hết hoặc copy AI?"*  
   → Trả lời: Mở trực tiếp `git shortlog` (**243 commits trên `main`**, cả 5 thành viên từ **33 đến 69 commits**), từng PR có review chéo theo vòng 1–1 cố định và **PR Governance Guard** chặn PR rỗng/lệch gói, đồng thời từng thành viên sẵn sàng giải thích code của mình ngay bây giờ.

---

## 6. Bảng Shortcut Code Tổng Hợp (Mở Trong 3 Giây Khi Thầy Hỏi — Đã Verify Trên `main` `1b9b878`)

| Chủ điểm muốn chứng minh | Đường dẫn file chính xác (trong `glueck-app/`) | Hàm / Class trọng tâm |
|---|---|---|
| **Hilt DI + 3 chế độ nguồn (`DataSourceMode`)** | `app/src/main/java/com/glueck/app/core/di/CoreBindingsModule.kt` | `provideAuthRepository` (L30), `provideDataSourceMode` (L41) |
| **25 Routes & Cô lập 5 gói** | `app/src/main/java/com/glueck/app/core/navigation/AppNavHost.kt` | `AppNavHost` (L21–79) |
| **Shell, Settings & Song ngữ VI/EN (W02, W10)** | `.../app/GlueckApp.kt`, `core/ui/SettingsScreen.kt` & `core/data/LanguageManager.kt` | `GlueckShell` (L136), `SettingsScreen` (L319–377), `LanguageManager.selectLanguage` (L29–38) |
| **EasyMode Typography (W05–06)** | `app/src/main/java/com/glueck/app/core/designsystem/Type.kt` | `scaledForEasyMode()` (L294) |
| **Biometric + AES-GCM (W10)** | `.../g1_profile_comms/ui/privacy/DeviceAuth.kt` & `.../data/EncryptedPrivateSpaceRepository.kt` | `authenticateDevice` (L18) & `EncryptedPrivateSpaceRepository` (L26) |
| **Offline Pack SHA-256** | `.../g1_profile_comms/data/FileOfflinePackRepository.kt` | `FileOfflinePackRepository` (L56) |
| **LiveKit Video Call 1–1** | `.../g1_profile_comms/data/LiveKitCallMedia.kt` & `.../data/FirebaseCallLauncher.kt` | `LiveKitCallMedia` (L39), `FirebaseCallLauncher` (L27) |
| **55.030 DAV SQLite FTS5 + SHA-256 (W07)** | `.../g2_medication/data/DavCatalogDao.kt` | `DavCatalogDao` (L28), `search` (L40), `prepare()` (L95) |
| **AlarmManager Doze/Reboot (W08)** | `.../g2_medication/data/AndroidLocalReminderScheduler.kt` | `AndroidLocalReminderScheduler` (L18) |
| **Firestore Transaction chống trùng** | `.../g2_medication/data/FirestoreG2Store.kt` | `createIntake` (L100), `reviseIntake` (L158) |
| **Xuất PDF chuẩn in (W10)** | `.../g3_tracking_chat/data/G3ShortReportRenderer.kt` & `.../ui/VisitScreen.kt` | `AndroidPdfByteEncoder` (L43), `G3ShortReportRenderer` (L221), `VisitScreen` (L217–248) |
| **Biểu đồ tăng trưởng WHO** | `.../g3_tracking_chat/data/WhoGrowth.kt` | `zScore` (L51), `percentile` (L65) |
| **RBAC + Firestore Rules + `T02b` Fallback (W08)** | `firebase/firestore.rules`, `.../g4_care_coordination/data/FirestoreAccessChecker.kt` & `.../di/G4DiModule.kt` | `isGrantValidNow` (L101), `FirestoreAccessChecker` (L108), `providePushEventRouter` (L98) |
| **Room SyncOutbox + WorkManager (W07–08)** | `.../core/database/GlueckDatabase.kt` & `.../g5_experience_location/data/RoomWorkManagerSyncEngine.kt` | `SyncOutboxEntity` (L19), `RoomWorkManagerSyncEngine` (L33) |
| **CI/CD & Visual QA (W10)** | `.github/workflows/` & `scripts/run_visual_review.ps1` | 6 workflows (`403/403` unit, `48/48` Rules E2E) |

---

## 7. Kế Hoạch Ôn Tập Trong 5–6 Tiếng Trước Giờ Demo

- **Tiếng 1 (Đọc hiểu & Căn đồng hồ):** Đọc kỹ toàn bộ Phần 1–4, bấm đồng hồ đọc thành tiếng 2 lần để chắc chắn Phần 1 đúng 3 câu (~45 giây) và tổng kịch bản nằm gọn trong `14:00 – 15:00`.
- **Tiếng 2 (Gắn Shortcut Code):** Mở Android Studio / VS Code kiểm tra 1 lần 15 đường dẫn trong Mục 6, tập bấm `Ctrl+Shift+N` (tìm file) nhảy thẳng tới `DavCatalogDao.kt`, `CoreBindingsModule.kt`, `firestore.rules`, `G3ShortReportRenderer.kt` trong dưới 3 giây.
- **Tiếng 3–4 (Chạy thử cùng Uyên — Issue `#85`):** Ngồi cạnh Uyên bấm live trên 2 máy Android thật đúng thứ tự Cảnh 1 → Cảnh 4, chốt các điểm chuyển lời mượt mà và xác nhận lại những màn `Unavailable` tuyệt đối không chạm vào.
- **Tiếng 5 (Tập dượt hoàn chỉnh + Xử lý Q&A):** Chạy 2 vòng full 15 phút không nhìn giấy, sau đó luyện trả lời 3 câu hỏi xoáy của thầy: *(1) Pivot 2 tuần có kịp chất lượng không? (2) Làm sao chứng minh 5 người đều tự code? (3) Những luồng còn lại trước 26/12 có khả thi không?*
- **Tiếng 6 (Nghỉ & Kiểm tra checklist cuối):** Sạc đầy pin 2 máy thật, tắt thông báo cá nhân trên máy chiếu, kiểm tra Wi-Fi/4G và giữ sẵn 1 bản video quay màn hình dự phòng (tránh rủi ro rớt mạng khi demo LiveKit/Firestore).
