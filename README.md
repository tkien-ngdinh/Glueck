# Glueck — Hồ sơ sức khỏe & phối hợp chăm sóc gia đình

Ứng dụng di động Android của **Nhóm 3 (CSC13009 – Mobile Application Development, ĐH Khoa học Tự nhiên – ĐHQG TP.HCM)** giúp các thành viên trong gia đình tổ chức thông tin sức khỏe, thuốc men, lịch khám và công việc chăm sóc có nguồn chứng thực và phân quyền theo phạm vi/thời hạn rõ ràng.

> **Tuyên bố phạm vi y tế & dữ liệu:** Glueck là công cụ tổ chức thông tin do người dùng cung cấp; ứng dụng **không chẩn đoán, không kê đơn và không thay thế tư vấn chuyên môn y tế**. Không trì hoãn liên hệ hỗ trợ y tế khẩn cấp để thao tác ứng dụng.

---

## 1. Liên kết trung tâm (Project Hub)

| Hệ thống | Liên kết | Vai trò (Single Source of Truth) |
|---|---|---|
| **GitHub Repository** | https://github.com/tkien-ngdinh/Glueck | Mã nguồn Android/Firebase, `docs/contracts/`, `docs/schemas/`, CI/CD |
| **GitHub Project Board** | https://github.com/users/tkien-ngdinh/projects/3 | **SSOT Quản lý Task, Bug, Phân công, Kanban & Lịch review PR** |
| **Google Sheet Tracking & QA** | https://docs.google.com/spreadsheets/d/1tLBeIywJNOXLRiAWWmXc-DDDozBXcVTjn2WeD5GcCGg/edit | Dashboard tổng hợp từ GitHub, Trạng thái Contract, Thiết bị/SHA-1, Ma trận QA |
| **Google Doc Hub & Báo cáo** | https://docs.google.com/document/d/1INEVTzQc4BSPfHBn0KjuGWkxI3GDutGdVkjXx4xeE5Y/edit | Hub điều hướng, khung báo cáo giữa kỳ (Cuối Tuần 2), báo cáo cuối kỳ & kịch bản Demo |

---

## 2. Phân công 5 Gói (`G1–G5`) & 25 Luồng Nghiệp vụ (`C01–C25`)

Dự án tổ chức **25 luồng nghiệp vụ (`C01–C25`)** tương ứng **25 màn hình chính (`S01–S25`)** và **4 phần nền tảng dùng chung (`T01`, `T02a`, `T02b`, `T03`)**. Mỗi thành viên làm chủ trọn vẹn 100% năm luồng thuộc gói mình (màn hình, entity, repository, Cloud Functions miền, unit test) để tối đa hóa làm việc song song và tránh phụ thuộc chéo.

| Gói | Thành viên (GitHub) | 5 Luồng & Màn hình chính | Nền tảng & Vai trò kiêm nhiệm |
|---|---|---|---|
| **G1 · Hồ sơ & Liên lạc** | Nguyễn Thanh Hạ Uyên (`@nguyenthanhhauyen`) | `C01` Hồ sơ & kho bằng chứng (`S01`), `C11` Gọi video/audio 1–1 LiveKit (`S11`), `C16` Không gian riêng tư sinh trắc (`S16`), `C18` Yêu cầu trợ giúp (`S18`), `C19` Bộ hồ sơ ngoại tuyến (`S19`) | **`T01`** Auth/Session + **CI/CD & Release Lead** |
| **G2 · Thuốc & Tiêm chủng** | Trần Lê Xuân Tân (`@TLXT`) | `C03` Nhập thuốc đa nguồn OCR/DAV 55k (`S03`), `C04` Điều phối đợt uống thuốc (`S04`), `C05` Kho thuốc gia đình (`S05`), `C17` Đối chiếu đơn tái khám (`S17`), `C21` Sổ tiêm chủng (`S21`) | **`T02a`** AlarmManager Scheduler + **QA Automation & DAV Data Lead** |
| **G3 · Theo dõi, Khám & Chat** | Nguyễn Đình Trung Kiên (`@tkien-ngdinh`) | `C06` Hành trình khám & PDF (`S06`), `C07` Nhật ký & biểu đồ sức khỏe (`S07`), `C08` Mốc mẹ bé WHO (`S08`), `C20` Mục tiêu sinh hoạt (`S20`), `C25` Kênh trò chuyện gia đình (`S25`) | *(Không giữ nền)* · **PM & QC Manual/UAT Lead** |
| **G4 · Chia sẻ, Điều phối & Sự kiện** | Đỗ Quỳnh (`@doquynh1`) | `C02` Chia sẻ hồ sơ & RBAC (`S02`), `C09` Kế hoạch chăm sóc & bàn giao (`S09`), `C10` Đợt hỗ trợ & phân ca (`S10`), `C22` Mượn thiết bị QR (`S22`), `C23` Thay ca hỗ trợ (`S23`) | **`T02b`** FCM Push Router + **BE Lead, Security & BA Logic** |
| **G5 · Trải nghiệm, Trợ lý & Vị trí** | Dương Thị Bích Diệp (`@bicdiep`) | `C12` Thẻ khẩn cấp (`S12`), `C13` Hàng đợi gia đình & Widget Glance (`S13`), `C14` Trợ lý tiếng Việt (`S14`), `C15` Bài đọc có nguồn (`S15`), `C24` Chia sẻ vị trí bản đồ (`S24`) | **`T03`** Room & Sync Core + **FE Lead & Design System/UX** |

---

## 3. Công nghệ & Kiến trúc hệ thống

- **Android App (`com.glueck.app`):** Kotlin `2.2.10`, Jetpack Compose + Material 3, MVVM + Unidirectional Data Flow (`StateFlow<UiState<T>>`), **Hilt** DI, Navigation Compose, Room (`2.7.1`) + SQLite FTS, DataStore, WorkManager, Coroutines/Flow.
- **Tích hợp & Phần cứng:** CameraX, ML Kit Text Recognition & Barcode (`C03`, `C22`), LiveKit Android SDK (`C11`), Google Maps Compose + FusedLocationProvider (`C24`), Jetpack Glance (`C13`), BiometricPrompt + Android Keystore AES-GCM (`C16`, `C19`), SpeechRecognizer & TextToSpeech (`C14`).
- **Backend & Cloud:** Firebase Auth, Cloud Firestore + Security Rules, Firebase Storage, FCM, Cloud Functions v2 (Node.js/TypeScript tại `functions/`).
- **3 Chế độ nguồn dữ liệu (`DataSourceMode`):**
  - `FAKE`: Dữ liệu mẫu trong bộ nhớ, chạy ngay không cần mạng/Firebase để phát triển UI song song.
  - `EMULATOR`: Kết nối Firebase Local Emulator Suite (`10.0.2.2`) để kiểm thử Security Rules, Transactions & Functions an toàn.
  - `FIREBASE`: Kết nối Firebase Cloud dự án dùng chung cho tích hợp & demo.

---

## 4. Cấu trúc thư mục Repository

```text
glueck-app/
├── .github/
│   ├── CODEOWNERS                       # Tự động tag Reviewer theo gói & hạ tầng
│   ├── pull_request_template.md         # Mẫu PR chuẩn (liên kết Closes #<issue>)
│   ├── ISSUE_TEMPLATE/                  # Form tạo Task, Bug, Quyết định kỹ thuật
│   └── workflows/                       # android-ci.yml (test/lint/apk) & secret-scan.yml
├── app/
│   └── src/main/java/com/glueck/app/
│       ├── GlueckApplication.kt         # @HiltAndroidApp
│       ├── MainActivity.kt              # AppCompatActivity + đồng bộ đa ngữ VI/EN
│       ├── GlueckApp.kt                 # App shell v0.1 (TopBar + LanguagePicker + 5 tab)
│       ├── core/
│       │   ├── auth/                    # T01 AuthRepository, CareRole, UserSession
│       │   ├── contracts/               # Kotlin Interfaces liên gói & ContractError
│       │   ├── data/                    # DataSourceMode, LanguageManager
│       │   ├── database/                # GlueckDatabase (Room), SyncOutboxEntity (T03)
│       │   ├── designsystem/            # Palette, Theme, EasyTypography (Chế độ chữ lớn)
│       │   ├── di/                      # CoreBindingsModule, DatabaseModule
│       │   ├── navigation/              # AppRoute & AppNavHost
│       │   └── ui/                      # UiStateHost, DisclaimerBanner, LanguagePickerDialog
│       └── features/
│           ├── g1_profile_comms/        # G1 (Uyên)  -> {ui, viewmodel, domain, data, di}
│           ├── g2_medication/           # G2 (Tân)   -> {ui, viewmodel, domain, data, di}
│           ├── g3_tracking_chat/        # G3 (Kiên)  -> {ui, viewmodel, domain, data, di}
│           ├── g4_care_coordination/    # G4 (Quỳnh) -> {ui, viewmodel, domain, data, di}
│           └── g5_experience_location/  # G5 (Diệp)  -> {ui, viewmodel, domain, data, di}
├── docs/
│   ├── SETUP.md                         # Hướng dẫn cài Android Studio, Emulator, SHA-1, Secrets
│   ├── CONVENTIONS.md                   # Quy ước code, Hilt DI, song ngữ VI/EN, Git
│   ├── contracts/                       # Đặc tả hợp đồng API liên gói (SSOT)
│   ├── schemas/                         # Đặc tả Firestore collections & Room entities
│   ├── adr/                             # Architecture Decision Records
│   ├── flows/PROPOSAL_SPEC.md           # Toàn văn đặc tả 25 luồng C01–C25
│   └── templates/                       # Chuẩn viết Issue Description & Spec
├── firebase/                            # firebase.json, firestore.rules, indexes, storage.rules
├── functions/                           # Cloud Functions TypeScript + .env.example
└── scripts/                             # sync_github_to_sheet.py & script xử lý dữ liệu DAV
```

---

## 5. Bắt đầu nhanh (Quick Start)

1. **Clone & cấu hình local:**
   ```bash
   git clone https://github.com/tkien-ngdinh/Glueck.git
   cd Glueck
   cp local.properties.example local.properties
   ```
   *(Mở bằng Android Studio để tự bổ sung `sdk.dir=...` vào `local.properties`.)*

2. **Chạy kiểm tra toàn bộ (Unit Test + Lint + Build APK):**
   ```bash
   # Windows PowerShell
   .\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

   # macOS / Linux
   ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
   ```

3. **Lấy SHA-1 debug gửi BE Lead (`@doquynh1`):**
   ```bash
   ./gradlew signingReport
   ```

4. **Chạy Firebase Emulator Suite (khi test Rules/Functions cục bộ):**
   ```bash
   firebase emulators:start --config firebase/firebase.json
   ```
   Đổi `USE_FIREBASE_EMULATOR=true` trong `local.properties` để trỏ app từ AVD (`10.0.2.2`) vào Emulator.

---

## 6. Tài liệu & Quy trình đóng góp

- Hướng dẫn chi tiết quy trình làm Issue, Kanban, tạo nhánh, mở PR và luật bảo vệ ranh giới gói xem tại **[CONTRIBUTING.md](CONTRIBUTING.md)**.
- Mọi thay đổi cấu hình công cụ hoặc biến môi trường cần cập nhật đồng bộ vào **[docs/SETUP.md](docs/SETUP.md)**.
