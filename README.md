<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/glueck-banner-dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/glueck-banner-light.svg">
  <img alt="Glueck — Hồ sơ sức khỏe và phối hợp chăm sóc gia đình" src="docs/assets/glueck-banner-light.svg" width="100%">
</picture>

<br/><br/>

**Nền tảng Android tổ chức hồ sơ sức khỏe, điều phối thuốc men, lịch khám và phân ca chăm sóc gia đình có nguồn chứng thực và phân quyền chặt chẽ theo phạm vi &amp; thời hạn.**

*Đồ án môn học **CSC13009 – Mobile Application Development** · Nhóm 3 · ĐH Khoa học Tự nhiên – ĐHQG TP.HCM*

<p>
  <a href="https://github.com/tkien-ngdinh/Glueck/actions/workflows/android-ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/tkien-ngdinh/Glueck/android-ci.yml?branch=main&style=flat-square&logo=android&label=Android%20CI" alt="Android CI"></a>
  <a href="https://github.com/tkien-ngdinh/Glueck/actions/workflows/functions-ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/tkien-ngdinh/Glueck/functions-ci.yml?branch=main&style=flat-square&logo=firebase&label=Functions%20CI" alt="Functions CI"></a>
  <a href="https://github.com/tkien-ngdinh/Glueck/actions/workflows/secret-scan.yml"><img src="https://img.shields.io/github/actions/workflow/status/tkien-ngdinh/Glueck/secret-scan.yml?branch=main&style=flat-square&logo=githubactions&label=Secret%20Scan" alt="Secret Scan"></a>
</p>

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.2.10">
  <img src="https://img.shields.io/badge/AGP-9.4.1-3DDC84?style=flat-square&logo=android&logoColor=white" alt="AGP 9.4.1">
  <img src="https://img.shields.io/badge/Compose%20BOM-2026.02.01-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Compose BOM 2026.02.01">
  <img src="https://img.shields.io/badge/Hilt-2.59.2-0E6B64?style=flat-square" alt="Hilt 2.59.2">
  <img src="https://img.shields.io/badge/Room-2.7.1-0E6B64?style=flat-square" alt="Room 2.7.1">
  <img src="https://img.shields.io/badge/Min%20SDK%2024-Target%2037-3DDC84?style=flat-square" alt="Min SDK 24 Target 37">
  <img src="https://img.shields.io/badge/Ng%C3%B4n%20ng%E1%BB%AF-VI%20%2F%20EN-7D5700?style=flat-square" alt="Song ngữ VI / EN">
</p>

<p>
  <a href="#tổng-quan">Tổng quan</a> &nbsp;&middot;&nbsp;
  <a href="#kiến-trúc-hệ-thống">Kiến trúc</a> &nbsp;&middot;&nbsp;
  <a href="#tech-stack">Tech Stack</a> &nbsp;&middot;&nbsp;
  <a href="#bản-đồ-5-gói--25-luồng-nghiệp-vụ">5 Gói &amp; 25 Luồng</a> &nbsp;&middot;&nbsp;
  <a href="#bắt-đầu-nhanh">Bắt đầu nhanh</a> &nbsp;&middot;&nbsp;
  <a href="#tài-liệu--trung-tâm-dự-án">Tài liệu &amp; Hub</a> &nbsp;&middot;&nbsp;
  <a href="CONTRIBUTING.md">Đóng góp</a>
</p>

</div>

---

> [!IMPORTANT]
> **Tuyên bố phạm vi y tế &amp; dữ liệu:** Glueck là công cụ tổ chức thông tin sức khỏe do người dùng chủ động cung cấp; ứng dụng **không chẩn đoán, không kê đơn và không thay thế tư vấn chuyên môn y tế**. Người dùng tuyệt đối không trì hoãn liên hệ hỗ trợ y tế khẩn cấp để thao tác trên ứng dụng.

---

## Tổng quan

Các gia đình đa thế hệ thường rời rạc trong việc theo dõi đơn thuốc, lịch tái khám, mũi tiêm và điều phối người trông nom — dễ dẫn tới uống trùng liều, thất lạc giấy tờ hoặc chia sẻ thông tin nhạy cảm thiếu kiểm soát. **Glueck** giải quyết bài toán này với 6 trụ cột thiết kế cốt lõi:

| Trụ cột thiết kế | Giải pháp kỹ thuật trong Glueck |
|---|---|
| **Phân quyền theo Scope &amp; Thời hạn (`C02`)** | Kiểm soát truy cập 5 vai trò (`OWNER`, `CARE_RECIPIENT`, `FAMILY_CAREGIVER`, `EXTERNAL_HELPER`, `VIEW_ONLY`) ở cả tầng Contract lẫn Firestore Security Rules; tách riêng `CallPolicy` khỏi dữ liệu y tế/kho thuốc. |
| **Nhập thuốc OCR &amp; Danh mục DAV (`C03`)** | Nhận diện văn bản từ đơn/bill qua CameraX + ML Kit, đối chiếu đa thuộc tính với **55.030 ID danh mục thuốc Cục Quản lý Dược (DAV)** lưu cục bộ bằng SQLite FTS5 + checksum SHA-256, giữ nguyên `null` ở trường thiếu nguồn. |
| **Offline-First &amp; Chống ghi trùng (`T03`, `C19`)** | Mọi thao tác ngoại tuyến đi qua `SyncOutboxEntity` (idempotent theo `operationId`, phát hiện xung đột `baseRevision` để người dùng rà lại) kèm bộ hồ sơ mã hóa AES-GCM mở được khi mất mạng. |
| **Liên lạc &amp; Vị trí tức thời có thu hồi (`C11`, `C24`)** | Gọi thoại/video 1–1 qua LiveKit SDK và chia sẻ vị trí giới hạn thời gian (15/30/60 phút); hỗ trợ **ngắt RTC và khóa listener tức thì** ngay khi quyền bị thu hồi hoặc hết hạn. |
| **Thiết kế tiếp cận `EasyMode` &amp; Song ngữ** | Hỗ trợ chế độ chữ lớn (`EasyTypography`), tương phản WCAG AA, vùng chạm tối thiểu `48dp`, TalkBack đầy đủ và chuyển đổi trực tiếp **Tiếng Việt / Tiếng Anh** trong ứng dụng. |
| **Cô lập mô-đun &amp; 3 chế độ nguồn (`DataSourceMode`)** | 5 gói nghiệp vụ độc lập giao tiếp qua Kotlin Interfaces trong `core/contracts/`; hoán đổi `FAKE ↔ EMULATOR ↔ FIREBASE` qua Hilt DI mà không sửa UI. |

---

## Kiến trúc hệ thống

Glueck tổ chức theo mô hình **Modular Monolith sạch với MVVM + Unidirectional Data Flow (`StateFlow<UiState<T>>`)**. Năm gói tính năng (`G1–G5`) chỉ phụ thuộc vào `core/` và không gọi chéo vào gói nội bộ của nhau.

```mermaid
flowchart TB
  UI["Jetpack Compose + Material 3 + EasyMode Typography"]
  NAV["AppNavHost & AppRoute (25 Màn hình S01-S25)"]

  subgraph Features["5 Gói Nghiệp vụ Cô lập (Feature Modules)"]
    G1["G1 · Hồ sơ & Liên lạc (C01, C11, C16, C18, C19)"]
    G2["G2 · Thuốc & Tiêm chủng (C03, C04, C05, C17, C21)"]
    G3["G3 · Theo dõi, Khám & Chat (C06, C07, C08, C20, C25)"]
    G4["G4 · Chia sẻ & Điều phối (C02, C09, C10, C22, C23)"]
    G5["G5 · Trải nghiệm, AI & Vị trí (C12, C13, C14, C15, C24)"]
  end

  CORE["Core Contracts (T01, C02, C01, C11, T02a, T02b, T03, C24)"]
  DI["Hilt DI + DataSourceMode Switcher"]

  subgraph DataLayer["Tầng Dữ liệu & Dịch vụ Đám mây"]
    FAKE["DataSourceMode.FAKE (In-Memory Mock)"]
    LOCAL["Room 2.7.1 + SQLite FTS5 (DAV 55k) + WorkManager + AlarmManager"]
    CLOUD["Firebase Emulator / Cloud (Auth, Firestore Rules, Storage, FCM, Functions v2) + LiveKit"]
  end

  UI --> NAV --> Features
  Features --> CORE --> DI
  DI --> FAKE
  DI --> LOCAL
  DI --> CLOUD
```

### 3 Chế độ nguồn dữ liệu (`DataSourceMode`)

| Chế độ | Nguồn thực thi | Mục đích sử dụng |
|---|---|---|
| **`FAKE`** | Repository giả lập trong bộ nhớ | Dựng UI và kiểm thử luồng 5 gói song song ngay từ ngày đầu, không cần mạng hay cấu hình Firebase. |
| **`EMULATOR`** | Firebase Local Emulator Suite (`10.0.2.2`) | Kiểm thử Security Rules, Composite Indexes, Transactions và Cloud Functions v2 cục bộ, an toàn quota. |
| **`FIREBASE`** | Firebase Project (`asia-southeast1`) + LiveKit | Chạy tích hợp liên gói trên máy Android thật, kiểm thử push FCM và demo bảo vệ đồ án. |

---

## Tech Stack

| Thành phần | Công nghệ &amp; Phiên bản |
|---|---|
| **Ngôn ngữ &amp; Build** | Kotlin `2.2.10` · Android Gradle Plugin `9.4.1` · KSP `2.2.10-2.0.2` · Min SDK `24` / Target &amp; Compile SDK `37` |
| **Giao diện &amp; Trợ năng** | Jetpack Compose BOM `2026.02.01` · Material 3 · Navigation Compose `2.8.8` · Jetpack Glance (`C13`) · AppCompat Per-App Locales (`VI/EN`) |
| **Kiến trúc &amp; DI** | Hilt `2.59.2` · Lifecycle &amp; ViewModel Compose `2.11.0` · Kotlin Coroutines `1.10.2` · Unidirectional `UiState<T>` |
| **Lưu trữ &amp; Nền** | Room `2.7.1` (SQLite FTS5 cho 55.030 dòng DAV) · WorkManager (`T03 SyncOutbox`) · `AlarmManager` (`T02a`) · Keystore AES-GCM (`C16`, `C19`) |
| **Phần cứng &amp; RTC** | CameraX + ML Kit Text Recognition &amp; Barcode (`C03`, `C22`) · LiveKit Android SDK (`C11`) · Google Maps Compose + FusedLocationProvider (`C24`) · `BiometricPrompt` (`C16`) · `SpeechRecognizer` &amp; TTS (`C14`) |
| **Backend &amp; CI/CD** | Firebase Auth, Firestore + Rules, Storage, FCM · Cloud Functions v2 (`Node.js 20` + TypeScript `5.7`) · GitHub Actions (`Android CI`, `Functions CI`, `Secret Scan`) |

---

## Bản đồ 5 Gói &amp; 25 Luồng Nghiệp vụ

Dự án chia đều **25 luồng (`C01–C25`)** tương ứng **25 màn hình (`S01–S25`)** và **4 nền tảng dùng chung (`T01`, `T02a`, `T02b`, `T03`)** cho 5 thành viên làm chủ trọn vẹn theo chiều dọc:

| Gói | Chủ gói | 5 Luồng &amp; Màn hình chính | Nền tảng &amp; Vai trò Lead |
|---|---|---|---|
| **G1 · Hồ sơ &amp; Liên lạc** | Nguyễn Thanh Hạ Uyên (`@nguyenthanhhauyen`) | `C01` (`S01`), `C11` (`S11`), `C16` (`S16`), `C18` (`S18`), `C19` (`S19`) | **`T01`** Auth/Session · **CI/CD &amp; Release Lead** |
| **G2 · Thuốc &amp; Tiêm chủng** | Trần Lê Xuân Tân (`@TLXT`) | `C03` (`S03`), `C04` (`S04`), `C05` (`S05`), `C17` (`S17`), `C21` (`S21`) | **`T02a`** AlarmManager · **QA Automation &amp; DAV Data Lead** |
| **G3 · Theo dõi, Khám &amp; Chat** | Nguyễn Đình Trung Kiên (`@tkien-ngdinh`) | `C06` (`S06`), `C07` (`S07`), `C08` (`S08`), `C20` (`S20`), `C25` (`S25`) | *(Không giữ nền)* · **PM &amp; QC Manual/UAT Lead** |
| **G4 · Chia sẻ, Điều phối &amp; Sự kiện** | Đỗ Quỳnh (`@doquynh1`) | `C02` (`S02`), `C09` (`S09`), `C10` (`S10`), `C22` (`S22`), `C23` (`S23`) | **`T02b`** FCM Push Router · **BE Lead, Security &amp; BA Logic** |
| **G5 · Trải nghiệm, Trợ lý &amp; Vị trí** | Dương Thị Bích Diệp (`@bicdiep`) | `C12` (`S12`), `C13` (`S13`), `C14` (`S14`), `C15` (`S15`), `C24` (`S24`) | **`T03`** Room &amp; Sync Core · **FE Lead &amp; Design System/UX** |

<details>
<summary><strong>Xem chi tiết toàn bộ 25 luồng nghiệp vụ (C01–C25) &amp; 25 màn hình (S01–S25)</strong></summary>

| Gói | Mã luồng | Tên nghiệp vụ | Màn hình | Tóm tắt kỹ thuật chính |
|---|---|---|---|---|
| **G1** | `C01` | Hồ sơ &amp; kho bằng chứng | `S01` | `ProfileRepository`, `DocumentRepository`, `TimelineAdapter` |
| **G1** | `C11` | Gọi video/audio 1–1 | `S11` | LiveKit SDK + token server có kiểm quyền `CallPolicy` &amp; thu hồi giữa cuộc |
| **G1** | `C16` | Không gian riêng tư | `S16` | `PrivateNote` mã hóa AES-GCM + `BiometricPrompt` + tự dọn khi logout |
| **G1** | `C18` | Yêu cầu trợ giúp | `S18` | Tạo yêu cầu, nhận xử lý (claim transaction) chống trùng người nhận |
| **G1** | `C19` | Bộ hồ sơ ngoại tuyến | `S19` | Đóng gói dữ liệu + SHA-256 checksum mở đọc khi mất kết nối |
| **G2** | `C03` | Nhập thuốc OCR / DAV 55k | `S03` | CameraX + ML Kit OCR + tìm kiếm FTS5 danh mục DAV 55.030 dòng |
| **G2** | `C04` | Điều phối đợt uống thuốc | `S04` | Vòng đời `Occurrence` + idempotency + liên kết `T02a AlarmManager` |
| **G2** | `C05` | Kho thuốc gia đình | `S05` | Quản lý tồn kho theo lô/hạn dùng, transaction trừ tồn đúng 1 lần |
| **G2** | `C17` | Đối chiếu đơn tái khám | `S17` | Sinh `ChangeSet` chuyển đơn &amp; cập nhật lịch `T02a` theo `scheduleVersion` |
| **G2** | `C21` | Sổ tiêm chủng | `S21` | Lưu mũi tiêm, đính chứng từ qua `C01` &amp; hẹn nhắc qua `T02a` |
| **G3** | `C06` | Hành trình khám &amp; PDF | `S06` | Gom dữ liệu thuốc/nhật ký &amp; xuất file PDF chuẩn in (`PdfDocument`) |
| **G3** | `C07` | Nhật ký &amp; biểu đồ sức khỏe | `S07` | Ghi nhận chỉ số sinh hiệu, vận động &amp; trực quan hóa biểu đồ |
| **G3** | `C08` | Mốc mẹ bé WHO | `S08` | Theo dõi cân nặng, chiều cao &amp; tính đường bách phân vị WHO |
| **G3** | `C20` | Mục tiêu sinh hoạt | `S20` | Quản lý mục tiêu theo `GoalVersion`, bảo toàn lịch sử tuần cũ |
| **G3** | `C25` | Kênh trò chuyện gia đình | `S25` | Firestore real-time chat, chống trùng `clientMessageId`, gắn `C11` &amp; `C24` |
| **G4** | `C02` | Chia sẻ hồ sơ &amp; RBAC | `S02` | `AccessChecker` 5 vai trò, Grant có TTL, thu hồi phát `AccessChanged` |
| **G4** | `C09` | Kế hoạch chăm sóc &amp; bàn giao | `S09` | Giao việc &amp; sổ bàn giao ca bất biến (`append-only`) |
| **G4** | `C10` | Đợt hỗ trợ &amp; phân ca | `S10` | Proposal thương lượng ca &amp; Firestore transaction khóa ca |
| **G4** | `C22` | Mượn thiết bị QR | `S22` | Tạo/quét mã QR cho mượn thiết bị y tế &amp; log tình trạng qua `C01` |
| **G4** | `C23` | Thay ca hỗ trợ | `S23` | Chuyển đổi người trực ca nhất quán &amp; phát thông báo `T02b` |
| **G5** | `C12` | Thẻ khẩn cấp (ICE) | `S12` | Tổng hợp thông tin sinh tồn, dị ứng, thuốc đang dùng kèm cảnh báo nguồn cũ |
| **G5** | `C13` | Hàng đợi gia đình &amp; Widget | `S13` | Hàng đợi việc ưu tiên trong ngày &amp; Jetpack Glance AppWidget |
| **G5** | `C14` | Trợ lý tiếng Việt | `S14` | `SpeechRecognizer`/TTS + AI function-calling luôn qua thẻ xác nhận hành động |
| **G5** | `C15` | Bài đọc có nguồn | `S15` | Kho kiến thức chăm sóc kèm trích nguồn xác thực &amp; nghe đọc |
| **G5** | `C24` | Chia sẻ vị trí bản đồ | `S24` | Foreground Service (có nút Dừng) + Google Maps Compose + TTL 15/30/60p |

</details>

<details>
<summary><strong>Xem cấu trúc thư mục Repository (glueck-app/)</strong></summary>

```text
glueck-app/
├── .github/
│   ├── CODEOWNERS                       # Tự động gán Reviewer theo từng gói & core/
│   ├── pull_request_template.md         # Mẫu PR chuẩn (Closes #<issue>)
│   ├── ISSUE_TEMPLATE/                  # task.yml, bug.yml, decision.yml
│   └── workflows/                       # android-ci.yml, functions-ci.yml, secret-scan.yml, ...
├── app/
│   └── src/
│       ├── main/
│       │   ├── java/com/glueck/app/
│       │   │   ├── GlueckApplication.kt # @HiltAndroidApp
│       │   │   ├── MainActivity.kt      # AppCompatActivity + đồng bộ song ngữ VI/EN
│       │   │   ├── GlueckApp.kt         # App Shell (TopBar + LanguagePicker + 5 tab)
│       │   │   ├── core/
│       │   │   │   ├── auth/            # T01 AuthRepository, CareRole, UserSession
│       │   │   │   ├── contracts/       # Kotlin Interfaces liên gói & ContractError
│       │   │   │   ├── data/            # DataSourceMode, LanguageManager
│       │   │   │   ├── database/        # GlueckDatabase (Room), SyncOutboxEntity (T03)
│       │   │   │   ├── designsystem/    # Color, Type (EasyTypography), GlueckTheme
│       │   │   │   ├── di/              # CoreBindingsModule, DatabaseModule
│       │   │   │   ├── navigation/      # AppRoute & AppNavHost
│       │   │   │   └── ui/              # UiStateHost, DisclaimerBanner, LanguagePickerDialog
│       │   │   └── features/
│       │   │       ├── g1_profile_comms/        # G1 -> {ui, viewmodel, domain, data, di}
│       │   │       ├── g2_medication/           # G2 -> {ui, viewmodel, domain, data, di}
│       │   │       ├── g3_tracking_chat/        # G3 -> {ui, viewmodel, domain, data, di}
│       │   │       ├── g4_care_coordination/    # G4 -> {ui, viewmodel, domain, data, di}
│       │   │       └── g5_experience_location/  # G5 -> {ui, viewmodel, domain, data, di}
│       │   └── res/                             # values/strings.xml, values-en/strings.xml, colors.xml
│       └── test/java/com/glueck/app/            # Unit Tests (GlueckSkeletonTest, Contract tests)
├── docs/
│   ├── assets/                          # Banner SVG hỗ trợ Light/Dark mode
│   ├── TEAM_WORKFLOW_GUIDE.md           # Cẩm nang chuyển tiếp từ Taroshimaya & cách phối hợp 4 công cụ
│   ├── SETUP.md                         # Hướng dẫn cài Android Studio, Emulator, SHA-1, Secrets
│   ├── CONVENTIONS.md                   # Quy ước code, Hilt DI, song ngữ VI/EN, Git
│   ├── DESIGN_SYSTEM.md                 # Token màu Calm-Care, EasyTypography & Accessibility
│   ├── contracts/                       # Đặc tả hợp đồng API liên gói (SSOT)
│   ├── schemas/                         # Đặc tả Firestore collections & Room/SQLite entities
│   ├── adr/                             # Architecture Decision Records
│   ├── flows/PROPOSAL_SPEC.md           # Toàn văn đặc tả 25 luồng C01–C25
│   └── templates/                       # ISSUE_DESCRIPTION_TEMPLATE.md
├── firebase/                            # firebase.json, firestore.rules, indexes, storage.rules
├── functions/                           # Cloud Functions v2 TypeScript + .env.example
└── scripts/                             # sync_github_to_sheet.py & script xử lý dữ liệu DAV
```

</details>

---

## Bắt đầu nhanh

> [!TIP]
> **Mới chuyển từ Taroshimaya sang Glueck?** Đọc ngay **[Cẩm nang làm việc nhóm (5 phút)](docs/TEAM_WORKFLOW_GUIDE.md)** để nắm bảng so sánh thay đổi (Hilt DI, Kanban 4 cột, Contract trong Git) và bản đồ tra cứu 4 công cụ trước khi nhận Issue.

### Yêu cầu môi trường
* **Android Studio** (bản hỗ trợ AGP `9.4.1`) &amp; **JDK 21**
* **Node.js 20** &amp; **Firebase CLI** (nếu chạy Firebase Local Emulator Suite hoặc Cloud Functions)
* **Python 3.10+** (nếu chạy script xử lý DAV hoặc đồng bộ Sheet)

### Cài đặt &amp; Chạy kiểm tra cục bộ

1. **Clone repository &amp; khởi tạo cấu hình máy cục bộ:**
   ```bash
   git clone https://github.com/tkien-ngdinh/Glueck.git
   cd Glueck
   cp local.properties.example local.properties
   ```
   *(Mở thư mục dự án bằng Android Studio để IDE tự điền `sdk.dir=...` vào `local.properties`.)*

2. **Chạy Unit Test, Lint &amp; Build Debug APK:**
   ```powershell
   # Windows PowerShell
   .\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
   ```
   ```bash
   # macOS / Linux
   ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
   ```

3. **Xuất mã SHA-1 Debug gửi BE Lead (`@doquynh1`) đăng ký Firebase Auth:**
   ```bash
   ./gradlew signingReport
   ```

4. **Chạy Firebase Local Emulator Suite (khi test Rules/Functions cục bộ):**
   ```bash
   firebase emulators:start --config firebase/firebase.json
   ```
   Đặt `USE_FIREBASE_EMULATOR=true` trong `local.properties` để thiết bị/AVD (`10.0.2.2`) kết nối trực tiếp vào Emulator (`Auth :9099`, `Firestore :8080`, `Storage :9199`, `Functions :5001`, `UI :4000`).

> [!CAUTION]
> **Bảo mật bắt buộc:** Tuyệt đối **không commit** `google-services.json`, `local.properties`, `functions/.env`, `*.jks` hay `*.keystore`. Workflow `Secret & Hygiene Scan` sẽ tự động chặn PR nếu phát hiện file bí mật.

---

## Tài liệu &amp; Trung tâm Dự án

### Hệ sinh thái điều phối (Single Source of Truth)

| Hệ thống | Liên kết | Phạm vi quản lý duy nhất |
|---|---|---|
| **GitHub Repository** | https://github.com/tkien-ngdinh/Glueck | Mã nguồn Android/Firebase/Functions, `docs/`, CI/CD |
| **GitHub Project #3** | https://github.com/users/tkien-ngdinh/projects/3 | **SSOT Quản lý Task, Bug, Kanban 4 cột (`Todo · In Progress · In Review · Done`) &amp; Review PR** |
| **Google Sheet Tracking &amp; QA** | https://docs.google.com/spreadsheets/d/1tLBeIywJNOXLRiAWWmXc-DDDozBXcVTjn2WeD5GcCGg/edit | KPI kéo từ GitHub, Trạng thái Contract, Thiết bị/SHA-1, Ma trận QA |
| **Google Doc Hub &amp; Báo cáo** | https://docs.google.com/document/d/1INEVTzQc4BSPfHBn0KjuGWkxI3GDutGdVkjXx4xeE5Y/edit | Hub điều hướng, Báo cáo Giữa kỳ (Cuối Tuần 2), Cuối kỳ (`T04`) &amp; Demo (`T05`) |

### Chỉ mục tài liệu kỹ thuật

| Tài liệu | Nội dung |
|---|---|
| [docs/TEAM_WORKFLOW_GUIDE.md](docs/TEAM_WORKFLOW_GUIDE.md) | **Cẩm nang làm việc nhóm & chuyển tiếp từ Taroshimaya → Glueck** (đọc trước khi bắt đầu) |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Quy trình Kanban 4 cột (`Todo · In Progress · In Review · Done`), quy ước nhánh/commit, luật cô lập gói &amp; nhịp review Thứ 5 / Chủ nhật |
| [docs/SETUP.md](docs/SETUP.md) | Hướng dẫn cài đặt Android Studio, AVD, lấy SHA-1 và tải APK từ CI |
| [docs/CONVENTIONS.md](docs/CONVENTIONS.md) | Quy ước MVVM, Hilt DI, song ngữ `VI/EN` và quy tắc viết test |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | Bảng màu Calm-Care, `EasyTypography`, vùng chạm `48dp` &amp; TalkBack |
| [docs/flows/PROPOSAL_SPEC.md](docs/flows/PROPOSAL_SPEC.md) | Đặc tả nghiệp vụ đầy đủ 25 luồng `C01–C25` |
| [docs/contracts/OVERVIEW.md](docs/contracts/OVERVIEW.md) | Ma trận 10 hợp đồng API liên gói và trạng thái bàn giao |
| [docs/adr/0001-tooling-and-hilt-architecture.md](docs/adr/0001-tooling-and-hilt-architecture.md) | ADR-01: Lựa chọn Hilt, `DataSourceMode` và quản trị SSOT |

---

## Đội ngũ thực hiện

<table>
  <tr>
    <td align="center" width="20%">
      <a href="https://github.com/nguyenthanhhauyen">
        <img src="https://github.com/nguyenthanhhauyen.png?size=96" width="72" alt="Nguyễn Thanh Hạ Uyên"/><br/>
        <sub><b>Nguyễn Thanh Hạ Uyên</b></sub>
      </a><br/>
      <sub><code>G1</code> · Hồ sơ &amp; Liên lạc</sub><br/>
      <sub><b>T01 · CI/CD &amp; Release Lead</b></sub>
    </td>
    <td align="center" width="20%">
      <a href="https://github.com/TLXT">
        <img src="https://github.com/TLXT.png?size=96" width="72" alt="Trần Lê Xuân Tân"/><br/>
        <sub><b>Trần Lê Xuân Tân</b></sub>
      </a><br/>
      <sub><code>G2</code> · Thuốc &amp; Tiêm chủng</sub><br/>
      <sub><b>T02a · QA Auto &amp; DAV Lead</b></sub>
    </td>
    <td align="center" width="20%">
      <a href="https://github.com/tkien-ngdinh">
        <img src="https://github.com/tkien-ngdinh.png?size=96" width="72" alt="Nguyễn Đình Trung Kiên"/><br/>
        <sub><b>Nguyễn Đình Trung Kiên</b></sub>
      </a><br/>
      <sub><code>G3</code> · Theo dõi &amp; Chat</sub><br/>
      <sub><b>PM · QC Manual/UAT Lead</b></sub>
    </td>
    <td align="center" width="20%">
      <a href="https://github.com/doquynh1">
        <img src="https://github.com/doquynh1.png?size=96" width="72" alt="Đỗ Quỳnh"/><br/>
        <sub><b>Đỗ Quỳnh</b></sub>
      </a><br/>
      <sub><code>G4</code> · Chia sẻ &amp; Điều phối</sub><br/>
      <sub><b>T02b · BE &amp; Security Lead</b></sub>
    </td>
    <td align="center" width="20%">
      <a href="https://github.com/bicdiep">
        <img src="https://github.com/bicdiep.png?size=96" width="72" alt="Dương Thị Bích Diệp"/><br/>
        <sub><b>Dương Thị Bích Diệp</b></sub>
      </a><br/>
      <sub><code>G5</code> · Trải nghiệm &amp; Vị trí</sub><br/>
      <sub><b>T03 · FE &amp; Design Lead</b></sub>
    </td>
  </tr>
</table>

<div align="center">
  <br/>
  <sub>Phát triển bởi <b>Nhóm 3 · CSC13009</b> — Trường Đại học Khoa học Tự nhiên, ĐHQG-HCM. Vui lòng đọc <a href="CONTRIBUTING.md">CONTRIBUTING.md</a> trước khi tạo Pull Request.</sub>
</div>
