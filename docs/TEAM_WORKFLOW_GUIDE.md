# 🧭 Cẩm Nang Làm Việc Nhóm & Chuyển Tiếp Từ Taroshimaya → Glueck

> **Dành cho cả 5 thành viên (`G1–G5`):** Tài liệu này tóm tắt **chỉ trong 5 phút** cách vận hành hệ sinh thái mới của **Glueck** — những gì nhóm vẫn giữ nguyên từ **Taroshimaya**, những gì đã được nâng cấp để tránh kẹt việc/lệch tài liệu, và từng bước phối hợp hàng ngày trên khung thời gian **1 tháng (4 tuần)**.

---

## 1. Chuyển Tiếp Nhanh: Từ Taroshimaya → Sang Glueck

Nhóm đã phối hợp rất tốt trên nền tảng Taroshimaya (`DataSourceMode`, song ngữ VI/EN, `UiStateHost`, 5 gói độc lập). Sang **Glueck**, mọi điểm tốt đều được giữ nguyên và nâng cấp thêm để **không bị xung đột code khi 5 người code cùng lúc** và **không phải nhập tay task ở 2 nơi**:

| Khía cạnh quen thuộc | Cách làm cũ ở **Taroshimaya** | Cách làm mới ở **Glueck** (và lý do nâng cấp) |
|---|---|---|
| **1. Quản lý Task & Tiến độ** | Nhập tay trên `tracking.xlsx` (từng tab `Uyên`, `Kiên`, `Diệp`, `Tân`, `Quỳnh`, `ALL`) → dễ lệch với GitHub. | **GitHub Issues + Project #3** là **nguồn duy nhất (SSOT)** với **4 cột Kanban gọn nhẹ**: `Todo` → `In Progress` → `In Review` → `Done`. Google Sheet chỉ còn 5 tabs, tab `GitHub Sync` kéo tự động từ GitHub. |
| **1b. Bộ 25 template & Doc báo cáo ngày** | Phải điền 25 tab `6.01–6.25` trên Doc + viết thêm **Doc báo cáo công việc riêng theo ngày** cho mỗi task. | **Bỏ hoàn toàn trong Glueck** (vì chỉ làm trong 4 tuần). Nội dung mô tả PR + ảnh chụp chạy app + kết quả xanh của `Android CI` chính là báo cáo nghiệm thu. |
| **2. Lưu Contract & Schema** | Dồn vào `doc_chinh.docx` + vài file rải rác → dễ lệch giữa văn bản và code Android. | **Contract đi kèm PR code:** Đặc tả Markdown tại [`docs/contracts/`](contracts/OVERVIEW.md) + Kotlin interface tại `core/contracts/` + Schema tại `docs/schemas/`. Google Doc chỉ giữ Hub điều hướng & soạn Báo cáo Giữa kỳ / Cuối kỳ (`T04`), Demo (`T05`). |
| **3. Dependency Injection (DI)** | Sửa chung 1 file `AppContainer.kt` (`DefaultAppContainer`) → dễ **merge conflict** khi ghép code. | Dùng **Hilt DI (`2.59.2`)**: mỗi gói có 1 file riêng `features/gX_*/di/GxDiModule.kt`. Không ai phải đụng file DI của gói khác. |
| **4. Nguồn dữ liệu & Emulator** | Mới chỉ có `FAKE` trong memory, chưa dựng thư mục Firebase/Functions cục bộ. | Đầy đủ **`DataSourceMode` (`FAKE` → `EMULATOR` → `FIREBASE`)** kèm sẵn `firebase/firebase.json` & `functions/` Node 20 TypeScript để test Rules/Functions cục bộ miễn phí trước khi lên Cloud. |
| **5. Kiểm tra tự động (CI/CD)** | Chưa có GitHub Actions tự động chạy test/lint hay quét file mật. | Có sẵn **CI tự động**: `Android CI` (chạy Unit Test + Lint + xuất APK artifact), `Functions CI`, `Secret & Hygiene Scan` + `CODEOWNERS` tự động tag đúng Reviewer. |
| **6. Vệ sinh Git & Môi trường** | Từng lỡ commit `local.properties` và file JDK cứng theo máy cá nhân. | Chỉ copy `local.properties.example` → `local.properties` trên máy mình. Git & `Secret Scan` tự chặn mọi file bí mật (`google-services.json`, `.env`, `*.jks`). |
| **7. Nhắc việc & Nhận Issue** | PM phải nhắc tay qua group chat và gán tay từng bạn vào bảng. | Tự động hóa trên GitHub: workflow **`Member Accepted Auto-Sync`** tự nhận diện khi bạn Accept vào repo để gán đúng gói việc, và **`Daily Member Digest`** tổng hợp đầu việc mỗi sáng lúc **08:00 GMT+7**. |

---

## 2. Bản Đồ 4 Công Cụ — "Cần Tìm / Làm Gì Thì Mở Đúng Chỗ Nào?"

| Khi bạn cần... | Mở đúng nguồn này (SSOT) | Không tìm ở đâu? |
|---|---|---|
| **Xem việc của mình tuần này, trạng thái PR, ước lượng giờ, người review** | **[GitHub Project #3](https://github.com/users/tkien-ngdinh/projects/3)** (`Todo / In Progress / In Review / Done`) | Không tự thêm/sửa dòng trong tab `GitHub Sync` của Google Sheet. |
| **Đọc đặc tả chi tiết 25 luồng (`C01–C25`) & 25 màn (`S01–S25`)** | **[`docs/flows/PROPOSAL_SPEC.md`](flows/PROPOSAL_SPEC.md)** trong repo | Không đợi chép tay qua Google Doc. |
| **Xem chữ ký hàm API giữa các gói & trạng thái sẵn sàng** | **[`docs/contracts/OVERVIEW.md`](contracts/OVERVIEW.md)** & thư mục `core/contracts/` | Không tự import thẳng `features/gX_*/data/` của gói khác. |
| **Nộp mã SHA-1 debug, điền thiết bị test, xem kết quả QA (`QA-01..06`)** | **[Google Sheet Tracking & QA](https://docs.google.com/spreadsheets/d/1tLBeIywJNOXLRiAWWmXc-DDDozBXcVTjn2WeD5GcCGg/edit)** (tabs `QA & Thiết bị`, `Hợp đồng & Quyết định`) | Không gửi SHA-1 trôi trong tin nhắn chat mà quên điền Sheet. |
| **Viết Báo cáo Giữa kỳ (Cuối Tuần 2), Báo cáo Cuối kỳ (`T04`), Kịch bản Demo (`T05`)** | **[Google Doc Hub & Báo cáo](https://docs.google.com/document/d/1INEVTzQc4BSPfHBn0KjuGWkxI3GDutGdVkjXx4xeE5Y/edit)** | Không đưa phần văn phong báo cáo môn học vào code repo. |
| **Cài nhanh APK build mới nhất lên máy thật để test chéo** | Tab **Actions → `Android CI` → Artifacts** trên GitHub | Không gửi file `.apk` nặng qua chat nếu CI đã build sẵn. |

---

## 3. Vòng Đời Chuẩn Của 1 Task (`Todo` → `Done`)

```mermaid
flowchart LR
  T["1. Todo (Chọn Issue đã chốt)"] --> P["2. In Progress (Tạo nhánh riêng & Code)"]
  P --> Tst["3. Chạy Gradle Test + Lint cục bộ"]
  Tst --> R["4. In Review (Mở PR + Closes #id)"]
  R --> Rev{"CI xanh & Reviewer duyệt?"}
  Rev -- "Cần sửa" --> P
  Rev -- "Approved" --> D["5. Done (Merge main)"]
```

### Quy trình 5 bước hàng ngày cho từng thành viên
1. **Nhận việc (`Todo` → `In Progress`):** Kéo Issue sang `In Progress`, kéo nhánh mới từ `main` mới nhất theo chuẩn `<loại>/<issue-id>-<mô-tả>` (ví dụ `feat/6-c02-access-checker`).
2. **Code đúng ranh giới gói:** Chỉ chỉnh trong `features/gX_*/` và `GxDiModule.kt` của bạn. Nếu phải sửa `core/` hoặc `docs/contracts/`, tách PR gọn và thông báo trước với gói tiêu thụ.
3. **Kiểm tra cục bộ trước khi đẩy:** Luôn chạy pass ở máy mình trước khi mở PR:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
   ```
4. **Mở PR (`In Review`):** Điền đủ mẫu PR, **bắt buộc ghi `Closes #<số-issue>`** để GitHub liên kết Issue ↔ PR và chuyển cột `In Review`. Chờ `Android CI` & `Secret Scan` xanh.
5. **Xử lý khi bị chặn (không có cột riêng):** Nếu thiếu hợp đồng của gói khác hoặc kẹt thiết bị thật, giữ thẻ ở `Todo`/`In Progress`, gắn nhãn `Ưu tiên cao` (nếu cần) và **comment `@tag` trực tiếp người đang giữ phần mình chờ** ngay trong Issue.

### Cách xem nhanh 2 góc nhìn như Phần 1 & Phần 2 trên Excel cũ
Trên thanh tìm kiếm của **[GitHub Project #3](https://github.com/users/tkien-ngdinh/projects/3)**, dùng 2 bộ lọc nhanh sau:
* **Việc tôi làm (giống Phần 1 tab cá nhân cũ):** gõ `assignee:@me` để xem toàn bộ Issue mình phụ trách theo 4 cột `Todo → Done`.
* **Việc cần tôi review (giống Phần 2 tab cá nhân cũ):** gõ `status:"In Review"` kết hợp cột **`Người review`** mang tên bạn (hoặc xem tab **Pull requests → Review requests**).

---

## 4. Phối Hợp Liên Gói: Contract-First & Hoán Đổi `DataSourceMode`

* **Cách làm việc song song không phải chờ nhau (ví dụ thực tế):**
  - Kiên (`G3 · C25` Chat) cần nút Gọi video (`C11` của Uyên) và thẻ Vị trí (`C24` của Diệp).
  - Thay vì chờ Uyên xong LiveKit SDK hay Diệp xong Google Maps, Kiên chỉ cần **inject Kotlin interface** `CallLauncher` và `LocationShareContract` từ `core/contracts/`.
  - Ngay từ Tuần 1, Hilt cung cấp `FakeCallLauncher` & `FakeLocationShareContract` (`DataSourceMode.FAKE`) để Kiên dựng xong 100% màn Chat `S25` và chạy test.
* **Cách chuyển sang dữ liệu thật không làm vỡ UI của gói khác:**
  - Khi sang Tuần 2–3, Uyên/Diệp chỉ cần cập nhật binding bên trong `G1DiModule.kt` / `G5DiModule.kt` theo `DataSourceMode` (`FAKE` → `EMULATOR` → `FIREBASE`). Toàn bộ màn hình `S25` của Kiên tự chạy thật mà **không phải sửa code UI**.

---

## 5. Kênh Trao Đổi, Nhịp Review PR, SLA & Máy Android Thật

* **Kênh trao đổi & Nhịp họp (giữ nguyên từ Taroshimaya):**
  * Chat hàng ngày trên **Messenger**; họp **Google Meet chỉ khi PM thông báo (không họp định kỳ)** để giữ thời gian code.
  * Mọi thông báo/thay đổi quan trọng đều log lại lên tab **`Thông báo & Tuần`** trên Google Sheet để không bị trôi tin nhắn.

Vì dự án diễn ra gói gọn trong **4 tuần**, nhóm áp dụng 2 mức tốc độ review và checklist nghiệm thu chặt chẽ để không bao giờ kẹt đường găng:

* **PR Đường găng (Khóa Contract, `AccessChecker`, `T01`, Rules — nhãn `Ưu tiên cao`):**
  * Khuyến khích mở **Draft PR phần Kotlin Interface sớm** ngay khi chốt chữ ký hàm.
  * **SLA ≤ 12 giờ:** Reviewer kỹ thuật phản hồi trong 12h để mở khóa gói khác (PM `@tkien-ngdinh` là backup reviewer nếu quá hạn).
* **PR Thường (UI màn hình, tính năng nội gói):**
  * Review trong **≤ 24 giờ** hoặc dứt điểm vào **2 đợt cố định hàng tuần: Thứ 5 (23:59) & Chủ nhật (23:59)**.
* **Checklist 4 điểm dành cho Reviewer (tránh lỗi rỗng / sai thông số AI):**
  1. **Kiểm git diff thực chất:** Không duyệt PR chỉ có file rỗng `.gitkeep` hay thiếu file test tối thiểu so với mô tả Issue.
  2. **Đối chiếu kết quả chạy thật:** Kiểm chứng CI (`Android CI` / `Functions CI` / `Secret Scan`) xanh 100%; nếu mô tả ghi có chạy `androidTest` hoặc UI thì phải kiểm tra đúng có file test/ảnh chụp thực tế trong PR.
  3. **Kiểm tra thông số kỹ thuật:** Không để sót thông số sai từ AI (ví dụ: Android API Level luôn là số nguyên `API 34–37`, không có `37.2`).
  4. **Đúng ranh giới gói:** Không sửa chéo `features/gX_*` hoặc lộ secret/key.
* **Phối hợp máy Android thật:**
  * Hiện nhóm có **máy Android thật cố định ở Kiên (`G3`) & Quỳnh (`G4`)** (và xác nhận thêm máy Tân `G2`).
  * Uyên (`G1`) & Diệp (`G5`) code và test unit/UI trên AVD; khi cần test phần cứng (**LiveKit 2 máy `C11`, Biometric `C16`, Glance Widget `C13`, Voice `C14`, GPS Foreground `C24`**), tải APK từ tab Actions `Android CI` (hoặc build nhánh PR) để Kiên/Quỳnh cài chạy trực tiếp và chụp log/video nghiệm thu.

---

## 6. 5 Thói Quen Cũ Cần Tránh (Do's & Don'ts)

* ❌ **Đừng** tự nhập hay chỉnh tay danh sách task trong tab `GitHub Sync` của Google Sheet — hãy tạo/cập nhật trên GitHub Issue & Project #3.
* ❌ **Đừng** sửa hay tìm chữ ký hàm API trong Google Doc — đặc tả kỹ thuật nằm hoàn toàn ở `docs/contracts/` và `core/contracts/`.
* ❌ **Đừng** commit `local.properties`, `google-services.json`, `functions/.env`, `*.jks` — mọi thành viên tự copy từ file `*.example` và nhận `google-services.json` nội bộ qua BE Lead (`@doquynh1`).
* ❌ **Đừng** sửa chéo thư mục `features/gX_*` của gói khác hoặc tự viết file DI dùng chung kiểu `AppContainer.kt` cũ.
* ❌ **Đừng** mở PR quên `Closes #<id>` hoặc chưa chạy pass `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` ở máy mình.

---

> **Đọc tiếp khi cần chi tiết sâu hơn:**
> - Cài đặt môi trường & Firebase Emulator: [`docs/SETUP.md`](SETUP.md)
> - Quy chuẩn code, tên nhánh, song ngữ VI/EN: [`docs/CONVENTIONS.md`](CONVENTIONS.md)
> - Luật đóng góp, bảo vệ ranh giới gói & `CODEOWNERS`: [`CONTRIBUTING.md`](../CONTRIBUTING.md)
